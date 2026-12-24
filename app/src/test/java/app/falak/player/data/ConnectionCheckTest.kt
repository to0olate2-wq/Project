package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionCheckTest {
    private fun m(mbps: Double, firstMs: Long = 200) = ConnectionCheck.Measure((mbps * 1000 * 2000 / 8).toLong(), 2000, firstMs)
    private val failed = ConnectionCheck.Measure(0, 3000, 3000, "UnknownHost")

    @Test
    fun speedsInPlainWords() {
        assertEquals(40.0, m(40.0).mbps, 0.01)
        assertEquals("40 Mb/s", ConnectionCheck.rate(40.0))
        assertEquals("3.5 Mb/s", ConnectionCheck.rate(3.5))
        assertEquals("enough for 4K", ConnectionCheck.goodFor(40.0))
        assertEquals("enough for HD", ConnectionCheck.goodFor(5.0))
        assertEquals("too slow for smooth video", ConnectionCheck.goodFor(1.0))
        // Too little read to say a speed.
        assertEquals(0.0, ConnectionCheck.Measure(1000, 10, 5).mbps, 0.0)
    }

    @Test
    fun whichPartIsSlow() {
        assertTrue(ConnectionCheck.verdict(failed, failed, null).startsWith("This device can't reach the internet"))
        assertTrue(ConnectionCheck.verdict(m(2.0), m(1.0), m(1.0)).startsWith("Your internet is the slow part"))
        assertTrue(ConnectionCheck.verdict(m(50.0), failed, null).contains("your provider didn't answer"))
        // 11.3: 4 to 8 Mb/s is a working line, not "couldn't finish".
        assertTrue(ConnectionCheck.verdict(m(6.0), m(1.0), m(5.0)).contains("both look fine"))
        assertTrue(ConnectionCheck.verdict(m(4.5), m(1.0), null).contains("both look fine"))
        // Only the speed test's own address didn't answer.
        assertTrue(ConnectionCheck.verdict(failed, m(1.0), m(3.0)).startsWith("Your provider answers"))
        // A live channel comes at its own rate: 2 or 3 Mb/s is that channel, not a slow provider.
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0), m(2.0)).contains("both look fine"))
        // Next to nothing in seven seconds is.
        val trickle = ConnectionCheck.Measure(60_000, 7_000, 300)
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0), trickle).contains("provider is sending slowly"))
        // An HLS channel answers with a short text, at once.
        val hls = ConnectionCheck.Measure(900, 20, 400)
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0), hls).contains("both look fine"))
        assertEquals("Opened in 0.4 s", ConnectionCheck.channelLine(hls))
        assertEquals("Arriving at 3.0 Mb/s", ConnectionCheck.channelLine(m(3.0)))
        assertEquals("Opened, but almost nothing arrived", ConnectionCheck.channelLine(trickle))
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0, firstMs = 5000), null).contains("provider is sending slowly"))
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0), failed).contains("the channel didn't open"))
        assertTrue(ConnectionCheck.verdict(m(50.0), m(1.0), m(12.0)).contains("both look fine"))
    }
}
