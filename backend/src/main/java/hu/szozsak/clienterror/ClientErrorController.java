package hu.szozsak.clienterror;

import hu.szozsak.account.AttemptLimiter;
import hu.szozsak.domain.Player;
import hu.szozsak.web.ClientAddress;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Takes the errors the apps report about themselves. No login is needed, so an app that fails before it has a
 * session can still report; a signed-in report is tied to the player. Each address may send 60 reports an hour, and
 * the table takes at most {@link ClientErrors#PER_HOUR} an hour from everyone together.
 */
@RestController
class ClientErrorController {

	private static final Logger log = LoggerFactory.getLogger(ClientErrorController.class);

	static final int REPORTS_PER_HOUR = 60;

	record Report(String platform, String appVersion, String device, String kind, String message, String stack) {
	}

	private final ClientErrors errors;
	private final AttemptLimiter perAddress = new AttemptLimiter(REPORTS_PER_HOUR, Duration.ofHours(1));

	ClientErrorController(ClientErrors errors) {
		this.errors = errors;
	}

	@PostMapping("/api/client-errors")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void report(@AuthenticationPrincipal Player player, @RequestBody Report report, HttpServletRequest request) {
		if (report.kind() == null || report.kind().isBlank() || report.message() == null || report.message().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A report needs a kind and a message.");
		}
		String address = ClientAddress.of(request);
		if (perAddress.exhausted(address) || errors.hourFull()) {
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
		}
		perAddress.count(address);
		ClientErrors.Stored stored = new ClientErrors.Stored(player == null ? null : player.id(), cut(report.platform(), 16),
				cut(report.appVersion(), 32), cut(report.device(), 128), cut(report.kind(), 64), cut(report.message(), 2_000),
				cut(report.stack(), 16_000));
		errors.save(stored);
		log.warn("Client error from {} {} ({}), player {}: [{}] {}", stored.platform(), stored.appVersion(), stored.device(),
				player == null ? "none" : player.id().value(), stored.kind(), stored.message());
	}

	private static String cut(String value, int max) {
		String text = value == null ? "" : value.strip();
		return text.length() <= max ? text : text.substring(0, max);
	}
}
