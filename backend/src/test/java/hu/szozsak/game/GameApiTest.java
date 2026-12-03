package hu.szozsak.game;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.discord.FakeDiscord;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.words.WordRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GameApiTest {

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
	JdbcClient jdbc;

	@Autowired
	WordRepository words;

	@Autowired
	GameService games;

	@Autowired
	PuzzleCalendar calendar;

	int today;

	@BeforeEach
	void todaysAnswerIsTorna() {
		jdbc.sql("truncate word, daily_puzzle, attempt restart identity cascade").update();
		words.put(Word.parse("torna"), true, null);
		for (String guess : List.of("aorta", "kapta", "darab", "alapa", "harap", "asszony")) {
			words.put(Word.parse(guess), false, null);
		}
		today = calendar.number(calendar.today());
	}

	@Test
	void aNewGameHasNoAttemptsAndHidesTheAnswer() {
		assertThat(get(1)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"puzzleNumber": %d, "wordLength": 5, "maxAttempts": 6, "status": "IN_PROGRESS",
				 "attemptsLeft": 6, "attempts": [], "answer": null}
				""".formatted(today));
	}

	@Test
	void playingToAWin() {
		assertThat(attempt(1, today, "a", "o", "r", "t", "a")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"status": "IN_PROGRESS", "attemptsLeft": 5, "answer": null,
				 "attempts": [{"letters": ["a", "o", "r", "t", "a"], "marks": ["GREY", "GREEN", "GREEN", "YELLOW", "GREEN"]}]}
				""");
		assertThat(attempt(1, today, "t", "o", "r", "n", "a")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"status": "WON", "attemptsLeft": 0, "answer": {"word": "torna", "letters": ["t", "o", "r", "n", "a"]}}
				""");
		assertThat(attempt(1, today, "k", "a", "p", "t", "a")).hasStatus(409).bodyJson().extractingPath("$.code").isEqualTo("GAME_OVER");
	}

	@Test
	void sixMissesLoseAndRevealTheAnswer() {
		for (int i = 0; i < 5; i++) {
			assertThat(attempt(1, today, "k", "a", "p", "t", "a")).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("IN_PROGRESS");
		}
		assertThat(attempt(1, today, "d", "a", "r", "a", "b")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"status": "LOST", "attemptsLeft": 0, "answer": {"word": "torna"}}
				""");
		assertThat(attempt(1, today, "t", "o", "r", "n", "a")).hasStatus(409);
	}

	@Test
	void rejectedGuessesDoNotUseAnAttempt() {
		assertThat(attempt(1, today - 1, "k", "a", "p", "t", "a")).hasStatus(409).bodyJson().extractingPath("$.code").isEqualTo("PUZZLE_EXPIRED");
		assertThat(attempt(1, today, "k", "a", "p", "t", "q")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("NOT_IN_WORD_LIST");
		assertThat(attempt(1, today, "k", "a", "p", "t", "ä")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("INVALID_WORD");
		assertThat(attempt(1, today, "k", "a", "p", "t")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("INVALID_WORD");
		assertThat(get(1)).bodyJson().extractingPath("$.attemptsLeft").isEqualTo(6);
	}

	@Test
	void inflectedFormsKnownToHunspellAreValidGuesses() {
		assertThat(attempt(1, today, "h", "á", "z", "a", "m")).hasStatusOk().bodyJson().extractingPath("$.attemptsLeft").isEqualTo(5);
		assertThat(attempt(1, today, "p", "é", "t", "e", "r")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("NOT_IN_WORD_LIST");
	}

	@Test
	void tilesThatSpellAShorterWordAreTooShort() {
		assertThat(attempt(1, today, "a", "n", "y", "á", "d")).hasStatus(422).bodyJson().isLenientlyEqualTo("""
				{"code": "INVALID_WORD", "message": "Túl rövid."}
				""");
		assertThat(attempt(1, today, "e", "n", "y", "é", "m")).hasStatus(422).bodyJson().extractingPath("$.message").isEqualTo("Túl rövid.");
		assertThat(get(1)).bodyJson().extractingPath("$.attemptsLeft").isEqualTo(6);
	}

	@Test
	void anotherFiveLetterReadingIsPlayedAsTyped() {
		assertThat(attempt(1, today, "a", "s", "sz", "o", "ny")).hasStatusOk().bodyJson()
				.extractingPath("$.attempts[0].letters").asArray().containsExactly("a", "s", "sz", "o", "ny");
		assertThat(attempt(1, today, "a", "sz", "sz", "o", "ny")).hasStatusOk().bodyJson()
				.extractingPath("$.attempts[1].letters").asArray().containsExactly("a", "sz", "sz", "o", "ny");
	}

	@Test
	void aStoredSplitCompoundIsAValidGuess() {
		words.put(Word.parse("pác|só"), false, null);
		assertThat(attempt(1, today, "p", "á", "c", "s", "ó")).hasStatusOk().bodyJson().extractingPath("$.attemptsLeft").isEqualTo(5);
	}

	@Test
	void lettersAreNormalized() {
		assertThat(attempt(1, today, "T", "O", "R", "N", "A")).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("WON");
	}

	@Test
	void digraphsAreSingleLetters() {
		assertThat(attempt(1, today, "a", "sz", "sz", "o", "ny")).hasStatusOk().bodyJson().extractingPath("$.attempts[0].marks")
				.asArray().containsExactly("YELLOW", "GREY", "GREY", "YELLOW", "GREY");
	}

	@Test
	void reopeningRestoresTheGame() {
		attempt(1, today, "a", "o", "r", "t", "a");
		attempt(1, today, "k", "a", "p", "t", "a");
		assertThat(get(1)).bodyJson().isLenientlyEqualTo("""
				{"attemptsLeft": 4, "attempts": [
				  {"letters": ["a", "o", "r", "t", "a"], "marks": ["GREY", "GREEN", "GREEN", "YELLOW", "GREEN"]},
				  {"letters": ["k", "a", "p", "t", "a"], "marks": ["GREY", "GREY", "GREY", "YELLOW", "GREEN"]}]}
				""");
	}

	@Test
	void playersHaveSeparateGames() {
		attempt(1, today, "t", "o", "r", "n", "a");
		assertThat(get(1)).bodyJson().extractingPath("$.status").isEqualTo("WON");
		assertThat(get(2)).bodyJson().extractingPath("$.status").isEqualTo("IN_PROGRESS");
	}

	@Test
	void theAnswerStaysPlayableAfterAnAdminDeletesIt() {
		get(1);
		words.delete(Word.parse("torna"));
		assertThat(attempt(1, today, "t", "o", "r", "n", "a")).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("WON");
	}

	@Test
	void concurrentGuessesNeverExceedSixAttempts() throws Exception {
		DiscordUserId player = new DiscordUserId(7);
		int threads = 12;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<String>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			results.add(pool.submit(() -> {
				start.await();
				try {
					games.play(player, today, Word.parse("kapta"));
					return "ok";
				} catch (RuntimeException e) {
					return e.getClass().getSimpleName();
				}
			}));
		}
		start.countDown();
		int ok = 0;
		for (Future<String> result : results) {
			String outcome = result.get();
			if (outcome.equals("ok")) {
				ok++;
			} else {
				assertThat(outcome).isIn("AttemptConflictException", "GameOverException");
			}
		}
		pool.shutdown();
		List<Integer> numbers = jdbc.sql("select attempt_no from attempt where discord_user_id = 7 order by attempt_no")
				.query(Integer.class).list();
		assertThat(numbers).hasSize(ok).hasSizeLessThanOrEqualTo(6);
		for (int i = 0; i < numbers.size(); i++) {
			assertThat(numbers.get(i)).isEqualTo(i + 1);
		}
	}

	@Test
	void requiresAPlayer() {
		assertThat(mvc.get().uri("/api/puzzle/today")).hasStatus(401);
		assertThat(mvc.post().uri("/api/puzzle/today/attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"puzzleNumber\": 1, \"letters\": []}")).hasStatus(401);
	}

	private MvcTestResult get(int player) {
		return mvc.get().uri("/api/puzzle/today").header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult attempt(int player, int puzzleNumber, String... letters) {
		String json = "{\"puzzleNumber\": %d, \"letters\": [%s]}".formatted(puzzleNumber,
				String.join(", ", java.util.Arrays.stream(letters).map(l -> "\"" + l + "\"").toList()));
		return mvc.post().uri("/api/puzzle/today/attempts").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}
}
