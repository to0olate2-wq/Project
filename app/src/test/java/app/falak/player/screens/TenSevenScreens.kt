package app.falak.player.screens

import app.falak.player.data.PlayerButtons
import app.falak.player.repo
import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.SettingsTarget
import app.falak.player.ui.applyButtonChoice
import app.falak.player.ui.choicePanelForTest
import app.falak.player.ui.settingsQueryForTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (10.7) A phone on its side: the bar's own tabs at the left, your picture over them, the circles at the right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSideScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phoneSide() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        settle()
        shoot("t7-side-1-home")
        vm.section = Section.LIVE
        settle()
        shoot("t7-side-2-live")
        vm.screen = Screen.MORE
        settle()
        shoot("t7-side-3-more")
        vm.updateSettings { it.copy(cinemaTabs = listOf("home", "live", "guide", "movies", "series", "favorites", "more")) }
        vm.screen = Screen.SETTINGS
        settle()
        shoot("t7-side-4-seven-settings")
    }
}

/** (10.7) Classic's Live TV on a phone's side: the picture left, the groups right, and they scroll. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneClassicSideScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phoneClassicSide() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.LIVE
        settle()
        shoot("t7-classic-1-groups")
        swipeUp(x = 0.8f)
        shoot("t7-classic-2-groups-swiped")
        vm.group = ALL_FILTER
        settle()
        shoot("t7-classic-3-all")
    }
}

/** (10.7) A phone's Settings: one line each, the choices in a sheet, the search. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsLinesScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSettingsLines() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        vm.screen = Screen.SETTINGS
        vm.settingsPage = null
        settle()
        shoot("t7-set-1-hub")
        vm.settingsPage = SettingsPage.APPEARANCE
        settle()
        shoot("t7-set-2-look")
        vm.settingsPage = SettingsPage.PLAYBACK
        settle()
        shoot("t7-set-3-player")
        vm.settingsPage = SettingsPage.PLAYER_BUTTONS
        vm.updateSettings { it.copy(playerButtonsOff = listOf(PlayerButtons.TWO, PlayerButtons.HOP)) }
        settle()
        shoot("t7-set-4-buttons")
        choicePanelForTest = "Look"
        vm.settingsPage = SettingsPage.APPEARANCE
        settle()
        shoot("t7-set-5-look-sheet")
        shoot("t7-set-5-look-sheet")
        choicePanelForTest = null
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsChoiceScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSettingsChoice() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        choicePanelForTest = "Video player"
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.PLAYBACK
        settle()
        shoot("t7-set-6-choices")
        shoot("t7-set-6-choices")
        choicePanelForTest = null
    }
}

/** (10.7) The search of the settings, and the setting it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsSearchScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSettingsSearch() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        settingsQueryForTest = "subtitle"
        vm.screen = Screen.SETTINGS
        vm.settingsPage = null
        settle()
        shoot("t7-set-7-search")
        settingsQueryForTest = null
        vm.screen = Screen.LIBRARY
        settle()
        vm.openSettingsAt(SettingsTarget(SettingsPage.PLAYLISTS, "row:Tell me what's new", "Tell me what's new"))
        repeat(40) { drawFrame() }
        shoot("t7-set-8-found")
        assertEquals("row:Tell me what's new", vm.settingsLinkReached)
    }
}

/** (10.7) TV: the Player buttons page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPlayerButtonsScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvPlayerButtons() = mainScreens("tv", look = "cinema", watching = true) { vm, shoot ->
        vm.updateSettings { it.copy(playerButtonsOff = listOf(PlayerButtons.TWO, PlayerButtons.HOP, PlayerButtons.SEARCH)) }
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.PLAYER_BUTTONS
        settle()
        shoot("t7-tv-1-buttons")
        vm.settingsPage = SettingsPage.RECORDINGS
        settle()
        shoot("t7-tv-2-recordings")
    }
}

/** (10.7) The player with some of its buttons turned off. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvFewerButtonsScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvFewerButtons() = playerSteps(tv = true, live = false) { player, shoot ->
        settle()
        shoot("t7-pl-1-all")
        player.repo.updateSettings { it.copy(playerButtonsOff = listOf(PlayerButtons.SEARCH, PlayerButtons.SLEEP, PlayerButtons.RESTART)) }
        settle()
        player.applyButtonChoice()
        player.playerView.showController()
        settle()
        shoot("t7-pl-2-fewer")
        player.previewDrawer("size")
        settle()
        shoot("t7-pl-3-size")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneFewerButtonsScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneFewerButtons() = playerSteps(tv = false, live = false) { player, shoot ->
        player.repo.updateSettings { it.copy(playerButtonsOff = listOf(PlayerButtons.HOME, PlayerButtons.LOCK, PlayerButtons.SLEEP)) }
        settle()
        player.applyButtonChoice()
        player.playerView.showController()
        settle()
        shoot("t7-pl-4-phone-fewer")
        player.previewDrawer("speed")
        settle()
        shoot("t7-pl-5-phone-upright-speed")
    }
}
