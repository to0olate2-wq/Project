package app.falak.player.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** (12.6) A provider with one connection: the next channel waits for the one before, and nobody else waits. */
class StreamTurnsTest {
    /** Live channels without end, [most] at a time (more are refused with [no]); it notices a closed one [slow] ms late. */
    private class Provider(val most: Int, val no: Int = 403, val slow: Long = 0) : AutoCloseable {
        private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val open = AtomicInteger()
        val asked = AtomicInteger()

        // (Not by 127.0.0.1: that is this device's own buffer.)
        fun client() = OkHttpClient.Builder().addInterceptor(StreamTurns)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String) = listOf(InetAddress.getByName("127.0.0.1"))
            }).build()
        val base = "http://provider.test:${server.localPort}"

        init {
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val s = try { server.accept() } catch (e: IOException) { break }
                    thread(isDaemon = true) { handle(s) }
                }
            }
        }

        private fun handle(s: Socket) = s.use { sock ->
            val input = sock.getInputStream().bufferedReader()
            val path = (input.readLine() ?: return@use).split(' ')[1]
            while (!input.readLine().isNullOrEmpty()) Unit
            asked.incrementAndGet()
            val out = sock.getOutputStream()
            try {
                if (path == "/gone" || open.incrementAndGet() > most) {
                    if (path != "/gone") open.decrementAndGet()
                    out.write("HTTP/1.1 $no No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return@use
                }
                try {
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nConnection: close\r\n\r\n".toByteArray())
                    while (true) {
                        out.write(ByteArray(188))
                        out.flush()
                        Thread.sleep(5)
                    }
                } finally {
                    if (slow > 0) Thread.sleep(slow)
                    open.decrementAndGet()
                }
            } catch (e: IOException) {
                // the player let go
            }
        }

        override fun close() = server.close()
    }

    private fun ask(c: OkHttpClient, url: String): Response =
        c.newCall(Request.Builder().url(url).build()).execute().also { if (it.isSuccessful) it.body!!.source().readByte() }

    private fun letGo(r: Response) {
        r.close()
    }

    @Before @After
    fun fresh() = StreamTurns.forget()

    @Test
    fun theNextChannelOpensThoughTheProviderIsStillCountingTheOneBefore() {
        Provider(most = 1, slow = 700).use { p ->
            val c = p.client()
            val a = ask(c, p.base + "/a")
            assertEquals(200, a.code)
            letGo(a)
            val b = ask(c, p.base + "/b")
            assertEquals(200, b.code)
            b.close()
        }
    }

    @Test
    fun oneClosingAtTheSameMomentIsWaitedFor() {
        Provider(most = 1).use { p ->
            val c = p.client()
            val a = ask(c, p.base + "/a")
            // (As the app does: the old one is closed on its own thread while the new one is asked for.)
            thread { Thread.sleep(120); a.close() }
            val b = ask(c, p.base + "/b")
            assertEquals(200, b.code)
            // From now on it is known to give one: the next asks once, after ours has closed.
            thread { Thread.sleep(120); b.close() }
            val before = p.asked.get()
            val d = ask(c, p.base + "/d")
            assertEquals(200, d.code)
            assertTrue("asked ${p.asked.get() - before} times", p.asked.get() - before <= 2)
            d.close()
        }
    }

    @Test
    fun aRecordingThatGoesOnIsNotWaitedForLong() {
        Provider(most = 1).use { p ->
            val c = p.client()
            val recording = ask(c, p.base + "/a")
            val t = System.nanoTime()
            val b = ask(c, p.base + "/b")
            assertEquals(403, b.code)
            assertTrue("${(System.nanoTime() - t) / 1_000_000} ms", System.nanoTime() - t < 2_000_000_000L)
            recording.close()
        }
    }

    @Test
    fun aProviderWithRoomIsNeverWaitedFor() {
        Provider(most = 5).use { p ->
            val c = p.client()
            val a = ask(c, p.base + "/a")
            val b = ask(c, p.base + "/b")
            assertEquals(200, b.code)
            assertEquals(2, p.asked.get())
            a.close()
            // A channel refused for good right after a zap: said in a moment, and sooner each time after that.
            val times = (1..4).map {
                val t = System.nanoTime()
                assertEquals(403, ask(c, p.base + "/gone").code)
                (System.nanoTime() - t) / 1_000_000
            }
            assertTrue("$times", times[0] < 2_600)
            assertTrue("$times", times.drop(1).all { it < 1_000 })
            b.close()
        }
    }

    @Test
    fun aChannelThatIsGoneIsSaidAtOnce() {
        Provider(most = 5, no = 404).use { p ->
            val c = p.client()
            ask(c, p.base + "/a").close()
            assertEquals(404, ask(c, p.base + "/gone").code)
            assertEquals(2, p.asked.get())
        }
    }

    @Test
    fun aCancelledWaitEnds() {
        Provider(most = 1, slow = 3_000).use { p ->
            val c = p.client()
            letGo(ask(c, p.base + "/a"))
            val call = c.newCall(Request.Builder().url(URI(p.base + "/b").toString()).build())
            thread { Thread.sleep(300); call.cancel() }
            val t = System.nanoTime()
            val why = runCatching { call.execute() }.exceptionOrNull()
            assertTrue("$why", why is IOException)
            assertTrue(System.nanoTime() - t < 1_200_000_000L)
        }
    }
}
