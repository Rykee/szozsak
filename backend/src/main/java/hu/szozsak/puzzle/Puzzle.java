package hu.szozsak.puzzle;

import hu.szozsak.words.StoredWord;
import java.time.LocalDate;

public record Puzzle(LocalDate date, int number, StoredWord answer) {
}
