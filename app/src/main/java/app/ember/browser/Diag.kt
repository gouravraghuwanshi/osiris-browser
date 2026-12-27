package app.ember.browser

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, dependency-free runtime diagnostics & loud-failure helper.
 *
 * In debuggable builds, [report], [jsError], and [note] write directly to Logcat
 * (`OsirisDiag` / `OSIRIS-JS`). In both debug and release builds, health counters and
 * the last 40 events remain in memory so Settings → Diagnostics can surface degraded
 * states (such as `resources: 0`) without waiting for user bug reports.
 */
object Diag {
    const val TAG = "OsirisDiag"
    const val JS_TAG = "OSIRIS-JS"
    private const val MAX_EVENTS = 40

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS)

    @Volatile var isDebug: Boolean = false
        private set

    val errorCount = AtomicInteger(0)
    val jsErrorCount = AtomicInteger(0)
    val cspBlockedCount = AtomicInteger(0)
    val adblockResourceCount = AtomicInteger(-1) // -1 = not loaded yet
    val adblockPopupRuleCount = AtomicInteger(-1)
    @Volatile var adblockLastError: String? = null

    fun init(ctx: Context) {
        isDebug = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    fun report(tag: String, msg: String, err: Throwable? = null) {
        errorCount.incrementAndGet()
        val detail = if (err != null) "$msg (${err.javaClass.simpleName}: ${err.message})" else msg
        runCatching {
            if (isDebug && err != null) Log.w(TAG, "[$tag] $detail", err)
            else Log.w(TAG, "[$tag] $detail")
        }
        record("ERR/$tag: $detail")
    }

    fun jsError(source: String?, line: Int, msg: String?) {
        jsErrorCount.incrementAndGet()
        val src = (source ?: "page").substringAfterLast('/').ifEmpty { "page" }
        val entry = "$src:$line — ${(msg ?: "").take(180)}"
        if (isDebug) runCatching { Log.w(JS_TAG, entry) }
        record("JS/$entry")
    }

    fun note(tag: String, msg: String) {
        if (isDebug) runCatching { Log.i(TAG, "[$tag] $msg") }
        record("$tag: $msg")
    }

    fun snapshotEvents(): List<String> = synchronized(lock) { events.toList().asReversed() }

    fun clearEvents() = synchronized(lock) {
        events.clear()
        errorCount.set(0)
        jsErrorCount.set(0)
    }

    private fun record(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) events.removeFirst()
            events.addLast("$ts $line")
        }
    }
}
