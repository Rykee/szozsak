package com.deathscoffer.szozsak.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deathscoffer.szozsak.data.Diagnostics
import com.deathscoffer.szozsak.data.ApiError
import com.deathscoffer.szozsak.data.messageOf
import com.deathscoffer.szozsak.game.CODE_LENGTH
import com.deathscoffer.szozsak.game.DailyHistoryItem
import com.deathscoffer.szozsak.game.EXTERNAL_LOGINS
import com.deathscoffer.szozsak.game.GameStatus
import com.deathscoffer.szozsak.game.GameView
import com.deathscoffer.szozsak.game.LeaderText
import com.deathscoffer.szozsak.game.Login
import com.deathscoffer.szozsak.game.MatchView
import com.deathscoffer.szozsak.game.Me
import com.deathscoffer.szozsak.game.Page
import com.deathscoffer.szozsak.game.RowText
import com.deathscoffer.szozsak.game.Standings
import com.deathscoffer.szozsak.game.Stats
import com.deathscoffer.szozsak.game.dailyBoard
import com.deathscoffer.szozsak.game.dailyCaption
import com.deathscoffer.szozsak.game.dailyLeaderText
import com.deathscoffer.szozsak.game.dailyRowText
import com.deathscoffer.szozsak.game.formatDay
import com.deathscoffer.szozsak.game.matchLeaderText
import com.deathscoffer.szozsak.game.matchRowText
import com.deathscoffer.szozsak.game.normalizeCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** A screen with the header on top. `header` adds the buttons on the right. */
@Composable
fun Frame(app: AppModel, home: Boolean = true, detail: String? = null, clock: String? = null, clockLow: Boolean = false, header: @Composable () -> Unit = { SoundButton(app) }, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header(if (home) app::home else null, detail, clock, clockLow, header)
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** A column that scrolls when it is taller than the screen, and keeps a readable width on a tablet. */
@Composable
fun ScrollingColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun SoundButton(app: AppModel) {
    var muted by remember { mutableStateOf(app.sound.muted) }
    HeaderButton(if (muted) Icons.soundOff else Icons.soundOn, if (muted) "Hang bekapcsolása" else "Hang kikapcsolása") {
        app.sound.muted = !muted
        muted = !muted
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, password: Boolean = false, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value,
        onChange,
        modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
        ),
        colors = fieldColors(),
    )
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Palette.text,
    unfocusedTextColor = Palette.text,
    focusedBorderColor = Palette.green,
    unfocusedBorderColor = Palette.filledBorder,
    focusedLabelColor = Palette.green,
    unfocusedLabelColor = Palette.muted,
    cursorColor = Palette.text,
)

/** Runs one request at a time and shows why it failed. */
class Busy {
    var running by mutableStateOf(false)
    var error by mutableStateOf("")
}

@Composable
fun rememberRunner(): Pair<Busy, (suspend () -> Unit) -> Unit> {
    val busy = remember { Busy() }
    val scope = rememberCoroutineScope()
    return busy to { action ->
        if (!busy.running) {
            busy.running = true
            busy.error = ""
            scope.launch {
                try {
                    action()
                } catch (error: Exception) {
                    busy.error = messageOf(error, "Nem sikerült a kérés. Próbáld újra később.")
                } finally {
                    busy.running = false
                }
            }
        }
    }
}

/** The first screen: the daily puzzle, a new match, a code to join one, the history and the leaderboard. */
@Composable
fun HomeScreen(app: AppModel) {
    val backend = app.backend ?: return
    val (busy, run) = rememberRunner()
    var code by remember { mutableStateOf("") }
    var me by remember { mutableStateOf<Me?>(null) }
    LaunchedEffect(Unit) { me = runCatching { backend.me() }.onFailure(Diagnostics::unexpected).getOrNull() }
    Frame(app, home = false, header = {
        HeaderButton(Icons.help, "Hogyan játssz?") { app.show(Screen.Guide) }
        SoundButton(app)
        HeaderButton(Icons.person, "Fiók") { app.show(Screen.Account(null)) }
    }) {
        ScrollingColumn {
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Napi feladvány", Modifier.fillMaxWidth().height(52.dp), enabled = !busy.running) { run { app.show(Screen.Daily(backend.today())) } }
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Új többjátékos játék", Modifier.fillMaxWidth().height(52.dp), enabled = !busy.running) { run { app.show(Screen.Match(backend.createMatch())) } }
            Note("vagy csatlakozz egy játékhoz", Modifier.padding(top = 16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    code,
                    { code = normalizeCode(it) },
                    Modifier.weight(1f),
                    placeholder = { Text("KÓD", color = Palette.muted) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (code.length == CODE_LENGTH) run { app.show(Screen.Match(backend.joinMatch(code))) } }),
                    colors = fieldColors(),
                )
                PrimaryButton("Csatlakozás", enabled = !busy.running && code.length == CODE_LENGTH) { run { app.show(Screen.Match(backend.joinMatch(code))) } }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Korábbi játékok", Modifier.weight(1f), enabled = !busy.running) { app.show(Screen.History(HistoryTab.MATCHES)) }
                SecondaryButton("Ranglista", Modifier.weight(1f), enabled = !busy.running) { app.show(Screen.Leaderboard(BoardTab.DAILY)) }
            }
            ErrorText(busy.error)
            me?.let {
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (it.guest) "Vendégként játszol · " else "${it.name} · ", color = Palette.muted, fontSize = 14.sp)
                    Text(
                        if (it.guest) "Bejelentkezés" else "Fiók",
                        color = Palette.green,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.clickable { app.show(Screen.Account(null)) },
                    )
                }
            }
        }
    }
}

/** The daily game: the board, then fireworks and the stats window at the end. */
@Composable
fun DailyScreen(app: AppModel, initial: GameView) {
    val backend = app.backend ?: return
    val scope = rememberCoroutineScope()
    var game by remember { mutableStateOf(initial) }
    var stats by remember { mutableStateOf<Stats?>(null) }
    var fireworks by remember { mutableIntStateOf(0) }
    lateinit var play: PlayState

    fun showResults() {
        scope.launch {
            runCatching { backend.stats() }.onSuccess { stats = it }.onFailure { Diagnostics.unexpected(it); play.say("Nem sikerült betölteni a statisztikát.") }
        }
    }

    play = rememberPlayState(
        initial.board,
        PlayServices(
            submit = { letters ->
                try {
                    game = backend.submitAttempt(game.puzzleNumber, letters)
                } catch (error: ApiError) {
                    if (error.code == "PUZZLE_EXPIRED") throw ApiError(error.status, "GAME_OVER", "Új nap, új feladvány!")
                    throw error
                }
                game.board
            },
            reload = {
                game = backend.today()
                game.board
            },
            onFinish = { board ->
                if (board.status == GameStatus.WON) {
                    fireworks++
                    app.sound.win()
                } else {
                    app.sound.lose()
                }
                scope.launch {
                    delay(if (board.status == GameStatus.WON) 1400 else 600)
                    showResults()
                }
            },
        ),
        app.sound,
    )
    LaunchedEffect(Unit) { if (initial.board.status != GameStatus.IN_PROGRESS) showResults() }
    Box(Modifier.fillMaxSize()) {
        Frame(app, detail = "#${game.puzzleNumber}", header = {
            SoundButton(app)
            HeaderButton(Icons.chart, "Statisztika") { showResults() }
        }) {
            PlayArea(play, app.zoom)
        }
        Fireworks(fireworks)
    }
    stats?.let { StatsDialog(game.board, it) { stats = null } }
}

enum class HistoryTab(val label: String) { MATCHES("Többjátékos"), DAILY("Napi") }

/** One tab's list: pages in on demand, and keeps what it loaded while the screen is open. */
private class PagedList<T>(val load: suspend (List<T>) -> Page<T>, val keyOf: (T) -> Any) {
    var items by mutableStateOf<List<T>>(emptyList())
    var more by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var error by mutableStateOf("")

    suspend fun next() {
        if (loading) return
        loading = true
        failed = false
        error = ""
        try {
            val page = load(items)
            val have = items.map(keyOf).toSet()
            items = items + page.items.filter { keyOf(it) !in have }
            more = page.more
            loaded = true
        } catch (failure: Exception) {
            failed = true
            error = messageOf(failure, "Nem sikerült betölteni a listát.")
        } finally {
            loading = false
        }
    }
}

@Composable
private fun <T> PagedListView(list: PagedList<T>, empty: String, words: (T) -> RowText, open: (T) -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(list) { if (!list.loaded && !list.loading) list.next() }
    for (item in list.items) {
        val text = words(item)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .background(Palette.surface, RoundedCornerShape(8.dp))
                .clickable { open(item) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row {
                Text(text.title, color = Palette.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(text.outcome, color = Palette.muted, fontSize = 14.sp)
            }
            Text(text.detail, color = Palette.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    ErrorText(list.error)
    when {
        list.loading && !list.loaded -> Note("Betöltés…")
        list.loaded && list.items.isEmpty() -> Note(empty)
        list.more || list.failed -> SecondaryButton(if (list.loading) "Betöltés…" else if (list.failed) "Újra" else "Továbbiak", enabled = !list.loading) { scope.launch { list.next() } }
    }
}

/** Finished matches and past daily puzzles, newest first. Each tab loads when first shown. */
@Composable
fun HistoryScreen(app: AppModel, initialTab: HistoryTab) {
    val backend = app.backend ?: return
    var tab by remember { mutableStateOf(initialTab) }
    val (busy, run) = rememberRunner()
    val matches = remember { PagedList({ items: List<com.deathscoffer.szozsak.game.MatchHistoryItem> -> backend.matchHistory(items.lastOrNull()?.code) }, { it.code }) }
    val daily = remember { PagedList({ items: List<DailyHistoryItem> -> backend.dailyHistory(items.lastOrNull()?.puzzleNumber) }, { it.puzzleNumber }) }
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    Frame(app) {
        ScrollingColumn {
            Heading("Korábbi játékok")
            Tabs(HistoryTab.entries.map { it to it.label }, tab) { tab = it }
            ErrorText(busy.error)
            when (tab) {
                HistoryTab.MATCHES -> PagedListView(matches, "Még nem fejeztél be többjátékos játékot.", { matchRowText(it, today, zone) }) { item ->
                    run {
                        val view = backend.matchView(item.code)
                        if (view !is MatchView.Finished) throw ApiError(409, "MATCH_NOT_FINISHED", "A játék még tart.")
                        app.show(Screen.PastMatch(view))
                    }
                }
                HistoryTab.DAILY -> PagedListView(daily, "Még nem játszottál napi feladványt.", { dailyRowText(it, today) }) { app.show(Screen.PastDaily(it)) }
            }
        }
    }
}

/** A past daily puzzle, read only. */
@Composable
fun PastDailyScreen(app: AppModel, item: DailyHistoryItem) {
    Frame(app) {
        Heading("#${item.puzzleNumber} · ${formatDay(item.date, LocalDate.now())}")
        BoardGrid(dailyBoard(item), emptyList(), null, 0, Modifier.weight(1f).fillMaxWidth())
        Note(dailyCaption(item))
        Note("A megfejtés")
        WordRow(item.answer.letters)
        PrimaryButton("Vissza a listához", Modifier.padding(vertical = 12.dp)) { app.show(Screen.History(HistoryTab.DAILY)) }
    }
}

/** A finished match opened from the history: no polling, no fireworks, no reactions. */
@Composable
fun PastMatchScreen(app: AppModel, view: MatchView.Finished) {
    var focus by remember { mutableStateOf<String?>(null) }
    Frame(app) {
        Results(view, focus, { focus = it }, "Vissza a listához", { app.show(Screen.History(HistoryTab.MATCHES)) }, rematch = null)
    }
}

enum class BoardTab(val label: String) { DAILY("Napi"), MATCHES("Többjátékos") }

@Composable
private fun LeaderRow(text: LeaderText, you: Boolean, podium: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(if (you) Palette.raised else Palette.surface, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text.place, color = if (podium) Palette.yellow else Palette.muted, fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 36.dp))
        Column(Modifier.weight(1f)) {
            Text(if (you) "${text.name} (te)" else text.name, color = Palette.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text.detail, color = Palette.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(text.score, color = Palette.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(text.scoreLabel, color = Palette.muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun <E> StandingsView(load: suspend () -> Standings<E>, words: (E) -> LeaderText, place: (E) -> Int, you: (E) -> Boolean, empty: String, rule: String) {
    var standings by remember { mutableStateOf<Standings<E>?>(null) }
    var error by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = ""
        runCatching { load() }.onSuccess { standings = it }.onFailure { error = messageOf(it, "Nem sikerült betölteni a ranglistát.") }
    }
    val shown = standings
    when {
        error.isNotEmpty() -> {
            ErrorText(error)
            SecondaryButton("Újra") { attempt++ }
        }
        shown == null -> Note("Betöltés…")
        shown.entries.isEmpty() -> Note(empty)
        else -> {
            for (entry in shown.entries) LeaderRow(words(entry), you(entry), place(entry) <= 3)
            shown.you?.let {
                Note("…")
                LeaderRow(words(it), true, place(it) <= 3)
            }
            Note(rule)
        }
    }
}

/** Everyone's records in two tabs. */
@Composable
fun LeaderboardScreen(app: AppModel, initialTab: BoardTab) {
    val backend = app.backend ?: return
    var tab by remember { mutableStateOf(initialTab) }
    Frame(app) {
        ScrollingColumn {
            Heading("Ranglista")
            Tabs(BoardTab.entries.map { it to it.label }, tab) { tab = it }
            when (tab) {
                BoardTab.DAILY -> StandingsView(
                    backend::dailyLeaderboard, ::dailyLeaderText, { it.place }, { it.you },
                    "Még senki nem fejezett be napi feladványt.",
                    "Az áll előrébb, aki több napi feladványt fejtett meg. Egyenlő számnál az, aki átlagosan kevesebb tippből találta ki őket.",
                )
                BoardTab.MATCHES -> StandingsView(
                    backend::matchLeaderboard, ::matchLeaderText, { it.place }, { it.you },
                    "Még nincs befejezett többjátékos játék.",
                    "Győzelemnek az első hely számít, ha legalább ketten játszottak. Egyenlő számú győzelemnél az áll előrébb, aki kevesebb játékból szerezte őket.",
                )
            }
        }
    }
}

/** The account screen: who you are, your name, the ways in, signing out and deleting the account. */
@Composable
fun AccountScreen(app: AppModel, notice: String?) {
    val backend = app.backend ?: return
    var me by remember { mutableStateOf<Me?>(null) }
    var providers by remember { mutableStateOf<Map<Login, String?>>(emptyMap()) }
    var loadError by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        runCatching { backend.me() to app.providers() }
            .onSuccess { (account, clientIds) -> me = account; providers = clientIds }
            .onFailure { loadError = messageOf(it, "Nem sikerült betölteni a fiókot.") }
    }
    Frame(app) {
        ScrollingColumn {
            Heading("Fiók")
            notice?.let { Text(it, color = Palette.yellow, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 8.dp)) }
            ErrorText(loadError)
            val account = me
            if (account == null) {
                if (loadError.isEmpty()) Note("Betöltés…")
            } else {
                AccountBody(app, account, providers) { me = it }
            }
        }
    }
}

@Composable
private fun AccountBody(app: AppModel, me: Me, providers: Map<Login, String?>, onRenamed: (Me) -> Unit) {
    val backend = app.backend ?: return
    val status = if (me.guest) {
        "Vendégként játszol. Ha bejelentkezel vagy regisztrálsz, megmaradnak az eredményeid, és más eszközön is folytathatod."
    } else {
        "Bejelentkezve: " + me.logins.joinToString(", ") { if (it == Login.PASSWORD && me.username != null) "${it.label} (${me.username})" else it.label }
    }
    Text(status, color = Palette.text, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))

    var name by remember(me) { mutableStateOf(me.name) }
    val (renaming, rename) = rememberRunner()
    Field(name, { name = it.take(24) }, "A neved a játékban")
    PrimaryButton("Mentés", Modifier.padding(top = 6.dp), enabled = !renaming.running) { rename { onRenamed(backend.rename(name)) } }
    ErrorText(renaming.error)

    val missing = EXTERNAL_LOGINS.filter { providers[it] != null && it !in me.logins }
    if (missing.isNotEmpty()) {
        SubHeading(if (me.guest) "Bejelentkezés más fiókkal" else "Másik bejelentkezési mód hozzáadása")
        // Google signs in through Play services on the phone; the others through their page in the browser.
        val (google, signIn) = rememberRunner()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (login in missing) {
                SecondaryButton(login.label, Modifier.weight(1f), enabled = !google.running) {
                    val clientId = providers.getValue(login)!!
                    if (login == Login.GOOGLE) signIn { app.signInWithGoogle(clientId) } else app.startExternal(login, clientId)
                }
            }
        }
        ErrorText(google.error)
    }

    if (Login.PASSWORD !in me.logins) {
        SubHeading("Bejelentkezés felhasználónévvel")
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        val (loggingIn, logIn) = rememberRunner()
        Field(user, { user = it }, "Felhasználónév")
        Field(password, { password = it }, "Jelszó", password = true)
        PrimaryButton("Bejelentkezés", Modifier.padding(top = 6.dp), enabled = !loggingIn.running) { logIn { app.signedIn(com.deathscoffer.szozsak.data.Auth.logIn(user, password)) } }
        ErrorText(loggingIn.error)

        SubHeading(if (me.guest) "Új fiók" else "Felhasználónév és jelszó hozzáadása")
        Note(if (me.guest) "Az eddigi eredményeid megmaradnak." else "Így ezzel is be tudsz lépni, például a weboldalon.")
        var newUser by remember { mutableStateOf("") }
        var newPassword by remember { mutableStateOf("") }
        var again by remember { mutableStateOf("") }
        val (registering, register) = rememberRunner()
        Field(newUser, { newUser = it }, "Felhasználónév")
        Field(newPassword, { newPassword = it }, "Jelszó (legalább 8 karakter)", password = true)
        Field(again, { again = it }, "Jelszó újra", password = true)
        PrimaryButton(if (me.guest) "Regisztráció" else "Hozzáadás", Modifier.padding(top = 6.dp), enabled = !registering.running) {
            register {
                if (newPassword != again) throw ApiError(422, "PASSWORDS_DIFFER", "A két jelszó nem egyezik.")
                app.signedIn(com.deathscoffer.szozsak.data.Auth.register(newUser, newPassword, backend.session))
            }
        }
        ErrorText(registering.error)
    }

    if (!me.guest) SecondaryButton("Kijelentkezés", Modifier.padding(top = 16.dp)) { app.signOut() }

    var asking by remember { mutableStateOf(false) }
    val (deleting, delete) = rememberRunner()
    Spacer(Modifier.height(24.dp))
    if (!asking) {
        SecondaryButton("Fiók törlése", color = Palette.danger) { asking = true }
    } else {
        Note("A fiókod, a bejelentkezéseid és a napi játékaid véglegesen törlődnek. A többjátékos meccsekben „Törölt játékos” néven maradsz. Ez nem vonható vissza.")
        PrimaryButton("Igen, véglegesen törlöm", enabled = !deleting.running) {
            delete {
                backend.deleteAccount()
                app.signOut()
            }
        }
    }
    ErrorText(deleting.error)

    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Felhasználási feltételek", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.clickable { app.openPage("/api/legal/terms") })
        Text("Adatkezelési tájékoztató", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.clickable { app.openPage("/api/legal/privacy") })
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(text, color = Palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp))
}

/** Shown while the app starts, and when it cannot. */
@Composable
fun MessageScreen(app: AppModel, message: String, retry: (() -> Unit)?) {
    Frame(app, home = false) {
        Spacer(Modifier.height(48.dp))
        Text(message, color = if (retry == null) Palette.text else Palette.danger, textAlign = TextAlign.Center)
        retry?.let { PrimaryButton("Újra", Modifier.padding(top = 16.dp), onClick = it) }
    }
}
