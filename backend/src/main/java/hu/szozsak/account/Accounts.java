package hu.szozsak.account;

import hu.szozsak.domain.PlayerId;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Player accounts: their names, and the logins that open them. */
@Component
public class Accounts {

	/** What a deleted player is called in the matches they played. */
	static final String DELETED_NAME = "Törölt játékos";

	private final JdbcClient jdbc;
	private final Clock clock;

	Accounts(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** The names of the given players. A deleted account is missing from the map. */
	public Map<PlayerId, String> names(Collection<PlayerId> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		List<Long> values = ids.stream().map(PlayerId::value).toList();
		return jdbc.sql("select id, display_name from player where id in (:ids)")
				.param("ids", values)
				.query((rs, row) -> Map.entry(new PlayerId(rs.getLong("id")), rs.getString("display_name")))
				.list().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	PlayerId create(String displayName) {
		long id = jdbc.sql("insert into player (display_name, created_at) values (:name, :now) returning id")
				.param("name", displayName)
				.param("now", now())
				.query(Long.class)
				.single();
		return new PlayerId(id);
	}

	void rename(PlayerId player, String displayName) {
		jdbc.sql("update player set display_name = :name where id = :id")
				.param("name", displayName)
				.param("id", player.value())
				.update();
	}

	/** Who the player is at a login provider: the ids they have signed in with there. */
	public List<String> subjects(PlayerId player, Login provider) {
		return jdbc.sql("select subject from login_identity where player_id = :id and provider = :provider")
				.param("id", player.value())
				.param("provider", provider.name())
				.query(String.class)
				.list();
	}

	/** The logins of an account. A guest's account has none. */
	List<Login> logins(PlayerId player) {
		List<Login> identities = jdbc.sql("select provider from login_identity where player_id = :id order by provider")
				.param("id", player.value())
				.query((rs, row) -> Login.valueOf(rs.getString("provider")))
				.list();
		boolean password = jdbc.sql("select count(*) from password_login where player_id = :id")
				.param("id", player.value())
				.query(Integer.class)
				.single() > 0;
		return password ? Stream.concat(identities.stream(), Stream.of(Login.PASSWORD)).toList() : identities;
	}

	/**
	 * Deletes the account and what it holds about the person: its logins, sessions and daily games. The
	 * matches others played with them stay, under the name {@link #DELETED_NAME}.
	 */
	@Transactional
	void delete(PlayerId player) {
		jdbc.sql("delete from attempt where player_id = :id").param("id", player.value()).update();
		jdbc.sql("delete from match_kick where player_id = :id").param("id", player.value()).update();
		jdbc.sql("update match_player set display_name = :name where player_id = :id")
				.param("name", DELETED_NAME).param("id", player.value()).update();
		jdbc.sql("update match_spectator set display_name = :name where player_id = :id")
				.param("name", DELETED_NAME).param("id", player.value()).update();
		jdbc.sql("delete from player where id = :id").param("id", player.value()).update();
	}

	OffsetDateTime now() {
		return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
	}
}
