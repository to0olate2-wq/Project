package app.falak.player.ui

import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * (11.9, the owner: Back from a live channel, and the one on Home played with it) One small picture at a time: a page's
 * own, or what was left playing small in the corner.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SmallPictureTest {
    @get:Rule val compose = createComposeRule()

    private fun ch(id: String) = Channel(id = id, name = id, group = "G", url = "http://x/$id", kind = Kind.LIVE)
    private val a = ch("a")
    private val b = ch("b")

    private var on by mutableStateOf<Channel?>(a)
    private var active by mutableStateOf(true)
    private var shown: Channel? = null

    @Before @After
    fun nothingPlays() {
        MiniPlayerState.close()
        NavKeys.lastAt = 0L
    }

    private fun page(waits: Boolean, tv: Boolean = true) = compose.setContent {
        CompositionLocalProvider(LocalIsTv provides tv) {
            val playing by rememberSmallPicture(on, active, 1_200L, waits)
            shown = playing
        }
    }

    private fun later(ms: Long = 1_500L) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    /** Back from the player on [c]: it is left playing small in the corner. */
    private fun backFrom(c: Channel) {
        compose.runOnUiThread { MiniPlayerState.show(listOf(c), 0, "", null) }
        compose.waitForIdle()
    }

    private fun remoteTo(c: Channel) {
        compose.runOnUiThread {
            NavKeys.lastAt = SystemClock.uptimeMillis() + 1
            on = c
        }
        compose.waitForIdle()
    }

    @Test
    fun homeWaitsUntilTheCornersIsClosed() {
        page(waits = true)
        later()
        assertEquals("a", shown?.id)
        backFrom(b)
        assertNull("Home's picture beside the channel just left", shown)
        // The channel watched last is Home's from now on: still not beside it.
        compose.runOnUiThread { on = b }
        later(5_000)
        assertNull(shown)
        assertNotNull(MiniPlayerState.request.value)
        compose.runOnUiThread { MiniPlayerState.close() }
        later()
        assertEquals("b", shown?.id)
    }

    @Test
    fun aListTakesOverOnceTheRemoteMovesOn() {
        page(waits = false)
        later()
        backFrom(b)
        later(5_000)
        assertNull("the list's picture came back by itself", shown)
        assertNotNull(MiniPlayerState.request.value)
        // The list goes to the channel watched last by itself: that is no pick.
        compose.runOnUiThread { on = b }
        later(5_000)
        assertNull(shown)
        remoteTo(ch("c"))
        later()
        assertEquals("c", shown?.id)
        assertNull("the corner's went on beside it", MiniPlayerState.request.value)
    }

    @Test
    fun sameChannelLeftAndOnHome() {
        page(waits = true)
        later()
        backFrom(a)
        later(5_000)
        assertNull("the same channel twice", shown)
    }

    @Test
    fun notActiveNothingPlays() {
        page(waits = false)
        later()
        compose.runOnUiThread { active = false }
        compose.waitForIdle()
        assertNull(shown)
    }
}
