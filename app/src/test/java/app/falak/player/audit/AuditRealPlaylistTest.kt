package app.falak.player.audit

import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GuideMatcher
import app.falak.player.data.GuideVerify
import app.falak.player.data.Kind
import app.falak.player.data.M3uParser
import app.falak.player.data.Program
import app.falak.player.data.Repository
import app.falak.player.data.ShortEpg
import app.falak.player.data.XtreamApi
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Audit, phase 3: the owner's own playlist (the repository secret TEST_PLAYLIST_URL; this repository is public).
 * It prints ONLY counts, times and kinds of answers: never a name, a group, a link, the server or the login.
 * Every message from a failure goes through [scrub] first. Skipped when the secret isn't there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AuditRealPlaylistTest {

    private val link: String? = System.getenv("TEST_PLAYLIST_URL")?.trim()?.takeIf { it.isNotEmpty() }
    private val secrets: List<String> by lazy {
        val u = link!!.toHttpUrl()
        listOfNotNull(link, u.host, u.queryParameter("username"), u.queryParameter("password"))
            .filter { it.length >= 3 }.sortedByDescending { it.length }
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun scrub(s: String?): String {
        var t = s.orEmpty()
        for (x in secrets) t = t.replace(x, "***")
        return t.replace(Regex("https?://\\S+"), "<link>").take(160)
    }

    private fun note(name: String, text: String) = println("AUDIT|$name|${scrub(text)}")

    private fun problem(e: Throwable) = "${e.javaClass.simpleName}: ${scrub(e.message)}"

    private fun open(url: String): InputStream {
        val r = http.newCall(Request.Builder().url(url).header("User-Agent", Repository.DEFAULT_UA).build()).execute()
        if (!r.isSuccessful) {
            val c = r.code
            r.close()
            throw java.io.IOException("HTTP $c")
        }
        return r.body!!.byteStream()
    }

    private class Counting(private val inner: InputStream) : InputStream() {
        var n = 0L
        override fun read(): Int = inner.read().also { if (it >= 0) n++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) n += it }
        override fun close() = inner.close()
    }

    private fun mb(n: Long) = String.format(java.util.Locale.US, "%.1f MB", n / 1_048_576.0)

    private fun arabic(s: String) = s.any { it in '\u0600'..'\u06FF' }

    @Test
    fun ownersPlaylist() {
        assumeTrue("No TEST_PLAYLIST_URL secret", link != null)
        val url = link!!
        var channels: List<Channel> = emptyList()

        // 1. The M3U link itself.
        try {
            val t0 = System.nanoTime()
            val raw = Counting(open(url))
            val r = raw.use { M3uParser.parse(BufferedReader(InputStreamReader(it, Charsets.UTF_8), 64 * 1024)) }
            val ms = (System.nanoTime() - t0) / 1_000_000
            channels = r.channels
            val byKind = channels.groupingBy { it.kind }.eachCount()
            note(
                "real m3u",
                "${mb(raw.n)} downloaded and read in $ms ms: ${channels.size} entries " +
                    "(live ${byKind[Kind.LIVE] ?: 0}, films ${byKind[Kind.MOVIE] ?: 0}, series ${byKind[Kind.SERIES] ?: 0}), " +
                    "${channels.map { it.group }.toSet().size} groups; guide link given: ${r.epgUrl.isNotBlank()}",
            )
            note(
                "real m3u quality",
                "names in Arabic ${channels.count { arabic(it.name) }}, without tvg-id ${channels.count { it.tvgId.isBlank() }}, " +
                    "without a logo ${channels.count { it.logo.isBlank() }}, without a group ${channels.count { it.group.isBlank() }}, " +
                    "same link twice ${channels.size - channels.map { it.url }.toSet().size}, " +
                    "replay (catch-up) ${channels.count { it.catchupDays > 0 }}",
            )
        } catch (e: Throwable) {
            note("real m3u", "FAILED ${problem(e)}")
        }

        // 2. The same account through Xtream's player_api (the way the app prefers for these links).
        val u = url.toHttpUrl()
        val user = u.queryParameter("username")
        val pass = u.queryParameter("password")
        if (user == null || pass == null) {
            note("real xtream", "not an Xtream link (no username/password in it): skipped")
            return
        }
        val api = XtreamApi(http, u.newBuilder().encodedPath("/").query(null).build().toString(), user, pass, "")
        var xtream: List<Channel> = emptyList()
        try {
            val t0 = System.nanoTime()
            api.login()
            val loginMs = (System.nanoTime() - t0) / 1_000_000
            val acc = api.account()
            val daysLeft = acc.expires?.let { (it - System.currentTimeMillis()) / 86_400_000L }
            note(
                "real xtream account",
                "login in $loginMs ms; status '${acc.status}', days left ${daysLeft ?: "no end date"}, " +
                    "connections ${acc.active ?: "?"} of ${acc.max ?: "?"}, server time zone given: ${api.serverTimezone().isNotBlank()}",
            )
            val t1 = System.nanoTime()
            xtream = api.loadAll()
            val ms = (System.nanoTime() - t1) / 1_000_000
            val byKind = xtream.groupingBy { it.kind }.eachCount()
            note(
                "real xtream lists",
                "${xtream.size} items in $ms ms (live ${byKind[Kind.LIVE] ?: 0}, films ${byKind[Kind.MOVIE] ?: 0}, " +
                    "series ${byKind[Kind.SERIES] ?: 0})",
            )
        } catch (e: Throwable) {
            note("real xtream", "FAILED ${problem(e)}")
        }

        // 3. The provider's full TV guide (xmltv.php), matched to the live channels.
        val live = (xtream.ifEmpty { channels }).filter { it.kind == Kind.LIVE }
        var guide: Map<String, List<Program>> = emptyMap()
        if (live.isNotEmpty()) {
            try {
                val now = System.currentTimeMillis()
                val t0 = System.nanoTime()
                val raw = Counting(open(api.epgUrl))
                val g = raw.use { Epg.parse(it, GuideMatcher(live), now) }
                val ms = (System.nanoTime() - t0) / 1_000_000
                guide = g.programs
                val keys = live.map { it.epgKey }.toSet()
                val fed = keys.count { !g.programs[it].isNullOrEmpty() }
                val nowOn = keys.count { k -> g.programs[k].orEmpty().any { it.start <= now && now < it.stop } }
                note(
                    "real guide",
                    "${mb(raw.n)} read in $ms ms; the guide lists ${g.channels.size} channels; " +
                        "$fed of ${keys.size} live channels have programmes, $nowOn have one on now; " +
                        "${g.programs.values.sumOf { it.size }} programmes kept",
                )
            } catch (e: Throwable) {
                note("real guide", "FAILED ${problem(e)}")
            }
        }

        // 4. The provider's own short guide for a few channels vs the full guide (are the times right?).
        try {
            val now = System.currentTimeMillis()
            val sample = live.filter { !guide[it.epgKey].isNullOrEmpty() }.let { l -> l.indices.step(maxOf(1, l.size / 12)).map { l[it] } }.take(12)
            val verdicts = sample.mapNotNull { ch ->
                val shortUrl = ShortEpg.urlFor(ch.url) ?: return@mapNotNull null
                val text = open(shortUrl).use { it.readBytes().toString(Charsets.UTF_8) }
                val provider = ShortEpg.parse(text)
                if (provider.isEmpty()) "empty" else when (val v = GuideVerify.judge(guide[ch.epgKey].orEmpty(), provider, now)) {
                    GuideVerify.Agrees -> "agrees"
                    is GuideVerify.Off -> "off ${v.minutes} min"
                    GuideVerify.Wrong -> "another channel's"
                    else -> "unknown"
                }
            }
            note("real guide vs provider", "${verdicts.size} channels compared: " + verdicts.groupingBy { it }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" })
        } catch (e: Throwable) {
            note("real guide vs provider", "FAILED ${problem(e)}")
        }

        // 5. A few live streams: does the first data come, and how fast (one at a time: the account's connections).
        try {
            val picks = live.filter { it.url.isNotBlank() }.let { l -> if (l.size <= 5) l else listOf(l[0], l[l.size / 4], l[l.size / 2], l[3 * l.size / 4], l.last()) }
            val results = picks.map { ch ->
                try {
                    val t0 = System.nanoTime()
                    val req = Request.Builder().url(ch.url).header("User-Agent", Repository.DEFAULT_UA).build()
                    http.newBuilder().readTimeout(15, TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@map "HTTP ${r.code}"
                        val buf = ByteArray(188 * 64)
                        val n = r.body!!.byteStream().read(buf)
                        val ms = (System.nanoTime() - t0) / 1_000_000
                        val kind = when {
                            n > 0 && buf[0] == 0x47.toByte() -> "TS"
                            n > 6 && String(buf, 0, 7) == "#EXTM3U" -> "HLS"
                            else -> "other"
                        }
                        "$kind first bytes in $ms ms"
                    }
                } catch (e: Throwable) {
                    problem(e)
                }
            }
            note("real live streams", "${results.size} tried: " + results.joinToString(" | "))
        } catch (e: Throwable) {
            note("real live streams", "FAILED ${problem(e)}")
        }
    }
}
