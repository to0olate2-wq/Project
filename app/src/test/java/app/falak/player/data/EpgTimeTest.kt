package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** (8.74) Guide times with their zone written "+04:00" or "+04" were read as nothing (the programme dropped). */
class EpgTimeTest {
    private val utc = Epg.parseTime("20261020143000")

    @Test
    fun everyWayOfWritingTheZone() {
        val fourHours = 4 * 3_600_000L
        assertEquals(utc - fourHours, Epg.parseTime("20261020143000 +0400"))
        assertEquals(utc - fourHours, Epg.parseTime("20261020143000 +04:00"))
        assertEquals(utc - fourHours, Epg.parseTime("20261020143000+04:00"))
        assertEquals(utc - fourHours, Epg.parseTime("20261020143000 +04"))
        assertEquals(utc + 90 * 60_000L, Epg.parseTime("20261020143000 -0130"))
        assertEquals(utc + 90 * 60_000L, Epg.parseTime("20261020143000 -01:30"))
    }

    @Test
    fun brokenTimesStayNothing() {
        assertEquals(0L, Epg.parseTime("2026102014"))
        assertEquals(0L, Epg.parseTime("20261020143000 +04:x0"))
        assertEquals(1_792_506_600_000L, utc)
    }
}
