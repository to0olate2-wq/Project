package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** (10.1) Lines the provider wrote badly keep what can be kept. */
class M3uBrokenLinesTest {
    private fun names(text: String) = M3uParser.parse(text.reader().buffered()).channels.map { it.name }

    @Test
    fun aQuoteNeverClosedKeepsTheName() {
        val text = "#EXTM3U\n" +
            "#EXTINF:-1 group-title=\"A,Quote never closed\n" +
            "http://tv.example/3.ts\n" +
            "#EXTINF:-1 tvg-id=\"x\" group-title=\"News, World\",BBC World, HD\n" +
            "http://tv.example/4.ts\n" +
            "#EXTINF:-1 tvg-id=\"y\",Name with \"a quote\n" +
            "http://tv.example/5.ts\n"
        assertEquals(listOf("Quote never closed", "BBC World, HD", "Name with \"a quote"), names(text))
    }

    @Test
    fun theTitleCommaIsUnchangedForGoodLines() {
        assertEquals(10, M3uParser.titleComma("#EXTINF:-1,Name"))
        assertEquals(-1, M3uParser.titleComma("#EXTINF:-1 tvg-id=\"a\""))
        assertEquals(28, M3uParser.titleComma("#EXTINF:-1 group-title=\"a,b\",Name"))
    }
}
