package hu.szozsak.account;

/** The login provider refused the authorization code or ID token: used, expired, or issued for another redirect or app. */
public final class InvalidCodeException extends RuntimeException {

	public InvalidCodeException() {
		super("A bejelentkezés nem sikerült. Próbáld újra.");
	}
}
