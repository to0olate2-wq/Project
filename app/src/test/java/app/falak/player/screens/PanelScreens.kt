package app.falak.player.screens

import app.falak.player.ui.Section
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A TV (8.14, the Cinema panel since 9.7): the top of the page shows the card the remote is on (set here as the
 * remote would), the featured titles before it is on one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPanelScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvPanel() = mainScreens("tv", watching = true) { vm, shoot ->
        shoot("tv-70-panel-featured")
        vm.spotlight[Section.HOME] = vm.index.live.first()
        shoot("tv-71-panel-channel")
        vm.spotlight[Section.HOME] = vm.index.movies.first()
        shoot("tv-72-panel-film")
        vm.section = Section.SERIES
        shoot("tv-74-panel-series")
    }
}

/** Phones, Live TV: the bar under the list that plays the channel watched last (8.15). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneResumeBarScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneResumeBar() = mainScreens("phone", watching = true) { vm, shoot ->
        app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
        vm.section = Section.LIVE
        shoot("phone-75-live-resume-bar")
    }
}
