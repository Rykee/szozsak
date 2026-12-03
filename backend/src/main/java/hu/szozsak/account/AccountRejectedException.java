package hu.szozsak.account;

import org.springframework.http.HttpStatus;

/** A sign-in or account change that cannot be done. The reason carries the error code and message. */
public final class AccountRejectedException extends RuntimeException {

	public enum Reason {
		INVALID_USERNAME(HttpStatus.UNPROCESSABLE_CONTENT, "A felhasználónév 3–24 betű, szám, pont, kötőjel vagy aláhúzás lehet."),
		INVALID_PASSWORD(HttpStatus.UNPROCESSABLE_CONTENT, "A jelszó legalább 8 karakter legyen, és ne legyen túl hosszú."),
		INVALID_NAME(HttpStatus.UNPROCESSABLE_CONTENT, "A név 1–24 karakter legyen."),
		USERNAME_TAKEN(HttpStatus.CONFLICT, "Ez a felhasználónév már foglalt."),
		ALREADY_HAS_PASSWORD(HttpStatus.CONFLICT, "Ehhez a fiókhoz már tartozik felhasználónév és jelszó."),
		INVALID_LOGIN(HttpStatus.BAD_REQUEST, "Hibás felhasználónév vagy jelszó."),
		TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "Túl sok próbálkozás. Várj egy kicsit, és próbáld újra."),
		LOGIN_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "Ez a bejelentkezési mód most nem érhető el."),
		INVALID_REDIRECT(HttpStatus.BAD_REQUEST, "Ismeretlen visszatérési cím.");

		private final HttpStatus status;
		private final String message;

		Reason(HttpStatus status, String message) {
			this.status = status;
			this.message = message;
		}

		public HttpStatus status() {
			return status;
		}

		public String message() {
			return message;
		}
	}

	private final Reason reason;

	public AccountRejectedException(Reason reason) {
		super(reason.message());
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}
}
