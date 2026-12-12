package hu.szozsak.discord;

import hu.szozsak.account.Accounts;
import hu.szozsak.account.Login;
import hu.szozsak.domain.Attempt;
import hu.szozsak.domain.Feedback;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.GameStatus;
import hu.szozsak.domain.PlayerId;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/** Shows a daily game finished in the Discord Activity to the channel it was played in, without its letters. */
@Component
public class ChannelResults {

	private static final Logger log = LoggerFactory.getLogger(ChannelResults.class);
	private static final Pattern INSTANCE_ID = Pattern.compile("[A-Za-z0-9-]+");
	private static final Pattern MARKDOWN = Pattern.compile("[\\\\*_~`|>#\\[\\]()<:@-]");

	private final DiscordBot bot;
	private final Accounts accounts;
	private final TaskExecutor executor;

	ChannelResults(DiscordBot bot, Accounts accounts, TaskExecutor executor) {
		this.bot = bot;
		this.accounts = accounts;
		this.executor = executor;
	}

	/**
	 * Posts the finished game in the background. The instance is only what the client says it is in: Discord
	 * tells which channel that is, and nothing is posted unless it also says the player is there. A post that
	 * fails, such as in a server without the bot, is logged and dropped.
	 */
	public void post(PlayerId player, int puzzleNumber, Game game, String instanceId) {
		if (!bot.enabled() || instanceId == null || !INSTANCE_ID.matcher(instanceId).matches()) {
			return;
		}
		executor.execute(() -> {
			try {
				postNow(player, puzzleNumber, game, instanceId);
			} catch (RestClientException e) {
				log.warn("Could not post a daily result to Discord: {}", e.getMessage());
			}
		});
	}

	private void postNow(PlayerId player, int puzzleNumber, Game game, String instanceId) {
		DiscordBot.ActivityInstance instance = bot.instance(instanceId);
		if (!"gc".equals(instance.location().kind())) {
			return;
		}
		Optional<String> present = accounts.subjects(player, Login.DISCORD).stream().filter(instance.users()::contains).findFirst();
		if (present.isEmpty()) {
			log.warn("Did not post a daily result to Discord: the player is not in the Activity instance they named.");
			return;
		}
		DiscordBot.User user = bot.user(present.get());
		List<Feedback> guesses = game.attempts().stream().map(Attempt::feedback).toList();
		String score = (game.status() == GameStatus.WON ? guesses.size() : "X") + "/" + Game.MAX_ATTEMPTS;
		bot.post(
				instance.location().channel_id(),
				MARKDOWN.matcher(user.name()).replaceAll("\\\\$0") + " játszott",
				ResultImage.png(puzzleNumber, guesses, bot.avatar(user)),
				"Szózsák #" + puzzleNumber + ", " + score,
				"Játssz most!");
	}
}
