package hu.szozsak.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import hu.szozsak.TestcontainersConfiguration;
import hu.szozsak.discord.FakeDiscord;
import hu.szozsak.domain.Player;
import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.Word;
import hu.szozsak.puzzle.PuzzleCalendar;
import hu.szozsak.words.WordRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(properties = {"szozsak.match.max-players=3", "szozsak.match.max-spectators=2"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MatchApiTest.TestClock.class})
class MatchApiTest {

	static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");
	static final MutableClock CLOCK = new MutableClock(T0);
	static final FakeDiscord DISCORD;

	static {
		try {
			DISCORD = new FakeDiscord();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestClock {

		@Bean
		@Primary
		Clock testClock() {
			return CLOCK;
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
	MatchService matches;

	@Autowired
	PuzzleCalendar calendar;

	@BeforeEach
	void theOnlyAnswerIsTorna() {
		jdbc.sql("truncate word, daily_puzzle, attempt restart identity cascade").update();
		words.put(Word.parse("torna"), true, null);
		for (String guess : List.of("aorta", "kapta", "darab", "alapa", "harap")) {
			words.put(Word.parse(guess), false, null);
		}
		CLOCK.set(T0);
	}

	@Test
	void aNewMatchIsALobbyWithTheCallerAsHost() {
		MvcTestResult created = post(1, "/api/matches");
		assertThat(created).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"code": "%s", "status": "LOBBY", "role": "PLAYER", "youAreHost": true, "maxPlayers": 3,
				 "timeLimitSeconds": 600, "maxAttempts": 6, "remainingMs": null, "you": null,
				 "players": [{"id": "1", "name": "Player 1", "you": true, "host": true, "status": "IN_PROGRESS", "marks": [],
				              "letters": [], "attempts": 0, "solvedInMs": null, "place": null,
				   "typed": 0, "draft": null}],
				 "spectators": [], "answer": null, "reactions": [], "rematch": null}
				""".formatted(code(created)));
		assertThat(code(created)).matches("[A-HJKMNP-Z2-9]{5}");
	}

	@Test
	void reactionsReachEveryMemberInOrderWithTheSendersName() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertThat(react(2, code, "😂")).hasStatusOk();
		CLOCK.advance(Duration.ofSeconds(1));
		MvcTestResult last = react(3, code, "🔥");
		for (int viewer : List.of(1, 2, 3)) {
			MvcTestResult view = viewer == 3 ? last : get(viewer, code);
			assertThat(read(view, "$.reactions[*].name")).isEqualTo(List.of("Player 2", "Player 3"));
			assertThat(read(view, "$.reactions[*].emoji")).isEqualTo(List.of("😂", "🔥"));
		}
		List<Integer> ids = (List<Integer>) read(last, "$.reactions[*].id");
		assertThat(ids.get(0)).isLessThan(ids.get(1));
	}

	@Test
	void everyEmojiOfTheSetIsAccepted() {
		String code = startedMatch(1, 2);
		for (String emoji : List.of("👏", "😂", "😮", "😱", "🔥", "💀", "🤯", "😭")) {
			CLOCK.advance(Duration.ofSeconds(1));
			assertThat(react(1, code, emoji)).hasStatusOk();
		}
		assertThat(read(get(2, code), "$.reactions[*].emoji")).isEqualTo(List.of("👏", "😂", "😮", "😱", "🔥", "💀", "🤯", "😭"));
	}

	@Test
	void reactionsWorkInTheLobbyAndWhenTheMatchIsFinished() {
		String code = code(post(1, "/api/matches"));
		assertThat(react(1, code, "👏")).hasStatusOk();
		CLOCK.advance(Duration.ofSeconds(1));
		post(1, "/api/matches/" + code + "/start");
		attempt(1, code, "t", "o", "r", "n", "a");
		assertThat(read(get(1, code), "$.status")).isEqualTo("FINISHED");
		CLOCK.advance(Duration.ofSeconds(1));
		MvcTestResult afterwards = react(1, code, "🔥");
		assertThat(afterwards).hasStatusOk();
		assertThat(read(afterwards, "$.reactions[*].emoji")).isEqualTo(List.of("👏", "🔥"));
	}

	@Test
	void reactionsStayVisibleForFifteenSeconds() {
		String code = startedMatch(1, 2);
		react(1, code, "😂");
		CLOCK.advance(Duration.ofSeconds(10));
		react(2, code, "🔥");
		CLOCK.advance(Duration.ofMillis(4999));
		assertThat(read(get(2, code), "$.reactions[*].emoji")).isEqualTo(List.of("😂", "🔥"));
		CLOCK.advance(Duration.ofMillis(1));
		assertThat(read(get(2, code), "$.reactions[*].emoji")).isEqualTo(List.of("🔥"));
		CLOCK.advance(Duration.ofSeconds(10));
		assertThat(read(get(2, code), "$.reactions.length()")).isEqualTo(0);
	}

	@Test
	void aViewShowsAtMostTheLatestFiftyReactions() {
		String code = startedMatch(1, 2);
		for (int i = 0; i < 60; i++) {
			jdbc.sql("insert into match_reaction (match_id, player_id, emoji, created_at) select id, 1, '🔥', :now from match")
					.param("now", java.time.OffsetDateTime.ofInstant(CLOCK.instant(), java.time.ZoneOffset.UTC)).update();
		}
		MvcTestResult view = get(2, code);
		assertThat(read(view, "$.reactions.length()")).isEqualTo(50);
		List<Integer> ids = (List<Integer>) read(view, "$.reactions[*].id");
		assertThat(ids).isSorted();
		assertThat(ids.getLast()).isEqualTo(60);
		assertThat(ids.getFirst()).isEqualTo(11);
	}

	@Test
	void aSecondReactionWithinHalfASecondIsRefused() {
		String code = startedMatch(1, 2);
		assertThat(react(1, code, "🔥")).hasStatusOk();
		CLOCK.advance(Duration.ofMillis(499));
		assertError(react(1, code, "😂"), 429, "TOO_MANY_REACTIONS", "Lassíts egy kicsit!");
		assertThat(react(2, code, "😂")).hasStatusOk();
		CLOCK.advance(Duration.ofMillis(1));
		assertThat(react(1, code, "😂")).hasStatusOk();
		assertThat(read(get(1, code), "$.reactions[*].emoji")).isEqualTo(List.of("🔥", "😂", "😂"));
	}

	@Test
	void concurrentReactionsFromOneMemberLetOnlyOneThrough() throws Exception {
		String code = startedMatch(1, 2);
		Player player = user(1);
		int threads = 8;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<String>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			results.add(pool.submit(() -> {
				start.await();
				try {
					matches.react(player, code, "🔥");
					return "ok";
				} catch (MatchRejectedException e) {
					return e.reason().name();
				}
			}));
		}
		start.countDown();
		List<String> outcomes = new ArrayList<>();
		for (Future<String> result : results) {
			outcomes.add(result.get());
		}
		pool.shutdown();
		assertThat(outcomes.stream().filter("ok"::equals).count()).isEqualTo(1);
		assertThat(outcomes.stream().filter("TOO_MANY_REACTIONS"::equals).count()).isEqualTo(threads - 1);
	}

	@Test
	void onlyTheEmojiOfTheSetAreAccepted() {
		String code = startedMatch(1, 2);
		for (String emoji : List.of("🙂", "x", "", "🔥🔥", "👏 ")) {
			assertError(react(1, code, emoji), 422, "INVALID_REACTION", "Ilyen reakció nincs.");
		}
		assertThat(mvc.post().uri("/api/matches/" + code + "/reactions").header("Authorization", "Bearer player-1")
				.contentType(MediaType.APPLICATION_JSON).content("{}").exchange()).hasStatus(422);
		assertThat(jdbc.sql("select count(*) from match_reaction").query(Integer.class).single()).isZero();
		assertThat(react(1, code, "🔥")).hasStatusOk();
	}

	@Test
	void onlyMembersReact() {
		String code = startedMatch(1, 2);
		assertError(react(3, code, "🔥"), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
		assertError(react(1, "ABCDE", "🔥"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
	}

	@Test
	void aSpectatorCanReact() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertThat(react(3, code, "😱")).hasStatusOk();
		assertThat(read(get(1, code), "$.reactions[0].name")).isEqualTo("Player 3");
	}

	@Test
	void historyDescribesAFinishedMatchFromEachPlayersSide() {
		String code = startedMatch(1, 2);
		CLOCK.advance(Duration.ofSeconds(10));
		attempt(1, code, "k", "a", "p", "t", "a");
		attempt(1, code, "t", "o", "r", "n", "a");
		attempt(2, code, "k", "a", "p", "t", "a");
		assertThat(history(1, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"items": [], "more": false}
				""");
		CLOCK.advance(Duration.ofMinutes(10));
		assertThat(history(1, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"items": [{"code": "%s", "playedAt": "2026-12-03T10:00:02Z",
				            "answer": {"word": "torna", "letters": ["t", "o", "r", "n", "a"]},
				            "place": 1, "attempts": 2, "solved": true, "players": 2}],
				 "more": false}
				""".formatted(code));
		assertThat(history(2, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"items": [{"code": "%s", "playedAt": "2026-12-03T10:00:02Z",
				            "answer": {"word": "torna", "letters": ["t", "o", "r", "n", "a"]},
				            "place": null, "attempts": 1, "solved": false, "players": 2}],
				 "more": false}
				""".formatted(code));
	}

	@Test
	void historyLeavesOutUnfinishedMatchesAndMatchesYouOnlyWatched() {
		String lobby = code(post(1, "/api/matches"));
		String playing = startedMatch(1, 2);
		String watched = finishedMatch(2, 3);
		post(1, "/api/matches/" + watched + "/players");
		String finished = finishedMatch(1);
		assertThat(read(history(1, ""), "$.items[*].code")).isEqualTo(List.of(finished));
		assertThat(read(history(2, ""), "$.items[*].code")).isEqualTo(List.of(watched));
		assertThat(lobby).isNotEqualTo(playing);
		CLOCK.advance(Duration.ofMinutes(10));
		assertThat(read(history(1, ""), "$.items[*].code")).isEqualTo(List.of(finished, playing));
	}

	@Test
	void historyOnlyHoldsTheCallersMatches() {
		finishedMatch(1, 2);
		assertThat(history(3, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("{\"items\": [], \"more\": false}");
	}

	@Test
	void historyIsNewestStartFirstAndPagesByTwenty() {
		List<String> codes = new ArrayList<>();
		for (int i = 0; i < 25; i++) {
			CLOCK.advance(Duration.ofMinutes(1));
			codes.add(finishedMatch(1));
		}
		MvcTestResult first = history(1, "");
		assertThat(read(first, "$.items.length()")).isEqualTo(20);
		assertThat(read(first, "$.items[*].code")).isEqualTo(codes.reversed().subList(0, 20));
		assertThat(read(first, "$.more")).isEqualTo(true);

		MvcTestResult second = history(1, codes.reversed().get(19).toLowerCase());
		assertThat(read(second, "$.items[*].code")).isEqualTo(codes.reversed().subList(20, 25));
		assertThat(read(second, "$.more")).isEqualTo(false);

		assertThat(read(history(1, codes.reversed().get(4)), "$.items.length()")).isEqualTo(20);
		assertThat(read(history(1, codes.reversed().get(5)), "$.more")).isEqualTo(false);
	}

	@Test
	void historyFollowsTheStartNotTheCreation() {
		String createdFirst = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofMinutes(1));
		String createdSecond = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofMinutes(1));
		post(1, "/api/matches/" + createdSecond + "/start");
		attempt(1, createdSecond, "t", "o", "r", "n", "a");
		CLOCK.advance(Duration.ofMinutes(1));
		post(1, "/api/matches/" + createdFirst + "/start");
		attempt(1, createdFirst, "t", "o", "r", "n", "a");
		assertThat(read(history(1, ""), "$.items[*].code")).isEqualTo(List.of(createdFirst, createdSecond));
	}

	@Test
	void historyRejectsACursorThatIsNoStartedMatch() {
		String lobby = code(post(1, "/api/matches"));
		assertError(history(1, "ABCDE"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
		assertError(history(1, "nope"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
		assertError(history(1, lobby), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
	}

	@Test
	void historyNeedsAPlayerAndIsNotTakenForAMatchCode() {
		assertThat(mvc.get().uri("/api/matches/history")).hasStatus(401);
		assertThat(mvc.get().uri("/api/matches/history").header("Authorization", "Bearer player-1").exchange()).hasStatusOk();
	}

	@Test
	void theHostSetsTheTimeLimitAndTheGuessesInTheLobby() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		MvcTestResult changed = settings(1, code, 120, 4);
		assertThat(changed).hasStatusOk();
		assertThat(readLong(changed, "$.timeLimitSeconds")).isEqualTo(120);
		assertThat(read(changed, "$.maxAttempts")).isEqualTo(4);
		assertThat(read(get(2, code), "$.maxAttempts")).isEqualTo(4);

		MvcTestResult started = post(1, "/api/matches/" + code + "/start");
		assertThat(readLong(started, "$.remainingMs")).isEqualTo(120_000);
		assertThat(read(started, "$.you.maxAttempts")).isEqualTo(4);
		for (int i = 0; i < 4; i++) {
			attempt(2, code, "k", "a", "p", "t", "a");
		}
		MvcTestResult out = get(2, code);
		assertThat(read(out, "$.you.status")).isEqualTo("LOST");
		assertThat(read(out, "$.you.answer.word")).isEqualTo("torna");

		CLOCK.advance(Duration.ofMinutes(2));
		assertThat(read(get(1, code), "$.status")).isEqualTo("FINISHED");
	}

	@Test
	void onlyTheHostChangesTheSettingsAndOnlyToAllowedValuesBeforeTheStart() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		assertError(settings(2, code, 120, 4), 403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
		for (int[] wrong : new int[][] {{30, 6}, {90, 6}, {1860, 6}, {600, 2}, {600, 11}}) {
			assertError(settings(1, code, wrong[0], wrong[1]), 422, "INVALID_SETTINGS", "Érvénytelen beállítás.");
		}
		assertThat(read(get(1, code), "$.maxAttempts")).isEqualTo(6);
		post(1, "/api/matches/" + code + "/start");
		assertError(settings(1, code, 120, 4), 409, "MATCH_STARTED", "A játék már elkezdődött.");
	}

	@Test
	void theFollowUpKeepsTheSettings() {
		String code = code(post(1, "/api/matches"));
		settings(1, code, 300, 8);
		post(1, "/api/matches/" + code + "/start");
		attempt(1, code, "t", "o", "r", "n", "a");
		MvcTestResult next = post(1, "/api/matches/" + code + "/rematch");
		assertThat(readLong(next, "$.timeLimitSeconds")).isEqualTo(300);
		assertThat(read(next, "$.maxAttempts")).isEqualTo(8);
	}

	@Test
	void theHostKicksAPlayerWhoCannotComeBack() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		post(3, "/api/matches/" + code + "/players");
		MvcTestResult after = kick(1, code, "2");
		assertThat(after).hasStatusOk();
		assertThat(read(after, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 3"));
		assertError(get(2, code), 403, "KICKED", "A házigazda kirúgott ebből a játékból.");
		assertError(post(2, "/api/matches/" + code + "/players"), 403, "KICKED", "A házigazda kirúgott ebből a játékból.");
		assertError(react(2, code, "🔥"), 403, "KICKED", "A házigazda kirúgott ebből a játékból.");
		assertThat(kick(1, code, "2")).hasStatusOk();
		assertThat(kick(1, code, "nobody")).hasStatusOk();
		assertThat(read(get(1, code), "$.players.length()")).isEqualTo(2);
	}

	@Test
	void onlyTheHostKicksOthersAndOnlyInTheLobby() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		assertError(kick(2, code, "1"), 403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
		assertError(kick(1, code, "1"), 422, "CANNOT_KICK_HOST", "A házigazdát nem lehet kirúgni.");
		post(1, "/api/matches/" + code + "/start");
		assertError(kick(1, code, "2"), 409, "MATCH_STARTED", "A játék már elkezdődött.");
		assertThat(read(get(1, code), "$.players.length()")).isEqualTo(2);
	}

	@Test
	void aKickedPlayersReactionKeepsItsName() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		react(2, code, "🔥");
		kick(1, code, "2");
		assertThat(read(get(1, code), "$.reactions[0].name")).isEqualTo("Player 2");
	}

	@Test
	void leavingTheLobbyGivesUpTheSeat() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		assertThat(leave(2, code)).hasStatus(204);
		assertThat(read(get(1, code), "$.players[*].name")).isEqualTo(List.of("Player 1"));
		assertError(get(2, code), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
		assertThat(post(2, "/api/matches/" + code + "/players")).hasStatusOk();
		assertThat(leave(4, code)).hasStatus(204);
	}

	@Test
	void aHostWhoLeavesTheLobbyHandsTheHostToTheNextPlayer() {
		String code = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofSeconds(1));
		post(2, "/api/matches/" + code + "/players");
		CLOCK.advance(Duration.ofSeconds(1));
		post(3, "/api/matches/" + code + "/players");
		leave(1, code);
		MvcTestResult second = get(2, code);
		assertThat(read(second, "$.youAreHost")).isEqualTo(true);
		assertThat(read(second, "$.players[*].name")).isEqualTo(List.of("Player 2", "Player 3"));
		assertThat(read(second, "$.players[0].host")).isEqualTo(true);
	}

	@Test
	void theLastPlayerLeavingKeepsTheLobbyAndTheNextOneToComeHostsIt() {
		String code = code(post(1, "/api/matches"));
		leave(1, code);
		assertThat(read(get(1, code), "$.players[*].name")).isEqualTo(List.of("Player 1"));
		leave(1, code);
		MvcTestResult joined = post(2, "/api/matches/" + code + "/players");
		assertThat(read(joined, "$.youAreHost")).isEqualTo(true);
	}

	@Test
	void aPlayerWhoseAppClosedComesBackToTheMatchTheyWerePlaying() {
		String code = startedMatch(1, 2);
		attempt(2, code, "a", "o", "r", "t", "a");
		CLOCK.advance(Duration.ofMinutes(5));
		MvcTestResult back = current(2);
		assertThat(back).hasStatusOk();
		assertThat(code(back)).isEqualTo(code);
		assertThat(read(back, "$.status")).isEqualTo("PLAYING");
		assertThat(read(back, "$.role")).isEqualTo("PLAYER");
		assertThat(read(back, "$.you.attempts.length()")).isEqualTo(1);
	}

	@Test
	void aPlayerComesBackToALongMatchUntilItsOwnTimeLimit() {
		String code = code(post(1, "/api/matches"));
		settings(1, code, 1800, 6);
		post(1, "/api/matches/" + code + "/start");
		CLOCK.advance(Duration.ofMinutes(30).minusSeconds(1));
		assertThat(code(current(1))).isEqualTo(code);
		CLOCK.advance(Duration.ofSeconds(1));
		assertThat(current(1)).hasStatus(204);
	}

	@Test
	void aPlayerComesBackToTheLobbyForHalfAnHour() {
		String code = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofMinutes(30).minusSeconds(1));
		assertThat(code(current(1))).isEqualTo(code);
		CLOCK.advance(Duration.ofMinutes(30));
		assertThat(current(1)).hasStatus(204);
	}

	@Test
	void aSpectatorComesBackToTheMatchTheyWatched() {
		String code = startedMatch(1);
		post(7, "/api/matches/" + code + "/players");
		assertThat(read(current(7), "$.role")).isEqualTo("SPECTATOR");
	}

	@Test
	void nobodyComesBackToAMatchTheyLeftOrThatIsOver() {
		assertThat(current(1)).hasStatus(204);
		String lobby = code(post(1, "/api/matches"));
		leave(1, lobby);
		assertThat(current(1)).hasStatus(204);
		String playing = startedMatch(2, 3);
		leave(3, playing);
		assertThat(current(3)).hasStatus(204);
		assertThat(code(current(2))).isEqualTo(playing);
		finishedMatch(4, 5);
		assertThat(current(5)).hasStatus(204);
	}

	@Test
	void aKickedPlayerDoesNotComeBack() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		kick(1, code, "2");
		assertThat(current(2)).hasStatus(204);
	}

	@Test
	void aPlayerComesBackOnlyToTheMatchTheyWereInLast() {
		String older = code(post(1, "/api/matches"));
		String newer = code(post(1, "/api/matches"));
		assertThat(code(current(1))).isEqualTo(newer);
		leave(1, newer);
		assertThat(current(1)).hasStatus(204);
		get(1, older);
		assertThat(code(current(1))).isEqualTo(older);
	}

	@Test
	void aPlayerWhoMovedOnToTheFollowUpComesBackToIt() {
		String old = finishedMatch(1, 2);
		String followUp = code(post(1, "/api/matches/" + old + "/rematch"));
		leave(1, old);
		assertThat(code(current(1))).isEqualTo(followUp);
	}

	@Test
	void aHostWhoStopsPollingHandsTheHostOn() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		CLOCK.advance(Duration.ofSeconds(15));
		assertThat(read(get(2, code), "$.youAreHost")).isEqualTo(false);
		CLOCK.advance(Duration.ofSeconds(10));
		assertThat(read(get(2, code), "$.youAreHost")).isEqualTo(true);
		assertThat(read(get(1, code), "$.youAreHost")).isEqualTo(false);
	}

	@Test
	void theHostStaysWhileTheMatchIsPlayed() {
		String code = startedMatch(1, 2);
		CLOCK.advance(Duration.ofMinutes(1));
		assertThat(read(get(2, code), "$.players[0].host")).isEqualTo(true);
	}

	@Test
	void whenTheHostIsGoneFromTheResultsTheNextPlayerStartsTheFollowUp() {
		String code = finishedMatch(1, 2);
		leave(1, code);
		MvcTestResult next = post(2, "/api/matches/" + code + "/rematch");
		assertThat(next).hasStatusOk();
		assertThat(read(next, "$.youAreHost")).isEqualTo(true);
		assertThat(read(get(2, code), "$.rematch.hostName")).isEqualTo("Player 2");
	}

	@Test
	void aRematchNeedsAFinishedMatch() {
		String code = code(post(1, "/api/matches"));
		assertError(post(1, "/api/matches/" + code + "/rematch"), 409, "MATCH_NOT_FINISHED", "A játék még tart.");
		post(1, "/api/matches/" + code + "/start");
		assertError(post(1, "/api/matches/" + code + "/rematch"), 409, "MATCH_NOT_FINISHED", "A játék még tart.");
		assertThat(jdbc.sql("select count(*) from match").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void onlyMembersStartARematch() {
		String code = finishedMatch(1, 2);
		assertError(post(3, "/api/matches/" + code + "/rematch"), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
		assertError(post(1, "/api/matches/ABCDE/rematch"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
		assertThat(jdbc.sql("select count(*) from match").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void onlyTheHostStartsTheFollowUpAndKeepsHostingIt() {
		String code = finishedMatch(1, 2);
		assertError(post(2, "/api/matches/" + code + "/rematch"), 409, "WAITING_FOR_HOST", "A házigazda még nem indított új kört.");
		assertThat(jdbc.sql("select count(*) from match where rematch_of is not null").query(Integer.class).single()).isZero();

		MvcTestResult next = post(1, "/api/matches/" + code + "/rematch");
		assertThat(next).hasStatusOk();
		assertThat(read(next, "$.code")).isNotEqualTo(code);
		assertThat(read(next, "$.status")).isEqualTo("LOBBY");
		assertThat(read(next, "$.role")).isEqualTo("PLAYER");
		assertThat(read(next, "$.youAreHost")).isEqualTo(true);
		assertThat(read(next, "$.players[*].name")).isEqualTo(List.of("Player 1"));
		assertThat(read(next, "$.rematch")).isNull();

		String nextCode = code(next);
		for (int member : List.of(1, 2)) {
			assertThat(read(get(member, code), "$.rematch")).isEqualTo(Map.of("code", nextCode, "hostName", "Player 1"));
		}
		assertThat(get(2, nextCode)).hasStatus(403);
	}

	@Test
	void aSecondPresserJoinsTheExistingFollowUp() {
		String code = finishedMatch(1, 2);
		String nextCode = code(post(1, "/api/matches/" + code + "/rematch"));
		CLOCK.advance(Duration.ofSeconds(1));
		MvcTestResult joined = post(2, "/api/matches/" + code + "/rematch");
		assertThat(read(joined, "$.code")).isEqualTo(nextCode);
		assertThat(read(joined, "$.youAreHost")).isEqualTo(false);
		assertThat(read(joined, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(post(2, "/api/matches/" + code + "/rematch"), "$.players.length()")).isEqualTo(2);
		assertThat(jdbc.sql("select count(*) from match where rematch_of is not null").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void aSpectatorWaitsForTheHostAndThenJoinsAsAPlayer() {
		String code = finishedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertError(post(3, "/api/matches/" + code + "/rematch"), 409, "WAITING_FOR_HOST", "A házigazda még nem indított új kört.");
		post(1, "/api/matches/" + code + "/rematch");
		MvcTestResult next = post(3, "/api/matches/" + code + "/rematch");
		assertThat(read(next, "$.youAreHost")).isEqualTo(false);
		assertThat(read(next, "$.role")).isEqualTo("PLAYER");
		assertThat(read(get(3, code), "$.rematch.hostName")).isEqualTo("Player 1");
	}

	@Test
	void pressingAtOnceMakesOneFollowUp() throws Exception {
		String code = finishedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		int[] members = {1, 1, 1};
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(members.length);
		List<Future<String>> results = new ArrayList<>();
		for (int member : members) {
			Player user = user(member);
			results.add(pool.submit(() -> {
				start.await();
				return matches.rematch(user, code).match().code().value();
			}));
		}
		start.countDown();
		List<String> codes = new ArrayList<>();
		for (Future<String> result : results) {
			codes.add(result.get());
		}
		pool.shutdown();
		assertThat(codes).hasSize(3).containsOnly(codes.getFirst());
		assertThat(jdbc.sql("select count(*) from match where rematch_of is not null").query(Integer.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("select count(*) from match_player p join match m on m.id = p.match_id where m.rematch_of is not null")
				.query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void theDatabaseAllowsOnlyOneFollowUp() {
		String code = finishedMatch(1, 2);
		post(1, "/api/matches/" + code + "/rematch");
		long old = jdbc.sql("select id from match where code = :code").param("code", code).query(Long.class).single();
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.sql("""
				insert into match (code, word_id, host_id, created_at, rematch_of)
				select 'ZZZZZ', word_id, host_id, created_at, :old from match where id = :old
				""").param("old", old).update()).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
	}

	@Test
	void joiningAFollowUpThatHasStartedMakesYouASpectator() {
		String code = finishedMatch(1, 2);
		String nextCode = code(post(1, "/api/matches/" + code + "/rematch"));
		post(1, "/api/matches/" + nextCode + "/start");
		MvcTestResult late = post(2, "/api/matches/" + code + "/rematch");
		assertThat(read(late, "$.code")).isEqualTo(nextCode);
		assertThat(read(late, "$.role")).isEqualTo("SPECTATOR");
		assertThat(read(late, "$.status")).isEqualTo("PLAYING");
	}

	@Test
	void theFollowUpHasTheNormalPlayerLimit() {
		String code = finishedMatch(1, 2, 3);
		post(4, "/api/matches/" + code + "/players");
		String nextCode = code(post(1, "/api/matches/" + code + "/rematch"));
		assertThat(post(2, "/api/matches/" + code + "/rematch")).hasStatusOk();
		assertThat(post(3, "/api/matches/" + code + "/rematch")).hasStatusOk();
		assertError(post(4, "/api/matches/" + code + "/rematch"), 409, "MATCH_FULL", "Ez a játék megtelt.");
		assertThat(read(get(1, nextCode), "$.players.length()")).isEqualTo(3);
	}

	@Test
	void theFollowUpStaysInTheSameInstance() {
		String code = code(createIn(1, "instance-a"));
		post(1, "/api/matches/" + code + "/start");
		attempt(1, code, "t", "o", "r", "n", "a");
		String nextCode = code(post(1, "/api/matches/" + code + "/rematch"));
		assertThat(read(instanceList("instance-a"), "$[*].code")).isEqualTo(List.of(nextCode));
		assertThat(jdbc.sql("select discord_instance_id from match where code = :code").param("code", nextCode)
				.query(String.class).single()).isEqualTo("instance-a");
	}

	@Test
	void theFollowUpCanBePlayedAndHasItsOwnAnswerAndRematch() {
		String code = finishedMatch(1, 2);
		String nextCode = code(post(1, "/api/matches/" + code + "/rematch"));
		post(2, "/api/matches/" + nextCode + "/players");
		post(1, "/api/matches/" + nextCode + "/start");
		assertThat(attempt(1, nextCode, "t", "o", "r", "n", "a")).hasStatusOk();
		assertThat(read(get(2, nextCode), "$.rematch")).isNull();
		assertError(post(1, "/api/matches/" + nextCode + "/rematch"), 409, "MATCH_NOT_FINISHED", "A játék még tart.");
	}

	@Test
	void theInstanceListShowsOnlyTheOpenMatchesOfThatInstanceNewestFirst() {
		String older = code(createIn(1, "instance-a"));
		CLOCK.advance(Duration.ofSeconds(1));
		String other = code(createIn(2, "instance-b"));
		String none = code(post(3, "/api/matches"));
		CLOCK.advance(Duration.ofSeconds(1));
		String newer = code(createIn(4, "instance-a"));
		post(5, "/api/matches/" + newer + "/players");
		assertThat(other).isNotEqualTo(none);

		MvcTestResult list = instanceList("instance-a");
		assertThat(list).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				[{"code": "%s", "hostName": "Player 4", "status": "LOBBY", "players": 2},
				 {"code": "%s", "hostName": "Player 1", "status": "LOBBY", "players": 1}]
				""".formatted(newer, older));
		assertThat(read(instanceList("instance-b"), "$[*].code")).isEqualTo(List.of(other));
		assertThat(read(instanceList("unknown"), "$.length()")).isEqualTo(0);
		assertThat(read(instanceList(""), "$.length()")).isEqualTo(0);
	}

	@Test
	void theInstanceListShowsStartedMatchesAsPlayingAndHidesFinishedOnes() {
		String playing = code(createIn(1, "instance-a"));
		post(2, "/api/matches/" + playing + "/players");
		post(1, "/api/matches/" + playing + "/start");
		attempt(1, playing, "t", "o", "r", "n", "a");
		post(7, "/api/matches/" + playing + "/players");
		String done = code(createIn(3, "instance-a"));
		post(3, "/api/matches/" + done + "/start");
		attempt(3, done, "t", "o", "r", "n", "a");
		String timedOut = code(createIn(4, "instance-a"));
		post(4, "/api/matches/" + timedOut + "/start");

		MvcTestResult list = instanceList("instance-a");
		assertThat(read(list, "$[*].code")).isEqualTo(List.of(timedOut, playing));
		assertThat(read(list, "$[*].status")).isEqualTo(List.of("PLAYING", "PLAYING"));
		assertThat(read(list, "$[1].players")).isEqualTo(2);

		CLOCK.advance(Duration.ofMinutes(10));
		assertThat(read(instanceList("instance-a"), "$.length()")).isEqualTo(0);
	}

	@Test
	void theInstanceListLeavesOutMatchesOlderThanSixHours() {
		String stale = code(createIn(1, "instance-a"));
		CLOCK.advance(Duration.ofHours(6).minusSeconds(1));
		assertThat(read(instanceList("instance-a"), "$[*].code")).isEqualTo(List.of(stale));
		CLOCK.advance(Duration.ofSeconds(1));
		assertThat(read(instanceList("instance-a"), "$.length()")).isEqualTo(0);
		String fresh = code(createIn(2, "instance-a"));
		assertThat(read(instanceList("instance-a"), "$[*].code")).isEqualTo(List.of(fresh));
	}

	@Test
	void theInstanceListHoldsAtMostTenMatches() {
		List<String> fresh = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			CLOCK.advance(Duration.ofSeconds(1));
			fresh.add(code(createIn(2, "instance-a")));
		}
		MvcTestResult list = instanceList("instance-a");
		assertThat(read(list, "$.length()")).isEqualTo(10);
		assertThat(read(list, "$[*].code")).isEqualTo(fresh.reversed().subList(0, 10));
	}

	@Test
	void anInstanceIsOptionalWhenCreating() {
		assertThat(post(1, "/api/matches")).hasStatusOk();
		assertThat(mvc.post().uri("/api/matches").header("Authorization", "Bearer player-1")
				.contentType(MediaType.APPLICATION_JSON).content("{}").exchange()).hasStatusOk();
		assertThat(mvc.post().uri("/api/matches").header("Authorization", "Bearer player-1")
				.contentType(MediaType.APPLICATION_JSON).content("{\"instanceId\": null}").exchange()).hasStatusOk();
		assertThat(mvc.post().uri("/api/matches").header("Authorization", "Bearer player-1")
				.contentType(MediaType.APPLICATION_JSON).content("{\"instanceId\": \"  \"}").exchange()).hasStatusOk();
		assertThat(jdbc.sql("select count(*) from match where discord_instance_id is null").query(Integer.class).single()).isEqualTo(4);
	}

	@Test
	void playersJoinUnderTheirAccountsCurrentName() {
		try {
			assertThat(renameTo(7, "Hetes")).hasStatusOk();
			assertThat(read(post(7, "/api/matches"), "$.players[0].name")).isEqualTo("Hetes");
		} finally {
			renameTo(7, "Player 7");
		}
	}

	private MvcTestResult renameTo(int player, String name) {
		return mvc.patch().uri("/api/me").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"%s\"}".formatted(name)).exchange();
	}

	@Test
	void playersJoinWithTheCodeHoweverItIsTyped() {
		String code = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofSeconds(1));
		MvcTestResult joined = post(2, "/api/matches/" + (code.substring(0, 2) + " " + code.substring(2)).toLowerCase() + "/players");
		assertThat(joined).hasStatusOk();
		assertThat(read(joined, "$.status")).isEqualTo("LOBBY");
		assertThat(read(joined, "$.youAreHost")).isEqualTo(false);
		assertThat(read(joined, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(joined, "$.players[*].host")).isEqualTo(List.of(true, false));
		assertThat(read(joined, "$.players[*].you")).isEqualTo(List.of(false, true));
	}

	@Test
	void joiningTwiceIsHarmless() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		MvcTestResult again = post(2, "/api/matches/" + code + "/players");
		assertThat(again).hasStatusOk();
		assertThat(read(again, "$.players.length()")).isEqualTo(2);
	}

	@Test
	void aFullMatchRejectsAnotherPlayer() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		post(3, "/api/matches/" + code + "/players");
		assertError(post(4, "/api/matches/" + code + "/players"), 409, "MATCH_FULL", "Ez a játék megtelt.");
		assertThat(post(3, "/api/matches/" + code + "/players")).hasStatusOk();
	}

	@Test
	void concurrentJoinsNeverExceedThePlayerLimit() throws Exception {
		String code = code(post(1, "/api/matches"));
		int threads = 8;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<String>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			Player user = user(10 + i);
			results.add(pool.submit(() -> {
				start.await();
				try {
					matches.join(user, code);
					return "ok";
				} catch (MatchRejectedException e) {
					return e.reason().name();
				}
			}));
		}
		start.countDown();
		List<String> outcomes = new ArrayList<>();
		for (Future<String> result : results) {
			outcomes.add(result.get());
		}
		pool.shutdown();
		assertThat(outcomes.stream().filter("ok"::equals).count()).isEqualTo(2);
		assertThat(outcomes.stream().filter("MATCH_FULL"::equals).count()).isEqualTo(threads - 2);
		assertThat(jdbc.sql("select count(*) from match_player").query(Integer.class).single()).isEqualTo(3);
	}

	@Test
	void onlyTheHostStartsAndOnlyOnce() {
		String code = code(post(1, "/api/matches"));
		post(2, "/api/matches/" + code + "/players");
		assertError(post(2, "/api/matches/" + code + "/start"), 403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
		assertError(post(3, "/api/matches/" + code + "/start"), 403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
		assertThat(get(1, code)).bodyJson().extractingPath("$.status").isEqualTo("LOBBY");

		CLOCK.advance(Duration.ofSeconds(5));
		MvcTestResult started = post(1, "/api/matches/" + code + "/start");
		assertThat(read(started, "$.status")).isEqualTo("PLAYING");
		assertThat(readLong(started, "$.remainingMs")).isEqualTo(600_000);

		CLOCK.advance(Duration.ofSeconds(30));
		MvcTestResult again = post(1, "/api/matches/" + code + "/start");
		assertThat(readLong(again, "$.remainingMs")).isEqualTo(570_000);
	}

	@Test
	void joiningAfterTheStartMakesYouASpectator() {
		String code = startedMatch(1, 2);
		MvcTestResult joined = post(3, "/api/matches/" + code + "/players");
		assertThat(joined).hasStatusOk();
		assertThat(read(joined, "$.role")).isEqualTo("SPECTATOR");
		assertThat(read(joined, "$.status")).isEqualTo("PLAYING");
		assertThat(read(joined, "$.youAreHost")).isEqualTo(false);
		assertThat(read(joined, "$.you")).isNull();
		assertThat(read(joined, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(joined, "$.spectators")).isEqualTo(List.of(Map.of("name", "Player 3", "you", true)));
		assertThat(post(2, "/api/matches/" + code + "/players")).hasStatusOk();
		assertThat(read(get(1, code), "$.spectators")).isEqualTo(List.of(Map.of("name", "Player 3", "you", false)));
		assertThat(read(get(3, code), "$.role")).isEqualTo("SPECTATOR");
	}

	@Test
	void rejoiningKeepsYourRole() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertThat(read(post(3, "/api/matches/" + code + "/players"), "$.spectators.length()")).isEqualTo(1);
		assertThat(read(post(2, "/api/matches/" + code + "/players"), "$.role")).isEqualTo("PLAYER");
		assertThat(jdbc.sql("select count(*) from match_player").query(Integer.class).single()).isEqualTo(2);
	}

	@Test
	void aSpectatorSeesEveryonesRealBoardsAndTheAnswerWhileTheyPlay() {
		String code = startedMatch(1, 2);
		attempt(1, code, "k", "a", "p", "t", "a");
		attempt(2, code, "a", "o", "r", "t", "a");
		MvcTestResult watching = post(3, "/api/matches/" + code + "/players");
		assertThat(read(watching, "$.status")).isEqualTo("PLAYING");
		assertThat(read(watching, "$.players[0].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
		assertThat(read(watching, "$.players[1].letters[0]")).isEqualTo(List.of("a", "o", "r", "t", "a"));
		assertThat(read(watching, "$.players[1].marks[0]")).isEqualTo(List.of("GREY", "GREEN", "GREEN", "YELLOW", "GREEN"));
		assertThat(read(watching, "$.answer.word")).isEqualTo("torna");
		assertThat(read(watching, "$.answer.letters")).isEqualTo(List.of("t", "o", "r", "n", "a"));
		assertThat(read(watching, "$.players[*].place")).isEqualTo(Arrays.asList(null, null));
	}

	@Test
	void aSpectatorCannotGuess() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertError(attempt(3, code, "t", "o", "r", "n", "a"), 403, "NOT_A_PLAYER", "Nézőként nem tippelhetsz.");
		assertThat(jdbc.sql("select count(*) from match_attempt").query(Integer.class).single()).isZero();
	}

	@Test
	void spectatorsDoNotCountTowardTheMaximumOfPlayers() {
		String code = startedMatch(1, 2, 3);
		assertThat(post(4, "/api/matches/" + code + "/players")).hasStatusOk();
		assertThat(post(5, "/api/matches/" + code + "/players")).hasStatusOk();
		assertThat(read(get(1, code), "$.players.length()")).isEqualTo(3);
	}

	@Test
	void thereIsACapOnSpectators() {
		String code = startedMatch(1, 2);
		assertThat(post(3, "/api/matches/" + code + "/players")).hasStatusOk();
		assertThat(post(4, "/api/matches/" + code + "/players")).hasStatusOk();
		assertError(post(5, "/api/matches/" + code + "/players"), 409, "MATCH_FULL", "Ez a játék megtelt.");
		assertThat(post(4, "/api/matches/" + code + "/players")).hasStatusOk();
	}

	@Test
	void aSpectatorIsNotRankedWhenTheMatchEnds() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		attempt(1, code, "t", "o", "r", "n", "a");
		MvcTestResult finished = attempt(2, code, "t", "o", "r", "n", "a");
		assertThat(read(finished, "$.status")).isEqualTo("FINISHED");
		MvcTestResult seen = get(3, code);
		assertThat(read(seen, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(seen, "$.players[*].place")).isEqualTo(List.of(1, 1));
		assertThat(read(seen, "$.spectators[*].name")).isEqualTo(List.of("Player 3"));
	}

	@Test
	void aFinishedPlayerSeesOthersLettersAndTheAnswerWhileSomeoneStillPlays() {
		String code = startedMatch(1, 2, 3);
		attempt(2, code, "k", "a", "p", "t", "a");
		MvcTestResult won = attempt(1, code, "t", "o", "r", "n", "a");
		assertThat(read(won, "$.status")).isEqualTo("PLAYING");
		assertThat(read(won, "$.answer.word")).isEqualTo("torna");
		assertThat(read(won, "$.you.answer.word")).isEqualTo("torna");
		assertThat(read(won, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
		assertThat(read(won, "$.players[2].letters")).isEqualTo(List.of());
		assertThat(read(won, "$.players[*].place")).isEqualTo(Arrays.asList(null, null, null));
	}

	@Test
	void aPlayerWhoLostSeesTheAnswerAndOthersLettersWhileSomeoneStillPlays() {
		String code = startedMatch(1, 2);
		attempt(2, code, "k", "a", "p", "t", "a");
		for (int i = 0; i < 6; i++) {
			attempt(1, code, "h", "a", "r", "a", "p");
		}
		MvcTestResult lost = get(1, code);
		assertThat(read(lost, "$.status")).isEqualTo("PLAYING");
		assertThat(read(lost, "$.you.status")).isEqualTo("LOST");
		assertThat(read(lost, "$.answer.word")).isEqualTo("torna");
		assertThat(read(lost, "$.you.answer.word")).isEqualTo("torna");
		assertThat(read(lost, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
	}

	@Test
	void aPlayerStillPlayingSeesNeitherTheAnswerNorOthersLetters() {
		String code = startedMatch(1, 2);
		attempt(1, code, "t", "o", "r", "n", "a");
		attempt(2, code, "k", "a", "p", "t", "a");
		MvcTestResult playing = get(2, code);
		assertThat(read(playing, "$.status")).isEqualTo("PLAYING");
		assertThat(read(playing, "$.answer")).isNull();
		assertThat(read(playing, "$.you.answer")).isNull();
		assertThat(read(playing, "$.players[0].letters")).isNull();
		assertThat(read(playing, "$.players[0].marks[0]")).isEqualTo(List.of("GREEN", "GREEN", "GREEN", "GREEN", "GREEN"));
		assertThat(read(playing, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
	}

	@Test
	void aNonMemberCannotReadOrPlay() {
		String code = startedMatch(1, 2);
		assertError(get(3, code), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
		assertError(attempt(3, code, "t", "o", "r", "n", "a"), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
	}

	@Test
	void unknownAndMalformedCodesAreNotFound() {
		for (String code : List.of("ABCDE", "nope", "K7M2O", "toolongcode")) {
			assertError(get(1, code), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
			assertError(post(1, "/api/matches/" + code + "/players"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
			assertError(post(1, "/api/matches/" + code + "/start"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
			assertError(attempt(1, code, "t", "o", "r", "n", "a"), 404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
		}
	}

	@Test
	void playersCannotGuessBeforeTheStart() {
		String code = code(post(1, "/api/matches"));
		assertError(attempt(1, code, "t", "o", "r", "n", "a"), 409, "MATCH_NOT_STARTED", "A játék még nem kezdődött el.");
	}

	@Test
	void aMatchPlaysFromLobbyToFinishedView() {
		String code = code(post(1, "/api/matches"));
		CLOCK.advance(Duration.ofSeconds(1));
		post(2, "/api/matches/" + code + "/players");
		CLOCK.advance(Duration.ofSeconds(1));
		MvcTestResult started = post(1, "/api/matches/" + code + "/start");
		assertThat(started).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"code": "%s", "status": "PLAYING", "role": "PLAYER", "youAreHost": true, "maxPlayers": 3, "timeLimitSeconds": 600,
				 "maxAttempts": 6, "remainingMs": 600000,
				 "you": {"wordLength": 5, "maxAttempts": 6, "status": "IN_PROGRESS", "attemptsLeft": 6, "attempts": [], "answer": null},
				 "players": [
				  {"id": "1", "name": "Player 1", "you": true, "host": true, "status": "IN_PROGRESS", "marks": [], "letters": [],
				   "attempts": 0, "solvedInMs": null, "place": null,
				   "typed": 0, "draft": null},
				  {"id": "2", "name": "Player 2", "you": false, "host": false, "status": "IN_PROGRESS", "marks": [], "letters": null,
				   "attempts": 0, "solvedInMs": null, "place": null,
				   "typed": 0, "draft": null}],
				 "spectators": [], "answer": null, "reactions": [], "rematch": null}
				""".formatted(code));

		CLOCK.advance(Duration.ofSeconds(10));
		MvcTestResult missed = attempt(2, code, "k", "a", "p", "t", "a");
		assertThat(missed).hasStatusOk();
		assertThat(read(missed, "$.you.attempts[0].marks")).isEqualTo(List.of("GREY", "GREY", "GREY", "YELLOW", "GREEN"));
		assertThat(read(missed, "$.you.attemptsLeft")).isEqualTo(5);

		MvcTestResult hostSees = get(1, code);
		assertThat(read(hostSees, "$.players[1].marks[0]")).isEqualTo(List.of("GREY", "GREY", "GREY", "YELLOW", "GREEN"));
		assertThat(read(hostSees, "$.players[1].letters")).isNull();
		assertThat(read(hostSees, "$.players[1].attempts")).isEqualTo(1);
		assertThat(read(get(2, code), "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));

		CLOCK.advance(Duration.ofSeconds(10));
		MvcTestResult hostSolved = attempt(1, code, "t", "o", "r", "n", "a");
		assertThat(read(hostSolved, "$.status")).isEqualTo("PLAYING");
		assertThat(read(hostSolved, "$.you.status")).isEqualTo("WON");
		assertThat(read(hostSolved, "$.you.answer.word")).isEqualTo("torna");
		assertThat(readLong(hostSolved, "$.players[0].solvedInMs")).isEqualTo(20_000);
		assertThat(read(hostSolved, "$.players[0].place")).isNull();
		assertThat(read(hostSolved, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
		assertThat(read(get(2, code), "$.players[0].letters")).isNull();
		assertError(attempt(1, code, "k", "a", "p", "t", "a"), 409, "GAME_OVER", "A mai játéknak vége.");

		CLOCK.advance(Duration.ofSeconds(10));
		MvcTestResult finished = attempt(2, code, "t", "o", "r", "n", "a");
		assertThat(finished).hasStatusOk();
		assertThat(read(finished, "$.status")).isEqualTo("FINISHED");
		assertThat(readLong(finished, "$.remainingMs")).isZero();
		assertThat(read(finished, "$.you.answer.word")).isEqualTo("torna");
		assertThat(read(finished, "$.you.answer.letters")).isEqualTo(List.of("t", "o", "r", "n", "a"));
		assertThat(read(finished, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(finished, "$.players[*].place")).isEqualTo(List.of(1, 2));
		assertThat(read(finished, "$.players[*].attempts")).isEqualTo(List.of(1, 2));
		assertThat(read(finished, "$.players[0].letters[0]")).isEqualTo(List.of("t", "o", "r", "n", "a"));

		MvcTestResult hostAfter = get(1, code);
		assertThat(read(hostAfter, "$.status")).isEqualTo("FINISHED");
		assertThat(read(hostAfter, "$.you.answer.word")).isEqualTo("torna");
		assertThat(read(hostAfter, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
		assertError(attempt(2, code, "k", "a", "p", "t", "a"), 409, "MATCH_OVER", "Vége a játéknak.");
	}

	@Test
	void theFinishedViewListsPlayersInRankingOrder() {
		String code = startedMatch(1, 2, 3);
		attempt(1, code, "k", "a", "p", "t", "a");
		CLOCK.advance(Duration.ofSeconds(10));
		attempt(1, code, "t", "o", "r", "n", "a");
		attempt(2, code, "t", "o", "r", "n", "a");
		CLOCK.advance(Duration.ofSeconds(10));
		attempt(3, code, "t", "o", "r", "n", "a");
		MvcTestResult finished = get(1, code);
		assertThat(read(finished, "$.status")).isEqualTo("FINISHED");
		assertThat(read(finished, "$.players[*].name")).isEqualTo(List.of("Player 2", "Player 3", "Player 1"));
		assertThat(read(finished, "$.players[*].place")).isEqualTo(List.of(1, 2, 3));
	}

	@Test
	void theTimeLimitEndsTheMatchForEveryone() {
		String code = startedMatch(1, 2);
		attempt(1, code, "t", "o", "r", "n", "a");
		CLOCK.advance(Duration.ofMinutes(10).minusMillis(1));
		MvcTestResult lastMoment = get(2, code);
		assertThat(read(lastMoment, "$.status")).isEqualTo("PLAYING");
		assertThat(readLong(lastMoment, "$.remainingMs")).isEqualTo(1);
		assertThat(attempt(2, code, "k", "a", "p", "t", "a")).hasStatusOk();

		CLOCK.advance(Duration.ofMillis(1));
		MvcTestResult over = get(2, code);
		assertThat(read(over, "$.status")).isEqualTo("FINISHED");
		assertThat(readLong(over, "$.remainingMs")).isZero();
		assertThat(read(over, "$.you.answer.word")).isEqualTo("torna");
		assertThat(read(over, "$.players[*].name")).isEqualTo(List.of("Player 1", "Player 2"));
		assertThat(read(over, "$.players[*].place")).isEqualTo(Arrays.asList(1, null));
		assertThat(read(over, "$.players[1].letters[0]")).isEqualTo(List.of("k", "a", "p", "t", "a"));
		assertError(attempt(2, code, "t", "o", "r", "n", "a"), 409, "MATCH_OVER", "Vége a játéknak.");
	}

	@Test
	void rejectedGuessesDoNotUseAnAttempt() {
		String code = startedMatch(1, 2);
		assertThat(attempt(1, code, "k", "a", "p", "t", "q")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("NOT_IN_WORD_LIST");
		assertThat(attempt(1, code, "k", "a", "p", "t", "ä")).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("INVALID_WORD");
		assertThat(attempt(1, code, "a", "n", "y", "á", "d")).hasStatus(422).bodyJson().extractingPath("$.message").isEqualTo("Túl rövid.");
		assertThat(read(get(1, code), "$.you.attemptsLeft")).isEqualTo(6);
	}

	@Test
	void sixMissesLoseButTheMatchGoesOnForOthers() {
		String code = startedMatch(1, 2);
		for (int i = 0; i < 6; i++) {
			assertThat(attempt(1, code, "k", "a", "p", "t", "a")).hasStatusOk();
		}
		MvcTestResult view = get(1, code);
		assertThat(read(view, "$.status")).isEqualTo("PLAYING");
		assertThat(read(view, "$.you.status")).isEqualTo("LOST");
		assertThat(read(view, "$.you.answer.word")).isEqualTo("torna");
		assertError(attempt(1, code, "t", "o", "r", "n", "a"), 409, "GAME_OVER", "A mai játéknak vége.");
	}

	@Test
	void concurrentSubmitsNeverExceedSixAttempts() throws Exception {
		String code = startedMatch(1, 2);
		Player player = user(1);
		int threads = 12;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		List<Future<String>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			results.add(pool.submit(() -> {
				start.await();
				try {
					matches.play(player, code, Word.parse("kapta"));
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
		List<Integer> numbers = jdbc.sql("select attempt_no from match_attempt where player_id = 1 order by attempt_no")
				.query(Integer.class).list();
		assertThat(numbers).hasSize(ok).hasSizeLessThanOrEqualTo(6);
		for (int i = 0; i < numbers.size(); i++) {
			assertThat(numbers.get(i)).isEqualTo(i + 1);
		}
	}

	@Test
	void theAnswerIsNeverTodaysDailyAnswer() {
		words.put(Word.parse("kapta"), true, null);
		jdbc.sql("insert into daily_puzzle (puzzle_date, word_id) select :today, id from word where letters = 't|o|r|n|a'")
				.param("today", calendar.today()).update();
		for (int i = 0; i < 10; i++) {
			assertThat(post(1, "/api/matches")).hasStatusOk();
		}
		assertThat(jdbc.sql("select distinct w.letters from match m join word w on w.id = m.word_id").query(String.class).list())
				.containsExactly("k|a|p|t|a");
	}

	@Test
	void aPlayerMeetsEveryAnswerWordBeforeOneComesBack() {
		answers("torna", "kapta", "darab");
		List<String> played = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			CLOCK.advance(Duration.ofMinutes(1));
			played.add(answerOf(startedMatch(1)));
		}
		assertThat(played.subList(0, 3)).containsExactlyInAnyOrder("torna", "kapta", "darab");
		assertThat(played.subList(3, 6)).isEqualTo(played.subList(0, 3));
	}

	@Test
	void theStartPicksAWordNoneOfThePlayersHasPlayedOrWatched() {
		answers("torna");
		String watched = startedMatch(4);
		assertThat(read(post(2, "/api/matches/" + watched + "/players"), "$.role")).isEqualTo("SPECTATOR");
		answers("kapta");
		startedMatch(3);
		answers("torna", "kapta", "darab");
		assertThat(answerOf(startedMatch(1, 2, 3))).isEqualTo("darab");
	}

	@Test
	void whenEveryWordIsTakenTheStartPicksTheOneFewestPlayersHaveSeen() {
		answers("torna");
		startedMatch(2, 3);
		answers("kapta");
		startedMatch(3);
		answers("torna", "kapta");
		assertThat(answerOf(startedMatch(1, 2, 3))).isEqualTo("kapta");
	}

	@Test
	void aLobbyThatNeverStartedShowedNobodyItsWord() {
		answers("torna");
		String lobby = code(post(2, "/api/matches"));
		assertThat(post(3, "/api/matches/" + lobby + "/players")).hasStatusOk();
		answers("kapta");
		startedMatch(3);
		answers("torna", "kapta");
		assertThat(answerOf(startedMatch(2, 3))).isEqualTo("torna");
	}

	/** Makes exactly these words the answer words. */
	private void answers(String... letters) {
		jdbc.sql("update word set is_answer = letters in (:keys)")
				.param("keys", Arrays.stream(letters).map(l -> Word.parse(l).key()).toList())
				.update();
	}

	private String answerOf(String code) {
		return jdbc.sql("select w.letters from match m join word w on w.id = m.word_id where m.code = :code")
				.param("code", code)
				.query(String.class)
				.single()
				.replace("|", "");
	}

	@Test
	void creatingNeedsAnAnswerWord() {
		jdbc.sql("update word set is_answer = false").update();
		assertThat(post(1, "/api/matches")).hasStatus(503).bodyJson().extractingPath("$.code").isEqualTo("NO_ANSWER_WORDS");
	}

	@Test
	void matchesDoNotTouchTheDailyGame() {
		String code = startedMatch(1, 2);
		attempt(1, code, "t", "o", "r", "n", "a");
		assertThat(jdbc.sql("select count(*) from attempt").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("select count(*) from daily_puzzle").query(Integer.class).single()).isZero();
	}

	@Test
	void requiresAPlayer() {
		assertThat(mvc.post().uri("/api/matches")).hasStatus(401);
		assertThat(mvc.get().uri("/api/matches/K7M2Q")).hasStatus(401);
		assertThat(mvc.get().uri("/api/matches/current")).hasStatus(401);
		assertThat(mvc.post().uri("/api/matches/K7M2Q/attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"letters\": []}")).hasStatus(401);
	}

	@Test
	void spectatorsWatchTheRowAPlayerIsTypingAndPlayersSeeOnlyItsLength() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertThat(draft(2, code, 0, "t", "o", "sz")).hasStatus(204);

		MvcTestResult spectator = get(3, code);
		assertThat(read(spectator, "$.players[1].typed")).isEqualTo(3);
		assertThat(read(spectator, "$.players[1].draft")).isEqualTo(List.of("t", "o", "sz"));
		assertThat(read(spectator, "$.players[0].typed")).isEqualTo(0);
		assertThat(read(spectator, "$.players[0].draft")).isEqualTo(List.of());

		MvcTestResult stillPlaying = get(1, code);
		assertThat(read(stillPlaying, "$.players[1].typed")).isEqualTo(3);
		assertThat(read(stillPlaying, "$.players[1].draft")).isNull();

		attempt(1, code, "t", "o", "r", "n", "a");
		assertThat(read(get(1, code), "$.players[1].draft")).isEqualTo(List.of("t", "o", "sz"));
	}

	@Test
	void aDraftDisappearsOnceItsRowIsPlayed() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		draft(2, code, 0, "k", "a", "p", "t", "a");
		attempt(2, code, "k", "a", "p", "t", "a");
		MvcTestResult spectator = get(3, code);
		assertThat(read(spectator, "$.players[1].typed")).isEqualTo(0);
		assertThat(read(spectator, "$.players[1].draft")).isEqualTo(List.of());

		draft(2, code, 1, "d", "a");
		assertThat(read(get(3, code), "$.players[1].draft")).isEqualTo(List.of("d", "a"));
		draft(2, code, 1);
		assertThat(read(get(3, code), "$.players[1].typed")).isEqualTo(0);
	}

	@Test
	void aDraftForARowAlreadyPlayedShowsNothing() {
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		attempt(2, code, "k", "a", "p", "t", "a");
		assertThat(draft(2, code, 0, "k", "a", "p", "t", "a")).hasStatus(204);
		assertThat(read(get(3, code), "$.players[1].typed")).isEqualTo(0);
	}

	@Test
	void draftsAreShownOnlyWhileTheMatchIsPlayed() {
		String code = startedMatch(1, 2);
		draft(2, code, 0, "t", "o");
		attempt(1, code, "t", "o", "r", "n", "a");
		attempt(2, code, "t", "o", "r", "n", "a");
		MvcTestResult finished = get(1, code);
		assertThat(read(finished, "$.status")).isEqualTo("FINISHED");
		assertThat(read(finished, "$.players[*].typed")).isEqualTo(List.of(0, 0));
		assertError(draft(2, code, 0, "t"), 409, "MATCH_OVER", "Vége a játéknak.");
	}

	@Test
	void onlyPlayersInAPlayedMatchSendDrafts() {
		String lobby = code(post(1, "/api/matches"));
		assertError(draft(1, lobby, 0, "t"), 409, "MATCH_NOT_STARTED", "A játék még nem kezdődött el.");
		String code = startedMatch(1, 2);
		post(3, "/api/matches/" + code + "/players");
		assertError(draft(3, code, 0, "t"), 403, "NOT_A_PLAYER", "Nézőként nem tippelhetsz.");
		assertError(draft(4, code, 0, "t"), 403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
		assertError(draft(1, code, 0, "t", "1"), 422, "INVALID_DRAFT", "Érvénytelen betűk.");
		assertError(draft(1, code, 0, "t", "o", "r", "n", "a", "k"), 422, "INVALID_DRAFT", "Érvénytelen betűk.");
	}

	@Test
	void theLeaderboardRanksByWinsThenFewerMatchesAndSkipsSoloAndUnfinishedMatches() {
		String first = startedMatch(1, 2);
		attempt(1, first, "t", "o", "r", "n", "a");
		CLOCK.advance(Duration.ofSeconds(1));
		attempt(2, first, "t", "o", "r", "n", "a");

		String second = startedMatch(1, 3);
		attempt(3, second, "t", "o", "r", "n", "a");
		CLOCK.advance(Duration.ofSeconds(1));
		attempt(1, second, "t", "o", "r", "n", "a");

		finishedMatch(4);
		startedMatch(2, 4);

		assertThat(leaderboard(2)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{"entries": [{"place": 1, "name": "Player 3", "you": false, "wins": 1, "played": 1},
				             {"place": 2, "name": "Player 1", "you": false, "wins": 1, "played": 2},
				             {"place": 3, "name": "Player 2", "you": true, "wins": 0, "played": 1}],
				 "you": null}
				""");
	}

	@Test
	void playersTiedForFirstBothWinAndShareAPlace() {
		finishedMatch(1, 2);
		assertThat(read(leaderboard(1), "$.entries[*].place")).isEqualTo(List.of(1, 1));
		assertThat(read(leaderboard(1), "$.entries[*].wins")).isEqualTo(List.of(1, 1));
	}

	@Test
	void aMatchCountsOnceItEndsByTheTimeLimit() {
		String code = startedMatch(1, 2);
		attempt(1, code, "k", "a", "p", "t", "a");
		assertThat(read(leaderboard(1), "$.entries")).isEqualTo(List.of());
		CLOCK.advance(Duration.ofMinutes(10));
		assertThat(read(leaderboard(1), "$.entries[*].played")).isEqualTo(List.of(1, 1));
		assertThat(read(leaderboard(1), "$.entries[*].wins")).isEqualTo(List.of(0, 0));
	}

	/** Creates a match, has the others join one second apart, and starts it with a second between. */
	private String startedMatch(int host, int... others) {
		String code = code(post(host, "/api/matches"));
		for (int other : others) {
			CLOCK.advance(Duration.ofSeconds(1));
			assertThat(post(other, "/api/matches/" + code + "/players")).hasStatusOk();
		}
		CLOCK.advance(Duration.ofSeconds(1));
		assertThat(post(host, "/api/matches/" + code + "/start")).hasStatusOk();
		return code;
	}

	/** A started match in which everyone solves the word at once, so it is finished. */
	private String finishedMatch(int host, int... others) {
		String code = startedMatch(host, others);
		attempt(host, code, "t", "o", "r", "n", "a");
		for (int other : others) {
			attempt(other, code, "t", "o", "r", "n", "a");
		}
		assertThat(read(get(host, code), "$.status")).isEqualTo("FINISHED");
		return code;
	}

	private static Player user(int n) {
		return new Player(new PlayerId(n), "Player " + n);
	}

	private static String code(MvcTestResult result) {
		return (String) read(result, "$.code");
	}

	private static Object read(MvcTestResult result, String path) {
		return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
	}

	private static long readLong(MvcTestResult result, String path) {
		Number value = (Number) read(result, path);
		return value.longValue();
	}

	private void assertError(MvcTestResult result, int status, String code, String message) {
		assertThat(result).hasStatus(status).bodyJson().isStrictlyEqualTo("{\"code\": \"%s\", \"message\": \"%s\"}".formatted(code, message));
	}

	private MvcTestResult post(int player, String uri) {
		return mvc.post().uri(uri).header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult current(int player) {
		return get(player, "current");
	}

	private MvcTestResult settings(int player, String code, int timeLimitSeconds, int maxAttempts) {
		return mvc.put().uri("/api/matches/" + code + "/settings").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"timeLimitSeconds\": %d, \"maxAttempts\": %d}".formatted(timeLimitSeconds, maxAttempts)).exchange();
	}

	private MvcTestResult kick(int player, String code, String target) {
		return mvc.delete().uri("/api/matches/" + code + "/players/" + target).header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult leave(int player, String code) {
		return post(player, "/api/matches/" + code + "/leave");
	}

	private MvcTestResult history(int player, String before) {
		return mvc.get().uri("/api/matches/history").queryParam("before", before).header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult react(int player, String code, String emoji) {
		return mvc.post().uri("/api/matches/" + code + "/reactions").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content("{\"emoji\": \"%s\"}".formatted(emoji)).exchange();
	}

	private MvcTestResult createIn(int player, String instanceId) {
		return mvc.post().uri("/api/matches").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content("{\"instanceId\": \"%s\"}".formatted(instanceId)).exchange();
	}

	private MvcTestResult instanceList(String instanceId) {
		return mvc.get().uri("/api/matches").queryParam("instance", instanceId).header("Authorization", "Bearer player-9").exchange();
	}

	private MvcTestResult get(int player, String code) {
		return mvc.get().uri("/api/matches/" + code).header("Authorization", "Bearer player-" + player).exchange();
	}

	private MvcTestResult attempt(int player, String code, String... letters) {
		String json = "{\"letters\": [%s]}".formatted(String.join(", ", Arrays.stream(letters).map(l -> "\"" + l + "\"").toList()));
		return mvc.post().uri("/api/matches/" + code + "/attempts").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}
	private MvcTestResult draft(int player, String code, int row, String... letters) {
		String json = "{\"row\": %d, \"letters\": [%s]}".formatted(row,
				String.join(", ", Arrays.stream(letters).map(l -> "\"" + l + "\"").toList()));
		return mvc.put().uri("/api/matches/" + code + "/draft").header("Authorization", "Bearer player-" + player)
				.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private MvcTestResult leaderboard(int player) {
		return mvc.get().uri("/api/leaderboard/matches").header("Authorization", "Bearer player-" + player).exchange();
	}
}
