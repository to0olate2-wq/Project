package app.falak.player.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** (8.74) A lost connection is waited for, and the item plays again by itself once it is back. */
class InternetWaitTest {
    private var gone = false
    private val wait = InternetWait { gone }

    @Test
    fun aNetworkErrorWithTheInternetGoneIsWaitedFor() {
        gone = true
        assertTrue(wait.explains(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertTrue(wait.explains(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertTrue(wait.explains(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) // what VLC reports
        assertTrue(wait.explains(PlaybackException.ERROR_CODE_TIMEOUT))
        // Not the connection's doing: the old way (another try, VLC, then a message).
        assertFalse(wait.explains(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(wait.explains(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
    }

    @Test
    fun withTheInternetThereErrorsGoTheOldWay() {
        gone = false
        assertFalse(wait.explains(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(wait.explains(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
    }

    @Test
    fun playsAgainOnceTheConnectionIsBackForTwoTicks() {
        gone = true
        wait.start("m42")
        // Still gone: nothing, however long.
        repeat(30) { assertNull(wait.tick()) }
        // Back for one tick only, then gone again: still waiting.
        gone = false
        assertNull(wait.tick())
        gone = true
        assertNull(wait.tick())
        assertEquals("m42", wait.waitingFor)
        // Back for two ticks in a row: play it, once.
        gone = false
        assertNull(wait.tick())
        assertEquals("m42", wait.tick())
        assertNull(wait.waitingFor)
        assertNull(wait.tick())
    }

    @Test
    fun anotherItemOrLeavingStopsTheWait() {
        gone = true
        wait.start("c1")
        wait.cancel()
        gone = false
        repeat(3) { assertNull(wait.tick()) }
    }
}
