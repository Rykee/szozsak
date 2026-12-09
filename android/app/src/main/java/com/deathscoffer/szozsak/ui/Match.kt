package com.deathscoffer.szozsak.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deathscoffer.szozsak.data.Diagnostics
import com.deathscoffer.szozsak.data.ApiError
import com.deathscoffer.szozsak.data.Backend
import com.deathscoffer.szozsak.data.messageOf
import com.deathscoffer.szozsak.game.ATTEMPT_CHOICES
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.GameStatus
import com.deathscoffer.szozsak.game.MatchView
import com.deathscoffer.szozsak.game.Player
import com.deathscoffer.szozsak.game.REACTION_EMOJIS
import com.deathscoffer.szozsak.game.Reaction
import com.deathscoffer.szozsak.game.Shown
import com.deathscoffer.szozsak.game.TIME_LIMIT_MINUTES
import com.deathscoffer.szozsak.game.Tile
import com.deathscoffer.szozsak.game.boardCaption
import com.deathscoffer.szozsak.game.boardShape
import com.deathscoffer.szozsak.game.boardTitle
import com.deathscoffer.szozsak.game.formatCountdown
import com.deathscoffer.szozsak.game.freshReactions
import com.deathscoffer.szozsak.game.isWinner
import com.deathscoffer.szozsak.game.minutesLabel
import com.deathscoffer.szozsak.game.order
import com.deathscoffer.szozsak.game.playerKeys
import com.deathscoffer.szozsak.game.rankingRows
import com.deathscoffer.szozsak.game.resultHeadline
import com.deathscoffer.szozsak.game.seesAll
import com.deathscoffer.szozsak.game.shownBoard
import com.deathscoffer.szozsak.game.spectating
import com.deathscoffer.szozsak.game.spectatorsLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private const val POLL_MS = 2000L
/** Faster while the match is played, so the rows others are typing show as they type. */
private const val PLAYING_POLL_MS = 1000L
private const val LOW_TIME_MS = 60_000L
private const val AFTER_FINISH_MS = 900L
private const val DRAFT_GAP_MS = 150L
private const val REACTION_COOLDOWN_MS = 500L
private const val FLOAT_MS = 2200
private const val WAITING_NOTE = "Várakozás a többiekre…"
/** Errors after which the match screen has nothing left to show. */
private val GONE = setOf("MATCH_NOT_FOUND", "NOT_IN_MATCH", "KICKED")

/** The match screen's state: the view the server sent last, and what the player is doing with it. */
private class MatchModel(initial: MatchView, private val backend: Backend, private val app: AppModel, private val scope: CoroutineScope) {
    val code = initial.info.code
    var view by mutableStateOf(initial)
        private set
    private var receivedAt = SystemClock.elapsedRealtime()
    /** Whose board the big area shows, by player key; null is the screen's own default. */
    var focus by mutableStateOf<String?>(null)
    var lobbyError by mutableStateOf("")
    var lobbyNote by mutableStateOf("")
    var starting by mutableStateOf(false)
    var kickPending by mutableStateOf<String?>(null)
    var rematchBusy by mutableStateOf(false)
    var rematchError by mutableStateOf("")
    /** You asked to play again before the host did: join the follow-up as soon as it appears. */
    var rematchWaiting by mutableStateOf(false)
    /** Set when the match is gone for this player, with the reason. */
    var gone by mutableStateOf<String?>(null)
    var fireworks by mutableIntStateOf(0)
    var reactionHint by mutableStateOf("")
    /** Your own game is over and the others still play. */
    var waiting by mutableStateOf(initial.you?.status?.let { it != GameStatus.IN_PROGRESS } ?: false)
    val floats = mutableStateListOf<Reaction>()
    /** True from the guess that ends your game until its row has flipped, so the results never cut the reveal short. */
    private var finishing = false
    private var deferred: MatchView? = null
    private var lastReaction = freshReactions(initial.info.reactions, null).second
    private val drafts = MutableStateFlow<Pair<Int, List<String>>?>(null)

    init {
        // One draft on its way at a time: the newest waits, and a failed send is dropped because the next key sends again.
        scope.launch {
            drafts.filterNotNull().collect { (row, letters) ->
                runCatching { backend.sendDraft(code, row, letters) }
                delay(DRAFT_GAP_MS)
            }
        }
    }

    fun remainingMs(now: Long): Long? = (view as? MatchView.Playing)?.let { (it.remainingMs - (now - receivedAt)).coerceAtLeast(0) }

    fun sendDraft(row: Int, letters: List<String>) {
        drafts.value = row to letters
    }

    fun apply(next: MatchView) {
        val (fresh, newest) = freshReactions(next.info.reactions, lastReaction)
        lastReaction = newest
        floats.addAll(fresh)
        while (floats.size > 12) floats.removeAt(0)
        if (next.order() < view.order()) return
        if (next is MatchView.Finished && finishing) {
            deferred = next
            return
        }
        val previous = view
        view = next
        receivedAt = SystemClock.elapsedRealtime()
        if (next is MatchView.Finished && next.info.rematch != null && rematchWaiting && !rematchBusy) {
            rematchWaiting = false
            val followUp = next.info.rematch.code
            enter { backend.joinMatch(followUp) }
            return
        }
        if (next.order() != previous.order()) {
            focus = null
            if (next is MatchView.Finished && isWinner(next.info.players)) {
                fireworks++
                app.sound.win()
            }
        }
    }

    fun failed(error: Throwable): Boolean {
        if (error is ApiError && error.code in GONE) {
            gone = error.message
            return true
        }
        return false
    }

    suspend fun poll() {
        while (gone == null) {
            delay(if (view is MatchView.Playing) PLAYING_POLL_MS else POLL_MS)
            try {
                apply(backend.matchView(code))
            } catch (error: Exception) {
                // Anything but the match being gone is probably the network. The next poll tries again.
                if (failed(error)) return
                Diagnostics.unexpected(error)
            }
        }
    }

    /** Runs one of the host's lobby actions and shows the lobby it returns, or why it failed. */
    fun hostAction(request: suspend () -> MatchView) {
        lobbyError = ""
        scope.launch {
            try {
                apply(request())
            } catch (error: Exception) {
                if (!failed(error)) lobbyError = messageOf(error, "Nem sikerült. Próbáld újra.")
            }
        }
    }

    fun start() {
        starting = true
        lobbyError = ""
        scope.launch {
            try {
                apply(backend.startMatch(code))
            } catch (error: Exception) {
                lobbyError = messageOf(error, "Nem sikerült elindítani. Próbáld újra.")
            } finally {
                starting = false
            }
        }
    }

    /** Runs a request that ends in another match, and moves there. */
    fun enter(request: suspend () -> MatchView) {
        rematchBusy = true
        rematchError = ""
        scope.launch {
            try {
                app.show(Screen.Match(request()))
            } catch (error: Exception) {
                rematchBusy = false
                if (error is ApiError && error.code == "WAITING_FOR_HOST") rematchWaiting = true
                else rematchError = messageOf(error, "Nem sikerült. Próbáld újra.")
            }
        }
    }

    private var lastReactionSent = 0L

    fun react(emoji: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastReactionSent < REACTION_COOLDOWN_MS) return
        lastReactionSent = now
        scope.launch {
            try {
                apply(backend.react(code, emoji))
            } catch (error: Exception) {
                if (error is ApiError && error.code == "TOO_MANY_REACTIONS") {
                    reactionHint = error.message ?: ""
                    delay(1500)
                    reactionHint = ""
                } else if (!failed(error)) {
                    Diagnostics.unexpected(error)
                }
            }
        }
    }

    /** The services of your own board while the match is played. */
    fun playServices() = PlayServices(
        submit = { letters ->
            try {
                val after = backend.submitMatchAttempt(code, letters)
                val board = after.you ?: throw ApiError(409, "GAME_OVER", "A játék véget ért.")
                finishing = board.status != GameStatus.IN_PROGRESS
                apply(after)
                board
            } catch (error: ApiError) {
                // The board reloads on GAME_OVER and shows the message.
                if (error.code == "MATCH_OVER") throw ApiError(error.status, "GAME_OVER", error.message ?: "")
                throw error
            }
        },
        reload = {
            val fresh = backend.matchView(code)
            apply(fresh)
            fresh.you ?: throw ApiError(409, "GAME_OVER", "A játék véget ért.")
        },
        onFinish = {
            finishing = false
            waiting = true
            deferred?.let { results ->
                deferred = null
                scope.launch {
                    delay(AFTER_FINISH_MS)
                    apply(results)
                }
            }
        },
        onType = ::sendDraft,
    )
}

/**
 * A match: the lobby, then your board with the other players' progress, then the results. Polls the server until
 * the screen is left; leaving tells the server, so it can give up your lobby seat or hand the host on.
 */
@Composable
fun MatchScreen(app: AppModel, initial: MatchView) {
    val backend = app.backend ?: return
    val scope = rememberCoroutineScope()
    val model = remember { MatchModel(initial, backend, app, scope) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { model.poll() }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    DisposableEffect(Unit) { onDispose { app.leaveMatch(model.code) } }

    val view = model.view
    val left = model.remainingMs(now)
    Box(Modifier.fillMaxSize()) {
        Frame(
            app,
            clock = left?.let(::formatCountdown),
            clockLow = left != null && left <= LOW_TIME_MS,
            header = {
                HeaderButton(Icons.invite, "Meghívás") { app.invite(model.code) }
                SoundButton(app)
            },
        ) {
            val gone = model.gone
            when {
                gone != null -> {
                    Spacer(Modifier.height(32.dp))
                    ErrorText(gone)
                    PrimaryButton("Vissza a főoldalra", onClick = app::home)
                }
                view is MatchView.Lobby -> Lobby(model, view, app)
                view is MatchView.Playing -> key(view.order()) { Playing(model, view, app) }
                view is MatchView.Finished -> {
                    Results(
                        view,
                        model.focus,
                        { model.focus = it },
                        "Vissza a főoldalra",
                        app::home,
                        RematchUi(model.rematchBusy, model.rematchWaiting, model.rematchError, { model.enter { backend.rematch(model.code) } }, { code -> model.enter { backend.joinMatch(code) } }),
                        Modifier.weight(1f),
                    )
                    ReactionBar(model)
                }
            }
        }
        ReactionFloats(model.floats)
        Fireworks(model.fireworks)
    }
}

@Composable
private fun ColumnScope.Lobby(model: MatchModel, view: MatchView.Lobby, app: AppModel) {
    val info = view.info
    ScrollingColumn {
        Note("Mondd el a kódot a többieknek", Modifier.padding(top = 12.dp))
        Text(info.code, color = Palette.text, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp)
        if (info.youAreHost) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Picker("Időkorlát", TIME_LIMIT_MINUTES, Math.round(info.timeLimitSeconds / 60f), { "$it perc" }) { minutes ->
                    model.hostAction { app.backend!!.configureMatch(info.code, minutes * 60, info.maxAttempts) }
                }
                Picker("Tippek", ATTEMPT_CHOICES, info.maxAttempts, Int::toString) { attempts ->
                    model.hostAction { app.backend!!.configureMatch(info.code, info.timeLimitSeconds, attempts) }
                }
            }
        } else {
            Note("Időkorlát: ${minutesLabel(info.timeLimitSeconds)} · Tippek: ${info.maxAttempts}")
        }
        Note("Játékosok: ${info.players.size}/${info.maxPlayers}")
        for (player in info.players) LobbyPlayer(model, view, player, app)
        spectatorsLine(info.spectators).takeIf { it.isNotEmpty() }?.let { Note(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            SecondaryButton("Meghívás") { app.invite(info.code) }
            if (info.youAreHost) PrimaryButton(if (model.starting) "Indítás…" else "Indítás", enabled = !model.starting, onClick = model::start)
        }
        if (!info.youAreHost) Note("Várakozás a házigazdára…")
        if (model.lobbyNote.isNotEmpty()) Note(model.lobbyNote)
        ErrorText(model.lobbyError)
    }
}

@Composable
private fun Picker(label: String, choices: List<Int>, current: Int, text: (Int) -> String, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // A value outside the list, which only another client could have set, still shows as it is.
    val values = if (current in choices) choices else (choices + current).sorted()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Palette.muted, fontSize = 13.sp)
        Box {
            SecondaryButton(text(current)) { open = true }
            DropdownMenu(open, { open = false }, containerColor = Palette.surface) {
                for (value in values) {
                    DropdownMenuItem({ Text(text(value), color = Palette.text) }, {
                        open = false
                        if (value != current) onPick(value)
                    })
                }
            }
        }
    }
}

@Composable
private fun LobbyPlayer(model: MatchModel, view: MatchView.Lobby, player: Player, app: AppModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(if (player.you) Palette.raised else Palette.surface, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(player.name, color = Palette.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (player.host) Badge("házigazda", Palette.grey)
        if (player.you) Badge("te", Palette.green)
        if (view.info.youAreHost && !player.host) {
            if (model.kickPending == player.id) {
                TextButton({
                    model.kickPending = null
                    model.hostAction { app.backend!!.kickPlayer(view.info.code, player.id) }
                }) { Text("Kirúgod?", color = Palette.danger, fontWeight = FontWeight.Bold) }
                TextButton({ model.kickPending = null }) { Text("Mégse", color = Palette.muted) }
            } else {
                TextButton({ model.kickPending = player.id }) { Text("✕", color = Palette.muted) }
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, color = Palette.text, fontSize = 12.sp, modifier = Modifier.background(color, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
private fun ColumnScope.Playing(model: MatchModel, view: MatchView.Playing, app: AppModel) {
    val own = view.you
    val play = own?.let { rememberPlayState(it, model.playServices(), app.sound) }
    if (play != null) LaunchedEffect(model.waiting) { play.note = if (model.waiting) WAITING_NOTE else "" }

    val shown = shownBoard(view, model.focus)
    val shape = boardShape(view)
    Opponents(view.info.players, shape.wordLength, shape.maxAttempts, if (seesAll(view)) { key -> model.focus = key } else null, (shown as? Shown.Other)?.key)
    spectatorsLine(view.info.spectators).takeIf { it.isNotEmpty() }?.let { Note(it) }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            shown is Shown.Own && play != null -> PlayArea(play, app.zoom)
            shown is Shown.Other -> FocusedBoard(shown.player, shown.board, if (own != null) "↩ Saját táblám" to { model.focus = null } else null)
            else -> Unit
        }
    }
    if (view.spectating) Note("Nézőként figyeled a játékot")
    ReactionBar(model)
}

/** The other players' progress as small grids of marks. Once the viewer sees all, a card opens that player's board. */
@Composable
private fun Opponents(players: List<Player>, wordLength: Int, maxAttempts: Int, onFocus: ((String) -> Unit)?, focusedKey: String?) {
    val keys = playerKeys(players)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        players.forEachIndexed { index, player ->
            if (player.you) return@forEachIndexed
            val key = keys[index]
            val opens = onFocus != null && player.letters != null
            Column(
                Modifier
                    .background(if (key == focusedKey) Palette.raised else Palette.surface, RoundedCornerShape(8.dp))
                    .then(if (key == focusedKey) Modifier.border(2.dp, Palette.green, RoundedCornerShape(8.dp)) else Modifier)
                    .then(if (opens) Modifier.clickable { onFocus(key) } else Modifier)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val state = when (player.status) {
                    GameStatus.WON -> " ✓"
                    GameStatus.LOST -> " ✕"
                    GameStatus.IN_PROGRESS -> ""
                }
                Text(player.name + state, color = Palette.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 90.dp))
                MiniGrid(player, wordLength, maxAttempts)
            }
        }
    }
}

/** Another player's real board, read only, with the row they are typing. */
@Composable
private fun FocusedBoard(player: Player, board: Board, back: Pair<String, () -> Unit>?) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(boardTitle(player), color = Palette.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            back?.let { (label, onClick) -> TextButton(onClick) { Text(label, color = Palette.green) } }
        }
        BoardGrid(board, player.draft.orEmpty().map { Tile(it) }, null, 0, Modifier.weight(1f).fillMaxWidth())
        Note(boardCaption(player))
    }
}

/** Playing again with the same people. The host starts the follow-up; anyone else waits for it and joins. */
class RematchUi(val busy: Boolean, val waiting: Boolean, val error: String, val create: () -> Unit, val join: (String) -> Unit)

/**
 * The results of a finished match: the ranking with the answer, or one player's whole board when the viewer has
 * opened it. The way back is to the ranking from a board, and out of the results from the ranking.
 */
@Composable
fun ColumnScope.Results(view: MatchView.Finished, focus: String?, onFocus: (String?) -> Unit, leaveLabel: String, onLeave: () -> Unit, rematch: RematchUi?, modifier: Modifier = Modifier.weight(1f)) {
    val shown = shownBoard(view, focus)
    if (shown is Shown.Other) {
        Box(modifier.fillMaxWidth()) { FocusedBoard(shown.player, shown.board, "↩ Eredmények" to { onFocus(null) }) }
        return
    }
    Box(modifier.fillMaxWidth()) {
        ScrollingColumn {
            Text(
                resultHeadline(view.info.players),
                color = if (isWinner(view.info.players)) Palette.green else Palette.text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Note("A megfejtés")
            WordRow(view.answer.letters)
            Spacer(Modifier.height(12.dp))
            val rows = rankingRows(view.info.players)
            RankingLine("#", "Játékos", "Tipp", "Idő", header = true)
            for (row in rows) {
                Box(Modifier.then(if (row.key != null) Modifier.clickable { onFocus(row.key) } else Modifier)) {
                    RankingLine(row.place, row.name, row.attempts.toString(), row.time, you = row.you, solved = row.solved)
                }
            }
            if (rows.any { it.key != null }) Note("Koppints egy játékosra a táblája megtekintéséhez.")
            spectatorsLine(view.info.spectators).takeIf { it.isNotEmpty() }?.let { Note(it) }
            if (rematch != null) {
                val offer = view.info.rematch
                when {
                    offer == null && rematch.waiting -> Note("Várakozás a házigazdára…")
                    offer == null -> PrimaryButton(if (rematch.busy) "Új kör…" else "Új kör", Modifier.padding(top = 8.dp), enabled = !rematch.busy, onClick = rematch.create)
                    else -> {
                        Note("${offer.hostName} új kört indított")
                        PrimaryButton(if (rematch.busy) "Csatlakozás…" else "Csatlakozás", enabled = !rematch.busy) { rematch.join(offer.code) }
                    }
                }
                ErrorText(rematch.error)
            }
            SecondaryButton(leaveLabel, Modifier.padding(top = 8.dp), onClick = onLeave)
        }
    }
}

@Composable
private fun RankingLine(place: String, name: String, attempts: String, time: String, header: Boolean = false, you: Boolean = false, solved: Boolean = true) {
    val color = when {
        header -> Palette.muted
        !solved -> Palette.muted
        else -> Palette.text
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (you) Palette.raised else Color.Transparent, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(place, color = color, modifier = Modifier.width(36.dp), fontWeight = FontWeight.Bold)
        Text(name, color = color, modifier = Modifier.weight(1f), fontWeight = if (header) FontWeight.Normal else FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(attempts, color = color, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
        Text(time, color = color, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
    }
}

/** A row of the eight emoji. They rest briefly after a tap, as the server allows one each half second. */
@Composable
private fun ReactionBar(model: MatchModel) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (model.reactionHint.isNotEmpty()) Text(model.reactionHint, color = Palette.muted, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (emoji in REACTION_EMOJIS) {
                Text(emoji, fontSize = 22.sp, modifier = Modifier.clickable { model.react(emoji) }.padding(6.dp))
            }
        }
    }
}

/** Each reaction rises from the bottom with its sender's name and fades out. The layer never takes a tap. */
@Composable
private fun ReactionFloats(floats: List<Reaction>) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        for (reaction in floats) {
            key(reaction.id) {
                val rise = remember { Animatable(0f) }
                LaunchedEffect(Unit) { rise.animateTo(1f, tween(FLOAT_MS, easing = LinearEasing)) }
                if (rise.value < 1f) {
                    Column(
                        Modifier
                            .offset(x = width * ((8 + (reaction.id * 37 % 62)) / 100f), y = height * (0.85f - 0.6f * rise.value))
                            .graphicsLayer { alpha = 1f - rise.value },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(reaction.emoji, fontSize = 30.sp)
                        Text(reaction.name, color = Palette.text, fontSize = 11.sp, modifier = Modifier.background(Color(0x8C000000), RoundedCornerShape(10.dp)).padding(horizontal = 6.dp))
                    }
                }
            }
        }
    }
}
