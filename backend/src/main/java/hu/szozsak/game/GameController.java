package hu.szozsak.game;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Mark;
import hu.szozsak.domain.Word;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GameController {

	record AttemptRequest(int puzzleNumber, @NotNull List<String> letters) {
	}

	record AttemptView(List<String> letters, List<Mark> marks) {

		static AttemptView of(Attempt attempt) {
			return new AttemptView(GameController.letters(attempt.guess()), attempt.feedback().marks());
		}
	}

	record AnswerView(String word, List<String> letters) {
	}

	/** The answer is present only once the game is over. */
	record GameView(int puzzleNumber, int wordLength, int maxAttempts, GameStatus status, int attemptsLeft,
			List<AttemptView> attempts, AnswerView answer) {
	}

	private final GameService games;

	GameController(GameService games) {
		this.games = games;
	}

	@GetMapping("/api/puzzle/today")
	GameView today(@AuthenticationPrincipal DiscordUserId player) {
		return view(games.today(player));
	}

	@PostMapping("/api/puzzle/today/attempts")
	GameView attempt(@AuthenticationPrincipal DiscordUserId player, @Valid @RequestBody AttemptRequest request) {
		return view(games.play(player, request.puzzleNumber(), Word.ofLetters(request.letters())));
	}

	private static GameView view(GameService.PlayerGame playerGame) {
		Game game = playerGame.game();
		Word answer = game.answer();
		return new GameView(
				playerGame.puzzle().number(),
				Word.LENGTH,
				Game.MAX_ATTEMPTS,
				game.status(),
				game.attemptsLeft(),
				game.attempts().stream().map(AttemptView::of).toList(),
				game.status() == GameStatus.IN_PROGRESS ? null : new AnswerView(answer.text(), letters(answer)));
	}

	private static List<String> letters(Word word) {
		return word.letters().stream().map(Letter::text).toList();
	}
}
