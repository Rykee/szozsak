package hu.szozsak.game;

import hu.szozsak.domain.DayResult;
import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.Game;
import hu.szozsak.puzzle.PuzzleCalendar;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The finished daily games. A day is won when a guess has the answer's letters. It is finished when won,
 * after the last attempt, or once the day is over, so today shows only once it is decided.
 */
@Component
class DailyResults {

	/** One finished day of one player, with the number of guesses that day. */
	record PlayerDay(PlayerId player, DayResult result, int attempts) {
	}

	private final JdbcClient jdbc;
	private final PuzzleCalendar calendar;

	DailyResults(JdbcClient jdbc, PuzzleCalendar calendar) {
		this.jdbc = jdbc;
		this.calendar = calendar;
	}

	List<PlayerDay> of(PlayerId player) {
		return finished("where a.player_id = :player", player.value());
	}

	List<PlayerDay> everyone() {
		return finished("", null);
	}

	private List<PlayerDay> finished(String where, Long player) {
		LocalDate today = calendar.today();
		var query = jdbc.sql("""
				select a.player_id, a.puzzle_date, bool_or(a.letters = w.letters) as won, count(*) as attempts
				from attempt a
				join daily_puzzle p on p.puzzle_date = a.puzzle_date
				join word w on w.id = p.word_id
				%s
				group by a.player_id, a.puzzle_date
				""".formatted(where));
		if (player != null) {
			query = query.param("player", player);
		}
		return query
				.query((rs, row) -> new PlayerDay(
						new PlayerId(rs.getLong("player_id")),
						new DayResult(rs.getObject("puzzle_date", LocalDate.class), rs.getBoolean("won")),
						rs.getInt("attempts")))
				.list().stream()
				.filter(day -> day.result().won() || day.attempts() >= Game.MAX_ATTEMPTS || day.result().date().isBefore(today))
				.toList();
	}
}
