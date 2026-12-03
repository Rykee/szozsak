package hu.szozsak.player;

import hu.szozsak.domain.DiscordUser;
import hu.szozsak.domain.DiscordUserId;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The latest name each Discord user was seen with. The leaderboards show these names. */
@Component
public class Players {

	/** The name of a player who was never seen with one. */
	public static final String UNKNOWN_NAME = "Játékos";

	private final JdbcClient jdbc;
	private final Clock clock;

	Players(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	public void remember(DiscordUser user) {
		jdbc.sql("""
				insert into player (discord_user_id, display_name, seen_at) values (:id, :name, :now)
				on conflict (discord_user_id) do update set display_name = excluded.display_name, seen_at = excluded.seen_at
				""")
				.param("id", user.id().snowflake())
				.param("name", user.displayName())
				.param("now", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
				.update();
	}

	/** The names of the given players. A player never seen is missing from the map. */
	public Map<DiscordUserId, String> names(Collection<DiscordUserId> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		List<Long> snowflakes = ids.stream().map(DiscordUserId::snowflake).toList();
		return jdbc.sql("select discord_user_id, display_name from player where discord_user_id in (:ids)")
				.param("ids", snowflakes)
				.query((rs, row) -> Map.entry(new DiscordUserId(rs.getLong("discord_user_id")), rs.getString("display_name")))
				.list().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}
}
