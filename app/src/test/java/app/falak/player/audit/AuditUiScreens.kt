package app.falak.player.audit

import app.falak.player.data.Kind
import app.falak.player.data.SourceType
import app.falak.player.screens.ScreenshotBase
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * Audit, phase 4: the interface. One mainScreens test per class (a second one stops redrawing, see CLAUDE.md).
 * Each check prints an "AUDIT|name|result" line; pictures go to the audit's results.
 */

/** A small M3U playlist served from this machine: Arabic and English names, live channels and films. */
internal class FakeM3u : AutoCloseable {
    val text: String = buildString {
        append("#EXTM3U\n")
        val live = listOf(
            "أخبار" to listOf("الجزيرة مباشر", "العربية الحدث", "سكاي نيوز عربية", "قناة الأخبار الطويلة جدا جدا للتجربة"),
            "رياضة" to listOf("بي إن سبورت 1", "بي إن سبورت 2", "أبوظبي الرياضية"),
            "News" to listOf("World News 24", "City Report", "A Very Long English Channel Name For Wrapping Checks"),
        )
        var n = 1
        for ((g, names) in live) for (name in names) {
            append("#EXTINF:-1 tvg-id=\"ch$n\" group-title=\"$g\",$name\n")
            append("http://127.0.0.1:1/live/u/p/$n.ts\n")
            n++
        }
        val films = listOf("فيلم الرسالة (1976)", "The Long Harbour (2024)", "عمر المختار (1981)", "Northern Lights (2023)")
        for (f in films) {
            append("#EXTINF:-1 group-title=\"أفلام | Films\",$f\n")
            append("http://127.0.0.1:1/movie/u/p/${n++}.mp4\n")
        }
    }
    private val socket = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
    val url: String get() = "http://127.0.0.1:${socket.localPort}/list.m3u"
    init {
        Thread {
            while (!socket.isClosed) {
                val c = try { socket.accept() } catch (e: Exception) { break }
                Thread {
                    c.use { s ->
                        val r = s.getInputStream().bufferedReader()
                        r.readLine() ?: return@use
                        while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break }
                        val b = text.toByteArray(Charsets.UTF_8)
                        val o = s.getOutputStream()
                        o.write("HTTP/1.1 200 OK\r\nContent-Type: audio/x-mpegurl; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        o.write(b)
                        o.flush()
                    }
                }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
    }
    override fun close() = socket.close()
}

private fun note(name: String, text: String) = println("AUDIT|$name|$text")

/** Back on every page a TV reaches, and on the lists. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvAuditBackScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvBack() = mainScreens("tv", look = "classic", watching = true) { vm, shoot ->
        val a = activityForTest as? androidx.activity.ComponentActivity ?: return@mainScreens
        fun back(): Screen {
            a.onBackPressedDispatcher.onBackPressed()
            settle(400)
            return vm.screen
        }
        val pages = listOf(
            Screen.SETTINGS, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.NOTICES, Screen.GUIDE, Screen.GROUPS,
            Screen.PLAYLISTS, Screen.ARRANGE, Screen.PROFILES, Screen.SYNC, Screen.REMOTE, Screen.LOCKS,
        )
        val results = pages.map { p ->
            vm.screen = Screen.LIBRARY
            settle(200)
            vm.screen = p
            settle(400)
            val after = back()
            val ok = after != p && !a.isFinishing
            "${p.name.lowercase()} → ${if (a.isFinishing) "app closed" else after.name.lowercase()}${if (ok) "" else " (STUCK)"}"
        }
        note("tv back on each page", results.joinToString("; "))
        // A film's page and a series' page.
        vm.screen = Screen.LIBRARY
        vm.section = Section.MOVIES
        settle(300)
        vm.index.movies.firstOrNull()?.let { vm.openDetails(it) }
        settle(500)
        shoot("audit-tv-film-page")
        val fromFilm = if (vm.screen == Screen.DETAILS) back().name.lowercase() else "(no film page opened: ${vm.screen})"
        note("tv back from a film's page", fromFilm)
        // Live TV in a group: Back leaves the group first.
        vm.screen = Screen.LIBRARY
        vm.section = Section.LIVE
        vm.group = vm.index.groupsOf(Kind.LIVE).keys.firstOrNull()
        settle(400)
        shoot("audit-tv-live-group")
        val g = vm.group
        back()
        note("tv back in a Live TV group", "group before '${if (g != null) "a group" else "none"}', after: ${if (vm.group == null) "the groups page" else "still in a group"}; app closed: ${a.isFinishing}")
        // The lists' first page: Back asks before closing the app (or closes it).
        vm.group = null
        vm.section = Section.HOME
        settle(300)
        back()
        shoot("audit-tv-back-on-home")
        note("tv back on Home", "app closed: ${a.isFinishing}; screen ${vm.screen.name.lowercase()} (picture audit-tv-back-on-home shows any question)")
    }
}

/** Add a playlist, search, favorites and opening a channel, on a TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvAuditFlowScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvFlows() = mainScreens("tv", look = "classic", watching = true) { vm, shoot ->
        FakeM3u().use { server ->
            addPlaylist(vm, server.url, "Audit Arabic", shoot, "tv") { settle(it) }
        }
        // Search.
        vm.query = "العربية"
        settle(1_500)
        shoot("audit-tv-search-arabic")
        val found = vm.index.search.find("العربية").size
        vm.query = "news"
        settle(1_500)
        shoot("audit-tv-search-news")
        note("tv search", "'العربية' finds $found; 'news' finds ${vm.index.search.find("news").size} (pictures audit-tv-search-*)")
        vm.query = ""
        // Favorites.
        val pl = vm.playlist
        val ch = vm.index.live.firstOrNull()
        if (pl != null && ch != null) {
            app.repo.toggleFavorite(pl.id, ch.id)
            vm.screen = Screen.LIBRARY
            vm.section = Section.FAVORITES
            settle(600)
            shoot("audit-tv-favorites")
            note("tv favorites", "added one; saved: ${ch.id in app.repo.state.value.favorites.values.flatten()} (picture audit-tv-favorites)")
        }
        // Opening a channel: the player starts.
        if (pl != null && ch != null) {
            vm.playFromAlert(pl.id, ch.id)
            settle(1_500)
            val next = activityForTest?.let { shadowOf(it).nextStartedActivity }
            note("tv open a channel", "player started: ${next?.component?.className == PlayerActivity::class.java.name}")
        }
    }
}

/** Phones: a small one, one on its side, a tablet, and an Arabic phone, with the Arabic playlist. */
abstract class PhoneAuditBase : ScreenshotBase() {
    protected fun phonePages(tag: String) = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        FakeM3u().use { server -> addPlaylist(vm, server.url, "Audit Arabic", shoot, tag) { settle(it) } }
        vm.screen = Screen.LIBRARY
        for ((s, name) in listOf(Section.HOME to "home", Section.LIVE to "live", Section.MOVIES to "films")) {
            vm.section = s
            vm.group = null
            settle(500)
            shoot("audit-$tag-$name")
        }
        vm.section = Section.LIVE
        vm.group = vm.index.groupsOf(Kind.LIVE).keys.firstOrNull()
        settle(500)
        shoot("audit-$tag-live-group")
        vm.group = null
        vm.settingsPage = SettingsPage.APPEARANCE
        vm.screen = Screen.SETTINGS
        settle(500)
        shoot("audit-$tag-settings")
        vm.screen = Screen.GUIDE
        settle(800)
        shoot("audit-$tag-guide")
        note("$tag pages", "pictures audit-$tag-*")
    }
}

/** Adds [url] as an M3U playlist the way the Add window does, then waits until its lists are on screen. */
internal fun addPlaylist(vm: LibraryViewModel, url: String, name: String, shoot: (String) -> Unit, tag: String, settle: (Long) -> Unit) {
    var err: String? = "not finished"
    val t0 = System.currentTimeMillis()
    vm.viewModelScope.launch {
        err = vm.addPlaylist(SourceType.M3U_URL, name, url, "", "", "", "", null)
    }
    val until = System.currentTimeMillis() + 20_000
    while (System.currentTimeMillis() < until && (err == "not finished" || vm.playlist?.name != name || vm.index.waiting)) settle(200)
    note("add a playlist ($tag)", if (err != null) "FAILED: $err" else "added and opened in ${System.currentTimeMillis() - t0} ms: ${vm.index.live.size} live, ${vm.index.movies.size} films")
    settle(800)
    shoot("audit-$tag-added")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSmallAuditScreens : PhoneAuditBase() {
    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun small() = phonePages("phone-small")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLandAuditScreens : PhoneAuditBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_LAND)
    fun landscape() = phonePages("phone-land")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletAuditScreens : PhoneAuditBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun tablet() = phonePages("tablet")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneArabicAuditScreens : PhoneAuditBase() {
    @Test @Config(qualifiers = "ar-rEG-" + ScreenshotBase.PHONE)
    fun arabic() = phonePages("phone-arabic")
}
