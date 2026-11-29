package app.falak.player.screens

import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.classicGroupsForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Classic look on a TV (8.60, TiviMate-like): the rail, Live TV as the picture and what's on above the
 * channels' programmes, the groups panel, Films as categories beside the grid, and the Look setting.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvClassicScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvClassic() = mainScreens("tv", watching = true) { vm, shoot ->
        try {
            app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
            vm.updateSettings { it.copy(appLook = "classic") }
            vm.section = Section.LIVE
            classicFocusedForTest = vm.index.live.getOrNull(1)?.id
            shoot("tv-classic-1-live")
            shoot("tv-classic-1-live")
            classicGroupsForTest = true
            shoot("tv-classic-2-groups")
            classicGroupsForTest = false
            vm.section = Section.MOVIES
            shoot("tv-classic-3-films")
            shoot("tv-classic-3-films")
            vm.section = Section.SERIES
            shoot("tv-classic-4-series")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            shoot("tv-classic-5-look")
        } finally {
            classicFocusedForTest = null
            classicGroupsForTest = false
        }
    }
}

/** The Classic look on a phone: TV / TV guide / Films / Series / More, Live TV under the picture, the groups panel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneClassicScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneClassic() = mainScreens("phone", watching = true) { vm, shoot ->
        try {
            app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
            vm.updateSettings { it.copy(appLook = "classic") }
            vm.section = Section.LIVE
            shoot("phone-classic-1-live")
            shoot("phone-classic-1-live")
            classicGroupsForTest = true
            shoot("phone-classic-2-groups")
            classicGroupsForTest = false
            vm.section = Section.MOVIES
            shoot("phone-classic-3-films")
        } finally {
            classicGroupsForTest = false
        }
    }
}
