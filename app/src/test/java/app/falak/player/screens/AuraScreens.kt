package app.falak.player.screens

import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.arrangeBarForTest
import app.falak.player.ui.arrangeMenuForTest
import app.falak.player.ui.auraFocusedForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Aura look on a TV (8.73, the owner's pictures): the capsule menu with words, Home and Movies with the big
 * spaced title, Live TV as lists | channels | picture and what's next, its guide view, and the Look setting.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvAuraScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvAura() = mainScreens("tv", watching = true) { vm, shoot ->
        try {
            app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
            vm.updateSettings { it.copy(appLook = "aura") }
            vm.section = Section.HOME
            shoot("tv-aura-1-home")
            shoot("tv-aura-1-home")
            auraFocusedForTest = vm.index.live.getOrNull(1)?.id
            vm.section = Section.LIVE
            shoot("tv-aura-2-live")
            shoot("tv-aura-2-live")
            vm.auraGuide = true
            shoot("tv-aura-3-guide")
            shoot("tv-aura-3-guide")
            vm.auraGuide = false
            vm.section = Section.MOVIES
            shoot("tv-aura-4-movies")
            shoot("tv-aura-4-movies")
            vm.section = Section.SERIES
            shoot("tv-aura-5-series")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            shoot("tv-aura-6-look")
            // (8.77) The menu arranged: Live TV first, Home after it, Movies, then Search and Settings only.
            vm.updateSettings { it.copy(auraMenu = listOf("live", "home", "movies", "search", "settings")) }
            vm.screen = Screen.LIBRARY
            vm.section = Section.HOME
            shoot("tv-aura-7-menu")
            arrangeMenuForTest = true
            shoot("tv-aura-8-arrange")
            shoot("tv-aura-8-arrange")
        } finally {
            arrangeMenuForTest = false
            vm.updateSettings { it.copy(auraMenu = emptyList()) }
            auraFocusedForTest = null
            vm.auraGuide = false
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

/** The Aura look on a phone: the bar with names, and "Arrange tab bar". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneAuraScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneAura() = mainScreens("phone", watching = true) { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "aura", layout = "phone") }
            vm.section = Section.HOME
            shoot("phone-aura-1-home")
            shoot("phone-aura-1-home")
            vm.section = Section.LIVE
            shoot("phone-aura-2-live")
            arrangeBarForTest = true
            shoot("phone-aura-3-arrange")
            shoot("phone-aura-3-arrange")
        } finally {
            arrangeBarForTest = false
        }
    }
}
