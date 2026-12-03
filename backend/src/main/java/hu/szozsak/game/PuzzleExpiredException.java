package hu.szozsak.game;

public final class PuzzleExpiredException extends RuntimeException {

	public PuzzleExpiredException(int sent, int today) {
		super("A(z) " + sent + ". feladvány lejárt, a mai a(z) " + today + ".");
	}
}
