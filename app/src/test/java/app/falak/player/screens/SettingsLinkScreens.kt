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
        open(vm, ::drawFrame, "Settings → Playlists & channels → Show & hide groups", SettingsPage.PLAYLISTS, "groups")
        shoot("tv-settings-link-1-groups")
        open(vm, ::drawFrame, "Settings → Family & devices → Phone remote", SettingsPage.DEVICES, "remote")
        shoot("tv-settings-link-2-far-down")
        open(vm, ::drawFrame, "Settings → Watching → Sound & subtitles → Subtitle style → In time with the speech", SettingsPage.SUBTITLE_STYLE, "inTime")
        shoot("tv-settings-link-3-subpage")
        open(vm, ::drawFrame, "Settings → Fix a problem & help → Connection → Check the connection", SettingsPage.CONNECTION, "first")
        shoot("tv-settings-link-4-connection")
        // (11.3) A page alone: its first row takes the remote.
        open(vm, ::drawFrame, "Settings → Playlists & channels", SettingsPage.PLAYLISTS, SettingsPage.PLAYLISTS.name)
        shoot("tv-settings-link-5-page")
        // (12.0) One under "More settings": they open for it.
        open(vm, ::drawFrame, "Settings → Playlists & channels → Clean channel names", SettingsPage.PLAYLISTS, "cleanNames")
        shoot("tv-settings-link-6-more")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsLinkScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSettingsLinks() = mainScreens("phone") { vm, shoot ->
        open(vm, ::drawFrame, "Settings → Fix a problem & help → What changed in this version", SettingsPage.ABOUT, "changes")
        shoot("phone-settings-link-1-setting")
        open(vm, ::drawFrame, "Settings → Playlists & channels", SettingsPage.PLAYLISTS, SettingsPage.PLAYLISTS.name)
        shoot("phone-settings-link-2-page")
    }
}

/**
 * Opens the hint's setting from Library, as its button does, and waits (drawing, as the screen would) until
 * Settings reports reaching it: the picture after it shows the setting lit.
 */
private fun open(vm: LibraryViewModel, frame: () -> Unit, hint: String, page: SettingsPage, key: String) {
    vm.screen = Screen.LIBRARY
    frame()
    val target = checkNotNull(SettingsLinks.target(hint)) { "\"$hint\" leads nowhere" }
    check(target.page == page) { "\"$hint\" opens ${target.page}, not $page" }
    vm.openSettingsAt(target)
    var tries = 0
    while (vm.settingsLinkReached != key && tries++ < 100) {
        frame()
        Thread.sleep(20)
    }
    check(vm.settingsLinkReached == key) { "\"$hint\" didn't reach its setting ($key): ${vm.settingsLinkReached}" }
    check(vm.screen == Screen.SETTINGS && vm.settingsPage == page) { "\"$hint\" left Settings on ${vm.screen} ${vm.settingsPage}" }
}
