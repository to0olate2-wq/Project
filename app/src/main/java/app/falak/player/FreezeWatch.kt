package app.falak.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Notices when the screen thread stops responding and writes down exactly where it is stuck, with
 * the last things the app did. Android's own "not responding" report only shows a few lines; this
 * keeps the whole picture, so a freeze can be traced to the screen and the code that caused it.
 */
object FreezeWatch {
    const val FILE = "freeze.txt"

    /** A freeze this long is reported even if the app recovered by itself. */
    const val REPORT_AFTER_MS = 8_000L
    private const val SAMPLE_AT_MS = 4_000L
    /** The watch itself slept this much longer than its 1 s: the app was paused, not frozen. */
    private const val PAUSED_MS = 3_000L
    /** The device check's build: stalls go to the system log too. */
    private val BENCH = BuildConfig.BUILD_TYPE == "bench"
    @Volatile private var benchLogged = 0L

    private val crumbs = ArrayDeque<String>()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Volatile private var lastPong = SystemClock.uptimeMillis()
    @Volatile private var started = false

    /** Remembers what the app just did (screen opened, channel started…). Cheap; keeps the last 30. */
    fun note(what: String) {
        if (BENCH) android.util.Log.i("FalakStep", what)
        synchronized(crumbs) {
            // (11.3: in here, [clock] can't be used by two threads at once.)
            crumbs.addLast(clock.format(Date()) + "  " + what)
            while (crumbs.size > 30) crumbs.removeFirst()
        }
        // Kept on disk too (8.37): a native crash kills the app at once, and the steps that led to
        // it are then read at the next start ([previousSteps]).
        stepsDir?.let { dir -> writer.execute { runCatching { File(dir, STEPS).writeText(recent()) } } }
    }

    /**
     * Writes an error the app caught and carried on from into the last steps (9.0), so a later
     * report shows it. Rate-limited and with addresses taken out, see [app.falak.player.data.Caught].
     */
    fun caught(where: String, e: Throwable) = app.falak.player.data.Caught.note(where, e)

    private const val STEPS = "steps.txt"
    @Volatile private var stepsDir: File? = null
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "steps").apply { isDaemon = true } }

    /** The last steps of the previous run (read once at start), for a report of how it ended. */
    @Volatile var previousSteps: String = ""
        private set

    fun recent(): String = synchronized(crumbs) { crumbs.joinToString("\n") }

    fun start(filesDir: File) {
        if (started) return
        started = true
        previousSteps = runCatching { File(filesDir, STEPS).readText() }.getOrDefault("")
        stepsDir = filesDir
        app.falak.player.data.Caught.sink = { note(it) }
        val main = Handler(Looper.getMainLooper())
        val mainThread = Looper.getMainLooper().thread
        Thread({
            var stuckSince = 0L
            var samples = 0
            val text = StringBuilder()
            var lastTick = SystemClock.uptimeMillis()
            while (true) {
                main.post { lastPong = SystemClock.uptimeMillis() }
                try {
                    Thread.sleep(1_000)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                val now = SystemClock.uptimeMillis()
                // This watch itself didn't run for a while (8.39): the whole app was paused, which
                // Android does to apps in the background (its "cached apps freezer"), not a freeze of
                // the screen. Start again from now. (Reports like "froze 221 s in watchAlerts" were
                // that: on waking, the first thing the screen does is the alerts' 3-second timer.)
                val gap = now - lastTick
                lastTick = now
                if (gap > PAUSED_MS) {
                    lastPong = now
                    samples = 0
                    stuckSince = 0L
                    text.setLength(0)
                    continue
                }
                val stuck = now - lastPong
                if (stuck < 1_500) {
                    if (samples > 0) {
                        // Recovered: record for how long, so short stalls can be told from real freezes.
                        val total = now - stuckSince
                        save(filesDir, text.toString().replace("{DURATION}", "${total / 1000} s (recovered)"))
                    }
                    samples = 0
                    stuckSince = 0L
                    text.setLength(0)
                    continue
                }
                if (stuckSince == 0L) stuckSince = lastPong
                // The device check's build (8.57): where the screen is stuck, in the system log, for every
                // stall of 1.5 s or more (the report above keeps only freezes of 8 s and longer).
                if (BENCH && benchLogged != stuckSince) {
                    benchLogged = stuckSince
                    android.util.Log.w(
                        "FalakStall",
                        "main thread stuck ${stuck} ms at:\n" + mainThread.stackTrace.take(40).joinToString("\n") { "  $it" },
                    )
                }
                // Two samples (at about 4 and 8 seconds): the same place twice means a real loop.
                val due = if (samples == 0) SAMPLE_AT_MS else SAMPLE_AT_MS * 2
                if (samples < 2 && stuck >= due) {
                    if (samples == 0) {
                        text.append("Screen froze for {DURATION}\n")
                        text.append("Last steps:\n").append(recent()).append("\n")
                    }
                    samples++
                    text.append("\nWhere it was stuck (after ${stuck / 1000} s):\n")
                    mainThread.stackTrace.take(70).forEach { text.append("  ").append(it.toString()).append('\n') }
                    save(filesDir, text.toString().replace("{DURATION}", "${stuck / 1000}+ s (still frozen)"))
                }
            }
        }, "freeze-watch").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun save(dir: File, text: String) {
        try {
            File(dir, FILE).writeText(text.take(16_000))
        } catch (e: Exception) {
            // diagnostics only
        }
    }

    /**
     * The saved freeze, if it is worth showing: always after Android closed the app as not
     * responding ([anr]), otherwise only when it lasted [REPORT_AFTER_MS] or more. Clears it.
     */
    fun take(dir: File, anr: Boolean): String? {
        val f = File(dir, FILE)
        if (!f.exists()) return null
        val text = try {
            f.readText()
        } catch (e: Exception) {
            null
        } finally {
            f.delete()
        }
        if (text.isNullOrBlank()) return null
        if (anr) return text
        val secs = Regex("froze for (\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return text.takeIf { secs * 1000 >= REPORT_AFTER_MS }
    }
}
