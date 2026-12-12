package hu.szozsak.match;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.PlayerId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Who is still on a match's screen. Every request a member makes counts as seeing them, and the screen
 * polls every few seconds, so a member not seen for {@link #GONE_AFTER} closed it. Leaving the screen
 * says so at once. Presence lives in memory: after a restart everyone counts as here until they have had
 * time to poll again, so a restart never hands the host on.
 *
 * <p>It also remembers the match each member was on last, so that an app that closed on it opens there again.
 */
@Component
class MatchPresence {

	static final Duration GONE_AFTER = Duration.ofSeconds(20);

	/** How long after an app closed on a match it still opens there. The longest match lasts as long. */
	static final Duration RETURNS_WITHIN = Duration.ofMinutes(30);

	private record Key(MatchCode match, PlayerId member) {
	}

	private record Visit(MatchCode match, Instant at) {
	}

	private final Cache<Key, Instant> lastSeen = Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(50_000).build();
	private final Cache<PlayerId, Visit> lastVisit = Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(50_000).build();
	private final Instant since;

	MatchPresence(Clock clock) {
		this.since = clock.instant();
	}

	void seen(MatchCode match, PlayerId member, Instant now) {
		lastSeen.put(new Key(match, member), now);
		lastVisit.put(member, new Visit(match, now));
	}

	void left(MatchCode match, PlayerId member) {
		lastSeen.put(new Key(match, member), Instant.EPOCH);
		// A member who moved on to another match left this one after entering that one, which stays their last.
		lastVisit.asMap().computeIfPresent(member, (id, visit) -> visit.match().equals(match) ? null : visit);
	}

	boolean here(MatchCode match, PlayerId member, Instant now) {
		Instant seen = lastSeen.asMap().getOrDefault(new Key(match, member), since);
		return Duration.between(seen, now).compareTo(GONE_AFTER) < 0;
	}

	/** The match the member was on last, unless they left it or were last seen too long ago. */
	Optional<MatchCode> lastMatch(PlayerId member, Instant now) {
		return Optional.ofNullable(lastVisit.getIfPresent(member))
				.filter(visit -> Duration.between(visit.at(), now).compareTo(RETURNS_WITHIN) < 0)
				.map(Visit::match);
	}
}
