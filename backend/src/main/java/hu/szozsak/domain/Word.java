package hu.szozsak.domain;

import java.util.List;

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

	/** Parses text such as "asszony" or "pác|só". */
	public static Word parse(String raw) {
		return new Word(Tokenizer.tokenize(raw));
	}

	public Letter at(int position) {
		return letters.get(position);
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
