package hu.szozsak.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class GameTest {

	private static final Word ANSWER = Word.parse("torna");
	private static final Word MISS = Word.parse("kapta");

	@Test
	void newGameIsInProgressWithSixAttempts() {
		Game game = Game.start(ANSWER);
		assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
		assertThat(game.attemptsLeft()).isEqualTo(6);
	}

	@Test
	void replayingTheStoredGuessesRestoresTheGame() {
		Game game = Game.replay(ANSWER, List.of(MISS, ANSWER));
		assertThat(game.status()).isEqualTo(GameStatus.WON);
		assertThat(game.attempts()).hasSize(2);
		assertThat(Game.replay(ANSWER, List.of())).isEqualTo(Game.start(ANSWER));
	}

	@Test
	void solvingWinsAndEndsTheGame() {
		Game game = Game.start(ANSWER);
		game = game.with(game.play(Word.parse("aorta")));
		game = game.with(game.play(ANSWER));
		assertThat(game.status()).isEqualTo(GameStatus.WON);
		assertThat(game.attemptsLeft()).isZero();
		Game won = game;
		assertThatThrownBy(() -> won.play(MISS)).isInstanceOf(GameOverException.class);
	}

	@Test
	void sixMissesLose() {
		Game game = Game.start(ANSWER);
		for (int i = 0; i < 6; i++) {
			game = game.with(game.play(MISS));
		}
		assertThat(game.status()).isEqualTo(GameStatus.LOST);
		Game lost = game;
		assertThatThrownBy(() -> lost.play(ANSWER)).isInstanceOf(GameOverException.class);
	}

	@Test
	void winningOnTheSixthAttemptIsAWin() {
		Game game = Game.start(ANSWER);
		for (int i = 0; i < 5; i++) {
			game = game.with(game.play(MISS));
		}
		game = game.with(game.play(ANSWER));
		assertThat(game.status()).isEqualTo(GameStatus.WON);
	}

	@Test
	void rejectsImpossibleHistories() {
		Attempt win = new Attempt(ANSWER, Scorer.score(ANSWER, ANSWER));
		Attempt miss = new Attempt(MISS, Scorer.score(ANSWER, MISS));
		assertThatThrownBy(() -> new Game(ANSWER, List.of(win, miss))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Game(ANSWER, List.of(miss, miss, miss, miss, miss, miss, miss)))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
