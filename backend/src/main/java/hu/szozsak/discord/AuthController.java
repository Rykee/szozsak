package hu.szozsak.discord;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuthController {

	record TokenRequest(@NotBlank String code) {
	}

	record TokenView(String access_token) {
	}

	private final DiscordClient discord;

	AuthController(DiscordClient discord) {
		this.discord = discord;
	}

	@PostMapping("/api/auth/token")
	TokenView token(@Valid @RequestBody TokenRequest request) {
		return new TokenView(discord.exchangeCode(request.code()));
	}
}
