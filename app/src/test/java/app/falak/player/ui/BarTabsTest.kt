package app.falak.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BarTabsTest {
    @Test
    fun theBarKeepsMoreAndFiveAtMost() {
        assertEquals(listOf("home", "live", "movies", "series", "more"), BarTabs.of(emptyList()))
        // Unknown and repeated tabs leave; More comes back at the end when it was left out.
        assertEquals(listOf("home", "search", "more"), BarTabs.of(listOf("home", "nope", "search", "home")))
        // Six asked for: five, with More kept.
        assertEquals(
            listOf("home", "live", "series", "movies", "more"),
            BarTabs.of(listOf("home", "live", "series", "movies", "search", "more")),
        )
        // More can be anywhere.
        assertEquals(listOf("more", "home", "live"), BarTabs.of(listOf("more", "home", "live")))
    }

    @Test
    fun theUsualBarIsKeptAsNothing() {
        assertEquals(BarTabs.DEFAULT, BarTabs.of(emptyList()))
        val s = BarTabs.save(app.falak.player.data.Settings(), listOf("live", "search", "more"))
        assertEquals(listOf("live", "search", "more"), s.cinemaTabs)
        assertEquals(emptyList<String>(), BarTabs.save(s, BarTabs.DEFAULT).cinemaTabs)
    }

    @Test
    fun aWiderPhoneHoldsMore() {
        org.junit.Assert.assertEquals(5, BarTabs.maxForWidth(320))
        org.junit.Assert.assertEquals(6, BarTabs.maxForWidth(360))
        org.junit.Assert.assertEquals(7, BarTabs.maxForWidth(411))
        org.junit.Assert.assertEquals(7, BarTabs.maxForWidth(900))
        val seven = listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.SERIES, BarTabs.FAVORITES, BarTabs.MORE)
        org.junit.Assert.assertEquals(seven, BarTabs.of(seven, 7))
        org.junit.Assert.assertEquals(listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.MORE), BarTabs.of(seven, 5))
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
