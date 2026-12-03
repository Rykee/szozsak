package hu.szozsak.account;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.Player;
import hu.szozsak.domain.PlayerId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Signed-in devices. A session token is 32 random bytes; the database keeps only its SHA-256. A session
 * ends when its player signs out or deletes the account, or after {@link #IDLE_LIMIT} unused.
 */
@Component
public class Sessions {

	static final Duration IDLE_LIMIT = Duration.ofDays(180);
	private static final Duration TOUCH_EVERY = Duration.ofDays(1);

	private record Found(Player player, Instant lastUsedAt) {
	}

	private final JdbcClient jdbc;
	private final Clock clock;
	private final SecureRandom random = new SecureRandom();
	/** Saves a database read on every request. Short, so a rename shows soon everywhere. */
	private final Cache<String, Player> recent = Caffeine.newBuilder()
			.expireAfterWrite(Duration.ofMinutes(1))
			.maximumSize(10_000)
			.build();

	Sessions(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Signs the player in on a new device and returns the token to send back as a bearer token. */
	String open(PlayerId player) {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
		jdbc.sql("insert into session (token_hash, player_id, created_at, last_used_at) values (:hash, :player, :now, :now)")
				.param("hash", hash(token))
				.param("player", player.value())
				.param("now", now)
				.update();
		return token;
	}

	/** The player a token signs in, or empty for an unknown, ended or long-unused session. */
	public Optional<Player> resolve(String token) {
		String key = HexFormat.of().formatHex(hash(token));
		Player cached = recent.getIfPresent(key);
		if (cached != null) {
			return Optional.of(cached);
		}
		Instant now = clock.instant();
		Optional<Found> found = jdbc.sql("""
				select p.id, p.display_name, s.last_used_at
				from session s join player p on p.id = s.player_id
				where s.token_hash = :hash
				""")
				.param("hash", hash(token))
				.query((rs, row) -> new Found(new Player(new PlayerId(rs.getLong("id")), rs.getString("display_name")),
						rs.getObject("last_used_at", OffsetDateTime.class).toInstant()))
				.optional()
				.filter(session -> session.lastUsedAt().plus(IDLE_LIMIT).isAfter(now));
		found.ifPresent(session -> {
			if (session.lastUsedAt().plus(TOUCH_EVERY).isBefore(now)) {
				jdbc.sql("update session set last_used_at = :now where token_hash = :hash")
						.param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
						.param("hash", hash(token))
						.update();
			}
			recent.put(key, session.player());
		});
		return found.map(Found::player);
	}

	void close(String token) {
		jdbc.sql("delete from session where token_hash = :hash").param("hash", hash(token)).update();
		recent.invalidate(HexFormat.of().formatHex(hash(token)));
	}

	/** Forgets every cached session, after a change that shows in them such as a new name or a deleted account. */
	void forgetCached() {
		recent.invalidateAll();
	}

	static byte[] hash(String token) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java has SHA-256.", e);
		}
	}
}
