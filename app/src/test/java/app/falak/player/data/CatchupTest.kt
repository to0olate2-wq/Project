package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Links to past programmes (11.3: Kodi's longer placeholders, Xtream links with an ending). */
class CatchupTest {
    private val start = 1_700_000_000_000L
    private val prog = Program(start, start + 90 * 60_000L, "News", "")
    private val now = start + 5 * 3_600_000L

    private fun ch(url: String, type: String = "", source: String = "") =
        Channel(id = "1", name = "One", group = "News", url = url, kind = Kind.LIVE, catchupDays = 7, catchupType = type, catchupSource = source)

    private fun filled(source: String) = Catchup.url(ch("http://h/x.m3u8", "default", source), prog, "", now)

    private fun local(pattern: String, at: Long) = SimpleDateFormat(pattern, Locale.US).format(Date(at))

    @Test
    fun placeholders() {
        assertEquals("http://h/${start / 1000}/5400", filled("http://h/{utc}/{duration}"))
        assertEquals("http://h/90/5400", filled("http://h/{duration:60}/\${duration}"))
        assertEquals("http://h/300/18000", filled("http://h/\${offset:60}/{offset}"))
        // A zero divider is no reason to fail.
        assertEquals("http://h/5400", filled("http://h/{duration:0}"))
        assertEquals("http://h/" + local("yyyyMMddHHmmss", start), filled("http://h/{utc:YmdHMS}"))
        assertEquals("http://h/" + local("yyyy-MM-dd:HH-mm", start + 90 * 60_000L), filled("http://h/\${end:Y-m-d:H-M}"))
        assertEquals("http://h/" + local("yyyy", now), filled("http://h/{lutc:Y}"))
        assertEquals("http://h/90/" + local("yyyy-MM-dd:HH-mm", start) + "/1.ts", filled("http://h/{duration:60}/{Y}-{m}-{d}:{H}-{M}/1.ts"))
    }

    @Test
    fun xtreamLinks() {
        val time = "2023-11-14:22-13"
        assertEquals("http://h/timeshift/u/p/90/$time/12.ts", Catchup.url(ch("http://h/live/u/p/12.ts", "xc"), prog, "UTC", now))
        assertEquals("http://h/timeshift/u/p/90/$time/12.ts", Catchup.url(ch("http://h/u/p/12"), prog, "UTC", now))
        assertEquals("http://h/timeshift/u/p/90/$time/12.ts", Catchup.url(ch("http://h/u/p/12.ts"), prog, "UTC", now))
        assertEquals("http://h/timeshift/u/p/90/$time/12.m3u8", Catchup.url(ch("http://h/u/p/12.m3u8", "xc"), prog, "UTC", now))
        // The playlist says how: that comes first for a link that only might be Xtream's.
        assertEquals("http://r/${start / 1000}", Catchup.url(ch("http://h/a/b/12.ts", "", "http://r/{utc}"), prog, "UTC", now))
        assertNull(Catchup.url(ch("http://h/a/b/news.ts"), prog, "UTC", now))
    }
}
