package app.falak.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * (11.4) The outline of what the remote is on, drawn on something squeezed to nothing: a window the keyboard comes up over
 * does that for a moment, and the app stopped with "Width and height must be greater than or equal to zero" (from 11.2).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class FocusOutlineTest {
    @get:Rule val compose = createComposeRule()

    @Test fun squeezedToNothing() {
        var view: android.view.View? = null
        compose.setContent {
            view = LocalView.current
            Column {
                for (height in listOf(40.dp, 2.dp, 1.dp, 0.5.dp)) {
                    Box(Modifier.size(80.dp, height).focusOutline(RoundedCornerShape(12.dp), Color.White) { 1f })
                }
            }
        }
        compose.waitForIdle()
        val v = view!!.rootView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        // The first is still outlined: its left edge, halfway down (xhdpi: 2 pixels to a dp).
        assertTrue("no outline on the first", bmp.getPixel(1, 40) == android.graphics.Color.WHITE)
    }
}
