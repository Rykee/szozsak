package com.deathscoffer.szozsak.game

import org.json.JSONArray
import org.json.JSONObject

/**
 * What the backend sends, as types, and the parsers that turn its untrusted JSON into them. Every parser
 * throws InvalidResponse on a mismatch, so the screens only ever see well-formed values.
 */
enum class Mark { GREEN, YELLOW, GREY }

enum class GameStatus { IN_PROGRESS, WON, LOST }

data class Attempt(val letters: List<String>, val marks: List<Mark>)

data class Answer(val word: String, val letters: List<String>)

/** One player's board: what both the daily game and a match return for the caller. */
data class Board(
    val wordLength: Int,
    val maxAttempts: Int,
    val status: GameStatus,
    val attemptsLeft: Int,
    val attempts: List<Attempt>,
    val answer: Answer?,
)

/** The daily game from GET /api/puzzle/today and POST /api/puzzle/today/attempts. */
data class GameView(val puzzleNumber: Int, val board: Board)

data class Stats(val played: Int, val wins: Int, val winRate: Int, val currentStreak: Int, val longestStreak: Int)

/** A way into an account. PASSWORD is a username and password of ours. */
enum class Login(val label: String) {
    DISCORD("Discord"),
    GOOGLE("Google"),
    FACEBOOK("Facebook"),
    PASSWORD("Felhasználónév és jelszó"),
}

val EXTERNAL_LOGINS = listOf(Login.DISCORD, Login.GOOGLE, Login.FACEBOOK)

/** The signed-in account. A guest has no login, so losing this device's session loses it. */
data class Me(val id: String, val name: String, val guest: Boolean, val logins: List<Login>, val username: String?)

/** A player in a match, as the viewer sees them: marks always, letters when the viewer sees all. */
data class Player(
    val id: String,
    val name: String,
    val you: Boolean,
    val host: Boolean,
    val status: GameStatus,
    val marks: List<List<Mark>>,
    /** Null while the viewer is still playing and it is not their own row. */
    val letters: List<List<String>>?,
    val attempts: Int,
    val solvedInMs: Long?,
    /** Set only when the match is finished, and only for players who solved it. Ties share a place. */
    val place: Int?,
    /** How many letters of their next row the player has typed but not sent. */
    val typed: Int,
    /** Those letters, or null until the viewer sees all. */
    val draft: List<String>?,
)

data class Spectator(val name: String, val you: Boolean)

/** One emoji somebody sent. Ids only grow. */
data class Reaction(val id: Long, val name: String, val emoji: String)

data class Rematch(val code: String, val hostName: String)

/** What every match state shares. Players are in join order, or ranking order once finished. */
data class MatchInfo(
    val code: String,
    val youAreHost: Boolean,
    val maxPlayers: Int,
    val timeLimitSeconds: Int,
    val maxAttempts: Int,
    val players: List<Player>,
    val spectators: List<Spectator>,
    val reactions: List<Reaction>,
    val rematch: Rematch?,
)

/**
 * The match state from every /api/matches endpoint. `you` is the viewer's own board, null for a spectator
 * (and in the lobby, where nobody has one yet). `answer` is set once the viewer may see everything.
 */
sealed interface MatchView {
    val info: MatchInfo
    val you: Board?
    val answer: Answer?

    data class Lobby(override val info: MatchInfo) : MatchView {
        override val you: Board? get() = null
        override val answer: Answer? get() = null
    }

    data class Playing(override val info: MatchInfo, val remainingMs: Long, override val you: Board?, override val answer: Answer?) : MatchView

    data class Finished(override val info: MatchInfo, override val you: Board?, override val answer: Answer) : MatchView
}

val MatchView.spectating: Boolean get() = this !is MatchView.Lobby && you == null

/** One page of a history list. `more` says whether there is a page after it. */
data class Page<T>(val items: List<T>, val more: Boolean)

data class MatchHistoryItem(
    val code: String,
    val playedAt: String,
    val answer: Answer,
    val place: Int?,
    val attempts: Int,
    val solved: Boolean,
    val players: Int,
)

data class DailyHistoryItem(val puzzleNumber: Int, val date: String, val status: GameStatus, val attempts: List<Attempt>, val answer: Answer)

data class DailyEntry(
    val place: Int,
    val name: String,
    val you: Boolean,
    val wins: Int,
    val played: Int,
    val averageAttempts: Double?,
    val currentStreak: Int,
)

data class MatchEntry(val place: Int, val name: String, val you: Boolean, val wins: Int, val played: Int)

/** The top places, and your own row when it is below them. */
data class Standings<E>(val entries: List<E>, val you: E?)

class InvalidResponse(message: String) : Exception(message)

/** Strict readers over org.json, which would otherwise coerce "3" into 3 and a missing key into a default. */
private fun JSONObject.field(key: String): Any {
    if (!has(key)) throw InvalidResponse("missing $key")
    return get(key)
}

private fun JSONObject.nullable(key: String): Any? = field(key).takeUnless { it == JSONObject.NULL }

private fun asLong(value: Any?, name: String): Long = when (value) {
    is Int -> value.toLong()
    is Long -> value
    is Number -> value.toDouble().let { if (it % 1.0 == 0.0) it.toLong() else throw InvalidResponse("$name is not an integer") }
    else -> throw InvalidResponse("$name is not an integer")
}

private fun JSONObject.int(key: String): Int = asLong(field(key), key).toInt()
private fun JSONObject.long(key: String): Long = asLong(field(key), key)
private fun JSONObject.intOrNull(key: String): Int? = nullable(key)?.let { asLong(it, key).toInt() }
private fun JSONObject.text(key: String): String = field(key) as? String ?: throw InvalidResponse("$key is not a string")
private fun JSONObject.textOrNull(key: String): String? = nullable(key)?.let { it as? String ?: throw InvalidResponse("$key is not a string") }
private fun JSONObject.bool(key: String): Boolean = field(key) as? Boolean ?: throw InvalidResponse("$key is not a boolean")
private fun JSONObject.array(key: String): JSONArray = field(key) as? JSONArray ?: throw InvalidResponse("$key is not a list")
private fun JSONObject.obj(key: String): JSONObject = field(key) as? JSONObject ?: throw InvalidResponse("$key is not an object")

private fun <T> JSONArray.map(transform: (Any) -> T): List<T> = (0 until length()).map { transform(get(it)) }
private fun asObject(value: Any?, name: String): JSONObject = value as? JSONObject ?: throw InvalidResponse("$name is not an object")
private fun asStrings(value: Any?, name: String): List<String> =
    (value as? JSONArray ?: throw InvalidResponse("$name is not a list")).map { it as? String ?: throw InvalidResponse("$name is not a list of strings") }

private inline fun <reified E : Enum<E>> oneOf(value: Any?, name: String): E =
    enumValues<E>().firstOrNull { it.name == value } ?: throw InvalidResponse("$name is not one of ${enumValues<E>().joinToString()}")

/** Parses a body that must be a JSON object. */
fun parseObject(body: String): JSONObject = try {
    JSONObject(body)
} catch (error: org.json.JSONException) {
    throw InvalidResponse("not a JSON object")
}

fun parseAttempt(value: Any?): Attempt {
    val json = asObject(value, "attempt")
    val letters = asStrings(json.field("letters"), "letters")
    val marks = json.array("marks").map { oneOf<Mark>(it, "mark") }
    if (marks.size != letters.size) throw InvalidResponse("marks and letters differ in length")
    return Attempt(letters, marks)
}

fun parseAnswer(value: Any?): Answer {
    val json = asObject(value, "answer")
    return Answer(json.text("word"), asStrings(json.field("letters"), "answer.letters"))
}

fun parseBoard(value: Any?): Board {
    val json = asObject(value, "board")
    return Board(
        wordLength = json.int("wordLength"),
        maxAttempts = json.int("maxAttempts"),
        status = oneOf(json.field("status"), "status"),
        attemptsLeft = json.int("attemptsLeft"),
        attempts = json.array("attempts").map(::parseAttempt),
        answer = json.nullable("answer")?.let(::parseAnswer),
    )
}

fun parseGameView(json: JSONObject): GameView = GameView(json.int("puzzleNumber"), parseBoard(json))

fun parseStats(json: JSONObject): Stats = Stats(
    played = json.int("played"),
    wins = json.int("wins"),
    winRate = json.int("winRate"),
    currentStreak = json.int("currentStreak"),
    longestStreak = json.int("longestStreak"),
)

fun parseMe(json: JSONObject): Me = Me(
    id = json.text("id"),
    name = json.text("name"),
    guest = json.bool("guest"),
    logins = json.array("logins").map { oneOf<Login>(it, "login") },
    username = json.textOrNull("username"),
)

/** The public client id of each provider login set up on the server. */
fun parseProviders(json: JSONObject): Map<Login, String?> =
    mapOf(Login.DISCORD to json.textOrNull("discord"), Login.GOOGLE to json.textOrNull("google"), Login.FACEBOOK to json.textOrNull("facebook"))

fun parseSession(json: JSONObject): String = json.text("session")

private fun parsePlayer(value: Any?): Player {
    val json = asObject(value, "player")
    val marks = json.array("marks").map { row -> (row as? JSONArray ?: throw InvalidResponse("marks row is not a list")).map { oneOf<Mark>(it, "mark") } }
    val letters = json.nullable("letters")?.let { rows -> (rows as? JSONArray ?: throw InvalidResponse("letters is not a list")).map { asStrings(it, "letters") } }
    if (letters != null && letters.withIndex().any { (index, row) -> row.size != marks.getOrNull(index)?.size }) {
        throw InvalidResponse("letters and marks differ in shape")
    }
    val typed = json.int("typed")
    val draft = json.nullable("draft")?.let { asStrings(it, "draft") }
    if (draft != null && draft.size != typed) throw InvalidResponse("draft and typed differ")
    return Player(
        id = json.text("id"),
        name = json.text("name"),
        you = json.bool("you"),
        host = json.bool("host"),
        status = oneOf(json.field("status"), "status"),
        marks = marks,
        letters = letters,
        attempts = json.int("attempts"),
        solvedInMs = json.nullable("solvedInMs")?.let { asLong(it, "solvedInMs") },
        place = json.intOrNull("place"),
        typed = typed,
        draft = draft,
    )
}

private enum class MatchStatus { LOBBY, PLAYING, FINISHED }
private enum class Role { PLAYER, SPECTATOR }

fun parseMatchView(json: JSONObject): MatchView {
    val info = MatchInfo(
        code = json.text("code"),
        youAreHost = json.bool("youAreHost"),
        maxPlayers = json.int("maxPlayers"),
        timeLimitSeconds = json.int("timeLimitSeconds"),
        maxAttempts = json.int("maxAttempts"),
        players = json.array("players").map(::parsePlayer),
        spectators = json.array("spectators").map { asObject(it, "spectator").let { s -> Spectator(s.text("name"), s.bool("you")) } },
        reactions = json.array("reactions").map { asObject(it, "reaction").let { r -> Reaction(r.long("id"), r.text("name"), r.text("emoji")) } },
        rematch = json.nullable("rematch")?.let { asObject(it, "rematch") }?.let { Rematch(it.text("code"), it.text("hostName")) },
    )
    val role = oneOf<Role>(json.field("role"), "role")
    val answer = json.nullable("answer")?.let(::parseAnswer)
    val you = json.nullable("you")
    if (role == Role.SPECTATOR && you != null) throw InvalidResponse("a spectator has no board")
    // A lobby's players have no board yet, so the board is read only once the match has started.
    fun board(): Board? = if (role == Role.PLAYER) parseBoard(you) else null
    return when (oneOf<MatchStatus>(json.field("status"), "status")) {
        MatchStatus.LOBBY -> {
            if (role != Role.PLAYER) throw InvalidResponse("a lobby has no spectators")
            MatchView.Lobby(info)
        }
        MatchStatus.PLAYING -> MatchView.Playing(info, json.long("remainingMs"), board(), answer)
        MatchStatus.FINISHED -> {
            if (answer == null) throw InvalidResponse("a finished match has no answer")
            val board = board()
            if (board != null && board.answer == null) throw InvalidResponse("a finished match has no answer")
            MatchView.Finished(info, board, answer)
        }
    }
}

private fun <T> parsePage(json: JSONObject, item: (Any?) -> T): Page<T> = Page(json.array("items").map(item), json.bool("more"))

fun parseMatchHistory(json: JSONObject): Page<MatchHistoryItem> = parsePage(json) {
    val item = asObject(it, "history item")
    MatchHistoryItem(
        code = item.text("code"),
        playedAt = item.text("playedAt"),
        answer = parseAnswer(item.field("answer")),
        place = item.intOrNull("place"),
        attempts = item.int("attempts"),
        solved = item.bool("solved"),
        players = item.int("players"),
    )
}

fun parseDailyHistory(json: JSONObject): Page<DailyHistoryItem> = parsePage(json) {
    val item = asObject(it, "history item")
    DailyHistoryItem(
        puzzleNumber = item.int("puzzleNumber"),
        date = item.text("date"),
        status = oneOf(item.field("status"), "status"),
        attempts = item.array("attempts").map(::parseAttempt),
        answer = parseAnswer(item.field("answer")),
    )
}

private fun <E> parseStandings(json: JSONObject, entry: (JSONObject) -> E): Standings<E> =
    Standings(json.array("entries").map { entry(asObject(it, "leaderboard entry")) }, json.nullable("you")?.let { entry(asObject(it, "leaderboard entry")) })

fun parseDailyStandings(json: JSONObject): Standings<DailyEntry> = parseStandings(json) {
    DailyEntry(
        place = it.int("place"),
        name = it.text("name"),
        you = it.bool("you"),
        wins = it.int("wins"),
        played = it.int("played"),
        averageAttempts = it.nullable("averageAttempts")?.let { average -> (average as? Number ?: throw InvalidResponse("averageAttempts is not a number")).toDouble() },
        currentStreak = it.int("currentStreak"),
    )
}

fun parseMatchStandings(json: JSONObject): Standings<MatchEntry> = parseStandings(json) {
    MatchEntry(place = it.int("place"), name = it.text("name"), you = it.bool("you"), wins = it.int("wins"), played = it.int("played"))
}
