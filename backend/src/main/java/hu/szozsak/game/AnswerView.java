package hu.szozsak.game;

import hu.szozsak.domain.Word;
import java.util.List;

/** The revealed answer, in the JSON the daily game and multiplayer both send. */
public record AnswerView(String word, List<String> letters) {

	public static AnswerView of(Word answer) {
		return new AnswerView(answer.text(), answer.letterTexts());
	}
}
