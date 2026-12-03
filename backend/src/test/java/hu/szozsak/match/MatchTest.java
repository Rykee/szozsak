package hu.szozsak.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.Word;
import hu.szozsak.match.Match.Entry;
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

	private static final DiscordUserId ANNA = new DiscordUserId(1);
	private static final DiscordUserId BELA = new DiscordUserId(2);
	private static final DiscordUserId CILI = new DiscordUserId(3);

	/** A player who guessed each word at START plus the matching number of seconds. */
	private static Entry player(DiscordUserId id, String name, Object... guessesAndSeconds) {
		var guesses = new ArrayList<Word>();
		var times = new ArrayList<Instant>();
		for (int i = 0; i < guessesAndSeconds.length; i += 2) {
			guesses.add((Word) guessesAndSeconds[i]);
			times.add(START.plusSeconds((Integer) guessesAndSeconds[i + 1]));
		}
		return new Entry(id, name, Game.replay(ANSWER, guesses), times);
	}

	private static Match started(Entry... entries) {
		return new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, START, LIMIT, List.of(entries));
	}

	private static List<Integer> places(Match match) {
		return match.ranking().stream().map(Standing::place).toList();
	}

	private static List<String> names(Match match) {
		return match.ranking().stream().map(standing -> standing.entry().displayName()).toList();
	}

	@Test
	void aMatchThatHasNotStartedIsInTheLobby() {
		var match = new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, LIMIT,
				List.of(player(ANNA, "Anna"), player(BELA, "Béla")));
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
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, ANNA, null, LIMIT,
				List.of(new Entry(ANNA, "Anna", Game.replay(ANSWER, List.of(MISS)), List.of(START)))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theHostPlaysInTheMatch() {
		assertThatThrownBy(() -> new Match(new MatchCode("K7M2Q"), ANSWER, CILI, null, LIMIT,
				List.of(player(ANNA, "Anna")))).isInstanceOf(IllegalArgumentException.class);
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
