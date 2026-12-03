package hu.szozsak.match;

import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.game.AnswerView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Read-only lists of matches. A match's status is derived, so each candidate is loaded and judged by the model. */
@Component
class MatchListings {

	/** A match someone could still join or watch. Reveals only the host's name, the status and the player count. */
	record OpenMatch(String code, String hostName, MatchStatus status, int players) {
	}

	/** A finished match the player took part in. The place is null when the player did not solve it. */
	record HistoryItem(String code, Instant playedAt, AnswerView answer, Integer place, int attempts, boolean solved,
			int players) {
	}

	record HistoryPage(List<HistoryItem> items, boolean more) {
	}

	private record Candidate(String code, Instant startedAt, long id) {
	}

	static final int HISTORY_PAGE = 20;
	private static final int HISTORY_BATCH = 40;
	private static final Candidate NEWEST = new Candidate("", Instant.parse("9999-12-31T00:00:00Z"), Long.MAX_VALUE);
	static final int OPEN_LIMIT = 10;
	static final Duration OPEN_WINDOW = Duration.ofHours(6);
	private static final int CANDIDATES = 50;

	private final JdbcClient jdbc;
	private final MatchService matches;
	private final Clock clock;
	private final Duration timeLimit;

	MatchListings(JdbcClient jdbc, MatchService matches, Clock clock, @Value("${szozsak.match.time-limit}") Duration timeLimit) {
		this.jdbc = jdbc;
		this.matches = matches;
		this.clock = clock;
		this.timeLimit = timeLimit;
	}

	/**
	 * The finished matches the player played in, newest start first, a page after the match {@code before}
	 * (the last code of the previous page, or empty for the first page). A match's status is derived, so
	 * unfinished matches among the candidates are skipped. They are few: a match ends by its time limit.
	 */
	HistoryPage history(DiscordUserId player, String before) {
		Instant now = clock.instant();
		Candidate cursor = before == null || before.isBlank() ? NEWEST : candidate(before);
		var items = new ArrayList<HistoryItem>();
		while (items.size() <= HISTORY_PAGE) {
			List<Candidate> batch = jdbc.sql("""
					select m.code, m.started_at, m.id
					from match m join match_player p on p.match_id = m.id and p.discord_user_id = :player
					where m.started_at is not null and (m.started_at, m.id) < (:startedAt, :id)
					order by m.started_at desc, m.id desc
					limit :batch
					""")
					.param("player", player.snowflake())
					.param("startedAt", MatchService.utc(cursor.startedAt()))
					.param("id", cursor.id())
					.param("batch", HISTORY_BATCH)
					.query((rs, row) -> new Candidate(rs.getString("code"),
							rs.getObject("started_at", OffsetDateTime.class).toInstant(), rs.getLong("id")))
					.list();
			for (Candidate candidate : batch) {
				Match match = matches.load(new MatchCode(candidate.code()), now).orElseThrow();
				if (match.status(now) == MatchStatus.FINISHED && items.size() <= HISTORY_PAGE) {
					items.add(item(match, player));
				}
			}
			if (batch.size() < HISTORY_BATCH) {
				break;
			}
			cursor = batch.getLast();
		}
		boolean more = items.size() > HISTORY_PAGE;
		return new HistoryPage(more ? items.subList(0, HISTORY_PAGE) : items, more);
	}

	private HistoryItem item(Match match, DiscordUserId player) {
		Match.Standing standing = match.ranking().stream()
				.filter(candidate -> candidate.entry().id().equals(player))
				.findFirst().orElseThrow();
		Match.Entry entry = standing.entry();
		return new HistoryItem(match.code().value(), match.startedAt(), AnswerView.of(match.answer()), standing.place(),
				entry.game().attempts().size(), entry.solved(), match.entries().size());
	}

	private Candidate candidate(String typedCode) {
		return MatchCode.parse(typedCode)
				.flatMap(code -> jdbc.sql("select code, started_at, id from match where code = :code and started_at is not null")
						.param("code", code.value())
						.query((rs, row) -> new Candidate(rs.getString("code"),
								rs.getObject("started_at", OffsetDateTime.class).toInstant(), rs.getLong("id")))
						.optional())
				.orElseThrow(() -> new MatchRejectedException(MatchRejectedException.Reason.MATCH_NOT_FOUND));
	}

	/** The unfinished matches created in the Discord Activity instance in the last six hours, newest first. */
	List<OpenMatch> openIn(String instanceId) {
		Instant now = clock.instant();
		List<String> codes = jdbc.sql("""
				select code from match
				where discord_instance_id = :instance and created_at > :since
					and (started_at is null or started_at > :expiredBefore)
				order by created_at desc, id desc
				limit :candidates
				""")
				.param("instance", instanceId)
				.param("since", MatchService.utc(now.minus(OPEN_WINDOW)))
				.param("expiredBefore", MatchService.utc(now.minus(timeLimit)))
				.param("candidates", CANDIDATES)
				.query(String.class)
				.list();
		var open = new ArrayList<OpenMatch>();
		for (String code : codes) {
			Match match = matches.load(new MatchCode(code), now).orElseThrow();
			MatchStatus status = match.status(now);
			if (status != MatchStatus.FINISHED) {
				String hostName = match.entry(match.host()).orElseThrow().displayName();
				open.add(new OpenMatch(code, hostName, status, match.entries().size()));
			}
			if (open.size() == OPEN_LIMIT) {
				break;
			}
		}
		return open;
	}
}
