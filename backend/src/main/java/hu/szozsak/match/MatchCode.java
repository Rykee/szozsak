package hu.szozsak.match;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;

/** The five characters players type to join a match. The alphabet leaves out I, L, O, 0 and 1. */
public record MatchCode(String value) {

	static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	static final int LENGTH = 5;

	private static final SecureRandom RANDOM = new SecureRandom();

	public MatchCode {
		if (!isValid(value)) {
			throw new IllegalArgumentException("Not a match code: " + value);
		}
	}

	public static MatchCode random() {
		var code = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return new MatchCode(code.toString());
	}

	/** Reads what a player typed: spaces and case do not matter. Anything that is no code gives empty. */
	public static Optional<MatchCode> parse(String typed) {
		String normalized = typed.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
		return isValid(normalized) ? Optional.of(new MatchCode(normalized)) : Optional.empty();
	}

	private static boolean isValid(String value) {
		return value.length() == LENGTH && value.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
	}

	@Override
	public String toString() {
		return value;
	}
}
