package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (12.0) "Wrong TV guide?": what the player offers, and the choices kept. */
class GuideFixTest {
    private val now = 1_800_000_000_000L
    private fun p(title: String, from: Int, to: Int) = Program(now + from * 60_000L, now + to * 60_000L, title, "")
    private fun offer(id: String, vararg list: Program) = GuideFix.Offer(id, id, "epgshare01", list.toList())

    @Test
    fun eachProgrammeOnceAndNotTheOneShown() {
        val found = listOf(
            offer("a", p("The News", -10, 20)),
            offer("b", p("The news!", -5, 25)),
            offer("c", p("Later only", 30, 60)),
            offer("d", p("Wrong Show", -10, 20)),
            offer("e", p("Football", -10, 90)),
        )
        val worth = GuideFix.worth(found, p("Wrong show", -10, 20), now)
        assertEquals(listOf("a", "e"), worth.map { it.guideId })
        assertEquals(1, GuideFix.worth(found, null, now, most = 1).size)
    }

    @Test
    fun whatWasPickedIsReadBack() {
        val kept = GuideFix.Kept(mapOf("bbc1.uk" to listOf(p("A \"quoted\" show", 0, 30)), "none" to emptyList()), reload = true)
        val back = GuideFix.read(GuideFix.write(kept))
        assertTrue(back.reload)
        assertEquals(kept.byKey, back.byKey)
        // A file cut short is nothing, not a crash.
        assertTrue(GuideFix.read(GuideFix.write(kept).dropLast(9)).byKey.isEmpty())
        assertTrue(GuideFix.read("").byKey.isEmpty())
    }
}
