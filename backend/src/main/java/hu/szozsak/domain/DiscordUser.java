package hu.szozsak.domain;

/** A verified Discord user: the authenticated principal. The display name is for other players to read. */
public record DiscordUser(DiscordUserId id, String displayName) {

	public DiscordUser {
		if (displayName == null || displayName.isBlank()) {
			throw new IllegalArgumentException("A Discord user needs a display name.");
		}
	}
}
