package app.falak.player.screens

import app.falak.player.data.Profile
import app.falak.player.ui.GridPanel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.gridPanelForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * (9.8) The Grid look on a TV: Live TV opens on the guide (no menu along the top), Left opens the groups, Left again
 * the menu beside them; Films as categories beside the posters; and the Look setting with three looks.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGridScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvGrid() = mainScreens("tv", watching = true) { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "grid") }
            classicFocusedForTest = vm.index.live.getOrNull(1)?.id
            vm.section = Section.HOME
            shoot("tv-grid-1-live")
            shoot("tv-grid-1-live")
            gridPanelForTest = GridPanel.GROUPS
            shoot("tv-grid-2-groups")
            gridPanelForTest = GridPanel.MENU
            shoot("tv-grid-3-menu")
            gridPanelForTest = GridPanel.NONE
            vm.section = Section.MOVIES
            shoot("tv-grid-4-films")
            shoot("tv-grid-4-films")
            vm.section = Section.SERIES
            shoot("tv-grid-5-series")
            // (11.3) Favorites: the time, and Grid's menu over it (there was no way out); "Who's watching?" with profiles.
            vm.openSection(Section.FAVORITES)
            shoot("tv-grid-7-favorites")
            app.repo.update(stamp = false) { it.copy(profiles = listOf(Profile("p0", "Sara", color = 0)), settings = it.settings.copy(profilesOn = true)) }
            gridPanelForTest = GridPanel.MENU
            shoot("tv-grid-8-favorites-menu")
            // The menu arranged with everything: it scrolls.
            vm.updateSettings { it.copy(cinemaMenu = listOf("live", "movies", "series", "favorites", "recent", "sports", "search", "guide", "news", "update", "settings")) }
            shoot("tv-grid-9-menu-arranged")
            vm.updateSettings { it.copy(cinemaMenu = emptyList(), profilesOn = false) }
            gridPanelForTest = GridPanel.NONE
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.screen = Screen.SETTINGS
            shoot("tv-grid-6-look")
        } finally {
            gridPanelForTest = GridPanel.NONE
            classicFocusedForTest = null
            vm.updateSettings { it.copy(appLook = "cinema") }
        }
    }
}
