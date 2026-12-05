package app.falak.player.data

/**
 * (8.74) The parental PIN can't be guessed by trying every number: after [FREE_TRIES] wrong PINs in a row, each
 * further try waits [WAIT_MS] (a wrong one starts the wait again). A right PIN clears the count. One count for
 * every PIN window of the app (groups, Settings, profiles, Kids), kept while the app runs.
 */
class PinGuard(private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private var wrongInARow = 0
    private var waitUntil = 0L

    /** Seconds before another try is taken (0 = now). */
    fun secondsLeft(): Int {
        val left = waitUntil - clock()
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /** Notes a try's result. */
    fun noted(right: Boolean) {
        if (right) {
            wrongInARow = 0
            waitUntil = 0
            return
        }
        wrongInARow++
        if (wrongInARow >= FREE_TRIES) waitUntil = clock() + WAIT_MS
    }

    companion object {
        const val FREE_TRIES = 5
        const val WAIT_MS = 30_000L

        /** The app's one guard. */
        val app = PinGuard()
    }
}
