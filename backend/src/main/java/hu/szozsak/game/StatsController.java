package hu.szozsak.game;

import hu.szozsak.domain.DiscordUser;
import hu.szozsak.domain.PlayerStats;
import hu.szozsak.leaderboard.Standings;
import hu.szozsak.puzzle.PuzzleCalendar;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class StatsController {

	record StatsView(int played, int wins, int winRate, int currentStreak, int longestStreak) {
	}

	private final DailyResults results;
	private final DailyLeaderboard leaderboard;
	private final PuzzleCalendar calendar;

	StatsController(DailyResults results, DailyLeaderboard leaderboard, PuzzleCalendar calendar) {
		this.results = results;
		this.leaderboard = leaderboard;
		this.calendar = calendar;
	}

	@GetMapping("/api/stats")
	StatsView stats(@AuthenticationPrincipal DiscordUser user) {
		PlayerStats stats = PlayerStats.of(
				results.of(user.id()).stream().map(DailyResults.PlayerDay::result).toList(), calendar.today());
		return new StatsView(stats.played(), stats.wins(), stats.winRate(), stats.currentStreak(), stats.longestStreak());
	}

	@GetMapping("/api/leaderboard/daily")
	Standings<DailyLeaderboard.Entry> leaderboard(@AuthenticationPrincipal DiscordUser user) {
		return leaderboard.standings(user.id());
	}
}
