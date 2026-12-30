package app.falak.player.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * (8.71, the owner: "Guide for 1053 of 5493") An Xtream provider answers "what's on now and next" for one channel
 * (`player_api.php?action=get_short_epg`) even when its guide file leaves the channel out. Asked only for the
 * channel being watched or rested on, never for a whole list.
 */
object ShortEpg {

    /** "http://host:port/live/user/pass/123.ts" (or "/user/pass/123") → its short-guide link; null otherwise. */
    fun urlFor(streamUrl: String): String? {
        val u = streamUrl.toHttpUrlOrNull() ?: return null
        val seg = u.pathSegments.filter { it.isNotEmpty() }
        val parts = if (seg.firstOrNull() == "live") seg.drop(1) else seg
        if (parts.size != 3) return null
        val (user, pass, file) = parts
        val sid = file.substringBefore('.')
        if (sid.isEmpty() || !sid.all { it.isDigit() }) return null
        return u.newBuilder()
            .encodedPath("/player_api.php")
            .query(null)
            .addQueryParameter("username", user)
            .addQueryParameter("password", pass)
            .addQueryParameter("action", "get_short_epg")
            .addQueryParameter("stream_id", sid)
            .addQueryParameter("limit", "6")
            .build()
            .toString()
    }

    /** (12.0) The link for all the provider has on that channel (days, not the next six programmes): GuideFix. */
    fun tableFor(streamUrl: String): String? = urlFor(streamUrl)?.replace("action=get_short_epg", "action=get_simple_data_table")?.removeSuffix("&limit=6")

    /** The programmes of a get_short_epg answer (titles and stories come base64-encoded), in time order. */
    fun parse(json: String, shiftMs: Long = 0): List<Program> {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return emptyList()
        val list = root["epg_listings"] as? JsonArray ?: return emptyList()
        val out = ArrayList<Program>()
        for (e in list) {
            val o = e as? JsonObject ?: continue
            fun str(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
            val start = str("start_timestamp").toLongOrNull()?.times(1000) ?: continue
            val stop = (str("stop_timestamp").ifEmpty { str("end_timestamp") }).toLongOrNull()?.times(1000) ?: continue
            if (stop <= start) continue
            val title = decode(str("title")).trim()
            if (title.isEmpty()) continue
            out += Program(start + shiftMs, stop + shiftMs, title, decode(str("description")).trim().take(240))
        }
        return GuideOverlaps.clear(out.sortedBy { it.start })
    }

    /** Base64 (standard alphabet) to text; text that isn't base64 is returned as it is. */
    fun decode(s: String): String {
        val t = s.trim()
        if (t.isEmpty()) return ""
        val out = java.io.ByteArrayOutputStream(t.length)
        var buf = 0
        var bits = 0
        for (c in t) {
            val v = when (c) {
                in 'A'..'Z' -> c - 'A'
                in 'a'..'z' -> c - 'a' + 26
                in '0'..'9' -> c - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                '=' -> break
                '\n', '\r', ' ' -> continue
                else -> return s
            }
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buf shr bits) and 0xFF)
            }
        }
        return out.toString("UTF-8")
    }
}

/**
 * (8.74) The guide shown everywhere = the full guide with the short answers ([ShortEpg]) on top, without copying
 * the full guide. Before, each answer copied the whole guide (57,000 channels on the owner's box) on the main
 * thread, and a full guide that came in meanwhile could be lost under the old copy until the next one.
 */
class GuideWithShort(
    private val full: Map<String, List<Program>>,
    private val short: Map<String, List<Program>>,
) : AbstractMap<String, List<Program>>() {
    override fun get(key: String): List<Program>? = short[key] ?: full[key]

    override fun containsKey(key: String): Boolean = key in short || key in full

    override val size: Int get() = full.size + short.keys.count { it !in full }

    override fun isEmpty(): Boolean = full.isEmpty() && short.isEmpty()

    override val entries: Set<Map.Entry<String, List<Program>>> = object : AbstractSet<Map.Entry<String, List<Program>>>() {
        override val size: Int get() = this@GuideWithShort.size
        override fun iterator(): Iterator<Map.Entry<String, List<Program>>> = iterator {
            yieldAll(short.entries)
            for (e in full.entries) if (e.key !in short) yield(e)
        }
    }

    companion object {
        /** The guide to show: [full] alone when there are no short answers. */
        fun of(full: Map<String, List<Program>>, short: Map<String, List<Program>>): Map<String, List<Program>> =
            if (short.isEmpty()) full else GuideWithShort(full, HashMap(short))

        /** Short answers are dropped once the full guide says what's on now on that channel (or they're over). */
        fun dropCovered(
            short: MutableMap<String, List<Program>>,
            full: Map<String, List<Program>>,
            now: Long,
            /** (8.96) Channels whose full guide was found to be another channel's: theirs stays over it. */
            keep: Set<String> = emptySet(),
        ) {
            short.entries.removeAll { (key, list) ->
                // (12.0: an empty list kept on top = "no guide", picked in the player.)
                (list.none { it.stop > now } && !(list.isEmpty() && key in keep)) || (key !in keep && full[key]?.any { now >= it.start && now < it.stop } == true)
            }
        }
    }
}
