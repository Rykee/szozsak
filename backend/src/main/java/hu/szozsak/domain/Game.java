package hu.szozsak.domain;

import java.util.ArrayList;
import java.util.List;

/** One player's game of one puzzle. The status is derived from the attempts and the attempt limit. */
public record Game(Word answer, List<Attempt> attempts, int maxAttempts) {

	/** The daily puzzle's attempt limit, and a match's unless its host picks another. */
	public static final int MAX_ATTEMPTS = 6;

	public Game {
		attempts = List.copyOf(attempts);
		if (maxAttempts < 1) {
			throw new IllegalArgumentException("A game allows at least one attempt.");
		}
		if (attempts.size() > maxAttempts) {
			throw new IllegalArgumentException("A game has at most " + maxAttempts + " attempts.");
		}
		for (int i = 0; i < attempts.size() - 1; i++) {
			if (attempts.get(i).feedback().solved()) {
				throw new IllegalArgumentException("No attempt can follow a winning attempt.");
			}
		}
	}

	public Game(Word answer, List<Attempt> attempts) {
		this(answer, attempts, MAX_ATTEMPTS);
	}

	public static Game start(Word answer) {
		return start(answer, MAX_ATTEMPTS);
	}

	public static Game start(Word answer, int maxAttempts) {
		return new Game(answer, List.of(), maxAttempts);
	}

	/** Rebuilds a game from the guesses stored so far, oldest first. */
	public static Game replay(Word answer, List<Word> guesses) {
		return replay(answer, guesses, MAX_ATTEMPTS);
	}

	/** Rebuilds a game with the given attempt limit from the guesses stored so far, oldest first. */
	public static Game replay(Word answer, List<Word> guesses, int maxAttempts) {
		Game game = start(answer, maxAttempts);
		for (Word guess : guesses) {
			game = game.with(game.play(guess));
		}
		return game;
	}

	public GameStatus status() {
		if (!attempts.isEmpty() && attempts.getLast().feedback().solved()) {
			return GameStatus.WON;
		}
		return attempts.size() == maxAttempts ? GameStatus.LOST : GameStatus.IN_PROGRESS;
	}

	public int attemptsLeft() {
		return status() == GameStatus.IN_PROGRESS ? maxAttempts - attempts.size() : 0;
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
		return new Game(answer, next, maxAttempts);
	}
}
