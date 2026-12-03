package hu.szozsak.discord;

public final class DiscordUnavailableException extends RuntimeException {

	public DiscordUnavailableException(Throwable cause) {
		super("Discord did not answer.", cause);
	}
}
