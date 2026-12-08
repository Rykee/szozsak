package hu.szozsak.account;

import hu.szozsak.domain.Player;
import hu.szozsak.domain.PlayerId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Signing in. Every endpoint answers with a new session token. A request that already carries a session
 * adds the new login to that account (see {@link AccountService}).
 */
@RestController
class AuthController {

	/** {@code redirectUri} is the one the browser sent the player to the provider with; the Discord Activity sends none. */
	record CodeRequest(@NotBlank String code, String redirectUri) {
	}

	/** An ID token the Android app got from Google Play services. */
	record IdTokenRequest(@NotBlank String idToken) {
	}

	record PasswordRequest(String username, String password) {
	}

	/** {@code discordAccessToken} is set only for a Discord login, whose Activity hands it to Discord's SDK. */
	record SessionView(String session, String discordAccessToken) {
	}

	/** The public client id of each login that is set up, for the browser to send people to the provider. */
	record ProvidersView(String discord, String google, String facebook) {
	}

	private static final String BEARER = "Bearer ";

	private final AccountService accounts;
	private final Map<Login, OAuthLogin> logins = new EnumMap<>(Login.class);
	private final List<String> redirectUris;
	private final GoogleLogin google;

	AuthController(AccountService accounts, List<OAuthLogin> logins, GoogleLogin google, @Value("${szozsak.auth.redirect-uris}") List<String> redirectUris) {
		this.accounts = accounts;
		this.google = google;
		logins.forEach(login -> this.logins.put(login.provider(), login));
		this.redirectUris = redirectUris;
	}

	@GetMapping("/api/auth/providers")
	ProvidersView providers() {
		return new ProvidersView(clientId(Login.DISCORD), clientId(Login.GOOGLE), clientId(Login.FACEBOOK));
	}

	@PostMapping("/api/auth/guest")
	SessionView guest(HttpServletRequest request) {
		return new SessionView(accounts.guest(clientAddress(request)).session(), null);
	}

	@PostMapping("/api/auth/{provider:discord|google|facebook}")
	SessionView external(@PathVariable String provider, @Valid @RequestBody CodeRequest request, @AuthenticationPrincipal Player current) {
		Login kind = Login.valueOf(provider.toUpperCase(java.util.Locale.ROOT));
		OAuthLogin login = logins.get(kind);
		if (login == null || login.clientId().isEmpty()) {
			throw new AccountRejectedException(AccountRejectedException.Reason.LOGIN_NOT_AVAILABLE);
		}
		boolean fromActivity = kind == Login.DISCORD && request.redirectUri() == null;
		if (!fromActivity && !redirectUris.contains(request.redirectUri())) {
			throw new AccountRejectedException(AccountRejectedException.Reason.INVALID_REDIRECT);
		}
		OAuthLogin.Grant grant = login.exchange(request.code(), request.redirectUri());
		String session = accounts.signIn(grant.profile(), id(current)).session();
		return new SessionView(session, kind == Login.DISCORD ? grant.accessToken() : null);
	}

	/** Google sign-in on Android, with no browser: the same Google account as the website's Google login. */
	@PostMapping("/api/auth/google/id-token")
	SessionView googleIdToken(@Valid @RequestBody IdTokenRequest request, @AuthenticationPrincipal Player current) {
		if (google.clientId().isEmpty()) {
			throw new AccountRejectedException(AccountRejectedException.Reason.LOGIN_NOT_AVAILABLE);
		}
		return new SessionView(accounts.signIn(google.verifyIdToken(request.idToken()), id(current)).session(), null);
	}

	@PostMapping("/api/auth/register")
	SessionView register(@RequestBody PasswordRequest request, @AuthenticationPrincipal Player current) {
		return new SessionView(accounts.register(request.username(), request.password(), id(current)).session(), null);
	}

	@PostMapping("/api/auth/login")
	SessionView logIn(@RequestBody PasswordRequest request) {
		return new SessionView(accounts.logIn(request.username(), request.password()).session(), null);
	}

	@PostMapping("/api/auth/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logOut(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.startsWith(BEARER)) {
			accounts.logOut(header.substring(BEARER.length()).strip());
		}
	}

	private String clientId(Login kind) {
		OAuthLogin login = logins.get(kind);
		return login == null ? null : login.clientId().orElse(null);
	}

	private static Optional<PlayerId> id(Player current) {
		return Optional.ofNullable(current).map(Player::id);
	}

	/** The host nginx appends the client's address last to X-Forwarded-For; earlier entries are the client's own claims. */
	private static String clientAddress(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		if (forwarded == null || forwarded.isBlank()) {
			return request.getRemoteAddr();
		}
		String[] hops = forwarded.split(",");
		return hops[hops.length - 1].strip();
	}
}
