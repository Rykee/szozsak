package com.deathscoffer.szozsak.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.deathscoffer.szozsak.data.ApiError
import com.deathscoffer.szozsak.data.Auth
import com.deathscoffer.szozsak.data.Backend
import com.deathscoffer.szozsak.data.ORIGIN
import com.deathscoffer.szozsak.data.PendingLogin
import com.deathscoffer.szozsak.data.Sound
import com.deathscoffer.szozsak.data.Store
import com.deathscoffer.szozsak.data.messageOf
import com.deathscoffer.szozsak.game.DailyHistoryItem
import com.deathscoffer.szozsak.game.GameView
import com.deathscoffer.szozsak.game.Login
import com.deathscoffer.szozsak.game.MatchView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.security.SecureRandom

sealed interface Screen {
    data class Message(val text: String, val retry: (() -> Unit)?) : Screen
    data object Home : Screen
    data class Daily(val game: GameView) : Screen
    data class Match(val view: MatchView) : Screen
    data class History(val tab: HistoryTab) : Screen
    data class Leaderboard(val tab: BoardTab) : Screen
    data class PastMatch(val view: MatchView.Finished) : Screen
    data class PastDaily(val item: DailyHistoryItem) : Screen
    data class Account(val notice: String?) : Screen
}

/** Every provider sends the player back to the site's root, which the app opens as a verified link. */
private const val REDIRECT_URI = "$ORIGIN/"

/** Where a provider's login page is, asking for the person's id and name, nothing more. */
fun authorizeUrl(provider: Login, clientId: String, state: String): Uri {
    val base = when (provider) {
        Login.DISCORD -> Uri.parse("https://discord.com/oauth2/authorize").buildUpon().appendQueryParameter("scope", "identify").appendQueryParameter("prompt", "none")
        Login.GOOGLE -> Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon().appendQueryParameter("scope", "openid profile").appendQueryParameter("prompt", "select_account")
        Login.FACEBOOK -> Uri.parse("https://www.facebook.com/v23.0/dialog/oauth").buildUpon().appendQueryParameter("scope", "public_profile")
        Login.PASSWORD -> throw IllegalArgumentException("a password login has no provider page")
    }
    return base
        .appendQueryParameter("client_id", clientId)
        .appendQueryParameter("redirect_uri", REDIRECT_URI)
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("state", state)
        .build()
}

/** The app's one piece of navigation state, the session it plays with, and what the screens ask of the phone. */
class AppModel(private val activity: Activity, val store: Store, val sound: Sound, val scope: CoroutineScope) {
    var screen by mutableStateOf<Screen>(Screen.Message("Betöltés…", null))
        private set
    var backend by mutableStateOf<Backend?>(null)
        private set
    private var providers: Map<Login, String?>? = null

    fun show(next: Screen) {
        screen = next
    }

    fun home() = show(Screen.Home)

    suspend fun providers(): Map<Login, String?> = providers ?: Auth.providers().also { providers = it }

    private fun use(session: String) {
        store.session = session
        backend = Backend(session) {
            // The server no longer knows this session, for example after the account was deleted on another device.
            if (store.session == session) {
                store.session = null
                start(null, "A bejelentkezésed lejárt. Jelentkezz be újra, vagy játssz vendégként.")
            }
        }
    }

    /**
     * Starts the app: finishes a provider login that is coming back, else keeps the saved session, else starts a
     * guest. A link with ?match=CODE then opens that match.
     */
    fun start(link: Uri?, notice: String? = null) {
        show(Screen.Message("Betöltés…", null))
        scope.launch {
            try {
                var message = notice ?: finishLogin(link)
                val session = store.session ?: Auth.guest()
                use(session)
                val match = link?.getQueryParameter("match")
                when {
                    match != null -> openMatch(match)
                    message != null || isLoginCallback(link) -> show(Screen.Account(message))
                    else -> home()
                }
            } catch (error: Exception) {
                show(Screen.Message(messageOf(error, "Nem sikerült betölteni a játékot. Próbáld újra később."), { start(link, notice) }))
            }
        }
    }

    /** A link that reaches the running app: a provider login coming back, or a match invite. */
    fun openLink(link: Uri?) {
        if (link == null) return
        if (isLoginCallback(link) || backend == null) {
            start(link)
        } else {
            link.getQueryParameter("match")?.let { scope.launch { openMatch(it) } }
        }
    }

    private suspend fun openMatch(code: String) {
        val current = backend ?: return
        runCatching { current.joinMatch(code) }
            .onSuccess { show(Screen.Match(it)) }
            .onFailure { show(Screen.Home) }
    }

    private fun isLoginCallback(link: Uri?): Boolean = link?.getQueryParameter("state") != null

    /** Signs in with a provider's code if the link carries one we asked for. Returns what to tell the player, or null. */
    private suspend fun finishLogin(link: Uri?): String? {
        val state = link?.getQueryParameter("state") ?: return null
        val pending = store.takePending()
        val code = link.getQueryParameter("code")
        if (pending == null || pending.state != state || code == null) return if (code != null) "A bejelentkezés nem sikerült. Próbáld újra." else null
        return try {
            store.session = Auth.external(pending.provider, code, REDIRECT_URI, store.session)
            null
        } catch (error: ApiError) {
            error.message
        }
    }

    /** Leaves for the provider's login page, remembering where to come back to. */
    fun startExternal(provider: Login, clientId: String) {
        val bytes = ByteArray(16).also(SecureRandom()::nextBytes)
        val state = bytes.joinToString("") { "%02x".format(it) }
        store.savePending(PendingLogin(state, provider, null))
        CustomTabsIntent.Builder().build().launchUrl(activity, authorizeUrl(provider, clientId, state))
    }

    /** Starts over with this session, after a sign-in or sign-up. */
    fun signedIn(session: String) {
        use(session)
        show(Screen.Account(null))
    }

    /** Signs out on this phone and starts over as a new guest. */
    fun signOut() {
        val old = store.session
        if (old != null) scope.launch { runCatching { Auth.logOut(old) } }
        store.session = null
        backend = null
        start(null)
    }

    /** Invites by link, through the phone's share sheet. */
    fun invite(code: String) {
        val link = "$ORIGIN/?match=${Uri.encode(code)}"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Gyere, játsszunk Szózsákot! Kód: $code\n$link")
        activity.startActivity(Intent.createChooser(send, "Meghívás"))
    }

    /** Says you left the match's screen. It runs on the app's scope, so leaving the screen does not cancel it. */
    fun leaveMatch(code: String) {
        val current = backend ?: return
        scope.launch { runCatching { current.leaveMatch(code) } }
    }

    fun openPage(path: String) {
        CustomTabsIntent.Builder().build().launchUrl(activity, Uri.parse(ORIGIN + path))
    }
}

/** Draws the current screen. Each screen starts fresh, so leaving one stops everything it started. */
@Composable
fun App(app: AppModel) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Palette.green, background = Palette.background, surface = Palette.surface)) {
        val screen = app.screen
        BackHandler(enabled = screen !is Screen.Home && screen !is Screen.Message) {
            when (screen) {
                is Screen.PastMatch -> app.show(Screen.History(HistoryTab.MATCHES))
                is Screen.PastDaily -> app.show(Screen.History(HistoryTab.DAILY))
                else -> app.home()
            }
        }
        key(screen) {
            when (screen) {
                is Screen.Message -> MessageScreen(app, screen.text, screen.retry)
                Screen.Home -> HomeScreen(app)
                is Screen.Daily -> DailyScreen(app, screen.game)
                is Screen.Match -> MatchScreen(app, screen.view)
                is Screen.History -> HistoryScreen(app, screen.tab)
                is Screen.Leaderboard -> LeaderboardScreen(app, screen.tab)
                is Screen.PastMatch -> PastMatchScreen(app, screen.view)
                is Screen.PastDaily -> PastDailyScreen(app, screen.item)
                is Screen.Account -> AccountScreen(app, screen.notice)
            }
        }
    }
}
