package app.falak.player.screens

import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.arrangeMenuForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * (9.7) The two looks on a TV: the Look setting (Cinema, Classic), the menu as it comes (Recently watched,
 * Recordings, What's new and Update left out), an arranged menu and the "Arrange the menu" window with them offered.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLookScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvLooks() = mainScreens("tv", watching = true) { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "cinema") }
            vm.section = Section.HOME
            shoot("tv-look-1-menu")
            shoot("tv-look-1-menu")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            shoot("tv-look-2-setting")
            vm.settingsPage = SettingsPage.ABOUT
            shoot("tv-look-3-about")
            // (8.77) The menu arranged: Live TV first, Home after it, Movies, then Search and Settings only.
            vm.updateSettings { it.copy(cinemaMenu = listOf("live", "home", "movies", "search", "settings")) }
            vm.screen = Screen.LIBRARY
            vm.section = Section.HOME
            shoot("tv-look-4-arranged")
            arrangeMenuForTest = true
            shoot("tv-look-5-arrange")
            shoot("tv-look-5-arrange")
        } finally {
            arrangeMenuForTest = false
            vm.updateSettings { it.copy(cinemaMenu = emptyList()) }
        }
    }
}

/** The Classic look on a TV with the menu along the top (8.73). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvClassicTopScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvClassicTop() = mainScreens("tv", watching = true) { vm, shoot ->
        app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.LIVE
        shoot("tv-classictop-1-groups")
        shoot("tv-classictop-1-groups")
        vm.section = Section.MOVIES
        shoot("tv-classictop-2-films")
        shoot("tv-classictop-2-films")
        // (8.75) Classic's own Home: the channel watched last, your channels, Continue watching.
        vm.section = Section.HOME
        shoot("tv-classictop-3-home")
        shoot("tv-classictop-3-home")
        vm.section = Section.SERIES
        shoot("tv-classictop-4-series")
    }
}
