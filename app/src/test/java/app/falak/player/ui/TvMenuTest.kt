package app.falak.player.ui

import app.falak.player.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

/** (8.77) The TV menu's arranged order (ui/TvMenu.kt): pure rules, no Android. */
class TvMenuTest {
    @Test
    fun nothingArrangedIsTheLooksOwnMenu() {
        assertEquals(TvMenu.defaultFor("cinema"), TvMenu.of(emptyList(), "cinema"))
        // Classic: the TV guide right after Live TV, as before 8.77.
        assertEquals(listOf("home", "live", "guide"), TvMenu.of(emptyList(), "classic").take(3))
        // (9.7) Eight to ten icons: Recently watched, Recordings, What's new and Update are left out.
        for (look in listOf("cinema", "classic")) {
            val m = TvMenu.of(emptyList(), look)
            for (out in listOf("recent", "recordings", "news", "update", "sports")) assertEquals(false, out in m)
            assertEquals(10, m.size)
        }
        // A look that is gone ("aura") gets Cinema's menu.
        assertEquals(TvMenu.defaultFor("cinema"), TvMenu.of(emptyList(), "aura"))
    }

    @Test
    fun settingsAlwaysStaysAndUnknownItemsGo() {
        assertEquals(listOf("live", "search", "settings"), TvMenu.of(listOf("live", "nope", "search", "live"), "cinema"))
        assertEquals(listOf("live", "settings"), TvMenu.toggled(listOf("live", "settings"), "settings"))
        assertEquals(listOf("settings"), TvMenu.toggled(listOf("live", "settings"), "live"))
        assertEquals(listOf("live", "settings", "home"), TvMenu.toggled(listOf("live", "settings"), "home"))
    }

    @Test
    fun movingStopsAtTheEnds() {
        val shown = listOf("home", "live", "settings")
        assertEquals(listOf("live", "home", "settings"), TvMenu.moved(shown, "live", -1))
        assertEquals(shown, TvMenu.moved(shown, "home", -1))
        assertEquals(shown, TvMenu.moved(shown, "settings", 1))
        assertEquals(shown, TvMenu.moved(shown, "series", 1))
    }

    @Test
    fun sectionsRowEndsAfterTheLastSection() {
        assertEquals(3, TvMenu.sectionsEnd(listOf("home", "guide", "live", "search", "settings")))
        assertEquals(0, TvMenu.sectionsEnd(listOf("search", "settings")))
    }

    @Test
    fun gridsSideMenuIsTheSameMenu() {
        // Never arranged: the lines it always had, in their order; then what shows only when there is something behind it.
        val plain = listOf("home", "live", "movies", "series", "favorites", "search", "guide", "settings")
        assertEquals(
            listOf("live", "guide", "movies", "series", "favorites", "recordings", "search", "settings"),
            TvMenu.gridItems(plain, arranged = false, recordings = true),
        )
        assertEquals(
            listOf("live", "guide", "movies", "series", "favorites", "recordings", "search", "settings", "playlists", "downloads"),
            TvMenu.gridItems(TvMenu.defaultFor("cinema"), arranged = false, recordings = true),
        )
        // A child's profile, or no channels: no Recordings.
        assertEquals(false, "recordings" in TvMenu.gridItems(plain, arranged = false, recordings = false))
        // Arranged: that order, without Home; Recordings keeps its line.
        assertEquals(
            listOf("movies", "live", "sports", "settings", "recordings"),
            TvMenu.gridItems(listOf("movies", "home", "live", "sports", "settings"), arranged = true, recordings = true),
        )
        assertEquals(
            listOf("recordings", "live", "settings"),
            TvMenu.gridItems(listOf("recordings", "live", "settings"), arranged = true, recordings = true),
        )
    }

    @Test
    fun eachLookSavesItsOwnAndTheDefaultIsKeptAsNothing() {
        val s = TvMenu.save(Settings(), "classic", listOf("movies", "live", "settings"))
        assertEquals(listOf("movies", "live", "settings"), s.classicMenu)
        assertEquals(emptyList<String>(), s.cinemaMenu)
        assertEquals(emptyList<String>(), TvMenu.save(s, "classic", TvMenu.defaultFor("classic")).classicMenu)
        // The window lists what shows, then the rest.
        assertEquals(listOf("movies", "live", "settings", "home"), TvMenu.rows(s.classicMenu, "classic").take(4))
        // The items left out by default are still offered there.
        assertEquals(true, "recent" in TvMenu.rows(s.classicMenu, "classic"))
    }
}
