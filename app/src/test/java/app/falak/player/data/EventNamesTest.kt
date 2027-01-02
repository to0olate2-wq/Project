package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** (12.5) Matches written in the names of channels: what they say, and above all whose time it is. */
class EventNamesTest {
    private val h = 3_600_000L

    /**
     * Today at 16:00 UTC, whenever this runs: with the hour it was, a start that fell at 10 or 11 somewhere ("11:00 UK": the morning's or the
     * evening's, not said) failed these, so a release could be held back by the time of day (12.6).
     */
    private val today = (System.currentTimeMillis() / (24 * h)) * 24 * h + 16 * h
    private fun title(name: String) = EventNames.read(name)?.title
    private fun form(pattern: String, at: Long, zone: String = "UTC") =
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone(zone) }.format(Date(at))

    @Test
    fun theSidesInTheWaysProvidersWriteThem() {
        assertEquals("Arsenal v Chelsea", title("PPV 01: Arsenal vs Chelsea @ 20:00 UK"))
        assertEquals("Lakers v Celtics", title("US (ESPN+ 012) | Lakers vs. Celtics (2027-01-01 19:30:00)"))
        assertEquals("Yankees v Red Sox", title("MLB 05 | Yankees @ Red Sox | 7:05 PM ET"))
        assertEquals("PSG v Lyon", title("Ligue 1+ 3: PSG - Lyon 20h45"))
        assertEquals("Joshua v Fury", title("DAZN PPV 2 | Joshua vs Fury | Main Card 10PM UK"))
        assertEquals("1. FC Köln v Bayern München", title("Peacock 15: 1. FC Köln vs. Bayern München @ Jan 2 9:30 AM ET"))
        assertEquals("Schalke 04 v 1860 Munich", title("Schalke 04 vs 1860 Munich 20:30 CET"))
        assertEquals("Sheffield Wednesday v Leeds United", title("Sheffield Wednesday v Leeds United 15:00 UK"))
        assertEquals("San Francisco 49ers v Dallas Cowboys", title("NFL 07: San Francisco 49ers @ Dallas Cowboys 8:20 PM"))
        assertEquals("الأهلي ضد الزمالك", title("مباراة الأهلي ضد الزمالك الساعة ٢٠:٠٠ بتوقيت القاهرة"))
        assertEquals("Arsenal v Chelsea", title("V Sport 1 Arsenal v Chelsea kl 16.00"))
        assertEquals("Oregon v Ohio State", title("NCAAF 11 #5 Oregon vs #1 Ohio State 5:00 PM"))
    }

    @Test
    fun namesThatAreNoMatch() {
        for (name in listOf(
            "UK: SKY SPORTS PREMIER LEAGUE FHD", "PPV 09: No event", "PPV 10 -", "Batman v Superman 24/7", "Sky Cinema X Men HD",
            "France 24 - Info 10:30", "World Cup 2026 - Final 20:00", "Premier League Classics: Liverpool v Milan", "beIN Sports 1 HD", "",
        )) assertNull(name, EventNames.read(name))
        assertFalse(EventNames.mayBe("UK | SKY SPORTS MAIN EVENT FHD"))
    }

    @Test
    fun aTimeThatSaysWhoseItIs() {
        val at = today
        val start = at + 3 * h
        for ((zone, id) in listOf("UK" to "Europe/London", "ET" to "America/New_York", "CET" to "Europe/Paris", "GMT" to "UTC", "KSA" to "Asia/Riyadh")) {
            val e = EventNames.read("PPV 1: Arsenal vs Chelsea @ ${form("HH:mm", start, id)} $zone")!!
            assertEquals(zone, start, e.start(at, null))
            // (Whatever was learned from others.)
            assertEquals(zone, start, e.start(at, 5 * h))
        }
        assertEquals(start, EventNames.read("Arsenal vs Chelsea ${form("yyyy-MM-dd HH:mm:ss", start, "GMT+3")} GMT+3")!!.start(at, null))
        // Two days on, with its date, and with its weekday.
        val later = at + 48 * h
        assertEquals(later, EventNames.read("Arsenal vs Chelsea | ${form("EEE d MMM HH:mm", later)} GMT")!!.start(at, null))
        assertEquals(later, EventNames.read("Arsenal vs Chelsea | ${form("EEE HH:mm", later)} GMT")!!.start(at, null))
        // Its end, when that is written too.
        assertEquals(150 * 60_000L, EventNames.read("Event 12 start:2027-01-02 18:00:00 stop:2027-01-02 20:30:00 | Milan vs Inter")!!.lengthMs)
    }

    @Test
    fun aTimeIsNeverGuessed() {
        val at = today
        val plain = EventNames.read("PPV 1: Arsenal vs Chelsea ${form("HH:mm", at + 3 * h)}")!!
        assertNull(plain.start(at, null))
        assertEquals(form("H:mm", at + 3 * h), plain.written)
        // Learned from the guide: three hours ahead of the real time.
        val ahead = EventNames.read("PPV 1: Arsenal vs Chelsea ${form("HH:mm", at + 3 * h, "GMT+3")}")!!
        assertEquals(at + 3 * h, ahead.start(at, -3 * h))
        // "8:00": the morning's or the evening's, nothing says.
        val vague = EventNames.read("PPV 1: Arsenal vs Chelsea 8:00 UK")!!
        assertNull(vague.start(at, null))
        assertEquals("8:00", vague.written)
        assertNotNull(EventNames.read("PPV 1: Arsenal vs Chelsea 8:00 PM UK")!!.let { it.clock }.takeIf { it == 20 * 60 })
        // No date, and far from now: yesterday's or today's, nothing says.
        assertNull(EventNames.read("PPV 1: Arsenal vs Chelsea ${form("HH:mm", at - 7 * h)} GMT")!!.start(at, null))
        assertEquals("", EventNames.read("Viaplay 7 | Man Utd vs Spurs HD")!!.written)
    }

    @Test
    fun whoseTimeLearnedFromTheGuide() {
        assertEquals(5 * h, EventNames.offset(listOf(5 * h, 5 * h - 10 * 60_000, 5 * h)))
        assertNull(EventNames.offset(listOf(5 * h)))
        assertNull(EventNames.offset(listOf(5 * h, 5 * h, 2 * h, 3 * h)))
        assertNull(EventNames.offset(listOf(30 * 60_000L, 30 * 60_000L)))
        assertNull(EventNames.offset(emptyList()))
    }

    private fun ch(id: String, name: String, group: String = "US | PPV EVENTS") = Channel(id = id, name = name, group = group, url = "u$id")

    @Test
    fun onTheSportsPage() {
        val now = today
        val guide = ch("g", "Arena Sport 1", "UK | Sports")
        val epg = mapOf(guide.epgKey to listOf(Program(now - h, now + h, "Premier League: Harbour FC v City Rovers", "")))
        val live = listOf(
            guide,
            ch("a", "PPV 01 | Harbour FC vs City Rovers"),
            ch("b", "PPV 02 | Stonebridge vs Marlow Town @ ${form("HH:mm", now - h / 2)} GMT"),
            ch("c", "PPV 03 | Northgate vs Ferry Rovers @ ${form("yyyy-MM-dd HH:mm", now + 5 * h)} GMT"),
            ch("d", "PPV 04 | Delta Hawks vs Summit Wolves 19:30"),
            ch("e", "PPV 05 | Old Town vs New Town ${form("yyyy-MM-dd HH:mm", now - 30 * h)} GMT"),
            ch("f", "PPV 06 | No event"),
            ch("k", "Tom vs Jerry", "UK | Kids"),
            ch("m", "Alien vs Predator", "UK | Movies"),
        )
        val ms = Sports.find(live, epg, now, listAt = now, untimed = true)
        assertEquals(listOf("Harbour FC v City Rovers", "Stonebridge v Marlow Town", "Northgate v Ferry Rovers", "Delta Hawks v Summit Wolves"), ms.map { it.title })
        // In the guide too: one match, on both channels, with the guide's times.
        assertEquals(setOf("g", "a"), ms[0].channels.map { it.id }.toSet())
        assertEquals(now - h, ms[0].start)
        assertFalse(ms[0].fromName)
        assertTrue(ms[1].live(now) && ms[1].fromName)
        assertFalse(ms[2].live(now))
        assertEquals("19:30", ms[3].written)
        // The rows of Home and Live TV: only those whose time is known.
        assertEquals(3, Sports.find(live, epg, now, listAt = now).size)
        // A list two days old: nothing says its matches with no time are still to come.
        assertTrue(Sports.find(live, epg, now, listAt = now - 48 * h, untimed = true).none { it.written != null })
        // Without the names (a guide alone), as before; and names alone, with no guide.
        assertEquals(listOf("Harbour FC v City Rovers"), Sports.find(live, epg, now).map { it.title })
        assertEquals(4, Sports.find(live, emptyMap(), now, listAt = now, untimed = true).size)
    }

    @Test
    fun whoseTimeFromTheGuideOnThePage() {
        val now = today
        val g1 = ch("g1", "Arena Sport 1", "UK | Sports")
        val g2 = ch("g2", "Arena Sport 2", "UK | Sports")
        val epg = mapOf(
            g1.epgKey to listOf(Program(now + h, now + 3 * h, "Harbour FC v City Rovers", "")),
            g2.epgKey to listOf(Program(now + 2 * h, now + 4 * h, "Riverton v Old Castle", "")),
        )
        // (The names are in New York's time, and don't say so.)
        fun t(at: Long) = form("yyyy-MM-dd HH:mm", at, "America/New_York")
        val live = listOf(
            g1, g2, ch("a", "PPV 1 | Harbour FC vs City Rovers ${t(now + h)}"), ch("b", "PPV 2 | Riverton vs Old Castle ${t(now + 2 * h)}"),
            ch("c", "PPV 3 | Delta Hawks vs Summit Wolves ${t(now + 3 * h)}"),
        )
        val m = Sports.find(live, epg, now, listAt = now, untimed = true).single { it.title.startsWith("Delta") }
        assertNull(m.written)
        assertEquals(now + 3 * h, m.start)
        // With one only to learn from, it isn't known.
        val one = Sports.find(live.filter { it.id != "b" && it.id != "g2" }, epg, now, listAt = now, untimed = true).single { it.title.startsWith("Delta") }
        assertNotNull(one.written)
    }

    /** A cleaned name (Tidy) has lost the marks that part it: the provider's own is read. */
    @Test
    fun cleanedNames() {
        val raw = ch("a", "US (ESPN+ 12) | Delta Hawks vs Summit Wolves | 19:30")
        val shown = Tidy.apply(listOf(raw), clean = true, merge = false).all.single()
        assertEquals("Delta Hawks v Summit Wolves", title(shown.name))
    }
}
