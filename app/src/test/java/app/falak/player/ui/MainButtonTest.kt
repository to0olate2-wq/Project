package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (11.2) The white pill and the buttons beside it under a TV's remote, drawn: where the remote is shows on each of them. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class MainButtonTest {
    @get:Rule val compose = createComposeRule()

    private var view: android.view.View? = null

    private fun draw(name: String): android.graphics.Bitmap {
        compose.waitForIdle()
        val v = view!!.rootView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        val dir = File(System.getProperty("screens.dir") ?: "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    private fun press() {
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
    }

    private fun row(theme: String, scale: Float) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val first = FocusRequester()
        compose.setContent {
            val input = LocalInputModeManager.current
            view = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                FalakTheme(dark = theme == "dark", layout = "tv") {
                    Column(Modifier.background(Ink).padding(24.dp).width(860.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PaperButton("Resume 20:00", Icons.Filled.PlayArrow, Modifier.focusRequester(first)) {}
                            GhostButton("Start over", Icons.Filled.Refresh) {}
                            GlassButton(null, Icons.Outlined.Info, label = "More info") {}
                            GlassButton(null, Icons.Filled.FavoriteBorder, label = "My list") {}
                        }
                    }
                }
            }
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
        }
        // (As the pages do: the remote is put on the main button a moment after it is there.)
        compose.waitForIdle()
        compose.runOnUiThread { first.requestFocus() }
        compose.waitForIdle()
        val name = "buttons-$theme-${(scale * 10).toInt()}"
        compose.onNodeWithText("Resume 20:00").assertIsFocused()
        val on = draw("$name-1-main")
        val b = compose.onNodeWithText("Resume 20:00").getBoundsInRoot()
        press()
        compose.onNodeWithText("Start over").assertIsFocused()
        val off = draw("$name-2-beside")
        press()
        draw("$name-3-round")
        // Just above the middle of the main button: its ring, only while the remote is on it.
        val x = ((b.left + b.right).value / 2 * 2).toInt()
        val y = ((b.top - 4.5.dp).value * 2).toInt()
        assertTrue("$name: no ring on the main button", on.getPixel(x, y) != off.getPixel(x, y))
    }

    @Test fun dark() = row("dark", 1f)

    @Test fun light() = row("light", 1f)

    @Test fun largeText() = row("dark", 1.3f)
}
