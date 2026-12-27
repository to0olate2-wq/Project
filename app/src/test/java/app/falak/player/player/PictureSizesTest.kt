package app.falak.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 11.5: a picture size picked in the player stays with its channel, film or series. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PictureSizesTest {
    private fun sizes() = PictureSizes(RuntimeEnvironment.getApplication())

    @Test
    fun eachKeepsItsOwn() {
        val s = sizes()
        assertTrue(s.isEmpty)
        s.set("p|a", 2)
        s.set("p|b", 1)
        // Read again, as after the app was closed.
        assertEquals(2, sizes().get("p|a"))
        assertEquals(1, sizes().get("p|b"))
        assertNull(sizes().get("p|c"))
        s.set("p|a", null)
        assertNull(sizes().get("p|a"))
        assertEquals(1, sizes().get("p|b"))
        s.clear()
        assertTrue(sizes().isEmpty)
    }

    @Test
    fun theOldestGoWhenThereAreMany() {
        val s = sizes()
        for (i in 0 until PictureSizes.MAX) s.set("p|$i", 2, now = 1_000L + i)
        s.set("p|new", 1, now = 9_000L)
        assertEquals(1, s.get("p|new"))
        assertNull(s.get("p|0"))
        assertEquals(2, s.get("p|${PictureSizes.MAX - 1}"))
    }

    @Test
    fun aReplayIsItsChannels() {
        assertEquals("live:12", PictureSizes.channelOf("cu:live:12:1766800000000"))
        assertEquals("live:12", PictureSizes.channelOf("live:12"))
        assertEquals("addon:tt1", PictureSizes.channelOf("addon:tt1"))
    }
}
