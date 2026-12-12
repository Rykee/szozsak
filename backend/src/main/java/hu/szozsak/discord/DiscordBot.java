package hu.szozsak.discord;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Discord's API as the app's own bot, which must be in a server to post there. Off while the bot token is blank. */
@Component
class DiscordBot {

	/** A running Activity: where it runs, and the Discord ids of the people in it now. */
	record ActivityInstance(Location location, List<String> users) {
	}

	/** {@code kind} is "gc" for a server's channel and "pc" for a private one. */
	record Location(String kind, String channel_id) {
	}

	record User(String id, String username, String global_name, String avatar) {

		/** The name Discord shows: the global name when set, else the username. */
		String name() {
			return global_name != null && !global_name.isBlank() ? global_name : username;
		}
	}

	private static final int SUPPRESS_NOTIFICATIONS = 1 << 12;
	private static final int ACTION_ROW = 1;
	private static final int BUTTON = 2;
	private static final int LINK = 5;

	private final RestClient api;
	private final RestClient cdn;
	private final String applicationId;
	private final boolean enabled;

	DiscordBot(
			@Value("${szozsak.discord.api-base}") String apiBase,
			@Value("${szozsak.discord.cdn-base}") String cdnBase,
			@Value("${szozsak.discord.client-id}") String applicationId,
			@Value("${szozsak.discord.bot-token}") String token) {
		var requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		// Discord asks bots for a User-Agent of this form.
		RestClient.Builder builder = RestClient.builder().requestFactory(requestFactory)
				.defaultHeader(HttpHeaders.USER_AGENT, "DiscordBot (https://szozsak.deaths-coffer.com, 1.0)");
		this.cdn = builder.clone().baseUrl(cdnBase).build();
		this.api = builder.clone().baseUrl(apiBase).defaultHeader(HttpHeaders.AUTHORIZATION, "Bot " + token).build();
		this.applicationId = applicationId;
		this.enabled = !token.isBlank() && !applicationId.isBlank();
	}

	boolean enabled() {
		return enabled;
	}

	ActivityInstance instance(String instanceId) {
		return api.get().uri("/applications/{app}/activity-instances/{instance}", applicationId, instanceId)
				.retrieve()
				.body(ActivityInstance.class);
	}

	User user(String userId) {
		return api.get().uri("/users/{id}", userId).retrieve().body(User.class);
	}

	/** The user's picture, or the one Discord gives people without one. Empty when it cannot be loaded. */
	Optional<BufferedImage> avatar(User user) {
		String path = user.avatar() == null
				? "/embed/avatars/" + (Long.parseLong(user.id()) >> 22) % 6 + ".png"
				: "/avatars/" + user.id() + "/" + user.avatar() + ".png?size=512";
		try {
			byte[] bytes = cdn.get().uri(path).retrieve().body(byte[].class);
			return bytes == null ? Optional.empty() : Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(bytes)));
		} catch (RestClientException | IOException e) {
			return Optional.empty();
		}
	}

	/** Posts the text with a PNG under it and a button that opens the Activity. It pings and notifies nobody. */
	void post(String channelId, String text, byte[] png, String description, String buttonLabel) {
		var message = Map.of(
				"content", text,
				"flags", SUPPRESS_NOTIFICATIONS,
				"allowed_mentions", Map.of("parse", List.of()),
				"attachments", List.of(Map.of("id", 0, "filename", "szozsak.png", "description", description)),
				"components", List.of(Map.of("type", ACTION_ROW, "components", List.of(Map.of(
						"type", BUTTON,
						"style", LINK,
						"label", buttonLabel,
						"url", "https://discord.com/activities/" + applicationId)))));
		var json = new HttpHeaders();
		json.setContentType(MediaType.APPLICATION_JSON);
		var file = new HttpHeaders();
		file.setContentType(MediaType.IMAGE_PNG);
		file.setContentDispositionFormData("files[0]", "szozsak.png");
		var parts = new LinkedMultiValueMap<String, Object>();
		parts.add("payload_json", new HttpEntity<>(message, json));
		parts.add("files[0]", new HttpEntity<>(new ByteArrayResource(png), file));
		api.post().uri("/channels/{id}/messages", channelId)
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(parts)
				.retrieve()
				.toBodilessEntity();
	}
}
