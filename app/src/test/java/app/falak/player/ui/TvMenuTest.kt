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
        // Aura: Series before Movies, and Sports among the tools.
        assertEquals(listOf("home", "live", "series", "movies"), TvMenu.of(emptyList(), "aura").take(4))
        assertEquals(true, "sports" in TvMenu.of(emptyList(), "aura"))
        assertEquals(false, "sports" in TvMenu.of(emptyList(), "cinema"))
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
    fun eachLookSavesItsOwnAndTheDefaultIsKeptAsNothing() {
        val s = TvMenu.save(Settings(), "classic", listOf("movies", "live", "settings"))
        assertEquals(listOf("movies", "live", "settings"), s.classicMenu)
        assertEquals(emptyList<String>(), s.cinemaMenu)
        assertEquals(emptyList<String>(), s.auraMenu)
        assertEquals(emptyList<String>(), TvMenu.save(s, "classic", TvMenu.defaultFor("classic")).classicMenu)
        // The window lists what shows, then the rest.
        assertEquals(listOf("movies", "live", "settings", "home"), TvMenu.rows(s.classicMenu, "classic").take(4))
    }
}
