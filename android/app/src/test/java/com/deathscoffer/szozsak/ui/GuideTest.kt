package com.deathscoffer.szozsak.ui

import com.deathscoffer.szozsak.game.Attempt
import com.deathscoffer.szozsak.game.Mark.GREEN
import com.deathscoffer.szozsak.game.Mark.GREY
import com.deathscoffer.szozsak.game.Mark.YELLOW
import com.deathscoffer.szozsak.game.Tile
import com.deathscoffer.szozsak.game.letterCount
import com.deathscoffer.szozsak.game.lettersOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the website's guide.test.ts, so both guides play alike. */
class GuideTest {
    @Test
    fun typesARowOneKeyAtATimeWithSpaceJoiningSAndZ() {
        val frames = demoFrames(listOf(DemoRow("asz tal")))
        val rows = frames.map { lettersOf(it.current).joinToString("·") }
        assertTrue(rows.containsAll(listOf("a·s·z", "a·sz", "a·sz·t·a·l")))
        assertEquals("Szóköz", frames.first { it.key != null }.key)
    }

    @Test
    fun joinsAPairByItselfWhenALetterMoreThanFitsIsTyped() {
        val frames = demoFrames(listOf(DemoRow("asz tal"), DemoRow("asztal")))
        val last = frames.last()
        assertEquals("a·sz·t·a·l", lettersOf(last.current).joinToString("·"))
        assertEquals("Magától összeolvad", last.key)
        assertEquals(1, last.board.maxAttempts)
        assertEquals(2, frames.count { it.current.size == 1 })
    }

    @Test
    fun joinsTwoEqualLettersIntoOneDoubledTile() {
        val last = demoFrames(listOf(DemoRow("visz sz  a"))).last()
        assertEquals(listOf(Tile("v"), Tile("i"), Tile("sz", double = true), Tile("a")), last.current)
    }

    @Test
    fun playsAMarkedRowAndFlipsItOverBeforeTypingTheNext() {
        val frames = demoFrames(
            listOf(
                DemoRow("kapor", listOf(YELLOW, GREY, GREY, GREEN, GREEN)),
                DemoRow("cukor", listOf(GREEN, GREEN, GREEN, GREEN, GREEN)),
            ),
        )
        val reveal = frames.first { it.revealRow == 0 }
        assertEquals(listOf(Attempt(listOf("k", "a", "p", "o", "r"), listOf(YELLOW, GREY, GREY, GREEN, GREEN))), reveal.board.attempts)
        assertEquals(emptyList<Tile>(), reveal.current)
        assertEquals(2, frames.last().board.attempts.size)
    }

    @Test
    fun onlyShowsRowsThatFillTheBoardWithAMarkForEveryLetter() {
        for (row in GUIDE.flatMap { it.demo.orEmpty() }) {
            val last = demoFrames(listOf(row)).last()
            val letters = last.board.attempts.firstOrNull()?.letters ?: lettersOf(last.current)
            assertEquals(row.keys, 5, letters.size)
            row.marks?.let { assertEquals(row.keys, 5, it.size) } ?: assertEquals(row.keys, 5, letterCount(last.current))
        }
    }
}
