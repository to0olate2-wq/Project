package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.7) What the Sports page reads from a match's line in the guide. */
class MatchWordsTest {
    private fun read(t: String, desc: String = "", ch: String = "Arena Sport 1") = MatchWords.read(t, desc, ch)

    @Test
    fun twoSidesAndTheirCompetition() {
        for ((title, league) in listOf(
            "LIVE: Premier League: Harbour FC v City Rovers" to "Premier League",
            "La Liga - Harbour FC vs City Rovers" to "La Liga",
            "Harbour FC vs. City Rovers | Serie A" to "Serie A",
            "Harbour FC v City Rovers (Premier Cup)" to "Premier Cup",
            "Harbour FC x City Rovers" to "",
            "Football: Harbour FC v City Rovers" to "",
            "Harbour FC v City Rovers [HD]" to "",
        )) {
            val r = read(title)
            assertEquals(title, "Harbour FC v City Rovers", r.title)
            assertEquals(title, "Harbour FC", r.teams?.home)
            assertEquals(title, "City Rovers", r.teams?.away)
            assertEquals(title, league, r.league)
            assertEquals(title, SportKind.FOOTBALL, r.kind)
        }
        val ar = read("مباشر: الدوري المصري: النسور ضد الصقور")
        assertEquals("النسور", ar.teams?.home)
        assertEquals("الصقور", ar.teams?.away)
        assertEquals("Egyptian League", ar.league)
        assertEquals("النسور ضد الصقور", ar.title)
        assertNull(read("Coastal Grand Prix: Qualifying").teams)
        assertEquals("Coastal Grand Prix: Qualifying", read("Coastal Grand Prix: Qualifying").title)
    }

    @Test
    fun whichSport() {
        fun kind(t: String, d: String = "", c: String = "Arena Sport 1") = read(t, d, c).kind
        assertEquals(SportKind.MOTOR, kind("Coastal Grand Prix: Qualifying"))
        assertEquals(SportKind.MOTOR, kind("Formula 1: Abu Dhabi - Race"))
        assertEquals(SportKind.FOOTBALL, kind("World Cup Qualifying: Spain v Italy"))
        assertEquals(SportKind.TENNIS, kind("Moreno v Dussault", "ATP quarter-final from Madrid"))
        assertEquals(SportKind.TENNIS, kind("Moreno v Dussault", "", "Tennis Channel"))
        assertEquals(SportKind.BASKETBALL, kind("Los Angeles Lakers v Boston Celtics"))
        assertEquals(SportKind.BASKETBALL, kind("NBA: Eastbay v Lakeside"))
        assertEquals(SportKind.FIGHTING, kind("UFC 300: Main Card"))
        assertEquals(SportKind.FOOTBALL, kind("Harbour v Rovers", "Boxing Day football from the coast"))
        assertEquals(SportKind.OTHER, kind("NFL: Harbour v Rovers"))
        assertEquals("American football", read("NFL: Harbour v Rovers").sport)
        assertEquals("Rugby", read("Six Nations: France v Wales").sport)
        // Only guessed: not said.
        assertEquals("", read("Harbour v Rovers").sport)
        assertEquals("Football", read("Premier League: Harbour v Rovers").sport)
    }

    @Test
    fun lettersOfASide() {
        assertEquals("RM", MatchWords.letters("Real Madrid"))
        assertEquals("AR", MatchWords.letters("Arsenal"))
        assertEquals("HA", MatchWords.letters("Harbour FC"))
        assertEquals("HI", MatchWords.letters("Al-Hilal"))
        assertEquals("ه", MatchWords.letters("الهلال"))
        assertEquals("?", MatchWords.letters("-"))
    }

    @Test
    fun oneMatchOnSeveralChannels() {
        val now = 1_000_000_000_000L
        val h = 3_600_000L
        fun ch(id: String, name: String) = Channel(id = id, name = name, group = "UK | Sports", url = id, tvgId = id)
        val a = ch("a", "Arena Sport 1")
        val b = ch("b", "Goal TV HD")
        val c = ch("c", "Goal TV 4K")
        val epg = mapOf(
            a.epgKey to listOf(
                Program(now - 5 * h, now - 3 * h, "Northside v Valley United", ""),
                Program(now - h, now + h, "Harbour FC v City Rovers", ""),
                Program(now + h, now + 3 * h, "Northside v Valley United", ""),
                // The next day's match of the same two isn't a repeat.
                Program(now + 20 * h, now + 22 * h, "Harbour FC v City Rovers", ""),
            ),
            // Starts its build-up 20 minutes before, and says the competition.
            b.epgKey to listOf(Program(now - h - 20 * 60_000, now + h, "LIVE: Premier League: Harbour FC vs City Rovers", "")),
            c.epgKey to listOf(Program(now - h, now + h, "Harbour FC v City Rovers (Premier League)", "")),
        )
        val ms = Sports.find(listOf(a, b, c), epg, now, aheadMs = 30 * h)
        assertEquals(listOf("Harbour FC v City Rovers", "Northside v Valley United", "Harbour FC v City Rovers"), ms.map { it.title })
        assertEquals(listOf("c", "b", "a"), ms[0].channels.map { it.id })
        assertEquals("Premier League", ms[0].read?.league)
        assertEquals(now - h - 20 * 60_000, ms[0].on(b).start)
        assertEquals(now - h, ms[0].on(a).start)
        assertFalse(ms[0].again)
        // One that starts it half an hour later comes after those showing it, however clear; an hour later is another showing.
        val late = Sports.find(
            listOf(a, c, b),
            mapOf(
                a.epgKey to listOf(Program(now - 600_000, now + h, "Liverpool v Everton", "")),
                c.epgKey to listOf(Program(now + 1_200_000, now + 2 * h, "Liverpool v Everton", "")),
                b.epgKey to listOf(Program(now + 3_000_000, now + 3 * h, "Liverpool v Everton", "")),
            ),
            now,
        )
        assertEquals(listOf(listOf("a", "c"), listOf("b")), late.map { m -> m.channels.map { it.id } })
        assertEquals("Liverpool v Everton", late[0].title)
        assertTrue(ms[1].again)
        assertFalse(ms[2].again)
    }
}
