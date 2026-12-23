package app.falak.player.data

import java.io.File
import java.util.Collections
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenSubtitles (11.3): the title and year asked for, and a login that has run out. */
class SubtitlesTest {
    @Test
    fun theTitleAndYearAskedFor() {
        fun clean(name: String) = OpenSubtitles.cleanTitle(name, 2026)
        assertEquals("The Matrix" to "1999", clean("EN - The Matrix (1999) [4K]"))
        assertEquals("The Matrix" to "1999", clean("The.Matrix.1999.1080p"))
        // A year in the film's own name.
        assertEquals("1917" to "2019", clean("1917 (2019)"))
        assertEquals("2012" to "2009", clean("2012 (2009)"))
        assertEquals("Blade Runner 2049" to "2017", clean("Blade Runner 2049 (2017)"))
        assertEquals("Wonder Woman 1984" to "2020", clean("Wonder Woman 1984 (2020)"))
        assertEquals("1917" to null, clean("1917"))
        assertEquals("Breaking Bad" to null, clean("|AR| Breaking Bad"))
    }

    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** Logins given out so far; only the last one is good. */
    private var logins = 0
    private var good = ""
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val path = chain.request().url.encodedPath
        val auth = chain.request().header("Authorization").orEmpty()
        asked += path.substringAfterLast('/') + (if (auth.isEmpty()) "" else " $auth")
        val (code, text) = when {
            path.endsWith("/login") -> {
                good = "t${++logins}"
                200 to """{"token":"$good"}"""
            }
            path.endsWith("/download") -> if (auth == "Bearer $good") 200 to """{"link":"https://files.example/a.srt"}""" else 401 to "{}"
            else -> 200 to "1"
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
            .body(text.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test
    fun aLoginThatRanOutIsMadeAgain() {
        val dir = File(System.getProperty("java.io.tmpdir"), "subs-test-" + System.nanoTime())
        val sub = SubtitleResult(7, "en", "x", 1)
        try {
            val mine = OpenSubtitles(http, "key", "me", "secret " + System.nanoTime())
            mine.download(sub, dir)
            mine.download(sub, dir)
            assertEquals(1, logins)
            // A day later that login is no longer taken: a new one, and the file comes.
            good = "another"
            asked.clear()
            assertTrue(mine.download(sub, dir).isFile)
            assertEquals(listOf("download Bearer t1", "login", "download Bearer t2", "a.srt"), asked.toList())
            // Another user name logs in with its own.
            OpenSubtitles(http, "key", "someone else", "pass").download(sub, dir)
            assertEquals(3, logins)
        } finally {
            dir.deleteRecursively()
        }
    }
}
