package hu.szozsak.match;

import hu.szozsak.domain.Player;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.Mark;
import hu.szozsak.domain.Word;
import hu.szozsak.game.AnswerView;
import hu.szozsak.game.AttemptView;
import hu.szozsak.leaderboard.Standings;
import hu.szozsak.match.Match.Entry;
import hu.szozsak.match.Match.Standing;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MatchController {

	record AttemptRequest(@NotNull List<String> letters) {
	}

	/** The letters typed so far for one row, numbered from 0, not yet submitted. The service checks them. */
	record DraftRequest(int row, @NotNull List<String> letters) {
	}

	/** The emoji is checked against the whitelist in the service, so a missing one is an invalid reaction too. */
	record ReactionRequest(String emoji) {
	}

	/** What the host picks in the lobby. The time limit is whole minutes, given in seconds. */
	record SettingsRequest(long timeLimitSeconds, int maxAttempts) {
	}

	/** The Discord Activity instance the match is created in. Both the body and the id are optional. */
	record CreateRequest(@Size(max = 200) String instanceId) {
	}

	/** The caller's own board: the daily game's fields without the puzzle number. The answer shows once the caller sees all. */
	record BoardView(int wordLength, int maxAttempts, GameStatus status, int attemptsLeft, List<AttemptView> attempts,
			AnswerView answer) {
	}

	/**
	 * One player. Letters are null for others until the viewer sees all, the place is set only once the
	 * match is finished, and the place is null for a player who did not solve it. {@code typed} counts the
	 * letters of the row the player is typing, for everyone. {@code draft} is that row's letters, and like
	 * the letters it is null until the viewer sees all.
	 */
	record PlayerView(String id, String name, boolean you, boolean host, GameStatus status, List<List<Mark>> marks,
			List<List<String>> letters, int attempts, Long solvedInMs, Integer place, int typed, List<String> draft) {
	}

	/** A spectator. {@code you} is true for the caller's own entry. */
	record SpectatorView(String name, boolean you) {
	}

	record ReactionView(long id, String name, String emoji) {
	}

	/**
	 * The match as one member sees it. {@code you} is null in the lobby and for a spectator, who has no
	 * board. {@code answer} is set when the viewer sees all. The time limit and the number of guesses are
	 * the host's settings.
	 */
	record MatchView(String code, MatchStatus status, MatchRole role, boolean youAreHost, int maxPlayers,
			long timeLimitSeconds, int maxAttempts, Long remainingMs, BoardView you, List<PlayerView> players,
			List<SpectatorView> spectators, AnswerView answer, List<ReactionView> reactions, RematchView rematch) {
	}

	/** The follow-up match, set once someone has pressed play again. */
	record RematchView(String code, String hostName) {
	}

	private final MatchService matches;
	private final MatchListings listings;
	private final MatchLeaderboard leaderboard;

	MatchController(MatchService matches, MatchListings listings, MatchLeaderboard leaderboard) {
		this.matches = matches;
		this.listings = listings;
		this.leaderboard = leaderboard;
	}

	@PostMapping("/api/matches")
	MatchView create(@AuthenticationPrincipal Player user, @Valid @RequestBody(required = false) CreateRequest request) {
		return view(matches.create(user, request == null ? null : request.instanceId()), user);
	}

	@GetMapping("/api/matches")
	List<MatchListings.OpenMatch> openMatches(@RequestParam String instance) {
		return listings.openIn(instance);
	}

	@PostMapping("/api/matches/{code}/players")
	MatchView join(@AuthenticationPrincipal Player user, @PathVariable String code) {
		return view(matches.join(user, code), user);
	}

	@PostMapping("/api/matches/{code}/start")
	MatchView start(@AuthenticationPrincipal Player user, @PathVariable String code) {
		return view(matches.start(user, code), user);
	}

	/** Declared by its own path, so "history" is never read as a match code. */
	@GetMapping("/api/matches/history")
	MatchListings.HistoryPage history(@AuthenticationPrincipal Player user,
			@RequestParam(required = false) String before) {
		return listings.history(user.id(), before);
	}

	/** The unfinished match the caller's app closed in, or 204 for none. Declared by its own path, like the history. */
	@GetMapping("/api/matches/current")
	ResponseEntity<MatchView> current(@AuthenticationPrincipal Player user) {
		return matches.current(user)
				.map(snapshot -> ResponseEntity.ok(view(snapshot, user)))
				.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@PutMapping("/api/matches/{code}/settings")
	MatchView configure(@AuthenticationPrincipal Player user, @PathVariable String code, @RequestBody SettingsRequest request) {
		return view(matches.configure(user, code, MatchSettings.parse(request.timeLimitSeconds(), request.maxAttempts())), user);
	}

	@DeleteMapping("/api/matches/{code}/players/{player}")
	MatchView kick(@AuthenticationPrincipal Player user, @PathVariable String code, @PathVariable String player) {
		return view(matches.kick(user, code, player), user);
	}

	/** The caller left the match's screen. */
	@PostMapping("/api/matches/{code}/leave")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void leave(@AuthenticationPrincipal Player user, @PathVariable String code) {
		matches.leave(user, code);
	}

	@GetMapping("/api/matches/{code}")
	MatchView get(@AuthenticationPrincipal Player user, @PathVariable String code) {
		return view(matches.get(user, code), user);
	}

	@PostMapping("/api/matches/{code}/reactions")
	MatchView react(@AuthenticationPrincipal Player user, @PathVariable String code,
			@RequestBody ReactionRequest request) {
		return view(matches.react(user, code, request.emoji()), user);
	}

	@PostMapping("/api/matches/{code}/rematch")
	MatchView rematch(@AuthenticationPrincipal Player user, @PathVariable String code) {
		return view(matches.rematch(user, code), user);
	}

	@PutMapping("/api/matches/{code}/draft")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void draft(@AuthenticationPrincipal Player user, @PathVariable String code, @Valid @RequestBody DraftRequest request) {
		matches.draft(user, code, request.row(), request.letters());
	}

	@GetMapping("/api/leaderboard/matches")
	Standings<MatchLeaderboard.Entry> leaderboard(@AuthenticationPrincipal Player user) {
		return leaderboard.standings(user.id());
	}

	@PostMapping("/api/matches/{code}/attempts")
	MatchView attempt(@AuthenticationPrincipal Player user, @PathVariable String code,
			@Valid @RequestBody AttemptRequest request) {
		return view(matches.play(user, code, Word.ofLetters(request.letters())), user);
	}

	private MatchView view(MatchService.Snapshot snapshot, Player caller) {
		Match match = snapshot.match();
		MatchStatus status = snapshot.status();
		boolean finished = status == MatchStatus.FINISHED;
		MatchRole role = match.roleOf(caller.id()).orElseThrow();
		boolean seesAll = match.seesAll(caller.id(), snapshot.now());
		AnswerView answer = seesAll ? AnswerView.of(match.answer()) : null;
		List<Standing> standings = finished
				? match.ranking()
				: match.entries().stream().map(entry -> new Standing(entry, null)).toList();
		List<PlayerView> players = standings.stream().map(standing -> {
			Entry entry = standing.entry();
			boolean you = entry.id().equals(caller.id());
			List<String> draft = snapshot.drafts().getOrDefault(entry.id(), List.of());
			return new PlayerView(
					String.valueOf(entry.id().value()),
					entry.displayName(),
					you,
					entry.id().equals(match.host()),
					entry.game().status(),
					entry.game().attempts().stream().map(attempt -> attempt.feedback().marks()).toList(),
					you || seesAll ? entry.game().attempts().stream().map(attempt -> attempt.guess().letterTexts()).toList() : null,
					entry.game().attempts().size(),
					match.solvedIn(entry).map(Duration::toMillis).orElse(null),
					standing.place(),
					draft.size(),
					seesAll ? draft : null);
		}).toList();
		BoardView board = status == MatchStatus.LOBBY || role == MatchRole.SPECTATOR
				? null
				: board(match.entry(caller.id()).orElseThrow().game(), answer);
		List<SpectatorView> spectators = match.spectators().stream()
				.map(spectator -> new SpectatorView(spectator.displayName(), spectator.id().equals(caller.id())))
				.toList();
		return new MatchView(
				match.code().value(),
				status,
				role,
				match.host().equals(caller.id()),
				matches.maxPlayers(),
				match.settings().timeLimit().toSeconds(),
				match.settings().maxAttempts(),
				match.remaining(snapshot.now()).map(Duration::toMillis).orElse(null),
				board,
				players,
				spectators,
				answer,
				snapshot.reactions().stream()
						.map(event -> new ReactionView(event.id(), event.name(), event.reaction().emoji()))
						.toList(),
				snapshot.rematch().map(rematch -> new RematchView(rematch.code().value(), rematch.hostName())).orElse(null));
	}

	private static BoardView board(Game game, AnswerView answer) {
		return new BoardView(
				Word.LENGTH,
				game.maxAttempts(),
				game.status(),
				game.attemptsLeft(),
				game.attempts().stream().map(AttemptView::of).toList(),
				answer);
	}
}
