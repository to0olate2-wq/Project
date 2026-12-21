package app.falak.player.screens

import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.choicePanelForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (10.5) TV Settings: the tiles, a page of one-line settings, and a setting's choices panel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSettingsTilesScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvSettingsTiles() = mainScreens("tv", look = "cinema", watching = true) { vm, shoot ->
        vm.screen = Screen.SETTINGS
        vm.settingsPage = null
        settle()
        shoot("ten5-1-tiles")
        vm.settingsPage = SettingsPage.PLAYBACK
        settle()
        shoot("ten5-2-player-page")
        choicePanelForTest = "Video player"
        vm.settingsPage = SettingsPage.APPEARANCE
        settle()
        vm.settingsPage = SettingsPage.PLAYBACK
        settle()
        shoot("ten5-3-choices")
        shoot("ten5-3-choices")
        choicePanelForTest = null
        vm.settingsPage = SettingsPage.SUBTITLE_STYLE
        settle()
        shoot("ten5-4-subtitle-style")
    }
}
