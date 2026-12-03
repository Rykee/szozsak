package hu.szozsak.domain;

/**
 * A player account's id. Accounts made before logins of our own existed kept their Discord snowflake as
 * their id; newer ones count up from 1.
 */
public record PlayerId(long value) {

	public PlayerId {
		if (value <= 0) {
			throw new IllegalArgumentException("Player ids are positive.");
		}
	}
}
