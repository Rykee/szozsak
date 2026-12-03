package hu.szozsak.game;

public final class AttemptConflictException extends RuntimeException {

	public AttemptConflictException() {
		super("Egy másik tipp épp most érkezett. Töltsd újra a játékot.");
	}
}
