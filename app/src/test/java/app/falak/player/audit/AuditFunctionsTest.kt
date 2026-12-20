package app.falak.player.audit

import androidx.test.core.app.ApplicationProvider
import app.falak.player.FalakApp
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GuideMatcher
import app.falak.player.data.M3uParser
import app.falak.player.data.XtreamApi
import app.falak.player.data.mine
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

/**
 * Audit, phase 3: the functions the brief lists, on made-up inputs (no network). Each test prints one
 * "AUDIT|name|result" line that CI collects into the audit's summary.
 */
@RunWith(RobolectricTestRunner::class)
class AuditFunctionsTest {

    private fun note(name: String, text: String) = println("AUDIT|$name|$text")

    private fun parse(text: String) = M3uParser.parse(BufferedReader(StringReader(text)))

    // ---- M3U ----

    @Test
    fun m3uHealthy() {
        val text = """
            #EXTM3U url-tvg="http://guide.example/epg.xml"
            #EXTINF:-1 tvg-id="news.one" tvg-name="News One" tvg-logo="http://img.example/n1.png" group-title="News",News One
            http://tv.example/live/u/p/1.ts
            #EXTINF:-1 tvg-id="sport.two" tvg-logo="http://img.example/s2.png" group-title="Sports",Sport Two HD
            http://tv.example/live/u/p/2.m3u8
            #EXTINF:-1 group-title="Films",A Film (2020)
            http://tv.example/movie/u/p/3.mkv
        """.trimIndent()
        val r = parse(text)
        assertEquals(3, r.channels.size)
        val a = r.channels[0]
        assertEquals("News One", a.name)
        assertEquals("News", a.group)
        assertEquals("news.one", a.tvgId)
        assertEquals("http://img.example/n1.png", a.logo)
        assertEquals("http://tv.example/live/u/p/1.ts", a.url)
        assertEquals("http://guide.example/epg.xml", r.epgUrl)
        note("m3u healthy", "3 of 3 read; name, group, tvg-id, logo, link and guide link right; kinds: " +
            r.channels.joinToString(", ") { it.kind.name.lowercase() })
    }

    @Test
    fun m3uHuge() {
        val n = 60_000
        val sb = StringBuilder(n * 140).append("#EXTM3U\n")
        for (i in 0 until n) {
            sb.append("#EXTINF:-1 tvg-id=\"c$i\" tvg-logo=\"http://img.example/$i.png\" group-title=\"Group ${i % 300}\",Channel $i\n")
            sb.append("http://tv.example/live/u/p/$i.ts\n")
        }
        val text = sb.toString()
        parse(text) // warm up the JIT once, as a running app would be
        val t0 = System.nanoTime()
        val r = parse(text)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(n, r.channels.size)
        assertEquals(300, r.channels.map { it.group }.toSet().size)
        note("m3u 60,000 channels", "$n read in $ms ms on the CI machine (${text.length / 1_048_576} MB of text)")
    }

    @Test
    fun m3uArabicUtf8() {
        val text = "\uFEFF#EXTM3U\n" +
            "#EXTINF:-1 tvg-id=\"mbc1\" group-title=\"عربي | أخبار\",الجزيرة مباشر\n" +
            "http://tv.example/live/u/p/10.ts\n" +
            "#EXTINF:-1 group-title=\"أفلام\",فيلم الرسالة (1976)\n" +
            "http://tv.example/movie/u/p/11.mp4\n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val r = M3uParser.parse(BufferedReader(java.io.InputStreamReader(bytes.inputStream(), Charsets.UTF_8)))
        assertEquals(2, r.channels.size)
        assertEquals("الجزيرة مباشر", r.channels[0].name)
        assertEquals("عربي | أخبار", r.channels[0].group)
        assertEquals("فيلم الرسالة (1976)", r.channels[1].name)
        note("m3u Arabic / UTF-8 with a byte-order mark", "2 of 2 read, Arabic names and groups unchanged")
    }

    @Test
    fun m3uBrokenLines() {
        val text = "#EXTM3U\r\n" +
            "#EXTINF:-1 group-title=\"A\",Good 1\r\n" +
            "http://tv.example/1.ts\r\n" +
            "#EXTINF:-1 group-title=\"A\",Info but no link\r\n" +
            "#EXTINF:-1 group-title=\"A\",Good 2\r\n" +
            "\r\n" +
            "http://tv.example/2.ts\r\n" +
            "http://tv.example/link-without-info.ts\r\n" +
            "#EXTINF:-1 group-title=\"A,Quote never closed\r\n" +
            "http://tv.example/3.ts\r\n" +
            "#EXTINF:-1,\r\n" +
            "http://tv.example/4.ts\r\n" +
            "#EXTINF:-1 group-title=\"A\",Last line has no link"
        val r = try {
            parse(text)
        } catch (e: Exception) {
            fail("A broken playlist threw ${e.javaClass.simpleName}")
            return
        }
        val names = r.channels.map { it.name }
        assertTrue("Good 1" in names)
        assertTrue("Good 2" in names)
        val good2 = r.channels.first { it.name == "Good 2" }
        assertEquals("http://tv.example/2.ts", good2.url)
        note(
            "m3u broken lines",
            "no crash; ${r.channels.size} kept of 5 links: " + r.channels.joinToString("; ") { "'${it.name}' (${it.group.ifEmpty { "no group" }})" },
        )
    }

    @Test
    fun m3uNoTvgId() {
        val r = parse("#EXTM3U\n#EXTINF:-1 group-title=\"News\",Plain Name\nhttp://tv.example/9.ts\n")
        val c = r.channels.single()
        assertEquals("", c.tvgId)
        assertTrue("A channel without tvg-id still gets a guide key", c.epgKey.isNotBlank())
        // A guide that names the channel the same way feeds it.
        val now = System.currentTimeMillis()
        val xml = guideXml(listOf("Plain Name"), now, perChannel = 3, ids = listOf("whatever.id"))
        val g = Epg.parse(xml.byteInputStream(), GuideMatcher(listOf(c)), now)
        note("m3u without tvg-id", "guide key '${c.epgKey}'; matched by name in a guide: ${g.programs[c.epgKey]?.size ?: 0} programmes")
    }

    // ---- Xtream ----

    /** A tiny HTTP server on this machine (Android's test classpath has no com.sun.net.httpserver). */
    private class Fake(val answer: (String) -> Pair<Int, String>, val delayMs: Long) : AutoCloseable {
        private val socket = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort
        init {
            Thread {
                while (!socket.isClosed) {
                    val c = try { socket.accept() } catch (e: Exception) { break }
                    Thread {
                        c.use { s ->
                            val r = s.getInputStream().bufferedReader()
                            val first = r.readLine() ?: return@use
                            while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break }
                            if (delayMs > 0) Thread.sleep(delayMs)
                            val (code, body) = answer(first.split(" ").getOrElse(1) { "/" })
                            val b = body.toByteArray()
                            val o = s.getOutputStream()
                            o.write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            o.write(b)
                            o.flush()
                        }
                    }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }.start()
        }
        override fun close() = socket.close()
    }

    private fun server(delayMs: Long = 0, answer: (String) -> Pair<Int, String>) = Fake(answer, delayMs)

    private fun xtream(s: Fake, timeoutS: Long = 10): XtreamApi {
        val http = OkHttpClient.Builder().readTimeout(timeoutS, TimeUnit.SECONDS).connectTimeout(timeoutS, TimeUnit.SECONDS).build()
        return XtreamApi(http, "http://127.0.0.1:${s.port}", "user", "pass", "")
    }

    private fun loginProblem(api: XtreamApi): String? = try {
        api.login()
        null
    } catch (e: Exception) {
        "${e.javaClass.simpleName}: ${e.message}"
    }

    @Test
    fun xtreamWrongLogin() {
        val s = server { 200 to """{"user_info":{"auth":0}}""" }
        try {
            val p = loginProblem(xtream(s))
            assertTrue(p != null && "Login failed" in p)
            note("xtream wrong login", "refused with: $p")
        } finally { s.close() }
    }

    @Test
    fun xtreamExpired() {
        val ended = System.currentTimeMillis() / 1000 - 86_400
        val s = server { 200 to """{"user_info":{"auth":1,"status":"Expired","exp_date":"$ended","active_cons":"0","max_connections":"1"},"server_info":{}}""" }
        try {
            val api = xtream(s)
            val p = loginProblem(api)
            assertTrue(p != null && "Expired" in p)
            val acc = api.account()
            assertEquals(false, acc.isActive)
            note("xtream expired account", "refused with: $p; account read as '${acc.status}', end date known: ${acc.expires != null}")
        } finally { s.close() }
    }

    @Test
    fun xtreamTimeout() {
        val s = server(delayMs = 4_000) { 200 to """{"user_info":{"auth":1}}""" }
        try {
            val t0 = System.nanoTime()
            val p = loginProblem(xtream(s, timeoutS = 1))
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue(p != null)
            note("xtream timeout", "gave up after $ms ms with: $p")
        } finally { s.close() }
    }

    @Test
    fun xtreamBadJson() {
        val bodies = listOf(
            "<html>Not found</html>",
            """{"user_info":""",
            "",
            """{"user_info":{"auth":"1","status":"Active"}}""",
        )
        val results = bodies.map { body ->
            val s = server { 200 to body }
            try { loginProblem(xtream(s)) ?: "accepted" } finally { s.close() }
        }
        assertTrue(results.take(3).all { it != "accepted" })
        // The lists themselves: a broken answer in the middle of the channels.
        val s = server { uri ->
            when {
                "get_live_categories" in uri -> 200 to """[{"category_id":"1","category_name":"News"}]"""
                "get_live_streams" in uri -> 200 to """[{"stream_id":1,"name":"One","category_id":"1"},{"stream_id":2,"name":"Two","category_id":"1"},{"stream_id":"""
                "action=" in uri -> 200 to "[]"
                else -> 200 to """{"user_info":{"auth":1,"status":"Active"},"server_info":{}}"""
            }
        }
        val lists = try {
            "${xtream(s).loadAll().size} channels kept"
        } catch (e: Exception) {
            "the whole list failed: ${e.javaClass.simpleName}: ${e.message}"
        } finally { s.close() }
        note("xtream broken JSON", "login answers: " + results.joinToString(" | ") + "; a channel list cut off: $lists")
    }

    // ---- TV guide ----

    private fun guideXml(names: List<String>, now: Long, perChannel: Int, ids: List<String>? = null, offset: String = "+0000"): String {
        val f = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT" + offset.take(3) + ":" + offset.takeLast(2)) }
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n")
        names.forEachIndexed { i, n ->
            sb.append("<channel id=\"${ids?.get(i) ?: "c$i"}\"><display-name>$n</display-name></channel>\n")
        }
        val start = now - now % 1_800_000 - 3_600_000
        names.forEachIndexed { i, _ ->
            val id = ids?.get(i) ?: "c$i"
            for (k in 0 until perChannel) {
                val a = start + k * 1_800_000L
                sb.append("<programme start=\"${f.format(a)} $offset\" stop=\"${f.format(a + 1_800_000)} $offset\" channel=\"$id\">")
                    .append("<title>Show $k</title><desc>Programme $k on $id, a made-up story long enough to look real.</desc></programme>\n")
            }
        }
        return sb.append("</tv>\n").toString()
    }

    @Test
    fun guideBig() {
        val now = System.currentTimeMillis()
        val names = (0 until 1_000).map { "Channel $it" }
        val chans = names.mapIndexed { i, n -> Channel("id$i", n, "G", "http://tv.example/$i.ts", tvgId = "c$i") }
        val xml = guideXml(names, now, perChannel = 150)
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(xml.toByteArray()) } }.toByteArray()
        Epg.parse(gz.inputStream(), GuideMatcher(chans), now) // warm up
        val t0 = System.nanoTime()
        val g = Epg.parse(gz.inputStream(), GuideMatcher(chans), now)
        val ms = (System.nanoTime() - t0) / 1_000_000
        val kept = g.programs.values.sumOf { it.size }
        assertEquals(1_000, g.programs.size)
        note(
            "guide 150,000 programmes",
            "${xml.length / 1_048_576} MB XMLTV (${gz.size / 1024} KB gzipped) read in $ms ms; 1,000 of 1,000 channels fed; " +
                "$kept programmes kept (the next 48 h only)",
        )
    }

    @Test
    fun guideTimeZones() {
        val now = System.currentTimeMillis()
        val ch = Channel("a", "Zone", "G", "http://tv.example/a.ts", tvgId = "c0")
        val utc = Epg.parse(guideXml(listOf("Zone"), now, 4).byteInputStream(), GuideMatcher(listOf(ch)), now).programs[ch.epgKey].orEmpty()
        val plus3 = Epg.parse(guideXml(listOf("Zone"), now, 4, offset = "+0300").byteInputStream(), GuideMatcher(listOf(ch)), now).programs[ch.epgKey].orEmpty()
        val minus5 = Epg.parse(guideXml(listOf("Zone"), now, 4, offset = "-0500").byteInputStream(), GuideMatcher(listOf(ch)), now).programs[ch.epgKey].orEmpty()
        assertEquals(utc.map { it.start }, plus3.map { it.start })
        assertEquals(utc.map { it.start }, minus5.map { it.start })
        note("guide time zones", "the same programme written in +0000, +0300 and -0500 gives the same time (${utc.size} programmes compared)")
    }

    @Test
    fun guideChannelWithout() {
        val now = System.currentTimeMillis()
        val fed = Channel("a", "Has Guide", "G", "http://tv.example/a.ts", tvgId = "c0")
        val none = Channel("b", "No Guide Here", "G", "http://tv.example/b.ts", tvgId = "missing.id")
        val g = Epg.parse(guideXml(listOf("Has Guide"), now, 4).byteInputStream(), GuideMatcher(listOf(fed, none)), now)
        assertTrue(g.programs[fed.epgKey].orEmpty().isNotEmpty())
        assertTrue(g.programs[none.epgKey].isNullOrEmpty())
        note("guide: a channel it doesn't have", "no crash; that channel simply has no programmes, the other keeps its ${g.programs[fed.epgKey]?.size}")
    }

    // ---- saved after the app restarts ----

    @Test
    fun favoritesAndSettingsSurviveARestart() {
        val app = ApplicationProvider.getApplicationContext<FalakApp>()
        val repo = app.repo
        repo.toggleFavorite("audit-list", "audit-channel")
        repo.updateSettings { it.copy(accent = "teal", stillWatchingHours = 4) }
        val file = File(app.filesDir, "state.json")
        val json = Json { ignoreUnknownKeys = true }
        var back: AppState? = null
        val until = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < until) {
            back = runCatching { json.decodeFromString(AppState.serializer(), file.readText()) }.getOrNull()
            if (back != null && back.settings.accent == "teal") break
            Thread.sleep(100)
        }
        val s = back ?: run { fail("state.json wasn't written"); return }
        assertTrue("audit-channel" in s.favorites[s.mine("audit-list")].orEmpty())
        assertEquals("teal", s.settings.accent)
        assertEquals(4, s.settings.stillWatchingHours)
        note("favorites and settings after a restart", "read back from the saved file as a new start would: favorite kept, 2 settings kept")
    }

    @Test
    fun damagedSaveDoesNotEmptyTheApp() {
        // SafeFile keeps the last good copy: a half-written state.json must not lose everything.
        val dir = createTempDir("audit")
        val f = File(dir, "state.json")
        app.falak.player.data.SafeFile.write(f, """{"favorites":{"p":["c"]}}""", sync = false)
        app.falak.player.data.SafeFile.write(f, """{"favorites":{"p":["c","d"]}}""", sync = false)
        f.writeText("""{"favorites":{"p":["c","d""") // cut off, as by a power cut mid-write
        val json = Json { ignoreUnknownKeys = true }
        val got = app.falak.player.data.SafeFile.read(f) { json.decodeFromString(AppState.serializer(), it) }
        dir.deleteRecursively()
        note("a damaged save file", if (got == null) "NOT recovered: the app would start empty" else "recovered the last good copy: ${got.favorites["p"]}")
    }
}
