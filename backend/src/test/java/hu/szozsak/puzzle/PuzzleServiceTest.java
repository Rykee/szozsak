package hu.szozsak.puzzle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.domain.Word;
import hu.szozsak.words.WordRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(properties = "szozsak.admin-key=test-key")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PuzzleServiceTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 3);

	@Autowired
	PuzzleService puzzles;

	@Autowired
	WordRepository words;

	@Autowired
	PuzzleCalendar calendar;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	MockMvcTester mvc;

	@BeforeEach
	void emptyTables() {
		jdbc.sql("truncate word, daily_puzzle restart identity cascade").update();
	}

	@Test
	void sameDayGivesSameWord() {
		words.put(Word.parse("torna"), true, null);
		words.put(Word.parse("kapta"), true, null);
		words.put(Word.parse("aorta"), true, null);
		String first = puzzles.puzzleFor(DAY).answer().word().text();
		for (int i = 0; i < 10; i++) {
			assertThat(puzzles.puzzleFor(DAY).answer().word().text()).isEqualTo(first);
		}
		assertThat(puzzles.puzzleFor(DAY).number()).isEqualTo(3);
	}

	@Test
	void concurrentFirstRequestsCreateOnePuzzle() throws Exception {
		for (String w : List.of("torna", "kapta", "aorta", "darab", "alapa")) {
			words.put(Word.parse(w), true, null);
		}
		int threads = 20;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<Long>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			results.add(pool.submit(() -> {
				start.await();
				return puzzles.puzzleFor(DAY).answer().id();
			}));
		}
		start.countDown();
		Set<Long> ids = results.stream().map(f -> {
			try {
				return f.get();
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}).collect(Collectors.toSet());
		pool.shutdown();
		assertThat(ids).hasSize(1);
		assertThat(jdbc.sql("select count(*) from daily_puzzle").query(Long.class).single()).isEqualTo(1);
	}

	@Test
	void unusedWordsComeFirstThenTheLeastRecentlyUsed() {
		words.put(Word.parse("torna"), true, null);
		words.put(Word.parse("kapta"), true, null);
		String day1 = puzzles.puzzleFor(DAY).answer().word().text();
		String day2 = puzzles.puzzleFor(DAY.plusDays(1)).answer().word().text();
		String day3 = puzzles.puzzleFor(DAY.plusDays(2)).answer().word().text();
		assertThat(Set.of(day1, day2)).containsExactlyInAnyOrder("torna", "kapta");
		assertThat(day3).isEqualTo(day1);
	}

	@Test
	void thePickIsWeightedByFrequency() {
		words.put(Word.parse("torna"), true, 0.0009);
		words.put(Word.parse("kapta"), true, 0.0001);
		int trials = 400;
		int torna = 0;
		for (int i = 0; i < trials; i++) {
			jdbc.sql("truncate daily_puzzle cascade").update();
			if (puzzles.puzzleFor(DAY).answer().word().text().equals("torna")) {
				torna++;
			}
		}
		// Expected 360 of 400 (90%). The standard deviation is 6, so 320..390 fails only on a broken pick.
		assertThat(torna).isBetween(320, 390);
	}

	@Test
	void fridaysIgnoreFrequency() {
		LocalDate friday = LocalDate.of(2026, 12, 4);
		assertThat(friday.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.FRIDAY);
		assertThat(DAY.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.THURSDAY);
		words.put(Word.parse("torna"), true, 0.0009);
		words.put(Word.parse("kapta"), true, 0.0001);
		int trials = 400;
		int torna = 0;
		for (int i = 0; i < trials; i++) {
			jdbc.sql("truncate daily_puzzle cascade").update();
			if (puzzles.puzzleFor(friday).answer().word().text().equals("torna")) {
				torna++;
			}
		}
		// Uniform: expected 200 of 400, standard deviation 10. Weighted would give about 360.
		assertThat(torna).isBetween(160, 240);
	}

	@Test
	void unknownFrequencyWeighsLikeZipfThree() {
		words.put(Word.parse("torna"), true, null);
		words.put(Word.parse("kapta"), true, 0.000001);
		int trials = 400;
		int torna = 0;
		for (int i = 0; i < trials; i++) {
			jdbc.sql("truncate daily_puzzle cascade").update();
			if (puzzles.puzzleFor(DAY).answer().word().text().equals("torna")) {
				torna++;
			}
		}
		assertThat(torna).isBetween(150, 250);
	}

	@Test
	void guessOnlyAndDeletedWordsAreNeverPicked() {
		words.put(Word.parse("kapta"), false, null);
		words.put(Word.parse("aorta"), true, null);
		words.delete(Word.parse("aorta"));
		words.put(Word.parse("torna"), true, null);
		for (int day = 0; day < 5; day++) {
			assertThat(puzzles.puzzleFor(DAY.plusDays(day)).answer().word().text()).isEqualTo("torna");
		}
	}

	@Test
	void deletingTodaysWordKeepsTodaysPuzzle() {
		words.put(Word.parse("torna"), true, null);
		words.put(Word.parse("kapta"), true, null);
		Word today = puzzles.puzzleFor(DAY).answer().word();
		words.delete(today);
		assertThat(puzzles.puzzleFor(DAY).answer().word()).isEqualTo(today);
		assertThat(puzzles.puzzleFor(DAY.plusDays(1)).answer().word()).isNotEqualTo(today);
	}

	@Test
	void emptyPoolIsUnavailable() {
		words.put(Word.parse("kapta"), false, null);
		assertThatThrownBy(() -> puzzles.puzzleFor(DAY)).isInstanceOf(NoAnswerWordsException.class);
		assertThat(mvc.get().uri("/api/admin/puzzle/today").header("X-Admin-Key", "test-key"))
				.hasStatus(503).bodyJson().extractingPath("$.code").isEqualTo("NO_ANSWER_WORDS");
	}

	@Test
	void adminSeesTodaysWord() {
		words.put(Word.parse("asszony"), true, null);
		assertThat(mvc.get().uri("/api/admin/puzzle/today").header("X-Admin-Key", "test-key"))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("""
						{"puzzleNumber": %d, "word": "asszony", "letters": ["a", "sz", "sz", "o", "ny"]}
						""".formatted(calendar.number(calendar.today())));
		assertThat(mvc.get().uri("/api/admin/puzzle/today")).hasStatus(401);
	}
}
