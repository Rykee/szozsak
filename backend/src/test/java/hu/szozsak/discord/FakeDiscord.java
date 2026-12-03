package hu.szozsak.discord;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A stand-in for the Discord API. Code "good-code" exchanges for token "good-token", which
 * belongs to user 80351110224678912, who has only a username, "tester". Token "player-N" belongs to
 * user N, whose global name is "Player N" and username "player-N". Token "broken-token"
 * makes Discord answer 500.
 */
public final class FakeDiscord {

	public static final String USER_ID = "80351110224678912";

	final AtomicInteger userLookups = new AtomicInteger();
	private final HttpServer server;

	public FakeDiscord() throws IOException {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/oauth2/token", exchange -> {
			String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			boolean ok = form.contains("code=good-code") && form.contains("client_secret=test-secret")
					&& form.contains("grant_type=authorization_code");
			respond(exchange, ok ? 200 : 400, ok ? "{\"access_token\":\"good-token\",\"token_type\":\"Bearer\"}" : "{\"error\":\"invalid_grant\"}");
		});
		server.createContext("/users/@me", exchange -> {
			userLookups.incrementAndGet();
			String auth = exchange.getRequestHeaders().getFirst("Authorization");
			if ("Bearer good-token".equals(auth)) {
				respond(exchange, 200, "{\"id\":\"" + USER_ID + "\",\"username\":\"tester\"}");
			} else if (auth != null && auth.matches("Bearer player-\\d+")) {
				String n = auth.substring("Bearer player-".length());
				respond(exchange, 200, "{\"id\":\"" + n + "\",\"username\":\"player-" + n + "\",\"global_name\":\"Player " + n + "\"}");
			} else if ("Bearer broken-token".equals(auth)) {
				respond(exchange, 500, "{}");
			} else {
				respond(exchange, 401, "{\"message\":\"401: Unauthorized\"}");
			}
		});
		server.start();
	}

	public String baseUrl() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
