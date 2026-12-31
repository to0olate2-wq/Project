package app.falak.player.screens

import app.falak.player.ui.GridPanel
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.gridPanelForTest
import app.falak.player.ui.groupFinderOpen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (12.1) The Glass look on a TV: Live TV over the channel, its groups, Films and a category, Home, and the Look setting. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGlassScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvGlass() = mainScreens("tv", look = "cinema", watching = true) { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "glass") }
            settle()
            shoot("tv-glass-1-home")
            shoot("tv-glass-1-home")
            classicFocusedForTest = vm.index.live.getOrNull(1)?.id
            vm.openSection(Section.LIVE)
            settle()
            shoot("tv-glass-2-live")
            shoot("tv-glass-2-live")
            gridPanelForTest = GridPanel.GROUPS
            shoot("tv-glass-3-groups")
            gridPanelForTest = GridPanel.NONE
            vm.openSection(Section.MOVIES)
            settle()
            shoot("tv-glass-4-films")
            shoot("tv-glass-4-films")
            category(vm)
            settle()
            shoot("tv-glass-5-category")
            shoot("tv-glass-5-category")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            settle()
            shoot("tv-glass-6-look")
        } finally {
            gridPanelForTest = GridPanel.NONE
            classicFocusedForTest = null
            vm.updateSettings { it.copy(appLook = "cinema") }
        }
    }
}

private fun category(vm: LibraryViewModel) {
    vm.openGroup(Section.MOVIES, vm.index.groupsOf(app.falak.player.data.Kind.MOVIE).maxBy { it.value.size }.key)
}

/** A phone's pages in the Glass look. */
abstract class GlassPages : ScreenshotBase() {
    protected fun glass(vm: LibraryViewModel, shoot: (String) -> Unit, name: String) {
        try {
            vm.updateSettings { it.copy(appLook = "glass") }
            settle()
            shoot("$name-glass-1-home")
            shoot("$name-glass-1-home")
            vm.openSection(Section.LIVE)
            settle()
            shoot("$name-glass-2-live")
            shoot("$name-glass-2-live")
            groupFinderOpen = true
            shoot("$name-glass-3-groups")
            groupFinderOpen = false
            vm.openSection(Section.MOVIES)
            settle()
            shoot("$name-glass-4-films")
            shoot("$name-glass-4-films")
            category(vm)
            settle()
            shoot("$name-glass-5-category")
            shoot("$name-glass-5-category")
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            settle()
            shoot("$name-glass-6-look")
        } finally {
            groupFinderOpen = false
            vm.updateSettings { it.copy(appLook = "cinema") }
        }
    }
}

/** (12.1) The Glass look on a phone: Live TV as one page, Films with their tabs, Home. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneGlassScreens : GlassPages() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneGlass() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot -> glass(vm, shoot, "phone") }
}

/** The same on its side. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSideGlassScreens : GlassPages() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_LAND)
    fun phoneSideGlass() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot -> glass(vm, shoot, "side") }
}

/** By day, on a small phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneDayGlassScreens : GlassPages() {
    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun phoneDayGlass() = mainScreens("phone", theme = "light", look = "cinema", watching = true) { vm, shoot -> glass(vm, shoot, "day") }
}
