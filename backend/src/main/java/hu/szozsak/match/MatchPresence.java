package hu.szozsak.match;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.PlayerId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Who is still on a match's screen. Every request a member makes counts as seeing them, and the screen
 * polls every few seconds, so a member not seen for {@link #GONE_AFTER} closed it. Leaving the screen
 * says so at once. Presence lives in memory: after a restart everyone counts as here until they have had
 * time to poll again, so a restart never hands the host on.
 */
@Component
class MatchPresence {

	static final Duration GONE_AFTER = Duration.ofSeconds(20);

	private record Key(MatchCode match, PlayerId member) {
	}

	private final Cache<Key, Instant> lastSeen = Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(50_000).build();
	private final Instant since;

	MatchPresence(Clock clock) {
		this.since = clock.instant();
	}

	void seen(MatchCode match, PlayerId member, Instant now) {
		lastSeen.put(new Key(match, member), now);
	}

	void left(MatchCode match, PlayerId member) {
		lastSeen.put(new Key(match, member), Instant.EPOCH);
	}

	boolean here(MatchCode match, PlayerId member, Instant now) {
		Instant seen = lastSeen.asMap().getOrDefault(new Key(match, member), since);
		return Duration.between(seen, now).compareTo(GONE_AFTER) < 0;
	}
}
