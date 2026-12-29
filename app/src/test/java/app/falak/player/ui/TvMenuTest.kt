package app.falak.player.ui

import app.falak.player.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

/** (8.77) The TV menu's arranged order (ui/TvMenu.kt): pure rules, no Android. */
class TvMenuTest {
    @Test
    fun nothingArrangedIsTheUsualMenu() {
        val m = TvMenu.of(emptyList())
        assertEquals(TvMenu.DEFAULT, m)
        // (9.7) Eight to eleven icons (Sports since 11.7): Recently watched, Recordings, What's new and Update are left out.
        for (out in listOf("recent", "recordings", "news", "update")) assertEquals(false, out in m)
        assertEquals(11, m.size)
    }

    @Test
    fun settingsAlwaysStaysAndUnknownItemsGo() {
        assertEquals(listOf("live", "search", "settings"), TvMenu.of(listOf("live", "nope", "search", "live")))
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
            listOf("live", "guide", "sports", "movies", "series", "favorites", "recordings", "search", "settings", "playlists", "downloads"),
            TvMenu.gridItems(TvMenu.DEFAULT, arranged = false, recordings = true),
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
    fun theUsualMenuIsKeptAsNothing() {
        val s = TvMenu.save(Settings(), listOf("movies", "live", "settings"))
        assertEquals(listOf("movies", "live", "settings"), s.cinemaMenu)
        assertEquals(emptyList<String>(), TvMenu.save(s, TvMenu.DEFAULT).cinemaMenu)
        // The window lists what shows, then the rest.
        assertEquals(listOf("movies", "live", "settings", "home"), TvMenu.rows(s.cinemaMenu).take(4))
        // The items left out by default are still offered there.
        assertEquals(true, "recent" in TvMenu.rows(s.cinemaMenu))
    }
}
