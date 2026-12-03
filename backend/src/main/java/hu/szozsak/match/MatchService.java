package hu.szozsak.match;

import static hu.szozsak.match.MatchRejectedException.Reason.INVALID_DRAFT;
import static hu.szozsak.match.MatchRejectedException.Reason.INVALID_REACTION;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_FULL;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_FINISHED;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_FOUND;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_NOT_STARTED;
import static hu.szozsak.match.MatchRejectedException.Reason.MATCH_OVER;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_A_PLAYER;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_HOST;
import static hu.szozsak.match.MatchRejectedException.Reason.NOT_IN_MATCH;
import static hu.szozsak.match.MatchRejectedException.Reason.TOO_MANY_REACTIONS;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.DiscordUser;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Word;
import hu.szozsak.game.AttemptConflictException;
import hu.szozsak.game.GuessReader;
import hu.szozsak.match.Match.Entry;
import hu.szozsak.player.Players;
import hu.szozsak.puzzle.NoAnswerWordsException;
import hu.szozsak.puzzle.PuzzleCalendar;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
 * Creates matches and plays them. Every time comes from the injected clock. Join and start lock the
 * match row, so nobody joins after the start and the player limit holds.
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
			Map<DiscordUserId, List<String>> drafts) {

		public MatchStatus status() {
			return match.status(now);
		}
	}

	private record Stored(long id, Match match) {
	}

	private record Header(long id, Word answer, DiscordUserId host, Instant startedAt) {
	}

	private record PlayerRow(DiscordUserId id, String displayName) {
	}

	private record AttemptRow(DiscordUserId player, Word guess, Instant at) {
	}

	private static final int CODE_TRIES = 20;
	static final Duration REACTION_GAP = Duration.ofMillis(500);
	static final Duration REACTION_WINDOW = Duration.ofSeconds(15);
	private static final int REACTIONS_SHOWN = 50;

	private final JdbcClient jdbc;
	private final GuessReader guesses;
	private final PuzzleCalendar calendar;
	private final Clock clock;
	private final Duration timeLimit;
	private final int maxPlayers;
	private final int maxSpectators;
	private final Players players;
	private final MatchDrafts drafts;

	MatchService(JdbcClient jdbc, GuessReader guesses, PuzzleCalendar calendar, Clock clock, Players players, MatchDrafts drafts,
			@Value("${szozsak.match.time-limit}") Duration timeLimit, @Value("${szozsak.match.max-players}") int maxPlayers,
			@Value("${szozsak.match.max-spectators}") int maxSpectators) {
		this.jdbc = jdbc;
		this.guesses = guesses;
		this.calendar = calendar;
		this.clock = clock;
		this.timeLimit = timeLimit;
		this.maxPlayers = maxPlayers;
		this.maxSpectators = maxSpectators;
		this.players = players;
		this.drafts = drafts;
	}

	public int maxPlayers() {
		return maxPlayers;
	}

	/**
	 * Picks the answer and a free code, and the host joins. The instance is the Discord Activity
	 * instance the client says it is in, null for none. Nothing verifies it.
	 */
	@Transactional
	public Snapshot create(DiscordUser host, String instanceId) {
		Instant now = clock.instant();
		String instance = instanceId == null || instanceId.isBlank() ? null : instanceId.strip();
		return snapshot(insertMatch(host, now, instance, null), now);
	}

	/** Inserts a match with a free code, and the host joins it. {@code rematchOf} is the match this one follows, or null. */
	private MatchCode insertMatch(DiscordUser host, Instant now, String instance, Long rematchOf) {
		long wordId = pickAnswerWord();
		for (int tries = 0; tries < CODE_TRIES; tries++) {
			MatchCode code = MatchCode.random();
			Optional<Long> id = jdbc.sql("""
					insert into match (code, word_id, host_id, created_at, discord_instance_id, rematch_of)
					values (:code, :word, :host, :now, :instance, :rematchOf)
					on conflict (code) do nothing
					returning id
					""")
					.param("code", code.value())
					.param("word", wordId)
					.param("host", host.id().snowflake())
					.param("now", utc(now))
					.param("instance", instance)
					.param("rematchOf", rematchOf)
					.query(Long.class)
					.optional();
			if (id.isPresent()) {
				addPlayer(id.get(), host, now);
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
	public Snapshot join(DiscordUser user, String typedCode) {
		Instant now = clock.instant();
		return joinLocked(user, require(typedCode, now, true), now);
	}

	private Snapshot joinLocked(DiscordUser user, Stored stored, Instant now) {
		Match match = stored.match();
		if (match.roleOf(user.id()).isPresent()) {
			return snapshot(stored, now);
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
		return snapshot(match.code(), now);
	}

	/** Starts everyone's clock. Starting a match that has started changes nothing. */
	@Transactional
	public Snapshot start(DiscordUser user, String typedCode) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		Match match = stored.match();
		if (!match.host().equals(user.id())) {
			throw new MatchRejectedException(NOT_HOST);
		}
		if (match.startedAt() == null) {
			jdbc.sql("update match set started_at = :now where id = :id")
					.param("now", utc(now))
					.param("id", stored.id())
					.update();
			return snapshot(match.code(), now);
		}
		return snapshot(stored, now);
	}

	public Snapshot get(DiscordUser user, String typedCode) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, false);
		if (stored.match().roleOf(user.id()).isEmpty()) {
			throw new MatchRejectedException(NOT_IN_MATCH);
		}
		return snapshot(stored, now);
	}

	/**
	 * Sends a reaction to everyone in the match. Any member can react at any time, but not twice within
	 * {@link #REACTION_GAP}. The match row is locked so two quick taps cannot both pass the check.
	 */
	@Transactional
	public Snapshot react(DiscordUser user, String typedCode, String emoji) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, true);
		if (stored.match().roleOf(user.id()).isEmpty()) {
			throw new MatchRejectedException(NOT_IN_MATCH);
		}
		Reaction reaction = Reaction.parse(emoji).orElseThrow(() -> new MatchRejectedException(INVALID_REACTION));
		Optional<Instant> previous = jdbc.sql("""
				select created_at from match_reaction
				where discord_user_id = :player
				order by id desc
				limit 1
				""")
				.param("player", user.id().snowflake())
				.query((rs, row) -> instant(rs.getObject("created_at", OffsetDateTime.class)))
				.optional();
		if (previous.isPresent() && Duration.between(previous.get(), now).compareTo(REACTION_GAP) < 0) {
			throw new MatchRejectedException(TOO_MANY_REACTIONS);
		}
		jdbc.sql("""
				insert into match_reaction (match_id, discord_user_id, emoji, created_at)
				values (:match, :player, :emoji, :now)
				""")
				.param("match", stored.id())
				.param("player", user.id().snowflake())
				.param("emoji", reaction.emoji())
				.param("now", utc(now))
				.update();
		return snapshot(stored, now);
	}

	/**
	 * Plays one guess. Nothing is stored when the guess is rejected, so a rejected guess never uses up
	 * an attempt.
	 */
	public Snapshot play(DiscordUser user, String typedCode, Word tiles) {
		Instant now = clock.instant();
		Stored stored = require(typedCode, now, false);
		Match match = stored.match();
		Entry entry = playing(user, match, now);
		Word guess = guesses.read(tiles, match.answer());
		Attempt attempt = entry.game().play(guess);
		try {
			jdbc.sql("""
					insert into match_attempt (match_id, discord_user_id, attempt_no, letters, created_at)
					values (:match, :player, :number, :letters, :now)
					""")
					.param("match", stored.id())
					.param("player", user.id().snowflake())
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
	public void draft(DiscordUser user, String typedCode, int row, List<String> letters) {
		if (letters.size() > Word.LENGTH || !letters.stream().allMatch(letter -> Letter.fromText(letter).isPresent())) {
			throw new MatchRejectedException(INVALID_DRAFT);
		}
		Instant now = clock.instant();
		Match match = require(typedCode, now, false).match();
		Game game = playing(user, match, now).game();
		if (game.status() == GameStatus.IN_PROGRESS && game.attempts().size() == row) {
			drafts.put(match.code(), user.id(), row, letters);
		}
	}

	/** The caller's board in a match that is being played, or why there is none. */
	private static Entry playing(DiscordUser user, Match match, Instant now) {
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
	 * One answer word, drawn at random weighted by frequency like a weekday's daily puzzle, but never
	 * today's daily answer: sorting by -ln(U)/weight and taking the first picks each word with
	 * probability proportional to its weight. An unknown frequency weighs 1e-6.
	 */
	private long pickAnswerWord() {
		return jdbc.sql("""
				select w.id from word w
				where w.is_answer and w.deleted_at is null
					and not exists (select 1 from daily_puzzle p where p.puzzle_date = :today and p.word_id = w.id)
				order by -ln(1 - random()) / coalesce(w.frequency, 1e-6)
				limit 1
				""")
				.param("today", calendar.today())
				.query(Long.class)
				.optional()
				.orElseThrow(NoAnswerWordsException::new);
	}

	private void addPlayer(long matchId, DiscordUser user, Instant now) {
		players.remember(user);
		jdbc.sql("""
				insert into match_player (match_id, discord_user_id, display_name, joined_at)
				values (:match, :player, :name, :now)
				""")
				.param("match", matchId)
				.param("player", user.id().snowflake())
				.param("name", user.displayName())
				.param("now", utc(now))
				.update();
	}

	private void addSpectator(long matchId, DiscordUser user, Instant now) {
		jdbc.sql("""
				insert into match_spectator (match_id, discord_user_id, display_name, joined_at)
				values (:match, :player, :name, :now)
				""")
				.param("match", matchId)
				.param("player", user.id().snowflake())
				.param("name", user.displayName())
				.param("now", utc(now))
				.update();
	}

	/**
	 * Plays again with the same people. The first member to ask creates the follow-up and hosts it, in
	 * the same instance. Everyone after joins it under the normal join rules. Nobody is added unasked.
	 * The old match's row is locked, and the unique rematch_of column backs that up: a match never has
	 * two follow-ups.
	 */
	@Transactional
	public Snapshot rematch(DiscordUser user, String typedCode) {
		Instant now = clock.instant();
		Stored old = require(typedCode, now, true);
		if (old.match().roleOf(user.id()).isEmpty()) {
			throw new MatchRejectedException(NOT_IN_MATCH);
		}
		if (old.match().status(now) != MatchStatus.FINISHED) {
			throw new MatchRejectedException(MATCH_NOT_FINISHED);
		}
		Optional<MatchCode> existing = followUpCode(old.id());
		if (existing.isPresent()) {
			return joinLocked(user, find(existing.get(), now, true).orElseThrow(), now);
		}
		String instance = jdbc.sql("select discord_instance_id from match where id = :id")
				.param("id", old.id())
				.query(String.class)
				.optional()
				.orElse(null);
		return snapshot(insertMatch(user, now, instance, old.id()), now);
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
	private Map<DiscordUserId, List<String>> drafts(Match match, Instant now) {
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
				from match f join match_player p on p.match_id = f.id and p.discord_user_id = f.host_id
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
						(select p.display_name from match_player p where p.match_id = r.match_id and p.discord_user_id = r.discord_user_id),
						(select s.display_name from match_spectator s where s.match_id = r.match_id and s.discord_user_id = r.discord_user_id)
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
				select m.id, w.letters, m.host_id, m.started_at
				from match m join word w on w.id = m.word_id
				where m.code = :code
				""" + (lock ? "for update of m" : ""))
				.param("code", code.value())
				.query((rs, row) -> new Header(
						rs.getLong("id"),
						Word.parse(rs.getString("letters")),
						new DiscordUserId(rs.getLong("host_id")),
						instant(rs.getObject("started_at", OffsetDateTime.class))))
				.optional();
		return header.map(h -> {
			List<PlayerRow> players = jdbc.sql("""
					select discord_user_id, display_name from match_player
					where match_id = :id
					order by joined_at, discord_user_id
					""")
					.param("id", h.id())
					.query((rs, row) -> new PlayerRow(new DiscordUserId(rs.getLong("discord_user_id")), rs.getString("display_name")))
					.list();
			Map<DiscordUserId, List<AttemptRow>> attempts = jdbc.sql("""
					select discord_user_id, letters, created_at from match_attempt
					where match_id = :id
					order by discord_user_id, attempt_no
					""")
					.param("id", h.id())
					.query((rs, row) -> new AttemptRow(
							new DiscordUserId(rs.getLong("discord_user_id")),
							Word.parse(rs.getString("letters")),
							instant(rs.getObject("created_at", OffsetDateTime.class))))
					.list().stream()
					.collect(Collectors.groupingBy(AttemptRow::player));
			List<Entry> entries = players.stream().map(player -> {
				List<AttemptRow> rows = attempts.getOrDefault(player.id(), List.of());
				Game game = Game.replay(h.answer(), rows.stream().map(AttemptRow::guess).toList());
				return new Entry(player.id(), player.displayName(), game, rows.stream().map(AttemptRow::at).toList());
			}).toList();
			List<Match.Spectator> spectators = jdbc.sql("""
					select discord_user_id, display_name from match_spectator
					where match_id = :id
					order by joined_at, discord_user_id
					""")
					.param("id", h.id())
					.query((rs, row) -> new Match.Spectator(new DiscordUserId(rs.getLong("discord_user_id")), rs.getString("display_name")))
					.list();
			return new Stored(h.id(), new Match(code, h.answer(), h.host(), h.startedAt(), timeLimit, entries, spectators));
		});
	}

	static OffsetDateTime utc(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

	private static Instant instant(OffsetDateTime time) {
		return time == null ? null : time.toInstant();
	}
}
