package hu.szozsak.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** V8 turns the Discord players of a live database into accounts without touching their games. */
class AccountsMigrationTest {

	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:18"));

	static JdbcClient jdbc;

	@BeforeAll
	static void aDatabaseFromBeforeAccounts() {
		POSTGRES.start();
		var dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
		jdbc = JdbcClient.create(dataSource);
		flyway(dataSource, "7").migrate();
		jdbc.sql("insert into word (letters, is_answer) values ('t|o|r|n|a', true)").update();
		jdbc.sql("insert into daily_puzzle (puzzle_date, word_id) select date '2026-12-01', id from word").update();
		// A daily-only player, a player who also played a match, and a host who only watched afterwards.
		jdbc.sql("insert into attempt (puzzle_date, discord_user_id, attempt_no, letters) values (date '2026-12-01', 80351110224678912, 1, 't|o|r|n|a')").update();
		jdbc.sql("insert into match (code, word_id, host_id, created_at, started_at) select 'ABCDE', id, 90000000000000001, now(), now() from word").update();
		jdbc.sql("insert into match_player select id, 90000000000000001, 'Alíz', now() from match").update();
		jdbc.sql("insert into match_player select id, 90000000000000002, 'Bob', now() from match").update();
		jdbc.sql("insert into match_attempt select id, 90000000000000002, 1, 't|o|r|n|a', now() from match").update();
		jdbc.sql("insert into player (discord_user_id, display_name, seen_at) values (90000000000000001, 'Alíz', now())").update();
		flyway(dataSource, "latest").migrate();
	}

	@AfterAll
	static void stop() {
		POSTGRES.stop();
	}

	@Test
	void everyoneWhoPlayedHasAnAccountUnderTheirDiscordId() {
		List<Map<String, Object>> players = jdbc.sql("select id, display_name from player order by id").query().listOfRows();
		assertThat(players).extracting(row -> row.get("id"), row -> row.get("display_name")).containsExactly(
				org.assertj.core.groups.Tuple.tuple(80351110224678912L, "Játékos"),
				org.assertj.core.groups.Tuple.tuple(90000000000000001L, "Alíz"),
				org.assertj.core.groups.Tuple.tuple(90000000000000002L, "Játékos"));
	}

	@Test
	void eachAccountOpensWithItsDiscordLogin() {
		assertThat(jdbc.sql("select subject from login_identity where provider = 'DISCORD' order by subject").query(String.class).list())
				.containsExactly("80351110224678912", "90000000000000001", "90000000000000002");
		assertThat(jdbc.sql("select count(*) from login_identity where subject <> player_id::text").query(Long.class).single()).isZero();
	}

	@Test
	void gamesKeepTheirPlayers() {
		assertThat(jdbc.sql("select player_id from attempt").query(Long.class).single()).isEqualTo(80351110224678912L);
		assertThat(jdbc.sql("select player_id from match_player order by player_id").query(Long.class).list())
				.containsExactly(90000000000000001L, 90000000000000002L);
		assertThat(jdbc.sql("select player_id from match_attempt").query(Long.class).single()).isEqualTo(90000000000000002L);
	}

	@Test
	void newAccountsCountUpFromOne() {
		long id = jdbc.sql("insert into player (display_name, created_at) values ('Vendég 0001', now()) returning id").query(Long.class).single();
		assertThat(id).isEqualTo(1);
		jdbc.sql("delete from player where id = 1").update();
	}

	private static Flyway flyway(javax.sql.DataSource dataSource, String target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target).load();
	}
}
