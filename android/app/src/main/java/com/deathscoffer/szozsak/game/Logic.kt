package com.deathscoffer.szozsak.game

import java.text.NumberFormat
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** The decisions the screens make, kept free of Android so the unit tests can run them. */

const val STANDARD_ATTEMPTS = 6
const val STANDARD_LENGTH = 5
const val CODE_LENGTH = 5

/** The time limits the host can pick, in minutes, and the numbers of guesses. */
val TIME_LIMIT_MINUTES = listOf(1, 2, 3, 5, 10, 15, 20, 30)
val ATTEMPT_CHOICES = listOf(3, 4, 5, 6, 7, 8, 9, 10)

/** The emoji a player may send, in the order the server lists them. */
val REACTION_EMOJIS = listOf("👏", "😂", "😮", "😱", "🔥", "💀", "🤯", "😭")

private fun clock(totalSeconds: Long): String {
    val seconds = max(0, totalSeconds)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** A solve time such as 1:23. Partial seconds are dropped, the way a stopwatch reads. */
fun formatDuration(ms: Long): String = clock(ms / 1000)

/** Time left such as 9:41. Partial seconds round up, so the clock shows 0:00 only when time is up. */
fun formatCountdown(ms: Long): String = clock(ceil(ms / 1000.0).toLong())

/** A code as typed: no spaces, upper case, at most CODE_LENGTH characters. */
fun normalizeCode(input: String): String = input.filterNot { it.isWhitespace() }.uppercase().take(CODE_LENGTH)

/** "10 perc". The server only allows whole minutes. */
fun minutesLabel(seconds: Int): String = if (seconds % 60 == 0) "${seconds / 60} perc" else "$seconds mp"

/** The best mark each letter has earned so far: GREEN beats YELLOW beats GREY. */
fun keyMarks(attempts: List<Attempt>): Map<String, Mark> {
    val rank = mapOf(Mark.GREEN to 3, Mark.YELLOW to 2, Mark.GREY to 1)
    val best = mutableMapOf<String, Mark>()
    for (attempt in attempts) {
        attempt.letters.zip(attempt.marks).forEach { (letter, mark) ->
            val current = best[letter]
            if (current == null || rank.getValue(mark) > rank.getValue(current)) best[letter] = mark
        }
    }
    return best
}

/** One tile of a played row: a letter, or two equal multi-letter letters side by side shown as one "ssz" tile. */
sealed interface Cell {
    data class Single(val letter: String, val mark: Mark) : Cell
    data class Double(val letter: String, val first: Mark, val second: Mark) : Cell
}

fun playedCells(letters: List<String>, marks: List<Mark>): List<Cell> {
    val cells = mutableListOf<Cell>()
    var column = 0
    while (column < letters.size && column < marks.size) {
        val letter = letters[column]
        val nextMark = marks.getOrNull(column + 1)
        if (letter.length > 1 && letters.getOrNull(column + 1) == letter && nextMark != null) {
            cells += Cell.Double(letter, marks[column], nextMark)
            column += 2
        } else {
            cells += Cell.Single(letter, marks[column])
            column++
        }
    }
    return cells
}

/** The line under the daily board. */
fun statusText(board: Board): String = when (board.status) {
    GameStatus.IN_PROGRESS -> ""
    GameStatus.WON -> "Kitaláltad, ${board.attempts.size}/${board.maxAttempts} tippből!"
    GameStatus.LOST -> board.answer?.let { "A megfejtés: ${it.word.uppercase()}" } ?: "Nem találtad ki."
}

/** The headline of the stats window. */
fun resultsHeadline(board: Board): String = when (board.status) {
    GameStatus.WON -> "Kitaláltad ${board.attempts.size}/${board.maxAttempts} tippből!"
    GameStatus.LOST -> "A megfejtés: ${board.answer?.word?.uppercase().orEmpty()}"
    GameStatus.IN_PROGRESS -> "A mai játék még tart."
}

/** Words that dress up the board when you guess them. */
enum class Egg(val word: List<String>, val greeting: String, val decor: String) {
    MAGYAR(listOf("m", "a", "gy", "a", "r"), "Ria, ria, Hungária!", "🇭🇺"),
    GULYAS(listOf("g", "u", "ly", "á", "s"), "Jó étvágyat!", "🍲"),
    HAVAS(listOf("h", "a", "v", "a", "s"), "Esik a hó!", "❄️"),
}

/** The egg of the latest guess that has one, or null. */
fun eggOf(rows: List<List<String>>): Egg? = rows.asReversed().firstNotNullOfOrNull { row -> Egg.entries.firstOrNull { it.word == row } }

// Matches.

/**
 * Names the players of a list for focusing: the name itself, and "name#2", "name#3" for later players who
 * share it. A key stays the same when the list is reordered by the final ranking, unless namesakes swap.
 */
fun playerKeys(players: List<Player>): List<String> {
    val seen = mutableMapOf<String, Int>()
    return players.map { player ->
        val nth = (seen[player.name] ?: 0) + 1
        seen[player.name] = nth
        if (nth == 1) player.name else "${player.name}#$nth"
    }
}

data class RankingRow(val place: String, val name: String, val attempts: Int, val time: String, val you: Boolean, val solved: Boolean, val key: String?)

fun rankingRows(players: List<Player>): List<RankingRow> {
    val keys = playerKeys(players)
    return players.mapIndexed { index, player ->
        RankingRow(
            place = player.place?.let { "$it." } ?: "–",
            name = player.name,
            attempts = player.attempts,
            time = player.solvedInMs?.let(::formatDuration) ?: "–",
            you = player.you,
            solved = player.status == GameStatus.WON,
            key = if (player.letters == null) null else keys[index],
        )
    }
}

/** The line above the results table: your own result, or who won for someone who only watched. */
fun resultHeadline(players: List<Player>): String {
    val me = players.firstOrNull { it.you }
    if (me == null) {
        val winners = players.filter { it.place == 1 }.map { it.name }
        return when (winners.size) {
            0 -> "Senki sem találta ki a szót."
            1 -> "Nyertes: ${winners[0]}"
            else -> "Nyertesek: ${winners.joinToString(", ")}"
        }
    }
    return when (me.place) {
        1 -> "Nyertél!"
        null -> "Most nem sikerült kitalálnod."
        else -> "Megoldottad, ${me.place}. helyen végeztél."
    }
}

/** Whether the caller came first. Ties for first place count. */
fun isWinner(players: List<Player>): Boolean = players.any { it.you && it.place == 1 }

data class BoardShape(val wordLength: Int, val maxAttempts: Int)

/** The grid's size: from your own board, else from the answer and the rows played. */
fun boardShape(view: MatchView): BoardShape {
    view.you?.let { return BoardShape(it.wordLength, it.maxAttempts) }
    val widest = view.info.players.flatMap { player -> player.marks.map { it.size } }.maxOrNull() ?: 0
    return BoardShape(view.answer?.letters?.size ?: if (widest > 0) widest else STANDARD_LENGTH, view.info.maxAttempts)
}

/** Whether the viewer may see everyone's real boards: a spectator, a player whose game is over, and everyone at the end. */
fun seesAll(view: MatchView): Boolean = when (view) {
    is MatchView.Lobby -> false
    is MatchView.Finished -> true
    is MatchView.Playing -> view.you == null || view.you.status != GameStatus.IN_PROGRESS
}

/** A player's grid from their rows, or null while the viewer may not see letters. */
fun playerBoard(player: Player, shape: BoardShape, answer: Answer?): Board? {
    val letters = player.letters ?: return null
    val attempts = letters.mapIndexed { row, rowLetters -> Attempt(rowLetters, player.marks.getOrElse(row) { emptyList() }) }
    return Board(
        wordLength = shape.wordLength,
        maxAttempts = shape.maxAttempts,
        status = player.status,
        attemptsLeft = if (player.status == GameStatus.IN_PROGRESS) max(0, shape.maxAttempts - attempts.size) else 0,
        attempts = attempts,
        answer = answer,
    )
}

/** What the big board area of a match shows. */
sealed interface Shown {
    data object Own : Shown
    data object Ranking : Shown
    data class Other(val key: String, val player: Player, val board: Board) : Shown
    data object Empty : Shown
}

private fun focusedPlayer(view: MatchView, key: String): Shown.Other? {
    val player = view.info.players.getOrNull(playerKeys(view.info.players).indexOf(key)) ?: return null
    val board = playerBoard(player, boardShape(view), view.answer) ?: return null
    return Shown.Other(key, player, board)
}

/**
 * While you are still playing the big board is always your own. Once you see all, a focused player's board is
 * shown, and an unknown or unreadable focus (null is the overview) falls back to the default.
 */
fun shownBoard(view: MatchView, focus: String?): Shown {
    if (focus != null && seesAll(view)) focusedPlayer(view, focus)?.let { return it }
    return when (view) {
        is MatchView.Finished -> Shown.Ranking
        is MatchView.Lobby -> Shown.Empty
        is MatchView.Playing ->
            if (view.you != null) Shown.Own
            else playerKeys(view.info.players).firstNotNullOfOrNull { focusedPlayer(view, it) } ?: Shown.Empty
    }
}

fun boardTitle(player: Player): String = if (player.you) "A te táblád" else "${player.name} táblája"

fun boardCaption(player: Player): String = when (player.status) {
    GameStatus.WON -> "${if (player.you) "Megoldottad" else "Megoldotta"} ${player.attempts} tippből${player.solvedInMs?.let { " · ${formatDuration(it)}" }.orEmpty()}"
    GameStatus.LOST -> if (player.you) "Nem találtad ki" else "Nem találta ki"
    GameStatus.IN_PROGRESS -> if (player.attempts == 0) "Még nem tippelt" else "Még tippel · ${player.attempts} tipp"
}

/** The reactions not shown yet: ids only grow, so those above the largest id seen. The first view only marks what it holds as seen. */
fun freshReactions(reactions: List<Reaction>, lastSeen: Long?): Pair<List<Reaction>, Long> {
    val newest = reactions.maxOfOrNull { it.id }?.coerceAtLeast(lastSeen ?: 0) ?: (lastSeen ?: 0)
    if (lastSeen == null) return emptyList<Reaction>() to newest
    return reactions.filter { it.id > lastSeen } to newest
}

/** The view without what changes on every poll, so two views compare equal when the screen draws them alike. */
fun stageOf(view: MatchView): MatchView = when (view) {
    is MatchView.Lobby -> view.copy(info = view.info.copy(reactions = emptyList()))
    is MatchView.Playing -> view.copy(info = view.info.copy(reactions = emptyList()), remainingMs = 0)
    is MatchView.Finished -> view.copy(info = view.info.copy(reactions = emptyList()))
}

/** "Nézők: Dani, Réka (te)", or an empty string when nobody watches. */
fun spectatorsLine(spectators: List<Spectator>): String =
    if (spectators.isEmpty()) "" else "Nézők: " + spectators.joinToString(", ") { if (it.you) "${it.name} (te)" else it.name }

/** A match only moves forward, so a late response never takes the screen back. */
fun MatchView.order(): Int = when (this) {
    is MatchView.Lobby -> 0
    is MatchView.Playing -> 1
    is MatchView.Finished -> 2
}

// History and leaderboard words.

private val MONTHS = listOf("jan.", "febr.", "márc.", "ápr.", "máj.", "jún.", "júl.", "aug.", "szept.", "okt.", "nov.", "dec.")

private fun dayText(year: Int, month: Int, day: Int, today: LocalDate): String =
    "${if (year == today.year) "" else "$year. "}${MONTHS[month - 1]} $day."

/** A calendar day such as "dec. 2.", with the year in front when it is not this year. */
fun formatDay(date: String, today: LocalDate): String =
    runCatching { LocalDate.parse(date) }.map { dayText(it.year, it.monthValue, it.dayOfMonth, today) }.getOrDefault(date)

/** A moment in the viewer's own time, such as "dec. 3. 18:22". */
fun formatPlayedAt(iso: String, today: LocalDate, zone: ZoneId): String = runCatching {
    val moment = OffsetDateTime.parse(iso).atZoneSameInstant(zone)
    "${dayText(moment.year, moment.monthValue, moment.dayOfMonth, today)} ${moment.hour.toString().padStart(2, '0')}:${moment.minute.toString().padStart(2, '0')}"
}.getOrDefault(iso)

data class RowText(val title: String, val detail: String, val outcome: String)

fun matchRowText(item: MatchHistoryItem, today: LocalDate, zone: ZoneId): RowText = RowText(
    title = item.answer.word.uppercase(),
    detail = "${formatPlayedAt(item.playedAt, today, zone)} · ${item.players} játékos · ${item.attempts} tipp",
    outcome = if (item.solved && item.place != null) "${item.place}. hely" else "nem fejtetted meg",
)

fun dailyRowText(item: DailyHistoryItem, today: LocalDate): RowText = RowText(
    title = item.answer.word.uppercase(),
    detail = "#${item.puzzleNumber} · ${formatDay(item.date, today)} · ${item.attempts.size} tipp",
    outcome = when (item.status) {
        GameStatus.WON -> "kitaláltad"
        GameStatus.LOST -> "nem sikerült"
        GameStatus.IN_PROGRESS -> "félbehagyva"
    },
)

/** A past daily puzzle as a board. A day's board has the standard size. */
fun dailyBoard(item: DailyHistoryItem): Board {
    val maxAttempts = max(STANDARD_ATTEMPTS, item.attempts.size)
    return Board(
        wordLength = item.answer.letters.size,
        maxAttempts = maxAttempts,
        status = item.status,
        attemptsLeft = if (item.status == GameStatus.IN_PROGRESS) max(0, STANDARD_ATTEMPTS - item.attempts.size) else 0,
        attempts = item.attempts,
        answer = item.answer,
    )
}

fun dailyCaption(item: DailyHistoryItem): String = when (item.status) {
    GameStatus.WON -> "Kitaláltad ${item.attempts.size}/${max(STANDARD_ATTEMPTS, item.attempts.size)} tippből!"
    GameStatus.LOST -> "Nem sikerült kitalálnod."
    GameStatus.IN_PROGRESS -> "Ezt a napot nem fejezted be."
}

data class LeaderText(val place: String, val name: String, val detail: String, val score: String, val scoreLabel: String)

/** "3,4": guesses per win the Hungarian way. */
fun formatAverage(average: Double): String =
    NumberFormat.getNumberInstance(Locale.forLanguageTag("hu-HU")).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(average)

fun dailyLeaderText(entry: DailyEntry): LeaderText {
    val parts = mutableListOf("${entry.played} nap")
    entry.averageAttempts?.let { parts += "átl. ${formatAverage(it)} tipp" }
    if (entry.currentStreak > 0) parts += "🔥 ${entry.currentStreak}"
    return LeaderText("${entry.place}.", entry.name, parts.joinToString(" · "), entry.wins.toString(), "megfejtés")
}

fun matchLeaderText(entry: MatchEntry): LeaderText =
    LeaderText("${entry.place}.", entry.name, "${entry.played} játék", entry.wins.toString(), "győzelem")
