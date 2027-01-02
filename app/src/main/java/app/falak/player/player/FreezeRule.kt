package app.falak.player.player

/**
 * A stream that freezes is started again (8.31; the owner picked it: other apps reload a channel
 * that hangs). Fed every 2 seconds with what the player is doing; says when to start it again and
 * when to stop trying. No Android here (tested on its own, FreezeRuleTest).
 *
 * - Stuck: loading (buffering) without end, or "playing" with the picture standing still (the
 *   position doesn't move; ExoPlayer only, VLC's clock isn't sure enough for that).
 * - How long counts as stuck: a live channel 12 s, a film or episode 20 s; before the first picture
 *   came, 20 s and 30 s (a slow start isn't a freeze).
 * - At most 3 restarts in 3 minutes for one channel or film; then it says so and stops trying.
 */
class FreezeRule {
    enum class Action { NONE, RESTART, GIVE_UP }

    private var stuckSince = -1L  // (-1: not stuck)
    private var lastPos = Long.MIN_VALUE
    private var lastBuffered = Long.MIN_VALUE
    private var item: String? = null
    private val restarts = ArrayDeque<Long>()
    private var gaveUp = false

    /**
     * [watching]: meant to be playing (not paused, not ended, not casting, nothing failed);
     * [buffering] / [ready] / [playing] as the player says; [position] in ms; [moves] whether a
     * still position means frozen (ExoPlayer); [started]: the first picture came; [live].
     */
    fun step(
        now: Long,
        itemId: String,
        watching: Boolean,
        buffering: Boolean,
        ready: Boolean,
        playing: Boolean,
        position: Long,
        moves: Boolean,
        started: Boolean,
        live: Boolean,
        /** (12.6) How far is loaded, in ms: while it grows, a wait is for enough to play on, not a freeze. */
        buffered: Long = Long.MIN_VALUE,
    ): Action {
        if (itemId != item) {
            item = itemId
            restarts.clear()
            gaveUp = false
            stuckSince = -1
            lastPos = Long.MIN_VALUE
            lastBuffered = Long.MIN_VALUE
        }
        val coming = lastBuffered != Long.MIN_VALUE && buffered > lastBuffered
        lastBuffered = buffered
        val moved = position != lastPos
        lastPos = position
        val stuck = watching && ((buffering && !coming) || (moves && ready && playing && !moved))
        if (!stuck || gaveUp) {
            stuckSince = -1
            return Action.NONE
        }
        if (stuckSince < 0) {
            stuckSince = now
            return Action.NONE
        }
        val limit = when {
            !started -> if (live) 20_000L else 30_000L
            live -> 12_000L
            else -> 20_000L
        }
        if (now - stuckSince < limit) return Action.NONE
        stuckSince = -1
        lastPos = Long.MIN_VALUE
        while (restarts.isNotEmpty() && now - restarts.first() > 180_000L) restarts.removeFirst()
        if (restarts.size >= 3) {
            gaveUp = true
            return Action.GIVE_UP
        }
        restarts.addLast(now)
        return Action.RESTART
    }

    /**
     * (11.3) A live stream that simply ended (the provider closed it): opened again, counted with the other restarts,
     * so one that ends each time stops being tried too.
     */
    fun ended(now: Long, itemId: String): Action {
        if (itemId != item) {
            item = itemId
            restarts.clear()
            gaveUp = false
            lastPos = Long.MIN_VALUE
        }
        stuckSince = -1
        while (restarts.isNotEmpty() && now - restarts.first() > 180_000L) restarts.removeFirst()
        if (restarts.size >= 3) return Action.GIVE_UP
        restarts.addLast(now)
        return Action.RESTART
    }

    /** Played well again after a restart: it starts counting afresh. */
    fun forget() {
        item = null
    }
}

/** (11.3) Whether a stream that says it ended really did (VLC gives a lost connection as "the end"; StreamEndTest). */
object StreamEnd {
    /**
     * "The end" came at [at] of [length] ms: well before it (more than 2 minutes and a twentieth of it), so the
     * connection broke. Again near where it broke before ([cutBefore], -1: never): that is the end after all (the
     * length was a guess).
     */
    fun cutShort(at: Long, length: Long, cutBefore: Long): Boolean =
        length > 0 && length - at > maxOf(120_000L, length / 20) &&
            (cutBefore < 0 || kotlin.math.abs(at - cutBefore) > 60_000L)
}
