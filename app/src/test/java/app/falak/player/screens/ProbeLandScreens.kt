package app.falak.player.screens

import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A look at phones on their side (not a release test). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProbeLandCinema : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun probeCinema() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        settle(); shoot("probe-c-1-home")
        vm.section = Section.LIVE; settle(); shoot("probe-c-2-live")
        swipeUp(); shoot("probe-c-2b-live-swiped")
        vm.group = ALL_FILTER; settle(); shoot("probe-c-3-live-all")
        swipeUp(); shoot("probe-c-3b-live-all-swiped")
        vm.group = null; vm.section = Section.MOVIES; settle(); shoot("probe-c-4-films")
        vm.screen = Screen.SETTINGS; settle(); shoot("probe-c-5-settings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProbeLandClassic : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun probeClassic() = mainScreens("phone", look = "classic", watching = true) { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "classic") }
        settle(); shoot("probe-k-1-home")
        vm.section = Section.LIVE; settle(); shoot("probe-k-2-live")
        swipeUp(); shoot("probe-k-2b-live-swiped")
        vm.group = ALL_FILTER; settle(); shoot("probe-k-3-live-all")
        swipeUp(); shoot("probe-k-3b-live-all-swiped")
        vm.group = null; vm.section = Section.HOME; settle(); swipeUp(); shoot("probe-k-1b-home-swiped")
        vm.group = null; vm.section = Section.MOVIES; settle(); shoot("probe-k-4-films")
    }
}
