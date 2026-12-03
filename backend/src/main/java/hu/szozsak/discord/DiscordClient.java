package hu.szozsak.discord;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import hu.szozsak.domain.DiscordUserId;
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

/** Talks to the Discord API: exchanges OAuth2 codes and resolves access tokens to users. */
@Component
public class DiscordClient {

	record TokenResponse(String access_token) {
	}

	record UserResponse(String id) {
	}

	private final RestClient http;
	private final String clientId;
	private final String clientSecret;
	private final Cache<String, DiscordUserId> users = Caffeine.newBuilder()
			.expireAfterWrite(Duration.ofMinutes(10))
			.maximumSize(10_000)
			.build();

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

	/** Exchanges the code the Activity got from the Embedded App SDK for an access token. */
	public String exchangeCode(String code) {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("client_id", clientId);
		form.add("client_secret", clientSecret);
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		try {
			TokenResponse token = http.post().uri("/oauth2/token")
					.contentType(MediaType.APPLICATION_FORM_URLENCODED)
					.body(form)
					.retrieve()
					.body(TokenResponse.class);
			return token.access_token();
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new DiscordUnavailableException(e);
		}
	}

	/** The token's user, or empty when Discord rejects the token. Successes are cached for 10 minutes. */
	public Optional<DiscordUserId> resolve(String accessToken) {
		DiscordUserId cached = users.getIfPresent(accessToken);
		if (cached != null) {
			return Optional.of(cached);
		}
		try {
			UserResponse user = http.get().uri("/users/@me")
					.header("Authorization", "Bearer " + accessToken)
					.retrieve()
					.body(UserResponse.class);
			DiscordUserId id = DiscordUserId.parse(user.id());
			users.put(accessToken, id);
			return Optional.of(id);
		} catch (HttpClientErrorException e) {
			return Optional.empty();
		} catch (RestClientException e) {
			throw new DiscordUnavailableException(e);
		}
	}
}
