package hu.szozsak.account;

import hu.szozsak.domain.Player;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in account: who it is, its name, and deleting it. */
@RestController
class MeController {

	/** {@code guest} is true for an account with no login: losing this device's session loses it. */
	record MeView(String id, String name, boolean guest, List<Login> logins, String username) {
	}

	record RenameRequest(String name) {
	}

	private final AccountService accounts;

	MeController(AccountService accounts) {
		this.accounts = accounts;
	}

	@GetMapping("/api/me")
	MeView me(@AuthenticationPrincipal Player player) {
		return view(accounts.profile(player.id()));
	}

	@PatchMapping("/api/me")
	MeView rename(@AuthenticationPrincipal Player player, @RequestBody RenameRequest request) {
		accounts.rename(player.id(), request.name());
		return view(accounts.profile(player.id()));
	}

	@DeleteMapping("/api/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Player player) {
		accounts.delete(player.id());
	}

	private static MeView view(AccountService.Profile profile) {
		return new MeView(Long.toString(profile.id().value()), profile.name(), profile.guest(), profile.logins(), profile.username());
	}
}
