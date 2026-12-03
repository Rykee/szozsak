package hu.szozsak.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.discord.FakeDiscord;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.words.WordRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** The player's past daily games. Today's answer must never leave through them. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PuzzleHistoryApiTest {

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
	PuzzleCalendar calendar;

	LocalDate today;

	@BeforeEach
	void todaysAnswerIsTorna() {
		jdbc.sql("truncate word, daily_puzzle, attempt restart identity cascade").update();
		words.put(Word.parse("torna"), true, null);
		for (String word : List.of("kapta", "aorta", "darab", "alapa", "harap")) {
			words.put(Word.parse(word), word.equals("kapta"), null);
		}
		today = calendar.today();
		puzzle(today, "t|o|r|n|a");
	}

	@Test
	void anEmptyHistoryHasNoItems() {
		assertThat(history(1, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("{\"items\": [], \"more\": false}");
	}

	@Test
	void aSolvedDayShowsItsBoardAndAnswer() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "a|o|r|t|a", "k|a|p|t|a");
		assertThat(history(1, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"items": [{"puzzleNumber": %d, "date": "%s", "status": "WON",
				            "attempts": [{"letters": ["a", "o", "r", "t", "a"], "marks": ["YELLOW", "GREY", "GREY", "GREEN", "GREEN"]},
				                         {"letters": ["k", "a", "p", "t", "a"], "marks": ["GREEN", "GREEN", "GREEN", "GREEN", "GREEN"]}],
				            "answer": {"word": "kapta", "letters": ["k", "a", "p", "t", "a"]}}],
				 "more": false}
				""".formatted(calendar.number(today.minusDays(1)), today.minusDays(1)));
	}

	@Test
	void aDayThatEndedUnsolvedCountsAsLostEvenBeforeTheSixthAttempt() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "a|o|r|t|a", "d|a|r|a|b", "h|a|r|a|p");
		MvcTestResult result = history(1, "");
		assertThat(read(result, "$.items[0].status")).isEqualTo("LOST");
		assertThat(read(result, "$.items[0].attempts.length()")).isEqualTo(3);
		assertThat(read(result, "$.items[0].answer.word")).isEqualTo("kapta");
	}

	@Test
	void todayIsLeftOutWhileItIsInProgressAndItsAnswerNeverLeaks() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "k|a|p|t|a");
		assertThat(attempt(1, "k", "a", "p", "t", "a")).hasStatusOk();
		assertThat(attempt(1, "d", "a", "r", "a", "b")).hasStatusOk();

		MvcTestResult result = history(1, "");
		assertThat(read(result, "$.items.length()")).isEqualTo(1);
		assertThat(read(result, "$.items[0].answer.word")).isEqualTo("kapta");
		assertThat(body(result)).doesNotContain("torna").doesNotContain("\"o\"");
	}

	@Test
	void todayAppearsOnceItIsWonOrLost() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "k|a|p|t|a");
		attempt(1, "t", "o", "r", "n", "a");
		MvcTestResult won = history(1, "");
		assertThat(read(won, "$.items[*].puzzleNumber")).isEqualTo(List.of(calendar.number(today), calendar.number(today.minusDays(1))));
		assertThat(read(won, "$.items[0].status")).isEqualTo("WON");
		assertThat(read(won, "$.items[0].answer.word")).isEqualTo("torna");

		for (int i = 0; i < 6; i++) {
			attempt(2, "k", "a", "p", "t", "a");
		}
		MvcTestResult lost = history(2, "");
		assertThat(read(lost, "$.items[*].puzzleNumber")).isEqualTo(List.of(calendar.number(today)));
		assertThat(read(lost, "$.items[0].status")).isEqualTo("LOST");
		assertThat(read(lost, "$.items[0].answer.word")).isEqualTo("torna");
	}

	@Test
	void historyHoldsOnlyTheCallersDays() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "k|a|p|t|a");
		assertThat(history(2, "")).bodyJson().isStrictlyEqualTo("{\"items\": [], \"more\": false}");
	}

	@Test
	void historyPagesByTwentyNewestFirst() {
		List<Integer> numbers = new ArrayList<>();
		for (int daysAgo = 1; daysAgo <= 25; daysAgo++) {
			LocalDate date = today.minusDays(daysAgo);
			puzzle(date, "k|a|p|t|a");
			attempts(1, date, "k|a|p|t|a");
			numbers.add(calendar.number(date));
		}
		MvcTestResult first = history(1, "");
		assertThat(read(first, "$.items[*].puzzleNumber")).isEqualTo(numbers.subList(0, 20));
		assertThat(read(first, "$.more")).isEqualTo(true);

		MvcTestResult second = history(1, String.valueOf(numbers.get(19)));
		assertThat(read(second, "$.items[*].puzzleNumber")).isEqualTo(numbers.subList(20, 25));
		assertThat(read(second, "$.more")).isEqualTo(false);

		assertThat(read(history(1, String.valueOf(numbers.get(4))), "$.items.length()")).isEqualTo(20);
		assertThat(read(history(1, String.valueOf(numbers.get(5))), "$.more")).isEqualTo(false);
	}

	@Test
	void aFullPageStillSaysThereIsMoreWhenTodayIsLeftOut() {
		for (int daysAgo = 1; daysAgo <= 21; daysAgo++) {
			puzzle(today.minusDays(daysAgo), "k|a|p|t|a");
			attempts(1, today.minusDays(daysAgo), "k|a|p|t|a");
		}
		attempt(1, "k", "a", "p", "t", "a");
		MvcTestResult page = history(1, "");
		assertThat(read(page, "$.items.length()")).isEqualTo(20);
		assertThat(read(page, "$.more")).isEqualTo(true);
	}

	@Test
	void theDailyGameViewKeepsItsShape() {
		puzzle(today.minusDays(1), "k|a|p|t|a");
		attempts(1, today.minusDays(1), "k|a|p|t|a");
		history(1, "");
		assertThat(mvc.get().uri("/api/puzzle/today").header("Authorization", "Bearer player-1").exchange())
				.hasStatusOk().bodyJson().isStrictlyEqualTo("""
						{"puzzleNumber": %d, "wordLength": 5, "maxAttempts": 6, "status": "IN_PROGRESS",
						 "attemptsLeft": 6, "attempts": [], "answer": null}
						""".formatted(calendar.number(today)));
	}

	@Test
	void requiresAPlayer() {
		assertThat(mvc.get().uri("/api/puzzle/history")).hasStatus(401);
	}

	private void puzzle(LocalDate date, String answer) {
		jdbc.sql("insert into daily_puzzle (puzzle_date, word_id) select :date, id from word where letters = :letters")
				.param("date", date).param("letters", answer).update();
	}

	private void attempts(int player, LocalDate date, String... guesses) {
		for (int i = 0; i < guesses.length; i++) {
			jdbc.sql("insert into attempt (puzzle_date, discord_user_id, attempt_no, letters) values (:date, :player, :no, :letters)")
					.param("date", date).param("player", player).param("no", i + 1).param("letters", guesses[i]).update();
		}
	}

	private MvcTestResult history(int player, String before) {
		return mvc.get().uri("/api/puzzle/history").queryParam("before", before)
				.header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult attempt(int player, String... letters) {
		String json = "{\"puzzleNumber\": %d, \"letters\": [%s]}".formatted(calendar.number(today),
				String.join(", ", java.util.Arrays.stream(letters).map(l -> "\"" + l + "\"").toList()));
		return mvc.post().uri("/api/puzzle/today/attempts").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private static String body(MvcTestResult result) {
		return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
	}

	private static Object read(MvcTestResult result, String path) {
		return JsonPath.read(body(result), path);
	}
}
