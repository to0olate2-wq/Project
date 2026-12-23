package app.falak.player.screens

import app.falak.player.data.Channel
import app.falak.player.data.HandItem
import app.falak.player.data.HandProgram
import app.falak.player.data.Kind
import app.falak.player.data.LinkAnswer
import app.falak.player.data.NowState
import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.Screen
import app.falak.player.ui.SecondScreenTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 8.42: the player's buttons (phone: one row of labelled buttons, the tools grouped at the top
 * right), "Back in…" counting down with "On TV" beside it, and "Still watching?".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneHopScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phoneHop() {
        playerSteps(tv = false) { player, shoot ->
            shoot("phone-player-controls")
            val (hop, hand) = player.previewHop()
            settle()
            check(hop.startsWith("Back in 12 min")) { "The hop button says \"$hop\"" }
            check(hand == "On TV") { "The hand-off button says \"$hand\"" }
            shoot("phone-player-hop")
            check(player.askStillWatchingForTest()) { "\"Still watching?\" didn't ask" }
            settle()
            shoot("phone-player-still-watching")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvHopScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvHop() {
        playerSteps(tv = true) { player, shoot ->
            val (hop, hand) = player.previewHop()
            settle()
            check(hop.startsWith("Back in")) { "The hop button says \"$hop\"" }
            check(hand == "On phone") { "The hand-off button says \"$hand\"" }
            shoot("tv-player-hop")
        }
    }
}

/** The phone as the linked TV's second screen: a live channel with now and next, and the remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSecondScreenScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSecondScreen() {
        val now = System.currentTimeMillis()
        SecondScreenTest.devices = listOf("Living room TV" to "192.168.1.20:4000")
        SecondScreenTest.answer = LinkAnswer(
            ok = true,
            device = "Living room TV",
            now = NowState(
                item = HandItem("sample", Channel("live-1", "Pulse Sports 1 HD", "Sports", "http://example.invalid/1.ts", logo = "file://" + java.io.File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "sample/logo-pulse.sports.1.hd.png").path, kind = Kind.LIVE)),
                now = HandProgram(now - 50 * 60_000L, now + 40 * 60_000L, "Alpine Tour: Live", "The second run of the men's giant slalom."),
                next = HandProgram(now + 40 * 60_000L, now + 100 * 60_000L, "Sports Tonight", "Results and interviews."),
            ),
        )
        try {
            mainScreens("phone", linked = true) { vm, shoot ->
                vm.screen = Screen.MORE
                waitFor { vm.screen == Screen.MORE }
                shoot("phone-second-screen")
            }
        } finally {
            SecondScreenTest.answer = null
            SecondScreenTest.devices = emptyList()
        }
    }
}
