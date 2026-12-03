package hu.szozsak.words;

import hu.szozsak.domain.Word;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WordRepository {

	private final JdbcClient jdbc;
	private final JdbcTemplate jdbcTemplate;

	WordRepository(JdbcClient jdbc, JdbcTemplate jdbcTemplate) {
		this.jdbc = jdbc;
		this.jdbcTemplate = jdbcTemplate;
	}

	/**
	 * Creates the word, or updates it and restores it if it was deleted. A null frequency keeps the
	 * stored one.
	 */
	public StoredWord put(Word word, boolean answer, Double frequency) {
		return jdbc.sql("""
				insert into word (letters, is_answer, frequency) values (:letters, :answer, :frequency)
				on conflict (letters) do update set is_answer = excluded.is_answer,
					frequency = coalesce(excluded.frequency, word.frequency), deleted_at = null
				returning id, letters, is_answer, frequency
				""")
				.param("letters", word.key())
				.param("answer", answer)
				.param("frequency", frequency)
				.query(WordRepository::map)
				.single();
	}

	/**
	 * Upserts many words. An import never demotes an answer word to guess-only, so importing the
	 * guess list after the answer list keeps the answers.
	 */
	@Transactional
	public void importAll(Collection<StoredWord> words) {
		jdbcTemplate.batchUpdate("""
				insert into word (letters, is_answer, frequency) values (?, ?, ?)
				on conflict (letters) do update set is_answer = word.is_answer or excluded.is_answer,
					frequency = coalesce(excluded.frequency, word.frequency), deleted_at = null
				""",
				words.stream().map(w -> new Object[] {w.word().key(), w.answer(), w.frequency()}).toList());
	}

	/** Soft delete. Past puzzles keep their word. Deleting an absent word changes nothing. */
	public void delete(Word word) {
		jdbc.sql("update word set deleted_at = now() where letters = :letters and deleted_at is null")
				.param("letters", word.key())
				.update();
	}

	public Optional<StoredWord> findActive(Word word) {
		return jdbc.sql("select id, letters, is_answer, frequency from word where letters = :letters and deleted_at is null")
				.param("letters", word.key())
				.query(WordRepository::map)
				.optional();
	}

	public List<StoredWord> list(Boolean answer, int page, int size) {
		return jdbc.sql("""
				select id, letters, is_answer, frequency from word
				where deleted_at is null and (cast(:answer as boolean) is null or is_answer = :answer)
				order by letters
				limit :size offset :offset
				""")
				.param("answer", answer)
				.param("size", size)
				.param("offset", (long) page * size)
				.query(WordRepository::map)
				.list();
	}

	public static StoredWord map(ResultSet rs, int row) throws SQLException {
		return new StoredWord(rs.getLong("id"), Word.parse(rs.getString("letters")), rs.getBoolean("is_answer"),
				rs.getObject("frequency", Double.class));
	}
}
