package com.deathscoffer.szozsak.ui

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deathscoffer.szozsak.game.Attempt
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.GameStatus
import com.deathscoffer.szozsak.game.Mark
import com.deathscoffer.szozsak.game.Mark.GREEN
import com.deathscoffer.szozsak.game.Mark.GREY
import com.deathscoffer.szozsak.game.Mark.YELLOW
import com.deathscoffer.szozsak.game.collapseLast
import com.deathscoffer.szozsak.game.lettersOf
import com.deathscoffer.szozsak.game.typeLetter
import kotlinx.coroutines.delay
import com.deathscoffer.szozsak.game.Row as TileRow

/** One row of a demo: the keys typed, a space for the space bar, and the marks it gets when played, if it is. */
data class DemoRow(val keys: String, val marks: List<Mark>? = null)

/** A line of the guide, with a colored tile before it when it explains a mark. */
data class GuideLine(val text: String, val mark: Mark? = null)

data class GuideSection(val title: String, val lines: List<GuideLine>, val demo: List<DemoRow>? = null)

/** The same sections, lines and demos as the website's guide.ts. */
val GUIDE = listOf(
    GuideSection(
        "Találd ki a napi szót",
        listOf(
            GuideLine("Minden nap mindenki ugyanazt az ötbetűs szót kapja, és hat tippje van rá."),
            GuideLine("Minden tipp egy létező szó. Éjfélkor jön az új feladvány."),
        ),
    ),
    GuideSection(
        "Mit jelentenek a színek?",
        listOf(
            GuideLine("Zöld: a betű jó helyen van.", GREEN),
            GuideLine("Sárga: a betű benne van a szóban, de máshol.", YELLOW),
            GuideLine("Szürke: a betű nincs benne a szóban.", GREY),
            GuideLine("Itt a megfejtés CUKOR. A K benne van, csak máshol, az O és az R a helyén van."),
        ),
        listOf(
            DemoRow("kapor", listOf(YELLOW, GREY, GREY, GREEN, GREEN)),
            DemoRow("cukor", listOf(GREEN, GREEN, GREEN, GREEN, GREEN)),
        ),
    ),
    GuideSection(
        "Magyar betűk",
        listOf(
            GuideLine("A cs, dz, dzs, gy, ly, ny, sz, ty és zs egy betűnek számít, és egy mezőbe kerül."),
            GuideLine("Gépeld be a két betűt, majd nyomj szóközt: az s és a z összeolvad, és sz lesz belőle."),
            GuideLine("Ha elfelejted a szóközt, az sem baj: ha több betűt írsz, mint amennyi elfér, a játék magától összevonja őket."),
        ),
        listOf(DemoRow("asz tal"), DemoRow("asztal")),
    ),
    GuideSection(
        "Dupla betűk",
        listOf(
            GuideLine("Két egyforma betű, például sz és sz, egy széles mezőbe kerül: ssz. Ez két betűnek számít."),
            GuideLine("Írd be mindkettőt, és nyomj még egy szóközt."),
        ),
        listOf(DemoRow("visz sz  a")),
    ),
    GuideSection(
        "Többjátékos játék",
        listOf(
            GuideLine("Indíts egy új játékot, és küldd el a kódját a többieknek, vagy csatlakozz valaki más kódjával."),
            GuideLine("A házigazda beállítja az időkorlátot és a tippek számát, aztán indul a játék."),
            GuideLine("Mindenki ugyanazt a szót kapja. Az nyer, aki a legkevesebb tippből kitalálja, egyenlő tippszámnál a gyorsabb."),
        ),
    ),
)

private const val WORD_LENGTH = 5
private const val KEY_MS = 320L
private const val SPACE_MS = 700L
private const val AFTER_REVEAL_MS = 900L
private const val HOLD_MS = 1400L
private const val END_MS = 2200L

/** One picture of a demo: the board, the row being typed, the row flipping over, and the key just pressed. */
data class DemoFrame(val board: Board, val current: TileRow, val revealRow: Int?, val key: String?, val ms: Long)

/**
 * Plays a demo's keys through the game's own typing rules, one frame per key and one for each played row. A row
 * without marks is typed and then cleared, so the next one is typed again on the same line.
 */
fun demoFrames(demo: List<DemoRow>): List<DemoFrame> {
    val frames = mutableListOf<DemoFrame>()
    val attempts = mutableListOf<Attempt>()
    val rows = maxOf(1, demo.count { it.marks != null })
    fun board() = Board(WORD_LENGTH, rows, GameStatus.IN_PROGRESS, rows - attempts.size, attempts.toList(), null)
    fun holdLast(ms: Long) {
        frames.lastOrNull()?.let { frames[frames.lastIndex] = it.copy(ms = maxOf(it.ms, ms)) }
    }
    for (row in demo) {
        var current: TileRow = emptyList()
        for (key in row.keys) {
            val before = current
            current = if (key == ' ') collapseLast(current) else typeLetter(current, key.toString(), WORD_LENGTH) ?: current
            val label = when {
                key == ' ' -> "Szóköz"
                current.size > before.size -> null
                else -> "Magától összeolvad"
            }
            frames += DemoFrame(board(), current, null, label, if (label == null) KEY_MS else SPACE_MS)
        }
        if (row.marks != null) {
            attempts += Attempt(lettersOf(current), row.marks)
            val flip = (WORD_LENGTH - 1) * REVEAL_STEP_MS + REVEAL_TILE_MS
            frames += DemoFrame(board(), emptyList(), attempts.lastIndex, null, flip + AFTER_REVEAL_MS)
        } else {
            holdLast(HOLD_MS)
        }
    }
    holdLast(END_MS)
    return frames
}

/** A demo that loops while it is on screen. With animations turned off it shows only its last picture. */
@Composable
private fun Demo(rows: List<DemoRow>) {
    val frames = remember(rows) { demoFrames(rows) }
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var frame by remember { mutableStateOf(frames.last().copy(revealRow = null)) }
    LaunchedEffect(frames) {
        if (still) return@LaunchedEffect
        while (true) {
            for (next in frames) {
                frame = next
                delay(next.ms)
            }
        }
    }
    val gap = 5.dp
    val tile = 40.dp
    val lines = frame.board.maxAttempts
    // One gap more than the rows need: a doubled tile stands a little taller than the others.
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
        BoardGrid(frame.board, frame.current, frame.revealRow, 0, Modifier.width(tile * WORD_LENGTH + gap * (WORD_LENGTH - 1)).height(tile * lines + gap * lines))
        Text(
            frame.key ?: "",
            color = Palette.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(top = 6.dp)
                .alpha(if (frame.key == null) 0f else 1f)
                .background(Palette.tileBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }
}

/** The how-to-play screen. */
@Composable
fun GuideScreen(app: AppModel) {
    Frame(app) {
        ScrollingColumn {
            Heading("Hogyan játssz?")
            GUIDE.forEachIndexed { index, section ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Palette.tileBorder)
                Column(Modifier.fillMaxWidth()) {
                    Text(section.title, color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                    for (line in section.lines) {
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            line.mark?.let { Box(Modifier.size(16.dp).background(markColor(it), RoundedCornerShape(3.dp))) }
                            Text(line.text, color = Palette.muted, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                    }
                    section.demo?.let { Demo(it) }
                }
            }
        }
    }
}
