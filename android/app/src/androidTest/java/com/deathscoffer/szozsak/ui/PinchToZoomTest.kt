package com.deathscoffer.szozsak.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deathscoffer.szozsak.data.Store
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.GameStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pinch over the play area: it zooms however the fingers land, and one finger never does. */
@RunWith(AndroidJUnit4::class)
class PinchToZoomTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var zoom: BoardZoom

    private val board = Board(wordLength = 5, maxAttempts = 6, status = GameStatus.IN_PROGRESS, attemptsLeft = 6, attempts = emptyList(), answer = null)

    @Before
    fun showBoard() {
        val store = Store(InstrumentationRegistry.getInstrumentation().targetContext)
        store.zoom = 1f
        zoom = BoardZoom(store)
        // A short area, like a match's board above the keyboard, so a bigger board has to scroll.
        compose.setContent {
            Column(Modifier.width(360.dp).height(320.dp).pinchToZoom(zoom).testTag("area")) {
                Spacer(Modifier.fillMaxWidth().height(40.dp).testTag("above"))
                BoardGrid(board, emptyList(), null, 0, Modifier.weight(1f).fillMaxWidth(), zoom)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun pinchingOutMakesTheBoardBiggerAndPinchingInSmaller() {
        compose.onNodeWithTag("board").performTouchInput {
            pinch(center - Offset(30f, 0f), center - Offset(240f, 0f), center + Offset(30f, 0f), center + Offset(240f, 0f))
        }
        compose.waitForIdle()
        val bigger = zoom.scale
        assertTrue("a pinch out zooms in, scale $bigger", bigger > 1.3f)

        compose.onNodeWithTag("board").performTouchInput {
            pinch(center - Offset(240f, 0f), center - Offset(20f, 0f), center + Offset(240f, 0f), center + Offset(20f, 0f))
        }
        compose.waitForIdle()
        assertTrue("a pinch in zooms out, scale ${zoom.scale}", zoom.scale < bigger)
    }

    @Test
    fun aPinchBesideTheGridCountsToo() {
        compose.onNodeWithTag("above").performTouchInput {
            pinch(center - Offset(30f, 0f), center - Offset(240f, 0f), center + Offset(30f, 0f), center + Offset(240f, 0f))
        }
        compose.waitForIdle()
        assertTrue("scale ${zoom.scale}", zoom.scale > 1.3f)
    }

    @Test
    fun aPinchWhoseFirstFingerHasStartedScrollingStillZooms() {
        compose.onNodeWithTag("board").performTouchInput {
            down(0, center)
            // The first finger moves past the touch slop, so the rows start scrolling before the second finger lands.
            repeat(5) { moveBy(0, Offset(0f, -12f)) }
            down(1, center + Offset(40f, 0f))
            repeat(10) {
                updatePointerBy(0, Offset(-20f, 0f))
                updatePointerBy(1, Offset(20f, 0f))
                move()
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
        assertTrue("scale ${zoom.scale}", zoom.scale > 1.3f)
    }

    @Test
    fun oneFingerScrollsWithoutZooming() {
        compose.onNodeWithTag("board").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(1f, zoom.scale)
    }
}
