package hu.szozsak.words;

import hu.szozsak.domain.Word;

/** A stored word. A null frequency means unknown. */
public record StoredWord(long id, Word word, boolean answer, Double frequency) {
}
