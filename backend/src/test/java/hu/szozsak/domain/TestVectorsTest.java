package hu.szozsak.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.json.JsonMapper;

/** Runs shared/test-vectors.json. The TypeScript client runs the same file. */
class TestVectorsTest {

	record TokenizeCase(String input, List<String> letters) {
	}

	record ScoreCase(String answer, String guess, List<Mark> marks) {
	}

	record Vectors(List<TokenizeCase> tokenize, List<String> tokenizeInvalid, List<ScoreCase> score) {
	}

	private static final Vectors VECTORS = JsonMapper.builder().build()
			.readValue(Path.of(System.getProperty("szozsak.testVectors")).toFile(), Vectors.class);

	@TestFactory
	Stream<DynamicTest> tokenize() {
		return VECTORS.tokenize().stream().map(c -> DynamicTest.dynamicTest(c.input(),
				() -> assertThat(Tokenizer.tokenize(c.input())).extracting(Letter::text).containsExactlyElementsOf(c.letters())));
	}

	@TestFactory
	Stream<DynamicTest> tokenizeInvalid() {
		return VECTORS.tokenizeInvalid().stream().map(input -> DynamicTest.dynamicTest("'" + input + "'",
				() -> assertThatThrownBy(() -> Tokenizer.tokenize(input)).isInstanceOf(InvalidWordException.class)));
	}

	@TestFactory
	Stream<DynamicTest> score() {
		return VECTORS.score().stream().map(c -> DynamicTest.dynamicTest(c.answer() + " / " + c.guess(),
				() -> assertThat(Scorer.score(Word.parse(c.answer()), Word.parse(c.guess())).marks())
						.containsExactlyElementsOf(c.marks())));
	}
}
