package com.deathscoffer.szozsak.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import com.deathscoffer.szozsak.data.Store
import kotlin.math.max
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.Cell
import com.deathscoffer.szozsak.game.GameStatus
import com.deathscoffer.szozsak.game.Mark
import com.deathscoffer.szozsak.game.Player
import com.deathscoffer.szozsak.game.Row
import com.deathscoffer.szozsak.game.letterCount
import com.deathscoffer.szozsak.game.playedCells
import kotlinx.coroutines.delay

/** The website's colors (style.css). */
object Palette {
    val background = Color(0xFF181F1C)
    val surface = Color(0xFF222B27)
    val raised = Color(0xFF26302C)
    val text = Color(0xFFF1F1F3)
    val muted = Color(0xFF9A9CA6)
    val tileBorder = Color(0xFF34403B)
    val filledBorder = Color(0xFF66746E)
    val green = Color(0xFF3C9F6A)
    val yellow = Color(0xFFD6A23A)
    val grey = Color(0xFF4C5551)
    val danger = Color(0xFFD9534F)
}

fun markColor(mark: Mark): Color = when (mark) {
    Mark.GREEN -> Palette.green
    Mark.YELLOW -> Palette.yellow
    Mark.GREY -> Palette.grey
}

const val REVEAL_STEP_MS = 300
const val REVEAL_TILE_MS = 500

/** What one tile shows. */
private sealed interface TileFace {
    data object Empty : TileFace
    data class Typed(val text: String, val double: Boolean) : TileFace
    data class Played(val text: String, val double: Boolean, val first: Mark, val second: Mark) : TileFace
}

/**
 * One tile. A played tile in the row being revealed starts face down and flips over after `revealDelayMs`,
 * showing its color only from the flip's halfway point, like the website's CSS flip.
 */
@Composable
private fun Tile(face: TileFace, size: Dp, revealDelayMs: Int?, modifier: Modifier = Modifier) {
    val turn = remember { Animatable(if (revealDelayMs == null) 1f else 0f) }
    LaunchedEffect(revealDelayMs) {
        if (revealDelayMs != null) {
            turn.snapTo(0f)
            delay(revealDelayMs.toLong())
            turn.animateTo(1f, tween(REVEAL_TILE_MS))
        } else {
            turn.snapTo(1f)
        }
    }
    val shown = turn.value >= 0.5f
    val text = when (face) {
        TileFace.Empty -> ""
        is TileFace.Typed -> face.text
        is TileFace.Played -> face.text
    }
    val fill: Brush? = when {
        face is TileFace.Played && shown ->
            if (face.first == face.second) Brush.horizontalGradient(listOf(markColor(face.first), markColor(face.first)))
            else Brush.horizontalGradient(0.5f to markColor(face.first), 0.5f to markColor(face.second))
        else -> null
    }
    val border = when (face) {
        TileFace.Empty -> Palette.tileBorder
        is TileFace.Typed -> Palette.filledBorder
        is TileFace.Played -> if (shown) Color.Transparent else Palette.filledBorder
    }
    val double = (face as? TileFace.Typed)?.double == true || (face as? TileFace.Played)?.double == true
    val letters = text.length
    Box(
        modifier
            .size(size)
            .graphicsLayer { rotationX = if (turn.value < 0.5f) turn.value * 180f else (1f - turn.value) * 180f }
            .then(if (fill != null) Modifier.background(fill, RoundedCornerShape(4.dp)) else Modifier)
            .border(2.dp, border, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            color = Palette.text,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * when {
                letters >= 3 -> 0.30f
                letters == 2 -> 0.38f
                else -> 0.5f
            }).sp,
            maxLines = 1,
        )
        if (double) {
            Text("2", color = Palette.text, fontSize = (size.value * 0.2f).sp, modifier = Modifier.align(Alignment.TopEnd).padding(end = 3.dp))
        }
    }
}

private fun faceOf(cell: Cell): TileFace = when (cell) {
    is Cell.Single -> TileFace.Played(cell.letter, false, cell.mark, cell.mark)
    is Cell.Double -> TileFace.Played(cell.letter.first() + cell.letter, true, cell.first, cell.second)
}

/** A tile's width in columns: a doubled letter covers two. */
private fun columnsOf(cell: Cell): Int = if (cell is Cell.Double) 2 else 1

/** The player's chosen board size, as a multiple of the size that fits. Kept on the phone between games. */
class BoardZoom(private val store: Store) {
    var scale by mutableFloatStateOf(store.zoom)
        private set

    /** The largest scale the board has room for, which the board reports as it measures. */
    var max by mutableFloatStateOf(1f)

    /** Applies one step of a pinch, within the sizes the board can take. */
    fun pinch(change: Float) {
        scale = (scale.coerceIn(1f, max) * change).coerceIn(1f, max)
        store.zoom = scale
    }
}

/**
 * Catches a two-finger pinch anywhere in this area for the board's zoom. It sees each touch before the rows'
 * scrolling does, and once a second finger is down the gesture is a pinch and the scrolling gets none of it, so
 * a pinch never turns into a scroll. One finger is left alone, to scroll and to tap.
 */
fun Modifier.pinchToZoom(zoom: BoardZoom): Modifier = pointerInput(zoom) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                val change = event.calculateZoom()
                if (change != 1f) zoom.pinch(change)
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * The grid: played rows with their marks, then the row being typed, then empty rows. Tiles take the largest
 * size that fits the space given, so the board shrinks to stay above the phone's keyboard. With a `zoom` (see
 * pinchToZoom) the tiles grow up to the width of the screen; the rows then scroll, and the row being typed (or
 * the one flipping over) stays in the middle.
 */
@Composable
fun BoardGrid(board: Board, current: Row, revealRow: Int?, shake: Int, modifier: Modifier = Modifier, zoom: BoardZoom? = null) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val gap = 5.dp
        val columns = board.wordLength
        val rows = board.maxAttempts
        val widthFit = (maxWidth - gap * (columns - 1)) / columns
        val fit = min(widthFit, (maxHeight - gap * (rows - 1)) / rows).coerceIn(14.dp, 62.dp)
        val maxScale = max(1f, widthFit.coerceAtMost(110.dp) / fit)
        SideEffect { zoom?.max = maxScale }
        val scale = (zoom?.scale ?: 1f).coerceIn(1f, maxScale)
        val tile = fit * scale
        val viewport = maxHeight
        val scroll = rememberScrollState()
        val focusRow = revealRow ?: if (board.status == GameStatus.IN_PROGRESS) board.attempts.size else board.attempts.size - 1
        val screen = LocalDensity.current
        LaunchedEffect(focusRow, tile) {
            val rowTop = with(screen) { ((tile + gap) * focusRow.coerceAtLeast(0)).toPx() }
            val centered = rowTop - with(screen) { (viewport - tile).toPx() } / 2
            scroll.animateScrollTo(centered.toInt().coerceAtLeast(0))
        }
        val shakeOffset = remember { Animatable(0f) }
        LaunchedEffect(shake) {
            if (shake > 0) {
                for (offset in listOf(-8f, 8f, -6f, 6f, -3f, 3f, 0f)) shakeOffset.animateTo(offset, tween(45))
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .testTag("board"),
        ) {
        Column(Modifier.heightIn(min = viewport).align(Alignment.Center), verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)) {
            for (row in 0 until rows) {
                val attempt = board.attempts.getOrNull(row)
                val typing = row == board.attempts.size && board.status == GameStatus.IN_PROGRESS
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = if (typing) Modifier.graphicsLayer { translationX = shakeOffset.value * density } else Modifier,
                ) {
                    if (attempt != null) {
                        var column = 0
                        for (cell in playedCells(attempt.letters, attempt.marks)) {
                            val wide = columnsOf(cell)
                            val reveal = if (row == revealRow) column * REVEAL_STEP_MS else null
                            Tile(faceOf(cell), tile, reveal, Modifier.width(tile * wide + gap * (wide - 1)).aspectRatio(1f * wide))
                            column += wide
                        }
                    } else {
                        val typed = if (typing) current else emptyList()
                        for (tileOfRow in typed) {
                            val wide = if (tileOfRow.double) 2 else 1
                            val text = if (tileOfRow.double) tileOfRow.letter.first() + tileOfRow.letter else tileOfRow.letter
                            Tile(TileFace.Typed(text, tileOfRow.double), tile, null, Modifier.width(tile * wide + gap * (wide - 1)).aspectRatio(1f * wide))
                        }
                        repeat(columns - letterCount(typed)) { Tile(TileFace.Empty, tile, null) }
                    }
                }
            }
        }
        }
    }
}

/** A solved word on one row of green tiles, for showing the answer. */
@Composable
fun WordRow(letters: List<String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (letter in letters) Tile(TileFace.Played(letter, false, Mark.GREEN, Mark.GREEN), 40.dp, null)
    }
}

/** A player's progress as a small grid of marks; the row being typed shows as filled cells without letters. */
@Composable
fun MiniGrid(player: Player, wordLength: Int, maxAttempts: Int, cell: Dp = 9.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in 0 until maxAttempts) {
            val marks = player.marks.getOrNull(row)
            val typing = row == player.marks.size && player.status == GameStatus.IN_PROGRESS
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0 until wordLength) {
                    val mark = marks?.getOrNull(column)
                    val color = when {
                        mark != null -> markColor(mark)
                        typing && column < player.typed -> Palette.filledBorder
                        else -> Color.Transparent
                    }
                    Spacer(
                        Modifier
                            .size(cell)
                            .drawBehind { drawRect(color, size = Size(size.width, size.height)) }
                            .border(1.dp, if (mark == null) Palette.tileBorder else Color.Transparent),
                    )
                }
            }
        }
    }
}

/**
 * The letters guessed so far in their best color, as the website's keyboard showed them. The phone's keyboard
 * cannot be colored, so this small strip under the board keeps that help.
 */
@Composable
fun LetterMarks(marks: Map<String, Mark>, modifier: Modifier = Modifier) {
    val order = "a á b c cs d dz dzs e é f g gy h i í j k l ly m n ny o ó ö ő p q r s sz t ty u ú ü ű v w x y z zs".split(" ")
    val known = order.filter { it in marks }
    if (known.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (letter in known) {
            Box(
                Modifier.background(markColor(marks.getValue(letter)), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(letter.uppercase(), color = Palette.text, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
