package hu.szozsak.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Serves the terms of service, the privacy policy and how to delete an account, which Discord, Google, Facebook
 * and Google Play ask for. The
 * contact paragraph shows szozsak.legal.contact, and is left out while that is blank.
 */
@RestController
class LegalController {

	private static final MediaType HTML_UTF8 = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

	private final Map<String, String> pages;

	LegalController(@Value("${szozsak.legal.contact:}") String contact) {
		this.pages = Map.of("terms", render("legal/terms.html", contact), "privacy", render("legal/privacy.html", contact),
				"delete", render("legal/delete.html", contact));
	}

	@GetMapping("/api/legal/{page}")
	ResponseEntity<String> page(@PathVariable String page) {
		String html = pages.get(page);
		return html == null ? ResponseEntity.notFound().build() : ResponseEntity.ok().contentType(HTML_UTF8).body(html);
	}

	private static String render(String path, String contact) {
		try {
			String html = new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
			return contact.isBlank()
					? html.replaceAll("(?s)<!--contact-->.*?<!--/contact-->", "")
					: html.replace("{{contact}}", HtmlUtils.htmlEscape(contact.strip()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
