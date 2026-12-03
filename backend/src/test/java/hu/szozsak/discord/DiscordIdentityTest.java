package hu.szozsak.discord;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(properties = {"szozsak.discord.client-id=test-client", "szozsak.discord.client-secret=test-secret"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DiscordIdentityTest {

	static final FakeDiscord DISCORD;

	static {
		try {
			DISCORD = new FakeDiscord();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void discordApi(DynamicPropertyRegistry registry) {
		registry.add("szozsak.discord.api-base", DISCORD::baseUrl);
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	DiscordClient discord;

	@Test
	void exchangesAGoodCode() {
		assertThat(mvc.post().uri("/api/auth/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"good-code\"}"))
				.hasStatusOk().bodyJson().isEqualTo("{\"access_token\": \"good-token\"}");
	}

	@Test
	void rejectsABadCode() {
		assertThat(mvc.post().uri("/api/auth/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"bad\"}"))
				.hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CODE");
		assertThat(mvc.post().uri("/api/auth/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"\"}"))
				.hasStatus(400);
	}

	@Test
	void aValidTokenIdentifiesThePlayerAndIsCached() {
		int before = DISCORD.userLookups.get();
		for (int i = 0; i < 3; i++) {
			assertThat(mvc.get().uri("/api/me").header("Authorization", "Bearer good-token"))
					.hasStatusOk().bodyJson().isEqualTo("{\"userId\": \"" + FakeDiscord.USER_ID + "\"}");
		}
		assertThat(DISCORD.userLookups.get() - before).isLessThanOrEqualTo(1);
	}

	@Test
	void theDisplayNameIsTheGlobalNameElseTheUsername() {
		assertThat(discord.resolve("player-5")).hasValueSatisfying(user -> assertThat(user.displayName()).isEqualTo("Player 5"));
		assertThat(discord.resolve("good-token")).hasValueSatisfying(user -> assertThat(user.displayName()).isEqualTo("tester"));
	}

	@Test
	void anInvalidOrMissingTokenIsUnauthorized() {
		assertThat(mvc.get().uri("/api/me").header("Authorization", "Bearer forged")).hasStatus(401);
		assertThat(mvc.get().uri("/api/me")).hasStatus(401);
		assertThat(mvc.get().uri("/api/puzzle/today")).hasStatus(401);
	}

	@Test
	void discordOutageIsServiceUnavailable() {
		assertThat(mvc.get().uri("/api/me").header("Authorization", "Bearer broken-token"))
				.hasStatus(503).bodyJson().extractingPath("$.code").isEqualTo("DISCORD_UNAVAILABLE");
	}
}
