package app.falak.player.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * (8.74) A device in Arabic mirrored every page (the groups went to the right while Left still meant "the
 * groups"). The app is in English: its pages stay left to right whatever the device's language.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-port", application = android.app.Application::class)
class LeftToRightTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun pagesStayLeftToRightOnAnArabicDevice() {
        var direction: LayoutDirection? = null
        compose.setContent {
            FalakTheme {
                direction = LocalLayoutDirection.current
                Row {
                    Box(Modifier.size(40.dp).testTag("first"))
                    Box(Modifier.size(40.dp).testTag("second"))
                }
            }
        }
        compose.waitForIdle()
        assertEquals(LayoutDirection.Ltr, direction)
        val first = compose.onNodeWithTag("first").getBoundsInRoot()
        val second = compose.onNodeWithTag("second").getBoundsInRoot()
        assertTrue("the first item of a row is on the left", first.left < second.left)
    }

    @Test
    fun theAppDoesNotAskForMirroredViews() {
        // The player's own screens (Views) follow the manifest's supportsRtl.
        val info = ApplicationProvider.getApplicationContext<android.content.Context>().applicationInfo
        assertEquals(0, info.flags and ApplicationInfo.FLAG_SUPPORTS_RTL)
    }
}
