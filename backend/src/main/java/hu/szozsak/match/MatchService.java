package hu.szozsak.match;

import static hu.szozsak.match.MatchRejectedException.Reason.CANNOT_KICK_HOST;
import static hu.szozsak.match.MatchRejectedException.Reason.INVALID_DRAFT;
import static hu.szozsak.match.MatchRejectedException.Reason.INVALID_REACTION;
import static hu.szozsak.match.MatchRejectedException.Reason.KICKED;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_FULL;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_FINISHED;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_FOUND;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_STARTED;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_OVER;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_STARTED;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_A_PLAYER;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_HOST;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_IN_MATCH;
import static hu.szozsak.match.MatchRejectedException.Reason.TOO_MANY_REACTIONS;
import static hu.szozsak.match.MatchRejectedException.Reason.WAITING_FOR_HOST;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.Player;
import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Word;
import hu.szozsak.game.AttemptConflictException;
import hu.szozsak.game.GuessReader;
import hu.szozsak.match.Match.Entry;
import hu.szozsak.puzzle.NoAnswerWordsException;
import hu.szozsak.puzzle.PuzzleCalendar;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates matches and plays them. Every time comes from the injected clock. Join, start and the host's
 * lobby actions lock the match row, so nobody joins after the start and the player limit holds. The host
 * passes to the next player in join order when the host leaves or stops polling, except while the match
 * is played, when there is nothing for a host to do.
 */
@Service
public class MatchService {

	/** One reaction as clients receive it. Ids grow, so a client shows the ones above the largest id it has seen. */
	public record ReactionEvent(long id, String name, Reaction reaction) {
	}

	/** The match someone started to play again, and who hosts it. */
	public record Rematch(MatchCode code, String hostName) {
	}

	/**
	 * A match as it stands at one moment, with the reactions of the last {@link #REACTION_WINDOW}, oldest
	 * first, the follow-up match if there is one, and the rows the players still playing are typing.
	 */
	public record Snapshot(Match match, Instant now, List<ReactionEvent> reactions, Optional<Rematch> rematch,
			Map<PlayerId, List<String>> drafts) {

		public MatchStatus status() {
			return match.status(now);
		}
	}

	private record Stored(long id, Match match) {
	}

	private record Header(long id, Word answer, PlayerId host, Instant startedAt, MatchSettings settings) {
	}

	private record PlayerRow(PlayerId id, String displayName) {
	}

	private record AttemptRow(PlayerId player, Word guess, Instant at) {
	}

	private static final int CODE_TRIES = 20;
	static final Duration REACTION_GAP = Duration.ofMillis(500);
	static final Duration REACTION_WINDOW = Duration.ofSeconds(15);
	private static final int REACTIONS_SHOWN = 50;

	private final JdbcClient jdbc;
	private final GuessReader guesses;
	private final PuzzleCalendar calendar;
	private final Clock clock;
	private final MatchSettings defaults;
	private final int maxPlayers;
	private final int maxSpectators;
	private final MatchDrafts drafts;
	private final MatchPresence presence;

	MatchService(JdbcClient jdbc, GuessReader guesses, PuzzleCalendar calendar, Clock clock, MatchDrafts drafts,
			MatchPresence presence, @Value("${szozsak.match.time-limit}") Duration timeLimit,
			@Value("${szozsak.match.max-players}") int maxPlayers, @Value("${szozsak.match.max-spectators}") int maxSpectators) {
		this.jdbc = jdbc;
		this.guesses = guesses;
		this.calendar = calendar;
		this.clock = clock;
		this.defaults = new MatchSettings(timeLimit, Game.MAX_ATTEMPTS);
		this.maxPlayers = maxPlayers;
		this.maxSpectators = maxSpectators;
		this.drafts = drafts;
		this.presence = presence;
	}

	public int maxPlayers() {
		return maxPlayers;
	}

	/**
	 * Picks a free code and a word new to the host, which the start draws again for all the players, and
	 * the host joins. The instance is the Discord Activity instance the client says it is in, null for
	 * none. Nothing verifies it.
	 */
	@Transactional
	public Snapshot create(Player host, String instanceId) {
		Instant now = clock.instant();
		String instance = instanceId == null || instanceId.isBlank() ? null : instanceId.strip();
		return snapshot(insertMatch(host, now, instance, null, defaults), now);
	}

	/** Inserts a match with a free code, and the host joins it. {@code rematchOf} is the match this one follows, or null. */
	private MatchCode insertMatch(Player host, Instant now, String instance, Long rematchOf, MatchSettings settings) {
		long wordId = pickAnswerWord(List.of(host.id()));
		for (int tries = 0; tries < CODE_TRIES; tries++) {
			MatchCode code = MatchCode.random();
			Optional<Long> id = jdbc.sql("""
					insert into match (code, word_id, host_id, created_at, discord_instance_id, rematch_of,
						time_limit_seconds, max_attempts)
					values (:code, :word, :host, :now, :instance, :rematchOf, :timeLimit, :maxAttempts)
					on conflict (code) do nothing
					returning id
					""")
					.param("code", code.value())
					.param("word", wordId)
					.param("host", host.id().value())
					.param("now", utc(now))
					.param("instance", instance)
					.param("rematchOf", rematchOf)
					.param("timeLimit", settings.timeLimit().toSeconds())
					.param("maxAttempts", settings.maxAttempts())
					.query(Long.class)
					.optional();
			if (id.isPresent()) {
				addPlayer(id.get(), host, now);
				presence.seen(code, host.id(), now);
				return code;
			}
		}
		throw new IllegalStateException("No free match code after " + CODE_TRIES + " tries.");
	}

	/**
	 * Joins as a player while the match is in the lobby and as a spectator once it has started. Joining
	 * again keeps the role you have.
	 */
	@Transactional
	public Snapshot join(Player user, String typedCode) {
		Instant now = clock.instant();
		return joinLocked(user, require(typedCode, now, true), now);
	}

	private Snapshot joinLocked(Player user, Stored stored, Instant now) {
		Match match = stored.match();
		presence.seen(match.code(), user.id(), now);
		if (match.roleOf(user.id()).isPresent()) {
			return snapshot(handOver(stored, now), now);
		}
		if (kicked(stored.id(), user.id())) {
			throw new MatchRejectedException(KICKED);
		}
		if (match.startedAt() == null) {
			if (match.entries().size() >= maxPlayers) {
				throw new MatchRejectedException(MATCH_FULL);
			}
			addPlayer(stored.id(), user, now);
		} else {
			if (match.spectators().size() >= maxSpectators) {
				throw new MatchRejectedException(MATCH_FULL);
			}
			addSpectator(stored.id(), user, now);
		}
		return snapshot(handOver(find(match.code(), now, false).orElseThrow(), now), now);
	}

	/** Starts everyone's clock. Starting a match that has started changes nothing. */
	@Transactional
	public Snapshot start(Player user, String typedCode) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		Match match = stored.match();
		requireHost(user, match, now);
		if (match.startedAt() == null) {
			// The word is drawn again now that the players are known, so it is new to as many of them as possible.
			jdbc.sql("update match set started_at = :now, word_id = :word where id = :id")
					.param("word", pickAnswerWord(match.entries().stream().map(Match.Entry::id).toList()))
					.param("now", utc(now))
					.param("id", stored.id())
					.update();
			return snapshot(match.code(), now);
		}
		return snapshot(stored, now);
	}

	public Snapshot get(Player user, String typedCode) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, false);
		requireMember(user, stored);
		presence.seen(stored.match().code(), user.id(), now);
		return snapshot(handOver(stored, now), now);
	}

	/**
	 * The unfinished match the user's app closed on, so that it opens there again. Empty when they left
	 * that match themselves, or were kicked from it.
	 */
	public Optional<Snapshot> current(Player user) {
		Instant now = clock.instant();
		return presence.lastMatch(user.id(), now)
				.flatMap(code -> find(code, now, false))
				.filter(stored -> stored.match().roleOf(user.id()).isPresent())
				.filter(stored -> stored.match().status(now) != MatchStatus.FINISHED)
				.map(stored -> {
					presence.seen(stored.match().code(), user.id(), now);
					return snapshot(handOver(stored, now), now);
				});
	}

	/** Changes the lobby's settings. Only the host can, and only before the start. */
	@Transactional
	public Snapshot configure(Player user, String typedCode, MatchSettings settings) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		requireLobbyHost(user, stored.match(), now);
		jdbc.sql("update match set time_limit_seconds = :timeLimit, max_attempts = :maxAttempts where id = :id")
				.param("timeLimit", settings.timeLimit().toSeconds())
				.param("maxAttempts", settings.maxAttempts())
				.param("id", stored.id())
				.update();
		return snapshot(stored.match().code(), now);
	}

	/**
	 * Removes a player from the lobby for good: they cannot join this match again. Only the host can, and
	 * only before the start. Kicking someone who is not in the lobby changes nothing.
	 */
	@Transactional
	public Snapshot kick(Player user, String typedCode, String typedPlayer) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		Match match = stored.match();
		requireLobbyHost(user, match, now);
		Optional<PlayerId> target = playerId(typedPlayer).filter(id -> match.entry(id).isPresent());
		if (target.isEmpty()) {
			return snapshot(stored, now);
		}
		if (target.get().equals(match.host())) {
			throw new MatchRejectedException(CANNOT_KICK_HOST);
		}
		removePlayer(stored.id(), target.get());
		jdbc.sql("insert into match_kick (match_id, player_id) values (:match, :player) on conflict do nothing")
				.param("match", stored.id())
				.param("player", target.get().value())
				.update();
		return snapshot(match.code(), now);
	}

	/**
	 * Leaves the match's screen. Leaving the lobby gives up the seat, unless you are the last one in it.
	 * Once the match has started your board stays, since it is part of the result. A host who leaves
	 * hands the host on to the player who joined first among those still here.
	 */
	@Transactional
	public void leave(Player user, String typedCode) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		Match match = stored.match();
		if (match.roleOf(user.id()).isEmpty()) {
			return;
		}
		presence.left(match.code(), user.id());
		boolean seatGivenUp = match.status(now) == MatchStatus.LOBBY && match.entries().size() > 1;
		if (seatGivenUp) {
			if (match.host().equals(user.id())) {
				PlayerId next = match.successor(id -> presence.here(match.code(), id, now))
						.or(() -> match.successor(id -> !id.equals(user.id())))
						.orElseThrow();
				setHost(stored.id(), match.host(), next);
			}
			removePlayer(stored.id(), user.id());
			return;
		}
		handOver(stored, now);
	}

	/**
	 * Sends a reaction to everyone in the match. Any member can react at any time, but not twice within
	 * {@link #REACTION_GAP}. The match row is locked so two quick taps cannot both pass the check.
	 */
	@Transactional
	public Snapshot react(Player user, String typedCode, String emoji) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		requireMember(user, stored);
		presence.seen(stored.match().code(), user.id(), now);
		Reaction reaction = Reaction.parse(emoji).orElseThrow(() -> new MatchRejectedException(INVALID_REACTION));
		Optional<Instant> previous = jdbc.sql("""
				select created_at from match_reaction
				where player_id = :player
				order by id desc
				limit 1
				""")
				.param("player", user.id().value())
				.query((rs, row) -> instant(rs.getObject("created_at", OffsetDateTime.class)))
				.optional();
		if (previous.isPresent() && Duration.between(previous.get(), now).compareTo(REACTION_GAP) < 0) {
			throw new MatchRejectedException(TOO_MANY_REACTIONS);
		}
		jdbc.sql("""
				insert into match_reaction (match_id, player_id, emoji, created_at)
				values (:match, :player, :emoji, :now)
				""")
				.param("match", stored.id())
				.param("player", user.id().value())
				.param("emoji", reaction.emoji())
				.param("now", utc(now))
				.update();
		return snapshot(stored, now);
	}

	/**
	 * Plays one guess. Nothing is stored when the guess is rejected, so a rejected guess never uses up
	 * an attempt.
	 */
	public Snapshot play(Player user, String typedCode, Word tiles) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, false);
		Match match = stored.match();
		Entry entry = playing(user, match, now);
		presence.seen(match.code(), user.id(), now);
		Word guess = guesses.read(tiles, match.answer());
		Attempt attempt = entry.game().play(guess);
		try {
			jdbc.sql("""
					insert into match_attempt (match_id, player_id, attempt_no, letters, created_at)
					values (:match, :player, :number, :letters, :now)
					""")
					.param("match", stored.id())
					.param("player", user.id().value())
					.param("number", entry.game().attempts().size() + 1)
					.param("letters", attempt.guess().key())
					.param("now", utc(now))
					.update();
		} catch (DuplicateKeyException e) {
			throw new AttemptConflictException();
		}
		return snapshot(match.code(), now);
	}

	/**
	 * Shows the row the player is typing to the others. {@code row} is the attempt it is typed for, numbered
	 * from 0, so a draft that arrives after its row was played shows nothing. The letters are checked as
	 * Hungarian letters only: whether they make a word is the guess's business. Typing after your own game
	 * is over shows nothing.
	 */
	public void draft(Player user, String typedCode, int row, List<String> letters) {
		if (letters.size() > Word.LENGTH || !letters.stream().allMatch(letter -> Letter.fromText(letter).isPresent())) {
			throw new MatchRejectedException(INVALID_DRAFT);
		}
		Instant now = clock.instant();
		Match match = require(typedCode, now, false).match();
		Game game = playing(user, match, now).game();
		presence.seen(match.code(), user.id(), now);
		if (game.status() == GameStatus.IN_PROGRESS && game.attempts().size() == row) {
			drafts.put(match.code(), user.id(), row, letters);
		}
	}

	/** The caller's board in a match that is being played, or why there is none. */
	private static Entry playing(Player user, Match match, Instant now) {
		MatchRole role = match.roleOf(user.id()).orElseThrow(() -> new MatchRejectedException(NOT_IN_MATCH));
		if (role == MatchRole.SPECTATOR) {
			throw new MatchRejectedException(NOT_A_PLAYER);
		}
		switch (match.status(now)) {
			case LOBBY -> throw new MatchRejectedException(MATCH_NOT_STARTED);
			case FINISHED -> throw new MatchRejectedException(MATCH_OVER);
			case PLAYING -> {
			}
		}
		return match.entry(user.id()).orElseThrow();
	}

	/**
	 * One answer word for these players, never today's daily answer. A player has seen a word once they
	 * played or watched a started match with it. The pick prefers words none of them has seen, then
	 * words fewer of them have seen, then the ones seen longest ago, so nobody meets a word again before
	 * running out. Among those it draws at random weighted by frequency, like a weekday's daily puzzle:
	 * sorting by -ln(U)/weight and taking the first picks each word with probability proportional to
	 * its weight. An unknown frequency weighs 1e-6.
	 */
	private long pickAnswerWord(Collection<PlayerId> players) {
		return jdbc.sql("""
				select w.id from word w
				left join (
					select m.word_id, count(distinct seen.player_id) as viewers, max(m.started_at) as last_seen
					from (
						select match_id, player_id from match_player where player_id in (:players)
						union all
						select match_id, player_id from match_spectator where player_id in (:players)
					) seen
					join match m on m.id = seen.match_id and m.started_at is not null
					group by m.word_id
				) seen on seen.word_id = w.id
				where w.is_answer and w.deleted_at is null
					and not exists (select 1 from daily_puzzle p where p.puzzle_date = :today and p.word_id = w.id)
				order by coalesce(seen.viewers, 0), seen.last_seen nulls first,
					-ln(1 - random()) / coalesce(w.frequency, 1e-6)
				limit 1
				""")
				.param("players", players.stream().map(PlayerId::value).toList())
				.param("today", calendar.today())
				.query(Long.class)
				.optional()
				.orElseThrow(NoAnswerWordsException::new);
	}

	private void addPlayer(long matchId, Player user, Instant now) {
		jdbc.sql("""
				insert into match_player (match_id, player_id, display_name, joined_at)
				values (:match, :player, :name, :now)
				""")
				.param("match", matchId)
				.param("player", user.id().value())
				.param("name", user.displayName())
				.param("now", utc(now))
				.update();
	}

	/** Takes a seat back in the lobby. Nobody has played there yet, so the seat holds nothing else. */
	private void removePlayer(long matchId, PlayerId player) {
		jdbc.sql("delete from match_player where match_id = :match and player_id = :player")
				.param("match", matchId)
				.param("player", player.value())
				.update();
	}

	private boolean kicked(long matchId, PlayerId player) {
		return jdbc.sql("select exists (select 1 from match_kick where match_id = :match and player_id = :player)")
				.param("match", matchId)
				.param("player", player.value())
				.query(Boolean.class)
				.single();
	}

	private void requireMember(Player user, Stored stored) {
		if (stored.match().roleOf(user.id()).isEmpty()) {
			throw new MatchRejectedException(kicked(stored.id(), user.id()) ? KICKED : NOT_IN_MATCH);
		}
	}

	private void requireHost(Player user, Match match, Instant now) {
		if (!match.host().equals(user.id())) {
			throw new MatchRejectedException(NOT_HOST);
		}
		presence.seen(match.code(), user.id(), now);
	}

	private void requireLobbyHost(Player user, Match match, Instant now) {
		requireHost(user, match, now);
		if (match.status(now) != MatchStatus.LOBBY) {
			throw new MatchRejectedException(MATCH_STARTED);
		}
	}

	/**
	 * Passes the host on when the host is gone, to the player who joined first among those still here.
	 * Not while the match is played: a host has nothing to do then, and a short loss of connection
	 * should not cost the role. The update only applies if nobody passed the host on in the meantime.
	 */
	private Stored handOver(Stored stored, Instant now) {
		Match match = stored.match();
		if (match.status(now) == MatchStatus.PLAYING) {
			return stored;
		}
		Optional<PlayerId> next = match.successor(id -> presence.here(match.code(), id, now));
		if (next.isEmpty() || !setHost(stored.id(), match.host(), next.get())) {
			return stored;
		}
		return find(match.code(), now, false).orElseThrow();
	}

	private boolean setHost(long matchId, PlayerId from, PlayerId to) {
		return jdbc.sql("update match set host_id = :to where id = :id and host_id = :from")
				.param("to", to.value())
				.param("id", matchId)
				.param("from", from.value())
				.update() == 1;
	}

	private static Optional<PlayerId> playerId(String typed) {
		try {
			long value = Long.parseLong(typed);
			return value > 0 ? Optional.of(new PlayerId(value)) : Optional.empty();
		} catch (NumberFormatException e) {
			return Optional.empty();
		}
	}

	private void addSpectator(long matchId, Player user, Instant now) {
		jdbc.sql("""
				insert into match_spectator (match_id, player_id, display_name, joined_at)
				values (:match, :player, :name, :now)
				""")
				.param("match", matchId)
				.param("player", user.id().value())
				.param("name", user.displayName())
				.param("now", utc(now))
				.update();
	}

	/**
	 * Plays again with the same people. The host creates the follow-up, keeps hosting it, and it keeps the
	 * instance and the settings. Anyone else who asks before that is told to wait for the host, and joins
	 * the follow-up under the normal join rules once it exists. Nobody is added unasked. The old match's
	 * row is locked, and the unique rematch_of column backs that up: a match never has two follow-ups.
	 */
	@Transactional
	public Snapshot rematch(Player user, String typedCode) {
		Instant now = clock.instant();
		Stored old = require(typedCode, now, true);
		requireMember(user, old);
		if (old.match().status(now) != MatchStatus.FINISHED) {
			throw new MatchRejectedException(MATCH_NOT_FINISHED);
		}
		presence.seen(old.match().code(), user.id(), now);
		Optional<MatchCode> existing = followUpCode(old.id());
		if (existing.isPresent()) {
			return joinLocked(user, find(existing.get(), now, true).orElseThrow(), now);
		}
		if (!handOver(old, now).match().host().equals(user.id())) {
			throw new MatchRejectedException(WAITING_FOR_HOST);
		}
		String instance = jdbc.sql("select discord_instance_id from match where id = :id")
				.param("id", old.id())
				.query(String.class)
				.optional()
				.orElse(null);
		return snapshot(insertMatch(user, now, instance, old.id(), old.match().settings()), now);
	}

	private Optional<MatchCode> followUpCode(long matchId) {
		return jdbc.sql("select code from match where rematch_of = :id")
				.param("id", matchId)
				.query((rs, row) -> new MatchCode(rs.getString("code")))
				.optional();
	}

	private Snapshot snapshot(MatchCode code, Instant now) {
		return snapshot(find(code, now, false).orElseThrow(), now);
	}

	private Snapshot snapshot(Stored stored, Instant now) {
		return new Snapshot(stored.match(), now, reactions(stored.id(), now), rematch(stored.id()), drafts(stored.match(), now));
	}

	/** The rows being typed, while the match is played, by the players still playing. */
	private Map<PlayerId, List<String>> drafts(Match match, Instant now) {
		if (match.status(now) != MatchStatus.PLAYING) {
			return Map.of();
		}
		return match.entries().stream()
				.filter(entry -> entry.game().status() == GameStatus.IN_PROGRESS)
				.flatMap(entry -> drafts.get(match.code(), entry.id(), entry.game().attempts().size())
						.map(letters -> Map.entry(entry.id(), letters)).stream())
				.collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	/** The follow-up match and its host's name, once someone has started it. */
	private Optional<Rematch> rematch(long matchId) {
		return jdbc.sql("""
				select f.code, p.display_name
				from match f join match_player p on p.match_id = f.id and p.player_id = f.host_id
				where f.rematch_of = :id
				""")
				.param("id", matchId)
				.query((rs, row) -> new Rematch(new MatchCode(rs.getString("code")), rs.getString("display_name")))
				.optional();
	}

	/** The newest reactions of the window, oldest first. The sender's name is the one they joined with. */
	private List<ReactionEvent> reactions(long matchId, Instant now) {
		List<ReactionEvent> newestFirst = jdbc.sql("""
				select r.id, r.emoji,
					coalesce(
						(select p.display_name from match_player p where p.match_id = r.match_id and p.player_id = r.player_id),
						(select s.display_name from match_spectator s where s.match_id = r.match_id and s.player_id = r.player_id),
						(select a.display_name from player a where a.id = r.player_id),
						'Játékos'
					) as name
				from match_reaction r
				where r.match_id = :id and r.created_at > :since
				order by r.id desc
				limit :limit
				""")
				.param("id", matchId)
				.param("since", utc(now.minus(REACTION_WINDOW)))
				.param("limit", REACTIONS_SHOWN)
				.query((rs, row) -> new ReactionEvent(rs.getLong("id"), rs.getString("name"),
						Reaction.parse(rs.getString("emoji")).orElseThrow()))
				.list();
		return newestFirst.reversed();
	}

	/** Reads a match without a lock and without checking who asks. For listings that pick what to show. */
	Optional<Match> load(MatchCode code, Instant now) {
		return find(code, now, false).map(Stored::match);
	}

	/** A malformed code is a match that does not exist. */
	private Stored require(String typedCode, Instant now, boolean lock) {
		return MatchCode.parse(typedCode)
				.flatMap(code -> find(code, now, lock))
				.orElseThrow(() -> new MatchRejectedException(MATCH_NOT_FOUND));
	}

	/** Rebuilds each player's game from the stored attempts. The lock holds the match row until the transaction ends. */
	private Optional<Stored> find(MatchCode code, Instant now, boolean lock) {
		Optional<Header> header = jdbc.sql("""
				select m.id, w.letters, m.host_id, m.started_at, m.time_limit_seconds, m.max_attempts
				from match m join word w on w.id = m.word_id
				where m.code = :code
				""" + (lock ? "for update of m" : ""))
				.param("code", code.value())
				.query((rs, row) -> new Header(
						rs.getLong("id"),
						Word.parse(rs.getString("letters")),
						new PlayerId(rs.getLong("host_id")),
						instant(rs.getObject("started_at", OffsetDateTime.class)),
						new MatchSettings(Duration.ofSeconds(rs.getInt("time_limit_seconds")), rs.getInt("max_attempts"))))
				.optional();
		return header.map(h -> {
			List<PlayerRow> players = jdbc.sql("""
					select player_id, display_name from match_player
					where match_id = :id
					order by joined_at, player_id
					""")
					.param("id", h.id())
					.query((rs, row) -> new PlayerRow(new PlayerId(rs.getLong("player_id")), rs.getString("display_name")))
					.list();
			Map<PlayerId, List<AttemptRow>> attempts = jdbc.sql("""
					select player_id, letters, created_at from match_attempt
					where match_id = :id
					order by player_id, attempt_no
					""")
					.param("id", h.id())
					.query((rs, row) -> new AttemptRow(
							new PlayerId(rs.getLong("player_id")),
							Word.parse(rs.getString("letters")),
							instant(rs.getObject("created_at", OffsetDateTime.class))))
					.list().stream()
					.collect(Collectors.groupingBy(AttemptRow::player));
			List<Entry> entries = players.stream().map(player -> {
				List<AttemptRow> rows = attempts.getOrDefault(player.id(), List.of());
				Game game = Game.replay(h.answer(), rows.stream().map(AttemptRow::guess).toList(), h.settings().maxAttempts());
				return new Entry(player.id(), player.displayName(), game, rows.stream().map(AttemptRow::at).toList());
			}).toList();
			List<Match.Spectator> spectators = jdbc.sql("""
					select player_id, display_name from match_spectator
					where match_id = :id
					order by joined_at, player_id
					""")
					.param("id", h.id())
					.query((rs, row) -> new Match.Spectator(new PlayerId(rs.getLong("player_id")), rs.getString("display_name")))
					.list();
			return new Stored(h.id(), new Match(code, h.answer(), h.host(), h.startedAt(), h.settings(), entries, spectators));
		});
	}

	static OffsetDateTime utc(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

	private static Instant instant(OffsetDateTime time) {
		return time == null ? null : time.toInstant();
	}
}
