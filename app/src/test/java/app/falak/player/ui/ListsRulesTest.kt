package app.falak.player.ui

import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.LibraryIndex
import app.falak.player.data.Watch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) What the lists of every look share: Continue watching, and the app's own groups. */
class ListsRulesTest {
    private val index = LibraryIndex.build(
        listOf(
            Channel(id = "l1", name = "News", group = "News", url = "http://x/1"),
            Channel(id = "m1", name = "Open film", group = "Drama", url = "http://x/m1", kind = Kind.MOVIE),
            Channel(id = "m2", name = "Locked film", group = "Behind", url = "http://x/m2", kind = Kind.MOVIE),
            Channel(id = "s7", name = "Open show", group = "Shows", url = "", kind = Kind.SERIES, seriesId = "7"),
            // (An id that isn't "s" and its number: found by its number.)
            Channel(id = "series-8", name = "Locked show", group = "Behind", url = "", kind = Kind.SERIES, seriesId = "8"),
        ),
    )

    private fun episode(show: String) = Watch(pos = 5, dur = 10, title = "E1", url = "http://x/e$show", kind = Kind.SERIES, seriesId = show)

    private val progress = linkedMapOf(
        "p|m1" to Watch(pos = 5, dur = 10),
        "p|m2" to Watch(pos = 5, dur = 10),
        "p|e7" to episode("7"),
        "p|e8" to episode("8"),
        "p|done" to episode("7").copy(pos = 10),
        "p|gone" to Watch(pos = 5, dur = 10),
        "p@kids|m1" to Watch(pos = 5, dur = 10),
        "p|l1" to Watch(pos = 5, dur = 10, kind = Kind.LIVE),
    )

    private fun ids(me: String, excluded: Set<String>, kind: Kind? = null, most: Int = 20) =
        unfinished(progress, index, me, excluded, kind, most).map { it.first.id }

    @Test
    fun continueWatchingIsThisProfilesLatestFirst() {
        // Not the finished one, not one with nothing to play it from, not a channel, not another profile's.
        assertEquals(listOf("e8", "e7", "m2", "m1"), ids("p", emptySet()))
        assertEquals(listOf("m1"), ids("p@kids", emptySet()))
        assertEquals(listOf("e8", "e7"), ids("p", emptySet(), Kind.SERIES))
        assertEquals(listOf("m2", "m1"), ids("p", emptySet(), Kind.MOVIE))
        assertEquals(listOf("e8"), ids("p", emptySet(), most = 1))
    }

    @Test
    fun anEpisodeGoesByItsSeriesGroup() {
        // The locked show's episode stayed on Home, and played, without the PIN.
        assertEquals(listOf("e7", "m1"), ids("p", setOf("Behind")))
        assertEquals(listOf("e8", "m2", "m1"), ids("p", setOf("Shows")))
    }

    @Test
    fun ownGroupsAreNotTheProviders() {
        for (g in listOf(REPLAY_GROUP, CONTINUE_GROUP, RECENT_GROUP, TOP_GROUP, SPORTS_GROUP, FAV_FILTER, ALL_FILTER, COLLECTION_FILTER + "Copper Valley")) {
            assertTrue(g, isOwnGroup(g))
        }
        assertFalse(isOwnGroup("Replay"))
        assertFalse(isOwnGroup("UK | Sports"))
    }

    @Test
    fun whatDidNotWorkIsSaidInOneWay() {
        assertEquals("1 that didn't work is hidden · Show", deadWords(1, shown = false))
        assertEquals("3 that didn't work are hidden · Show", deadWords(3, shown = false))
        assertEquals("Hide the 3 that didn't work", deadWords(3, shown = true))
    }
}
