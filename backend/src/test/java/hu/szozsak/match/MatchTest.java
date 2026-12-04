package hu.szozsak.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.szozsak.domain.PlayerId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.Word;
import hu.szozsak.match.Match.Entry;
import hu.szozsak.match.Match.Spectator;
import hu.szozsak.match.Match.Standing;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MatchTest {

	private static final Word ANSWER = Word.parse("torna");
	private static final Word MISS = Word.parse("kapta");
	private static final Instant START = Instant.parse("2026-12-03T10:00:00Z");
	private static final Duration LIMIT = Duration.ofMinutes(10);
	private static final MatchSettings SETTINGS = new MatchSettings(LIMIT, 6);

	private static final PlayerId ANNA = new PlayerId(1);
	private static final PlayerId BELA = new PlayerId(2);
	private static final PlayerId CILI = new PlayerId(3);
	private static final PlayerId DANI = new PlayerId(4);

	/** A player who guessed each word at START plus the matching number of seconds. */
	private static Entry player(PlayerId id, String name, Object... guessesAndSeconds) {
		var guesses = new ArrayList<Word>();
		var times = new ArrayList<Instant>();
		for (int i = 0; i < guessesAndSeconds.length; i += 2) {
			guesses.add((Word) guessesAndSeconds[i]);
			times.add(START.plusSeconds((Integer) guessesAndSeconds[i + 1]));
		}
		return new Entry(id, name, Game.replay(ANSWER, guesses), times);
	}

	private static Match started(Entry... entries) {
		return new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, START, SETTINGS, List.of(entries), List.of());
	}

	private static List<Integer> places(Match match) {
		return match.ranking().stream().map(Standing::place).toList();
	}

	private static List<String> names(Match match) {
		return match.ranking().stream().map(standing -> standing.entry().displayName()).toList();
	}

	@Test
	void aMatchThatHasNotStartedIsInTheLobby() {
		var match = new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, SETTINGS,
				List.of(player(ANNA, "Anna"), player(BELA, "Béla")), List.of());
		assertThat(match.status(START.plusSeconds(3600))).isEqualTo(MatchStatus.LOBBY);
		assertThat(match.remaining(START)).isEmpty();
	}

	@Test
	void aStartedMatchIsPlayingUntilTheTimeLimit() {
		var match = started(player(ANNA, "Anna", MISS, 5), player(BELA, "Béla"));
		assertThat(match.status(START)).isEqualTo(MatchStatus.PLAYING);
		assertThat(match.status(START.plus(LIMIT).minusMillis(1))).isEqualTo(MatchStatus.PLAYING);
		assertThat(match.remaining(START.plusSeconds(60))).contains(Duration.ofMinutes(9));
	}

	@Test
	void theTimeLimitEndsTheMatch() {
		var match = started(player(ANNA, "Anna", MISS, 5), player(BELA, "Béla"));
		assertThat(match.status(START.plus(LIMIT))).isEqualTo(MatchStatus.FINISHED);
		assertThat(match.status(START.plus(LIMIT).plusSeconds(1))).isEqualTo(MatchStatus.FINISHED);
		assertThat(match.remaining(START.plus(LIMIT).plusSeconds(1))).contains(Duration.ZERO);
	}

	@Test
	void theMatchEndsEarlyWhenEveryoneHasWonOrLost() {
		var lost = player(BELA, "Béla", MISS, 1, MISS, 2, MISS, 3, MISS, 4, MISS, 5, MISS, 6);
		var won = player(ANNA, "Anna", ANSWER, 30);
		assertThat(started(won, lost).status(START.plusSeconds(60))).isEqualTo(MatchStatus.FINISHED);
		assertThat(started(won, lost).remaining(START.plusSeconds(60))).contains(Duration.ZERO);
	}

	@Test
	void theMatchKeepsGoingWhileSomeoneIsStillPlaying() {
		var match = started(player(ANNA, "Anna", ANSWER, 30), player(BELA, "Béla", MISS, 10));
		assertThat(match.status(START.plusSeconds(60))).isEqualTo(MatchStatus.PLAYING);
	}

	@Test
	void fewerAttemptsBeatAFasterSolve() {
		var slowButShort = player(ANNA, "Anna", MISS, 10, ANSWER, 500);
		var fastButLong = player(BELA, "Béla", MISS, 1, MISS, 2, ANSWER, 3);
		var match = started(fastButLong, slowButShort);
		assertThat(names(match)).containsExactly("Anna", "Béla");
		assertThat(places(match)).containsExactly(1, 2);
	}

	@Test
	void equalAttemptsAreSeparatedByTheSolveTime() {
		var late = player(ANNA, "Anna", MISS, 10, ANSWER, 90);
		var early = player(BELA, "Béla", MISS, 10, ANSWER, 80);
		var match = started(late, early);
		assertThat(names(match)).containsExactly("Béla", "Anna");
		assertThat(places(match)).containsExactly(1, 2);
		assertThat(match.solvedIn(early)).contains(Duration.ofSeconds(80));
	}

	@Test
	void anExactTieSharesAPlaceAndTheNextPlaceSkips() {
		var first = player(ANNA, "Anna", ANSWER, 40);
		var tied = player(BELA, "Béla", ANSWER, 40);
		var third = player(CILI, "Cili", ANSWER, 41);
		var match = started(third, first, tied);
		assertThat(names(match)).containsExactly("Anna", "Béla", "Cili");
		assertThat(places(match)).containsExactly(1, 1, 3);
	}

	@Test
	void unsolvedPlayersFollowInJoinOrderWithNoPlace() {
		var lost = player(ANNA, "Anna", MISS, 1, MISS, 2, MISS, 3, MISS, 4, MISS, 5, MISS, 6);
		var idle = player(BELA, "Béla");
		var solved = player(CILI, "Cili", MISS, 1, ANSWER, 2);
		var match = started(lost, idle, solved);
		assertThat(names(match)).containsExactly("Cili", "Anna", "Béla");
		assertThat(places(match)).containsExactly(1, null, null);
		assertThat(match.solvedIn(lost)).isEmpty();
	}

	@Test
	void anAttemptNeedsAStartedMatch() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, SETTINGS,
				List.of(new Entry(ANNA, "Anna", Game.replay(ANSWER, List.of(MISS)), List.of(START))), List.of()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theHostPlaysInTheMatch() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, CILI, null, SETTINGS,
				List.of(player(ANNA, "Anna")), List.of())).isInstanceOf(IllegalArgumentException.class);
	}

	private static Match watched(Entry... entries) {
		return new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, START, SETTINGS, List.of(entries),
				List.of(new Spectator(DANI, "Dani")));
	}

	@Test
	void everyoneIsAPlayerASpectatorOrNeither() {
		var match = watched(player(ANNA, "Anna"), player(BELA, "Béla"));
		assertThat(match.roleOf(ANNA)).contains(MatchRole.PLAYER);
		assertThat(match.roleOf(BELA)).contains(MatchRole.PLAYER);
		assertThat(match.roleOf(DANI)).contains(MatchRole.SPECTATOR);
		assertThat(match.roleOf(CILI)).isEmpty();
	}

	@Test
	void aPlayerStillPlayingSeesOnlyColors() {
		var match = started(player(ANNA, "Anna", MISS, 5), player(BELA, "Béla", ANSWER, 9));
		assertThat(match.status(START.plusSeconds(30))).isEqualTo(MatchStatus.PLAYING);
		assertThat(match.seesAll(ANNA, START.plusSeconds(30))).isFalse();
	}

	@Test
	void aPlayerWhoWonOrLostSeesAllWhileOthersStillPlay() {
		var won = player(BELA, "Béla", ANSWER, 9);
		var lost = player(CILI, "Cili", MISS, 1, MISS, 2, MISS, 3, MISS, 4, MISS, 5, MISS, 6);
		var match = started(player(ANNA, "Anna", MISS, 5), won, lost);
		Instant now = START.plusSeconds(30);
		assertThat(match.status(now)).isEqualTo(MatchStatus.PLAYING);
		assertThat(match.seesAll(BELA, now)).isTrue();
		assertThat(match.seesAll(CILI, now)).isTrue();
		assertThat(match.seesAll(ANNA, now)).isFalse();
	}

	@Test
	void aSpectatorAlwaysSeesAll() {
		var match = watched(player(ANNA, "Anna"), player(BELA, "Béla"));
		assertThat(match.seesAll(DANI, START)).isTrue();
	}

	@Test
	void everyMemberSeesAllOnceTheMatchIsFinished() {
		var match = watched(player(ANNA, "Anna", MISS, 5), player(BELA, "Béla"));
		Instant over = START.plus(LIMIT);
		assertThat(match.status(over)).isEqualTo(MatchStatus.FINISHED);
		assertThat(match.seesAll(ANNA, over)).isTrue();
		assertThat(match.seesAll(BELA, over)).isTrue();
		assertThat(match.seesAll(DANI, over)).isTrue();
	}

	@Test
	void aStrangerNeverSeesAll() {
		var match = watched(player(ANNA, "Anna", ANSWER, 5));
		assertThat(match.status(START.plus(LIMIT))).isEqualTo(MatchStatus.FINISHED);
		assertThat(match.seesAll(CILI, START.plus(LIMIT))).isFalse();
	}

	@Test
	void nobodyIsSeeingAllInTheLobby() {
		var match = new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, SETTINGS,
				List.of(player(ANNA, "Anna"), player(BELA, "Béla")), List.of());
		assertThat(match.seesAll(ANNA, START)).isFalse();
		assertThat(match.seesAll(BELA, START)).isFalse();
	}

	@Test
	void spectatorsAreNotRanked() {
		var match = watched(player(ANNA, "Anna", ANSWER, 5), player(BELA, "Béla"));
		assertThat(names(match)).containsExactly("Anna", "Béla");
	}

	@Test
	void spectatorsOnlyWatchAStartedMatch() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, SETTINGS,
				List.of(player(ANNA, "Anna")), List.of(new Spectator(DANI, "Dani"))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void nobodyBothPlaysAndWatches() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, START, SETTINGS,
				List.of(player(ANNA, "Anna"), player(BELA, "Béla")), List.of(new Spectator(BELA, "Béla"))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theHostPassesToTheFirstJoinedPlayerStillHere() {
		var match = new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, SETTINGS,
				List.of(player(ANNA, "Anna"), player(BELA, "Béla"), player(CILI, "Cili")), List.of());
		assertThat(match.successor(id -> true)).isEmpty();
		assertThat(match.successor(id -> !id.equals(ANNA))).contains(BELA);
		assertThat(match.successor(id -> id.equals(CILI))).contains(CILI);
		assertThat(match.successor(id -> false)).isEmpty();
	}

	@Test
	void aSpectatorNeverTakesOverAsHost() {
		var match = watched(player(ANNA, "Anna", ANSWER, 5));
		assertThat(match.successor(id -> id.equals(DANI))).isEmpty();
	}

	@Test
	void theHostsAttemptLimitDecidesWhenAPlayerLoses() {
		var three = new MatchSettings(LIMIT, 3);
		Entry out = new Entry(BELA, "Béla", Game.replay(ANSWER, List.of(MISS, MISS, MISS), 3),
				List.of(START.plusSeconds(1), START.plusSeconds(2), START.plusSeconds(3)));
		Entry anna = new Entry(ANNA, "Anna", Game.start(ANSWER, 3), List.of());
		var match = new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, START, three, List.of(anna, out), List.of());
		assertThat(out.game().status()).isEqualTo(hu.szozsak.domain.GameStatus.LOST);
		assertThat(match.seesAll(BELA, START.plusSeconds(4))).isTrue();
		assertThat(match.status(START.plusSeconds(4))).isEqualTo(MatchStatus.PLAYING);
	}

	@Test
	void everyBoardHasTheMatchsAttemptLimit() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, new MatchSettings(LIMIT, 8),
				List.of(player(ANNA, "Anna")), List.of()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void settingsAreWholeMinutesFromOneToThirtyAndThreeToTenGuesses() {
		assertThat(MatchSettings.parse(60, 3)).isEqualTo(new MatchSettings(Duration.ofMinutes(1), 3));
		assertThat(MatchSettings.parse(1800, 10)).isEqualTo(new MatchSettings(Duration.ofMinutes(30), 10));
		for (long[] wrong : new long[][] {{0, 6}, {90, 6}, {1860, 6}, {600, 2}, {600, 11}}) {
			assertThatThrownBy(() -> MatchSettings.parse(wrong[0], (int) wrong[1])).isInstanceOf(MatchRejectedException.class);
		}
	}

	@Test
	void codesAreNormalizedAndLookalikesRejected() {
		assertThat(MatchCode.parse(" k7 m2q ")).contains(new MatchCode("K7M2Q"));
		assertThat(MatchCode.parse("K7M2")).isEmpty();
		assertThat(MatchCode.parse("K7M2O")).isEmpty();
		assertThat(MatchCode.parse("K7M21")).isEmpty();
		assertThat(MatchCode.parse("K7M2QQ")).isEmpty();
		assertThat(MatchCode.random().value()).hasSize(5).matches("[A-HJKMNP-Z2-9]+");
	}
}
