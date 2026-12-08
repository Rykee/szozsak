package hu.szozsak.account;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Logs in with a Google account (OpenID Connect). The website sends a code, which becomes a token that reads the
 * user's id and name. The Android app sends an ID token from Google Play services, which Google checks for us.
 */
@Component
class GoogleLogin implements OAuthLogin {

	record TokenResponse(String access_token) {
	}

	record UserInfo(String sub, String name, String given_name) {
	}

	/** What Google's tokeninfo says about a valid ID token. It refuses an expired or forged one outright. */
	record TokenInfo(String aud, String iss, String sub, String name, String given_name) {
	}

	private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

	private final RestClient http;
	private final String tokenUrl;
	private final String userInfoUrl;
	private final String tokenInfoUrl;
	private final String clientId;
	private final String clientSecret;

	GoogleLogin(
			@Value("${szozsak.google.token-url}") String tokenUrl,
			@Value("${szozsak.google.userinfo-url}") String userInfoUrl,
			@Value("${szozsak.google.tokeninfo-url}") String tokenInfoUrl,
			@Value("${szozsak.google.client-id}") String clientId,
			@Value("${szozsak.google.client-secret}") String clientSecret) {
		var requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		this.http = RestClient.builder().requestFactory(requestFactory).build();
		this.tokenUrl = tokenUrl;
		this.userInfoUrl = userInfoUrl;
		this.tokenInfoUrl = tokenInfoUrl;
		this.clientId = clientId;
		this.clientSecret = clientSecret;
	}

	@Override
	public Login provider() {
		return Login.GOOGLE;
	}

	@Override
	public Optional<String> clientId() {
		return clientId.isBlank() || clientSecret.isBlank() ? Optional.empty() : Optional.of(clientId);
	}

	@Override
	public Grant exchange(String code, String redirectUri) {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("client_id", clientId);
		form.add("client_secret", clientSecret);
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		form.add("redirect_uri", redirectUri);
		try {
			TokenResponse token = http.post().uri(tokenUrl)
					.contentType(MediaType.APPLICATION_FORM_URLENCODED)
					.body(form)
					.retrieve()
					.body(TokenResponse.class);
			if (token == null || token.access_token() == null) {
				throw new ProviderUnavailableException(Login.GOOGLE, null);
			}
			UserInfo user = http.get().uri(userInfoUrl)
					.header("Authorization", "Bearer " + token.access_token())
					.retrieve()
					.body(UserInfo.class);
			if (user == null || user.sub() == null) {
				throw new ProviderUnavailableException(Login.GOOGLE, null);
			}
			return new Grant(new ExternalProfile(Login.GOOGLE, user.sub(), nameOf(user.given_name(), user.name())), token.access_token());
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new ProviderUnavailableException(Login.GOOGLE, e);
		}
	}

	/**
	 * Reads who an ID token from the Android app belongs to. Only a token Google issued for our own client id
	 * counts: the app asks Play services for one with the same client id the website uses.
	 */
	ExternalProfile verifyIdToken(String idToken) {
		try {
			TokenInfo info = http.get().uri(tokenInfoUrl + "?id_token={token}", idToken).retrieve().body(TokenInfo.class);
			if (info == null || info.sub() == null || !clientId.equals(info.aud()) || !ISSUERS.contains(info.iss())) {
				throw new InvalidCodeException();
			}
			return new ExternalProfile(Login.GOOGLE, info.sub(), nameOf(info.given_name(), info.name()));
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new ProviderUnavailableException(Login.GOOGLE, e);
		}
	}

	private static String nameOf(String givenName, String name) {
		return givenName != null && !givenName.isBlank() ? givenName : name;
	}
}
