package hu.szozsak.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlayerStatsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

	/** Builds days ending yesterday (or today), from a string like "WWLW" where the last letter is the latest. */
	private static List<DayResult> days(String results, LocalDate last) {
		List<DayResult> days = new ArrayList<>();
		for (int i = 0; i < results.length(); i++) {
			char result = results.charAt(results.length() - 1 - i);
			if (result != '-') {
				days.add(new DayResult(last.minusDays(i), result == 'W'));
			}
		}
		return days;
	}

	@Test
	void noGamesIsAllZero() {
		assertThat(PlayerStats.of(List.of(), TODAY)).isEqualTo(new PlayerStats(0, 0, 0, 0));
		assertThat(new PlayerStats(0, 0, 0, 0).winRate()).isZero();
	}

	@Test
	void winRateRounds() {
		PlayerStats stats = PlayerStats.of(days("WWL", TODAY), TODAY);
		assertThat(stats.played()).isEqualTo(3);
		assertThat(stats.winRate()).isEqualTo(67);
	}

	@Test
	void theStreakCountsFromYesterdayWhileTodayIsUnfinished() {
		PlayerStats stats = PlayerStats.of(days("LWWW", TODAY.minusDays(1)), TODAY);
		assertThat(stats.currentStreak()).isEqualTo(3);
		assertThat(stats.longestStreak()).isEqualTo(3);
	}

	@Test
	void winningTodayExtendsTheStreak() {
		assertThat(PlayerStats.of(days("WWW", TODAY), TODAY).currentStreak()).isEqualTo(3);
	}

	@Test
	void losingTodayEndsTheStreak() {
		PlayerStats stats = PlayerStats.of(days("WWWL", TODAY), TODAY);
		assertThat(stats.currentStreak()).isZero();
		assertThat(stats.longestStreak()).isEqualTo(3);
	}

	@Test
	void aMissedDayEndsTheStreak() {
		PlayerStats stats = PlayerStats.of(days("WWW-WW", TODAY.minusDays(1)), TODAY);
		assertThat(stats.currentStreak()).isEqualTo(2);
		assertThat(stats.longestStreak()).isEqualTo(3);
	}

	@Test
	void missingYesterdayMeansNoCurrentStreak() {
		assertThat(PlayerStats.of(days("WWW", TODAY.minusDays(2)), TODAY).currentStreak()).isZero();
	}
}
