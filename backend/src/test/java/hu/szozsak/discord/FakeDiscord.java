package hu.szozsak.discord;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * A stand-in for the login providers, each under its own path.
 * <ul>
 * <li>Discord (the root): the Activity's code "good-code" (no redirect) and the website's "web-code"
 * (redirect https://szozsak.example/) exchange for "good-token", user 80351110224678912 with only a
 * username, "tester". Code "broken-code" makes Discord answer 500.</li>
 * <li>Google (/google): "google-code" for "g-token", user "g-123", given name "Gábor". Its tokeninfo knows the ID
 * token "g-id-token" as that user, issued for "g-client", and "other-app-token" as issued for another app.</li>
 * <li>Facebook (/facebook): "fb-code" for "fb-token", user "fb-1", "Fanni Facebook". /me demands the right
 * appsecret_proof.</li>
 * </ul>
 * Every exchange needs the redirect https://szozsak.example/ except the Activity's, and the test secrets.
 */
public final class FakeDiscord {

	public static final String USER_ID = "80351110224678912";
	public static final String REDIRECT = "https://szozsak.example/";
	private static final String REDIRECT_PARAM = "redirect_uri=https%3A%2F%2Fszozsak.example%2F";

	private final HttpServer server;

	public FakeDiscord() throws IOException {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/oauth2/token", exchange -> {
			String form = body(exchange);
			if (form.contains("code=broken-code")) {
				respond(exchange, 500, "{}");
				return;
			}
			boolean activity = form.contains("code=good-code") && !form.contains("redirect_uri");
			boolean website = form.contains("code=web-code") && form.contains(REDIRECT_PARAM);
			boolean ok = (activity || website) && form.contains("client_secret=test-secret") && form.contains("grant_type=authorization_code");
			respond(exchange, ok ? 200 : 400, ok ? "{\"access_token\":\"good-token\",\"token_type\":\"Bearer\"}" : "{\"error\":\"invalid_grant\"}");
		});
		server.createContext("/users/@me", exchange -> {
			boolean ok = "Bearer good-token".equals(exchange.getRequestHeaders().getFirst("Authorization"));
			respond(exchange, ok ? 200 : 401, ok ? "{\"id\":\"" + USER_ID + "\",\"username\":\"tester\"}" : "{\"message\":\"401: Unauthorized\"}");
		});
		server.createContext("/google/token", exchange -> {
			String form = body(exchange);
			boolean ok = form.contains("code=google-code") && form.contains(REDIRECT_PARAM) && form.contains("client_secret=g-secret");
			respond(exchange, ok ? 200 : 400, ok ? "{\"access_token\":\"g-token\",\"id_token\":\"x\"}" : "{\"error\":\"invalid_grant\"}");
		});
		server.createContext("/google/userinfo", exchange -> {
			boolean ok = "Bearer g-token".equals(exchange.getRequestHeaders().getFirst("Authorization"));
			respond(exchange, ok ? 200 : 401, ok ? "{\"sub\":\"g-123\",\"name\":\"Gábor Google\",\"given_name\":\"Gábor\"}" : "{}");
		});
		server.createContext("/google/tokeninfo", exchange -> {
			String query = query(exchange);
			String audience = query.contains("id_token=g-id-token") ? "g-client" : query.contains("id_token=other-app-token") ? "other-client" : null;
			respond(exchange, audience == null ? 400 : 200, audience == null ? "{\"error\":\"invalid_token\"}"
					: "{\"aud\":\"" + audience + "\",\"iss\":\"https://accounts.google.com\",\"sub\":\"g-123\",\"name\":\"Gábor Google\",\"given_name\":\"Gábor\"}");
		});
		server.createContext("/facebook/oauth/access_token", exchange -> {
			String query = query(exchange);
			boolean ok = query.contains("code=fb-code") && query.contains("client_secret=f-secret") && query.contains("redirect_uri=" + REDIRECT);
			respond(exchange, ok ? 200 : 400, ok ? "{\"access_token\":\"fb-token\"}" : "{\"error\":{\"message\":\"bad code\"}}");
		});
		server.createContext("/facebook/me", exchange -> {
			String query = query(exchange);
			boolean ok = query.contains("access_token=fb-token") && query.contains("appsecret_proof=" + proof("f-secret", "fb-token"));
			respond(exchange, ok ? 200 : 400, ok ? "{\"id\":\"fb-1\",\"name\":\"Fanni Facebook\"}" : "{\"error\":{\"message\":\"bad token\"}}");
		});
		server.start();
	}

	public String baseUrl() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	private static String body(HttpExchange exchange) throws IOException {
		return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
	}

	private static String query(HttpExchange exchange) {
		String raw = exchange.getRequestURI().getRawQuery();
		return raw == null ? "" : URLDecoder.decode(raw, StandardCharsets.UTF_8);
	}

	private static String proof(String secret, String token) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(token.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
