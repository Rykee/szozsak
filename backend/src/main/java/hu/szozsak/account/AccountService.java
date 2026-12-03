package hu.szozsak.account;

import static hu.szozsak.account.AccountRejectedException.Reason.ALREADY_HAS_PASSWORD;
import static hu.szozsak.account.AccountRejectedException.Reason.INVALID_LOGIN;
import static hu.szozsak.account.AccountRejectedException.Reason.INVALID_NAME;
import static hu.szozsak.account.AccountRejectedException.Reason.INVALID_PASSWORD;
import static hu.szozsak.account.AccountRejectedException.Reason.INVALID_USERNAME;
import static hu.szozsak.account.AccountRejectedException.Reason.TOO_MANY_ATTEMPTS;
import static hu.szozsak.account.AccountRejectedException.Reason.USERNAME_TAKEN;

import hu.szozsak.domain.PlayerId;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Signing in and the account itself. Every sign-in ends in a new session for one account:
 * <ul>
 * <li>A guest gets an account with no login at all.</li>
 * <li>A login someone already used opens the account it belongs to.</li>
 * <li>A new login joins the account of whoever is signed in, so a guest keeps their games when they sign
 * up and a player can add a second way in. With nobody signed in, it makes a new account.</li>
 * </ul>
 */
@Service
public class AccountService {

	/** A new session and the account it opens. */
	public record SignedIn(String session, PlayerId player) {
	}

	/** An account as its owner sees it. {@code username} is set when the account has a password login. */
	public record Profile(PlayerId id, String name, List<Login> logins, String username) {

		public boolean guest() {
			return logins.isEmpty();
		}
	}

	private static final Pattern USERNAME = Pattern.compile("[\\p{L}\\p{N}._-]{3,24}");
	private static final int MIN_PASSWORD = 8;
	/** bcrypt reads at most 72 bytes. */
	private static final int MAX_PASSWORD_BYTES = 72;
	private static final int MAX_NAME = 24;
	private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");

	private final JdbcClient jdbc;
	private final Accounts accounts;
	private final Sessions sessions;
	private final PasswordEncoder passwords = PasswordEncoderFactories.createDelegatingPasswordEncoder();
	/** Compared against when the username is unknown, so a wrong username takes as long as a wrong password. */
	private final String unknownUserHash = passwords.encode("no such user");
	private final AttemptLimiter failedLogins = new AttemptLimiter(10, Duration.ofMinutes(15));
	private final AttemptLimiter guestsPerAddress = new AttemptLimiter(30, Duration.ofHours(1));
	private final SecureRandom random = new SecureRandom();

	AccountService(JdbcClient jdbc, Accounts accounts, Sessions sessions) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.sessions = sessions;
	}

	/** Starts a guest account, named like "Vendég 4821". {@code address} is the client's, for the limit on new guests. */
	@Transactional
	public SignedIn guest(String address) {
		if (guestsPerAddress.exhausted(address)) {
			throw new AccountRejectedException(TOO_MANY_ATTEMPTS);
		}
		guestsPerAddress.count(address);
		PlayerId player = accounts.create("Vendég %04d".formatted(random.nextInt(10_000)));
		return new SignedIn(sessions.open(player), player);
	}

	/** Signs in with Discord, Google or Facebook, by the rules in the class comment. */
	@Transactional
	public SignedIn signIn(ExternalProfile profile, Optional<PlayerId> current) {
		Optional<PlayerId> owner = jdbc.sql("select player_id from login_identity where provider = :provider and subject = :subject")
				.param("provider", profile.provider().name())
				.param("subject", profile.subject())
				.query((rs, row) -> new PlayerId(rs.getLong("player_id")))
				.optional();
		PlayerId player = owner.orElseGet(() -> {
			PlayerId joined = attach(current, providerName(profile.name()));
			jdbc.sql("insert into login_identity (provider, subject, player_id, created_at) values (:provider, :subject, :player, :now)")
					.param("provider", profile.provider().name())
					.param("subject", profile.subject())
					.param("player", joined.value())
					.param("now", accounts.now())
					.update();
			return joined;
		});
		return new SignedIn(sessions.open(player), player);
	}

	/** Adds a username and password to the signed-in account, or makes a new account with them. */
	@Transactional
	public SignedIn register(String username, String password, Optional<PlayerId> current) {
		String name = username == null ? "" : username.strip();
		if (!USERNAME.matcher(name).matches()) {
			throw new AccountRejectedException(INVALID_USERNAME);
		}
		if (password == null || password.length() < MIN_PASSWORD || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new AccountRejectedException(INVALID_PASSWORD);
		}
		if (current.isPresent() && accounts.logins(current.get()).contains(Login.PASSWORD)) {
			throw new AccountRejectedException(ALREADY_HAS_PASSWORD);
		}
		PlayerId player = attach(current, name);
		try {
			jdbc.sql("insert into password_login (player_id, username, password_hash, created_at) values (:player, :username, :hash, :now)")
					.param("player", player.value())
					.param("username", name)
					.param("hash", passwords.encode(password))
					.param("now", accounts.now())
					.update();
		} catch (DuplicateKeyException e) {
			throw new AccountRejectedException(USERNAME_TAKEN);
		}
		return new SignedIn(sessions.open(player), player);
	}

	/** Signs in with a username and password. After ten failures a username rests for fifteen minutes. */
	public SignedIn logIn(String username, String password) {
		String key = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
		if (failedLogins.exhausted(key)) {
			throw new AccountRejectedException(TOO_MANY_ATTEMPTS);
		}
		record Stored(PlayerId player, String hash) {
		}
		Optional<Stored> stored = jdbc.sql("select player_id, password_hash from password_login where lower(username) = :key")
				.param("key", key)
				.query((rs, row) -> new Stored(new PlayerId(rs.getLong("player_id")), rs.getString("password_hash")))
				.optional();
		boolean matches = passwords.matches(password == null ? "" : password, stored.map(Stored::hash).orElse(unknownUserHash));
		if (stored.isEmpty() || !matches) {
			failedLogins.count(key);
			throw new AccountRejectedException(INVALID_LOGIN);
		}
		failedLogins.forgive(key);
		return new SignedIn(sessions.open(stored.get().player()), stored.get().player());
	}

	public void logOut(String session) {
		sessions.close(session);
	}

	public Profile profile(PlayerId player) {
		String name = accounts.names(List.of(player)).get(player);
		String username = jdbc.sql("select username from password_login where player_id = :id")
				.param("id", player.value())
				.query(String.class)
				.optional()
				.orElse(null);
		return new Profile(player, name, accounts.logins(player), username);
	}

	public void rename(PlayerId player, String name) {
		accounts.rename(player, cleanName(name).orElseThrow(() -> new AccountRejectedException(INVALID_NAME)));
		sessions.forgetCached();
	}

	public void delete(PlayerId player) {
		accounts.delete(player);
		sessions.forgetCached();
	}

	/**
	 * The account a new login joins: the signed-in one, else a new account. A guest who signs up for the
	 * first time takes the login's name in place of the made-up guest name.
	 */
	private PlayerId attach(Optional<PlayerId> current, String name) {
		if (current.isEmpty()) {
			return accounts.create(name);
		}
		if (accounts.logins(current.get()).isEmpty()) {
			accounts.rename(current.get(), name);
			sessions.forgetCached();
		}
		return current.get();
	}

	/** A provider's name for someone, cut to fit: a provider allows longer names than we do. */
	private static String providerName(String name) {
		String clean = name == null ? "" : CONTROL.matcher(name).replaceAll("").strip();
		if (clean.codePointCount(0, clean.length()) > MAX_NAME) {
			clean = clean.substring(0, clean.offsetByCodePoints(0, MAX_NAME)).strip();
		}
		return clean.isEmpty() ? "Játékos" : clean;
	}

	/** A name as typed, trimmed, if it is one: 1 to 24 characters and no control characters. */
	private static Optional<String> cleanName(String name) {
		if (name == null) {
			return Optional.empty();
		}
		String clean = CONTROL.matcher(name).replaceAll("").strip();
		return clean.isEmpty() || clean.codePointCount(0, clean.length()) > MAX_NAME ? Optional.empty() : Optional.of(clean);
	}
}
