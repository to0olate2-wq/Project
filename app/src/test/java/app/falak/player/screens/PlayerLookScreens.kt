package app.falak.player.screens

import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 8.71: the new player: its controls, the page while paused and the lists in the panel on the right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPlayerFilmLookScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvPlayerFilmLook() = playerSteps(tv = true, live = false) { player, shoot ->
        settle()
        shoot("tv-pl-1-film-controls")
        player.previewPaused()
        settle()
        shoot("tv-pl-2-film-paused")
        player.previewDrawer("subs")
        settle()
        shoot("tv-pl-3-subtitles")
        player.previewDrawer("speed")
        settle()
        shoot("tv-pl-4-speed")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPlayerLiveLookScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvPlayerLiveLook() = playerSteps(tv = true) { player, shoot ->
        settle()
        shoot("tv-pl-5-live-controls")
        player.previewPaused()
        settle()
        shoot("tv-pl-6-live-paused")
        player.previewDrawer("audio")
        settle()
        shoot("tv-pl-7-audio")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePlayerLookScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phonePlayerLook() = playerSteps(tv = false, live = false) { player, shoot ->
        settle()
        shoot("phone-pl-1-film-controls")
        player.previewDrawer("size")
        settle()
        shoot("phone-pl-2-size")
        player.previewDrawer("timing")
        settle()
        shoot("phone-pl-3-subtitle-timing")
    }
}
