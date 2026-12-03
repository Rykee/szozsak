package hu.szozsak.words;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.domain.Word;
import java.util.List;
import org.junit.jupiter.api.Test;

class HungarianSpellingTest {

	private static final HungarianSpelling SPELLING = new HungarianSpelling();

	@Test
	void acceptsStemsInflectionsAndCompounds() {
		List<String> words = List.of("torna", "asszony", "kapta", "házam", "házak", "hosszú", "almát", "kerti",
				"ettem", "hozta", "darab", "aorta", "harap", "fáért", "nagyon", "eddzük", "pác|só");
		for (String word : words) {
			assertThat(SPELLING.isWord(Word.parse(word))).as(word).isTrue();
		}
	}

	/** The frontend's easter eggs answer to these guesses, so they must be playable. */
	@Test
	void acceptsTheEasterEggWords() {
		for (String word : List.of("m|a|gy|a|r", "g|u|ly|á|s", "h|a|v|a|s")) {
			assertThat(SPELLING.isWord(Word.parse(word))).as(word).isTrue();
		}
	}

	@Test
	void rejectsNonWordsAndLowercaseNames() {
		List<String> words = List.of("xyzab", "aaaaa", "kaptq", "szaszon", "asdfg", "qwert", "bdfgh", "péter", "tamás");
		for (String word : words) {
			assertThat(SPELLING.isWord(Word.parse(word))).as(word).isFalse();
		}
	}
}
