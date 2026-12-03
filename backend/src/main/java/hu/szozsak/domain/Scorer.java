package hu.szozsak.domain;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

public final class Scorer {

	private Scorer() {
	}

	/**
	 * Pass one marks exact matches GREEN and counts the answer letters left over. Pass two goes left
	 * to right and marks a letter YELLOW while an unmatched copy is left, otherwise GREY.
	 */
	public static Feedback score(Word answer, Word guess) {
		Mark[] marks = new Mark[Word.LENGTH];
		Map<Letter, Integer> unmatched = new EnumMap<>(Letter.class);
		for (int i = 0; i < Word.LENGTH; i++) {
			if (guess.at(i) == answer.at(i)) {
				marks[i] = Mark.GREEN;
			} else {
				unmatched.merge(answer.at(i), 1, Integer::sum);
			}
		}
		for (int i = 0; i < Word.LENGTH; i++) {
			if (marks[i] == Mark.GREEN) {
				continue;
			}
			int left = unmatched.getOrDefault(guess.at(i), 0);
			if (left > 0) {
				marks[i] = Mark.YELLOW;
				unmatched.put(guess.at(i), left - 1);
			} else {
				marks[i] = Mark.GREY;
			}
		}
		return new Feedback(Arrays.asList(marks));
	}
}
