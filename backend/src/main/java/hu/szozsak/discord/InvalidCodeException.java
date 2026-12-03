package hu.szozsak.discord;

public final class InvalidCodeException extends RuntimeException {

	public InvalidCodeException() {
		super("Discord rejected the authorization code.");
	}
}
