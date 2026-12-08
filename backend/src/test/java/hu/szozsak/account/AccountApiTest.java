package hu.szozsak.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.discord.FakeDiscord;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Signing in as a guest, with a password, or with Discord, Google or Facebook, and the account itself. */
@SpringBootTest(properties = {
		"szozsak.discord.client-id=test-client", "szozsak.discord.client-secret=test-secret",
		"szozsak.google.client-id=g-client", "szozsak.google.client-secret=g-secret",
		"szozsak.facebook.app-id=f-app", "szozsak.facebook.app-secret=f-secret",
		"szozsak.auth.redirect-uris=https://szozsak.example/,http://localhost:5173/"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountApiTest {

	static final FakeDiscord PROVIDERS;

	static {
		try {
			PROVIDERS = new FakeDiscord();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void providers(DynamicPropertyRegistry registry) {
		registry.add("szozsak.discord.api-base", PROVIDERS::baseUrl);
		registry.add("szozsak.google.token-url", () -> PROVIDERS.baseUrl() + "/google/token");
		registry.add("szozsak.google.userinfo-url", () -> PROVIDERS.baseUrl() + "/google/userinfo");
		registry.add("szozsak.google.tokeninfo-url", () -> PROVIDERS.baseUrl() + "/google/tokeninfo");
		registry.add("szozsak.facebook.graph-base", () -> PROVIDERS.baseUrl() + "/facebook");
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void onlyTheTestPlayersExist() {
		jdbc.sql("delete from player where id > 40").update();
		jdbc.sql("delete from session where player_id <= 40 and last_used_at < timestamptz '2100-01-01'").update();
	}

	@Test
	void theProvidersThatAreSetUpAreListed() {
		assertThat(mvc.get().uri("/api/auth/providers")).hasStatusOk().bodyJson()
				.isStrictlyEqualTo("{\"discord\": \"test-client\", \"google\": \"g-client\", \"facebook\": \"f-app\"}");
	}

	@Test
	void aGuestPlaysAtOnceUnderAMadeUpName() {
		String session = session(post("/api/auth/guest", null, "{}"));
		MvcTestResult me = me(session);
		assertThat(me).hasStatusOk();
		assertThat((String) read(me, "$.name")).matches("Vendég \\d{4}");
		assertThat(read(me, "$.guest")).isEqualTo(true);
		assertThat(read(me, "$.logins")).isEqualTo(List.of());
		assertThat(mvc.get().uri("/api/puzzle/history").header("Authorization", "Bearer " + session)).hasStatusOk();
	}

	@Test
	void registeringMakesAnAccountNamedAfterItsUsername() {
		String session = session(register(null, "Kata_92", "titkos-jelszo"));
		MvcTestResult me = me(session);
		assertThat(read(me, "$.name")).isEqualTo("Kata_92");
		assertThat(read(me, "$.username")).isEqualTo("Kata_92");
		assertThat(read(me, "$.guest")).isEqualTo(false);
		assertThat(read(me, "$.logins")).isEqualTo(List.of("PASSWORD"));
	}

	@Test
	void aGuestWhoRegistersKeepsTheirAccount() {
		String guest = session(post("/api/auth/guest", null, "{}"));
		String guestId = (String) read(me(guest), "$.id");
		String registered = session(register(guest, "álmos.béla", "titkos-jelszo"));
		assertThat(read(me(registered), "$.id")).isEqualTo(guestId);
		assertThat(read(me(registered), "$.name")).isEqualTo("álmos.béla");
		assertThat(read(me(guest), "$.guest")).isEqualTo(false);
	}

	@Test
	void usernamesAreUniqueWhateverTheirCase() {
		register(null, "Zsofi", "titkos-jelszo");
		assertError(register(null, "zsofi", "masik-jelszo"), 409, "USERNAME_TAKEN");
	}

	@Test
	void usernamesAndPasswordsHaveRules() {
		assertError(register(null, "ab", "titkos-jelszo"), 422, "INVALID_USERNAME");
		assertError(register(null, "van szóköz", "titkos-jelszo"), 422, "INVALID_USERNAME");
		assertError(register(null, "Bence", "rovid"), 422, "INVALID_PASSWORD");
		assertError(register(null, "Bence", "ő".repeat(40)), 422, "INVALID_PASSWORD");
	}

	@Test
	void anAccountHasOnePasswordLogin() {
		String session = session(register(null, "Elso", "titkos-jelszo"));
		assertError(register(session, "Masodik", "titkos-jelszo"), 409, "ALREADY_HAS_PASSWORD");
	}

	@Test
	void loggingInOpensTheAccountOnAnotherDevice() {
		String first = session(register(null, "Dani", "titkos-jelszo"));
		String second = session(logIn("DANI", "titkos-jelszo"));
		assertThat(second).isNotEqualTo(first);
		assertThat(read(me(second), "$.id")).isEqualTo(read(me(first), "$.id"));
	}

	@Test
	void aWrongPasswordOrUnknownUserIsTheSameError() {
		register(null, "Reka", "titkos-jelszo");
		assertError(logIn("Reka", "rossz-jelszo"), 400, "INVALID_LOGIN");
		assertError(logIn("Nincsilyen", "titkos-jelszo"), 400, "INVALID_LOGIN");
	}

	@Test
	void tenFailuresRestAUsername() {
		register(null, "Tamas", "titkos-jelszo");
		for (int i = 0; i < 10; i++) {
			assertError(logIn("Tamas", "rossz-jelszo"), 400, "INVALID_LOGIN");
		}
		assertError(logIn("Tamas", "titkos-jelszo"), 429, "TOO_MANY_ATTEMPTS");
	}

	@Test
	void loggingOutEndsOnlyThatSession() {
		String first = session(register(null, "Marton", "titkos-jelszo"));
		String second = session(logIn("Marton", "titkos-jelszo"));
		assertThat(post("/api/auth/logout", first, null)).hasStatus(204);
		assertThat(me(first)).hasStatus(401);
		assertThat(me(second)).hasStatusOk();
	}

	@Test
	void theDiscordActivitysCodeSignsInAndHandsBackDiscordsToken() {
		MvcTestResult first = post("/api/auth/discord", null, "{\"code\": \"good-code\"}");
		assertThat(read(first, "$.discordAccessToken")).isEqualTo("good-token");
		MvcTestResult me = me(session(first));
		assertThat(read(me, "$.name")).isEqualTo("tester");
		assertThat(read(me, "$.logins")).isEqualTo(List.of("DISCORD"));
		String again = session(post("/api/auth/discord", null, "{\"code\": \"good-code\"}"));
		assertThat(read(me(again), "$.id")).isEqualTo(read(me, "$.id"));
	}

	@Test
	void aPlayerFromBeforeAccountsKeepsTheirDiscordAccount() {
		long snowflake = Long.parseLong(FakeDiscord.USER_ID);
		jdbc.sql("insert into player (id, display_name, created_at) values (:id, 'Régi Név', now())").param("id", snowflake).update();
		jdbc.sql("insert into login_identity values ('DISCORD', :subject, :id, now())")
				.param("subject", FakeDiscord.USER_ID).param("id", snowflake).update();
		MvcTestResult me = me(session(post("/api/auth/discord", null, "{\"code\": \"good-code\"}")));
		assertThat(read(me, "$.id")).isEqualTo(FakeDiscord.USER_ID);
		assertThat(read(me, "$.name")).isEqualTo("Régi Név");
	}

	@Test
	void theWebsitesDiscordLoginNeedsOneOfOurRedirects() {
		assertThat(post("/api/auth/discord", null, "{\"code\": \"web-code\", \"redirectUri\": \"" + FakeDiscord.REDIRECT + "\"}")).hasStatusOk();
		assertError(post("/api/auth/discord", null, "{\"code\": \"web-code\", \"redirectUri\": \"https://evil.example/\"}"), 400, "INVALID_REDIRECT");
		assertError(post("/api/auth/discord", null, "{\"code\": \"web-code\", \"redirectUri\": \"http://localhost:5173/\"}"), 400, "INVALID_CODE");
		assertError(post("/api/auth/discord", null, "{\"code\": \"web-code\"}"), 400, "INVALID_CODE");
	}

	@Test
	void googleAndFacebookNeedARedirect() {
		assertError(post("/api/auth/google", null, "{\"code\": \"google-code\"}"), 400, "INVALID_REDIRECT");
		assertError(post("/api/auth/facebook", null, "{\"code\": \"fb-code\"}"), 400, "INVALID_REDIRECT");
	}

	@Test
	void googleSignsInByTheGivenName() {
		MvcTestResult me = me(session(post("/api/auth/google", null, code("google-code"))));
		assertThat(read(me, "$.name")).isEqualTo("Gábor");
		assertThat(read(me, "$.logins")).isEqualTo(List.of("GOOGLE"));
		assertThat(read(me, "$.username")).isNull();
	}

	@Test
	void androidSignsInToTheSameGoogleAccountWithAnIdToken() {
		String fromWebsite = session(post("/api/auth/google", null, code("google-code")));
		String fromAndroid = session(post("/api/auth/google/id-token", null, "{\"idToken\": \"g-id-token\"}"));
		assertThat(read(me(fromAndroid), "$.id")).isEqualTo(read(me(fromWebsite), "$.id"));
		assertThat(read(me(fromAndroid), "$.name")).isEqualTo("Gábor");
	}

	@Test
	void anIdTokenForAnotherAppOrAForgedOneIsRefused() {
		assertError(post("/api/auth/google/id-token", null, "{\"idToken\": \"other-app-token\"}"), 400, "INVALID_CODE");
		assertError(post("/api/auth/google/id-token", null, "{\"idToken\": \"forged\"}"), 400, "INVALID_CODE");
	}

	@Test
	void facebookSignsInWithAProofOfOurSecret() {
		MvcTestResult me = me(session(post("/api/auth/facebook", null, code("fb-code"))));
		assertThat(read(me, "$.name")).isEqualTo("Fanni Facebook");
		assertThat(read(me, "$.logins")).isEqualTo(List.of("FACEBOOK"));
	}

	@Test
	void aRefusedCodeOrAnOutageIsReported() {
		assertError(post("/api/auth/google", null, code("stale-code")), 400, "INVALID_CODE");
		assertError(post("/api/auth/discord", null, "{\"code\": \"broken-code\"}"), 503, "PROVIDER_UNAVAILABLE");
	}

	@Test
	void aSignedInPlayerAddsAnotherLoginToTheirAccount() {
		String session = session(register(null, "Lili", "titkos-jelszo"));
		String id = (String) read(me(session), "$.id");
		String withGoogle = session(post("/api/auth/google", session, code("google-code")));
		assertThat(read(me(withGoogle), "$.id")).isEqualTo(id);
		assertThat(read(me(withGoogle), "$.logins")).isEqualTo(List.of("GOOGLE", "PASSWORD"));
		assertThat(read(me(withGoogle), "$.name")).isEqualTo("Lili");
		String fromGoogleAlone = session(post("/api/auth/google", null, code("google-code")));
		assertThat(read(me(fromGoogleAlone), "$.id")).isEqualTo(id);
	}

	@Test
	void aGuestWhoLogsIntoAnExistingAccountMovesToIt() {
		String owner = session(post("/api/auth/facebook", null, code("fb-code")));
		String guest = session(post("/api/auth/guest", null, "{}"));
		String switched = session(post("/api/auth/facebook", guest, code("fb-code")));
		assertThat(read(me(switched), "$.id")).isEqualTo(read(me(owner), "$.id"));
		assertThat(read(me(guest), "$.guest")).isEqualTo(true);
	}

	@Test
	void renamingChangesTheNameOthersSee() {
		String session = session(post("/api/auth/guest", null, "{}"));
		assertThat(rename(session, "  Ádám  ")).hasStatusOk().bodyJson().extractingPath("$.name").isEqualTo("Ádám");
		assertThat(read(me(session), "$.name")).isEqualTo("Ádám");
		assertError(rename(session, "   "), 422, "INVALID_NAME");
		assertError(rename(session, "x".repeat(25)), 422, "INVALID_NAME");
	}

	@Test
	void deletingAnAccountForgetsThePersonButNotOthersMatches() {
		String session = session(register(null, "Torlendo", "titkos-jelszo"));
		long id = Long.parseLong((String) read(me(session), "$.id"));
		jdbc.sql("insert into word (letters, is_answer) values ('t|o|r|n|a', true) on conflict do nothing").update();
		long word = jdbc.sql("select id from word where letters = 't|o|r|n|a'").query(Long.class).single();
		long match = jdbc.sql("insert into match (code, word_id, host_id, created_at) values ('DELTA', :word, 1, now()) returning id")
				.param("word", word).query(Long.class).single();
		jdbc.sql("insert into match_player values (:match, :id, 'Torlendo', now())").param("match", match).param("id", id).update();

		assertThat(mvc.delete().uri("/api/me").header("Authorization", "Bearer " + session)).hasStatus(204);
		assertThat(me(session)).hasStatus(401);
		assertError(logIn("Torlendo", "titkos-jelszo"), 400, "INVALID_LOGIN");
		assertThat(jdbc.sql("select display_name from match_player where match_id = :match").param("match", match).query(String.class).single())
				.isEqualTo("Törölt játékos");
		assertThat(jdbc.sql("select count(*) from player where id = :id").param("id", id).query(Long.class).single()).isZero();
		jdbc.sql("delete from match_player where match_id = :match").param("match", match).update();
		jdbc.sql("delete from match where id = :match").param("match", match).update();
	}

	@Test
	void anUnknownSessionIsNobody() {
		assertThat(me("forged")).hasStatus(401);
		assertThat(mvc.get().uri("/api/me")).hasStatus(401);
		assertThat(mvc.get().uri("/api/puzzle/today")).hasStatus(401);
	}

	private MvcTestResult register(String session, String username, String password) {
		return post("/api/auth/register", session, "{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, password));
	}

	private MvcTestResult logIn(String username, String password) {
		return post("/api/auth/login", null, "{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, password));
	}

	private MvcTestResult rename(String session, String name) {
		return mvc.patch().uri("/api/me").header("Authorization", "Bearer " + session)
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"%s\"}".formatted(name)).exchange();
	}

	private static String code(String code) {
		return "{\"code\": \"%s\", \"redirectUri\": \"%s\"}".formatted(code, FakeDiscord.REDIRECT);
	}

	private MvcTestResult post(String uri, String session, String json) {
		var request = mvc.post().uri(uri);
		if (session != null) {
			request = request.header("Authorization", "Bearer " + session);
		}
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private MvcTestResult me(String session) {
		return mvc.get().uri("/api/me").header("Authorization", "Bearer " + session).exchange();
	}

	private static String session(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return (String) read(result, "$.session");
	}

	private void assertError(MvcTestResult result, int status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private static Object read(MvcTestResult result, String path) {
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
	}
}
