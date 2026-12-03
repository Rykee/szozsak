package hu.szozsak.match;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.DiscordUserId;
import hu.szozsak.leaderboard.Standings;
import hu.szozsak.player.Players;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Everyone's multiplayer record, ranked: more matches won first, then fewer matches played. A win is first
 * place, shared places included. Only finished matches with at least two players count, so nobody wins
 * alone. A finished match never changes, so its result is worked out once and kept by its code, which is never reused.
 */
@Component
class MatchLeaderboard {

	record Entry(int place, String name, boolean you, int wins, int played) {
	}

	private record Result(DiscordUserId player, boolean won) {
	}

	private record Row(DiscordUserId player, String name, int wins, int played) {
	}

	static final int MIN_PLAYERS = 2;

	private static final Comparator<Row> ORDER = Comparator.comparingInt(Row::wins).reversed()
			.thenComparingInt(Row::played)
			.thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER)
			.thenComparingLong(row -> row.player().snowflake());

	private final JdbcClient jdbc;
	private final MatchService matches;
	private final Players players;
	private final Clock clock;
	private final Cache<MatchCode, List<Result>> finished = Caffeine.newBuilder().maximumSize(100_000).build();

	MatchLeaderboard(JdbcClient jdbc, MatchService matches, Players players, Clock clock) {
		this.jdbc = jdbc;
		this.matches = matches;
		this.players = players;
		this.clock = clock;
	}

	Standings<Entry> standings(DiscordUserId caller) {
		Instant now = clock.instant();
		List<MatchCode> started = jdbc.sql("""
				select m.code from match m
				where m.started_at is not null
					and (select count(*) from match_player p where p.match_id = m.id) >= :min
				""")
				.param("min", MIN_PLAYERS)
				.query((rs, row) -> new MatchCode(rs.getString("code")))
				.list();
		var wins = new HashMap<DiscordUserId, Integer>();
		var played = new HashMap<DiscordUserId, Integer>();
		for (MatchCode code : started) {
			List<Result> results = finished.getIfPresent(code);
			if (results == null) {
				Match loaded = matches.load(code, now).orElseThrow();
				if (loaded.status(now) != MatchStatus.FINISHED) {
					continue;
				}
				results = loaded.ranking().stream()
						.map(standing -> new Result(standing.entry().id(), Integer.valueOf(1).equals(standing.place())))
						.toList();
				finished.put(code, results);
			}
			for (Result result : results) {
				played.merge(result.player(), 1, Integer::sum);
				wins.merge(result.player(), result.won() ? 1 : 0, Integer::sum);
			}
		}
		Map<DiscordUserId, String> names = players.names(played.keySet());
		List<Row> rows = played.keySet().stream()
				.map(player -> new Row(player, names.getOrDefault(player, Players.UNKNOWN_NAME), wins.get(player), played.get(player)))
				.sorted(ORDER)
				.toList();
		return Standings.of(rows,
				(a, b) -> a.wins() == b.wins() && a.played() == b.played(),
				row -> row.player().equals(caller),
				(row, place) -> new Entry(place, row.name(), row.player().equals(caller), row.wins(), row.played()));
	}
}
