package app.falak.player.data

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * (12.6) Many providers give one connection. The next channel is asked for the moment the one before is let go, but its
 * connection closes a moment later, here and at the provider: it was refused (403), and from there the channel lost pause and
 * rewind, waited 1.5 s more, or ended in VLC.
 *
 * So for streams ([Repository.streams]): refused while a stream of our own to the same provider was just closing, it is asked
 * for again within moments; and once a provider has shown that it gives one at a time, the next waits for ours to close
 * first. Nothing waits with providers that don't refuse. A channel that is refused for good is said after a moment: 1.6 s with
 * a provider not known yet, then as long as this one has needed ([patience]); where waiting never helped, at once.
 */
object StreamTurns : Interceptor {
    /** What panels answer when every connection is in use (404 and 410 are a channel that is gone). */
    private val busy = setOf(401, 403, 406, 429, 456, 458, 461, 462, 503, 509, 884)

    /** Between the tries after a refusal. */
    private val tries = longArrayOf(150, 200, 300, 450, 600, 800, 1_000)

    /** Ours closed this long ago at most: the provider may still be counting it. */
    private const val MOST_MS = 3_500L
    private const val UNKNOWN_MS = 1_600L
    private const val LEAST_MS = 600L

    /** Never waited for longer, where a stream of our own stays open (a recording): before asking, and once refused. */
    private const val CLOSING_MS = 400L
    private const val REFUSED_MS = 1_200L
    private const val SETTLE_MS = 100L

    /** Larger than any part of a list (HLS): a film, held open as long as it plays. */
    private const val HELD_BYTES = 24L shl 20

    private class Host {
        var open = 0
        var closedAt = -1L
        var single = false

        /** The longest this provider took, after ours closed, to let the next one in. */
        var took = 0L

        /** Refusals that waiting didn't help, in a row. */
        var vain = 0
    }

    /** How long after ours closed a refusal may still come from it. */
    private fun patience(h: Host): Long = when {
        h.single -> (h.took * 2 + 300).coerceIn(LEAST_MS, MOST_MS)
        h.vain == 0 -> UNKNOWN_MS
        h.vain < 3 -> LEAST_MS
        else -> 0L
    }

    private val hosts = HashMap<String, Host>()

    private fun now() = System.nanoTime() / 1_000_000

    private fun of(host: String): Host = hosts.getOrPut(host) { Host() }

    /** A stream opened outside OkHttp (VLC's) has closed. */
    fun closed(host: String?) {
        if (host == null) return
        synchronized(hosts) { of(host).closedAt = now() }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        fun local(host: String) = host == "127.0.0.1" || host == "localhost"
        var first: Response? = null
        var name = request.url.host
        if (local(name)) {
            // This device's own buffer; or a MAC portal's link, answered here with where the stream is (PortalLinks).
            val got = chain.proceed(request)
            name = got.request.url.host
            if (local(name)) return got
            first = got
        }
        val h = synchronized(hosts) { of(name) }
        if (first == null && synchronized(hosts) { h.single }) {
            if (synchronized(hosts) { h.open > 0 }) untilClosed(h, chain, CLOSING_MS)
            // (The provider hears of it a moment later: asked at once it refused, and the next try was later than this.)
            val settled = synchronized(hosts) { if (h.closedAt < 0) 0L else h.closedAt + SETTLE_MS - now() }
            if (settled > 0) pause(settled, chain)
        }
        var r = first ?: chain.proceed(request)
        if (r.code !in busy) return held(r, h)
        val most = synchronized(hosts) { if (h.single || h.vain == 0) REFUSED_MS else if (h.vain < 3) CLOSING_MS else 0L }
        if (!untilClosed(h, chain, most)) {
            synchronized(hosts) { if (h.open > 0) h.vain++ }
            return held(r, h)
        }
        for (ms in tries) {
            val since = synchronized(hosts) { now() - h.closedAt }
            val left = synchronized(hosts) { patience(h) } - since
            if (left <= 0) break
            r.close()
            pause(minOf(ms, left), chain)
            r = chain.proceed(request)
            if (r.code !in busy) break
        }
        synchronized(hosts) {
            if (r.isSuccessful) {
                h.single = true
                h.vain = 0
                h.took = maxOf(h.took, now() - h.closedAt)
            } else if (r.code in busy) {
                h.vain++
            }
        }
        return held(r, h)
    }

    /** Whether a stream of our own there has just closed, or does within a moment. */
    private fun untilClosed(h: Host, chain: Interceptor.Chain, most: Long): Boolean {
        val until = now() + most
        while (true) {
            synchronized(hosts) {
                if (h.closedAt >= 0 && now() - h.closedAt < patience(h)) return true
                if (h.open == 0 || now() >= until) return false
            }
            pause(20, chain)
        }
    }

    private fun pause(ms: Long, chain: Interceptor.Chain) {
        val until = now() + ms
        while (now() < until) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            try {
                Thread.sleep(minOf(20L, (until - now()).coerceAtLeast(1L)))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException("Canceled")
            }
        }
        if (chain.call().isCanceled()) throw IOException("Canceled")
    }

    /** Counted while it is open, if it holds its connection (a live stream or a film, not a list or one of its parts). */
    private fun held(r: Response, h: Host): Response {
        val body = r.body ?: return r
        val length = body.contentLength()
        if (!r.isSuccessful || length in 0 until HELD_BYTES) return r
        synchronized(hosts) { h.open++ }
        return r.newBuilder().body(Held(body) {
            synchronized(hosts) {
                h.open--
                h.closedAt = now()
            }
        }).build()
    }

    private class Held(private val body: ResponseBody, private val done: () -> Unit) : ResponseBody() {
        private val over = AtomicBoolean()
        private val source: BufferedSource = object : ForwardingSource(body.source()) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    if (over.compareAndSet(false, true)) done()
                }
            }
        }.buffer()

        override fun contentType(): MediaType? = body.contentType()
        override fun contentLength(): Long = body.contentLength()
        override fun source(): BufferedSource = source
    }

    /** For tests. */
    internal fun forget() = synchronized(hosts) { hosts.clear() }
}
