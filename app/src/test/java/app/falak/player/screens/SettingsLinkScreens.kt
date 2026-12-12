package app.falak.player.screens

import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsLinks
import app.falak.player.ui.SettingsPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 8.99: a "Settings → …" hint's button opens Settings on that page, with the setting it names in view and lit
 * (on the TV, the remote resting on it), also one far down its page and one on a page opened from another.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSettingsLinkScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvSettingsLinks() = mainScreens("tv") { vm, shoot ->
        open(vm, ::settle, shoot, "Settings → Channels & TV guide → Show & hide groups", SettingsPage.PLAYLISTS, "groups")
        shoot("tv-settings-link-1-groups")
        open(vm, ::settle, shoot, "Settings → Devices & backup → Phone remote", SettingsPage.DEVICES, "remote")
        shoot("tv-settings-link-2-far-down")
        open(vm, ::settle, shoot, "Settings → Sound & subtitles → Subtitle style → In time with the speech", SettingsPage.SUBTITLE_STYLE, "inTime")
        shoot("tv-settings-link-3-subpage")
        open(vm, ::settle, shoot, "Settings → Player → Connection → Check the connection", SettingsPage.CONNECTION, "first")
        shoot("tv-settings-link-4-connection")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsLinkScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSettingsLinks() = mainScreens("phone") { vm, shoot ->
        open(vm, ::settle, shoot, "Settings → Help and about → What changed in this version", SettingsPage.ABOUT, "changes")
        shoot("phone-settings-link-1-far-down")
        open(vm, ::settle, shoot, "Settings → Channels & TV guide", SettingsPage.PLAYLISTS, SettingsPage.PLAYLISTS.name)
        shoot("phone-settings-link-2-page")
    }
}

/** Opens the hint's setting from Home, as its button does, and waits until Settings reports reaching it. */
private fun open(vm: LibraryViewModel, settle: () -> Unit, shoot: (String) -> Unit, hint: String, page: SettingsPage, key: String) {
    vm.screen = Screen.LIBRARY
    settle()
    val target = checkNotNull(SettingsLinks.target(hint)) { "\"$hint\" leads nowhere" }
    check(target.page == page) { "\"$hint\" opens ${target.page}, not $page" }
    vm.settingsLinkTrace.clear()
    vm.openSettingsAt(target)
    var tries = 0
    // Real time as well as frames, as for a picture: the page's text is laid out once its fonts are in.
    while (vm.settingsLinkReached != key && tries++ < 60) {
        settle()
        Thread.sleep(150)
        if (tries == 8) shoot("settings-link-during-$key")
    }
    if (vm.settingsLinkReached != key) shoot("settings-link-not-reached-$key")
    check(vm.settingsLinkReached == key) { "\"$hint\" didn't reach its setting ($key): ${vm.settingsLinkReached} ${vm.settingsLinkTrace}" }
    check(vm.screen == Screen.SETTINGS && vm.settingsPage == page) { "\"$hint\" left Settings on ${vm.screen} ${vm.settingsPage}" }
}
