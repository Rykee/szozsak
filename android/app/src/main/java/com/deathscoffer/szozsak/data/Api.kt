package com.deathscoffer.szozsak.data

import com.deathscoffer.szozsak.game.DailyEntry
import com.deathscoffer.szozsak.game.DailyHistoryItem
import com.deathscoffer.szozsak.game.GameView
import com.deathscoffer.szozsak.game.Login
import com.deathscoffer.szozsak.game.MatchEntry
import com.deathscoffer.szozsak.game.MatchHistoryItem
import com.deathscoffer.szozsak.game.MatchView
import com.deathscoffer.szozsak.game.Me
import com.deathscoffer.szozsak.game.Page
import com.deathscoffer.szozsak.game.Standings
import com.deathscoffer.szozsak.game.Stats
import com.deathscoffer.szozsak.game.parseDailyHistory
import com.deathscoffer.szozsak.game.parseDailyStandings
import com.deathscoffer.szozsak.game.parseGameView
import com.deathscoffer.szozsak.game.parseMatchHistory
import com.deathscoffer.szozsak.game.parseMatchStandings
import com.deathscoffer.szozsak.game.parseMatchView
import com.deathscoffer.szozsak.game.parseMe
import com.deathscoffer.szozsak.game.parseObject
import com.deathscoffer.szozsak.game.parseProviders
import com.deathscoffer.szozsak.game.parseSession
import com.deathscoffer.szozsak.game.parseStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The site the app talks to. Its /api is the same backend the website uses. */
const val ORIGIN = "https://szozsak.deaths-coffer.com"

/** An error response from the backend, with its code such as GAME_OVER, or a failure to reach it (status 0). */
class ApiError(val status: Int, val code: String, message: String) : Exception(message)

/** What to tell the player about a failed request. An error the player should not have met is also reported. */
fun messageOf(error: Throwable, fallback: String): String {
    Diagnostics.unexpected(error)
    return (error as? ApiError)?.message ?: fallback
}

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** One HTTP request to the backend. Throws ApiError for an error response, and for no response at all. */
private suspend fun request(method: String, path: String, session: String?, body: JSONObject?): String = withContext(Dispatchers.IO) {
    val connection = URL(ORIGIN + path).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        if (session != null) connection.setRequestProperty("Authorization", "Bearer $session")
        // Android sends a write without a body as a form, which the backend refuses, so every write says JSON.
        if (method != "GET") connection.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val status = connection.responseCode
        val text = (if (status < 400) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status >= 400) {
            val json = runCatching { JSONObject(text) }.getOrNull()
            Diagnostics.warn("$method ${path.substringBefore('?')} answered $status ${json?.optString("code").orEmpty()}")
            throw ApiError(status, json?.optString("code")?.ifEmpty { null } ?: "HTTP_$status", json?.optString("message")?.ifEmpty { null } ?: "Hiba történt ($status).")
        }
        text
    } catch (error: IOException) {
        Diagnostics.warn("$method ${path.substringBefore('?')} failed: $error")
        throw ApiError(0, "NETWORK", "Nem sikerült elérni a szervert. Ellenőrizd az internetkapcsolatot.")
    } finally {
        connection.disconnect()
    }
}

/** Sends one of Diagnostics' error reports; a session ties it to the player. */
internal suspend fun sendClientError(body: JSONObject, session: String?) {
    request("POST", "/api/client-errors", session, body)
}

/** The sign-in calls, which need no session; one that carries a session adds the login to that account. */
object Auth {
    suspend fun providers(): Map<Login, String?> = parseProviders(parseObject(request("GET", "/api/auth/providers", null, null)))

    suspend fun guest(): String = parseSession(parseObject(request("POST", "/api/auth/guest", null, JSONObject())))

    suspend fun external(provider: Login, code: String, redirectUri: String, session: String?): String =
        parseSession(parseObject(request("POST", "/api/auth/${provider.name.lowercase()}", session, JSONObject().put("code", code).put("redirectUri", redirectUri))))

    /** Signs in with an ID token from Google Play services: the same Google account as the website's Google login. */
    suspend fun googleIdToken(idToken: String, session: String?): String =
        parseSession(parseObject(request("POST", "/api/auth/google/id-token", session, JSONObject().put("idToken", idToken))))

    suspend fun register(username: String, password: String, session: String?): String =
        parseSession(parseObject(request("POST", "/api/auth/register", session, JSONObject().put("username", username).put("password", password))))

    suspend fun logIn(username: String, password: String): String =
        parseSession(parseObject(request("POST", "/api/auth/login", null, JSONObject().put("username", username).put("password", password))))

    suspend fun logOut(session: String) {
        request("POST", "/api/auth/logout", session, JSONObject())
    }
}

/**
 * Everything the screens ask of the server for one session. `onSignedOut` runs when the server no longer knows
 * the session, for example after the account was deleted on another device.
 */
class Backend(val session: String, private val onSignedOut: () -> Unit) {
    private suspend fun call(method: String, path: String, body: JSONObject? = null): String = try {
        request(method, path, session, body)
    } catch (error: ApiError) {
        if (error.status == 401) onSignedOut()
        throw error
    }

    private suspend fun json(method: String, path: String, body: JSONObject? = null): JSONObject = parseObject(call(method, path, body))

    private fun match(code: String, rest: String = "") = "/api/matches/${encode(code)}$rest"

    private fun letters(letters: List<String>) = JSONArray(letters)

    suspend fun today(): GameView = parseGameView(json("GET", "/api/puzzle/today"))

    suspend fun submitAttempt(puzzleNumber: Int, letters: List<String>): GameView =
        parseGameView(json("POST", "/api/puzzle/today/attempts", JSONObject().put("puzzleNumber", puzzleNumber).put("letters", letters(letters))))

    suspend fun stats(): Stats = parseStats(json("GET", "/api/stats"))

    suspend fun createMatch(): MatchView = parseMatchView(json("POST", "/api/matches"))

    /** Joining a match you are already in returns it. Joining one that has started makes you a spectator. */
    suspend fun joinMatch(code: String): MatchView = parseMatchView(json("POST", match(code, "/players")))

    /** The unfinished match this player's app closed in, so that it opens there again, or null for none. */
    suspend fun currentMatch(): MatchView? = call("GET", "/api/matches/current").ifEmpty { null }?.let { parseMatchView(parseObject(it)) }

    suspend fun startMatch(code: String): MatchView = parseMatchView(json("POST", match(code, "/start")))

    suspend fun matchView(code: String): MatchView = parseMatchView(json("GET", match(code)))

    suspend fun submitMatchAttempt(code: String, letters: List<String>): MatchView =
        parseMatchView(json("POST", match(code, "/attempts"), JSONObject().put("letters", letters(letters))))

    /** Shows the others the row you are typing. `row` counts your attempts so far. */
    suspend fun sendDraft(code: String, row: Int, letters: List<String>) {
        call("PUT", match(code, "/draft"), JSONObject().put("row", row).put("letters", letters(letters)))
    }

    suspend fun react(code: String, emoji: String): MatchView = parseMatchView(json("POST", match(code, "/reactions"), JSONObject().put("emoji", emoji)))

    /** Starts the follow-up of a finished match as its host, or joins the one the host started. */
    suspend fun rematch(code: String): MatchView = parseMatchView(json("POST", match(code, "/rematch")))

    suspend fun configureMatch(code: String, timeLimitSeconds: Int, maxAttempts: Int): MatchView =
        parseMatchView(json("PUT", match(code, "/settings"), JSONObject().put("timeLimitSeconds", timeLimitSeconds).put("maxAttempts", maxAttempts)))

    suspend fun kickPlayer(code: String, playerId: String): MatchView = parseMatchView(json("DELETE", match(code, "/players/${encode(playerId)}")))

    /** You left the match's screen: you give up your lobby seat, and a host hands the host on. */
    suspend fun leaveMatch(code: String) {
        call("POST", match(code, "/leave"))
    }

    suspend fun matchHistory(before: String?): Page<MatchHistoryItem> = parseMatchHistory(json("GET", "/api/matches/history?before=${encode(before.orEmpty())}"))

    suspend fun dailyHistory(before: Int?): Page<DailyHistoryItem> = parseDailyHistory(json("GET", "/api/puzzle/history?before=${before ?: ""}"))

    suspend fun dailyLeaderboard(): Standings<DailyEntry> = parseDailyStandings(json("GET", "/api/leaderboard/daily"))

    suspend fun matchLeaderboard(): Standings<MatchEntry> = parseMatchStandings(json("GET", "/api/leaderboard/matches"))

    suspend fun me(): Me = parseMe(json("GET", "/api/me"))

    suspend fun rename(name: String): Me = parseMe(json("PATCH", "/api/me", JSONObject().put("name", name)))

    suspend fun deleteAccount() {
        call("DELETE", "/api/me")
    }
}
