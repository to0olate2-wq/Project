package app.falak.player.data

/**
 * Errors the app catches and carries on from (a cache it can't read, a guide that fails to load, a
 * linked device that went to sleep) are written to the app's last steps (9.0), so a later crash or
 * problem report shows what went wrong before it. Each kind is written at most once a minute and
 * no more than [MAX_PER_MINUTE] in all, so a loop can't push the user's own steps out of the list.
 * Addresses, logins and the like are taken out first ([CrashText.scrub]).
 */
object Caught {
    const val PER_KIND_MS = 60_000L
    const val MAX_PER_MINUTE = 6
    private const val MAX_MESSAGE = 120

    /** Where the lines go: the app's last steps, set when the app starts ([app.falak.player.FreezeWatch.start]). */
    @Volatile var sink: ((String) -> Unit)? = null

    /** Writes [e], caught at [where], to the last steps if it isn't too soon or too many. Never throws. */
    fun note(where: String, e: Throwable) {
        val write = sink ?: return
        try {
            line(where, e, System.nanoTime() / 1_000_000)?.let(write)
        } catch (t: Throwable) {
            // only a record; never a reason to stop
        }
    }

    private val lastOfKind = HashMap<String, Long>()
    private val recent = ArrayDeque<Long>()

    /** The line to add to the last steps, or null when it is skipped (too soon, too many, or a stop). */
    @Synchronized
    fun line(where: String, e: Throwable, now: Long): String? {
        // A cancelled job or an interrupted wait is how work is stopped on purpose, not an error.
        if (e is java.util.concurrent.CancellationException || e is InterruptedException) return null
        val kind = where + "|" + e.javaClass.name
        val before = lastOfKind[kind]
        if (before != null && now - before < PER_KIND_MS) return null
        while (recent.isNotEmpty() && now - recent.first() >= 60_000L) recent.removeFirst()
        if (recent.size >= MAX_PER_MINUTE) return null
        if (lastOfKind.size > 200) lastOfKind.clear()
        lastOfKind[kind] = now
        recent.addLast(now)
        val message = e.message?.lineSequence()?.firstOrNull()?.trim()?.take(MAX_MESSAGE).orEmpty()
        val text = "error in $where: ${e.javaClass.simpleName}" + if (message.isEmpty()) "" else ": $message"
        return CrashText.scrub(text)
    }

    /** For tests. */
    @Synchronized
    internal fun clear() {
        lastOfKind.clear()
        recent.clear()
    }
}
