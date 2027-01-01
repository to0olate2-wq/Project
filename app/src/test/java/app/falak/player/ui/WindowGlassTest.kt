package app.falak.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.falak.player.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (12.3) The windows' glass: words on it can be read whatever plays behind it, and calm is the one to start with. */
class WindowGlassTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun wordsReadOverTheBrightestPicture() {
        for (clear in listOf(false, true)) {
            val worst = WindowGlass.INK.copy(alpha = WindowGlass.overPicture(clear)).compositeOver(Color.White)
            assertTrue("words, clear $clear: ${contrast(Color.White, worst)}", contrast(Color.White, worst) >= 4.5f)
            val quiet = contrast(Color(WindowGlass.quietInk(clear)), worst)
            assertTrue("quiet words, clear $clear: $quiet", quiet >= (if (clear) 3.5f else 4.5f))
        }
    }

    @Test
    fun calmAtFirstAndClearerWhenPicked() {
        assertEquals("calm", Settings().windowGlass)
        assertFalse(WindowGlass.isClear(Settings().windowGlass))
        assertTrue(WindowGlass.overPicture(true) < WindowGlass.overPicture(false))
        assertTrue(WindowGlass.overPage(true) < WindowGlass.overPage(false))
        // Over the app's own pages less comes through: their words would stand between the window's.
        assertTrue(WindowGlass.overPage(true) > WindowGlass.overPicture(true))
    }
}
