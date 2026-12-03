package hu.szozsak.puzzle;

import hu.szozsak.domain.Letter;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PuzzleAdminController {

	record TodayView(int puzzleNumber, LocalDate date, String word, List<String> letters) {
	}

	private final PuzzleService puzzles;

	PuzzleAdminController(PuzzleService puzzles) {
		this.puzzles = puzzles;
	}

	@GetMapping("/api/admin/puzzle/today")
	TodayView today() {
		Puzzle puzzle = puzzles.today();
		var word = puzzle.answer().word();
		return new TodayView(puzzle.number(), puzzle.date(), word.text(), word.letters().stream().map(Letter::text).toList());
	}
}
