package app.falak.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (11.1) A long Arabic name, cut: in its place, its dots on the left, and settled after a few tries. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi", application = android.app.Application::class)
class ArabicNamesTest {
    @get:Rule
    val compose = createComposeRule()

    private val names = listOf("الفيل والبحر الجزء الثاني: عودة الروح (2019)", "النشرة الجوية وأخبار المساء من القاهرة", "قنوات عربية | أخبار ورياضة ووثائقيات")

    private fun check(scale: Float, lines: Int) {
        val last = HashMap<String, TextLayoutResult>()
        val tries = HashMap<String, Int>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                Column {
                    for (name in names) for (w in 24..240 step 8) Box(Modifier.width(w.dp)) {
                        val key = "$w $name"
                        Text(name, fontFamily = Sans, fontSize = 13.sp, maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = {
                            last[key] = it
                            tries[key] = (tries[key] ?: 0) + 1
                        })
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(names.size * 28, last.size)
        for ((key, r) in last) {
            val l = r.lineCount - 1
            val text = r.layoutInput.text.text
            assertTrue("$key: starts at ${r.getLineLeft(l)}", r.getLineLeft(l) >= 0f || text.length < 4)
            assertTrue("$key: tried ${tries[key]} times", tries.getValue(key) < 60)
            val dots = text.indexOf('…')
            if (dots > 2) assertTrue("$key: the dots are on the left", r.getBoundingBox(dots).left <= r.getBoundingBox(r.getLineStart(l)).left)
        }
        println("ARABIC scale $scale lines $lines: tries at most ${tries.values.max()}, on average ${tries.values.average()}")
    }

    @Test fun oneLine() = check(1f, 1)

    @Test fun oneLineLarge() = check(1.5f, 1)

    @Test fun twoLines() = check(1f, 2)

    /** Wider again (the screen turned): the whole name is back. */
    @Test
    fun widerAgain() {
        var width by mutableStateOf(60)
        var last: TextLayoutResult? = null
        compose.setContent { Box(Modifier.width(width.dp)) { Text(names[0], fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { last = it }) } }
        compose.waitForIdle()
        width = 400
        compose.waitForIdle()
        assertEquals(names[0], last!!.layoutInput.text.text)
    }
}
