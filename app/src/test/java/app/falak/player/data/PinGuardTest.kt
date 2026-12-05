package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** (8.74) The parental PIN can't be found by trying every number. */
class PinGuardTest {
    private var now = 1_000_000L
    private val guard = PinGuard { now }

    @Test
    fun fiveWrongPinsMakeTheNextTryWait() {
        repeat(4) { guard.noted(false) }
        assertEquals(0, guard.secondsLeft())
        guard.noted(false)
        assertEquals(30, guard.secondsLeft())
        now += 10_000
        assertEquals(20, guard.secondsLeft())
        now += 20_000
        assertEquals(0, guard.secondsLeft())
        // Another wrong one: waits again at once.
        guard.noted(false)
        assertEquals(30, guard.secondsLeft())
    }

    @Test
    fun theRightPinClearsTheCount() {
        repeat(4) { guard.noted(false) }
        guard.noted(true)
        repeat(4) { guard.noted(false) }
        assertEquals(0, guard.secondsLeft())
    }
}
