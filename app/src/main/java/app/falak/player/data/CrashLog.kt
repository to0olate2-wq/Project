package app.falak.player.data

import java.util.concurrent.TimeUnit

/**
 * (8.67) Where a native crash happened, on Android 11. Android 12+ hands the app its crash record (a
 * tombstone, see [Tombstone]); Android 11 gives nothing, so the owner's Formuler (Android 11) sent "Engine
 * crash" reports that couldn't say where. But Android also writes a summary of every native crash to the
 * system log's "crash" part, and an app may read its own lines there: on the next start the lines of the
 * crashed process (by its pid, which Android 11 does report) are picked out: the signal, the abort message,
 * the cause and the crashing thread's frames.
 */
object CrashLog {
    /** The log text read, or why there is none. */
    class Read(val text: String?, val problem: String?)

    /** Reads the system log's [buffer] part (at most [timeoutMs]). */
    fun readBuffer(buffer: String = "crash", timeoutMs: Long = 3_000): Read = try {
        val p = ProcessBuilder("logcat", "-d", "-b", buffer, "-v", "threadtime").redirectErrorStream(true).start()
        val out = StringBuilder()
        var failed: String? = null
        val reader = Thread {
            try {
                p.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(16 * 1024)
                    while (out.length < MAX_READ) {
                        val n = r.read(buf)
                        if (n < 0) break
                        out.append(buf, 0, n)
                    }
                }
            } catch (e: Exception) {
                failed = e.toString()
            }
        }.apply { isDaemon = true; start() }
        reader.join(timeoutMs)
        val ended = p.waitFor(100, TimeUnit.MILLISECONDS)
        if (!ended) p.destroy()
        reader.join(500)
        when {
            reader.isAlive -> Read(null, "timed out")
            failed != null -> Read(null, failed)
            out.isBlank() -> Read(null, "empty" + if (ended) " (logcat ended with ${p.exitValue()})" else "")
            else -> Read(out.toString(), null)
        }
    } catch (e: Exception) {
        Read(null, e.toString())
    }

    /**
     * The crash summary of process [pid] in [log] (logcat's threadtime lines), shortened to what says where
     * it crashed; null when the log has none for it.
     */
    fun pick(log: String, pid: Int): String? {
        if (pid <= 0) return null
        val lines = log.lineSequence().map { it.trimEnd() }.toList()
        val out = ArrayList<String>()
        // Android's own line from the crashing process: "Fatal signal 6 (SIGABRT), … in tid 812 (ExoPlayer:Playb), pid 790 (…)".
        lines.lastOrNull { "Fatal signal" in it && Regex("\\bpid $pid\\b").containsMatchIn(it) }?.let { out += message(it) }
        // The crash dump's summary: blocks starting with "*** *** ***"; the one naming "pid: <pid>,".
        var block: MutableList<String>? = null
        var found: List<String>? = null
        for (line in lines) {
            if (tag(line) != "DEBUG") continue
            val m = message(line)
            if (m.startsWith("*** *** ***")) {
                if (block != null && block.any { it.startsWith("pid: $pid,") }) found = block
                block = ArrayList()
                continue
            }
            block?.add(m)
        }
        if (block != null && block.any { it.startsWith("pid: $pid,") }) found = block
        found?.let { b ->
            var frames = 0
            for (m in b) {
                val keep = when {
                    m.startsWith("pid: ") || m.startsWith("signal ") || m.startsWith("Abort message") ||
                        m.startsWith("Cause:") || m.startsWith("Build fingerprint") -> true
                    FRAME.containsMatchIn(m) -> ++frames <= MAX_FRAMES
                    m.startsWith("backtrace:") -> true
                    else -> false
                }
                if (keep) out += m.replace(BUILD_ID, "")
            }
        }
        return out.distinct().takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private const val MAX_READ = 2_000_000
    private const val MAX_FRAMES = 40
    private val FRAME = Regex("^\\s*#\\d+ pc ")
    /** " (BuildId: 9218b33f…)" after a frame: long, and says nothing to a reader. */
    private val BUILD_ID = Regex(" \\(BuildId: [0-9a-f]+\\)")

    /** "12-01 22:26:05.123  4567  4567 F DEBUG   : text" → "DEBUG". */
    private fun tag(line: String): String? {
        val colon = line.indexOf(": ")
        if (colon < 0) return null
        val head = line.substring(0, colon).trimEnd()
        val parts = head.split(Regex("\\s+"))
        // date, time, pid, tid, level, tag (the tag may hold spaces: everything after the level)
        if (parts.size < 6) return null
        return parts.drop(5).joinToString(" ")
    }

    private fun message(line: String): String {
        val colon = line.indexOf(": ")
        return if (colon < 0) line.trim() else line.substring(colon + 2).trim()
    }
}
