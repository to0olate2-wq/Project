package app.falak.player.record

/**
 * Android 15 and later lets an app record in the background (its "data sync" work) for about 6
 * hours in any 24 hours; then [RecordingService.onTimeout] stops every recording. 9.0: when the
 * planned recordings would add up to more than that, the person is told as they plan one, instead
 * of finding them cut short. Recordings at the same time count once (one service makes them all).
 */
object BackgroundLimit {
    const val LIMIT_MS = 6 * 60 * 60_000L
    const val DAY_MS = 24 * 60 * 60_000L

    /** The Android version that has the limit (15). */
    const val SINCE_SDK = 35

    const val NOTE = "Android lets the app record in the background for about 6 hours a day, and your planned " +
        "recordings add up to more. Some may stop early unless The Player is open on screen."

    /** [text] with [NOTE] after it when [over] (9.1: the player's Record button says it too). */
    fun withNote(text: String, over: Boolean): String = if (over) "$text $NOTE" else text

    /**
     * True when [planned] (start to stop, in milliseconds) add up to more than [limit] within some
     * 24 hours. With [focus], only the 24 hours that take in some of that recording count.
     */
    fun over(planned: List<Pair<Long, Long>>, focus: Pair<Long, Long>? = null, limit: Long = LIMIT_MS): Boolean {
        val merged = merge(planned.filter { it.second > it.first })
        if (merged.isEmpty()) return false
        // The busiest 24 hours start where a recording starts, or end where one ends.
        val windows = merged.map { it.first to it.first + DAY_MS } + merged.map { it.second - DAY_MS to it.second }
        return windows.any { (from, to) ->
            (focus == null || (focus.first < to && focus.second > from)) && covered(merged, from, to) > limit
        }
    }

    private fun merge(list: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        for (r in list.sortedBy { it.first }) {
            val last = out.lastOrNull()
            if (last != null && r.first <= last.second) out[out.size - 1] = last.first to maxOf(last.second, r.second) else out += r
        }
        return out
    }

    private fun covered(merged: List<Pair<Long, Long>>, from: Long, to: Long): Long =
        merged.sumOf { (maxOf(0L, minOf(it.second, to) - maxOf(it.first, from))) }
}
