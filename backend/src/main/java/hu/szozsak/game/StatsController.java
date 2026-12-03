package hu.szozsak.game;

import hu.szozsak.domain.DayResult;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.PlayerStats;
import hu.szozsak.puzzle.PuzzleCalendar;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class StatsController {

	record StatsView(int played, int wins, int winRate, int currentStreak, int longestStreak) {
	}

	private record DayRow(LocalDate date, boolean won, int attempts) {
	}

	private final JdbcClient jdbc;
	private final PuzzleCalendar calendar;

	StatsController(JdbcClient jdbc, PuzzleCalendar calendar) {
		this.jdbc = jdbc;
		this.calendar = calendar;
	}

	@GetMapping("/api/stats")
	StatsView stats(@AuthenticationPrincipal DiscordUserId player) {
		LocalDate today = calendar.today();
		// A day is won when a guess has the answer's letters. It is finished when won, after the last
		// attempt, or once the day is over.
		List<DayResult> days = jdbc.sql("""
				select a.puzzle_date, bool_or(a.letters = w.letters) as won, count(*) as attempts
				from attempt a
				join daily_puzzle p on p.puzzle_date = a.puzzle_date
				join word w on w.id = p.word_id
				where a.discord_user_id = :player
				group by a.puzzle_date
				""")
				.param("player", player.snowflake())
				.query((rs, row) -> new DayRow(rs.getObject("puzzle_date", LocalDate.class), rs.getBoolean("won"), rs.getInt("attempts")))
				.list().stream()
				.filter(day -> day.won() || day.attempts() >= Game.MAX_ATTEMPTS || day.date().isBefore(today))
				.map(day -> new DayResult(day.date(), day.won()))
				.toList();
		PlayerStats stats = PlayerStats.of(days, today);
		return new StatsView(stats.played(), stats.wins(), stats.winRate(), stats.currentStreak(), stats.longestStreak());
	}
}
