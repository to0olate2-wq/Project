package app.falak.player.screens

import app.falak.player.data.Account
import app.falak.player.data.AccountStore
import app.falak.player.data.Accounts
import app.falak.player.data.Playlist
import app.falak.player.data.PlaylistNotes
import app.falak.player.data.SourceType
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.manageOpenForTest
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (8.92) Two more playlists beside the sample one: an Xtream ending in 3 days and an M3U link. */
internal fun morePlaylists(vm: LibraryViewModel) {
    val app: app.falak.player.FalakApp = androidx.test.core.app.ApplicationProvider.getApplicationContext()
    val x = Playlist("x2", "Falcon IPTV", SourceType.XTREAM, "http://127.0.0.1:1", username = "u", password = "p")
    val m = Playlist("m3", "Family links", SourceType.M3U_URL, "http://127.0.0.1:1/list.m3u")
    AccountStore.put(
        app, x.id,
        Account(status = "Active", expires = System.currentTimeMillis() + 3 * 86_400_000L, checkedAt = System.currentTimeMillis(), who = Accounts.owner(x)),
    )
    app.repo.update { s -> s.copy(playlists = s.playlists + x + m) }
    // (8.93) What they held when last open; the M3U link's last update failed.
    PlaylistNotes.counts(app, x.id, 12_480, 61_300, 9_800)
    PlaylistNotes.counts(app, m.id, 840, 0, 0)
    PlaylistNotes.failed(app, m.id)
    vm.section = Section.HOME
}

/** The TV: the menu's Playlists icon, the switcher panel on the right, "Which playlist?" and the setting. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPlaylistSwitchScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvPlaylistSwitch() = mainScreens("tv") { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "cinema") }
            morePlaylists(vm)
            shoot("tv-pl-1-menu")
            vm.switcherOpen = true
            shoot("tv-pl-2-switcher")
            vm.switcherOpen = false
            vm.choosingPlaylist = true
            shoot("tv-pl-3-which")
            vm.choosingPlaylist = false
            vm.screen = Screen.SETTINGS
            vm.settingsPage = SettingsPage.APPEARANCE
            vm.updateSettings { it.copy(openWith = "this", openWithId = "x2") }
            shoot("tv-pl-4-setting")
            manageOpenForTest = "x2"
            vm.settingsPage = SettingsPage.MY_PLAYLISTS
            shoot("tv-pl-5-manage")
        } finally {
            manageOpenForTest = null
            vm.switcherOpen = false
            vm.choosingPlaylist = false
        }
    }
}

/** The phone: the playlist's name beside the picture, the sheet from the bottom and "Which playlist?". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePlaylistSwitchScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phonePlaylistSwitch() = mainScreens("phone", profiles = listOf("Sara")) { vm, shoot ->
        try {
            vm.updateSettings { it.copy(appLook = "cinema") }
            vm.choosingProfile = false
            morePlaylists(vm)
            shoot("phone-pl-1-home")
            vm.switcherOpen = true
            shoot("phone-pl-2-sheet")
            vm.switcherOpen = false
            vm.choosingPlaylist = true
            shoot("phone-pl-3-which")
            vm.choosingPlaylist = false
            manageOpenForTest = "x2"
            vm.screen = Screen.SETTINGS
            vm.settingsPage = SettingsPage.MY_PLAYLISTS
            shoot("phone-pl-5-manage")
        } finally {
            manageOpenForTest = null
            vm.switcherOpen = false
            vm.choosingPlaylist = false
        }
    }
}

/** The setting in Look & start (a tall phone, so the "When the app opens" part is on the picture). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePlaylistSettingScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_TALL)
    fun phonePlaylistSetting() = mainScreens("phone") { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "cinema", openWith = "this", openWithId = "x2") }
        morePlaylists(vm)
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.APPEARANCE
        shoot("phone-pl-4-setting")
    }
}
