package hu.szozsak.account;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Logs in with a Facebook account: the code becomes a token, the token reads the user's id and name from
 * the Graph API. Calls carry appsecret_proof, so a stolen token is useless without our app secret.
 */
@Component
class FacebookLogin implements OAuthLogin {

	record TokenResponse(String access_token) {
	}

	record Me(String id, String name) {
	}

	private final RestClient http;
	private final String appId;
	private final String appSecret;

	FacebookLogin(
			@Value("${szozsak.facebook.graph-base}") String graphBase,
			@Value("${szozsak.facebook.app-id}") String appId,
			@Value("${szozsak.facebook.app-secret}") String appSecret) {
		var requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		this.http = RestClient.builder().baseUrl(graphBase).requestFactory(requestFactory).build();
		this.appId = appId;
		this.appSecret = appSecret;
	}

	@Override
	public Login provider() {
		return Login.FACEBOOK;
	}

	@Override
	public Optional<String> clientId() {
		return appId.isBlank() || appSecret.isBlank() ? Optional.empty() : Optional.of(appId);
	}

	@Override
	public Grant exchange(String code, String redirectUri) {
		try {
			TokenResponse token = http.get()
					.uri(uri -> uri.path("/oauth/access_token")
							.queryParam("client_id", appId)
							.queryParam("client_secret", appSecret)
							.queryParam("redirect_uri", redirectUri)
							.queryParam("code", code)
							.build())
					.retrieve()
					.body(TokenResponse.class);
			if (token == null || token.access_token() == null) {
				throw new ProviderUnavailableException(Login.FACEBOOK, null);
			}
			Me me = http.get()
					.uri(uri -> uri.path("/me")
							.queryParam("fields", "id,name")
							.queryParam("access_token", token.access_token())
							.queryParam("appsecret_proof", proof(token.access_token()))
							.build())
					.retrieve()
					.body(Me.class);
			if (me == null || me.id() == null) {
				throw new ProviderUnavailableException(Login.FACEBOOK, null);
			}
			return new Grant(new ExternalProfile(Login.FACEBOOK, me.id(), me.name()), token.access_token());
		} catch (HttpClientErrorException e) {
			throw new InvalidCodeException();
		} catch (RestClientException e) {
			throw new ProviderUnavailableException(Login.FACEBOOK, e);
		}
	}

	private String proof(String accessToken) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(accessToken.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Every Java has HmacSHA256.", e);
		}
	}
}
