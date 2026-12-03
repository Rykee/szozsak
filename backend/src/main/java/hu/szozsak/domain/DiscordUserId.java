package hu.szozsak.domain;

/** A Discord user's snowflake ID. Only a verified Discord token produces one. */
public record DiscordUserId(long snowflake) {

	public DiscordUserId {
		if (snowflake <= 0) {
			throw new IllegalArgumentException("Discord user IDs are positive.");
		}
	}

	public static DiscordUserId parse(String id) {
		return new DiscordUserId(Long.parseLong(id));
	}
}
