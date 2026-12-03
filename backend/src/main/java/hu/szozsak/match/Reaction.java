package hu.szozsak.match;

import java.util.Arrays;
import java.util.Optional;

/** The emoji a member can send, in the order clients show them. Nothing else is accepted. */
public enum Reaction {
	CLAP("👏"), LAUGH("😂"), SURPRISED("😮"), SCREAM("😱"), FIRE("🔥"), SKULL("💀"), MIND_BLOWN("🤯"), CRY("😭");

	private final String emoji;

	Reaction(String emoji) {
		this.emoji = emoji;
	}

	public String emoji() {
		return emoji;
	}

	public static Optional<Reaction> parse(String emoji) {
		return Arrays.stream(values()).filter(reaction -> reaction.emoji.equals(emoji)).findFirst();
	}
}
