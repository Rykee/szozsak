package hu.szozsak.game;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Tokenizer;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.Puzzle;
import hu.szozsak.puzzle.PuzzleService;
import hu.szozsak.words.HungarianSpelling;
import hu.szozsak.words.WordRepository;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class GameService {

	public record PlayerGame(Puzzle puzzle, Game game) {
	}

	private final PuzzleService puzzles;
	private final WordRepository words;
	private final HungarianSpelling spelling;
	private final JdbcClient jdbc;

	GameService(PuzzleService puzzles, WordRepository words, HungarianSpelling spelling, JdbcClient jdbc) {
		this.puzzles = puzzles;
		this.words = words;
		this.spelling = spelling;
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
	public PlayerGame play(DiscordUserId player, int puzzleNumber, Word guess) {
		Puzzle puzzle = puzzles.today();
		if (puzzleNumber != puzzle.number()) {
			throw new PuzzleExpiredException(puzzleNumber, puzzle.number());
		}
		Word answer = puzzle.answer().word();
		// The answer always counts, even if an admin deleted it after it became today's puzzle. A stored
		// word counts with its stored letters, which covers split compounds such as pác|só.
		if (!guess.equals(answer) && words.findActive(guess).isEmpty()) {
			// Hunspell checks spelling, not tiles, so the tiles must be the word's own letters:
			// a, n, y, á, d spells "anyád", which is the four letters a, ny, á, d.
			List<Letter> letters = Tokenizer.tokenize(guess.text());
			if (!letters.equals(guess.letters())) {
				throw new InvalidWordException("Az „" + guess.text() + "” betűi: "
						+ letters.stream().map(letter -> letter.text().toUpperCase(Locale.ROOT)).collect(Collectors.joining(", ")) + ".");
			}
			if (!spelling.isWord(guess)) {
				throw new NotInWordListException();
			}
		}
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
		List<Word> guesses = jdbc.sql("""
				select letters from attempt
				where puzzle_date = :date and discord_user_id = :player
				order by attempt_no
				""")
				.param("date", puzzle.date())
				.param("player", player.snowflake())
				.query((rs, row) -> Word.parse(rs.getString("letters")))
				.list();
		Game game = Game.start(puzzle.answer().word());
		for (Word guess : guesses) {
			game = game.with(game.play(guess));
		}
		return game;
	}
}
