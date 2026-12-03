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
	public PlayerGame play(DiscordUserId player, int puzzleNumber, Word tiles) {
		Puzzle puzzle = puzzles.today();
		if (puzzleNumber != puzzle.number()) {
			throw new PuzzleExpiredException(puzzleNumber, puzzle.number());
		}
		Word answer = puzzle.answer().word();
		Word guess = readGuess(tiles, answer);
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

	/**
	 * Turns the player's tiles into the guess. Today's answer and stored words count with their own
	 * tiles, which covers split compounds such as pác|só. Otherwise the guess is the word the tiles
	 * spell, read with its Hungarian letters: a, s, sz, o, ny is asszony, a, sz, sz, o, ny. Tiles that
	 * spell a shorter word, such as a, n, y, á, d for anyád (a, ny, á, d), are too short.
	 */
	private Word readGuess(Word tiles, Word answer) {
		if (tiles.equals(answer) || words.findActive(tiles).isPresent()) {
			return tiles;
		}
		List<Letter> letters = Tokenizer.tokenize(tiles.text());
		if (letters.size() < Word.LENGTH) {
			throw new InvalidWordException("Túl rövid.");
		}
		Word guess = new Word(letters);
		if (!guess.equals(answer) && words.findActive(guess).isEmpty() && !spelling.isWord(guess)) {
			throw new NotInWordListException();
		}
		return guess;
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
