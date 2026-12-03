package hu.szozsak.discord;

import hu.szozsak.account.ExternalProfile;
import hu.szozsak.account.InvalidCodeException;
import hu.szozsak.account.Login;
import hu.szozsak.account.OAuthLogin;
import hu.szozsak.account.ProviderUnavailableException;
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

/** Logs in with Discord: from the Activity's Embedded App SDK, or from the website's "log in with Discord". */
@Component
public class DiscordClient implements OAuthLogin {

	record TokenResponse(String access_token) {
	}

	record UserResponse(String id, String username, String global_name) {

		/** The name players see: the global name when set, else the username. */
		String name() {
			return global_name != null && !global_name.isBlank() ? global_name : username;
		}
	}

	private final RestClient http;
	private final String clientId;
	private final String clientSecret;

	DiscordClient(
			@Value("${szozsak.discord.api-base}") String apiBase,
			@Value("${szozsak.discord.client-id}") String clientId,
			@Value("${szozsak.discord.client-secret}") String clientSecret) {
		var requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		this.http = RestClient.builder().baseUrl(apiBase).requestFactory(requestFactory).build();
		this.clientId = clientId;
		this.clientSecret = clientSecret;
	}

	@Override
	public Login provider() {
		return Login.DISCORD;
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
		if (redirectUri != null) {
			form.add("redirect_uri", redirectUri);
		}
		try {
			TokenResponse token = http.post().uri("/oauth2/token")
					.contentType(MediaType.APPLICATION_FORM_URLENCODED)
					.body(form)
					.retrieve()
					.body(TokenResponse.class);
			if (token == null || token.access_token() == null) {
				throw new ProviderUnavailableException(Login.DISCORD, null);
			}
			UserResponse user = http.get().uri("/users/@me")
					.header("Authorization", "Bearer " + token.access_token())
					.retrieve()
					.body(UserResponse.class);
			if (user == null || user.id() == null) {
				throw new ProviderUnavailableException(Login.DISCORD, null);
			}
			return new Grant(new ExternalProfile(Login.DISCORD, user.id(), user.name()), token.access_token());
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new ProviderUnavailableException(Login.DISCORD, e);
		}
	}
}
