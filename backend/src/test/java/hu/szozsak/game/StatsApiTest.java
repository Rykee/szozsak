package hu.szozsak.game;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.discord.FakeDiscord;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.words.WordRepository;
import java.io.IOException;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatsApiTest {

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

	long torna;

	@BeforeEach
	void emptyTables() {
		jdbc.sql("truncate word, daily_puzzle, attempt restart identity cascade").update();
		torna = words.put(Word.parse("torna"), true, null).id();
		words.put(Word.parse("kapta"), false, null);
	}

	private void day(LocalDate date, String... guesses) {
		jdbc.sql("insert into daily_puzzle (puzzle_date, word_id) values (:date, :word)").param("date", date).param("word", torna).update();
		for (int i = 0; i < guesses.length; i++) {
			jdbc.sql("insert into attempt (puzzle_date, discord_user_id, attempt_no, letters) values (:date, 5, :n, :letters)")
					.param("date", date).param("n", i + 1).param("letters", Word.parse(guesses[i]).key()).update();
		}
	}

	@Test
	void countsFinishedDaysAndStreaks() {
		LocalDate today = calendar.today();
		day(today.minusDays(5), "torna");
		day(today.minusDays(4), "kapta");
		day(today.minusDays(3), "kapta", "torna");
		day(today.minusDays(2), "torna");
		day(today.minusDays(1), "kapta", "kapta", "torna");
		day(today, "kapta");
		assertThat(mvc.get().uri("/api/stats").header("Authorization", "Bearer player-5")).hasStatusOk().bodyJson().isEqualTo("""
				{"played": 5, "wins": 4, "winRate": 80, "currentStreak": 3, "longestStreak": 3}
				""");
	}

	@Test
	void aNewPlayerHasNoGames() {
		assertThat(mvc.get().uri("/api/stats").header("Authorization", "Bearer player-6")).hasStatusOk().bodyJson().isEqualTo("""
				{"played": 0, "wins": 0, "winRate": 0, "currentStreak": 0, "longestStreak": 0}
				""");
		assertThat(mvc.get().uri("/api/stats")).hasStatus(401);
	}
}
