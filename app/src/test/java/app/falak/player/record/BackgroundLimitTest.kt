package app.falak.player.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9.0: planning recordings that add up to more than Android 15's 6 hours a day says so. */
class BackgroundLimitTest {
    private val h = 60 * 60_000L
    private fun at(from: Double, to: Double) = (from * h).toLong() to (to * h).toLong()

    @Test
    fun sixHoursOrLessIsFine() {
        assertFalse(BackgroundLimit.over(listOf(at(0.0, 2.0), at(10.0, 14.0))))
        assertFalse(BackgroundLimit.over(emptyList()))
    }

    @Test
    fun moreThanSixHoursInADayIsNoted() {
        assertTrue(BackgroundLimit.over(listOf(at(0.0, 3.0), at(20.0, 23.5))))
        assertTrue(BackgroundLimit.over(listOf(at(1.0, 8.0))))
    }

    @Test
    fun recordingsAtTheSameTimeCountOnce() {
        // Three channels at once for 3 hours: 3 hours of background work, not 9.
        assertFalse(BackgroundLimit.over(listOf(at(0.0, 3.0), at(0.0, 3.0), at(1.0, 3.0))))
    }

    @Test
    fun aDayApartIsNotAddedUp() {
        assertFalse(BackgroundLimit.over(listOf(at(0.0, 4.0), at(28.5, 32.5))))
    }

    @Test
    fun onlyTheDayAroundTheNewRecordingCounts() {
        val busy = listOf(at(0.0, 4.0), at(5.0, 8.0)) // already over, the day before
        val new = at(40.0, 41.0)
        assertFalse(BackgroundLimit.over(busy + listOf(new), focus = new))
        val close = at(9.0, 10.0)
        assertTrue(BackgroundLimit.over(busy + listOf(close), focus = close))
    }

    @Test
    fun theNoteIsAddedOnlyWhenOver() {
        // 9.1: the player's Record button builds its message with this.
        val text = "Recording “News” until 21:00. It's saved in Recordings."
        assertEquals(text, BackgroundLimit.withNote(text, over = false))
        assertEquals("$text ${BackgroundLimit.NOTE}", BackgroundLimit.withNote(text, over = true))
    }
}
