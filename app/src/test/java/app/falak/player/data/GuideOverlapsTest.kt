package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 11.7: a channel's guide with two programmes on at the same time (the owner's AMC Thriller). */
class GuideOverlapsTest {
    private fun at(h: Int, m: Int) = (h * 60 + m) * 60_000L
    private fun p(h: Int, m: Int, h2: Int, m2: Int, title: String) = Program(at(h, m), at(h2, m2), title, "")
    private fun List<Program>.say() = joinToString { "${it.start / 60_000 / 60}:${it.start / 60_000 % 60}-${it.stop / 60_000 / 60}:${it.stop / 60_000 % 60} ${it.title}" }

    private fun assertOneAtATime(list: List<Program>) {
        for (i in 1 until list.size) assertTrue(list.say(), list[i].start >= list[i - 1].stop)
    }

    @Test
    fun twoFeedsInOneListComeApart() {
        val one = listOf(p(8, 0, 9, 48, "Saw"), p(9, 48, 10, 40, "Orphan"), p(10, 40, 12, 18, "The Invoking"), p(12, 18, 14, 0, "Asmodexia"))
        val two = listOf(p(8, 20, 10, 20, "Orphan"), p(10, 20, 12, 1, "Asmodexia"), p(12, 1, 13, 40, "The Invoking"))
        val out = GuideOverlaps.clear((one + two).sortedBy { it.start })
        assertOneAtATime(out)
        assertEquals(one.say(), out.say())
        // Now and next are of the same feed.
        assertEquals("The Invoking", Epg.current(out, at(11, 50))!!.title)
        assertEquals("Asmodexia", Epg.next(out, at(11, 50))!!.title)
    }

    @Test
    fun theOtherFeedFillsWhatIsMissing() {
        val one = listOf(p(8, 0, 9, 0, "A"), p(9, 0, 10, 0, "B"), p(12, 0, 13, 0, "C"), p(13, 0, 15, 0, "D"))
        val two = listOf(p(8, 30, 9, 30, "x"), p(10, 30, 11, 30, "y"))
        val out = GuideOverlaps.clear((one + two).sortedBy { it.start })
        assertEquals(listOf("A", "B", "y", "C", "D"), out.map { it.title })
    }

    @Test
    fun aGoodGuideIsLeftAsItIs() {
        val good = listOf(p(8, 0, 9, 0, "A"), p(9, 0, 10, 0, "B"), p(10, 30, 11, 0, "C"))
        assertSame(good, GuideOverlaps.clear(good))
        assertSame(emptyList<Program>(), GuideOverlaps.clear(emptyList()))
    }

    @Test
    fun aMinuteTooLongIsCut() {
        val out = GuideOverlaps.clear(listOf(p(8, 0, 9, 1, "A"), p(9, 0, 10, 2, "B"), p(10, 0, 11, 0, "C")))
        assertEquals("8:0-9:0 A, 9:0-10:0 B, 10:0-11:0 C", out.say())
    }

    @Test
    fun endTimesThatAreTooLateLoseNoProgramme() {
        val out = GuideOverlaps.clear(listOf(p(8, 0, 9, 25, "A"), p(8, 40, 10, 0, "B"), p(9, 15, 10, 50, "C"), p(10, 5, 11, 20, "D")))
        assertEquals("8:0-8:40 A, 8:40-9:15 B, 9:15-10:5 C, 10:5-11:20 D", out.say())
    }

    /** Whatever comes in: one programme at a time, in order, none longer than it was, and quick. */
    @Test
    fun anythingComesOutInOrder() {
        val r = java.util.Random(7)
        repeat(2_000) {
            val list = List(1 + r.nextInt(40)) { i ->
                val s = r.nextInt(1_400)
                Program(s * 60_000L, (s + 1 + r.nextInt(200)) * 60_000L, "p$i", "story $i")
            }.sortedBy { it.start }
            val out = GuideOverlaps.clear(list)
            assertOneAtATime(out)
            assertTrue(out.isNotEmpty())
            for (o in out) {
                val was = list.first { it.title == o.title }
                assertTrue(o.start == was.start && o.stop <= was.stop && o.stop > o.start && o.desc == was.desc)
            }
        }
    }
}
