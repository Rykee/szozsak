package hu.szozsak.account;

import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Logs in with a Google account (OpenID Connect): the code becomes a token, the token reads the user's id and name. */
@Component
class GoogleLogin implements OAuthLogin {

	record TokenResponse(String access_token) {
	}

	record UserInfo(String sub, String name, String given_name) {
	}

	private final RestClient http;
	private final String tokenUrl;
	private final String userInfoUrl;
	private final String clientId;
	private final String clientSecret;

	GoogleLogin(
			@Value("${szozsak.google.token-url}") String tokenUrl,
			@Value("${szozsak.google.userinfo-url}") String userInfoUrl,
			@Value("${szozsak.google.client-id}") String clientId,
			@Value("${szozsak.google.client-secret}") String clientSecret) {
		var requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		this.http = RestClient.builder().requestFactory(requestFactory).build();
		this.tokenUrl = tokenUrl;
		this.userInfoUrl = userInfoUrl;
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
			String name = user.given_name() != null && !user.given_name().isBlank() ? user.given_name() : user.name();
			return new Grant(new ExternalProfile(Login.GOOGLE, user.sub(), name), token.access_token());
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new ProviderUnavailableException(Login.GOOGLE, e);
		}
	}
}
