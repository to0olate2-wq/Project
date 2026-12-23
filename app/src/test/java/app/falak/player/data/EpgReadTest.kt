package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.InputStream

/** (11.3) A guide file read from a connection that breaks, badly written, or without end times. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class EpgReadTest {
    private val now = Epg.parseTime("20261020140000 +0000")
    private val a = Channel(id = "1", name = "Alpha", group = "News", url = "http://x/1", kind = Kind.LIVE, tvgId = "a")
    private val b = Channel(id = "2", name = "Beta", group = "News", url = "http://x/2", kind = Kind.LIVE, tvgId = "b")

    private fun prog(ch: String, start: String, stop: String?, title: String) =
        "<programme channel=\"$ch\" start=\"20261020$start +0000\"" + (if (stop == null) "" else " stop=\"20261020$stop +0000\"") + "><title>$title</title></programme>"

    private val head = "<?xml version=\"1.0\"?><tv><channel id=\"a\"/><channel id=\"b\"/>"

    /** Gives [text], then breaks as a dropped connection does. */
    private class Dropped(text: String) : InputStream() {
        private val from = text.byteInputStream()
        override fun read(): Int = from.read().also { if (it < 0) throw IOException("unexpected end of stream") }
        override fun read(b: ByteArray, off: Int, len: Int): Int = from.read(b, off, len).also { if (it < 0) throw IOException("unexpected end of stream") }
    }

    private fun matcher() = GuideMatcher(listOf(a, b))

    @Test
    fun aBrokenConnectionIsAnErrorThatKeepsWhatCame() {
        try {
            Epg.parse(Dropped(head + prog("a", "140000", "150000", "News") + "<programme channel=\"b\""), matcher(), now)
            fail("should say the connection broke")
        } catch (e: GuideCut) {
            assertEquals("News", e.part.programs.getValue(a.epgKey).single().title)
            assertTrue(e.part.programs[b.epgKey].isNullOrEmpty())
        }
    }

    @Test
    fun aBadlyWrittenFileGivesWhatCouldBeRead() {
        val read = Epg.parse((head + prog("a", "140000", "150000", "News") + "<programme <<").byteInputStream(), matcher(), now)
        assertEquals("News", read.programs.getValue(a.epgKey).single().title)
    }

    @Test
    fun programmesWithoutAnEndLastUntilTheNext() {
        val list = Epg.parse(
            (
                head + prog("a", "140000", null, "Film") + prog("a", "160000", "163000", "News") +
                    prog("a", "163000", null, "Late") + prog("a", "223000", null, "Night") + "</tv>"
                ).byteInputStream(),
            matcher(), now,
        ).programs.getValue(a.epgKey)
        assertEquals(listOf("Film", "News", "Late", "Night"), list.map { it.title })
        // To the next one; the time given; four hours at most before a gap; half an hour for the last.
        assertEquals(listOf(120L, 30L, 240L, 30L), list.map { (it.stop - it.start) / 60_000 })
    }
}
