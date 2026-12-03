package hu.szozsak.words;

import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Word;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/words")
@Validated
class WordAdminController {

	/** A null frequency keeps the stored one. */
	record PutWordRequest(boolean answer, @Positive @DecimalMax("1") Double frequency) {
	}

	record WordView(String word, List<String> letters, boolean answer, Double frequency) {

		static WordView of(StoredWord stored) {
			return new WordView(stored.word().text(), stored.word().letters().stream().map(Letter::text).toList(),
					stored.answer(), stored.frequency());
		}
	}

	record RejectedLine(int line, String text, String reason) {
	}

	record ImportResult(int imported, List<RejectedLine> rejected) {
	}

	private final WordRepository words;

	WordAdminController(WordRepository words) {
		this.words = words;
	}

	/** Creates or updates a word. Use '|' to split a compound, for example "pác|só". */
	@PutMapping("/{word}")
	WordView put(@PathVariable String word, @Valid @RequestBody PutWordRequest request) {
		return WordView.of(words.put(Word.parse(word), request.answer(), request.frequency()));
	}

	@DeleteMapping("/{word}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable String word) {
		words.delete(Word.parse(word));
	}

	@GetMapping
	List<WordView> list(
			@RequestParam(required = false) Boolean answer,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "100") @Min(1) @Max(1000) int size) {
		return words.list(answer, page, size).stream().map(WordView::of).toList();
	}

	/**
	 * One word per line, tab-separated: the word, then optionally "answer" or "guess", then optionally
	 * a frequency between 0 and 1. Blank lines and lines starting with '#' are skipped.
	 */
	@PostMapping(path = "/import", consumes = MediaType.TEXT_PLAIN_VALUE)
	ImportResult importWords(@RequestBody String body) {
		Map<String, StoredWord> parsed = new LinkedHashMap<>();
		List<RejectedLine> rejected = new ArrayList<>();
		String[] lines = body.split("\\R");
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i].strip();
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}
			try {
				StoredWord word = parseLine(line);
				parsed.merge(word.word().key(), word, (a, b) -> new StoredWord(0, a.word(), a.answer() || b.answer(),
						b.frequency() != null ? b.frequency() : a.frequency()));
			} catch (InvalidWordException e) {
				rejected.add(new RejectedLine(i + 1, line, e.getMessage()));
			}
		}
		words.importAll(parsed.values());
		return new ImportResult(parsed.size(), rejected);
	}

	private static StoredWord parseLine(String line) {
		String[] fields = line.split("\t");
		if (fields.length > 3) {
			throw new InvalidWordException("Legfeljebb három mező lehet: szó, answer vagy guess, gyakoriság.");
		}
		Word word = Word.parse(fields[0]);
		boolean answer = false;
		if (fields.length >= 2) {
			answer = switch (fields[1].strip()) {
				case "answer" -> true;
				case "guess" -> false;
				default -> throw new InvalidWordException("A második mező 'answer' vagy 'guess' lehet.");
			};
		}
		Double frequency = null;
		if (fields.length == 3) {
			try {
				frequency = Double.parseDouble(fields[2].strip());
			} catch (NumberFormatException e) {
				throw new InvalidWordException("A gyakoriság nem szám: '" + fields[2].strip() + "'.");
			}
			if (!(frequency > 0 && frequency <= 1)) {
				throw new InvalidWordException("A gyakoriság 0 és 1 közé esik.");
			}
		}
		return new StoredWord(0, word, answer, frequency);
	}
}
