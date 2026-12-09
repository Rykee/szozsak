package com.deathscoffer.szozsak.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Collections

/**
 * The app's log, and its error reports to the backend's client_error table. A crash is saved first and sent at the
 * next launch, since the process is ending. Each kind and message is sent once a run, and at most 20 reports a run.
 */
object Diagnostics {
    const val TAG = "Szozsak"
    private const val PENDING_CRASH = "pendingCrash"
    private const val MAX_PER_RUN = 20

    private val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
    private val sent = Collections.synchronizedSet(HashSet<String>())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null
    private var appVersion = ""
    private var session: () -> String? = { null }

    /** Starts reporting: catches crashes from now on, and sends the one the last run saved. */
    fun install(context: Context, session: () -> String?) {
        val prefs = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
        this.prefs = prefs
        this.session = session
        appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Log.e(TAG, "Crash on ${thread.name}", error)
            runCatching { prefs.edit().putString(PENDING_CRASH, body("crash", error, "on ${thread.name}").toString()).commit() }
            previous?.uncaughtException(thread, error)
        }
        prefs.getString(PENDING_CRASH, null)?.let { pending ->
            prefs.edit().remove(PENDING_CRASH).apply()
            runCatching { JSONObject(pending) }.onSuccess(::send)
        }
        log("Started $appVersion on $device")
    }

    fun log(message: String) {
        Log.i(TAG, message)
    }

    fun warn(message: String) {
        Log.w(TAG, message)
    }

    /** Logs the error and reports it to the backend. */
    fun report(kind: String, error: Throwable, detail: String? = null) {
        Log.e(TAG, listOfNotNull(kind, detail).joinToString(": "), error)
        if (prefs == null) return
        val body = body(kind, error, detail)
        if (sent.size >= MAX_PER_RUN || !sent.add(kind + body.getString("message"))) return
        send(body)
    }

    /**
     * Reports an error the player should not have met. A refusal from the server, a lost connection and leaving a
     * screen are only logged.
     */
    fun unexpected(error: Throwable) {
        when {
            error is CancellationException -> Unit
            error is ApiError && error.status == 0 -> warn("No connection: ${error.code}")
            error is ApiError && error.status < 500 -> warn("Refused: ${error.status} ${error.code}")
            error is ApiError -> report("server", error)
            else -> report("unexpected", error)
        }
    }

    private fun body(kind: String, error: Throwable, detail: String?): JSONObject {
        val what = if (error is ApiError) "ApiError ${error.status} ${error.code}: ${error.message}" else "${error::class.java.name}: ${error.message}"
        return JSONObject()
            .put("platform", "android")
            .put("appVersion", appVersion)
            .put("device", device)
            .put("kind", kind)
            .put("message", listOfNotNull(detail, what).joinToString(" | "))
            .put("stack", Log.getStackTraceString(error))
    }

    private fun send(body: JSONObject) {
        scope.launch {
            runCatching { sendClientError(body, session()) }.onFailure { Log.w(TAG, "Could not send an error report", it) }
        }
    }
}
