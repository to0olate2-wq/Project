package app.falak.player.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTimingTest {
    @Test
    fun labelsAndLimits() {
        assertEquals("0.0 s", SubtitleTiming.label(0))
        assertEquals("+0.5 s", SubtitleTiming.label(500))
        assertEquals("−1.2 s", SubtitleTiming.label(-1200))
        assertEquals(SubtitleTiming.LIMIT_MS, SubtitleTiming.clamp(999_999))
        assertEquals(-SubtitleTiming.LIMIT_MS, SubtitleTiming.clamp(-999_999))
    }

    @Test
    fun keptPerTitle() {
        SubtitleTiming.keep("m1", 700)
        assertEquals(700, SubtitleTiming.keptFor("m1"))
        assertEquals(0, SubtitleTiming.keptFor("m2"))
        SubtitleTiming.keep("m1", 0)
        assertEquals(0, SubtitleTiming.keptFor("m1"))
    }
}
