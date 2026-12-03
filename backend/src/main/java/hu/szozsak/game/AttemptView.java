package hu.szozsak.game;

import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.Mark;
import java.util.List;

/** One played row of a board, in the JSON the daily game and multiplayer both send. */
public record AttemptView(List<String> letters, List<Mark> marks) {

	public static AttemptView of(Attempt attempt) {
		return new AttemptView(attempt.guess().letterTexts(), attempt.feedback().marks());
	}
}
