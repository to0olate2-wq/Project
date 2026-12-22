package app.falak.player.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import app.falak.player.data.AddonClient
import app.falak.player.data.AddonWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Stremio's Home with a TV's remote (10.8): down into the rows, the card named large above, a title and back to its card. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class StremioRemoteTest {
    @get:Rule val compose = createComposeRule()

    private fun metas(list: String) = (1..8).joinToString(",") { """{"id":"$list$it","type":"movie","name":"$list $it"}""" }
    private val answers = mapOf(
        "https://a.example/manifest.json" to """{"id":"a","name":"Lists","types":["movie"],"resources":["catalog"],"catalogs":[{"type":"movie","id":"x","name":"First"},{"type":"movie","id":"y","name":"Second"}]}""",
        "https://a.example/catalog/movie/x.json" to """{"metas":[${metas("x")}]}""",
        "https://a.example/catalog/movie/y.json" to """{"metas":[${metas("y")}]}""",
    )
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val text = answers[chain.request().url.toString()]
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (text == null) 404 else 200).message("")
            .body((text ?: "").toResponseBody("application/json".toMediaType())).build()
    }.build()
    private val m = AddonsModel(AddonClient(http), CoroutineScope(Dispatchers.Unconfined))

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    /** What waits a moment (the remote put on a card, a row sliding into place) has happened. */
    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(900)
        compose.waitForIdle()
    }

    @Test
    fun theRemoteGoesRound() {
        m.load(listOf("https://a.example"))
        val end = System.currentTimeMillis() + 10_000
        while (m.rows.size < 2 && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(2, m.rows.size)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val watch = listOf(AddonWatch("movie", "w1", "Half seen", "", "w1", pos = 10, dur = 100))
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            FalakTheme(layout = "tv") {
                StremioTheme {
                    // (As AddonsScreen: a title open takes Home's place.)
                    if (m.open == null) {
                        StremioHome(m, emptyList(), watch, onLeave = {}, onList = {}, onForget = {}, onReload = {}, listsNote = null, onAddLists = {})
                    }
                }
            }
        }
        settle()
        assertNull("The remote starts on the pages' names", m.spot)
        press(Key.DirectionDown)
        assertEquals("w1", m.spot?.id)
        press(Key.DirectionDown)
        assertTrue("On the first list: ${m.spot?.id}", m.spot!!.id.startsWith("x"))
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        val card = m.spot!!.id
        assertTrue("Along the first list: $card", card.startsWith("x") && card != "x1")
        press(Key.DirectionCenter)
        assertEquals(card, m.open?.id)
        m.spot = null
        m.closeItem()
        settle()
        assertEquals("Back on the card it was opened from", card, m.spot?.id)
        press(Key.DirectionDown)
        assertTrue("On the second list: ${m.spot?.id}", m.spot!!.id.startsWith("y"))
        // (More presses than rows: Up in the bar stays there.)
        repeat(8) { press(Key.DirectionUp) }
        compose.onNodeWithText("Home").assertIsFocused()
        // On the open page's name again (not the nearest word): Right rests on Films, and opens it.
        press(Key.DirectionRight)
        compose.onNodeWithText("Films").assertIsFocused()
        assertEquals(AddonsModel.Tab.FILMS, m.tab)
    }
}
