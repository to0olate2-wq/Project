package app.falak.player.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Links guide channels to playlist channels.
 *
 * Every guide channel gets a score for every playlist channel it could belong to: a hand-picked
 * guide beats a tvg-id match, which beats a name match; name matches from the same country beat
 * those from another country ("FR: beIN Sports 1" must not get the Arabic beIN 1 schedule).
 * Each playlist channel then takes programmes from its single best guide channel only, so two
 * similar guide channels can never be mixed into one timeline.
 */
class GuideMatcher(
    channels: List<Channel>,
    overrides: Map<String, String> = emptyMap(),
    /** (8.95) Key → guide ids found to be another channel's (GuideVerify): never matched to that key again. */
    private val banned: Map<String, Set<String>> = emptyMap(),
) {
    val keys: Set<String>
    private val byId = HashMap<String, MutableSet<String>>()
    private val byName = HashMap<String, MutableSet<String>>()
    private val byLoose = HashMap<String, MutableSet<String>>()
    private val countryOfKey = HashMap<String, String?>()
    /** guide id (lowercase) -> keys the user pointed at it */
    private val forced = HashMap<String, MutableSet<String>>()
    /** Keys with a hand-picked guide (or "no guide"): automatic matching leaves them alone. */
    private val pinned = HashSet<String>()
    /** How far back to keep programmes per key: longer for channels with replay. */
    val pastMs = HashMap<String, Long>()
    /** (8.95) "BBC One +1" → the main channel's name ("bbcone") → its keys and their delay in hours. */
    private val delayedByName = HashMap<String, MutableMap<String, Int>>()
    /** (8.95) Key → its delay in ms, for keys of "+1" / "+2" channels. */
    val delayOf = HashMap<String, Long>()

    init {
        val all = HashSet<String>()
        for (ch in channels) {
            if (ch.kind != Kind.LIVE) continue
            val key = ch.epgKey
            all += key
            if (ch.tvgId.isNotBlank()) byId.getOrPut(ch.tvgId.lowercase()) { HashSet() } += key
            val n = normName(ch.name)
            if (n.length >= 2) byName.getOrPut(n) { HashSet() } += key
            val l = looseName(ch.name)
            if (l.length >= 3) byLoose.getOrPut(l) { HashSet() } += key
            if (key !in countryOfKey) countryOfKey[key] = countryOf(ch.name, ch.group)
            // (8.95) A "+1" channel shows its main channel an hour later: its guide is the main one's, moved.
            delayed(ch.name)?.let { (base, hours) ->
                if (base.length >= 2) {
                    delayedByName.getOrPut(base) { HashMap() }[key] = hours
                    delayOf[key] = hours * 3_600_000L
                }
            }
            // The guide shows up to 3 days back; keeping more only costs memory.
            val past = if (ch.catchupDays > 0) ch.catchupDays.coerceAtMost(3) * 86_400_000L else 4 * 3_600_000L
            if (past > (pastMs[key] ?: 0L)) pastMs[key] = past
        }
        keys = all
        for ((key, guideId) in overrides) {
            if (key !in all) continue
            pinned += key
            if (guideId.isNotEmpty()) forced.getOrPut(guideId.lowercase()) { HashSet() } += key
        }
    }

    /** Scores of the playlist keys a guide channel could feed (higher is better). */
    fun candidates(guideId: String, displayNames: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        val gid = guideId.lowercase()
        fun offer(key: String, score: Int) {
            if (key in pinned) return
            if (banned[key]?.contains(gid) == true) return
            if (score > (out[key] ?: -1)) out[key] = score
        }
        forced[gid]?.forEach { out[it] = SCORE_PICKED }
        byId[gid]?.forEach { offer(it, SCORE_ID) }
        val country = guideCountry(guideId)
        val strict = HashSet<String>()
        val loose = HashSet<String>()
        for (name in displayNames) {
            strict += normName(name)
            loose += looseName(name)
        }
        // ids like "MBC1.ae" or "bbc.one.uk" double as names
        strict += normName(guideId.substringBeforeLast('.'))
        loose += looseName(guideId.substringBeforeLast('.').replace('.', ' '))
        for (n in strict) byName[n]?.forEach { k -> offer(k, 1 + 2 * countryAgreement(countryOfKey[k], country)) }
        // (8.95) The main channel's guide for its "+1": score 0, so a guide of the "+1" channel itself wins.
        for (n in strict) delayedByName[n]?.forEach { (k, _) -> if (countryAgreement(countryOfKey[k], country) > 0) offer(k, SCORE_DELAYED) }
        for (n in loose) {
            if (n.length < 3) continue
            byLoose[n]?.forEach { k ->
                val agree = countryAgreement(countryOfKey[k], country)
                if (agree > 0) offer(k, 2 * agree)
            }
        }
        return out
    }

    companion object {
        const val SCORE_PICKED = 100
        /** (8.95) Only ever a "+1" channel taking its main channel's guide (every other match scores 1 or more). */
        const val SCORE_DELAYED = 0
        private val PLUS = Regex("^\\+([1-3])h?$")

        /** "BBC One +1" → ("bbcone", 1); "MBC 2" or "Fox+" → null. */
        fun delayed(name: String): Pair<String, Int>? {
            val words = nameWords(name)
            if (words.size < 2) return null
            val last = words.last()
            val m = PLUS.find(last) ?: return null
            val hours = m.groupValues[1].toInt()
            return words.dropLast(1).joinToString("") to hours
        }
        const val SCORE_ID = 50
    }
}

/**
 * Picks, for each playlist key, the one guide channel that feeds it. Guide channels are offered
 * in file order; a later one only takes a key over when it scores strictly higher.
 */
private class Assignment(private val matcher: GuideMatcher) {
    private val best = HashMap<String, Pair<String, Int>>() // key -> (guide id, score)

    /** (8.95) Keys fed by their main channel's guide ("+1"), and by how much later. */
    fun delays(): Map<String, Long> =
        best.filterValues { it.second == GuideMatcher.SCORE_DELAYED }.keys.associateWith { matcher.delayOf[it] ?: 0L }

    fun offer(guideId: String, names: List<String>) {
        for ((key, score) in matcher.candidates(guideId, names)) {
            val cur = best[key]
            if (cur == null || score > cur.second) best[key] = guideId to score
        }
    }

    /** guide id -> keys it feeds */
    fun result(): HashMap<String, MutableSet<String>> {
        val out = HashMap<String, MutableSet<String>>()
        for ((key, v) in best) out.getOrPut(v.first) { HashSet() } += key
        return out
    }
}

/**
 * (8.71) The open playlist's guide logos by channel key (Compose state, so a logo shows as soon as the guide is
 * read). Used only where the playlist itself has no logo: see `Channel.shownLogo` (ChannelLogo.kt).
 */
object GuideLogos {
    private val state = androidx.compose.runtime.mutableStateOf<Map<String, String>>(emptyMap())
    var map: Map<String, String>
        get() = state.value
        set(v) { state.value = v }
}

/** Result of reading one guide source. */
class ParsedGuide(
    val programs: Map<String, MutableList<Program>>,
    val channels: List<GuideChannel>,
    /** (8.71) Playlist key → the logo the guide gives the channel that feeds it. */
    val logos: Map<String, String> = emptyMap(),
    /** (8.95) Playlist key → the id of the guide channel that feeds it (to ban it if it turns out wrong). */
    val fedBy: Map<String, String> = emptyMap(),
)

/**
 * (11.3) The connection broke while a guide was read: [part] is what had come by then. An error, so what is saved
 * isn't replaced by a tenth of a guide, but some providers cut every download: what came is still of use.
 */
class GuideCut(val part: ParsedGuide, cause: IOException) : IOException(cause.message, cause)

object Epg {

    /**
     * (11.3) A programme with no end time is given this odd length while the file is read (XMLTV times are whole
     * seconds, so no other has it), then ends where the next one starts, [LONGEST_OPEN_MS] on at most.
     */
    private const val OPEN_MS = 30 * 60_000L + 1
    private const val LONGEST_OPEN_MS = 4 * 3_600_000L

    /** (11.3) Remembers that the connection itself broke, to tell a cut download from a badly written file. */
    private class Watched(input: InputStream) : FilterInputStream(input) {
        var broke: IOException? = null
            private set

        override fun read(): Int = try {
            super.read()
        } catch (e: IOException) {
            broke = e
            throw e
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int = try {
            super.read(b, off, len)
        } catch (e: IOException) {
            broke = e
            throw e
        }
    }

    /**
     * Streams an XMLTV file (plain or .gz) and returns programmes for matched channels plus the
     * list of every channel the file offers. [shiftMs] corrects guides with a wrong time zone.
     * A badly written file gives what could be read; a connection that breaks part-way is a [GuideCut]
     * (11.3: a guide cut at a tenth used to pass for the whole one).
     */
    fun parse(
        input: InputStream,
        matcher: GuideMatcher,
        now: Long,
        source: String = "",
        shiftMs: Long = 0,
        cancelled: () -> Boolean = { false },
    ): ParsedGuide {
        val watched = Watched(input)
        val buffered = BufferedInputStream(watched, 64 * 1024)
        buffered.mark(4)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        val stream: InputStream =
            if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(buffered, 64 * 1024) else buffered

        val future = now + 48 * 3_600_000L
        val out = HashMap<String, MutableList<Program>>()
        val names = LinkedHashMap<String, MutableList<String>>()
        val icons = HashMap<String, String>()
        var routes: HashMap<String, MutableSet<String>>? = null
        var delays: Map<String, Long> = emptyMap()
        val late = HashMap<String, Set<String>>()
        var taken: HashSet<String>? = null
        // Many programmes repeat the same title/description: keep one copy of each.
        val pool = HashMap<String, String>()
        fun shared(s: String): String = pool.getOrPut(s) { s }
        var events = 0
        var cut: IOException? = null
        // Descriptions are only shown for what's on around now; elsewhere they'd just fill memory.
        var keepDesc = false
        val descFrom = now - 6 * 3_600_000L
        val descTo = now + 24 * 3_600_000L
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, null)
            var channelId: String? = null
            var targets: Set<String> = emptySet()
            var start = 0L
            var stop = 0L
            var title = ""
            var desc = ""
            var film = false
            var isNew = false
            var episode = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if ((++events and 4095) == 0 && cancelled()) break
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "channel" -> channelId = parser.getAttributeValue(null, "id")?.also { id ->
                            names.getOrPut(id) { ArrayList(2) }
                        }
                        "display-name" -> channelId?.let { id ->
                            names.getOrPut(id) { ArrayList(2) } += parser.nextText().trim()
                        }
                        // (8.71) A channel's logo: used where the playlist gives none.
                        "icon" -> channelId?.let { id ->
                            parser.getAttributeValue(null, "src")?.trim()?.takeIf { it.startsWith("http") && id !in icons }?.let { icons[id] = it }
                        }
                        "new" -> if (keepDesc && targets.isNotEmpty()) isNew = true
                        "episode-num" -> if (keepDesc && targets.isNotEmpty() && episode.isEmpty()) {
                            episode = episodeLabel(parser.getAttributeValue(null, "system"), parser.nextText())
                        }
                        "programme" -> {
                            channelId = null
                            // All <channel> entries come first: decide who feeds whom once, up front.
                            val r = routes ?: Assignment(matcher).also { a ->
                                for ((id, n) in names) a.offer(id, n)
                                delays = a.delays()
                            }.result().also { routes = it }
                            val id = parser.getAttributeValue(null, "channel").orEmpty()
                            // Some files have programmes for channels they never declared.
                            val keys = r[id] ?: if (id in names) emptySet() else late.getOrPut(id) {
                                if (taken == null) taken = r.values.flatMapTo(HashSet()) { it }
                                val t = taken!!
                                matcher.candidates(id, emptyList()).filter { it.value > GuideMatcher.SCORE_DELAYED }.keys
                                    .filterTo(HashSet()) { it !in t }.also { t += it }
                            }
                            targets = if (keys.isEmpty()) {
                                emptySet() // most programmes: skip without parsing anything
                            } else {
                                start = Epg.parseTime(parser.getAttributeValue(null, "start"))
                                stop = Epg.parseTime(parser.getAttributeValue(null, "stop"))
                                if (stop <= start) stop = start + OPEN_MS
                                start += shiftMs
                                stop += shiftMs
                                keepDesc = start in descFrom..descTo
                                if (start > shiftMs && start < future) {
                                    keys.filterTo(HashSet()) { k -> stop > now - (matcher.pastMs[k] ?: 0L) }
                                } else {
                                    emptySet()
                                }
                            }
                            title = ""
                            desc = ""
                            film = false
                            isNew = false
                            episode = ""
                        }
                        "title" -> if (targets.isNotEmpty() && title.isEmpty()) title = shared(parser.nextText().trim())
                        "desc" -> if (keepDesc && targets.isNotEmpty() && desc.isEmpty()) desc = shared(parser.nextText().trim().take(240))
                        // 8.44: "Movie", "Movie / Drama", "Film", "Spielfilm", "أفلام"… (only to tell films).
                        "category" -> if (targets.isNotEmpty() && !film) film = FilmsOnNow.isFilmCategory(parser.nextText())
                    }
                } else if (event == XmlPullParser.END_TAG && parser.name == "programme") {
                    if (targets.isNotEmpty()) {
                        val tag = when {
                            isNew && episode.isNotEmpty() -> shared("New · $episode")
                            isNew -> "New"
                            else -> episode
                        }
                        val prog = Program(start, stop, title, desc, film, tag)
                        for (k in targets) {
                            // (8.95) A "+1" channel fed by its main channel's guide: the same programmes, later.
                            val d = delays[k] ?: 0L
                            out.getOrPut(k) { ArrayList() }.add(if (d == 0L) prog else prog.copy(start = start + d, stop = stop + d))
                        }
                    }
                    targets = emptySet()
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            cut = watched.broke
            app.falak.player.data.Caught.note("reading a guide file", e)
            // Broken guide files are common; keep whatever was read.
        }
        for (list in out.values) {
            list.sortBy { it.start }
            // Drop overlaps some guides contain (repeated or stacked entries).
            var i = 1
            while (i < list.size) {
                if (list[i].start < list[i - 1].stop && list[i].start == list[i - 1].start) list.removeAt(i) else i++
            }
            closeOpen(list)
            // (11.7) Two feeds of a channel in one list: one programme at a time.
            val clear = GuideOverlaps.clear(list)
            if (clear !== list) { list.clear(); list.addAll(clear) }
        }
        val listed = names.map { (id, n) -> GuideChannel(id, n.firstOrNull { it.isNotBlank() } ?: id, source, icons[id].orEmpty()) }
        // Which playlist keys each logo goes to (the guide channel that feeds them).
        val logos = HashMap<String, String>()
        routes?.forEach { (id, keys) -> icons[id]?.let { url -> for (k in keys) logos.putIfAbsent(k, url) } }
        val fedBy = HashMap<String, String>()
        routes?.forEach { (id, keys) -> for (k in keys) fedBy[k] = id }
        for ((id, keys) in late) for (k in keys) fedBy.putIfAbsent(k, id)
        val read = ParsedGuide(out, listed, logos, fedBy)
        cut?.let { throw GuideCut(read, it) }
        return read
    }

    /** (11.3) Programmes with no end time end where the next one starts (the last one, and before a long gap: see [OPEN_MS]). */
    private fun closeOpen(list: MutableList<Program>) {
        for (i in list.indices) {
            val p = list[i]
            if (p.stop - p.start != OPEN_MS) continue
            val next = list.getOrNull(i + 1)?.start
            list[i] = p.copy(stop = if (next == null) p.start + 30 * 60_000L else minOf(next, p.start + LONGEST_OPEN_MS))
        }
    }

    /**
     * (8.71) "S2 E5" from an <episode-num>: "xmltv_ns" counts from 0 ("1.4.0/1" = season 2, episode 5), "onscreen"
     * is written as shown ("S02E05", "2x05", "Ep. 5"). Anything else, or nothing usable: "".
     */
    private val SXXEXX = Regex("(?i)s\\s*(\\d{1,3})\\s*[ .:-]?\\s*e\\s*(\\d{1,4})")
    private val NXN = Regex("^(\\d{1,2})x(\\d{1,3})$")
    private val EP_ONLY = Regex("(?i)^(?:ep\\.?|episode)\\s*(\\d{1,4})$")

    fun episodeLabel(system: String?, raw: String): String {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 40) return ""
        if (system == "xmltv_ns") {
            val parts = t.split('.')
            fun num(i: Int) = parts.getOrNull(i)?.substringBefore('/')?.trim()?.toIntOrNull()
            val season = num(0)?.plus(1)
            val ep = num(1)?.plus(1)
            return when {
                season != null && ep != null -> "S$season E$ep"
                ep != null -> "E$ep"
                else -> ""
            }
        }
        if (system != null && system != "onscreen" && system != "SxxExx") return ""
        SXXEXX.find(t)?.let { m ->
            return "S${m.groupValues[1].toInt()} E${m.groupValues[2].toInt()}"
        }
        NXN.find(t)?.let { m -> return "S${m.groupValues[1].toInt()} E${m.groupValues[2].toInt()}" }
        EP_ONLY.find(t)?.let { m -> return "E${m.groupValues[1].toInt()}" }
        return ""
    }

    /** Index of the last programme starting at or before [now] (lists are sorted by start), or -1. */
    private fun lastStartedAt(list: List<Program>, now: Long): Int {
        var lo = 0
        var hi = list.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].start <= now) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    /** What's on now. Binary search: rows call this constantly, and replay channels keep days of programmes. */
    fun current(list: List<Program>?, now: Long): Program? {
        if (list.isNullOrEmpty()) return null
        val i = lastStartedAt(list, now)
        if (i < 0) return null
        for (j in i downTo maxOf(0, i - 3)) { // a few guides overlap entries
            val p = list[j]
            if (now >= p.start && now < p.stop) return p
        }
        return null
    }

    fun next(list: List<Program>?, now: Long): Program? {
        if (list.isNullOrEmpty()) return null
        return list.getOrNull(lastStartedAt(list, now) + 1)
    }

    /** XMLTV time like "20261020143000 +0400" → epoch millis (0 if invalid). Allocation-free. */
    fun parseTime(s: String?): Long {
        if (s == null || s.length < 14) return 0
        fun d(i: Int): Int {
            val c = s[i] - '0'
            if (c < 0 || c > 9) throw NumberFormatException()
            return c
        }
        return try {
            val y = d(0) * 1000 + d(1) * 100 + d(2) * 10 + d(3)
            val mo = d(4) * 10 + d(5)
            val day = d(6) * 10 + d(7)
            val h = d(8) * 10 + d(9)
            val mi = d(10) * 10 + d(11)
            val se = d(12) * 10 + d(13)
            var t = ((daysFromCivil(y, mo, day) * 24 + h) * 60 + mi) * 60 + se
            var i = 14
            while (i < s.length && s[i] == ' ') i++
            // "+0400", and (8.74) "+04:00" or "+04" as some guides write it (the programme used to be dropped).
            if (i + 2 < s.length && (s[i] == '+' || s[i] == '-')) {
                var j = i + 1
                val hours = d(j) * 10 + d(j + 1)
                j += 2
                if (j < s.length && s[j] == ':') j++
                val minutes = if (j + 1 < s.length) d(j) * 10 + d(j + 1) else 0
                val off = hours * 3600 + minutes * 60
                t -= if (s[i] == '+') off else -off
            }
            t * 1000
        } catch (e: Exception) {
            0
        }
    }

    private fun daysFromCivil(year: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468
    }
}
