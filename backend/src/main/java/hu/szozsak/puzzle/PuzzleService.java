package hu.szozsak.puzzle;

import hu.szozsak.words.WordRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class PuzzleService {

	private final JdbcClient jdbc;
	private final PuzzleCalendar calendar;

	PuzzleService(JdbcClient jdbc, PuzzleCalendar calendar) {
		this.jdbc = jdbc;
		this.calendar = calendar;
	}

	public Puzzle today() {
		return puzzleFor(calendar.today());
	}

	/**
	 * Returns the date's puzzle and picks its word on first use. Every later call is one indexed read.
	 * The pick prefers answer words never used, then the least recently used. Among those it draws at
	 * random, weighted by frequency: sorting by -ln(U)/weight and taking the first picks each word with
	 * probability proportional to its weight. An unknown frequency weighs 1e-6. On Fridays every word
	 * weighs the same, so rare words come up more often and Fridays are harder on average. Concurrent first calls insert one row: the losers hit the primary key and do nothing,
	 * then read the winner's row.
	 */
	Puzzle puzzleFor(LocalDate date) {
		return find(date).orElseGet(() -> {
			pick(date);
			return find(date).orElseThrow(NoAnswerWordsException::new);
		});
	}

	private void pick(LocalDate date) {
		jdbc.sql("""
				insert into daily_puzzle (puzzle_date, word_id)
				select :date, w.id
				from word w
				left join daily_puzzle used on used.word_id = w.id
				where w.is_answer and w.deleted_at is null
				group by w.id
				order by max(used.puzzle_date) nulls first,
					case when :uniform then random() else -ln(1 - random()) / coalesce(w.frequency, 1e-6) end
				limit 1
				on conflict (puzzle_date) do nothing
				""")
				.param("date", date)
				.param("uniform", isUniformDay(date))
				.update();
	}

	/** Fridays draw without frequency weighting. */
	static boolean isUniformDay(LocalDate date) {
		return date.getDayOfWeek() == DayOfWeek.FRIDAY;
	}

	private Optional<Puzzle> find(LocalDate date) {
		// No deleted_at filter: deleting today's word does not change today's puzzle.
		return jdbc.sql("""
				select w.id, w.letters, w.is_answer, w.frequency
				from daily_puzzle p join word w on w.id = p.word_id
				where p.puzzle_date = :date
				""")
				.param("date", date)
				.query(WordRepository::map)
				.optional()
				.map(word -> new Puzzle(date, calendar.number(date), word));
	}
}
