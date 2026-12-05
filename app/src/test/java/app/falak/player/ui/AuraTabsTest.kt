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
}
