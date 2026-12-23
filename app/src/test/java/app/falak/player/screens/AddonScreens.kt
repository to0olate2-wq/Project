package app.falak.player.screens

import app.falak.player.data.Addon
import app.falak.player.data.AddonCatalog
import app.falak.player.data.AddonItem
import app.falak.player.data.AddonMeta
import app.falak.player.data.AddonResource
import app.falak.player.data.AddonStream
import app.falak.player.data.AddonStreams
import app.falak.player.data.AddonSub
import app.falak.player.data.AddonVideo
import app.falak.player.data.AddonWatch
import app.falak.player.data.Addons
import app.falak.player.ui.AddonsModel
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.addAddonForTest
import app.falak.player.torrent.TorrentSource
import app.falak.player.torrent.Torrents
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stremio: every add-on in one place (GitHub version; the tests run the Play one, so it's switched on here).
 * One test per class: in a second test of the same class the screen stopped being redrawn
 * (every picture showed the Home it opened on).
 */
abstract class AddonShots : ScreenshotBase() {
    protected val base = "https://films.example.com"
    protected val addon = Addon(
        url = base,
        id = "example.films",
        name = "Example Films",
        description = "Old films in the public domain",
        logo = "",
        types = listOf("movie", "series"),
        // Lists and details only, as Cinemeta: the sources and subtitles come from the two below.
        catalogs = listOf(
            AddonCatalog("movie", "classics", "Classics", searchable = true, needsExtra = false, genres = listOf("Comedy", "Horror", "Mystery", "Silent"), paged = true),
            // (A list that needs a pick, as Cinemeta's "New" needs its year: shown with the first.)
            AddonCatalog("movie", "year", "New", searchable = false, needsExtra = false, genres = listOf("1968", "1963", "1940"), genreRequired = true, paged = true),
            AddonCatalog("series", "shows", "Shows", searchable = true, needsExtra = false),
        ),
        resources = listOf(AddonResource("catalog", null, null), AddonResource("meta", null, null)),
        idPrefixes = null,
        configurationRequired = false,
    )
    protected val films = listOf("Night of the Living Dead", "His Girl Friday", "Charade", "The General", "Nosferatu", "Metropolis")
        .mapIndexed { i, n ->
            AddonItem(
                base, "f$i", "movie", n, "", (1922 + i * 7).toString(), "7.${i + 1}",
                about = "An old film in the public domain, told here in a line or two so the page has something to say about it, and a little more to fill the third.",
                genres = listOf("Mystery", "Drama"),
            )
        }
    protected val shows = listOf("The Lucy Show", "Bonanza", "Dragnet", "The Cisco Kid")
        .mapIndexed { i, n -> AddonItem(base, "s$i", "series", n, "", (1951 + i * 4).toString(), "") }

    /** The sample playlist's posters (made by ScreenshotBase), and a wide picture drawn here. */
    private fun poster(i: Int) = "file://" + java.io.File(app.filesDir, "sample/poster-${i % 8}.png").path
    private fun wide(): String {
        val f = java.io.File(app.filesDir, "stremio-wide.png")
        if (!f.exists()) javaClass.classLoader?.getResourceAsStream("readme/wide-valley.png")?.use { d -> f.outputStream().use { o -> d.copyTo(o) } }
        if (!f.exists()) {
            val b = android.graphics.Bitmap.createBitmap(960, 540, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.shader = android.graphics.LinearGradient(0f, 0f, 960f, 540f, 0xFF274B73.toInt(), 0xFFC0703A.toInt(), android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 960f, 540f, p)
            p.shader = null
            p.color = 0xFFF3D9A4.toInt()
            c.drawCircle(700f, 170f, 70f, p)
            p.color = 0xFF16233A.toInt()
            for (x in 0..11) c.drawRect(x * 84f, 330f - (x * 37 % 90), x * 84f + 70f, 540f, p)
            f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        return "file://" + f.path
    }
    private fun pictured(list: List<AddonItem>) = list.mapIndexed { i, it -> it.copy(poster = poster(i + it.name.length), background = wide()) }
    protected fun pictures() = rows.mapValues { pictured(it.value) }
    protected val rows = mapOf(
        "$base|movie|classics" to films,
        "$base|movie|year" to films.take(3),
        "$base|series|shows" to shows,
    )
    protected val film = films[2]
    protected fun shownFilm() = pictured(films)[2]
    protected fun shownShow() = pictured(shows)[1]
    protected val filmMeta = AddonMeta(
        id = film.id, type = "movie", name = film.name, poster = "", background = "",
        description = "Romance and suspense in Paris as a woman is pursued by several men who want a fortune her murdered husband had stolen.",
        year = "1963", runtime = "113 min", genres = listOf("Comedy", "Mystery", "Romance"), rating = "7.8", videos = emptyList(),
    )
    protected val filmLinks = AddonStreams(
        playable = listOf(
            AddonStream("Open Links", "https://cdn.example.com/charade-1080.mp4", "1080p", "Charade.1963.1080p.mp4\n2.4 GB", "", ""),
            AddonStream("Old Reels", "https://cdn.example.com/charade-720.mp4", "720p", "Charade.1963.720p.mp4\n1.1 GB", "", ""),
        ),
        torrents = 6,
        others = 1,
        failed = emptyList(),
    )
    protected val show = shows[1]
    protected val showMeta = AddonMeta(
        id = show.id, type = "series", name = show.name, poster = "", background = "",
        description = "The Cartwright family runs a ranch near Virginia City, Nevada.",
        year = "1959–1973", runtime = "", genres = listOf("Western"), rating = "", videos =
        (1..6).map { e -> AddonVideo("${show.id}:1:$e", "Episode title $e", 1, e, "1959-09-${10 + e}", "") } +
            (1..3).map { e -> AddonVideo("${show.id}:2:$e", "Second season $e", 2, e, "1960-09-${10 + e}", "") },
    )

    /** An add-on that only finds sources, and one that only has subtitles. */
    protected val linksOnly = addon.copy(url = "https://links.example.net/k1", id = "example.links", name = "Open Links", catalogs = emptyList(), resources = listOf(AddonResource("stream", null, null)))
    protected val subsOnly = addon.copy(url = "https://subs.example.net", id = "example.subs", name = "Free Subtitles", catalogs = emptyList(), resources = listOf(AddonResource("subtitles", null, null)))
    protected val subs = listOf("eng", "ara", "ara", "fre", "spa", "tur", "ger").mapIndexed { i, l -> AddonSub("Free Subtitles", l, "https://subs.example.net/$i.srt") }
    protected val all get() = listOf(addon, linksOnly, subsOnly)

    protected fun LibraryViewModel.showAddons() {
        updateSettings {
            it.copy(
                addons = all.map { a -> a.url },
                // The portal's own list, and what was being watched.
                addonSaved = listOf(pictures().getValue("$base|movie|classics")[3], pictures().getValue("$base|series|shows")[0]),
                addonWatch = listOf(
                    AddonWatch("series", show.id, show.name, shownShow().poster, "${show.id}:1:2", "S1 E2 · Episode title 2", pos = 900_000, dur = 2_700_000),
                    AddonWatch("movie", film.id, film.name, shownFilm().poster, film.id, pos = 3_000_000, dur = 6_780_000),
                ),
            )
        }
        addons.showForTest(all, pictures())
        screen = Screen.ADDONS
    }

    /** The add-ons added, one of them switched off (Playlists page, Settings, Stremio's Add-ons page). */
    protected fun LibraryViewModel.showOneOff() {
        updateSettings { it.copy(addons = all.map { a -> a.url }, addonsOff = listOf(linksOnly.url)) }
        addons.showForTest(all, pictures())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneAddonScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneAddons() = mainScreens("phone", look = "sidebar") { vm, shoot ->
        Addons.enabledForTest = true
        try {
            vm.screen = Screen.ADDONS
            shoot("phone-90-addons-none")
            vm.showAddons()
            shoot("phone-91-addons")
            // "See all" of a list: its picks as chips, the titles as a grid.
            vm.addons.showDiscoverForTest(AddonsModel.Row(addon, addon.catalogs[0]), "Mystery", pictures().getValue("$base|movie|classics"))
            shoot("phone-91b-addon-list")
            vm.addons.closeDiscover()
            // The portal's other pages: the series lists, and My list.
            vm.addons.tab = AddonsModel.Tab.SERIES
            shoot("phone-91c-addon-series-page")
            vm.addons.tab = AddonsModel.Tab.MINE
            shoot("phone-91d-addon-my-list")
            vm.addons.tab = AddonsModel.Tab.HOME
            vm.addons.showForTest(all, pictures(), open = shownFilm(), meta = filmMeta, streams = filmLinks, streamsTitle = film.name, subs = subs)
            vm.addons.subLang = "ar"
            shoot("phone-92-addon-film")
            shoot("phone-92-addon-film")
            swipeUp()
            shoot("phone-92b-addon-film-sources")
            vm.addons.showForTest(all, pictures(), open = shownShow(), meta = showMeta)
            shoot("phone-93-addon-series")
            shoot("phone-93-addon-series")
            vm.addons.closeItem()
            // Its search, and the one place to add, switch off and remove add-ons.
            vm.addons.searchOpen = true
            shoot("phone-91e-addon-search")
            vm.addons.searchOpen = false
            vm.showOneOff()
            vm.addons.managing = true
            shoot("phone-91f-stremio-addons")
            vm.addons.managing = false
            // Scrolled: the rows under the bar (drawn once first, so the page is there to swipe).
            shoot("phone-91g-stremio-scrolled")
            swipeUp()
            shoot("phone-91g-stremio-scrolled")
        } finally {
            Addons.enabledForTest = false
        }
    }
}

// A phone on its side: Stremio's own rail. And a light app: its pages stay dark.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLandAddonScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_LAND)
    fun phoneLandAddons() = mainScreens("phone", theme = "light", look = "sidebar", watching = true) { vm, shoot ->
        Addons.enabledForTest = true
        try {
            vm.showAddons()
            shoot("phone-94-addons-landscape")
            check(vm.screen == Screen.ADDONS) { "Went back to ${vm.screen}" }
        } finally {
            Addons.enabledForTest = false
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvAddonScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvAddons() = mainScreens("tv", look = "sidebar", watching = true) { vm, shoot ->
        Addons.enabledForTest = true
        try {
            vm.screen = Screen.ADDONS
            shoot("tv-90-addons-none")
            vm.showAddons()
            shoot("tv-91-addons")
            shoot("tv-91-addons")
            check(vm.screen == Screen.ADDONS) { "Went back to ${vm.screen}" }
            vm.addons.showDiscoverForTest(AddonsModel.Row(addon, addon.catalogs[1]), "1968", pictures().getValue("$base|movie|classics"))
            shoot("tv-91b-addon-list")
            vm.addons.closeDiscover()
            // Its Films page, the remote on a card of the first row.
            vm.addons.tab = AddonsModel.Tab.FILMS
            vm.addons.spot = pictures().getValue("$base|movie|classics")[1]
            shoot("tv-91c-addon-films-page")
            shoot("tv-91c-addon-films-page")
            vm.addons.tab = AddonsModel.Tab.HOME
            vm.addons.showForTest(all, pictures(), open = shownFilm(), meta = filmMeta, streams = filmLinks, streamsTitle = film.name, subs = subs)
            shoot("tv-92-addon-film")
            shoot("tv-92-addon-film")
            vm.addons.showForTest(all, pictures(), open = shownShow(), meta = showMeta)
            shoot("tv-92b-addon-series")
            shoot("tv-92b-addon-series")
            vm.addons.closeItem()
            vm.showOneOff()
            vm.addons.managing = true
            shoot("tv-93b-stremio-addons")
            vm.addons.managing = false
            // With the playlists: one line, whatever add-ons are in it.
            vm.screen = Screen.PLAYLISTS
            shoot("tv-93-playlists-addons")
            // And in the panel that changes the playlist.
            vm.screen = Screen.LIBRARY
            vm.switcherOpen = true
            shoot("tv-93c-switcher-stremio")
            vm.switcherOpen = false
        } finally {
            Addons.enabledForTest = false
        }
    }
}

// The Playlists page: add-ons listed under the playlists, and the Add window on its Add-on choice.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePlaylistsAddonScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phonePlaylistsAddons() = mainScreens("phone") { vm, shoot ->
        Addons.enabledForTest = true
        try {
            vm.showOneOff()
            vm.screen = Screen.PLAYLISTS
            shoot("phone-95-playlists-addons")
            addAddonForTest = true
            shoot("phone-96-add-addon")
        } finally {
            addAddonForTest = false
            Addons.enabledForTest = false
        }
    }
}

// Settings → Playlists: the Add-ons part (tall, so the whole page shows).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSettingsAddonScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_TALL)
    fun phoneSettingsAddons() = mainScreens("phone") { vm, shoot ->
        Addons.enabledForTest = true
        try {
            vm.showOneOff()
            vm.screen = Screen.SETTINGS
            vm.settingsPage = SettingsPage.PLAYLISTS
            shoot("phone-97-settings-addons")
        } finally {
            Addons.enabledForTest = false
        }
    }
}

// Torrent links (8.16, GitHub version): listed with the other links, and the window while one gets ready.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneTorrentScreens : AddonShots() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneTorrents() = mainScreens("phone", look = "sidebar") { vm, shoot ->
        Addons.enabledForTest = true
        Torrents.availableForTest = true
        try {
            vm.showAddons()
            val big = TorrentSource("a".repeat(40), 0)
            val links = AddonStreams(
                playable = emptyList(),
                torrents = 2,
                others = 0,
                failed = emptyList(),
                torrentLinks = listOf(
                    AddonStream("Torrentio", "", "Torrentio\n4k HDR", "Charade.1963.2160p.HDR.mkv\n45 sharing · 15.2 GB", "", "", big),
                    AddonStream("Torrentio", "", "Torrentio\n1080p", "Charade.1963.1080p.BluRay.mkv\n120 sharing · 2.4 GB", "", "", TorrentSource("b".repeat(40), 0)),
                ),
            )
            vm.addons.showForTest(all, pictures(), open = shownFilm(), meta = filmMeta, streams = links, streamsTitle = film.name)
            shoot("phone-98-addon-torrent-links")
            swipeUp()
            shoot("phone-98-addon-torrent-links")
            Torrents.state.value = Torrents.State(
                Torrents.Stage.BUFFERING, Torrents.keyOf(big),
                name = "Charade.1963.2160p.HDR.mkv", size = 15_200_000_000L, peers = 45, found = 120, bytesPerSecond = 2_400_000, progress = 0.6f,
            )
            vm.addons.showPreparingForTest(links.torrentLinks[0])
            shoot("phone-99-torrent-getting-ready")
        } finally {
            Torrents.state.value = Torrents.State()
            Torrents.availableForTest = false
            Addons.enabledForTest = false
        }
    }
}
