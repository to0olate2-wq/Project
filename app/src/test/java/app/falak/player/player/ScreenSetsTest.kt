package app.falak.player.player

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ScreenSetsTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun set(name: String, of: String, vararg ids: String) = ScreenSet(name, of, ids.map { ScreenSet.Item(it, "Channel $it") }, ScreenLayouts.CORNER, 2)

    @Test fun keptAndRemoved() {
        val s = ScreenSets(app, tv = true)
        assertEquals(ScreenLayouts.CORNER, s.two)
        assertEquals(ScreenLayouts.SIDE, ScreenSets(app, tv = false).two)
        s.save(set("Matches", "a", "1", "2"))
        s.save(set("News", "a", "3", "4"))
        s.save(set("Matches", "a@kid", "1", "2"))
        assertEquals(listOf("Matches", "News"), ScreenSets(app, tv = true).of("a").map { it.name })
        assertEquals("Matches 2", s.freeName("a", "Matches"))
        assertEquals("Films", s.freeName("a", "Films"))
        // The same channels again, under another name: one set.
        s.save(set("Saturday", "a", "2", "1"))
        assertEquals(listOf("News", "Saturday"), s.of("a").map { it.name })
        s.remove(s.of("a").first())
        assertEquals(listOf("Saturday"), s.of("a").map { it.name })
        assertEquals(1, s.of("a@kid").size)
        assertEquals(2, s.of("a").first().corner)
        assertTrue(s.of("b").isEmpty())
    }
}
