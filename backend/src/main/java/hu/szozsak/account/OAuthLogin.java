package hu.szozsak.account;

import java.util.Optional;

/** A login with someone's account elsewhere, through the OAuth2 authorization code flow. */
public interface OAuthLogin {

	/** Who signed in, and the provider's access token, which the Discord Activity needs for its own SDK. */
	record Grant(ExternalProfile profile, String accessToken) {
	}

	Login provider();

	/** The public client id the browser sends people to the provider with, or empty while this login is not set up. */
	Optional<String> clientId();

	/**
	 * Exchanges the code for a token and reads who signed in. {@code redirectUri} is the one the code was
	 * issued for, or null for a code from the Discord Activity's SDK.
	 */
	Grant exchange(String code, String redirectUri);
}
