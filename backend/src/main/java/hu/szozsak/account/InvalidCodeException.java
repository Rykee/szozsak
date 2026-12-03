package hu.szozsak.account;

/** The login provider refused the authorization code: used, expired, or issued for another redirect. */
public final class InvalidCodeException extends RuntimeException {

	public InvalidCodeException() {
		super("A bejelentkezés nem sikerült. Próbáld újra.");
	}
}
