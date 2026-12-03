package hu.szozsak.domain;

import java.util.List;

public record Feedback(List<Mark> marks) {

	public Feedback {
		marks = List.copyOf(marks);
		if (marks.size() != Word.LENGTH) {
			throw new IllegalArgumentException("Feedback needs " + Word.LENGTH + " marks, got " + marks.size());
		}
	}

	public boolean solved() {
		return marks.stream().allMatch(mark -> mark == Mark.GREEN);
	}
}
