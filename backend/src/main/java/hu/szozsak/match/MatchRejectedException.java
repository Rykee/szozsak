package hu.szozsak.match;

import org.springframework.http.HttpStatus;

/** A request the match's current state does not allow. The reason carries the error code and message. */
public final class MatchRejectedException extends RuntimeException {

	public enum Reason {
		MATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "Nincs ilyen játék."),
		MATCH_STARTED(HttpStatus.CONFLICT, "Ez a játék már elkezdődött."),
		MATCH_FULL(HttpStatus.CONFLICT, "Ez a játék megtelt."),
		NOT_HOST(HttpStatus.FORBIDDEN, "Csak a házigazda indíthatja a játékot."),
		NOT_IN_MATCH(HttpStatus.FORBIDDEN, "Nem vagy tagja ennek a játéknak."),
		MATCH_NOT_STARTED(HttpStatus.CONFLICT, "A játék még nem kezdődött el."),
		MATCH_OVER(HttpStatus.CONFLICT, "Vége a játéknak.");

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

	public MatchRejectedException(Reason reason) {
		super(reason.message());
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}
}
