package hu.szozsak.domain;

public final class GameOverException extends RuntimeException {

	public GameOverException(GameStatus status) {
		super("The game is already " + status + ".");
	}
}
