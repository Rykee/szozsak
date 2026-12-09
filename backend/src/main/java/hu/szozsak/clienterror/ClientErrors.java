package hu.szozsak.clienterror;

import hu.szozsak.domain.PlayerId;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The client_error table: what the apps report, kept for 30 days. Anyone can report, so the table takes at most 500
 * reports an hour from everyone together and keeps only the newest 10,000.
 */
@Component
class ClientErrors {

	static final Duration KEPT_FOR = Duration.ofDays(30);
	static final int PER_HOUR = 500;
	static final int MAX_ROWS = 10_000;

	/** One report, already cut to the column sizes. The player is null for a report sent before signing in. */
	record Stored(PlayerId player, String platform, String appVersion, String device, String kind, String message, String stack) {
	}

	private final JdbcClient jdbc;
	private final Clock clock;

	ClientErrors(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Whether the last hour's reports have reached {@link #PER_HOUR}. */
	boolean hourFull() {
		OffsetDateTime hourAgo = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).minusHours(1);
		return jdbc.sql("select count(*) from client_error where created_at > :since").param("since", hourAgo)
				.query(Long.class).single() >= PER_HOUR;
	}

	/** Saves the report, and drops the reports past their 30 days or past the newest {@link #MAX_ROWS}. */
	void save(Stored report) {
		OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
		jdbc.sql("""
				insert into client_error (created_at, player_id, platform, app_version, device, kind, message, stack)
				values (:now, :player, :platform, :appVersion, :device, :kind, :message, :stack)""")
				.param("now", now)
				.param("player", report.player() == null ? null : report.player().value())
				.param("platform", report.platform())
				.param("appVersion", report.appVersion())
				.param("device", report.device())
				.param("kind", report.kind())
				.param("message", report.message())
				.param("stack", report.stack())
				.update();
		jdbc.sql("delete from client_error where created_at < :cutoff").param("cutoff", now.minus(KEPT_FOR)).update();
		jdbc.sql("delete from client_error where id <= (select id from client_error order by id desc offset :kept limit 1)")
				.param("kept", MAX_ROWS).update();
	}
}
