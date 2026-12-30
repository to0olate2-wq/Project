package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (12.0) Short programmes share a box of the TV guide, and none is ever lost or moved. */
class ShortShowsTest {
    private val t0 = 1_800_000_000_000L
    private fun day(vararg minutes: Int): List<Program> {
        var at = t0
        return minutes.mapIndexed { i, m -> Program(at, at + m * 60_000L, "Show $i", "").also { at = it.stop } }
    }

    private fun check(day: List<Program>): List<GuideCell> {
        val cells = ShortShows.cells(day)
        assertEquals(day, cells.flatMap { it.programs })
        assertTrue(cells.all { c -> !c.several || c.programs.all { it.stop - it.start < ShortShows.SHORT_MS } })
        return cells
    }

    @Test
    fun aRunOfShortOnesIsOneBox() {
        val cells = check(day(60, 8, 12, 5, 10, 11, 90))
        assertEquals(listOf(1, 5, 1), cells.map { it.programs.size })
        assertEquals("Show 3", cells[1].named(cells[1].programs[2].start + 60_000L).title)
        assertEquals("Show 1", cells[1].named(t0).title)
    }

    @Test
    fun longRunsAreAboutAnHourEach() {
        val cells = check(day(*IntArray(60) { 6 }))
        assertEquals(6, cells.size)
        assertTrue(cells.all { (it.stop - it.start) / 60_000L in 40..80 })
        // Whatever the lengths, no short one is left alone at the end of a run.
        val dice = java.util.Random(4)
        repeat(300) {
            val c = check(day(*IntArray(2 + dice.nextInt(40)) { 1 + dice.nextInt(19) }))
            assertTrue(c.all { it.several })
        }
    }

    @Test
    fun ordinaryChannelsAreAsTheyWere() {
        assertEquals(listOf(1, 1, 1, 1), check(day(30, 25, 60, 20)).map { it.programs.size })
        assertEquals(listOf(1, 1, 1), check(day(60, 10, 60)).map { it.programs.size })
        // Nothing between them for a while: not one after another.
        val a = Program(t0, t0 + 600_000L, "A", "")
        val b = Program(t0 + 3_600_000L, t0 + 4_200_000L, "B", "")
        assertEquals(2, check(listOf(a, b)).size)
        assertTrue(ShortShows.cells(emptyList()).isEmpty())
    }
}
