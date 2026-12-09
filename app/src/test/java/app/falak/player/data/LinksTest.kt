package app.falak.player.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (8.89) Channel keeps link and logo starts once, and still reads, compares, copies and saves as the data class did. */
class LinksTest {
    private val rnd = java.util.Random(89)

    private fun link(): String = when (rnd.nextInt(9)) {
        0 -> ""
        1 -> "u" + rnd.nextInt(100)
        2 -> "http://host.example:8080/movie/user/pass/" + rnd.nextInt(100_000) + ".mkv"
        3 -> "http://host.example:8080/live/user/pass/" + rnd.nextInt(100_000) + ".ts"
        4 -> "https://image.tmdb.org/t/p/w600_and_h900_bestv2/" + rnd.nextInt(1 shl 30).toString(36) + ".jpg"
        5 -> "http://cdn" + rnd.nextInt(50) + ".example/ch/" + rnd.nextInt(500) + "/index.m3u8"
        6 -> "http://host.example/"
        7 -> "/storage/emulated/0/Download/" + rnd.nextInt(10) + ".m3u"
        else -> "http://h/a?x=" + rnd.nextInt(1000) + "/y"
    }

    @Test
    fun textsComeBackWhole() {
        repeat(50_000) {
            val u = link()
            val l = link()
            val c = Channel(id = "i$it", name = "n", group = "g", url = u, logo = l, seriesId = if (it % 2 == 0) "s" else "")
            assertEquals(u, c.url)
            assertEquals(l, c.logo)
            assertEquals(u.isEmpty() && it % 2 == 0, c.isSeriesFolder)
        }
    }

    @Test
    fun equalExactlyWhenTheTextsAre() {
        repeat(20_000) {
            val u = link()
            val l = link()
            val a = Channel(id = "1", name = "n", group = "g", url = u, logo = l, kind = Kind.MOVIE, added = 3)
            val b = Channel(id = "1", name = "n", group = "g", url = String(u.toCharArray()), logo = String(l.toCharArray()), kind = Kind.MOVIE, added = 3)
            assertEquals(a, b)
            assertEquals(a.hashCode(), b.hashCode())
            val other = link()
            if (other != u) assertNotEquals(a, a.copy(url = other))
        }
    }

    @Test
    fun copyChangesOnlyWhatItIsAsked() {
        val a = Channel(
            id = "1", name = "One", group = "G", url = "http://host.example:8080/live/user/pass/1.ts",
            logo = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/abc.jpg", tvgId = "t", kind = Kind.LIVE,
            userAgent = "ua", referrer = "r", seriesId = "", info = "i", added = 9, rating = "7.1", catchupDays = 3,
            catchupType = "xc", catchupSource = "s",
        )
        val b = a.copy(name = "Two")
        assertEquals("Two", b.name)
        assertEquals(a.url, b.url)
        assertEquals(a.logo, b.logo)
        assertEquals(a.copy(name = "Two"), b)
        val c = a.copy(url = "http://other.example:80/live/x/y/2.ts", logo = "")
        assertEquals("http://other.example:80/live/x/y/2.ts", c.url)
        assertEquals("", c.logo)
        assertEquals(a.catchupSource, c.catchupSource)
        assertEquals(a, c.copy(url = a.url, logo = a.logo))
        assertTrue(a.toString().contains("url=http://host.example:8080/live/user/pass/1.ts"))
    }

    @Test
    fun savedAsTheDataClassWas() {
        val c = Channel(id = "1", name = "One", group = "G", url = "http://h.example:80/live/u/p/1.ts", kind = Kind.MOVIE, added = 5)
        val text = Json.encodeToString(Channel.serializer(), c)
        assertEquals("""{"id":"1","name":"One","group":"G","url":"http://h.example:80/live/u/p/1.ts","kind":"MOVIE","added":5}""", text)
        assertEquals(c, Json.decodeFromString(Channel.serializer(), text))
        val old = """{"id":"2","name":"Two","group":"G","url":"u","logo":"http://img.example.com/a/b.png","catchupDays":2,"unknown":1}"""
        val read = Json { ignoreUnknownKeys = true }.decodeFromString(Channel.serializer(), old)
        assertEquals("http://img.example.com/a/b.png", read.logo)
        assertEquals(2, read.catchupDays)
        assertEquals(Kind.LIVE, read.kind)
    }

    @Test
    fun manyThreadsGetTheSameStarts() {
        val texts = List(20_000) { "http://s" + (it % 300) + ".example:8080/movie/user/pass/" + it + ".mkv" }
        val seen = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val threads = List(4) { t ->
            Thread {
                for (i in texts.indices) {
                    val s = texts[(i + t * 5_000) % texts.size]
                    val h = Links.headOf(s)
                    val start = s.substring(0, s.lastIndexOf('/') + 1)
                    val before = seen.putIfAbsent(start, h)
                    if (before != null) check(before == h) { "$start: $before vs $h" }
                    check(Links.join(h, Links.tailOf(s, h)) == s)
                }
            }.apply { start() }
        }
        threads.forEach { it.join() }
        assertEquals(300, seen.size)
    }

    /** nameWords runs each pattern only where it can match: where it is skipped, it would have changed nothing. */
    @Test
    fun skippedPatternsWouldChangeNothing() {
        val combining = Regex("\\p{Mn}+")
        val superscript = Regex("[\\u1D00-\\u1DBF\\u2070-\\u209F]+")
        val brackets = Regex("[\\[(][^\\])]*[\\])]")
        val pool = "abcXYZ 019|:-–[](){}éèüñçáअ्ًٌبتᴴᴰᶠ⁴ᴷˢًّ̧́😀&"
        repeat(100_000) {
            val raw = String(CharArray(rnd.nextInt(24)) { pool[rnd.nextInt(pool.length)] })
            val t = java.text.Normalizer.normalize(raw.lowercase(), java.text.Normalizer.Form.NFD)
            val mark = hasNonSpacingMark(t)
            assertEquals(t, mark, combining.containsMatchIn(t))
            val sup = t.any { it in 'ᴀ'..'ᶿ' || it in '⁰'..'₟' }
            assertEquals(t, sup, superscript.containsMatchIn(t))
            if (t.indexOf('[') < 0 && t.indexOf('(') < 0) assertFalse(t, brackets.containsMatchIn(t))
        }
    }
}
