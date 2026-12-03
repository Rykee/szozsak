package hu.szozsak.game;

public final class NotInWordListException extends RuntimeException {

	public NotInWordListException() {
		super("Nincs ilyen szó a szólistában.");
	}
}
