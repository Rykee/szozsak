package hu.szozsak.words;

import hu.szozsak.domain.Word;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.ParseException;
import org.apache.lucene.analysis.hunspell.Dictionary;
import org.apache.lucene.analysis.hunspell.Hunspell;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Checks spelling with the Magyar Ispell Hunspell dictionary (MPLv2 or LGPLv3+), through Lucene's
 * pure-Java Hunspell. It accepts inflected and compound forms, so "házam" and "házakban" are words.
 */
@Component
public class HungarianSpelling {

	private final Dictionary dictionary;

	HungarianSpelling() {
		try (InputStream aff = new ClassPathResource("hunspell/hu_HU.aff").getInputStream();
				InputStream dic = new ClassPathResource("hunspell/hu_HU.dic").getInputStream()) {
			dictionary = new Dictionary(new ByteBuffersDirectory(), "hunspell", aff, dic);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (ParseException e) {
			throw new IllegalStateException("The Hungarian Hunspell dictionary does not parse.", e);
		}
	}

	public boolean isWord(Word word) {
		// A Hunspell instance is cheap and holds per-call state, so each check gets its own.
		return new Hunspell(dictionary).spell(word.text());
	}
}
