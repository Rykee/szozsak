package hu.szozsak.match;

import org.springframework.http.HttpStatus;

/** A request the match's current state does not allow. The reason carries the error code and message. */
public final class MatchRejectedException extends RuntimeException {

	public enum Reason {
		MATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "Nincs ilyen játék."),
		MATCH_FULL(HttpStatus.CONFLICT, "Ez a játék megtelt."),
		NOT_HOST(HttpStatus.FORBIDDEN, "Ezt csak a házigazda teheti meg."),
		KICKED(HttpStatus.FORBIDDEN, "A házigazda kirúgott ebből a játékból."),
		CANNOT_KICK_HOST(HttpStatus.UNPROCESSABLE_CONTENT, "A házigazdát nem lehet kirúgni."),
		INVALID_SETTINGS(HttpStatus.UNPROCESSABLE_CONTENT, "Érvénytelen beállítás."),
		NOT_IN_MATCH(HttpStatus.FORBIDDEN, "Nem vagy tagja ennek a játéknak."),
		NOT_A_PLAYER(HttpStatus.FORBIDDEN, "Nézőként nem tippelhetsz."),
		INVALID_DRAFT(HttpStatus.UNPROCESSABLE_CONTENT, "Érvénytelen betűk."),
		INVALID_REACTION(HttpStatus.UNPROCESSABLE_CONTENT, "Ilyen reakció nincs."),
		TOO_MANY_REACTIONS(HttpStatus.TOO_MANY_REQUESTS, "Lassíts egy kicsit!"),
		MATCH_NOT_STARTED(HttpStatus.CONFLICT, "A játék még nem kezdődött el."),
		MATCH_STARTED(HttpStatus.CONFLICT, "A játék már elkezdődött."),
		WAITING_FOR_HOST(HttpStatus.CONFLICT, "A házigazda még nem indított új kört."),
		MATCH_NOT_FINISHED(HttpStatus.CONFLICT, "A játék még tart."),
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
