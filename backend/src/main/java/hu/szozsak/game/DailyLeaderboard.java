package hu.szozsak.game;

import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.PlayerStats;
import hu.szozsak.leaderboard.Standings;
import hu.szozsak.account.Accounts;
import hu.szozsak.puzzle.PuzzleCalendar;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Everyone's daily record, ranked: more days won first, then fewer guesses per won day. Players equal on
 * both share a place. Today counts once it is decided, so the board never hints at today's answer.
 */
@Component
class DailyLeaderboard {

	/** {@code averageAttempts} is guesses per won day, rounded to two decimals, and null with no win. */
	record Entry(int place, String name, boolean you, int wins, int played, Double averageAttempts, int currentStreak) {
	}

	private record Row(PlayerId player, String name, PlayerStats stats, int winningAttempts) {

		int wins() {
			return stats.wins();
		}

		/** Compares guesses per win without rounding. */
		static int compareAverage(Row a, Row b) {
			return Long.compare((long) a.winningAttempts * b.wins(), (long) b.winningAttempts * a.wins());
		}
	}

	private static final Comparator<Row> ORDER = Comparator.comparingInt(Row::wins).reversed()
			.thenComparing(Row::compareAverage)
			.thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER)
			.thenComparingLong(row -> row.player().value());

	private final DailyResults results;
	private final Accounts accounts;
	private final PuzzleCalendar calendar;

	DailyLeaderboard(DailyResults results, Accounts accounts, PuzzleCalendar calendar) {
		this.results = results;
		this.accounts = accounts;
		this.calendar = calendar;
	}

	Standings<Entry> standings(PlayerId caller) {
		LocalDate today = calendar.today();
		Map<PlayerId, List<DailyResults.PlayerDay>> byPlayer = results.everyone().stream()
				.collect(Collectors.groupingBy(DailyResults.PlayerDay::player));
		Map<PlayerId, String> names = accounts.names(byPlayer.keySet());
		List<Row> rows = byPlayer.entrySet().stream()
				.filter(days -> names.containsKey(days.getKey()))
				.map(days -> new Row(
						days.getKey(),
						names.get(days.getKey()),
						PlayerStats.of(days.getValue().stream().map(DailyResults.PlayerDay::result).toList(), today),
						days.getValue().stream().filter(day -> day.result().won()).mapToInt(DailyResults.PlayerDay::attempts).sum()))
				.sorted(ORDER)
				.toList();
		return Standings.of(rows,
				(a, b) -> a.wins() == b.wins() && Row.compareAverage(a, b) == 0,
				row -> row.player().equals(caller),
				(row, place) -> new Entry(place, row.name(), row.player().equals(caller), row.wins(), row.stats().played(),
						row.wins() == 0 ? null : Math.round(100.0 * row.winningAttempts() / row.wins()) / 100.0,
						row.stats().currentStreak()));
	}
}
