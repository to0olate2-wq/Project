package app.falak.player.data

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Server names some internet providers block (8.58; the owner: "only the url of dns is blocked or restricted
 * on my ISP"): the provider's own DNS answers "no such name" or 0.0.0.0. Every connection of the app (lists,
 * guides, the player's streams through ExoPlayer) goes through [Repository.http], whose [Dns] is this one:
 * - "auto" (default): the system's answer; when it finds nothing or a blocked-looking address, the name is
 *   asked privately (DNS over HTTPS, Cloudflare then Google, by their IP addresses so nothing else is looked up).
 * - "always": asked privately first (for providers that send you to a block page), the system's if that fails.
 * - "off": the system's only.
 * Local names (no dot, .local, .lan…) are never asked outside. VLC looks names up itself: not covered.
 */
class SecureDns(private val mode: () -> String) : Dns {

    private val outside: List<Dns> by lazy {
        val boot = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        ENDPOINTS.map { DnsOverHttps.Builder().client(boot).url(it.toHttpUrl()).build() }
    }

    private val kept = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()

    override fun lookup(hostname: String): List<InetAddress> {
        val m = mode()
        if (m == OFF || !askable(hostname)) return Dns.SYSTEM.lookup(hostname)
        kept[hostname]?.let { (at, list) -> if (System.currentTimeMillis() - at < KEEP_MS) return list }
        if (m == ALWAYS) return privately(hostname) ?: Dns.SYSTEM.lookup(hostname)
        val system = try {
            Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            null
        }
        if (system != null && !looksBlocked(system)) return system
        return privately(hostname)
            ?: system
            ?: throw UnknownHostException("$hostname wasn't found, also when asked privately")
    }

    /** The name asked of Cloudflare, then Google; null when neither answers. */
    private fun privately(hostname: String): List<InetAddress>? {
        for (dns in outside) {
            val list = try {
                dns.lookup(hostname)
            } catch (e: Exception) {
                continue
            }
            if (list.isNotEmpty()) {
                kept[hostname] = System.currentTimeMillis() to list
                return list
            }
        }
        return null
    }

    companion object {
        const val AUTO = "auto"
        const val ALWAYS = "always"
        const val OFF = "off"

        /** By IP address: asking them needs no lookup of its own. */
        val ENDPOINTS = listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query")

        private const val KEEP_MS = 10 * 60_000L

        private val LOCAL_ENDS = listOf(".local", ".lan", ".home", ".internal", ".localhost", ".localdomain", ".arpa")

        /** A name worth asking outside: has a dot, isn't an address or a home network's name. */
        fun askable(host: String): Boolean {
            val h = host.trim().trimEnd('.').lowercase()
            if (h.isEmpty() || '.' !in h || h == "localhost") return false
            if (':' in h || h.all { it.isDigit() || it == '.' }) return false
            return LOCAL_ENDS.none { h.endsWith(it) }
        }

        /** The way providers block a name: 0.0.0.0 / :: or this device itself. */
        fun looksBlocked(list: List<InetAddress>): Boolean =
            list.isEmpty() || list.all { it.isAnyLocalAddress || it.isLoopbackAddress }
    }
}
