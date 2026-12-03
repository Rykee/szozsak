package hu.szozsak.words;

import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.domain.Letter;
import hu.szozsak.domain.Word;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

	record PutWordRequest(boolean answer) {
	}

	record WordView(String word, List<String> letters, boolean answer) {

		static WordView of(StoredWord stored) {
			return new WordView(stored.word().text(), stored.word().letters().stream().map(Letter::text).toList(), stored.answer());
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
	WordView put(@PathVariable String word, @RequestBody PutWordRequest request) {
		return WordView.of(words.put(Word.parse(word), request.answer()));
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
	 * One word per line. A line may end with a tab and "answer" to add it to the answer pool. Blank
	 * lines and lines starting with '#' are skipped.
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
			String[] fields = line.split("\t");
			if (fields.length > 2 || (fields.length == 2 && !fields[1].strip().equals("answer"))) {
				rejected.add(new RejectedLine(i + 1, line, "A második mező csak 'answer' lehet."));
				continue;
			}
			try {
				Word word = Word.parse(fields[0]);
				boolean answer = fields.length == 2;
				parsed.merge(word.key(), new StoredWord(0, word, answer),
						(a, b) -> new StoredWord(0, a.word(), a.answer() || b.answer()));
			} catch (InvalidWordException e) {
				rejected.add(new RejectedLine(i + 1, line, e.getMessage()));
			}
		}
		words.importAll(parsed.values());
		return new ImportResult(parsed.size(), rejected);
	}
}
