package com.deathscoffer.szozsak.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.deathscoffer.szozsak.data.Diagnostics
import com.deathscoffer.szozsak.data.ApiError
import com.deathscoffer.szozsak.data.Sound
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.Egg
import com.deathscoffer.szozsak.game.GameStatus
import com.deathscoffer.szozsak.game.Key
import com.deathscoffer.szozsak.game.Row
import com.deathscoffer.szozsak.game.backspace
import com.deathscoffer.szozsak.game.collapseLast
import com.deathscoffer.szozsak.game.eggOf
import com.deathscoffer.szozsak.game.keyMarks
import com.deathscoffer.szozsak.game.letterCount
import com.deathscoffer.szozsak.game.lettersOf
import com.deathscoffer.szozsak.game.statusText
import com.deathscoffer.szozsak.game.typeLetter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the board needs from its screen. An ApiError with code GAME_OVER or ATTEMPT_CONFLICT from submit makes
 * the board reload and show the error's message.
 */
class PlayServices(
    val submit: suspend (List<String>) -> Board,
    val reload: suspend () -> Board,
    /** Called once the row that ended the game has finished flipping. */
    val onFinish: (Board) -> Unit,
    /** Called with the row being typed whenever it changes. `row` counts the attempts played before it. */
    val onType: (row: Int, letters: List<String>) -> Unit = { _, _ -> },
)

private const val TOAST_MS = 1800L
/** Room for three rows of guessed letters, every Hungarian letter at most, kept from the first guess on. */
private val LETTER_STRIP_HEIGHT = 56.dp

/** The interactive board's state: the row being typed, what is on its way to the server, and the row flipping over. */
class PlayState(initial: Board, private val services: PlayServices, private val sound: Sound, private val scope: CoroutineScope) {
    var game by mutableStateOf(initial)
        private set
    var row by mutableStateOf<Row>(emptyList())
        private set
    /** Counts refusals, so each one shakes the row anew. */
    var shake by mutableIntStateOf(0)
        private set
    var revealRow by mutableStateOf<Int?>(null)
        private set
    /** The letter strip and the egg show a row only once its tiles have flipped. */
    var coloredAttempts by mutableIntStateOf(initial.attempts.size)
        private set
    var toast by mutableStateOf<String?>(null)
        private set
    /** Replaces the line under the board while it is not empty. */
    var note by mutableStateOf("")
    private var busy = false
    private var toastJob: Job? = null
    private var shownEgg: Egg? = eggOf(initial.attempts.map { it.letters })

    val status: String get() = if (revealRow != null) "" else note.ifEmpty { statusText(game) }
    val egg: Egg? get() = eggOf(game.attempts.take(coloredAttempts).map { it.letters })
    val marks get() = keyMarks(game.attempts.take(coloredAttempts))
    val playing: Boolean get() = game.status == GameStatus.IN_PROGRESS

    fun say(message: String) {
        toast = message
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(TOAST_MS)
            toast = null
        }
    }

    private fun refuse(message: String? = null) {
        message?.let(::say)
        sound.refuse()
        shake++
    }

    private fun show(next: Board, revealed: Int?) {
        game = next
        row = emptyList()
        revealRow = revealed
        if (revealed == null) {
            coloredAttempts = next.attempts.size
            return
        }
        next.attempts.getOrNull(revealed)?.let { sound.reveal(it.marks, REVEAL_STEP_MS / 1000.0, REVEAL_TILE_MS / 2000.0) }
        scope.launch {
            delay((REVEAL_STEP_MS * (next.wordLength - 1) + REVEAL_TILE_MS).toLong())
            revealRow = null
            coloredAttempts = game.attempts.size
            greetEgg()
            if (game.status != GameStatus.IN_PROGRESS) services.onFinish(game)
        }
    }

    /** An egg that appears after a guess says hello. */
    private fun greetEgg() {
        val next = egg
        if (next != null && next != shownEgg) say(next.greeting)
        shownEgg = next
    }

    private suspend fun submit() {
        if (letterCount(row) < game.wordLength) {
            refuse("Túl rövid.")
            return
        }
        busy = true
        try {
            val next = services.submit(lettersOf(row))
            show(next, next.attempts.size - 1)
        } catch (error: ApiError) {
            when {
                error.code == "NOT_IN_WORD_LIST" || error.code == "INVALID_WORD" -> refuse(error.message)
                error.code == "GAME_OVER" || error.code == "ATTEMPT_CONFLICT" -> {
                    say(error.message ?: "")
                    runCatching { services.reload() }.onSuccess { show(it, null) }
                }
                error.status == 0 -> refuse("Nem sikerült elküldeni. Próbáld újra.")
                error.status == 401 -> refuse("Lejárt a bejelentkezés. Indítsd újra a játékot.")
                else -> {
                    Diagnostics.unexpected(error)
                    refuse("Hiba történt. Próbáld újra.")
                }
            }
        } catch (error: Exception) {
            Diagnostics.unexpected(error)
            refuse("Hiba történt. Próbáld újra.")
        } finally {
            busy = false
        }
    }

    fun act(key: Key) {
        if (busy || revealRow != null || game.status != GameStatus.IN_PROGRESS) return
        when (key) {
            is Key.Letter -> {
                val next = typeLetter(row, key.letter, game.wordLength)
                if (next == null) {
                    refuse()
                    return
                }
                row = next
                sound.key()
            }
            Key.Collapse -> {
                row = collapseLast(row)
                sound.key()
            }
            Key.Backspace -> {
                row = backspace(row)
                sound.backspace()
            }
            Key.Enter -> {
                scope.launch { submit() }
                return
            }
        }
        services.onType(game.attempts.size, lettersOf(row))
    }
}

@Composable
fun rememberPlayState(initial: Board, services: PlayServices, sound: Sound): PlayState {
    val scope = rememberCoroutineScope()
    return remember { PlayState(initial, services, sound, scope) }
}

/**
 * The board played with the phone's own keyboard. The keyboard opens with the board and again on a tap on it;
 * space joins the last two letters (s + z gives sz, sz + sz gives ssz), and the keyboard's send key sends.
 */
@Composable
fun PlayArea(state: PlayState, zoom: BoardZoom, modifier: Modifier = Modifier) {
    var input by remember { mutableStateOf<GuessInputView?>(null) }
    LaunchedEffect(input) {
        // The window must have focus before the keyboard agrees to open.
        delay(250)
        input?.showKeyboard()
    }
    // Closed through the window, which outlives the input: once the input is gone it can no longer close it.
    val window = LocalView.current
    val closeKeyboard = { window.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(window.windowToken, 0) }
    LaunchedEffect(state.playing) { if (!state.playing) closeKeyboard() }
    DisposableEffect(Unit) { onDispose { closeKeyboard() } }

    // The pinch is caught over the whole play area, the slots around the board included, not just the tiles.
    Column(modifier.fillMaxSize().pinchToZoom(zoom), horizontalAlignment = Alignment.CenterHorizontally) {
        // The slot above the board holds the egg's garland and the messages over it, so neither moves the board.
        Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.Center) {
            state.egg?.let { egg -> Text(List(7) { egg.decor }.joinToString("  "), fontSize = 16.sp) }
            state.toast?.let { Toast(it) }
        }
        BoardGrid(
            state.game,
            state.row,
            state.revealRow,
            state.shake,
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.playing) { input?.showKeyboard() },
            zoom,
        )
        Text(state.status, color = Palette.text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Box(Modifier.fillMaxWidth().height(LETTER_STRIP_HEIGHT).padding(horizontal = 12.dp, vertical = 4.dp).clipToBounds()) {
            LetterMarks(state.marks)
        }
        if (state.playing) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Szóköz: két betű összevonása (s + z = sz)", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                SmallButton("Beküld") { state.act(Key.Enter) }
            }
        }
        // Only a game in progress has the input, so nothing reopens the keyboard once the game is over: not
        // a tap on the board, and not Android giving the keyboard back when a dialog closes.
        if (state.playing) {
            AndroidView(
                factory = { context -> GuessInputView(context).also { input = it } },
                update = { it.onKey = state::act },
                modifier = Modifier.size(1.dp),
            )
        }
    }
}
