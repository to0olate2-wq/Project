package app.falak.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** (12.0) Down and Up in a grid keep their column. */
class GridStepsTest {
    private fun down(from: Int, count: Int = 14, around: Boolean = false) = GridSteps.next(from, true, 4, count, around)
    private fun up(from: Int) = GridSteps.next(from, false, 4, 14, false)

    @Test
    fun theSameColumn() {
        assertEquals(7, down(3))
        assertEquals(4, down(0))
        assertEquals(3, up(7))
        assertEquals(9, up(13))
    }

    @Test
    fun theEnds() {
        // 14 cards: the last row has two.
        assertEquals(13, down(11))
        assertEquals(-1, down(13))
        assertEquals(0, down(13, around = true))
        assertEquals(-1, down(3, count = 4))
        assertEquals(-1, up(2))
        assertEquals(-1, down(20))
        assertEquals(-1, down(0, count = 1, around = true))
    }
}
