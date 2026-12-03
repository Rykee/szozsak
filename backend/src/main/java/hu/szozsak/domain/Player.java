package hu.szozsak.domain;

/** The signed-in player: the authenticated principal. The display name is for other players to read. */
public record Player(PlayerId id, String displayName) {

	public Player {
		if (displayName == null || displayName.isBlank()) {
			throw new IllegalArgumentException("A player needs a display name.");
		}
	}
}
