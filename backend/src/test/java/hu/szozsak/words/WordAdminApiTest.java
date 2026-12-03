package hu.szozsak.words;

import static org.assertj.core.api.Assertions.assertThat;

import hu.szozsak.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(properties = "szozsak.admin-key=test-key")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WordAdminApiTest {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void emptyTables() {
		jdbc.sql("truncate word restart identity cascade").update();
	}

	@Test
	void putStoresHungarianLetters() {
		MvcTestResult result = put("asszony", true);
		assertThat(result).hasStatusOk().bodyJson().isEqualTo("""
				{"word": "asszony", "letters": ["a", "sz", "sz", "o", "ny"], "answer": true, "frequency": null}
				""");
	}

	@Test
	void putTwiceLeavesOneRowWithTheLatestFlag() {
		put("torna", true);
		put("torna", false);
		assertThat(list("")).bodyJson().isEqualTo("""
				[{"word": "torna", "letters": ["t", "o", "r", "n", "a"], "answer": false, "frequency": null}]
				""");
	}

	@Test
	void splitMarkerStoresACompound() {
		assertThat(put("pác|só", true)).hasStatusOk().bodyJson().isEqualTo("""
				{"word": "pácsó", "letters": ["p", "á", "c", "s", "ó"], "answer": true, "frequency": null}
				""");
	}

	@Test
	void rejectsWordsThatAreNotFiveLetters() {
		assertThat(put("szoba", true)).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("INVALID_WORD");
		assertThat(put("pácsó", true)).hasStatus(422);
		assertThat(put("abc12", true)).hasStatus(422);
	}

	@Test
	void deleteIsIdempotentAndPutRestores() {
		put("torna", true);
		assertThat(delete("torna")).hasStatus(204);
		assertThat(delete("torna")).hasStatus(204);
		assertThat(delete("kapta")).hasStatus(204);
		assertThat(list("")).bodyJson().isEqualTo("[]");
		put("torna", true);
		assertThat(list("")).bodyJson().extractingPath("$[0].word").isEqualTo("torna");
	}

	@Test
	void listFiltersByAnswer() {
		put("torna", true);
		put("kapta", false);
		assertThat(list("?answer=true")).bodyJson().extractingPath("$[*].word").asArray().containsExactly("torna");
		assertThat(list("?answer=false")).bodyJson().extractingPath("$[*].word").asArray().containsExactly("kapta");
	}

	@Test
	void importUpsertsAndReportsRejectedLines() {
		String body = """
				# answers
				torna\tanswer
				asszony\tanswer

				kapta
				szoba
				torna
				aorta\tmaybe
				""";
		assertThat(mvc.post().uri("/api/admin/words/import").header("X-Admin-Key", "test-key")
				.contentType(MediaType.TEXT_PLAIN).content(body))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("""
						{"imported": 3, "rejected": [{"line": 6, "text": "szoba"}, {"line": 8, "text": "aorta\tmaybe"}]}
						""");
		assertThat(list("?answer=true")).bodyJson().extractingPath("$[*].word").asArray().containsExactly("asszony", "torna");
	}

	@Test
	void importingAGuessListKeepsAnswers() {
		put("torna", true);
		mvc.post().uri("/api/admin/words/import").header("X-Admin-Key", "test-key")
				.contentType(MediaType.TEXT_PLAIN).content("torna\nkapta\n").exchange();
		assertThat(list("?answer=true")).bodyJson().extractingPath("$[*].word").asArray().containsExactly("torna");
	}

	@Test
	void putSetsAndKeepsTheFrequency() {
		mvc.put().uri("/api/admin/words/{w}", "torna").header("X-Admin-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON).content("{\"answer\": true, \"frequency\": 0.00003}").exchange();
		assertThat(put("torna", false)).hasStatusOk().bodyJson().isLenientlyEqualTo("{\"answer\": false, \"frequency\": 0.00003}");
		assertThat(mvc.put().uri("/api/admin/words/{w}", "torna").header("X-Admin-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON).content("{\"answer\": true, \"frequency\": 2}")).hasStatus(400);
	}

	@Test
	void importReadsAnswerGuessAndFrequency() {
		String body = """
				torna	answer	0.00003
				kapta	guess	0.00005
				aorta	answer
				hozta	answer	lots
				asszony	answer	1.5
				""";
		assertThat(mvc.post().uri("/api/admin/words/import").header("X-Admin-Key", "test-key")
				.contentType(MediaType.TEXT_PLAIN).content(body))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("""
						{"imported": 3, "rejected": [{"line": 4}, {"line": 5}]}
						""");
		assertThat(list("")).bodyJson().isLenientlyEqualTo("""
				[{"word": "aorta", "answer": true, "frequency": null},
				 {"word": "kapta", "answer": false, "frequency": 0.00005},
				 {"word": "torna", "answer": true, "frequency": 0.00003}]
				""");
	}

	@Test
	void rejectsMissingOrWrongKey() {
		assertThat(mvc.get().uri("/api/admin/words")).hasStatus(401);
		assertThat(mvc.get().uri("/api/admin/words").header("X-Admin-Key", "wrong")).hasStatus(401);
		assertThat(mvc.put().uri("/api/admin/words/{w}", "torna").header("X-Admin-Key", "test-key ")
				.contentType(MediaType.APPLICATION_JSON).content("{\"answer\": true}")).hasStatus(401);
	}

	private MvcTestResult put(String word, boolean answer) {
		return mvc.put().uri("/api/admin/words/{word}", word).header("X-Admin-Key", "test-key")
				.contentType(MediaType.APPLICATION_JSON).content("{\"answer\": " + answer + "}").exchange();
	}

	private MvcTestResult delete(String word) {
		return mvc.delete().uri("/api/admin/words/{word}", word).header("X-Admin-Key", "test-key").exchange();
	}

	private MvcTestResult list(String query) {
		return mvc.get().uri("/api/admin/words" + query).header("X-Admin-Key", "test-key").exchange();
	}
}
