package app.falak.player.screens

import androidx.lifecycle.ViewModelProvider
import app.falak.player.data.Playlist
import app.falak.player.data.SourceType
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MainActivity
import app.falak.player.ui.Screen
import app.falak.player.ui.typePlaylistForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 11.4: a new install's first playlist. The page that adds it and the lists it opens are on screen together while one
 * gives way to the other; with the same number (10.9 to 11.3) Compose stopped with "Key 0 was used multiple times" and
 * the app closed. One test per class (see CLAUDE.md).
 */
abstract class FirstPlaylistShots : ScreenshotBase() {
    protected fun first(layout: String, look: String) = watched {
        app.repo.update { s -> s.copy(settings = s.settings.copy(layout = layout, appLook = look, player = "exo", seenVersion = "test")) }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shownActivity = activity
        val vm = ViewModelProvider(activity)[LibraryViewModel::class.java]
        repeat(4) { drawFrame() }
        check(vm.screen == Screen.PLAYLISTS) { "A new install starts on ${vm.screen}" }
        val m3u = File(app.filesDir, "first.m3u")
        m3u.writeText(
            "#EXTM3U\n" + (1..30).joinToString("\n") {
                "#EXTINF:-1 group-title=\"Group ${it % 3}\",Channel $it\nhttp://127.0.0.1:1/live/$it.ts"
            },
        )
        val p = Playlist("first", "First", SourceType.M3U_FILE, m3u.path)
        // On a TV: typed with the remote. (What the phone sends opens by itself: PhoneAddsToTvScreens.)
        typePlaylistForTest = layout == "tv"
        repeat(4) { drawFrame() }
        app.repo.addPlaylist(p)
        vm.offerGroupsFor = null
        vm.open(p)
        typePlaylistForTest = false
        // Both pages are drawn while the first gives way (a third of a second), then the lists alone.
        repeat(20) { drawFrame() }
        waitFor { drawFrame(); vm.index.all.size == 30 }
        repeat(10) { drawFrame() }
        check(vm.screen == Screen.LIBRARY) { "The first playlist is open on ${vm.screen}" }
        // And back to Playlists and in again, as from the menu.
        vm.screen = Screen.PLAYLISTS
        repeat(10) { drawFrame() }
        vm.screen = Screen.LIBRARY
        repeat(10) { drawFrame() }
        check(vm.screen == Screen.LIBRARY)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = ScreenshotBase.PHONE)
class FirstPlaylistPhoneScreens : FirstPlaylistShots() {
    @Test fun phone() = first("phone", "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = ScreenshotBase.TV)
class FirstPlaylistTvScreens : FirstPlaylistShots() {
    @Test fun tv() = first("tv", "classic")
}
