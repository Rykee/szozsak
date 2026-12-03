package hu.szozsak.puzzle;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Maps instants to puzzle days in the configured zone. Puzzle 1 is the launch date. */
public record PuzzleCalendar(Clock clock, LocalDate launchDate) {

	public LocalDate today() {
		return LocalDate.now(clock);
	}

	public int number(LocalDate date) {
		return Math.toIntExact(ChronoUnit.DAYS.between(launchDate, date) + 1);
	}

	/** The day of a puzzle number, the inverse of {@link #number}. */
	public LocalDate date(int number) {
		return launchDate.plusDays(number - 1L);
	}
}
