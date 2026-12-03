package hu.szozsak.puzzle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class PuzzleCalendarTest {

	private static final ZoneId BUDAPEST = ZoneId.of("Europe/Budapest");
	private static final LocalDate LAUNCH = LocalDate.of(2026, 12, 1);

	private static PuzzleCalendar at(String instant) {
		return new PuzzleCalendar(Clock.fixed(Instant.parse(instant), BUDAPEST), LAUNCH);
	}

	@Test
	void theDayChangesAtBudapestMidnightInWinter() {
		assertThat(at("2026-12-03T22:59:59Z").today()).isEqualTo(LocalDate.of(2026, 12, 3));
		assertThat(at("2026-12-03T23:00:00Z").today()).isEqualTo(LocalDate.of(2026, 12, 4));
	}

	@Test
	void theDayChangesAtBudapestMidnightInSummer() {
		assertThat(at("2027-07-01T21:59:59Z").today()).isEqualTo(LocalDate.of(2027, 7, 1));
		assertThat(at("2027-07-01T22:00:00Z").today()).isEqualTo(LocalDate.of(2027, 7, 2));
	}

	@Test
	void theLaunchDateIsPuzzleOne() {
		PuzzleCalendar calendar = at("2026-12-03T12:00:00Z");
		assertThat(calendar.number(LAUNCH)).isEqualTo(1);
		assertThat(calendar.number(LocalDate.of(2026, 12, 3))).isEqualTo(3);
		assertThat(calendar.number(LocalDate.of(2027, 12, 1))).isEqualTo(366);
	}

	@Test
	void aPuzzleNumberMapsBackToItsDate() {
		PuzzleCalendar calendar = at("2026-12-03T12:00:00Z");
		assertThat(calendar.date(1)).isEqualTo(LAUNCH);
		assertThat(calendar.date(366)).isEqualTo(LocalDate.of(2027, 12, 1));
		assertThat(calendar.number(calendar.date(42))).isEqualTo(42);
	}
}
