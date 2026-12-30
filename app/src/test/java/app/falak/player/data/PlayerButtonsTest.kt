package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (10.7) The player's buttons turned off and on. */
class PlayerButtonsTest {
    @Test
    fun offAndOnAgain() {
        val off = PlayerButtons.toggled(emptyList(), PlayerButtons.RECORD)
        assertEquals(listOf(PlayerButtons.RECORD), off)
        assertEquals(emptyList<String>(), PlayerButtons.toggled(off, PlayerButtons.RECORD))
    }

    @Test
    fun eachDeviceItsOwn() {
        val tv = PlayerButtons.groups(true).flatMap { it.second }.map { it.key }
        val phone = PlayerButtons.groups(false).flatMap { it.second }.map { it.key }
        assertTrue(PlayerButtons.LOCK in phone && PlayerButtons.LOCK !in tv)
        assertTrue(PlayerButtons.HOME in phone && PlayerButtons.HOME !in tv)
        // (12.0) A tablet: a phone's buttons, laid out as a TV's.
        val tablet = PlayerButtons.groups(false, tablet = true).flatMap { it.second }.map { it.key }
        assertEquals(phone.toSet(), tablet.toSet())
        assertEquals(tablet.size, tablet.distinct().size)
        for (all in listOf(tv, phone)) assertTrue(PlayerButtons.GUIDE in all && PlayerButtons.LAST in all)
        assertEquals(tv.size, tv.distinct().size)
        assertEquals(phone.size, phone.distinct().size)
        assertEquals("All shown", PlayerButtons.summary(emptyList(), true))
        assertEquals("All shown", PlayerButtons.summary(listOf(PlayerButtons.LOCK), true))
        assertEquals("1 hidden", PlayerButtons.summary(listOf(PlayerButtons.LOCK), false))
    }
}
