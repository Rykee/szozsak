package hu.szozsak.domain;

import java.util.ArrayList;
import java.util.List;

/** One player's game of one puzzle. The status is derived from the attempts. */
public record Game(Word answer, List<Attempt> attempts) {

	public static final int MAX_ATTEMPTS = 6;

	public Game {
		attempts = List.copyOf(attempts);
		if (attempts.size() > MAX_ATTEMPTS) {
			throw new IllegalArgumentException("A game has at most " + MAX_ATTEMPTS + " attempts.");
		}
		for (int i = 0; i < attempts.size() - 1; i++) {
			if (attempts.get(i).feedback().solved()) {
				throw new IllegalArgumentException("No attempt can follow a winning attempt.");
			}
		}
	}

	public static Game start(Word answer) {
		return new Game(answer, List.of());
	}

	/** Rebuilds a game from the guesses stored so far, oldest first. */
	public static Game replay(Word answer, List<Word> guesses) {
		Game game = start(answer);
		for (Word guess : guesses) {
			game = game.with(game.play(guess));
		}
		return game;
	}

	public GameStatus status() {
		if (!attempts.isEmpty() && attempts.getLast().feedback().solved()) {
			return GameStatus.WON;
		}
		return attempts.size() == MAX_ATTEMPTS ? GameStatus.LOST : GameStatus.IN_PROGRESS;
	}

	public int attemptsLeft() {
		return status() == GameStatus.IN_PROGRESS ? MAX_ATTEMPTS - attempts.size() : 0;
	}

	/** Scores the guess as the next attempt. The caller stores the attempt. */
	public Attempt play(Word guess) {
		GameStatus status = status();
		if (status != GameStatus.IN_PROGRESS) {
			throw new GameOverException(status);
		}
		return new Attempt(guess, Scorer.score(answer, guess));
	}

	public Game with(Attempt attempt) {
		var next = new ArrayList<>(attempts);
		next.add(attempt);
		return new Game(answer, next);
	}
}
