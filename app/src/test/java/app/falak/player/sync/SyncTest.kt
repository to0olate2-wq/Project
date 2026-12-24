package app.falak.player.sync

import androidx.test.core.app.ApplicationProvider
import app.falak.player.FalakApp
import app.falak.player.data.FavList
import app.falak.player.data.Playlist
import app.falak.player.data.SourceType
import app.falak.player.data.SyncBundle
import app.falak.player.data.SyncPlaylist
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The sharing server for real, over a local socket: page, code check, copy, add, merge, rename, remove. */
@RunWith(RobolectricTestRunner::class)
class SyncTest {

    @Test
    fun shareCopyAndMerge() {
        val repo = ApplicationProvider.getApplicationContext<FalakApp>().repo
        repo.update {
            it.copy(
                playlists = listOf(Playlist("a", "Home", SourceType.M3U_URL, "http://example.com/a.m3u")),
                favorites = mapOf("a" to listOf("ch1")),
                favLists = mapOf("a" to listOf(FavList("l1", "Sports", listOf("ch2")))),
            )
        }
        val server = SyncServer(repo, "Test TV") {}
        val port = server.start()
        val http = OkHttpClient()
        val base = "http://127.0.0.1:$port"
        val jsonType = "application/json".toMediaType()
        try {
            val page = http.newCall(Request.Builder().url("$base/").build()).execute().use { it.body!!.string() }
            assertTrue("page served", page.contains("The Player") && page.contains("Test TV"))

            val wrong = http.newCall(Request.Builder().url("$base/api/playlists").header("X-Code", "nope").build()).execute()
            assertEquals(403, wrong.code)
            wrong.close()

            // Another device copies everything from this one.
            val bundle = runBlocking { SyncClient.fetch(SyncClient.connect(http, "127.0.0.1:$port", server.code)) }
            assertEquals(listOf("Home"), bundle.playlists.map { it.playlist.name })
            assertEquals(listOf("ch1"), bundle.favorites["a"])

            // A phone browser adds a playlist.
            // The browser page still copies a backup with the code (marked as the page).
            http.newCall(Request.Builder().url("$base/api/bundle?page=1").header("X-Code", server.code).build()).execute().use {
                assertEquals(200, it.code)
            }
            val add = """{"type":"m3u","name":"From phone","url":"http://example.com/b.m3u"}""".toRequestBody(jsonType)
            http.newCall(Request.Builder().url("$base/api/playlists").header("X-Code", server.code).post(add).build()).execute().use {
                assertEquals(200, it.code)
            }
            assertEquals(listOf("Home", "From phone"), repo.state.value.playlists.map { it.name })
            // (11.4) A MAC address it can't read is said so, and nothing is added.
            val mac = """{"type":"mac","url":"http://127.0.0.1:1/c/","mac":"00:1A:79"}""".toRequestBody(jsonType)
            http.newCall(Request.Builder().url("$base/api/playlists").header("X-Code", server.code).post(mac).build()).execute().use {
                assertEquals(400, it.code)
                assertTrue(it.body!!.string().contains("MAC address isn't right"))
            }
            assertEquals(2, repo.state.value.playlists.size)

            // Another device sends its playlists: the same one is merged, a new one is added.
            val incoming = SyncBundle(
                from = "Phone",
                playlists = listOf(
                    SyncPlaylist(Playlist("zz", "Home renamed", SourceType.M3U_URL, "http://example.com/a.m3u/")),
                    SyncPlaylist(Playlist("c", "Films", SourceType.M3U_FILE, "/elsewhere/c.m3u"), m3u = "#EXTM3U\n#EXTINF:-1,One\nhttp://x/1\n"),
                ),
                favorites = mapOf("zz" to listOf("ch9")),
                favLists = mapOf("zz" to listOf(FavList("other", "sports", listOf("ch3")))),
            )
            val message = runBlocking { SyncClient.send(SyncClient.connect(http, "127.0.0.1:$port", server.code), incoming) }
            assertEquals("1 playlist added, 1 updated", message)
            val state = repo.state.value
            assertEquals(listOf("Home renamed", "From phone", "Films"), state.playlists.map { it.name })
            assertEquals(listOf("ch1", "ch9"), state.favorites["a"])
            assertEquals(listOf("ch2", "ch3"), state.favLists["a"]!!.single().ids)
            val films = state.playlists.first { it.name == "Films" }
            assertTrue("file saved on this device", java.io.File(films.url).readText().contains("#EXTINF"))

            // Rename and remove from the browser.
            val id = state.playlists.first { it.name == "From phone" }.id
            http.newCall(
                Request.Builder().url("$base/api/playlists/rename").header("X-Code", server.code)
                    .post("""{"id":"$id","name":"Kitchen"}""".toRequestBody(jsonType)).build(),
            ).execute().close()
            http.newCall(
                Request.Builder().url("$base/api/playlists/delete").header("X-Code", server.code)
                    .post("""{"id":"${films.id}"}""".toRequestBody(jsonType)).build(),
            ).execute().close()
            assertEquals(listOf("Home renamed", "Kitchen"), repo.state.value.playlists.map { it.name })

            // Show & hide groups from the browser: listed from the saved playlist, hidden by name.
            val ctx = ApplicationProvider.getApplicationContext<FalakApp>()
            app.falak.player.data.Store.writePlaylist(
                java.io.File(java.io.File(ctx.filesDir, "cache").apply { mkdirs() }, "a.bin"),
                app.falak.player.data.PlaylistCache(
                    listOf(
                        app.falak.player.data.Channel(id = "1", name = "One", group = "News", url = "u"),
                        app.falak.player.data.Channel(id = "2", name = "Two", group = "Sports", url = "u"),
                        app.falak.player.data.Channel(id = "3", name = "F", group = "Drama", url = "u", kind = app.falak.player.data.Kind.MOVIE),
                    ),
                ),
            )
            val groups = http.newCall(Request.Builder().url("$base/api/groups?id=a").header("X-Code", server.code).build())
                .execute().use { it.body!!.string() }
            assertTrue(groups, groups.contains("\"ready\":true") && groups.contains("\"name\":\"Sports\"") && groups.contains("\"label\":\"Films\""))
            http.newCall(
                Request.Builder().url("$base/api/groups").header("X-Code", server.code)
                    .post("""{"id":"a","groups":["Sports","Drama"],"hidden":true}""".toRequestBody(jsonType)).build(),
            ).execute().use { assertTrue(it.body!!.string().contains("Sports")) }
            assertEquals(listOf("Sports", "Drama"), repo.state.value.settings.hiddenGroups["a"])
            http.newCall(
                Request.Builder().url("$base/api/groups").header("X-Code", server.code)
                    .post("""{"id":"a","groups":["Sports"],"hidden":false}""".toRequestBody(jsonType)).build(),
            ).execute().close()
            assertEquals(listOf("Drama"), repo.state.value.settings.hiddenGroups["a"])
        } finally {
            server.stop()
        }
    }

    /** 11.3: two MAC accounts on one portal stay two playlists. */
    @Test
    fun twoAccountsOnOnePortalStayTwo() {
        val repo = ApplicationProvider.getApplicationContext<FalakApp>().repo
        fun portal(id: String, mac: String) = Playlist(id, id, SourceType.M3U_URL, "http://portal.example/c/", mac = mac)
        repo.update { it.copy(playlists = listOf(portal("tv", "00:1A:79:00:00:01"))) }
        val result = repo.importBundle(
            SyncBundle(from = "Phone", playlists = listOf(SyncPlaylist(portal("one", "00:1A:79:00:00:01")), SyncPlaylist(portal("two", "00:1A:79:00:00:02")))),
        )
        assertEquals("1 playlist added, 1 updated", result.describe())
        assertEquals(listOf("tv" to "00:1A:79:00:00:01", "two" to "00:1A:79:00:00:02"), repo.state.value.playlists.map { it.id to it.mac })
    }

    /** 9.0: linking is sealed with a key from the code; the code and passwords never cross in the open. */
    @Test
    fun sealedLinking() {
        val repo = ApplicationProvider.getApplicationContext<FalakApp>().repo
        repo.update { it.copy(playlists = listOf(Playlist("a", "Home", SourceType.XTREAM, "http://example.com", "ahmed", "s3cret"))) }
        val server = SyncServer(repo, "Test TV") {}
        val port = server.start()
        val http = OkHttpClient()
        val base = "http://127.0.0.1:$port"
        val address = "127.0.0.1:$port"
        val jsonType = "application/json".toMediaType()
        try {
            val info = http.newCall(Request.Builder().url("$base/api/info").build()).execute().use { it.body!!.string() }
            assertTrue(info, info.contains("\"pairing\":${Pairing.VERSION}"))

            // Link and copy over one sealed session: the key the TV keeps comes back, the password arrives.
            val c = runBlocking { SyncClient.connect(http, address, server.code) }
            val (key, _, name) = runBlocking { SyncClient.link(c, "phone-id", "Phone") }
            assertEquals(repo.state.value.sync.key, key)
            assertEquals("Test TV", name)
            assertEquals("s3cret", runBlocking { SyncClient.fetch(c) }.playlists.single().playlist.password)

            // A wrong code: said plainly, nothing sealed is read.
            val wrong = String.format(java.util.Locale.US, "%06d", (server.code.toInt() + 1) % 1_000_000)
            val e = runCatching { runBlocking { SyncClient.connect(http, address, wrong) } }.exceptionOrNull()
            assertEquals("Wrong code", e?.message)

            // A request seen on the way can't be sent again.
            val start = Pairing.start(server.code)
            val pair = http.newCall(
                Request.Builder().url("$base/api/pair").post("""{"t":"${start.message}"}""".toRequestBody(jsonType)).build(),
            ).execute().use { kotlinx.serialization.json.Json.parseToJsonElement(it.body!!.string()) as kotlinx.serialization.json.JsonObject }
            fun str(k: String) = (pair[k] as kotlinx.serialization.json.JsonPrimitive).content
            val keys = start.finish(str("s"), str("proof"))
            val ask = """{"op":"get","proof":"${Pairing.clientProof(keys)}"}""".toByteArray()
            val sealed = keys.seal(ask, Pairing.requestLabel(str("session"), 1))
            fun post() = http.newCall(
                Request.Builder().url("$base/api/sealed").header("X-Session", str("session")).header("X-N", "1")
                    .post(sealed.toRequestBody("application/octet-stream".toMediaType())).build(),
            ).execute().use { it.code }
            assertEquals(200, post())
            assertEquals(403, post())

            // The Player before 9.0 (the code in the open) is asked to update, not answered.
            for ((path, body) in listOf("/api/link" to "{}", "/api/bundle" to null)) {
                val b = Request.Builder().url(base + path).header("X-Code", server.code)
                if (body != null) b.post(body.toRequestBody(jsonType))
                http.newCall(b.build()).execute().use {
                    assertEquals(426, it.code)
                    assertTrue(it.body!!.string().contains("Update The Player on this device"))
                }
            }
        } finally {
            server.stop()
        }
    }

    /** 9.0 talking to a device before 9.0: it says to update that one, and sends nothing. */
    @Test
    fun olderDeviceIsNamed() {
        // A tiny stand-in for an 8.x device (the JDK's own test server isn't on Android's class path).
        val old = java.net.ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val serving = Thread {
            while (!old.isClosed) {
                val s = try { old.accept() } catch (e: java.io.IOException) { break }
                s.use { sock ->
                    val reader = sock.getInputStream().bufferedReader()
                    val path = reader.readLine().orEmpty().split(' ').getOrElse(1) { "" }.substringBefore('?')
                    var len = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) len = line.substringAfter(':').trim().toInt()
                    }
                    repeat(len) { reader.read() }
                    asked.incrementAndGet()
                    val info = path == "/api/info"
                    val body = (if (info) """{"app":"The Player","device":"Living room TV"}""" else """{"error":"Wrong code"}""").toByteArray()
                    val head = "HTTP/1.1 ${if (info) "200 OK" else "403 Forbidden"}\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    sock.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
                }
            }
        }.apply { isDaemon = true; start() }
        try {
            val e = runCatching { runBlocking { SyncClient.connect(OkHttpClient(), "127.0.0.1:${old.localPort}", "123456") } }.exceptionOrNull()
            assertEquals(SyncClient.oldDevice("Living room TV"), e?.message)
            assertEquals(1, asked.get())
        } finally {
            old.close()
            serving.join(2_000)
        }
    }

    @Test
    fun bigM3uFileFromThePhonePage() {
        val repo = ApplicationProvider.getApplicationContext<FalakApp>().repo
        val server = SyncServer(repo, "Test TV") {}
        val port = server.start()
        val http = OkHttpClient()
        val base = "http://127.0.0.1:$port"
        val before = repo.state.value.playlists.size
        try {
            // Over the old 40 MB limit: sent as it is and written straight to storage.
            var entries = 0
            val big = buildString {
                append("\uFEFF#EXTM3U\n")
                while (length < 42 * 1024 * 1024) {
                    append("#EXTINF:-1 tvg-id=\"c$entries\" group-title=\"Group ${entries % 40}\",Channel $entries\nhttp://example.com/live/u/p/$entries.ts\n")
                    entries++
                }
            }
            val bytes = big.toByteArray()
            http.newCall(
                Request.Builder().url("$base/api/playlists/upload?name=Big%20one&epg=http%3A%2F%2Fexample.com%2Fepg.xml")
                    .header("X-Code", server.code).post(bytes.toRequestBody("application/octet-stream".toMediaType())).build(),
            ).execute().use { assertEquals(200, it.code) }
            assertEquals(before + 1, repo.state.value.playlists.size)
            val added = repo.state.value.playlists.first { it.name == "Big one" }
            assertEquals(SourceType.M3U_FILE, added.type)
            assertEquals("http://example.com/epg.xml", added.epgUrl)
            val saved = java.io.File(added.url)
            assertEquals(bytes.size.toLong(), saved.length())
            assertEquals(entries, app.falak.player.data.M3uParser.parse(saved.bufferedReader()).channels.size)

            // Not a playlist: refused, nothing kept.
            http.newCall(
                Request.Builder().url("$base/api/playlists/upload").header("X-Code", server.code)
                    .post("hello".toRequestBody("text/plain".toMediaType())).build(),
            ).execute().use {
                assertEquals(400, it.code)
                assertTrue(it.body!!.string().contains("isn't an M3U playlist"))
            }
            assertEquals(before + 1, repo.state.value.playlists.size)

            // Wrong code: refused before anything is written.
            http.newCall(
                Request.Builder().url("$base/api/playlists/upload").header("X-Code", "nope")
                    .post("#EXTM3U\n".toRequestBody("text/plain".toMediaType())).build(),
            ).execute().use { assertEquals(403, it.code) }
            assertEquals(before + 1, repo.state.value.playlists.size)
            repo.removePlaylist(added.id)
        } finally {
            server.stop()
        }
    }
}
