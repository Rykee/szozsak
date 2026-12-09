package hu.szozsak.clienterror;

import hu.szozsak.domain.PlayerId;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The client_error table: what the apps report, kept for 30 days. */
@Component
class ClientErrors {

	static final Duration KEPT_FOR = Duration.ofDays(30);

	/** One report, already cut to the column sizes. The player is null for a report sent before signing in. */
	record Stored(PlayerId player, String platform, String appVersion, String device, String kind, String message, String stack) {
	}

	private final JdbcClient jdbc;
	private final Clock clock;

	ClientErrors(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Saves the report, and drops the reports past their 30 days while at it. */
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
	}
}
