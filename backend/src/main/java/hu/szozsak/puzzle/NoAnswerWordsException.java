package hu.szozsak.puzzle;

public final class NoAnswerWordsException extends RuntimeException {

	public NoAnswerWordsException() {
		super("Nincs megfejtésnek jelölt szó.");
	}
}
