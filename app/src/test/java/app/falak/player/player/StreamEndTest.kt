package app.falak.player.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) VLC says "the end" for a connection lost in the middle too. */
class StreamEndTest {
    private val min = 60_000L

    @Test
    fun anEndInTheMiddleIsACut() {
        assertTrue(StreamEnd.cutShort(20 * min, 50 * min, -1))
        // Cut again further on: once more.
        assertTrue(StreamEnd.cutShort(35 * min, 50 * min, 20 * min))
    }

    @Test
    fun theRealEndIsTheEnd() {
        assertFalse(StreamEnd.cutShort(50 * min, 50 * min, -1))
        assertFalse(StreamEnd.cutShort(48 * min + 30_000, 50 * min, -1)) // the last two minutes
        assertFalse(StreamEnd.cutShort(172 * min, 180 * min, -1)) // a long film: a twentieth
        assertFalse(StreamEnd.cutShort(0, 0, -1)) // no length known (live)
    }

    @Test
    fun theSamePlaceTwiceIsTheEndAfterAll() {
        assertFalse(StreamEnd.cutShort(40 * min, 50 * min, 40 * min))
        assertFalse(StreamEnd.cutShort(40 * min + 20_000, 50 * min, 40 * min))
    }
}
