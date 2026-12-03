package hu.szozsak.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class WordTest {

	@Test
	void countsHungarianLetters() {
		assertThat(Word.parse("asszony").text()).isEqualTo("asszony");
		assertThat(Word.parse("pác|só").letters()).hasSize(5);
	}

	@Test
	void spellingRoundTripsDoubledLetters() {
		for (String text : new String[] {"asszony", "hosszú", "eddzük", "briddzsel", "meggy", "szoba"}) {
			assertThat(Tokenizer.spell(Tokenizer.tokenize(text))).isEqualTo(text);
		}
	}

	@Test
	void rejectsWordsThatAreNotFiveLetters() {
		assertThatThrownBy(() -> Word.parse("szoba")).isInstanceOf(InvalidWordException.class).hasMessageContaining("4 betűs");
		assertThatThrownBy(() -> Word.parse("ház|sor")).isInstanceOf(InvalidWordException.class).hasMessageContaining("6 betűs");
	}
}
