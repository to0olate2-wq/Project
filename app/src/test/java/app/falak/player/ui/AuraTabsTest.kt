package app.falak.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AuraTabsTest {
    @Test
    fun theBarKeepsMoreAndFiveAtMost() {
        assertEquals(AuraTabs.DEFAULT, AuraTabs.of(emptyList()))
        // Unknown and repeated tabs leave; More comes back at the end when it was left out.
        assertEquals(listOf("home", "search", "more"), AuraTabs.of(listOf("home", "nope", "search", "home")))
        // Six asked for: five, with More kept.
        assertEquals(
            listOf("home", "live", "series", "movies", "more"),
            AuraTabs.of(listOf("home", "live", "series", "movies", "search", "more")),
        )
        // More can be anywhere.
        assertEquals(listOf("more", "home", "live"), AuraTabs.of(listOf("more", "home", "live")))
    }

    @Test
    fun eachLookKeepsItsOwnBar() {
        // Nothing arranged: each look's bar as it was before 8.76.
        assertEquals(listOf("home", "live", "movies", "series", "more"), AuraTabs.of(emptyList(), "cinema"))
        assertEquals(listOf("home", "live", "guide", "movies", "series", "more"), AuraTabs.of(emptyList(), "classic"))
        assertEquals("cinema", AuraTabs.lookOf("spotlight"))
        // Classic holds six, the others five.
        val six = listOf("home", "live", "guide", "movies", "series", "search", "more")
        assertEquals(listOf("home", "live", "guide", "movies", "series", "more"), AuraTabs.of(six, "classic"))
        assertEquals(listOf("home", "live", "guide", "movies", "more"), AuraTabs.of(six, "cinema"))
        // Saving writes only that look's list; its own default is kept as "nothing arranged".
        val s = app.falak.player.data.Settings()
        val c = AuraTabs.save(s, "classic", listOf("live", "search", "more"))
        assertEquals(listOf("live", "search", "more"), c.classicTabs)
        assertEquals(emptyList<String>(), c.cinemaTabs)
        assertEquals(emptyList<String>(), c.auraTabs)
        assertEquals(emptyList<String>(), AuraTabs.save(c, "classic", AuraTabs.defaultFor("classic")).classicTabs)
    }
}
