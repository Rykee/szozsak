package com.deathscoffer.szozsak.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.deathscoffer.szozsak.data.ApiError
import com.deathscoffer.szozsak.data.Diagnostics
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
    data object Guide : Screen
}

/** Whether a Credential Manager cancellation is the player backing out, rather than Play services refusing the app. */
internal fun cancelledByPlayer(message: String?): Boolean = message?.contains("cancel", ignoreCase = true) == true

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
    val zoom = BoardZoom(store)
    var screen by mutableStateOf<Screen>(Screen.Message("Betöltés…", null))
        private set
    var backend by mutableStateOf<Backend?>(null)
        private set
    private var providers: Map<Login, String?>? = null
    private val credentials = CredentialManager.create(activity)

    /** Moves to another screen. Leaving a match's screen tells the server; the app closing on it does not, so it can open there again. */
    fun show(next: Screen) {
        val left = (screen as? Screen.Match)?.view?.info?.code
        screen = next
        if (left != null && left != (next as? Screen.Match)?.view?.info?.code) leaveMatch(left)
    }

    fun home() = show(Screen.Home)

    suspend fun providers(): Map<Login, String?> = providers ?: Auth.providers().also { providers = it }

    private fun use(session: String) {
        store.session = session
        backend = Backend(session) {
            // The server no longer knows this session, for example after the account was deleted on another device.
            if (store.session == session) {
                Diagnostics.warn("The server no longer knows this session")
                store.session = null
                start(null, "A bejelentkezésed lejárt. Jelentkezz be újra, vagy játssz vendégként.")
            }
        }
    }

    /**
     * Starts the app: finishes a provider login that is coming back, else keeps the saved session, else starts a
     * guest. A link with ?match=CODE then opens that match, and no link the match the app closed in.
     */
    fun start(link: Uri?, notice: String? = null) {
        show(Screen.Message("Betöltés…", null))
        Diagnostics.log("Starting: ${linkKind(link)}")
        scope.launch {
            try {
                val message = notice ?: finishLogin(link)
                val session = store.session ?: firstSession()
                use(session)
                val match = link?.getQueryParameter("match")
                when {
                    match != null -> openMatch(match)
                    message != null || isLoginCallback(link) -> show(Screen.Account(message))
                    else -> reopenMatch()
                }
            } catch (error: Exception) {
                Diagnostics.warn("Could not start: $error")
                show(Screen.Message(messageOf(error, "Nem sikerült betölteni a játékot. Próbáld újra később."), { start(link, notice) }))
            }
        }
    }

    /** Opens the unfinished match the app closed in, or home when there is none. */
    private suspend fun reopenMatch() {
        val current = backend ?: return
        val loading = screen
        val match = runCatching { current.currentMatch() }.onFailure(Diagnostics::unexpected).getOrNull()
        // A link, or the server refusing the session, may have moved the app on in the meantime.
        if (screen == loading && store.session == current.session) show(if (match == null) Screen.Home else Screen.Match(match))
    }

    /**
     * The session of a phone that has none yet: a returning Google player is signed in by Play services, a new one
     * is offered their Google accounts, and anyone who declines plays as a guest.
     */
    private suspend fun firstSession(): String {
        val clientId = runCatching { providers()[Login.GOOGLE] }.getOrNull()
        if (clientId != null) {
            val idToken = quietGoogleIdToken(GetGoogleIdOption.Builder().setServerClientId(clientId).setFilterByAuthorizedAccounts(true).setAutoSelectEnabled(true).build())
                ?: quietGoogleIdToken(GetGoogleIdOption.Builder().setServerClientId(clientId).setFilterByAuthorizedAccounts(false).build())
            if (idToken != null) {
                runCatching { Auth.googleIdToken(idToken, null) }
                    .onSuccess { Diagnostics.log("First launch: signed in with Google"); return it }
                    .onFailure { reportGoogleRefusal(it) }
            }
        }
        Diagnostics.log("First launch: playing as a guest")
        return Auth.guest()
    }

    /** A Google ID token, or null for any reason Play services gives none: the first launch then plays as a guest. */
    private suspend fun quietGoogleIdToken(option: androidx.credentials.CredentialOption): String? = try {
        googleIdToken(option)
    } catch (error: NoCredentialException) {
        null
    } catch (error: GetCredentialException) {
        Diagnostics.report("google_sign_in", error, "first launch")
        null
    }

    /** Reports the backend refusing a Google ID token, which a lost connection does not explain. */
    private fun reportGoogleRefusal(error: Throwable) {
        if (error is ApiError && error.status == 0) Diagnostics.warn("Google sign-in: no connection") else Diagnostics.report("google_id_token", error)
    }

    /**
     * Asks Play services for a Google ID token. Null when the player declines. Play services also calls refusing an
     * app it does not know a cancellation ("[16] Account reauth failed"): that one is thrown, to be reported.
     */
    private suspend fun googleIdToken(option: androidx.credentials.CredentialOption): String? = try {
        val credential = credentials.getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build()).credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            GoogleIdTokenCredential.createFrom(credential.data).idToken
        } else {
            null
        }
    } catch (error: GetCredentialCancellationException) {
        if (!cancelledByPlayer(error.message)) throw error
        Diagnostics.log("Google sign-in: ${error.message}")
        null
    }

    /**
     * The account screen's Google button: Play services' account sheet, then a sign-in that adds Google to this
     * account, or moves a guest's results into the Google account they already have. Throws to show why it failed.
     */
    suspend fun signInWithGoogle(clientId: String) {
        val idToken = try {
            googleIdToken(GetSignInWithGoogleOption.Builder(clientId).build())
        } catch (error: GetCredentialException) {
            Diagnostics.report("google_sign_in", error, "account screen")
            throw ApiError(0, "GOOGLE_UNAVAILABLE", "A Google-bejelentkezés most nem érhető el ezen a telefonon.")
        } ?: return Diagnostics.log("Google sign-in cancelled")
        val session = try {
            Auth.googleIdToken(idToken, store.session)
        } catch (error: Exception) {
            reportGoogleRefusal(error)
            throw error
        }
        Diagnostics.log("Signed in with Google")
        signedIn(session)
    }

    /** A link that reaches the running app: a provider login coming back, or a match invite. */
    fun openLink(link: Uri?) {
        if (link == null) return
        Diagnostics.log("Opened by a link: ${linkKind(link)}")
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
            .onFailure {
                Diagnostics.unexpected(it)
                show(Screen.Home)
            }
    }

    /** What a link is for, without its codes, for the log. */
    private fun linkKind(link: Uri?): String = when {
        link == null -> "no link"
        isLoginCallback(link) -> "a login coming back"
        link.getQueryParameter("match") != null -> "a match invite"
        else -> "a link to ${link.path}"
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
            Diagnostics.log("Signed in with ${pending.provider}")
            null
        } catch (error: ApiError) {
            if (error.status == 0) Diagnostics.warn("${pending.provider} sign-in: no connection") else Diagnostics.report("external_login", error, pending.provider.name)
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
        Diagnostics.log("Signing out")
        val old = store.session
        if (old != null) scope.launch { runCatching { Auth.logOut(old) } }
        // Play services would otherwise sign the same Google account straight back in.
        scope.launch { runCatching { credentials.clearCredentialState(ClearCredentialStateRequest()) } }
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

    private fun leaveMatch(code: String) {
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
                Screen.Guide -> GuideScreen(app)
            }
        }
    }
}
