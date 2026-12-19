package app.falak.player.screens

import app.falak.player.screens.ScreenshotBase.Companion.TV
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 9.6: ▲ held on a live channel opens the channel list instead of opening a channel at every repeat. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvHoldChannelKeyScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvHoldUp() = playerSteps(tv = true) { player, shoot ->
        val fault = player.holdUpForTest()
        check(fault.isEmpty()) { fault }
        settle()
        shoot("tv-hold-up-channel-list")
    }
}
