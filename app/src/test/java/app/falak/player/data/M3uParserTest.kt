package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) What an M3U's lines say about guides, link headers and replay. */
class M3uParserTest {
    private fun read(text: String) = M3uParser.parse(text.reader().buffered())
    private fun one(line: String, url: String = "http://tv.example/1.ts", header: String = "#EXTM3U") =
        read("$header\n$line\n$url\n").channels.single()

    @Test
    fun everyGuideOfTheFirstLine() {
        assertEquals("http://a/1.xml\nhttp://b/2.xml.gz", read("#EXTM3U url-tvg=\"http://a/1.xml, http://b/2.xml.gz\"\n").epgUrl)
        assertEquals("http://a/g?ch=1,2", read("#EXTM3U x-tvg-url=\"http://a/g?ch=1,2\"\n").epgUrl)
        // An empty one doesn't hide the next.
        assertEquals("http://b/2.xml", read("#EXTM3U url-tvg=\"\" x-tvg-url=\"http://b/2.xml\"\n").epgUrl)
        assertEquals("", read("#EXTM3U\n").epgUrl)
    }

    @Test
    fun headersAfterTheLink() {
        val a = one("#EXTINF:-1,One", "http://tv.example/1.m3u8|User-Agent=My%20TV/1.0+x&Referer=http://site.example/")
        assertEquals("http://tv.example/1.m3u8", a.url)
        assertEquals("My TV/1.0+x", a.userAgent)
        assertEquals("http://site.example/", a.referrer)
        // A "|" that isn't followed by headers is the link's own.
        val b = "http://tv.example/play?id=a|b=1"
        assertEquals(b, one("#EXTINF:-1,Two", b).url)
        // The item keeps the number it had (favorites point at it).
        assertEquals(stableId("One|http://tv.example/1.m3u8|User-Agent=X"), one("#EXTINF:-1,One", "http://tv.example/1.m3u8|User-Agent=X").id)
    }

    @Test
    fun aChannelsOwnZeroDaysMeansNoReplay() {
        val header = "#EXTM3U catchup=\"default\" catchup-days=\"7\" catchup-source=\"http://x/{utc}\""
        assertEquals(7, one("#EXTINF:-1,A", header = header).catchupDays)
        assertFalse(one("#EXTINF:-1 catchup-days=\"0\",A", header = header).hasCatchup)
        assertFalse(one("#EXTINF:-1 tvg-rec=\"0\",A", header = header).hasCatchup)
        assertEquals(3, one("#EXTINF:-1 catchup-days=\"3\" tvg-rec=\"0\",A", header = header).catchupDays)
        assertFalse(one("#EXTINF:-1 tvg-rec=\"0\",A").hasCatchup)
    }

    @Test
    fun tellsAWebPageFromAPlaylist() {
        fun page(s: String) = M3uParser.isPage(s.reader().buffered())
        assertTrue(page("\n  <!DOCTYPE html><html>"))
        assertTrue(page("\uFEFF<html>"))
        assertTrue(page("{\"error\":\"expired\"}"))
        assertFalse(page("\uFEFF#EXTM3U\n"))
        assertFalse(page("http://tv.example/1.ts\n"))
        assertFalse(page(""))
        // The reader is left at its start.
        val r = "#EXTM3U\n#EXTINF:-1,A\nhttp://x/1.ts\n".reader().buffered()
        M3uParser.isPage(r)
        assertEquals(1, M3uParser.parse(r).channels.size)
        assertTrue(read("#EXTINF:-1,A\nhttp://x/1.ts\n").marked)
        assertFalse(read("Your account has expired\n").marked)
    }
}
