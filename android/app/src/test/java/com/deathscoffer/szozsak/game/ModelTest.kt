package com.deathscoffer.szozsak.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parsers against the bodies the backend sends, taken from its own API tests. */
class ModelTest {
    /** MatchApiTest.aNewMatchIsALobbyWithTheCallerAsHost, verbatim. */
    private val lobby = """
        {"code": "ABCDE", "status": "LOBBY", "role": "PLAYER", "youAreHost": true, "maxPlayers": 3,
         "timeLimitSeconds": 600, "maxAttempts": 6, "remainingMs": null, "you": null,
         "players": [{"id": "1", "name": "Player 1", "you": true, "host": true, "status": "IN_PROGRESS", "marks": [],
                      "letters": [], "attempts": 0, "solvedInMs": null, "place": null,
           "typed": 0, "draft": null}],
         "spectators": [], "answer": null, "reactions": [], "rematch": null}
    """

    private fun playing(role: String, you: String) = """
        {"code": "ABCDE", "status": "PLAYING", "role": "$role", "youAreHost": false, "maxPlayers": 3,
         "timeLimitSeconds": 600, "maxAttempts": 6, "remainingMs": 570000, "you": $you,
         "players": [{"id": "1", "name": "Anna", "you": false, "host": true, "status": "IN_PROGRESS", "marks": [["GREY","GREEN","GREY","GREY","YELLOW"]],
                      "letters": null, "attempts": 1, "solvedInMs": null, "place": null, "typed": 2, "draft": null}],
         "spectators": [{"name": "Dani", "you": false}], "answer": null,
         "reactions": [{"id": 7, "name": "Anna", "emoji": "🔥"}], "rematch": null}
    """

    private val board = """
        {"wordLength": 5, "maxAttempts": 6, "status": "IN_PROGRESS", "attemptsLeft": 5,
         "attempts": [{"letters": ["sz","e","r","d","a"], "marks": ["GREEN","GREY","GREY","GREY","GREEN"]}], "answer": null}
    """

    @Test fun readsALobby() {
        val view = parseMatchView(parseObject(lobby))
        assertTrue(view is MatchView.Lobby)
        assertEquals("ABCDE", view.info.code)
        assertEquals(1, view.info.players.size)
        assertNull(view.you)
    }

    @Test fun readsAPlayersRunningMatch() {
        val view = parseMatchView(parseObject(playing("PLAYER", board))) as MatchView.Playing
        assertEquals(570_000L, view.remainingMs)
        assertEquals(listOf("sz", "e", "r", "d", "a"), view.you?.attempts?.single()?.letters)
        assertEquals(2, view.info.players.single().typed)
        assertEquals("🔥", view.info.reactions.single().emoji)
        assertEquals(false, view.spectating)
    }

    @Test fun aSpectatorHasNoBoard() {
        val view = parseMatchView(parseObject(playing("SPECTATOR", "null")))
        assertTrue(view.spectating)
        assertThrows(InvalidResponse::class.java) { parseMatchView(parseObject(playing("SPECTATOR", board))) }
    }

    @Test fun aPlayerWithoutABoardIsRefused() {
        assertThrows(InvalidResponse::class.java) { parseMatchView(parseObject(playing("PLAYER", "null"))) }
    }

    @Test fun refusesAStringWhereANumberBelongs() {
        assertThrows(InvalidResponse::class.java) { parseBoard(parseObject(board.replace("\"wordLength\": 5", "\"wordLength\": \"5\""))) }
    }

    @Test fun reactionsAboveTheLastSeenAreFresh() {
        val reactions = listOf(Reaction(3, "a", "👏"), Reaction(5, "b", "😂"))
        assertEquals(emptyList<Reaction>() to 5L, freshReactions(reactions, null))
        assertEquals(listOf(Reaction(5, "b", "😂")) to 5L, freshReactions(reactions, 3))
    }

    @Test fun twoEqualDigraphsShareATile() {
        val cells = playedCells(listOf("a", "sz", "sz", "o", "ny"), listOf(Mark.GREEN, Mark.YELLOW, Mark.GREEN, Mark.GREY, Mark.GREY))
        assertEquals(Cell.Double("sz", Mark.YELLOW, Mark.GREEN), cells[1])
        assertEquals(4, cells.size)
    }
}
