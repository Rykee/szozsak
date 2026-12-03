package hu.szozsak.game;

import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.domain.Tokenizer;
import hu.szozsak.domain.Word;
import hu.szozsak.words.HungarianSpelling;
import hu.szozsak.words.WordRepository;
import org.springframework.stereotype.Component;

/** Decides whether a player's tiles are an acceptable guess. Daily and multiplayer games share it. */
@Component
public class GuessReader {

	private final WordRepository words;
	private final HungarianSpelling spelling;

	GuessReader(WordRepository words, HungarianSpelling spelling) {
		this.words = words;
		this.spelling = spelling;
	}

	/**
	 * Checks the player's tiles and returns them as the guess. The answer and stored words always
	 * count. Otherwise the word the tiles spell must have five letters: a, n, y, á, d spells anyád,
	 * which is the four letters a, ny, á, d, so it is too short. Tiles that are another five-letter
	 * reading of the same spelling stay as typed: s, sz as in vas|szeg is not sz, sz as in asszony.
	 */
	public Word read(Word tiles, Word answer) {
		if (tiles.equals(answer) || words.findActive(tiles).isPresent()) {
			return tiles;
		}
		if (Tokenizer.tokenize(tiles.text()).size() < Word.LENGTH) {
			throw new InvalidWordException("Túl rövid.");
		}
		if (!spelling.isWord(tiles)) {
			throw new NotInWordListException();
		}
		return tiles;
	}
}
