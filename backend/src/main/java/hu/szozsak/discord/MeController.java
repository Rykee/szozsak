package hu.szozsak.discord;

import hu.szozsak.domain.DiscordUserId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

	record MeView(String userId) {
	}

	@GetMapping("/api/me")
	MeView me(@AuthenticationPrincipal DiscordUserId user) {
		return new MeView(Long.toString(user.snowflake()));
	}
}
