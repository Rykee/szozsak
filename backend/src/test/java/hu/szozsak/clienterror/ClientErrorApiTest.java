package hu.szozsak.clienterror;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import hu.szozsak.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The apps reporting their own errors, with or without a session. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClientErrorApiTest {

	private static final String REPORT = """
			{"platform": "android", "appVersion": "1.0.8", "device": "Pixel 8, Android 16 (SDK 36)",
			 "kind": "google_sign_in", "message": "NoCredentialException: No credentials available",
			 "stack": "androidx.credentials.exceptions.NoCredentialException\\n\\tat AppModel.signInWithGoogle"}""";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void noReports() {
		jdbc.sql("delete from client_error").update();
	}

	@Test
	void savesASignedInPlayersReportWithThePlayer() {
		String session = guest();
		assertThat(report(session, REPORT, "10.0.0.1")).hasStatus(204);

		Map<String, Object> row = jdbc.sql("select * from client_error").query().singleRow();
		assertThat(row.get("player_id")).isNotNull();
		assertThat(row).containsEntry("platform", "android").containsEntry("app_version", "1.0.8")
				.containsEntry("device", "Pixel 8, Android 16 (SDK 36)").containsEntry("kind", "google_sign_in")
				.containsEntry("message", "NoCredentialException: No credentials available");
		assertThat((String) row.get("stack")).startsWith("androidx.credentials.exceptions.NoCredentialException\n");
	}

	@Test
	void savesAReportSentBeforeSigningInWithoutAPlayer() {
		assertThat(report(null, REPORT, "10.0.0.2")).hasStatus(204);

		assertThat(jdbc.sql("select player_id from client_error").query().singleRow().get("player_id")).isNull();
	}

	@Test
	void cutsLongFieldsToSize() {
		String body = "{\"kind\": \"crash\", \"message\": \"" + "x".repeat(5_000) + "\", \"stack\": \"" + "y".repeat(20_000) + "\"}";
		assertThat(report(null, body, "10.0.0.3")).hasStatus(204);

		Map<String, Object> row = jdbc.sql("select * from client_error").query().singleRow();
		assertThat((String) row.get("message")).hasSize(2_000);
		assertThat((String) row.get("stack")).hasSize(16_000);
		assertThat(row).containsEntry("platform", "").containsEntry("app_version", "").containsEntry("device", "");
	}

	@Test
	void refusesAReportWithoutAKindOrAMessage() {
		assertThat(report(null, "{\"kind\": \"crash\", \"message\": \" \"}", "10.0.0.4")).hasStatus(400);
		assertThat(report(null, "{\"message\": \"boom\"}", "10.0.0.4")).hasStatus(400);

		assertThat(jdbc.sql("select count(*) from client_error").query(Long.class).single()).isZero();
	}

	@Test
	void deletingTheAccountDeletesItsReports() {
		String session = guest();
		report(session, REPORT, "10.0.0.5");
		report(null, REPORT, "10.0.0.5");

		assertThat(mvc.delete().uri("/api/me").header("Authorization", "Bearer " + session)).hasStatus(204);

		assertThat(jdbc.sql("select count(*) from client_error").query(Long.class).single()).isEqualTo(1L);
		assertThat(jdbc.sql("select player_id from client_error").query().singleRow().get("player_id")).isNull();
	}

	@Test
	void dropsReportsOlderThanThirtyDays() {
		jdbc.sql("""
				insert into client_error (created_at, platform, app_version, device, kind, message, stack)
				values (:at, 'android', '1.0.7', 'old phone', 'crash', 'old', '')""")
				.param("at", OffsetDateTime.now(ZoneOffset.UTC).minusDays(31)).update();

		report(null, REPORT, "10.0.0.6");

		assertThat(jdbc.sql("select message from client_error").query(String.class).list())
				.containsExactly("NoCredentialException: No credentials available");
	}

	@Test
	void limitsEachAddressToSixtyReportsAnHour() {
		for (int i = 0; i < ClientErrorController.REPORTS_PER_HOUR; i++) {
			assertThat(report(null, REPORT, "10.0.0.7")).hasStatus(204);
		}
		assertThat(report(null, REPORT, "10.0.0.7")).hasStatus(429);
		assertThat(report(null, REPORT, "10.0.0.8")).hasStatus(204);
	}

	@Test
	void refusesEveryoneOnceTheHourHasFiveHundredReports() {
		storeOld(ClientErrors.PER_HOUR, OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(30));

		assertThat(report(null, REPORT, "10.0.0.9")).hasStatus(429);
	}

	@Test
	void keepsOnlyTheNewestTenThousandReports() {
		storeOld(ClientErrors.MAX_ROWS, OffsetDateTime.now(ZoneOffset.UTC).minusDays(2));

		assertThat(report(null, REPORT, "10.0.0.10")).hasStatus(204);

		assertThat(jdbc.sql("select count(*) from client_error").query(Long.class).single()).isEqualTo((long) ClientErrors.MAX_ROWS);
		assertThat(jdbc.sql("select count(*) from client_error where message = 'old 1'").query(Long.class).single()).isZero();
		assertThat(jdbc.sql("select count(*) from client_error where message = 'old 2'").query(Long.class).single()).isEqualTo(1L);
		assertThat(jdbc.sql("select message from client_error order by id desc limit 1").query(String.class).single())
				.isEqualTo("NoCredentialException: No credentials available");
	}

	private void storeOld(int count, OffsetDateTime at) {
		jdbc.sql("""
				insert into client_error (created_at, platform, app_version, device, kind, message, stack)
				select :at, 'android', '1.0.7', 'old phone', 'crash', 'old ' || n, '' from generate_series(1, :count) n""")
				.param("at", at).param("count", count).update();
	}

	private MvcTestResult report(String session, String json, String address) {
		var request = mvc.post().uri("/api/client-errors").header("X-Forwarded-For", address)
				.contentType(MediaType.APPLICATION_JSON).content(json);
		if (session != null) {
			request = request.header("Authorization", "Bearer " + session);
		}
		return request.exchange();
	}

	private String guest() {
		MvcTestResult result = mvc.post().uri("/api/auth/guest").header("X-Forwarded-For", "10.9.9.9").contentType(MediaType.APPLICATION_JSON).content("{}").exchange();
		assertThat(result).hasStatusOk();
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), "$.session");
	}
}
