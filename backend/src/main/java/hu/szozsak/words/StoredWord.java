package hu.szozsak.words;

import hu.szozsak.domain.Word;

public record StoredWord(long id, Word word, boolean answer) {
}
