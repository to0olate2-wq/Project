package app.falak.player.record

import app.falak.player.data.Channel
import app.falak.player.data.Program
import app.falak.player.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordRulesTest {
    private val rule = SeriesRule("r1", "pl", "ch1", "MBC 1", "Bab Al-Hara")

    @Test
    fun theSameShowWhateverItsEpisodeName() {
        assertTrue(RecordRules.matches(rule, Program(0, 1, "Bab Al-Hara", "")))
        assertTrue(RecordRules.matches(rule, Program(0, 1, "BAB AL HARA: Episode 12", "")))
        assertTrue(RecordRules.matches(rule, Program(0, 1, "Bab Al-Hara - S02E03", "")))
        assertFalse(RecordRules.matches(rule, Program(0, 1, "Bab Al-Harat", "")))
        assertFalse(RecordRules.matches(rule, Program(0, 1, "News", "")))
    }

    @Test
    fun plansWhatsComingUpOnceEach() {
        val now = 10_000_000L
        val hour = 3_600_000L
        val progs = listOf(
            Program(now - 2 * hour, now - hour, "Bab Al-Hara", ""), // over
            Program(now + hour, now + 2 * hour, "Bab Al-Hara", ""),
            Program(now + 2 * hour, now + 3 * hour, "News", ""),
            Program(now + 30 * hour, now + 31 * hour, "Bab Al-Hara", ""),
            Program(now + 100 * hour, now + 101 * hour, "Bab Al-Hara", ""), // too far ahead
        )
        val made = ArrayList<Program>()
        fun plan(book: RecordBook) = RecordRules.plan(book, "pl", { id -> if (id == "ch1") progs else null }, now, 72 * hour) { r, p ->
            made += p
            Recording(
                id = "x" + p.start, playlistId = "pl", channelId = r.channelId, channelName = r.channelName,
                title = p.title, start = p.start, stop = p.stop, progStart = p.start, progStop = p.stop, url = "u", ruleId = r.id,
            )
        }
        val first = plan(RecordBook(rules = listOf(rule)))
        assertEquals(listOf(now + hour, now + 30 * hour), first.map { it.progStart })
        // Already planned, or cancelled by hand: not again.
        val again = plan(RecordBook(recordings = first.take(1), rules = listOf(rule), skipped = listOf("ch1|${now + 30 * hour}")))
        assertTrue(again.isEmpty())
        // Another playlist's rules don't plan here.
        assertTrue(plan(RecordBook(rules = listOf(rule.copy(playlistId = "other")))).isEmpty())
    }

    private val min = 60_000L
    private val t0 = 1_700_000_000_000L

    private fun rec(id: String, from: Long, to: Long, state: RecState = RecState.SCHEDULED, ruleId: String = "r1", url: String = "old") = Recording(
        id = id, playlistId = "pl", channelId = "ch1", channelName = "MBC 1", title = "Bab Al-Hara",
        start = from - 2 * min, stop = to + 5 * min, progStart = from, progStop = to, url = url, state = state, ruleId = ruleId,
    )

    private fun planned(book: RecordBook, progs: List<Program>) =
        RecordRules.plan(book, "pl", { progs }, t0, 72 * 60 * min) { r, p -> rec("new" + p.start, p.start, p.stop, ruleId = r.id) }

    /** 11.3: the guide moved an episode by 5 minutes; it's one recording, at its new time. */
    @Test
    fun anEpisodeTheGuideMovedIsRecordedOnce() {
        val eight = t0 + 60 * min
        val book = RecordBook(recordings = listOf(rec("a", eight, eight + 30 * min), rec("b", eight + 30 * min, eight + 60 * min)), rules = listOf(rule))
        val guide = listOf(
            Program(eight + 5 * min, eight + 35 * min, "Bab Al-Hara", ""),
            Program(eight + 35 * min, eight + 65 * min, "Bab Al-Hara", ""),
        )
        val moved = RecordRules.moveWithGuide(book, "pl") { guide }
        assertEquals(listOf(eight + 5 * min, eight + 35 * min), moved.recordings.map { it.progStart })
        // The minutes early and late move along.
        assertEquals(eight + 3 * min, moved.recordings[0].start)
        assertEquals(eight + 40 * min, moved.recordings[0].stop)
        assertTrue(planned(moved, guide).isEmpty())
        // Nothing moved: the same book, nothing to save.
        assertSame(moved, RecordRules.moveWithGuide(moved, "pl") { guide })
        // One under way isn't moved, and isn't recorded a second time either.
        val running = book.copy(recordings = listOf(rec("a", eight, eight + 30 * min, RecState.RECORDING)))
        assertSame(running, RecordRules.moveWithGuide(running, "pl") { guide.take(1) })
        assertTrue(planned(running, guide.take(1)).isEmpty())
        // The next episode is another one, even where the guide lets it start a minute early.
        assertEquals(listOf(eight + 29 * min), planned(running, listOf(Program(eight + 29 * min, eight + 60 * min, "Bab Al-Hara", ""))).map { it.progStart })
    }

    /** 11.3: a playlist edited (a new server) or removed. */
    @Test
    fun plannedOnesFollowTheirPlaylist() {
        val ch = Channel(id = "ch1", name = "MBC 1", group = "Arabic", url = "http://new/1.ts")
        val book = RecordBook(
            recordings = listOf(rec("a", t0, t0 + min), rec("b", t0, t0 + min, RecState.DONE), rec("c", t0, t0 + min).copy(channelId = "gone"), rec("d", t0, t0 + min).copy(playlistId = "other")),
            rules = listOf(rule, rule.copy(id = "r2", playlistId = "other")),
        )
        val fresh = RecordRules.refreshed(book, "pl", { id -> ch.takeIf { it.id == id } }) { Triple(it.url, "ua", "") }
        assertEquals(listOf("http://new/1.ts", "old", "old", "old"), fresh.recordings.map { it.url })
        assertEquals("ua", fresh.recordings[0].userAgent)
        assertSame(fresh, RecordRules.refreshed(fresh, "pl", { id -> ch.takeIf { it.id == id } }) { Triple(it.url, "ua", "") })
        val without = RecordRules.withoutPlaylist(book, "pl")
        assertEquals(listOf("b", "d"), without.recordings.map { it.id })
        assertEquals(listOf("r2"), without.rules.map { it.id })
    }

    /** 11.3: a file name's limit is in bytes: 120 Hindi letters are 360. */
    @Test
    fun aLongNameFitsItsFile() {
        assertEquals("News", fitName("News"))
        val hindi = fitName("क".repeat(120))
        assertEquals(66, hindi.length)
        assertTrue(hindi.toByteArray().size <= 200)
        // Never half a letter.
        assertEquals("😀".repeat(50), fitName("😀".repeat(60)))
    }

    /** 11.3: a recording from a locked group needs the PIN, as its channel does. */
    @Test
    fun lockedGroupsKeepTheirRecordings() {
        val r = rec("a", t0, t0 + min, RecState.DONE)
        val s = Settings(pin = "1234", lockAdult = true, lockedGroups = mapOf("pl" to listOf("Films")))
        assertTrue(recordingLocked(r.copy(group = "Films"), s, unlocked = false))
        assertTrue(recordingLocked(r.copy(group = "XXX"), s, unlocked = false))
        assertFalse(recordingLocked(r.copy(group = "Films"), s, unlocked = true))
        assertFalse(recordingLocked(r.copy(group = "News"), s, unlocked = false))
        assertFalse(recordingLocked(r.copy(group = "Films"), s.copy(pin = ""), unlocked = false))
        // Made before 11.3: its group isn't known.
        assertFalse(recordingLocked(r, s, unlocked = false))
    }

    /** 12.5: only what is saved, old and not kept goes by itself, and nothing until that is switched on. */
    @Test
    fun oldOnesGo() {
        val day = 86_400_000L
        val now = t0 + 100 * day
        fun old(id: String, days: Int, state: RecState = RecState.DONE) = rec(id, now - days * day, now - days * day + min, state)
        val all = listOf(
            old("new", 2), old("old", 40), old("kept", 40).copy(keep = true), old("failed", 40, RecState.FAILED),
            old("planned", 40), old("now", 40, RecState.RECORDING),
        ).map { if (it.id == "planned") it.copy(state = RecState.SCHEDULED) else it }
        assertEquals(listOf("old", "failed"), oldRecordings(all, 30, now).map { it.id })
        assertTrue(oldRecordings(all, 0, now).isEmpty())
        assertTrue(oldRecordings(all, 60, now).isEmpty())
        // The day it ended counts, and a clock gone back (a box without one of its own) deletes nothing.
        assertTrue(oldRecordings(all, 30, t0).isEmpty())
        assertEquals(0, Settings().recordKeepDays)
    }

    @Test
    fun theOrdersOfTheSaved() {
        val all = listOf(
            rec("b", t0, t0 + min, RecState.DONE).copy(title = "beta", size = 5),
            rec("a", t0 + 5 * min, t0 + 6 * min, RecState.DONE).copy(title = "Alpha", size = 1),
            rec("c", t0 + 2 * min, t0 + 3 * min, RecState.DONE).copy(title = "Gamma", size = 9),
        )
        fun order(s: RecSort) = s.of(all).joinToString("") { it.id }
        assertEquals(listOf("acb", "bca", "cba", "abc"), RecSort.entries.map { order(it) })
        assertEquals(RecSort.NEWEST, RecSort.from(""))
        assertEquals(RecSort.NAME, RecSort.from("NAME"))
    }
}
