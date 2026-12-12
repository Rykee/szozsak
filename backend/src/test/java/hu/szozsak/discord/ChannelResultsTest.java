package hu.szozsak.discord;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.words.WordRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(properties = {"szozsak.discord.client-id=test-client", "szozsak.discord.bot-token=test-bot"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, ChannelResultsTest.PostsBeforeAnswering.class})
class ChannelResultsTest {

	/** Posts on the request's own thread, so a test can tell that nothing was posted. */
	@TestConfiguration
	static class PostsBeforeAnswering {

		@Bean
		TaskExecutor taskExecutor() {
			return new SyncTaskExecutor();
		}
	}

	private static final String INSTANCE = "i-1-gc-10-20";
	private static final int GREEN = 0x3c9f6a;
	private static final int YELLOW = 0xd6a23a;
	private static final int GREY = 0x4c5551;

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
		registry.add("szozsak.discord.cdn-base", DISCORD::baseUrl);
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	WordRepository words;

	@Autowired
	PuzzleCalendar calendar;

	@BeforeEach
	void playerOneCameFromDiscordAndTheAnswerIsTorna() {
		DISCORD.posts.clear();
		jdbc.sql("truncate word, daily_puzzle, attempt, login_identity restart identity cascade").update();
		jdbc.sql("insert into login_identity (provider, subject, player_id, created_at) values ('DISCORD', :subject, 1, now())")
				.param("subject", FakeDiscord.USER_ID).update();
		words.put(Word.parse("torna"), true, null);
		words.put(Word.parse("aorta"), false, null);
		words.put(Word.parse("kapta"), false, null);
	}

	@Test
	void aWonGameIsPostedOnceToTheChannelItWasPlayedIn() {
		assertThat(guess(INSTANCE, "aorta")).hasStatusOk();
		assertThat(DISCORD.posts).isEmpty();
		assertThat(guess(INSTANCE, "torna")).hasStatusOk();
		assertThat(guess(INSTANCE, "torna")).hasStatus(409);

		assertThat(DISCORD.posts).hasSize(1);
		FakeDiscord.Post post = DISCORD.posts.getFirst();
		assertThat(post.channel()).isEqualTo("20");
		assertThat(text(post))
				.contains("\"content\":\"Te\\\\_ster játszott\"")
				.contains("Szózsák #" + today() + ", 2/6")
				.contains("\"url\":\"https://discord.com/activities/test-client\"")
				.contains("\"allowed_mentions\":{\"parse\":[]}")
				.doesNotContain("torna", "aorta");
	}

	@Test
	void theImageShowsTheMarksAndTheAvatar() throws IOException {
		guess(INSTANCE, "aorta");
		guess(INSTANCE, "torna");

		BufferedImage image = image(DISCORD.posts.getFirst());
		assertThat(row(image, 0)).containsExactly(GREY, GREEN, GREEN, YELLOW, GREEN);
		assertThat(row(image, 1)).containsExactly(GREEN, GREEN, GREEN, GREEN, GREEN);
		assertThat(row(image, 2)).doesNotContain(GREEN, YELLOW, GREY);
		assertThat(image.getRGB(460, 400) & 0xffffff).isEqualTo(FakeDiscord.AVATAR_COLOR);
	}

	@Test
	void aLostGameIsPostedToo() {
		for (int i = 0; i < 6; i++) {
			guess(INSTANCE, "kapta");
		}
		assertThat(DISCORD.posts).hasSize(1);
		assertThat(text(DISCORD.posts.getFirst())).contains(", X/6");
	}

	@Test
	void nothingIsPostedOutsideAServerChannelThePlayerIsIn() {
		for (String instance : new String[] {null, "i-1-pc-30", "i-1-gc-10-21", "../../users/@me"}) {
			jdbc.sql("truncate attempt").update();
			assertThat(guess(instance, "torna")).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("WON");
		}
		assertThat(DISCORD.posts).isEmpty();
	}

	@Test
	void thePlayerStillWinsWhenDiscordRefusesThePost() {
		assertThat(guess("i-1-gc-10-403", "torna")).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("WON");
	}

	private MvcTestResult guess(String instance, String word) {
		String letters = word.chars().mapToObj(letter -> "\"" + (char) letter + "\"").collect(Collectors.joining(","));
		return mvc.post().uri("/api/puzzle/today/attempts").header("Authorization", "Bearer player-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"puzzleNumber\": %d, \"letters\": [%s], \"instanceId\": %s}"
						.formatted(today(), letters, instance == null ? "null" : "\"" + instance + "\""))
				.exchange();
	}

	private int today() {
		return calendar.number(calendar.today());
	}

	private static String text(FakeDiscord.Post post) {
		return new String(post.body().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
	}

	private static BufferedImage image(FakeDiscord.Post post) throws IOException {
		byte[] png = post.body().substring(post.body().indexOf("\u0089PNG")).getBytes(StandardCharsets.ISO_8859_1);
		return ImageIO.read(new ByteArrayInputStream(png));
	}

	/** The colours in the middle of a row's five tiles. */
	private static List<Integer> row(BufferedImage image, int row) {
		return IntStream.range(0, 5).mapToObj(column -> image.getRGB(694 + column * 64, 240 + row * 64) & 0xffffff).toList();
	}
}
