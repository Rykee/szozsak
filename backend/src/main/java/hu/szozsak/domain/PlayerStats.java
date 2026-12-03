package hu.szozsak.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A player's record. A streak is a run of consecutive days, each won. The current streak counts back
 * from today if today is won, or from yesterday while today is unfinished.
 */
public record PlayerStats(int played, int wins, int currentStreak, int longestStreak) {

	/** Wins as a whole percentage of played games, or 0 with no games. */
	public int winRate() {
		return played == 0 ? 0 : Math.round(100f * wins / played);
	}

	/** Computes the record from the finished days. Today appears only if it is finished. */
	public static PlayerStats of(List<DayResult> days, LocalDate today) {
		List<DayResult> sorted = days.stream().sorted(Comparator.comparing(DayResult::date)).toList();
		Set<LocalDate> won = sorted.stream().filter(DayResult::won).map(DayResult::date).collect(Collectors.toSet());
		int longest = 0;
		int run = 0;
		LocalDate previous = null;
		for (DayResult day : sorted) {
			boolean continues = previous != null && day.date().equals(previous.plusDays(1));
			run = day.won() ? (continues ? run + 1 : 1) : 0;
			longest = Math.max(longest, run);
			previous = day.won() ? day.date() : null;
		}
		boolean todayLost = sorted.stream().anyMatch(day -> day.date().equals(today) && !day.won());
		int current = 0;
		if (!todayLost) {
			for (LocalDate day = won.contains(today) ? today : today.minusDays(1); won.contains(day); day = day.minusDays(1)) {
				current++;
			}
		}
		return new PlayerStats(sorted.size(), won.size(), current, longest);
	}
}
