package app.falak.player.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * (8.74) At start Android put the remote on the top menu's Search icon (the icon nearest the middle). Until a key
 * is pressed in the menu, the remote landing there goes to the open section; after that, wherever it is sent.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class MenuFirstFocusTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theFirstVisitToTheMenuLandsOnTheOpenSection() {
        resetMenuFirstFocusForTest()
        compose.setContent {
            val home = remember { FocusRequester() }
            val start = remember { MenuStartFocus() }
            Row(Modifier.firstFocusOnSection(home, start)) {
                Row(Modifier.menuSections(start)) {
                    Box(Modifier.size(40.dp).focusRequester(home).focusable().testTag("home"))
                    Box(Modifier.size(40.dp).focusable().testTag("live"))
                }
                Box(Modifier.size(40.dp).focusable().testTag("search"))
            }
        }
        // Where Android put it by itself.
        compose.onNodeWithTag("search").requestFocus()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("home").assertIsFocused()
        compose.onNodeWithTag("search").assertIsNotFocused()
        // Once a key is pressed in the menu, the remote goes where it is sent.
        compose.onNodeWithTag("home").performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag("search").requestFocus()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("search").assertIsFocused()
    }
}
