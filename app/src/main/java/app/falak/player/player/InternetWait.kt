package app.falak.player.player

import androidx.media3.common.PlaybackException

/**
 * (8.74) A film, an episode or a channel that stops because the internet went away waits for it, then goes on
 * by itself from where it was. Before, the player tried once more, then VLC (and kept that title on VLC until
 * the app closed), then said "Can't play", and nothing happened when the connection came back.
 *
 * No Android in here: the player says whether the internet is gone ([gone]) and calls [tick] every 2 s.
 */
class InternetWait(private val gone: () -> Boolean) {
    /** The item waited for, or null. */
    var waitingFor: String? = null
        private set

    private var onlineTicks = 0

    /** The error is one a lost connection explains, and the connection is lost now. */
    fun explains(errorCode: Int): Boolean = isNetworkKind(errorCode) && gone()

    /** The connection is lost now (used when a stream is stuck rather than failed). */
    fun goneNow(): Boolean = gone()

    fun start(itemId: String) {
        waitingFor = itemId
        onlineTicks = 0
    }

    fun cancel() {
        waitingFor = null
        onlineTicks = 0
    }

    /**
     * Every 2 s while waiting: the item to play again once the connection has been back for two ticks in a row
     * (a connection that has only just come back often can't reach a server yet), else null.
     */
    fun tick(): String? {
        val id = waitingFor ?: return null
        if (gone()) {
            onlineTicks = 0
            return null
        }
        onlineTicks++
        if (onlineTicks < BACK_TICKS) return null
        cancel()
        return id
    }

    companion object {
        const val BACK_TICKS = 2

        /** Errors of reading or reaching the stream (Media3's 2xxx codes) and time-outs. */
        fun isNetworkKind(code: Int): Boolean =
            code in 2000..2999 || code == PlaybackException.ERROR_CODE_TIMEOUT
    }
}
