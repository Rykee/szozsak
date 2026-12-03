package hu.szozsak.game;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.Puzzle;
import hu.szozsak.puzzle.PuzzleService;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class GameService {

	public record PlayerGame(Puzzle puzzle, Game game) {
	}

	private final PuzzleService puzzles;
	private final GuessReader guesses;
	private final JdbcClient jdbc;

	GameService(PuzzleService puzzles, GuessReader guesses, JdbcClient jdbc) {
		this.puzzles = puzzles;
		this.guesses = guesses;
		this.jdbc = jdbc;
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
