package hu.szozsak.match;

import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Word;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * One multiplayer match: everyone plays the same answer. {@code startedAt} is null while the match
 * is in the lobby. Entries are the players and spectators the people who joined after the start to
 * watch, both in join order. The status and the ranking are derived from the entries, the start and
 * the clock, never stored.
 */
public record Match(MatchCode code, Word answer, PlayerId host, Instant startedAt, MatchSettings settings,
		List<Entry> entries, List<Spectator> spectators) {

	/** Someone who joined after the start to watch. Spectators do not play and are not ranked. */
	public record Spectator(PlayerId id, String displayName) {
	}

	/** One player's board, with the time of each attempt. */
	public record Entry(PlayerId id, String displayName, Game game, List<Instant> attemptTimes) {

		public Entry {
			attemptTimes = List.copyOf(attemptTimes);
			if (attemptTimes.size() != game.attempts().size()) {
				throw new IllegalArgumentException("Every attempt needs a time.");
			}
		}

		public boolean solved() {
			return game.status() == GameStatus.WON;
		}
	}

	/** A player's place in the final ranking. The place is null for a player who did not solve it. */
	public record Standing(Entry entry, Integer place) {
	}

	public Match {
		entries = List.copyOf(entries);
		spectators = List.copyOf(spectators);
		if (entries.stream().noneMatch(entry -> entry.id().equals(host))) {
			throw new IllegalArgumentException("The host plays in the match.");
		}
		if (entries.stream().map(Entry::id).distinct().count() != entries.size()) {
			throw new IllegalArgumentException("A player joins once.");
		}
		if (startedAt == null && !spectators.isEmpty()) {
			throw new IllegalArgumentException("Nobody watches before the start.");
		}
		var members = Stream.concat(entries.stream().map(Entry::id), spectators.stream().map(Spectator::id));
		if (members.distinct().count() != entries.size() + spectators.size()) {
			throw new IllegalArgumentException("Everyone belongs to the match once.");
		}
		for (Entry entry : entries) {
			if (!entry.game().answer().equals(answer)) {
				throw new IllegalArgumentException("Every board has the match's answer.");
			}
			if (entry.game().maxAttempts() != settings.maxAttempts()) {
				throw new IllegalArgumentException("Every board has the match's attempt limit.");
			}
			if (startedAt == null && !entry.attemptTimes().isEmpty()) {
				throw new IllegalArgumentException("Nobody plays before the start.");
			}
		}
	}

	public MatchStatus status(Instant now) {
		if (startedAt == null) {
			return MatchStatus.LOBBY;
		}
		boolean everyoneDone = entries.stream().noneMatch(entry -> entry.game().status() == GameStatus.IN_PROGRESS);
		boolean timeUp = !now.isBefore(startedAt.plus(settings.timeLimit()));
		return everyoneDone || timeUp ? MatchStatus.FINISHED : MatchStatus.PLAYING;
	}

	/** Time left to play: empty in the lobby, zero once finished. */
	public Optional<Duration> remaining(Instant now) {
		return switch (status(now)) {
			case LOBBY -> Optional.empty();
			case FINISHED -> Optional.of(Duration.ZERO);
			case PLAYING -> Optional.of(Duration.between(now, startedAt.plus(settings.timeLimit())));
		};
	}

	/**
	 * Who takes over as host when the host is gone: the player who joined first among those still here.
	 * Empty while the host is here, or when no other player is.
	 */
	public Optional<PlayerId> successor(Predicate<PlayerId> here) {
		if (here.test(host)) {
			return Optional.empty();
		}
		return entries.stream().map(Entry::id).filter(id -> !id.equals(host)).filter(here).findFirst();
	}

	public Optional<Entry> entry(PlayerId player) {
		return entries.stream().filter(entry -> entry.id().equals(player)).findFirst();
	}

	public Optional<MatchRole> roleOf(PlayerId member) {
		if (entry(member).isPresent()) {
			return Optional.of(MatchRole.PLAYER);
		}
		return spectators.stream().anyMatch(spectator -> spectator.id().equals(member))
				? Optional.of(MatchRole.SPECTATOR)
				: Optional.empty();
	}

	/**
	 * Whether the member sees everyone's real boards and the answer. This is the one rule behind every
	 * letter and the answer a view shows. A player still playing sees colors only. A player whose game
	 * is over, a spectator, and every member once the match is finished see all. A stranger sees nothing.
	 */
	public boolean seesAll(PlayerId member, Instant now) {
		Optional<MatchRole> role = roleOf(member);
		if (role.isEmpty()) {
			return false;
		}
		if (role.get() == MatchRole.SPECTATOR || status(now) == MatchStatus.FINISHED) {
			return true;
		}
		return entry(member).orElseThrow().game().status() != GameStatus.IN_PROGRESS;
	}

	/** How long after the start the player's winning attempt came, empty for a player who has not solved it. */
	public Optional<Duration> solvedIn(Entry entry) {
		return entry.solved() ? Optional.of(Duration.between(startedAt, entry.attemptTimes().getLast())) : Optional.empty();
	}

	/**
	 * Solved players first: fewer attempts win, then the faster solve. Players equal on both share a
	 * place, and the next place skips as many as shared (1, 1, 3). Unsolved players follow in join
	 * order with no place.
	 */
	public List<Standing> ranking() {
		List<Entry> solved = entries.stream()
				.filter(Entry::solved)
				.sorted(Comparator.<Entry>comparingInt(entry -> entry.game().attempts().size())
						.thenComparing(entry -> solvedIn(entry).orElseThrow()))
				.toList();
		var standings = new ArrayList<Standing>();
		for (int i = 0; i < solved.size(); i++) {
			Entry entry = solved.get(i);
			boolean tiedWithPrevious = i > 0 && sameResult(solved.get(i - 1), entry);
			int place = tiedWithPrevious ? standings.get(i - 1).place() : i + 1;
			standings.add(new Standing(entry, place));
		}
		entries.stream().filter(entry -> !entry.solved()).forEach(entry -> standings.add(new Standing(entry, null)));
		return List.copyOf(standings);
	}

	private boolean sameResult(Entry a, Entry b) {
		return a.game().attempts().size() == b.game().attempts().size() && solvedIn(a).equals(solvedIn(b));
	}
}
