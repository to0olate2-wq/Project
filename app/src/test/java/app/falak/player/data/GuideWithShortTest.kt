package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * (8.74) The short answers (one channel's now and next) sit over the full guide without copying it, and a full
 * guide that comes in later keeps them until it says what's on now on those channels.
 */
class GuideWithShortTest {
    private fun p(start: Long, stop: Long, title: String) = Program(start, stop, title, "")

    @Test
    fun answersSitOverTheGuideWithoutCopyingIt() {
        val full = hashMapOf("bbc" to listOf(p(0, 100, "News")), "cnn" to listOf(p(0, 100, "Live")))
        // No answers: the guide itself, not a copy.
        assertSame(full, GuideWithShort.of(full, emptyMap()))

        val shown = GuideWithShort.of(full, mapOf("mbc" to listOf(p(50, 150, "Film"))))
        assertEquals("Film", shown["mbc"]?.single()?.title)
        assertEquals("News", shown["bbc"]?.single()?.title)
        assertNull(shown["nile"])
        assertTrue("mbc" in shown)
        assertEquals(3, shown.size)
        assertEquals(setOf("bbc", "cnn", "mbc"), shown.keys)
        assertEquals(3, shown.entries.count())
        assertFalse(shown.isEmpty())
    }

    @Test
    fun anAnswerForAChannelTheGuideHasIsCountedOnce() {
        val full = mapOf("bbc" to listOf(p(0, 10, "Old")))
        val shown = GuideWithShort.of(full, mapOf("bbc" to listOf(p(50, 150, "Now"))))
        assertEquals("Now", shown["bbc"]?.single()?.title)
        assertEquals(1, shown.size)
        assertEquals(1, shown.entries.count())
    }

    @Test
    fun aNewFullGuideKeepsAnswersItDoesNotCover() {
        val now = 100L
        val short = java.util.concurrent.ConcurrentHashMap(
            mapOf(
                "mbc" to listOf(p(50, 150, "Film")), // the new guide says nothing now: kept
                "bbc" to listOf(p(50, 150, "Short")), // the new guide has now: dropped
                "dw" to listOf(p(0, 90, "Over")), // over: dropped
            ),
        )
        val full = mapOf("bbc" to listOf(p(90, 200, "News")), "mbc" to listOf(p(0, 60, "Earlier")))
        GuideWithShort.dropCovered(short, full, now)
        assertEquals(setOf("mbc"), short.keys)
        val shown = GuideWithShort.of(full, short)
        assertEquals("Film", shown["mbc"]?.single()?.title)
        assertEquals("News", shown["bbc"]?.single()?.title)
    }
}
