package hu.szozsak.game;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.Puzzle;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.puzzle.PuzzleService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class GameService {

	public record PlayerGame(Puzzle puzzle, Game game) {
	}

	/** A day the player has played, as it stands now. */
	public record PastGame(LocalDate date, int puzzleNumber, Game game) {
	}

	public record HistoryPage(List<PastGame> items, boolean more) {
	}

	private record GuessRow(LocalDate date, Word guess, Word answer) {
	}

	private static final int HISTORY_PAGE = 20;

	private final PuzzleService puzzles;
	private final PuzzleCalendar calendar;
	private final GuessReader guesses;
	private final JdbcClient jdbc;

	GameService(PuzzleService puzzles, PuzzleCalendar calendar, GuessReader guesses, JdbcClient jdbc) {
		this.puzzles = puzzles;
		this.calendar = calendar;
		this.guesses = guesses;
		this.jdbc = jdbc;
	}

	/**
	 * The days the player has attempts on, newest first, a page of twenty after puzzle {@code before}
	 * (null for the first page). Today is left out while its game is in progress, so today's answer
	 * never leaves through the history. The answer of every day listed is safe to show: the day is over
	 * or the game is.
	 */
	public HistoryPage history(DiscordUserId player, Integer before) {
		LocalDate today = calendar.today();
		LocalDate limit = before == null ? today.plusDays(1) : calendar.date(before);
		// One day more than a page, and one more in case today is left out.
		List<LocalDate> dates = jdbc.sql("""
				select puzzle_date from attempt
				where discord_user_id = :player and puzzle_date < :limit
				group by puzzle_date
				order by puzzle_date desc
				limit :count
				""")
				.param("player", player.snowflake())
				.param("limit", limit)
				.param("count", HISTORY_PAGE + 2)
				.query(LocalDate.class)
				.list();
		if (dates.isEmpty()) {
			return new HistoryPage(List.of(), false);
		}
		Map<LocalDate, List<GuessRow>> rowsByDate = jdbc.sql("""
				select a.puzzle_date, a.letters as guess, w.letters as answer
				from attempt a
				join daily_puzzle p on p.puzzle_date = a.puzzle_date
				join word w on w.id = p.word_id
				where a.discord_user_id = :player and a.puzzle_date in (:dates)
				order by a.attempt_no
				""")
				.param("player", player.snowflake())
				.param("dates", dates)
				.query((rs, row) -> new GuessRow(rs.getObject("puzzle_date", LocalDate.class),
						Word.parse(rs.getString("guess")), Word.parse(rs.getString("answer"))))
				.list().stream()
				.collect(Collectors.groupingBy(GuessRow::date));
		List<PastGame> played = dates.stream()
				.map(date -> {
					List<GuessRow> rows = rowsByDate.get(date);
					Game game = Game.replay(rows.getFirst().answer(), rows.stream().map(GuessRow::guess).toList());
					return new PastGame(date, calendar.number(date), game);
				})
				.filter(day -> !day.date().equals(today) || day.game().status() != GameStatus.IN_PROGRESS)
				.toList();
		boolean more = played.size() > HISTORY_PAGE;
		return new HistoryPage(more ? played.subList(0, HISTORY_PAGE) : played, more);
	}

	public PlayerGame today(DiscordUserId player) {
		Puzzle puzzle = puzzles.today();
		return new PlayerGame(puzzle, load(puzzle, player));
	}

	/**
	 * Plays one guess. Nothing is stored when the guess is rejected, so a rejected guess never uses up
	 * an attempt.
	 */
	public PlayerGame play(DiscordUserId player, int puzzleNumber, Word tiles) {
		Puzzle puzzle = puzzles.today();
		if (puzzleNumber != puzzle.number()) {
			throw new PuzzleExpiredException(puzzleNumber, puzzle.number());
		}
		Word answer = puzzle.answer().word();
		Word guess = guesses.read(tiles, answer);
		Game game = load(puzzle, player);
		Attempt attempt = game.play(guess);
		try {
			jdbc.sql("""
					insert into attempt (puzzle_date, discord_user_id, attempt_no, letters)
					values (:date, :player, :number, :letters)
					""")
					.param("date", puzzle.date())
					.param("player", player.snowflake())
					.param("number", game.attempts().size() + 1)
					.param("letters", guess.key())
					.update();
		} catch (DuplicateKeyException e) {
			throw new AttemptConflictException();
		}
		return new PlayerGame(puzzle, game.with(attempt));
	}

	private Game load(Puzzle puzzle, DiscordUserId player) {
		List<Word> played = jdbc.sql("""
				select letters from attempt
				where puzzle_date = :date and discord_user_id = :player
				order by attempt_no
				""")
				.param("date", puzzle.date())
				.param("player", player.snowflake())
				.query((rs, row) -> Word.parse(rs.getString("letters")))
				.list();
		return Game.replay(puzzle.answer().word(), played);
	}
}
