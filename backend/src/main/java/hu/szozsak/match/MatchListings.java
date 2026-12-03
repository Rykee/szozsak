package hu.szozsak.match;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
