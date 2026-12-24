package app.falak.player.screens

import app.falak.player.data.Kind
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.arrangeBarForTest
import app.falak.player.ui.arrangeMenuForTest
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.ALL_FILTER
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
            // (8.75) Classic's own Home; (11.3) under it, as it was, the rows of Cinema's Home.
            vm.togglePin(Kind.LIVE, "Music")
            vm.section = Section.HOME
            shoot("tv-classic-0-home")
            shoot("tv-classic-0-home")
            vm.marqueeStateFor(Section.HOME).requestScrollToItem(1)
            shoot("tv-classic-0b-home-rows")
            shoot("tv-classic-0b-home-rows")
            vm.section = Section.LIVE
            // 8.61: Live TV opens on its groups; a group shows its channels with their programmes.
            shoot("tv-classic-1-groups")
            shoot("tv-classic-1-groups")
            classicFocusedForTest = vm.index.live.getOrNull(1)?.id
            vm.group = ALL_FILTER
            shoot("tv-classic-2-live")
            shoot("tv-classic-2-live")
            vm.section = Section.MOVIES
            // (8.76) Films open on their front page of rows, as in the other looks; "All" is the list.
            vm.group = null
            shoot("tv-classic-3-films-front")
            shoot("tv-classic-3-films-front")
            vm.group = ALL_FILTER
            shoot("tv-classic-3-films")
            shoot("tv-classic-3-films")
            // (11.3) A category behind the PIN: a lock in place of its count.
            vm.updateSettings { it.copy(pin = "1234", lockedGroups = mapOf(vm.playlist!!.id to listOf(vm.index.movies.first { m -> m.group != "Drama" }.group))) }
            shoot("tv-classic-3b-films-locked")
            vm.updateSettings { it.copy(pin = "", lockedGroups = emptyMap()) }
            // (11.3) A channel that didn't work: left out of the list, and said so.
            vm.section = Section.LIVE
            vm.group = "Kids"
            val gone = vm.index.live.first { it.group == "Kids" }
            app.repo.update(stamp = false) { it.copy(dead = mapOf(vm.playlist!!.id to mapOf(gone.id to System.currentTimeMillis()))) }
            shoot("tv-classic-2b-one-hidden")
            app.repo.forgetDead()
            vm.group = ALL_FILTER
            vm.section = Section.SERIES
            shoot("tv-classic-4-series")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            shoot("tv-classic-5-look")
            // (8.77) Classic's menu arranged: Films first, the guide among the tools.
            vm.updateSettings { it.copy(classicMenu = listOf("movies", "live", "series", "search", "guide", "settings")) }
            vm.screen = Screen.LIBRARY
            vm.section = Section.MOVIES
            shoot("tv-classic-6-menu")
            arrangeMenuForTest = true
            shoot("tv-classic-7-arrange")
            shoot("tv-classic-7-arrange")
        } finally {
            arrangeMenuForTest = false
            vm.updateSettings { it.copy(classicMenu = emptyList()) }
            classicFocusedForTest = null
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
            shoot("phone-classic-1-groups")
            shoot("phone-classic-1-groups")
            vm.group = ALL_FILTER
            shoot("phone-classic-2-live")
            vm.section = Section.MOVIES
            vm.group = null
            shoot("phone-classic-3-films")
            shoot("phone-classic-3-films")
            // (8.75) Classic's own Home on a phone.
            vm.section = Section.HOME
            shoot("phone-classic-4-home")
            shoot("phone-classic-4-home")
            // (11.3) Further down: the rows of Cinema's Home (1 the picture, then the two lists' lines).
            vm.marqueeStateFor(Section.HOME).requestScrollToItem(7)
            shoot("phone-classic-4b-home-rows")
            shoot("phone-classic-4b-home-rows")
            // (8.76) Classic's bar can be arranged too.
            arrangeBarForTest = true
            shoot("phone-classic-5-arrange")
        } finally {
            arrangeBarForTest = false
        }
    }
}
