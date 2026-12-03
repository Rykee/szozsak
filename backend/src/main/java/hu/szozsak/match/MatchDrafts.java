package hu.szozsak.match;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.DiscordUserId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The row each player is typing, before they submit it, so others can watch it fill. Drafts live in
 * memory only: losing them on a restart costs nothing. A draft belongs to the attempt it was typed for,
 * so it disappears from view as soon as that attempt is played.
 */
@Component
class MatchDrafts {

	private record Key(MatchCode match, DiscordUserId player) {
	}

	private record Draft(List<String> letters, int attempt) {
	}

	private static final Duration KEPT = Duration.ofMinutes(30);

	private final Cache<Key, Draft> drafts = Caffeine.newBuilder().expireAfterWrite(KEPT).maximumSize(10_000).build();

	/** Remembers the letters typed for the given attempt, numbered from 0. */
	void put(MatchCode match, DiscordUserId player, int attempt, List<String> letters) {
		drafts.put(new Key(match, player), new Draft(List.copyOf(letters), attempt));
	}

	/** The letters typed for the given attempt, numbered from 0, or empty when none are. */
	Optional<List<String>> get(MatchCode match, DiscordUserId player, int attempt) {
		return Optional.ofNullable(drafts.getIfPresent(new Key(match, player)))
				.filter(draft -> draft.attempt() == attempt && !draft.letters().isEmpty())
				.map(Draft::letters);
	}
}
