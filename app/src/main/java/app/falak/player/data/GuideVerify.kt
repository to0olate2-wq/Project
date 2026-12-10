package app.falak.player.data

import kotlinx.serialization.Serializable

/**
 * (8.95, the owner: "fix the channels whose programmes are wrong or have the wrong names") The guide checked against
 * the provider itself. An Xtream provider says what's on each of its channels (`get_short_epg`, plain Unix times),
 * so a guide that disagrees with it is the one that's wrong:
 *  - the same programmes a whole number of half hours apart on most channels of one guide source = that source's
 *    times are off (fixed for the whole source, see [GuideCheck]);
 *  - none of the provider's programmes in a channel's guide = the guide of another channel was matched to it: that
 *    pairing is never made again ([GuideFixes.banned]) and the provider's own programmes are shown meanwhile.
 * Titles in two different alphabets (an English guide for a channel the provider describes in Arabic) can't be
 * compared: nothing is said about those.
 */
object GuideVerify {

    sealed interface Verdict
    /** The guide and the provider list the same programmes at the same times. */
    object Agrees : Verdict
    /** The same programmes, [minutes] later in the provider's list (add them to the guide). */
    class Off(val minutes: Int) : Verdict
    /** The guide lists other programmes: it is another channel's. */
    object Wrong : Verdict
    /** Not enough to say (few programmes, other alphabet, nothing from the provider). */
    object Unknown : Verdict

    /** How one channel's [guide] compares with what the [provider] says, around [now]. */
    fun judge(guide: List<Program>, provider: List<Program>, now: Long): Verdict {
        val theirs = provider.filter { it.stop > now - 3_600_000L && it.start < now + 12 * 3_600_000L && key(it.title).length >= 3 }
        if (theirs.size < 2) return Unknown
        val ours = guide.filter { it.stop > now - 8 * 3_600_000L && it.start < now + 20 * 3_600_000L }
        if (ours.isEmpty()) return Unknown
        val alphabet = alphabetOf(theirs.map { it.title })
        if (alphabet == null || alphabet != alphabetOf(ours.map { it.title })) return Unknown
        // The same programme names at the same times (a few minutes either way): the guide is right.
        val atTime = theirs.count { p -> ours.any { sameTitle(it.title, p.title) && kotlin.math.abs(it.start - p.start) <= 6 * 60_000L } }
        if (atTime >= 2 || atTime * 2 >= theirs.size) return Agrees
        GuideCheck.channelOffset(provider, guide, now)?.let { off -> if (off != 0) return Off(off) }
        val named = theirs.count { p -> ours.any { sameTitle(it.title, p.title) } }
        // None of the provider's programmes anywhere near: it is another channel's guide. Generic names ("News",
        // "Movie") repeat everywhere, so two or more different names are needed before saying so.
        val distinct = theirs.map { key(it.title) }.distinct().size
        return if (named == 0 && distinct >= 2) Wrong else Unknown
    }

    /** Programme names compared without case, signs or a "Live:" / "New:" in front. */
    fun sameTitle(a: String, b: String): Boolean {
        val x = key(a)
        val y = key(b)
        if (x.length < 3 || y.length < 3) return false
        return x == y || (x.length >= 6 && y.startsWith(x)) || (y.length >= 6 && x.startsWith(y))
    }

    private val LEAD = Regex("^(?:live|new|premiere|repeat|rerun|مباشر|جديد|إعادة|اعادة)\\s*[:\\-|]\\s*", RegexOption.IGNORE_CASE)

    internal fun key(title: String): String {
        val t = LEAD.replace(title.trim(), "")
        val sb = StringBuilder(t.length)
        for (c in t) if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        return if (sb.length > 40) sb.substring(0, 40) else sb.toString()
    }

    /** 'A' Arabic, 'L' Latin, 'C' Cyrillic, 'O' another, by most letters; null without letters. */
    internal fun alphabetOf(titles: List<String>): Char? {
        var arabic = 0
        var latin = 0
        var cyrillic = 0
        var other = 0
        for (t in titles) for (c in t) {
            if (!c.isLetter()) continue
            when (Character.UnicodeBlock.of(c)) {
                Character.UnicodeBlock.ARABIC, Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
                Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B, Character.UnicodeBlock.ARABIC_SUPPLEMENT -> arabic++
                Character.UnicodeBlock.CYRILLIC -> cyrillic++
                else -> if (c.code < 0x250) latin++ else other++
            }
        }
        val best = maxOf(arabic, latin, cyrillic, other)
        if (best == 0) return null
        return when (best) {
            arabic -> 'A'
            latin -> 'L'
            cyrillic -> 'C'
            else -> 'O'
        }
    }

    /** What the checks of one guide source say: a fix for its times when most channels agree on one. */
    class SourceTally {
        private val tally = GuideCheck.Tally()
        var agree = 0
            private set

        fun add(v: Verdict) {
            when (v) {
                Agrees -> { agree++; tally.add(0) }
                is Off -> tally.add(v.minutes)
                else -> Unit
            }
        }

        /** Minutes to add to the source (0: leave it): four channels or more, and most of the ones compared. */
        val shift: Int
            get() {
                val s = tally.suggestedShift
                if (s == 0) return 0
                return if (tally.shiftVotes >= 4 && tally.shiftVotes * 10 >= tally.compared * 6) s else 0
            }
    }

    /**
     * Which channels to check: the ones watched most (favourites, recent) first, then spread over the rest, only
     * those with a guide and a provider link that can answer. At most [max].
     */
    fun sample(candidates: List<String>, first: Collection<String>, max: Int, from: Int = 0): List<String> {
        val out = LinkedHashSet<String>()
        val pool = candidates.toHashSet()
        for (k in first) if (k in pool && out.size < max / 2) out += k
        // (8.96) The rest by turns: each check goes on where the last one stopped ([from]), so over a few guide
        // updates every channel gets its turn.
        if (candidates.isNotEmpty()) {
            var i = 0
            while (i < candidates.size && out.size < max) {
                out += candidates[Math.floorMod(from + i, candidates.size)]
                i++
            }
        }
        return out.toList()
    }
}

/**
 * (8.95) What the checks learnt about one playlist's guide, kept on this device (`<id>.guidefix.json`):
 * [banned] = playlist channel key → guide channel ids found to be another channel's (never matched to it again).
 */
@Serializable
data class GuideFixes(
    val banned: Map<String, List<String>> = emptyMap(),
    /** Guide source link → minutes the check moved its times (on top of the playlist's own correction). */
    val sourceShift: Map<String, Int> = emptyMap(),
    /** (8.96) Where the next check goes on in the list of channels (each check takes the next ones in turn). */
    val nextFrom: Int = 0,
    /** (8.96) Channels found wrong while watched (their guide channel unknown then): checked first next time. */
    val suspects: List<String> = emptyList(),
    val checkedAt: Long = 0,
    val fixedTimes: Int = 0,
    val fixedChannels: Int = 0,
) {
    fun ban(key: String, guideId: String): GuideFixes {
        val id = guideId.lowercase()
        val cur = banned[key].orEmpty()
        if (id in cur) return this
        // A channel that keeps getting wrong guides: the last few are enough to stop going round in circles.
        return copy(banned = banned + (key to (cur + id).takeLast(6)))
    }

    fun bannedSets(): Map<String, Set<String>> = banned.mapValues { it.value.toHashSet() }
}

/**
 * (8.95) The device's clock against two servers: a box whose clock is wrong shows the wrong programme as "on now".
 * Each guide download and provider answer carries the server's time (`Date`); when two different servers agree
 * that this device is off by more than two minutes, the guide follows the device's clock ([skewMs] is added to every
 * programme, see Repository.publishGuide) and catch-up takes it off again (Catchup.url).
 */
object GuideClock {
    const val MIN_SKEW_MS = 2 * 60_000L

    /** Device time − real time, rounded to the minute; 0 = the clock is right (or nothing to tell). */
    @Volatile var skewMs: Long = 0
        private set

    private val byHost = LinkedHashMap<String, Long>()

    /** A server's answer: its `Date` header and the device's time when it came. */
    @Synchronized
    fun note(host: String, dateHeader: String?, deviceAt: Long) {
        val server = parseDate(dateHeader) ?: return
        byHost[host] = deviceAt - server
        while (byHost.size > 8) byHost.remove(byHost.keys.first())
        skewMs = skewFrom(byHost.values.toList())
    }

    /** Two servers or more, all within a minute of each other, and more than two minutes off: that much. */
    fun skewFrom(samples: List<Long>): Long {
        if (samples.size < 2) return 0
        val sorted = samples.sorted()
        if (sorted.last() - sorted.first() > 60_000L) return 0
        val mid = sorted[sorted.size / 2]
        if (kotlin.math.abs(mid) < MIN_SKEW_MS) return 0
        return Math.round(mid / 60_000.0) * 60_000L
    }

    fun parseDate(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        return runCatching {
            java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US).parse(header.trim())?.time
        }.getOrNull()
    }

    @androidx.annotation.VisibleForTesting
    @Synchronized
    internal fun resetForTest() {
        byHost.clear()
        skewMs = 0
    }
}
