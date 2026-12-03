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

/** Everyone's daily record, ranked. Today counts only once it is decided. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DailyLeaderboardApiTest {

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
	void todaysAnswerIsTornaAndEarlierDaysKapta() {
		jdbc.sql("truncate word, daily_puzzle, attempt, player restart identity cascade").update();
		words.put(Word.parse("torna"), true, null);
		for (String word : List.of("kapta", "aorta", "darab", "alapa", "harap")) {
			words.put(Word.parse(word), word.equals("kapta"), null);
		}
		today = calendar.today();
		puzzle(today, "t|o|r|n|a");
		for (int daysAgo = 1; daysAgo <= 3; daysAgo++) {
			puzzle(today.minusDays(daysAgo), "k|a|p|t|a");
		}
	}

	@Test
	void moreWinsRankFirstThenFewerGuessesPerWin() {
		for (int player = 1; player <= 3; player++) {
			assertThat(openToday(player)).hasStatusOk();
		}
		wins(1, 1, 2);
		wins(1, 2, 3);
		wins(2, 1, 1);
		wins(2, 3, 4);
		wins(3, 1, 4);
		wins(3, 2, 4);
		wins(3, 3, 4);
		attempts(4, today.minusDays(1), "a|o|r|t|a");

		assertThat(leaderboard(2)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"entries": [
				  {"place": 1, "name": "Player 3", "you": false, "wins": 3, "played": 3, "averageAttempts": 4.0, "currentStreak": 3},
				  {"place": 2, "name": "Player 1", "you": false, "wins": 2, "played": 2, "averageAttempts": 2.5, "currentStreak": 2},
				  {"place": 2, "name": "Player 2", "you": true, "wins": 2, "played": 2, "averageAttempts": 2.5, "currentStreak": 1},
				  {"place": 4, "name": "Játékos", "you": false, "wins": 0, "played": 1, "averageAttempts": null, "currentStreak": 0}],
				 "you": null}
				""");
	}

	@Test
	void todayCountsOnlyOnceItIsDecided() {
		openToday(1);
		assertThat(guess(1, "k", "a", "p", "t", "a")).hasStatusOk();
		assertThat(read(leaderboard(1), "$.entries")).isEqualTo(List.of());

		assertThat(guess(1, "t", "o", "r", "n", "a")).hasStatusOk();
		MvcTestResult won = leaderboard(1);
		assertThat(read(won, "$.entries[0].wins")).isEqualTo(1);
		assertThat(read(won, "$.entries[0].averageAttempts")).isEqualTo(2.0);
		assertThat(read(won, "$.entries[0].name")).isEqualTo("Player 1");
	}

	@Test
	void yourRowFollowsTheTopTwentyWhenYouAreBelowThem() {
		for (int player = 1; player <= 21; player++) {
			wins(player, 1, 1);
		}
		attempts(22, today.minusDays(1), "a|o|r|t|a");
		MvcTestResult board = leaderboard(22);
		assertThat(read(board, "$.entries.length()")).isEqualTo(20);
		assertThat(read(board, "$.entries[*].place")).isEqualTo(List.of(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1));
		assertThat(read(board, "$.you.place")).isEqualTo(22);
		assertThat(read(board, "$.you.you")).isEqualTo(true);
		assertThat(read(leaderboard(1), "$.you")).isNull();
	}

	@Test
	void requiresAPlayer() {
		assertThat(mvc.get().uri("/api/leaderboard/daily")).hasStatus(401);
		assertThat(mvc.get().uri("/api/leaderboard/matches")).hasStatus(401);
	}

	/** The player solves the day so many days ago, with the given number of guesses. */
	private void wins(int player, int daysAgo, int guesses) {
		String[] played = new String[guesses];
		for (int i = 0; i < guesses - 1; i++) {
			played[i] = List.of("a|o|r|t|a", "d|a|r|a|b", "h|a|r|a|p", "a|l|a|p|a", "a|o|r|t|a").get(i);
		}
		played[guesses - 1] = "k|a|p|t|a";
		attempts(player, today.minusDays(daysAgo), played);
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

	private MvcTestResult openToday(int player) {
		return mvc.get().uri("/api/puzzle/today").header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult guess(int player, String... letters) {
		String json = "{\"puzzleNumber\": %d, \"letters\": [%s]}".formatted(calendar.number(today),
				String.join(", ", java.util.Arrays.stream(letters).map(l -> "\"" + l + "\"").toList()));
		return mvc.post().uri("/api/puzzle/today/attempts").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private MvcTestResult leaderboard(int player) {
		return mvc.get().uri("/api/leaderboard/daily").header("Authorization", "Bearer player-" + player).exchange();
	}

	private static Object read(MvcTestResult result, String path) {
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
	}
}
