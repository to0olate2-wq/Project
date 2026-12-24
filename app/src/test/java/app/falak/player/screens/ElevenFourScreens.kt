package app.falak.player.screens

import androidx.lifecycle.ViewModelProvider
import app.falak.player.ProgramAlerts
import app.falak.player.data.Kind
import app.falak.player.data.ProgramAlert
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MainActivity
import app.falak.player.ui.PhoneAdd
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.alertCountingForTest
import app.falak.player.ui.phoneAddressForTest
import app.falak.player.ui.typePlaylistForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.HttpURLConnection
import java.net.URL

/**
 * 11.4: the pages of a first start, the phone adding a playlist to a TV, the remote after a category is picked, and a
 * reminder over a film. One test per class (see CLAUDE.md).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneAddsToTvScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun phoneAdds() = watched {
        app.repo.update { s -> s.copy(settings = s.settings.copy(layout = "tv", appLook = "classic", player = "exo", seenVersion = "test")) }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shownActivity = activity
        val vm = ViewModelProvider(activity)[LibraryViewModel::class.java]
        repeat(6) { drawFrame() }
        // The page serves the phone by itself.
        val server = PhoneAdd.start(app) ?: error("The page isn't served")
        val body = "{\"type\":\"m3u\",\"name\":\"From the phone\",\"url\":\"http://127.0.0.1:1/list.m3u\"}"
        fun post(code: String): Int {
            var answer = 0
            val t = Thread {
                val c = URL("http://127.0.0.1:${server.port}/api/playlists").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("X-Code", code)
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                answer = c.responseCode
                c.disconnect()
            }
            t.start()
            t.join(10_000)
            return answer
        }
        check(post(if (server.code == "000000") "111111" else "000000") == 403) { "A wrong code was taken" }
        check(app.repo.state.value.playlists.isEmpty()) { "A wrong code added a playlist" }
        val got = post(server.code)
        check(got == 200) { "The phone was answered $got" }
        // It opens here without the remote.
        waitFor { drawFrame(); vm.screen == Screen.LIBRARY }
        check(vm.playlist?.name == "From the phone") { "Open: ${vm.playlist?.name}" }
        // (The phone's page still works for a moment: it asks for the groups after adding.)
        check(PhoneAdd.start(app) === server) { "Sharing was cut at once" }
        PhoneAdd.stopNow()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvAddScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvAdd() = mainScreens("tv") { vm, shoot ->
        try {
            phoneAddressForTest = "192.168.1.20:8765"
            vm.askAddPlaylist()
            shoot("tv-add-phone")
            shoot("tv-add-phone")
            typePlaylistForTest = true
            shoot("tv-add-type")
        } finally {
            phoneAddressForTest = null
            typePlaylistForTest = false
            PhoneAdd.stopNow()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneAddFormScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneAdd() = mainScreens("phone") { vm, shoot ->
        vm.askAddPlaylist()
        shoot("phone-add")
    }
}

/** A category picked on a TV: the remote goes to its first film (it went up to the menu). */
abstract class FirstOfCategoryShots : ScreenshotBase() {
    protected fun first(look: String) = mainScreens("tv", look = "classic") { vm, shoot ->
        vm.updateSettings { it.copy(appLook = look) }
        vm.openSection(Section.MOVIES)
        repeat(4) { drawFrame() }
        val group = vm.index.groupsOf(Kind.MOVIE).entries.first { it.value.size >= 2 }
        val seen = HashSet<String?>()
        vm.openGroup(Section.MOVIES, group.key, toFirst = true)
        repeat(20) { drawFrame(); seen += vm.focusId }
        check(vm.group == group.key) { "Open: ${vm.group}" }
        check(group.value.first().id in seen) { "The remote was sent to $seen, not ${group.value.first().id}" }
        shoot("tv-$look-category")
        // Every film: the same.
        seen.clear()
        vm.openGroup(Section.MOVIES, ALL_FILTER, toFirst = true)
        repeat(20) { drawFrame(); seen += vm.focusId }
        check(vm.group == ALL_FILTER && seen.any { it != null }) { "All films: ${vm.group}, $seen" }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstOfCategoryCinemaScreens : FirstOfCategoryShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV) fun cinema() = first("cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstOfCategoryClassicScreens : FirstOfCategoryShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV) fun classic() = first("classic")
}

/** A reminder that starts while something plays: a channel is left for it by itself, a film never. */
abstract class ReminderOverShots : ScreenshotBase() {
    protected fun over(live: Boolean) = playerSteps(tv = true, live = live) { player, shoot ->
        check(player.onLive == live) { "Live: ${player.onLive}" }
        alertCountingForTest = false
        val now = System.currentTimeMillis()
        ProgramAlerts.showForTest(
            ProgramAlert(playlistId = "sample", channelId = "none", channelName = "Pulse Sports 1", title = "The Big Match", start = now - 1_000, stop = now + 3_600_000L),
        )
        repeat(12) { settle() }
        shoot(if (live) "tv-reminder-over-channel" else "tv-reminder-over-film")
        val counting = alertCountingForTest
        check(counting == live) { "Over ${if (live) "a channel" else "a film"} the countdown is ${if (counting) "on" else "off"}" }
        ProgramAlerts.dismiss()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderOverChannelScreens : ReminderOverShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV) fun channel() = over(live = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReminderOverFilmScreens : ReminderOverShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV) fun film() = over(live = false)
}
