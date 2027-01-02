package app.falak.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * (8.69) The device check's build only: where the main thread spends its time whenever it is busy for more than
 * [BUSY_MS] (a stutter you can feel on a TV box). Every [EVERY_MS] it checks whether the main thread answered;
 * while it hasn't, the main thread's stack is sampled, and the app's own frame nearest the top (plus the frame at
 * the top) is counted. `dump()` writes the most frequent ones to the system log as FalakHot and starts again;
 * tools/device/smooth.sh asks for it after each thing it tries (`am broadcast … BENCH_HOT`).
 */
object BenchHot {
    private const val EVERY_MS = 20L
    private const val BUSY_MS = 100L

    /** Each time it didn't answer for this long is said on its own (FalakSpell). */
    private const val SPELL_MS = 200L
    @Volatile private var lastPong = SystemClock.uptimeMillis()
    private val counts = HashMap<String, Int>()
    @Volatile private var samples = 0
    @Volatile private var busyMs = 0L

    fun start() {
        val main = Handler(Looper.getMainLooper())
        val mainThread = Looper.getMainLooper().thread
        val pong = Runnable { lastPong = SystemClock.uptimeMillis() }
        Thread({
            var asked = 0L
            val spell = HashMap<String, Int>() // (12.6) this time the main thread didn't answer
            while (true) {
                try {
                    Thread.sleep(EVERY_MS)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                val now = SystemClock.uptimeMillis()
                if (lastPong >= asked) {
                    if (lastPong - asked >= SPELL_MS && spell.isNotEmpty()) {
                        android.util.Log.i("FalakSpell", "${lastPong - asked} ms: ${spell.maxByOrNull { it.value }?.key}")
                    }
                    spell.clear()
                    asked = now
                    main.post(pong)
                    continue
                }
                if (now - asked < BUSY_MS) continue
                val stack = mainThread.stackTrace
                if (stack.isEmpty()) continue
                val mine = stack.firstOrNull { it.className.startsWith("app.falak.player") }
                val key = "${short(stack[0])}  <-  ${mine?.let { short(it) } ?: "(not the app's code)"}"
                spell[key] = (spell[key] ?: 0) + 1
                synchronized(counts) {
                    counts[key] = (counts[key] ?: 0) + 1
                    samples++
                    busyMs += EVERY_MS
                }
            }
        }, "bench-hot").apply {
            isDaemon = true
            start()
        }
    }

    private fun short(e: StackTraceElement) = e.className.substringAfterLast('.') + "." + e.methodName + ":" + e.lineNumber

    /** Writes what was sampled since the last dump under [label], then forgets it. */
    fun dump(label: String) {
        val top: List<Pair<String, Int>>
        val n: Int
        val ms: Long
        synchronized(counts) {
            top = counts.entries.sortedByDescending { it.value }.take(15).map { it.key to it.value }
            n = samples
            ms = busyMs
            counts.clear()
            samples = 0
            busyMs = 0
        }
        android.util.Log.i("FalakHot", "== $label: main thread busy (>${BUSY_MS} ms at a time) for about $ms ms, $n samples")
        top.forEach { (k, c) -> android.util.Log.i("FalakHot", "  $c × $k") }
    }
}
