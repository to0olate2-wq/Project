package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) What failed to load this time stays as it was saved: parts of a playlist, and of the guide. */
class KeepSavedTest {
    private fun ch(id: String, group: String, kind: Kind) = Channel(id = id, name = id, group = group, url = "http://x/$id", kind = kind)

    private val saved = listOf(
        ch("l1", "News", Kind.LIVE), ch("l2", "Adults", Kind.LIVE),
        ch("m1", "Drama", Kind.MOVIE), ch("m2", "Drama", Kind.MOVIE),
        ch("sv3", "Shows", Kind.SERIES), ch("sx4", "Shows", Kind.SERIES),
    )

    @Test
    fun filmsThatDidNotComeStay() {
        val loaded = listOf(ch("l1", "News", Kind.LIVE), ch("l9", "News", Kind.LIVE), ch("m1", "Drama", Kind.MOVIE), ch("sv3", "Shows", Kind.SERIES))
        assertSame(loaded, KeepMissed.xtream(loaded, emptySet(), emptySet(), saved))
        // The film list broke after one film: the saved two, everything else as loaded.
        assertEquals(listOf("l1", "l9", "m1", "m2", "sv3"), KeepMissed.xtream(loaded, setOf(Kind.MOVIE), emptySet(), saved).map { it.id })
        // Nothing saved of that kind: what came is kept.
        assertSame(loaded, KeepMissed.xtream(loaded, setOf(Kind.MOVIE), emptySet(), saved.filter { it.kind == Kind.LIVE }))
    }

    @Test
    fun groupsKeepTheirNamesForTheLock() {
        val loaded = listOf(ch("l1", "Uncategorized", Kind.LIVE), ch("l2", "Uncategorized", Kind.LIVE), ch("m1", "Drama", Kind.MOVIE))
        val out = KeepMissed.xtream(loaded, emptySet(), setOf(Kind.LIVE), saved)
        assertEquals("Adults", out.first { it.id == "l2" }.group)
        // A provider that never had names isn't stuck with its first list.
        val plain = saved.map { it.copy(group = "Uncategorized") }
        assertSame(loaded, KeepMissed.xtream(loaded, emptySet(), setOf(Kind.LIVE), plain))
        // No films any more, and no names for them: they are gone.
        val noFilms = loaded.filter { it.kind == Kind.LIVE }
        assertSame(noFilms, KeepMissed.xtream(noFilms, emptySet(), setOf(Kind.MOVIE), saved))
    }

    @Test
    fun aPortalsMissingGroupsComeFromTheSavedCopy() {
        val loaded = listOf(ch("l1", "News", Kind.LIVE), ch("m1", "Drama", Kind.MOVIE))
        assertEquals(listOf("l1", "m1"), KeepMissed.portal(loaded, PortalMissed(), saved).map { it.id })
        assertEquals(
            listOf("l1", "m1", "m2"),
            KeepMissed.portal(loaded, PortalMissed(groups = setOf(PortalMissed.group("vod", "Drama"))), saved).map { it.id },
        )
        assertEquals(listOf("l1", "m1", "sx4"), KeepMissed.portal(loaded, PortalMissed(modules = setOf("series")), saved).map { it.id })
        assertEquals(listOf("l1", "l2", "m1"), KeepMissed.portal(loaded, PortalMissed(genres = true), saved).map { it.id })
        assertTrue(PortalMissed().nothing)
        assertFalse(PortalMissed(genres = true).nothing)
    }

    private val now = 1_700_000_000_000L
    private val hour = 3_600_000L
    private fun p(title: String, from: Int, to: Int) = Program(now + from * hour, now + to * hour, title, "")

    @Test
    fun theSavedGuideFillsWhatAFailedOneLeaves() {
        val merged = hashMapOf(
            "whole" to listOf(p("new", 0, 1)),
            "cut" to listOf(p("new", 0, 1)),
            "cutLonger" to listOf(p("new", 0, 9)),
        )
        val saved = mapOf(
            "whole" to listOf(p("old", 0, 5)),
            "cut" to listOf(p("old", 0, 5)),
            "cutLonger" to listOf(p("old", 0, 5)),
            "missing" to listOf(p("long ago", -30, -29), p("old", -1, 1), p("old2", 1, 2)),
            "over" to listOf(p("yesterday", -3, -2)),
            "none" to listOf(p("old", 0, 5)),
        )
        Repository.keepSavedGuide(merged, saved, mapOf("missing" to 4 * hour, "over" to 4 * hour), now, cut = { it.startsWith("cut") }, skip = { it == "none" })
        assertEquals("new", merged.getValue("whole").single().title)
        assertEquals("old", merged.getValue("cut").single().title)
        assertEquals("new", merged.getValue("cutLonger").single().title)
        assertEquals(listOf("old", "old2"), merged.getValue("missing").map { it.title })
        assertEquals(setOf("whole", "cut", "cutLonger", "missing"), merged.keys)
    }
}
