package app.falak.player.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Errors the app carries on from go to the last steps, without flooding them or leaking addresses. */
class CaughtTest {
    @Before
    fun reset() = Caught.clear()

    @org.junit.After
    fun noSink() {
        Caught.sink = null
    }

    @Test
    fun noteGoesToTheLastStepsOnlyOnceTheAppHasStarted() {
        Caught.note("before start", IOException("x")) // no sink yet: nothing, and nothing thrown
        val lines = ArrayList<String>()
        Caught.sink = { lines += it }
        Caught.note("restore", IOException("bad file"))
        Caught.note("restore", IOException("bad file"))
        assertEquals(listOf("error in restore: IOException: bad file"), lines)
        Caught.sink = { throw IllegalStateException("disk full") }
        Caught.note("other", IOException("y")) // a failing sink never reaches the caller
    }

    @Test
    fun aCaughtErrorIsWrittenWithoutAddresses() {
        val line = Caught.line("guide", IOException("failed to connect to http://user:pw@tv.example.com/xmltv.php"), 0)
        assertNotNull(line)
        assertTrue(line!!, line.startsWith("error in guide: IOException: failed to connect to "))
        assertFalse(line, "example.com" in line || "pw@" in line)
    }

    @Test
    fun theSameKindIsWrittenOnceAMinute() {
        assertNotNull(Caught.line("sync", IOException("a"), 0))
        assertNull(Caught.line("sync", IOException("b"), 30_000))
        // Another kind of error, or another place, still counts.
        assertNotNull(Caught.line("sync", IllegalStateException("c"), 30_000))
        assertNotNull(Caught.line("backup", IOException("d"), 30_000))
        assertNotNull(Caught.line("sync", IOException("e"), 60_000))
    }

    @Test
    fun noMoreThanAFewAMinuteInAll() {
        val written = (0 until 20).count { Caught.line("place $it", IOException("x"), it * 1_000L) != null }
        assertEquals(Caught.MAX_PER_MINUTE, written)
        // A minute after the first ones, there is room again.
        assertNotNull(Caught.line("later", IOException("x"), 61_000))
    }

    @Test
    fun stoppingWorkOnPurposeIsNotAnError() {
        assertNull(Caught.line("load", java.util.concurrent.CancellationException("left the screen"), 0))
        assertNull(Caught.line("load", InterruptedException(), 0))
        assertEquals("error in load: IOException", Caught.line("load", IOException(), 0))
    }
}
