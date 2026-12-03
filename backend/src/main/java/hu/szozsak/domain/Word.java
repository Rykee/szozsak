package hu.szozsak.domain;

import java.util.List;
import java.util.stream.Collectors;

/** A five-letter word, counted in Hungarian letters. */
public record Word(List<Letter> letters) {

	public static final int LENGTH = 5;

	public Word {
		letters = List.copyOf(letters);
		if (letters.size() != LENGTH) {
			throw new InvalidWordException(
					"A szó " + letters.size() + " betűs, de " + LENGTH + " betűsnek kell lennie.");
		}
	}

	/** Builds a word from one string per letter, such as ["a", "sz", "sz", "o", "ny"]. */
	public static Word ofLetters(List<String> letters) {
		return new Word(letters.stream().map(text -> Letter.fromText(Tokenizer.normalize(text))
				.orElseThrow(() -> new InvalidWordException("Nem magyar betű: '" + text + "'."))).toList());
	}

	/** Parses text such as "asszony" or "pác|só". */
	public static Word parse(String raw) {
		return new Word(Tokenizer.tokenize(raw));
	}

	public Letter at(int position) {
		return letters.get(position);
	}

	/** One string per letter, for example ["a", "sz", "sz", "o", "ny"]. {@link #ofLetters} reads it back. */
	public List<String> letterTexts() {
		return letters.stream().map(Letter::text).toList();
	}

	/** The letters joined by '|', for example "a|sz|sz|o|ny". {@link #parse} reads it back. */
	public String key() {
		return letters.stream().map(Letter::text).collect(Collectors.joining(String.valueOf(Tokenizer.SPLIT)));
	}

	/** The word as written, for example "asszony". */
	public String text() {
		return Tokenizer.spell(letters);
	}

	@Override
	public String toString() {
		return text();
	}
}
