package com.deathscoffer.szozsak.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The same cases as the website's input.test.ts, so both clients type alike. */
class InputTest {
    /** Plays keys into an empty row: letters, "SPACE" for the space bar, "BACK" for backspace. */
    private fun play(vararg keys: String): Row? {
        var row: Row? = emptyList()
        for (key in keys) {
            val current = row ?: return null
            row = when (key) {
                "SPACE" -> collapseLast(current)
                "BACK" -> backspace(current)
                else -> typeLetter(current, key, 5)
            }
        }
        return row
    }

    private fun show(row: Row?): List<String>? = row?.map { if (it.double) it.letter.first() + it.letter else it.letter }

    private fun typed(word: String): Array<String> = word.map { it.toString() }.toTypedArray()

    @Test fun keepsKeysAsSeparateTilesWhileThereIsRoom() = assertEquals(listOf("s", "z"), show(play(*typed("sz"))))

    @Test fun mergesTheLeftmostPairWhenAKeyWouldOverflow() =
        assertEquals(listOf("sz", "á", "r", "n", "y"), show(play(*typed("szárny"))))

    @Test fun doesNotDoubleOnOverflow() = assertEquals(listOf("a", "s", "sz", "o", "ny"), show(play(*typed("asszony"))))

    @Test fun mergesTheLastTileWithTheKeyWhenNothingElseCanMerge() =
        assertEquals(listOf("t", "o", "r", "o", "ny"), show(play(*typed("torony"))))

    @Test fun refusesAKeyWhenNothingCanMerge() = assertNull(play(*typed("tornak")))

    @Test fun spaceLooksOnlyAtTheLastTwoTiles() = assertEquals(listOf("s", "sz"), show(play("s", "s", "z", "SPACE")))

    @Test fun spaceBuildsDzsInTwoPresses() {
        assertEquals(listOf("d", "zs"), show(play("d", "z", "s", "SPACE")))
        assertEquals(listOf("dzs"), show(play("d", "z", "s", "SPACE", "SPACE")))
    }

    @Test fun spaceDoublesTwoEqualMultiLetterTiles() {
        val row = play("a", "s", "z", "SPACE", "s", "z", "SPACE")!!
        assertEquals(listOf("a", "sz", "sz"), show(row))
        val doubled = collapseLast(row)
        assertEquals(listOf("a", "ssz"), show(doubled))
        assertEquals(listOf("a", "sz", "sz"), lettersOf(doubled))
        assertEquals(3, letterCount(doubled))
    }

    @Test fun spaceLeavesARowAloneWhenTheLastTwoTilesAreNotOneLetter() {
        assertEquals(listOf("t", "o"), show(play("t", "o", "SPACE")))
        assertEquals(listOf("t"), show(play("t", "SPACE")))
    }

    @Test fun readsHungarianLetters() {
        assertEquals("ő", letterFromKey("Ő"))
        assertEquals("ő", letterFromKey("õ"))
        assertNull(letterFromKey("\n"))
        assertNull(letterFromKey("ä"))
    }

    @Test fun backspaceRemovesTheLastTileAndOneLetterOfADoubledTile() {
        assertEquals(listOf("a"), show(play("a", "s", "z", "SPACE", "BACK")))
        assertEquals(listOf("sz"), show(play("s", "z", "SPACE", "s", "z", "SPACE", "SPACE", "BACK")))
    }

    @Test fun aDoubledTileCountsAsTwoLetters() {
        val row = play("s", "z", "SPACE", "s", "z", "SPACE", "SPACE", "o", "n", "y", "SPACE")!!
        assertEquals(listOf("ssz", "o", "ny"), show(row))
        assertNotNull(typeLetter(row, "a", 5))
        assertEquals(4, letterCount(row))
    }

    @Test fun composingTextBecomesTheKeysThatChangedIt() {
        assertEquals(listOf(Key.Letter("z")), composingKeys("s", "sz"))
        assertEquals(listOf(Key.Backspace, Key.Backspace, Key.Letter("o")), composingKeys("asz", "ao"))
        assertEquals(emptyList<Key>(), composingKeys("sz", "sz"))
    }

    @Test fun keyboardTextBecomesKeys() {
        assertEquals(
            listOf(Key.Letter("s"), Key.Letter("z"), Key.Collapse, Key.Letter("ő"), Key.Enter),
            keysOf("sZ Õ\n!"),
        )
    }
}
