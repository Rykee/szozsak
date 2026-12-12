package hu.szozsak.discord;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;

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
 * <p>Discord's bot ("test-bot") knows three Activity instances: "i-1-gc-10-20" in channel 20 with user USER_ID in it,
 * "i-1-gc-10-403" with the same user in a channel the bot may not post to, and "i-1-pc-30" in a private channel.
 * "i-1-gc-10-21" runs with somebody else in it. Every message the bot posts is kept in {@link #posts}.
 * Every exchange needs the redirect https://szozsak.example/ except the Activity's, and the test secrets.
 */
public final class FakeDiscord {

	public static final String USER_ID = "80351110224678912";
	public static final String REDIRECT = "https://szozsak.example/";
	public static final int AVATAR_COLOR = 0xff8800;
	private static final String REDIRECT_PARAM = "redirect_uri=https%3A%2F%2Fszozsak.example%2F";

	/** A message posted to a channel: its raw multipart body, one char per byte. */
	public record Post(String channel, String body) {
	}

	public final List<Post> posts = new CopyOnWriteArrayList<>();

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
		server.createContext("/applications/test-client/activity-instances/", bot(exchange -> {
			String id = lastSegment(exchange);
			String kind = id.contains("-pc-") ? "pc" : "gc";
			String user = id.equals("i-1-gc-10-21") ? "111" : USER_ID;
			respond(exchange, 200, "{\"instance_id\":\"%s\",\"location\":{\"id\":\"x\",\"kind\":\"%s\",\"channel_id\":\"%s\"},\"users\":[\"%s\"]}"
					.formatted(id, kind, id.substring(id.lastIndexOf('-') + 1), user));
		}));
		server.createContext("/users/" + USER_ID, bot(exchange -> respond(exchange, 200,
				"{\"id\":\"" + USER_ID + "\",\"username\":\"tester\",\"global_name\":\"Te_ster\",\"avatar\":\"abc\"}")));
		server.createContext("/avatars/" + USER_ID + "/abc.png", exchange -> {
			var picture = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
			for (int i = 0; i < 64; i++) {
				picture.setRGB(i % 8, i / 8, AVATAR_COLOR);
			}
			var png = new ByteArrayOutputStream();
			ImageIO.write(picture, "png", png);
			exchange.sendResponseHeaders(200, png.size());
			exchange.getResponseBody().write(png.toByteArray());
			exchange.close();
		});
		server.createContext("/channels/", bot(exchange -> {
			String channel = exchange.getRequestURI().getPath().split("/")[2];
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
			if (channel.equals("403")) {
				respond(exchange, 403, "{\"message\":\"Missing Access\",\"code\":50001}");
				return;
			}
			posts.add(new Post(channel, body));
			respond(exchange, 200, "{}");
		}));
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

	/** Answers 401 to anyone but the bot. */
	private static HttpHandler bot(HttpHandler handler) {
		return exchange -> {
			if ("Bot test-bot".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
				handler.handle(exchange);
			} else {
				respond(exchange, 401, "{}");
			}
		};
	}

	private static String lastSegment(HttpExchange exchange) {
		String path = exchange.getRequestURI().getPath();
		return path.substring(path.lastIndexOf('/') + 1);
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
