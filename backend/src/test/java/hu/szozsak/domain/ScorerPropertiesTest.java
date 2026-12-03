package hu.szozsak.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Checks the scoring rule as a whole on random words. A small alphabet with look-alike letters
 * (s, sz, z, zs) makes repeated letters common.
 */
class ScorerPropertiesTest {

	private static final List<Letter> ALPHABET = List.of(Letter.A, Letter.AA, Letter.S, Letter.SZ, Letter.Z, Letter.ZS, Letter.T);
	private static final int RUNS = 20_000;

	private final Random random = new Random(20261203);

	@Test
	void aWordScoredAgainstItselfIsAllGreen() {
		for (int run = 0; run < RUNS; run++) {
			Word word = randomWord();
			assertThat(Scorer.score(word, word).solved()).as(word.text()).isTrue();
		}
	}

	@Test
	void greenMeansSameLetterAtSamePosition() {
		for (int run = 0; run < RUNS; run++) {
			Word answer = randomWord();
			Word guess = randomWord();
			List<Mark> marks = Scorer.score(answer, guess).marks();
			for (int i = 0; i < Word.LENGTH; i++) {
				assertThat(marks.get(i) == Mark.GREEN).as("%s / %s at %d", answer, guess, i).isEqualTo(answer.at(i) == guess.at(i));
			}
		}
	}

	@Test
	void yellowCountPerLetterIsTheSmallerUnmatchedCount() {
		for (int run = 0; run < RUNS; run++) {
			Word answer = randomWord();
			Word guess = randomWord();
			List<Mark> marks = Scorer.score(answer, guess).marks();
			for (Letter letter : ALPHABET) {
				int unmatchedInGuess = 0;
				int unmatchedInAnswer = 0;
				int yellow = 0;
				for (int i = 0; i < Word.LENGTH; i++) {
					if (marks.get(i) == Mark.GREEN) {
						continue;
					}
					if (guess.at(i) == letter) {
						unmatchedInGuess++;
					}
					if (answer.at(i) == letter) {
						unmatchedInAnswer++;
					}
					if (guess.at(i) == letter && marks.get(i) == Mark.YELLOW) {
						yellow++;
					}
				}
				assertThat(yellow).as("%s / %s letter %s", answer, guess, letter.text())
						.isEqualTo(Math.min(unmatchedInGuess, unmatchedInAnswer));
			}
		}
	}

	@Test
	void yellowsGoToTheLeftmostCopies() {
		for (int run = 0; run < RUNS; run++) {
			Word answer = randomWord();
			Word guess = randomWord();
			List<Mark> marks = Scorer.score(answer, guess).marks();
			for (int i = 0; i < Word.LENGTH; i++) {
				for (int j = i + 1; j < Word.LENGTH; j++) {
					if (guess.at(i) == guess.at(j) && marks.get(i) == Mark.GREY) {
						assertThat(marks.get(j)).as("%s / %s positions %d,%d", answer, guess, i, j).isNotEqualTo(Mark.YELLOW);
					}
				}
			}
		}
	}

	private Word randomWord() {
		List<Letter> letters = new ArrayList<>();
		for (int i = 0; i < Word.LENGTH; i++) {
			letters.add(ALPHABET.get(random.nextInt(ALPHABET.size())));
		}
		return new Word(letters);
	}
}
