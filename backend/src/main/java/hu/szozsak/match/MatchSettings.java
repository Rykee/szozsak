package hu.szozsak.match;

import static hu.szozsak.match.MatchRejectedException.Reason.INVALID_SETTINGS;

import java.time.Duration;

/** What the host picks in the lobby: how long the match lasts and how many guesses each player has. */
public record MatchSettings(Duration timeLimit, int maxAttempts) {

	public static final Duration SHORTEST = Duration.ofMinutes(1);
	public static final Duration LONGEST = Duration.ofMinutes(30);
	public static final int FEWEST_ATTEMPTS = 3;
	public static final int MOST_ATTEMPTS = 10;

	public MatchSettings {
		if (!valid(timeLimit, maxAttempts)) {
			throw new IllegalArgumentException("The settings are out of range.");
		}
	}

	/** Settings a client asked for. The time limit is whole minutes. */
	static MatchSettings parse(long timeLimitSeconds, int maxAttempts) {
		Duration timeLimit = Duration.ofSeconds(timeLimitSeconds);
		if (timeLimitSeconds % 60 != 0 || !valid(timeLimit, maxAttempts)) {
			throw new MatchRejectedException(INVALID_SETTINGS);
		}
		return new MatchSettings(timeLimit, maxAttempts);
	}

	private static boolean valid(Duration timeLimit, int maxAttempts) {
		return timeLimit.compareTo(SHORTEST) >= 0 && timeLimit.compareTo(LONGEST) <= 0
				&& maxAttempts >= FEWEST_ATTEMPTS && maxAttempts <= MOST_ATTEMPTS;
	}
}
