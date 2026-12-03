package hu.szozsak.game;

import hu.szozsak.domain.DiscordUser;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Word;
import hu.szozsak.player.Players;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GameController {

	record AttemptRequest(int puzzleNumber, @NotNull List<String> letters) {
	}

	/** The answer is present only once the game is over. */
	record GameView(int puzzleNumber, int wordLength, int maxAttempts, GameStatus status, int attemptsLeft,
			List<AttemptView> attempts, AnswerView answer) {
	}

	/** One finished day. A day that ended unsolved counts as lost, whatever it got to. */
	record HistoryDayView(int puzzleNumber, LocalDate date, GameStatus status, List<AttemptView> attempts, AnswerView answer) {
	}

	record HistoryView(List<HistoryDayView> items, boolean more) {
	}

	private final GameService games;
	private final Players players;

	GameController(GameService games, Players players) {
		this.games = games;
		this.players = players;
	}

	/** Opening the daily puzzle is where a daily player's name is learned, for the leaderboard. */
	@GetMapping("/api/puzzle/today")
	GameView today(@AuthenticationPrincipal DiscordUser user) {
		players.remember(user);
		return view(games.today(user.id()));
	}

	@GetMapping("/api/puzzle/history")
	HistoryView history(@AuthenticationPrincipal DiscordUser user, @RequestParam(required = false) Integer before) {
		GameService.HistoryPage page = games.history(user.id(), before);
		return new HistoryView(
				page.items().stream().map(day -> new HistoryDayView(
						day.puzzleNumber(),
						day.date(),
						day.game().status() == GameStatus.WON ? GameStatus.WON : GameStatus.LOST,
						day.game().attempts().stream().map(AttemptView::of).toList(),
						AnswerView.of(day.game().answer()))).toList(),
				page.more());
	}

	@PostMapping("/api/puzzle/today/attempts")
	GameView attempt(@AuthenticationPrincipal DiscordUser user, @Valid @RequestBody AttemptRequest request) {
		return view(games.play(user.id(), request.puzzleNumber(), Word.ofLetters(request.letters())));
	}

	private static GameView view(GameService.PlayerGame playerGame) {
		Game game = playerGame.game();
		return new GameView(
				playerGame.puzzle().number(),
				Word.LENGTH,
				Game.MAX_ATTEMPTS,
				game.status(),
				game.attemptsLeft(),
				game.attempts().stream().map(AttemptView::of).toList(),
				game.status() == GameStatus.IN_PROGRESS ? null : AnswerView.of(game.answer()));
	}
}
