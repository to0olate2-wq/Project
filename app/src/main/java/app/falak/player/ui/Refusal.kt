package app.falak.player.ui

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource

/** (12.6) What a channel that didn't open says about itself: refused by the provider, or something the player can't read. */
@OptIn(UnstableApi::class)
internal object Refusal {
    /** The provider's own "no" (its HTTP answer): another player gets the same one. Others (400, 500…) may be about how it was asked. */
    private val no = setOf(401, 403, 404, 410, 429, 451, 456, 458, 461, 462, 503, 509, 884)

    fun code(error: Throwable): Int? {
        var e: Throwable? = error
        var deep = 0
        while (e != null && deep++ < 8) {
            (e as? HttpDataSource.InvalidResponseCodeException)?.let { return it.responseCode.takeIf { c -> c in no } }
            e = e.cause
        }
        return null
    }

    /** The stream came, and couldn't be read, decoded or heard. */
    fun isFormat(errorCode: Int): Boolean =
        errorCode in PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED..5_999

    /** On a small picture. */
    fun short(code: Int): String = when (code) {
        404, 410, 451 -> "Not there any more, says your provider ($code)"
        else -> "Your provider refused it ($code)"
    }

    fun words(code: Int): String = when (code) {
        404, 410, 451 -> "Your provider says it isn't there any more ($code)"
        else -> "Your provider refused it ($code). It may be off air, or your connections are in use"
    }
}
