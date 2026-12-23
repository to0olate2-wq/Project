package app.falak.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BarTabsTest {
    @Test
    fun theBarKeepsMoreAndFiveAtMost() {
        assertEquals(listOf("home", "live", "movies", "series", "more"), BarTabs.of(emptyList(), "cinema"))
        // Unknown and repeated tabs leave; More comes back at the end when it was left out.
        assertEquals(listOf("home", "search", "more"), BarTabs.of(listOf("home", "nope", "search", "home"), "cinema"))
        // Six asked for: five, with More kept.
        assertEquals(
            listOf("home", "live", "series", "movies", "more"),
            BarTabs.of(listOf("home", "live", "series", "movies", "search", "more"), "cinema"),
        )
        // More can be anywhere.
        assertEquals(listOf("more", "home", "live"), BarTabs.of(listOf("more", "home", "live"), "cinema"))
    }

    @Test
    fun eachLookKeepsItsOwnBar() {
        // Nothing arranged: each look's bar as it was before 8.76.
        assertEquals(listOf("home", "live", "movies", "series", "more"), BarTabs.of(emptyList(), "cinema"))
        assertEquals(listOf("home", "live", "guide", "movies", "series", "more"), BarTabs.of(emptyList(), "classic"))
        assertEquals("cinema", BarTabs.lookOf("spotlight"))
        assertEquals("cinema", BarTabs.lookOf("aura"))
        // Classic holds six, the others five.
        val six = listOf("home", "live", "guide", "movies", "series", "search", "more")
        assertEquals(listOf("home", "live", "guide", "movies", "series", "more"), BarTabs.of(six, "classic"))
        assertEquals(listOf("home", "live", "guide", "movies", "more"), BarTabs.of(six, "cinema"))
        // Saving writes only that look's list; its own default is kept as "nothing arranged".
        val s = app.falak.player.data.Settings()
        val c = BarTabs.save(s, "classic", listOf("live", "search", "more"))
        assertEquals(listOf("live", "search", "more"), c.classicTabs)
        assertEquals(emptyList<String>(), c.cinemaTabs)
        assertEquals(emptyList<String>(), BarTabs.save(c, "classic", BarTabs.defaultFor("classic")).classicTabs)
    }

    @Test
    fun aWiderPhoneHoldsMore() {
        org.junit.Assert.assertEquals(5, BarTabs.maxForWidth(320))
        org.junit.Assert.assertEquals(6, BarTabs.maxForWidth(360))
        org.junit.Assert.assertEquals(7, BarTabs.maxForWidth(411))
        org.junit.Assert.assertEquals(7, BarTabs.maxForWidth(900))
        val seven = listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.SERIES, BarTabs.FAVORITES, BarTabs.MORE)
        org.junit.Assert.assertEquals(seven, BarTabs.of(seven, "cinema", 7))
        org.junit.Assert.assertEquals(listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.MORE), BarTabs.of(seven, "cinema", 5))
    }

    /** (11.3) A tab with nothing behind it now (Downloads) isn't lost when the others are moved. */
    @Test
    fun aTabThatCantShowNowKeepsItsPlace() {
        val usable = { t: String -> t != BarTabs.DOWNLOADS }
        val whole = listOf("home", "downloads", "live", "movies", "more")
        assertEquals(listOf("live", "downloads", "home", "movies", "more"), BarTabs.withAway(whole, listOf("live", "home", "movies", "more"), 5, usable))
        assertEquals(listOf("home", "downloads", "more"), BarTabs.withAway(whole, listOf("home", "more"), 5, usable))
        // Another tab took its room: it leaves.
        val full = listOf("home", "live", "movies", "series", "more")
        assertEquals(full, BarTabs.withAway(whole, full, 5, usable))
        // One taken out by hand doesn't come back.
        assertEquals(listOf("home", "downloads", "movies", "more"), BarTabs.withAway(whole, listOf("home", "movies", "more"), 5, usable))
    }

    @Test
    fun arabicNamesReadFromTheRight() {
        org.junit.Assert.assertTrue(startsRightToLeft("فيلم الرسالة (1976)"))
        org.junit.Assert.assertTrue(startsRightToLeft("(1976) فيلم الرسالة"))
        org.junit.Assert.assertFalse(startsRightToLeft("The Message (1976)"))
        org.junit.Assert.assertFalse(startsRightToLeft("AR - فيلم"))
        org.junit.Assert.assertFalse(startsRightToLeft("2019"))
    }
}
