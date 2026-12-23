package app.falak.player.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) VLC and the sound of other apps: a call pauses it and it plays on after; nothing else starts by itself. */
class FocusRuleTest {
    @Test
    fun aCallPausesItAndItPlaysOnAfter() {
        val r = FocusRule()
        assertTrue(r.lost(playing = true, short = true))
        assertTrue(r.back())
        assertFalse(r.back()) // once
    }

    @Test
    fun anotherAppThatKeepsTheSoundStopsItForGood() {
        val r = FocusRule()
        assertTrue(r.lost(playing = true, short = false))
        assertFalse(r.back())
        // A call that turns into something longer.
        assertTrue(r.lost(playing = true, short = true))
        assertFalse(r.lost(playing = false, short = false))
        assertFalse(r.back())
    }

    @Test
    fun whatWasPausedByHandStaysPaused() {
        val r = FocusRule()
        assertFalse(r.lost(playing = false, short = true))
        assertFalse(r.back())
        // Pause pressed (or the headphones out) during the call.
        assertTrue(r.lost(playing = true, short = true))
        r.chosen()
        assertFalse(r.back())
    }
}
