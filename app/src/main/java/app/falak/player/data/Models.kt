package app.falak.player.data

import kotlinx.serialization.Serializable

@Serializable
enum class SourceType { M3U_URL, M3U_FILE, XTREAM }

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val type: SourceType,
    /** M3U link, local file path, or Xtream server URL. */
    val url: String,
    val username: String = "",
    val password: String = "",
    /** Optional EPG (XMLTV) link that overrides the one from the provider. */
    val epgUrl: String = "",
    val userAgent: String = "",
    /** Extra XMLTV guides merged after the provider's (fills channels the provider misses). */
    val extraEpg: List<String> = emptyList(),
    /** Fix for guides published with the wrong time zone, in minutes (e.g. -60). */
    val epgShiftMinutes: Int = 0,
    /** The same fix for one guide source (by its link), found by comparing it with the others. */
    val epgSourceShift: Map<String, Int> = emptyMap(),
    /**
     * A combined playlist: the ids of the playlists it puts together (see [Combined]). Stored as a
     * file playlist with no file, so versions before 8.4 leave it alone.
     */
    val sources: List<String> = emptyList(),
    /**
     * A MAC portal (8.33): the box's MAC address the provider activated; [url] is the portal's
     * address. Stored as an M3U link playlist, so older versions only fail to download it.
     */
    val mac: String = "",
) {
    val isCombined: Boolean get() = sources.isNotEmpty()
    val isPortal: Boolean get() = mac.isNotEmpty()
}

@Serializable
enum class Kind { LIVE, MOVIE, SERIES }

/**
 * A channel, film, series or episode of a playlist.
 *
 * (8.89, the owner's box: a 297,000-item playlist) The links and logos were a third of the items' memory: Xtream's
 * are the same long start ("http://host:port/movie/user/pass/") with a short end ("12345.mkv"). Each start is kept
 * once ([Links]) and the item keeps only its end and the start's number ([heads]: the link's in the high 16 bits,
 * the logo's in the low 16). [url] and [logo] give the whole text back, as before. A given text is always split the
 * same way, so two items are equal exactly when their texts are. Built, copied, compared and saved (JSON) as the
 * data class it was: same parameters, same order, same defaults.
 */
@Serializable(with = ChannelSerializer::class)
class Channel private constructor(
    val id: String,
    val name: String,
    val group: String,
    private val urlTail: String,
    private val logoTail: String,
    private val heads: Int,
    val tvgId: String,
    val kind: Kind,
    val userAgent: String,
    val referrer: String,
    /** Xtream series id: set on series entries, which open an episode list instead of playing. */
    val seriesId: String,
    /** Extra line shown under the name, e.g. "E3 · 45 min". */
    val info: String,
    /** When the provider added it (epoch seconds, Xtream only); powers "Newly added". */
    val added: Long,
    val rating: String,
    /** Days of replay (catch-up) the provider keeps for this live channel; 0 = none. */
    val catchupDays: Int,
    /** "xc" (Xtream), "default", "append", "shift", "flussonic" … from the playlist. */
    val catchupType: String,
    val catchupSource: String,
) {
    val url: String get() = Links.join(heads ushr 16, urlTail)
    val logo: String get() = Links.join(heads and 0xFFFF, logoTail)

    fun copy(
        id: String = this.id,
        name: String = this.name,
        group: String = this.group,
        url: String? = null,
        logo: String? = null,
        tvgId: String = this.tvgId,
        kind: Kind = this.kind,
        userAgent: String = this.userAgent,
        referrer: String = this.referrer,
        seriesId: String = this.seriesId,
        info: String = this.info,
        added: Long = this.added,
        rating: String = this.rating,
        catchupDays: Int = this.catchupDays,
        catchupType: String = this.catchupType,
        catchupSource: String = this.catchupSource,
    ): Channel {
        // The link and logo not asked to change keep their parts as they are (Tidy copies every channel).
        val u = if (url == null) heads ushr 16 else Links.headOf(url)
        val l = if (logo == null) heads and 0xFFFF else Links.headOf(logo)
        return Channel(
            id, name, group,
            if (url == null) urlTail else Links.tailOf(url, u),
            if (logo == null) logoTail else Links.tailOf(logo, l),
            (u shl 16) or l,
            tvgId, kind, userAgent, referrer, seriesId, info, added, rating, catchupDays, catchupType, catchupSource,
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Channel) return false
        return id == other.id && name == other.name && group == other.group && heads == other.heads &&
            urlTail == other.urlTail && logoTail == other.logoTail && tvgId == other.tvgId && kind == other.kind &&
            userAgent == other.userAgent && referrer == other.referrer && seriesId == other.seriesId &&
            info == other.info && added == other.added && rating == other.rating &&
            catchupDays == other.catchupDays && catchupType == other.catchupType && catchupSource == other.catchupSource
    }

    override fun hashCode(): Int {
        var h = id.hashCode()
        h = 31 * h + name.hashCode()
        h = 31 * h + group.hashCode()
        h = 31 * h + urlTail.hashCode()
        h = 31 * h + logoTail.hashCode()
        h = 31 * h + heads
        h = 31 * h + tvgId.hashCode()
        h = 31 * h + kind.hashCode()
        h = 31 * h + userAgent.hashCode()
        h = 31 * h + referrer.hashCode()
        h = 31 * h + seriesId.hashCode()
        h = 31 * h + info.hashCode()
        h = 31 * h + added.hashCode()
        h = 31 * h + rating.hashCode()
        h = 31 * h + catchupDays
        h = 31 * h + catchupType.hashCode()
        h = 31 * h + catchupSource.hashCode()
        return h
    }

    override fun toString(): String =
        "Channel(id=$id, name=$name, group=$group, url=$url, logo=$logo, tvgId=$tvgId, kind=$kind, " +
            "userAgent=$userAgent, referrer=$referrer, seriesId=$seriesId, info=$info, added=$added, rating=$rating, " +
            "catchupDays=$catchupDays, catchupType=$catchupType, catchupSource=$catchupSource)"

    companion object {
        /** Builds a channel exactly as the data class's constructor did (same names, order and defaults). */
        operator fun invoke(
            id: String,
            name: String,
            group: String,
            url: String,
            logo: String = "",
            tvgId: String = "",
            kind: Kind = Kind.LIVE,
            userAgent: String = "",
            referrer: String = "",
            seriesId: String = "",
            info: String = "",
            added: Long = 0,
            rating: String = "",
            catchupDays: Int = 0,
            catchupType: String = "",
            catchupSource: String = "",
        ): Channel {
            val u = Links.headOf(url)
            val l = Links.headOf(logo)
            return Channel(
                id, name, group, Links.tailOf(url, u), Links.tailOf(logo, l), (u shl 16) or l,
                tvgId, kind, userAgent, referrer, seriesId, info, added, rating, catchupDays, catchupType, catchupSource,
            )
        }
    }

    // A plain field, not `by lazy`: a lazy holder costs ~40 bytes on every entry, which adds up
    // to several MB on playlists with 100,000+ films. Racing threads just compute the same string.
    private var guideKey: String? = null

    /** Guide key: the tvg-id, or the cleaned-up name when the playlist has no id. */
    val epgKey: String
        get() = guideKey ?: run {
            // Name-only keys carry the country, so "FR: beIN Sports 1" and "AR: beIN Sports 1" stay apart.
            tvgId.lowercase().ifEmpty { "name:" + (countryOf(name, group) ?: "") + ":" + normName(name) }
        }.also { guideKey = it }
    /** `url.isEmpty()` / `url.isBlank()` without building the link (lists of every item ask it). */
    val urlEmpty: Boolean get() = (heads ushr 16) == Links.NONE && urlTail.isEmpty()
    val urlBlank: Boolean get() = (heads ushr 16) == Links.NONE && urlTail.isBlank()
    val isSeriesFolder: Boolean get() = seriesId.isNotEmpty() && urlEmpty
    val hasCatchup: Boolean get() = kind == Kind.LIVE && catchupDays > 0

    /** Tidy channel list: the quality the provider's name said ("FHD"), shown as a small mark. */
    var tidyQuality: String? = null
        private set

    /** A copy shown as [display] (Tidy channel list): the same guide, the old name's [quality] as a mark. */
    fun tidied(display: String, quality: String?): Channel {
        val key = epgKey
        return copy(name = display).also {
            it.guideKey = key
            it.tidyQuality = quality
        }
    }

    /** A copy with the name and logo chosen by hand ([edit]); its guide stays the one it had. */
    fun edited(edit: ChannelEdit): Channel {
        if (edit.isEmpty()) return this
        val key = epgKey
        val quality = tidyQuality
        return copy(name = edit.name.trim().ifBlank { name }, logo = edit.logo.trim().ifBlank { logo }).also {
            it.guideKey = key
            it.tidyQuality = quality
        }
    }
}

/** (8.89) Channel is saved and synced as JSON exactly as the data class was: the same fields, names and defaults. */
@Serializable
@kotlinx.serialization.SerialName("app.falak.player.data.Channel")
private class ChannelJson(
    val id: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String = "",
    val tvgId: String = "",
    val kind: Kind = Kind.LIVE,
    val userAgent: String = "",
    val referrer: String = "",
    val seriesId: String = "",
    val info: String = "",
    val added: Long = 0,
    val rating: String = "",
    val catchupDays: Int = 0,
    val catchupType: String = "",
    val catchupSource: String = "",
)

object ChannelSerializer : kotlinx.serialization.KSerializer<Channel> {
    override val descriptor: kotlinx.serialization.descriptors.SerialDescriptor = ChannelJson.serializer().descriptor

    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Channel) =
        encoder.encodeSerializableValue(
            ChannelJson.serializer(),
            ChannelJson(
                value.id, value.name, value.group, value.url, value.logo, value.tvgId, value.kind, value.userAgent,
                value.referrer, value.seriesId, value.info, value.added, value.rating, value.catchupDays,
                value.catchupType, value.catchupSource,
            ),
        )

    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Channel =
        decoder.decodeSerializableValue(ChannelJson.serializer()).let {
            Channel(
                it.id, it.name, it.group, it.url, it.logo, it.tvgId, it.kind, it.userAgent, it.referrer, it.seriesId,
                it.info, it.added, it.rating, it.catchupDays, it.catchupType, it.catchupSource,
            )
        }
}

/**
 * One programme of the TV guide. (8.81, the owner's box: half of the app's memory was the guide, most of it the
 * descriptions) The description is kept where it already is, in the saved guide file (mapped, so it costs no app
 * memory), and read when a page shows it; a programme just downloaded keeps it in memory ([GuideText.Plain]) until
 * the guide is saved and read back. [desc] reads the same either way. Equal when time, title, tag and kind are.
 *
 * (8.87) 32 bytes each (was ~50; a big playlist's guide has a million): the length and the film mark share one
 * number ([span]: milliseconds << 1 | film, up to 12 days), the description's place is an Int, and the rare tag
 * rides on the description's holder ([GuideText.Tagged]).
 */
class Program private constructor(
    val start: Long,
    private val span: Int,
    val title: String,
    private val text: GuideText,
    private val at: Int,
) {
    constructor(start: Long, stop: Long, title: String, desc: String, film: Boolean = false, tag: String = "") :
        this(start, spanOf(start, stop, film), title, GuideText.tagged(GuideText.of(desc), tag), -1)

    val stop: Long get() = start + (span ushr 1)

    /** The guide says it's a film (its XMLTV <category>, 8.44): "Films on now". */
    val film: Boolean get() = (span and 1) != 0

    /** (8.71) "New", "S2 E5" or both ("New · S2 E5"), from <new/> and <episode-num>; around now only. */
    val tag: String get() = (text as? GuideText.Tagged)?.tag ?: ""

    val desc: String get() = text.read(at)

    /** (8.71) The name with its tag, where a programme is shown large ("Doctors · New · S2 E5"). */
    val shownTitle: String get() = tag.let { if (it.isEmpty()) title else "$title · $it" }

    /** The same programme moved or renamed; its description stays where it is unless a new one is given. */
    fun copy(
        start: Long = this.start,
        stop: Long = this.stop,
        title: String = this.title,
        desc: String? = null,
        film: Boolean = this.film,
        tag: String = this.tag,
    ): Program = if (desc != null) {
        Program(start, stop, title, desc, film, tag)
    } else {
        Program(start, spanOf(start, stop, film), title, GuideText.tagged((text as? GuideText.Tagged)?.base ?: text, tag), at)
    }

    override fun equals(other: Any?): Boolean =
        other is Program && other.start == start && other.span == span && other.title == title && other.tag == tag

    override fun hashCode(): Int = ((start.hashCode() * 31 + stop.hashCode()) * 31 + title.hashCode()) * 31 + tag.hashCode()

    override fun toString(): String = "Program(start=$start, stop=$stop, title=$title, film=$film, tag=$tag)"

    companion object {
        /** Longest programme kept (12 days): a longer one ends there. */
        private const val MAX_MS = Int.MAX_VALUE ushr 1

        private fun spanOf(start: Long, stop: Long, film: Boolean): Int =
            ((stop - start).coerceIn(0L, MAX_MS.toLong()).toInt() shl 1) or (if (film) 1 else 0)

        /** A programme whose description is in the saved guide file, its length at [at] ([GuideText.Mapped]). */
        internal fun mapped(start: Long, stop: Long, title: String, text: GuideText, at: Int, film: Boolean, tag: String): Program =
            Program(start, spanOf(start, stop, film), title, GuideText.tagged(text, tag), at)
    }
}

/** Where a programme's description is (see [Program]). */
abstract class GuideText {
    abstract fun read(at: Int): String

    /** Kept in memory (a guide just downloaded, a short guide, a portal's guide). */
    class Plain(private val s: String) : GuideText() {
        override fun read(at: Int): String = s
    }

    /** A programme's tag with where its description is (most programmes have no tag: no holder). */
    class Tagged(val base: GuideText, val tag: String) : GuideText() {
        override fun read(at: Int): String = base.read(at)
    }

    /**
     * In the saved guide file, mapped read-only: [at] = the place of the description's length (an Int), its UTF-8
     * bytes after it. A newer file saved over it doesn't change this one (the mapping keeps the old file's pages).
     */
    class Mapped(private val buf: java.nio.ByteBuffer) : GuideText() {
        override fun read(at: Int): String {
            if (at < 0) return ""
            return try {
                val len = buf.getInt(at)
                if (len <= 0) return ""
                val bytes = ByteArray(len)
                val d = buf.duplicate()
                d.position(at + 4)
                d.get(bytes)
                String(bytes, Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }
        }
    }

    companion object {
        val EMPTY: GuideText = Plain("")
        fun of(s: String): GuideText = if (s.isEmpty()) EMPTY else Plain(s)
        fun tagged(text: GuideText, tag: String): GuideText = if (tag.isEmpty()) text else Tagged(text, tag)
    }
}

class GuideCache(
    val savedAt: Long,
    val programs: Map<String, List<Program>>,
    val matched: Int = 0,
    /** Live channels the guide was matched against. */
    val total: Int = 0,
    /** Every channel the guide sources offer, for fixing a channel's guide by hand. */
    val channels: List<GuideChannel> = emptyList(),
    /**
     * Guide keys of the channels it was matched for (hidden groups are left out). Showing a
     * group again needs a fresh download only if one of its channels isn't in here.
     */
    val scope: Set<String> = emptySet(),
    /** (8.71) Playlist key → the guide's logo for that channel (shown where the playlist has none). */
    val logos: Map<String, String> = emptyMap(),
)

/**
 * What one guide source did on its last download: how many of the playlist's live channels it has
 * a guide for, and how many of those no earlier source covered (its real contribution).
 */
@Serializable
data class GuideSourceStat(
    val url: String,
    val label: String,
    val provider: Boolean,
    val matched: Int,
    val added: Int,
    val ok: Boolean,
    /** Channels it shares with the guides before it whose programmes could be compared… */
    val compared: Int = 0,
    /** …and how many of them line up as they are. */
    val agree: Int = 0,
    /** Minutes to add to this source's times to line up with the others (0: no fix needed). */
    val suggestShift: Int = 0,
    /** Shared channels that line up with [suggestShift]. */
    val shiftVotes: Int = 0,
    /** Correction already applied to this source, in minutes. */
    val applied: Int = 0,
    /** (8.95) Added by the app itself (a free guide for the channels the others leave empty). */
    val auto: Boolean = false,
    /** Name of the guide it was compared with. */
    val against: String = "",
)

/** A channel listed in a guide source: its XMLTV id, display name and the source's host. */
class GuideChannel(val id: String, val name: String, val source: String, val icon: String = "")

/** A user-made list of channels, films or series ("Sports", "Kids", …). */
@Serializable
data class FavList(val id: String, val name: String, val ids: List<String> = emptyList())

/** List id of the built-in Favourites list (stored in [AppState.favorites]). */
const val DEFAULT_LIST = "fav"

/**
 * Country/language tags in front of names: "UK: ", "UK | ", "|UK| ", "[UK] ", "(AR) ", "AR ▎ ", "USA - ".
 * Group 1 = bracketed tag, group 2 = bare tag followed by a separator.
 */
private val PREFIX = Regex(
    "^\\s*(?:[\\[(|]\\s*([a-z0-9]{2,3})\\s*[\\])|]\\s*[|:▎┃•\\-–—]*\\s*|([a-z0-9]{2,3})\\s*(?:[|:▎┃•]+\\s*|\\s[-–—]\\s+|[-–—]\\s+))",
)
/** Superscript tags like ᴴᴰ, ᶠᴴᴰ, ⁴ᴷ (phonetic extensions and super/subscripts). */
private val SUPERSCRIPT = Regex("[\\u1D00-\\u1DBF\\u2070-\\u209F]+")
private val BRACKETS = Regex("[\\[(][^\\])]*[\\])]")
private val QUALITY = Regex(
    "\\b(fhd|uhd|hd|sd|4k|8k|hevc|h\\.?26[45]|1080[pi]?|720p?|2160p?|50fps|60fps|fps|hq|lq|backup|vip|raw|multi|" +
        "hdr|dolby|full hd|ultra hd|low|high|alt|bk|orig|original|direct|ᴴᴰ|ᶠᴴᴰ|ᵁᴴᴰ|ᴿᴬᵂ|⁴ᴷ|ˢᴰ)\\b",
)
private val NON_WORD = Regex("[^\\p{L}\\p{N}+]+")
private val COMBINING = Regex("\\p{Mn}+")
/** Non-country prefixes providers put in front of names. */
private val TAGS = setOf(
    "en", "eng", "ara", "arb", "fra", "fre", "ger", "ita", "spa", "esp", "por", "tur", "hin", "urd", "per", "kur",
    "int", "vip", "top", "ott", "4k", "hd", "fhd", "uhd", "sd", "ex", "ext", "pl", "24", "7",
)

/** Words that some guides add and others don't ("Al Jazeera" vs "Al Jazeera Channel"). */
private val GENERIC = setOf("tv", "channel", "network", "television", "the", "live", "east", "hd")

/** Lowercase, accents removed, country prefixes and quality tags dropped, split into words. */
fun nameWords(s: String): List<String> {
    var t = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
    // (8.89) Each pattern only where it can match: every one made a matcher (and its native part) per name, a
    // big playlist's guide match made hundreds of thousands of them. The same results as running them always.
    if (hasNonSpacingMark(t)) t = COMBINING.replace(t, "")
    if (t.any { it in '\u1D00'..'\u1DBF' || it in '\u2070'..'\u209F' }) t = SUPERSCRIPT.replace(t, " ")
    t = t.replace("&", " and ")
    repeat(2) { // "VIP | UK | BBC One"
        val m = PREFIX.find(t)
        val tag = m?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        if (m != null && tag != null && (canonCountry(tag) != null || tag in TAGS)) t = t.substring(m.range.last + 1)
    }
    if (t.indexOf('[') >= 0 || t.indexOf('(') >= 0) t = BRACKETS.replace(t, " ")
    t = QUALITY.replace(t, " ")
    return t.split(NON_WORD).filter { it.isNotEmpty() }
}

/** A letter's accent mark (Unicode's Mn, as `\\p{Mn}`) anywhere in [s]. */
internal fun hasNonSpacingMark(s: String): Boolean {
    var i = 0
    while (i < s.length) {
        val c = s.codePointAt(i)
        if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) return true
        i += Character.charCount(c)
    }
    return false
}

/**
 * "AR: MBC 1 HD", "[AE] MBC1 (Backup)" and "mbc1" all become "mbc1", so guides can be
 * matched by channel name when the playlist's tvg-id doesn't match the guide.
 */
fun normName(s: String): String = nameWords(s).joinToString("")

/**
 * The same channel whatever group or quality it is listed in ("AR | beIN Sports 1 FHD" and
 * "beIN SPORTS 1 HD" in an Arabic group): its country and its name without quality tags.
 */
fun sameChannelKey(ch: Channel): String = (countryOf(ch.name, ch.group) ?: "") + ":" + normName(ch.name)

/** 4 = 4K, 3 = FHD, 2 = HD (or not stated), 1 = SD: to try backup streams in a sensible order. */
fun qualityRank(ch: Channel): Int {
    val s = ch.name.lowercase()
    return when {
        RANK_4K.containsMatchIn(s) -> 4
        RANK_FHD.containsMatchIn(s) -> 3
        RANK_SD.containsMatchIn(s) -> 1
        else -> 2
    }
}

// Made once (a big playlist asks for thousands of names in a row).
private val RANK_4K = Regex("\\b(4k|uhd|2160p?|3840p?)\\b")
private val RANK_FHD = Regex("\\b(fhd|1080p?)\\b")
private val RANK_SD = Regex("\\b(sd|480p?|576p?|low)\\b")

/** Like [normName] but also ignores generic words such as "TV" and "Channel". */
fun looseName(s: String): String = nameWords(s).filter { it !in GENERIC }.joinToString("")

private val COUNTRY_WORDS = listOf(
    "united kingdom" to "uk", "england" to "uk", "british" to "uk", "scotland" to "uk",
    "united states" to "us", "usa" to "us", "america" to "us",
    "arabic" to "ar", "arab" to "ar", "عربي" to "ar", "france" to "fr", "french" to "fr",
    "germany" to "de", "deutsch" to "de", "canada" to "ca", "india" to "in", "hindi" to "in",
    "turkey" to "tr", "turkish" to "tr", "türk" to "tr", "spain" to "es", "españa" to "es", "spanish" to "es",
    "italy" to "it", "italia" to "it", "portugal" to "pt", "brazil" to "br", "brasil" to "br",
    "australia" to "au", "egypt" to "eg", "netherlands" to "nl", "dutch" to "nl", "poland" to "pl",
    "pakistan" to "pk", "ireland" to "ie", "mexico" to "mx", "latino" to "mx", "greece" to "gr",
)

/** Real country (or "ar" for Arabic) codes; other prefixes like "EN" or "VIP" say nothing about the guide. */
private val COUNTRY_CODES = setOf(
    "uk", "us", "ca", "au", "nz", "ie", "fr", "de", "at", "ch", "it", "es", "pt", "br", "mx", "ar", "tr", "in",
    "pk", "bd", "nl", "be", "se", "no", "dk", "fi", "pl", "ro", "gr", "ru", "ua", "ae", "sa", "eg", "qa", "kw",
    "lb", "ma", "dz", "tn", "iq", "jo", "om", "bh", "sy", "ps", "ly", "sd", "ye", "il", "ir", "af", "za", "ng",
    "ke", "ph", "id", "my", "sg", "th", "vn", "cn", "hk", "tw", "jp", "kr", "al", "rs", "hr", "ba", "mk", "bg",
    "hu", "cz", "sk", "si", "cl", "co", "pe", "ve", "ec", "uy", "cr", "pa", "do", "pr", "cu", "lat",
)

private val ARABIC_REGION = setOf(
    "ar", "ae", "sa", "eg", "qa", "kw", "lb", "ma", "dz", "tn", "iq", "jo", "om", "bh", "sy", "ps", "ly", "sd", "ye",
)

private fun canonCountry(code: String): String? = when (val c = code.lowercase()) {
    "gb", "eng" -> "uk"
    "usa" -> "us"
    "lat" -> "mx"
    else -> c.takeIf { it in COUNTRY_CODES }
}

/** Country of a playlist channel from its name prefix ("UK: …") or its group ("UK | Sports", "ARABIC"). */
fun countryOf(name: String, group: String): String? {
    for (s in listOf(name, group)) {
        var t = s.lowercase()
        repeat(2) { // "VIP | UK | …": look past one non-country tag
            val m = PREFIX.find(t) ?: return@repeat
            val tag = m.groupValues[1].ifEmpty { m.groupValues[2] }
            canonCountry(tag)?.let { return it }
            if (tag !in TAGS) return@repeat
            t = t.substring(m.range.last + 1)
        }
    }
    val g = group.lowercase()
    return COUNTRY_WORDS.firstOrNull { (w, _) -> g.contains(w) }?.second
}

/** Country suffix of an XMLTV id: "BBCOne.uk" → "uk", "MBC1.ae" → "ae". */
fun guideCountry(guideId: String): String? {
    val tail = guideId.substringAfterLast('.', "")
    return if (tail.length in 2..3) canonCountry(tail) else null
}

/** 2 = same country (or same Arabic region), 1 = unknown on either side, 0 = different countries. */
fun countryAgreement(channel: String?, guide: String?): Int = when {
    channel == null || guide == null -> 1
    channel == guide -> 2
    channel in ARABIC_REGION && guide in ARABIC_REGION -> 2
    else -> 0
}

class Season(val number: Int, val episodes: List<Channel>)

class SeriesInfo(
    val plot: String,
    val cover: String,
    val seasons: List<Season>,
    val backdrop: String = "",
    val genre: String = "",
    val cast: String = "",
    val year: String = "",
    val rating: String = "",
)

/** Movie details (Xtream get_vod_info). */
class VodInfo(
    val plot: String,
    val poster: String,
    val backdrop: String,
    val genre: String,
    val cast: String,
    val director: String,
    val year: String,
    val duration: String,
    val rating: String,
    val trailer: String,
)

@Serializable
data class PlaylistCache(
    val channels: List<Channel>,
    val epgUrl: String = "",
    /** Xtream server time zone (IANA id), needed to request replays at the right time. */
    val serverTz: String = "",
    /** When this copy was downloaded (epoch ms); drives the automatic refresh. */
    val savedAt: Long = 0,
)

@Serializable
data class Settings(
    /** 0 = fit, 1 = fill (stretch), 2 = zoom (crop) */
    val aspect: Int = 0,
    val bigBuffer: Boolean = false,
    /** Interlaced (1080i) live channels smoothed (8.35): they play with VLC, which deinterlaces. This device's. */
    val deinterlace: Boolean = false,
    /** Server names a provider's DNS blocks (8.58): "auto", "always" or "off" ([SecureDns]). This device's. */
    val secureDns: String = "auto",
    /**
     * "Still watching?" (8.42): after this many hours with no key or touch the player asks, and stops after
     * a minute without an answer (a live channel lets go of its connection). 0 = never. This device's.
     */
    val stillWatchingHours: Int = 3,
    /**
     * (10.2, the audit: TiviMate's "reminder that plays the channel") a reminder set by hand switches to its
     * channel when the programme starts, after a 10 s countdown that "Stay here" stops, while the app is open.
     * Alert words only offer it. Syncs.
     */
    val reminderSwitch: Boolean = true,
    /** The accent colour (8.45): a key of ui.Accents ("orange", "blue"…). Syncs, like the theme. */
    val accent: String = "orange",
    /** What the player's info shows (8.45), keys of [PlayerInfo]; syncs. */
    val playerInfo: List<String> = PlayerInfo.DEFAULT,
    /** Decode all audio in software (FFmpeg). Fixes silent Dolby/DTS on boxes whose HDMI passthrough fails. */
    val softwareAudio: Boolean = false,
    val preferHls: Boolean = false,
    val openLast: Boolean = true,
    /** (8.95) Free guides added by themselves for channels without one (Settings → Playlists & channels). */
    val autoGuides: Boolean = true,
    /** (8.92) "last" / "ask" / "this" (see StartPlaylist); "" = as [openLast] says. This device's. */
    val openWith: String = "",
    /** (8.92) The playlist opened every time when [openWith] is "this". This device's. */
    val openWithId: String = "",
    /** ISO 639 code like "ar" or "en"; empty = what the stream prefers. English unless changed. */
    val audioLang: String = "", // "" = this device's language (9.3; was "en")
    /** Show subtitles/closed captions automatically when a stream has them. */
    val subtitlesOn: Boolean = false,
    /** "" = this device's language (11.7; was "en"). */
    val subtitleLang: String = "",
    /** (11.7) "needed" / "always" / "off", see [subtitleMode]; "" = not picked yet. */
    val subtitleShow: String = "",
    /** (11.7) The subtitles and audio picked last are used on every live channel (off: each remembers its own). This device's. */
    val sameTracksLive: Boolean = true,
    /** (11.7) The same for films and series. This device's. */
    val sameTracksVod: Boolean = true,
    /** Subtitle size: 0 small, 1 normal, 2 large, 3 extra large. */
    val subSize: Int = 1,
    /** Subtitle text colour: "white" or "yellow". */
    val subColor: String = "white",
    /** Behind the subtitle text: "box" (dark band) or "outline" (dark edge round the letters). */
    val subEdge: String = "box",
    /** Auto captions: where they sit, "bottom" (where the stream's own go), "raised" (clear of news tickers) or "top". */
    val autoCapsPosition: String = "bottom",
    /** Auto captions: how many lines show at once (1 to 3). */
    val autoCapsLines: Int = 2,
    /** Auto captions "in time with the speech": they hear the sound 2 seconds early, each word shown as it's said. */
    val syncedCaptions: Boolean = false,
    /** TVs: switch the screen's refresh rate to the video's frame rate: "off", "vod" (films and series) or "all". */
    val frameRate: String = "vod",
    /** OpenSubtitles.com: free API key (+ optional account for more downloads per day). */
    val osApiKey: String = "",
    val osUser: String = "",
    val osPass: String = "",
    val pin: String = "",
    val lockAdult: Boolean = true,
    /** playlistId -> locked group names */
    val lockedGroups: Map<String, List<String>> = emptyMap(),
    /** playlistId -> group names the user doesn't want to see */
    val hiddenGroups: Map<String, List<String>> = emptyMap(),
    /** Old theme index (before 4.1); no longer used. */
    val theme: Int = 0,
    /** "auto" (light from sunrise, dark from sunset, see SunTimes), "light" or "dark". */
    val themeMode: String = "auto",
    /** Not used since 8.14 (one look, Spotlight); kept so settings saved or synced by older versions still read. */
    val look: String = "sidebar",
    /** Idle or paused for a while: a slideshow of the library with the time (instead of a still picture). */
    val ambient: Boolean = true,
    /** Sidebar look: sections shown as a grid rather than a list. */
    val gridSections: List<String> = listOf("MOVIES", "SERIES"),
    /** Screen layout: "auto" (detected), "tv" (remote control) or "phone" (touch). */
    val layout: String = "auto",
    /** Turn quiet channels up and loud ones down so every channel plays at a similar volume. */
    val levelVolume: Boolean = true,
    /** Night sound (clearer voices, softer bangs): "auto" = from sunset to sunrise where you are, "on", "off". */
    val nightSound: String = "auto",
    /** Series: the next episode starts by itself after a short countdown. */
    val autoNextEpisode: Boolean = true,
    /** More profiles than "Me" (each with its own favorites and Continue watching). Off until switched on. */
    val profilesOn: Boolean = false,
    /** The main profile's name in "Who's watching?". */
    val mainProfileName: String = "Me",
    /** Profile pictures (8.38, [Avatars]): the main profile's and the Kids profile's ("" = not picked). */
    val mainAvatar: String = "",
    val kidsAvatar: String = "",
    /** Prayer time reminders: "off" (default), "remind" (a banner), "pause" (banner, and the player pauses). */
    val prayerMode: String = "off",
    /** Calculation method key ([PrayerTimes.Method]); "" = the usual one where the user is. */
    val prayerMethod: String = "",
    /** Asr: "std", "hanafi", or "" for the local custom. */
    val prayerAsr: String = "",
    /** (11.3) The city prayer times are for ([PrayerCities]); "" (or another time zone's city) = the time zone's own. */
    val prayerCity: String = "",
    // (10.1) playerRotation, unused since 8.10, was removed: older versions' files still carry it (ignored).
    // (10.7) turnWithPhone was removed: every page follows the phone's own rotation setting.
    /** Downloads (films and episodes to watch offline) only on Wi-Fi. */
    val downloadWifiOnly: Boolean = true,
    /** A downloaded film or episode watched to the end is deleted from Downloads once the player leaves it. */
    val downloadDeleteWatched: Boolean = false,
    /** Video player: "auto" (picked for this TV), "exo", "exo_soft", "vlc" or "external". */
    val player: String = "auto",
    /** Refresh the playlist in the background when the saved copy is older than this; 0 = never. */
    val autoRefreshHours: Int = 6,
    /** Tell the user (notification + What's new) when a refresh finds new channels, films or series. */
    val notifyNew: Boolean = true,
    /** When the app starts fresh (it was fully closed), play the live channel watched last. */
    val startLastChannel: Boolean = true,
    /** The page a playlist opens on: "home" or "live" (Live TV, for people who mostly watch channels). This device's. */
    val startOn: String = "home",
    /**
     * The look: "cinema" or "classic" (9.7: Spotlight and Aura are gone; a device still on one is moved at start).
     * This device's. (Not [look]: older versions still sync that one.) Cinema is the default; a new install on a
     * TV starts in Classic (9.3).
     */
    val appLook: String = "cinema",
    /** (12.1) The Glass look on a TV: how see-through its lists are over the channel, "light", "medium" or "dark". This device's. */
    val glassLevel: String = "medium",
    /** (12.3) Every window's glass: "calm" or "clear" (ui/WindowGlass.kt). This device's. */
    val windowGlass: String = "calm",
    /** (8.76) The phone bar's tabs, "Arrange tab bar" ([BarTabs] keys; empty = the usual ones); every look's since 10.3. */
    val cinemaTabs: List<String> = emptyList(),
    /** (8.77) The TV menu, arranged (empty = as it comes; see ui/TvMenu.kt); every look's since 10.3. */
    val cinemaMenu: List<String> = emptyList(),
    /** (10.7) The player's buttons turned off (Settings → Watching → Player buttons, see [PlayerButtons]), this device's. */
    val playerButtonsOff: List<String> = emptyList(),
    /** Live TV: groups whose names start the same way ("UK | Sports", "UK | News") fold into folders (8.20). */
    val groupFolders: Boolean = true,
    /** Kids mode: only [kidsGroups] are shown; Settings and group pages need the PIN. */
    val kidsMode: Boolean = false,
    /** playlistId -> the groups kids mode shows. */
    val kidsGroups: Map<String, List<String>> = emptyMap(),
    /** Keep everything (playlists, favorites, Continue watching, profiles, settings…) the same on linked devices. Off until linked. */
    val syncOn: Boolean = false,
    /** Asked Android for permission to show notifications (Android 13+), so it isn't asked again. */
    val askedNotify: Boolean = false,
    /** playlistId -> (channel guide key -> guide channel id chosen by hand; "" = no guide) */
    val guideOverrides: Map<String, Map<String, String>> = emptyMap(),
    /** Tidy channel list: names without provider labels and quality tags ("AR: MBC 1 FHD" → "MBC 1"). */
    val cleanNames: Boolean = true,
    /** Tidy channel list: one entry for a channel a group lists in several qualities. */
    val mergeDuplicates: Boolean = true, // on since 9.3 (the owner: the best default)
    /** Back from a live channel keeps it playing small in a corner of the lists. */
    val miniPlayer: Boolean = true,
    /** TV, Live (list): the channel the remote rests on plays small in the preview beside the list. */
    val livePreview: Boolean = true,
    /** Phones: the sound carries on with the screen off or the app left (lock-screen controls). */
    val listenMode: Boolean = false,
    /** Voice search listens for "ar" or "en"; "" = the device's language. */
    val voiceLang: String = "",
    /** Kids profile: minutes of watching a day; 0 = no limit (see KidsTime). */
    val kidsDailyMinutes: Int = 0,
    /** Kids profile: bedtime, in minutes after midnight; -1 = none. Until [kidsWakeUp]. */
    val kidsBedtime: Int = -1,
    val kidsWakeUp: Int = 7 * 60,
    /** Ramadan mode: "auto" (on during Ramadan) or "off". */
    val ramadanMode: String = "auto",
    /** Ramadan dates moved by hand, by Hijri year: "1448" → "2027-02-07|2027-03-08" (see Ramadan.encode). */
    val ramadanDates: Map<String, String> = emptyMap(),
    /** Phones: a notification this many minutes before Imsak during Ramadan; 0 = none. */
    val suhoorReminder: Int = 0,
    /** Pause & rewind live TV: live channels play through a buffer kept on this device; "on" or "off". */
    val liveBuffer: String = "on",
    /**
     * Sound timing (8.29; the owner picked it): ms the sound is moved, + later, − earlier (a
     * soundbar that makes the sound late wants it earlier). This device's: it depends on its speakers.
     */
    val audioDelayMs: Int = 0,
    /** How far back live TV can be rewound, in minutes (the buffer is cleared when the channel changes). */
    val liveBufferMinutes: Int = 30,
    /** Recordings: where they're saved ("" = this device, else the folder on a USB drive or memory card). */
    val recordDir: String = "",
    /** Recordings from the guide start this many minutes early and end this many late (shows rarely run to the minute). */
    val recordEarly: Int = 2,
    val recordLate: Int = 5,
    /** (12.5) Saved recordings older than this many days are deleted by themselves, except the ones kept; 0 = never (until switched on). */
    val recordKeepDays: Int = 0,
    /** (12.5) The order of the saved recordings ([app.falak.player.record.RecSort]); "" = newest first. */
    val recordSort: String = "",
    /** TVs: open The Player when the TV starts (off unless switched on). */
    val startOnBoot: Boolean = false,
    /** Home's rows in the order chosen (see HomeRows); empty = the usual order. */
    val homeRows: List<String> = emptyList(),
    /** Home's rows switched off. */
    val homeHidden: List<String> = emptyList(),
    /** Groups pinned to Home (8.34): "playlist id|KIND|group", in the order pinned. */
    val homePins: List<String> = emptyList(),
    /** Remote buttons given a job while watching: key code (as text) -> action (see KeyActions). */
    val keyActions: Map<String, String> = emptyMap(),
    /**
     * Add-ons' links (their base, see Addons.normalize), in the order added. GitHub version only;
     * synced with Wi-Fi linking like other settings, so one added on the phone reaches the TV.
     */
    val addons: List<String> = emptyList(),
    /** Add-ons switched off (10.8): still in [addons], but asked for nothing. Synced too. */
    val addonsOff: List<String> = emptyList(),
    /** The app's version opened last on this device ("" before 8.27, or on a new install): for the update guide (AppChanges). */
    val seenVersion: String = "",
    /** The guide to the main buttons is to be shown when a playlist's pages are next on screen (Guide.TOUR). */
    val tourDue: Boolean = false,
    /** Ask introdb.app where the intro, recap and credits are, for the skip buttons (see SkipSegments, TitleMatch). */
    val skipLookup: Boolean = true,
    /** Live TV: channels that didn't work are left out of the rows and lists for a week (see DeadChannels). */
    val hideDead: Boolean = true,
    /** Torrent links may start on mobile data without asking (8.28; off: asked each time, see AddonsUi). */
    val torrentOnData: Boolean = false,
    /** The kind of add-on link picked last ("Torrentio|1080p|t"): what one-tap Play looks for (Addons.pickLink). */
    val addonPick: String = "",
    /** The add-ons' portal (8.23): My list, newest first. Synced like other settings. */
    val addonSaved: List<AddonItem> = emptyList(),
    /** The add-ons' portal: Continue watching, newest first (see Addons.noteStart / noteProgress). */
    val addonWatch: List<AddonWatch> = emptyList(),
)

/**
 * (11.7, the owner: "defaults from the start, in the device's own language") When subtitles come on by themselves:
 * "needed" (the start: in the subtitle language, when the sound isn't in it), "always" (whenever there are any; what the
 * switch before 11.7 did, [Settings.subtitlesOn]) or "off".
 */
val Settings.subtitleMode: String get() = subtitleShow.ifEmpty { if (subtitlesOn) "always" else "needed" }

/** The add-ons that work in Stremio: the ones added, without those switched off. */
val Settings.addonsOn: List<String> get() = if (addonsOff.isEmpty()) addons else addons.filter { it !in addonsOff }

/** A channel renamed or given another logo by hand (long-press → Rename or change logo). */
@Serializable
data class ChannelEdit(val name: String = "", val logo: String = "") {
    fun isEmpty(): Boolean = name.isBlank() && logo.isBlank()
}

/** Watch progress of a movie or episode. */
@Serializable
data class Watch(
    val pos: Long,
    val dur: Long,
    // Enough to show it in "Continue watching" and resume it directly (episodes aren't in the main list).
    val title: String = "",
    val image: String = "",
    val url: String = "",
    val kind: Kind = Kind.MOVIE,
    val seriesId: String = "",
    /** When it was last watched (for syncing with other devices); 0 on entries saved before 5.0. */
    val at: Long = 0,
)

/**
 * Watched to the end (8.31): kept with its position at its length, so a series' page knows what was
 * seen and "Next episode" follows it (it used to be forgotten). Not in Continue watching, and it plays
 * from the start again. Also what a long press on an episode marks.
 */
val Watch.done: Boolean get() = dur > 0 && pos >= dur

@Serializable
data class AppState(
    val playlists: List<Playlist> = emptyList(),
    /** playlistId -> channel ids */
    val favorites: Map<String, List<String>> = emptyMap(),
    /** playlistId -> the user's own lists, in display order */
    val favLists: Map<String, List<FavList>> = emptyMap(),
    val recents: Map<String, List<String>> = emptyMap(),
    val lastPlaylistId: String? = null,
    /** (8.92) Profile id ("" = main) → the playlist it watched last. This device's, not synced. */
    val lastPlaylistFor: Map<String, String> = emptyMap(),
    val settings: Settings = Settings(),
    /** progressKey(playlistId, channelId) -> position */
    val progress: Map<String, Watch> = emptyMap(),
    /** What's new: what playlist refreshes added, newest first (last 40). */
    val notices: List<Notice> = emptyList(),
    /** playlistId -> the live channel watched last (played again when the app starts fresh). */
    val lastLive: Map<String, String> = emptyMap(),
    /** Automatic sync with linked devices. */
    val sync: SyncMeta = SyncMeta(),
    /** Channels that didn't work, per playlist: channel id → when (see DeadChannels). This device's. */
    val dead: Map<String, Map<String, Long>> = emptyMap(),
    /** Where each show's intro starts and ends ("playlistId|show"), learned when you skip it. */
    val intros: Map<String, Intro> = emptyMap(),
    /** Series you follow, per playlist: told when new episodes appear. */
    val followed: Map<String, List<FollowedSeries>> = emptyMap(),
    /** Extra profiles (Settings → Profiles); the main one isn't listed. */
    val profiles: List<Profile> = emptyList(),
    /** The profile watching: "" = the main one, [KIDS_PROFILE] or a [Profile.id]. */
    val activeProfile: String = "",
    /** Phones paired as remotes (Settings → Phone remote). */
    val remotes: List<RemotePhone> = emptyList(),
    /** Programmes to be reminded of ("Remind me" in the TV guide), kept on this device. */
    val reminders: List<Reminder> = emptyList(),
    /** Words to be alerted about: any programme with them in its name (Settings → Reminders & alerts). */
    val alertWords: List<String> = emptyList(),
    /** Each playlist's groups and channels in the order chosen (Arrange), by playlist id. */
    val arranged: Map<String, Arrangement> = emptyMap(),
    /** Channels renamed or given another logo by hand: playlist id -> channel id -> the change. */
    val channelEdits: Map<String, Map<String, ChannelEdit>> = emptyMap(),
)

/**
 * A playlist's own order (Arrange, "To top"): the groups and channels listed here come first, in
 * this order; the rest follow in the playlist's order.
 */
@Serializable
data class Arrangement(
    /** Kind name ("LIVE", "MOVIE", "SERIES") -> group names. */
    val groups: Map<String, List<String>> = emptyMap(),
    /** "<kind name>|<group>" -> channel ids. */
    val channels: Map<String, List<String>> = emptyMap(),
) {
    fun isEmpty(): Boolean = groups.values.all { it.isEmpty() } && channels.values.all { it.isEmpty() }

    fun has(kind: Kind): Boolean =
        !groups[kind.name].isNullOrEmpty() || channels.any { (k, v) -> v.isNotEmpty() && k.startsWith(kind.name + "|") }

    companion object {
        val NONE = Arrangement()

        fun channelsKey(kind: Kind, group: String) = kind.name + "|" + group

        /**
         * What to keep for [order] (the whole new order): only the start of it, up to where the rest
         * already follows the playlist's own order ([natural]: each item's place in the playlist).
         */
        fun <T> trimmed(order: List<T>, natural: Map<T, Int>): List<T> {
            var k = order.size
            while (k > 0) {
                val here = natural[order[k - 1]] ?: break
                val next = if (k < order.size) natural[order[k]] ?: Int.MAX_VALUE else Int.MAX_VALUE
                if (here > next) break
                k--
            }
            return order.subList(0, k).toList()
        }
    }
}

/** A programme the user asked to be reminded of. */
@Serializable
data class Reminder(
    val playlistId: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val start: Long,
    val stop: Long,
) {
    val key: String get() = "$channelId|$start"
}

/** A phone paired as a remote: a hash of its key (the key itself stays on the phone). */
@Serializable
data class RemotePhone(val hash: String, val label: String, val addedAt: Long, val lastUsed: Long = 0)

/** The Kids profile's id (kids mode). */
const val KIDS_PROFILE = "kids"
const val PROFILE_COLORS = 6

/** Someone else in the house: their own favorites, lists, recents and Continue watching. */
@Serializable
data class Profile(val id: String, val name: String, val color: Int = 0, val avatar: String = "")

/**
 * The key a playlist's personal data (favorites, lists, recents, Continue watching, last channel)
 * is kept under for the profile watching: the playlist id itself for the main profile.
 */
fun AppState.mine(playlistId: String): String = if (activeProfile.isEmpty()) playlistId else "$playlistId@$activeProfile"

/** A show's opening titles, in ms from the start of an episode. */
@Serializable
data class Intro(val start: Long, val end: Long)

/** A followed series and how many episodes it had when last checked. */
@Serializable
data class FollowedSeries(
    val seriesId: String,
    val name: String,
    val logo: String = "",
    val episodes: Int = 0,
    val checkedAt: Long = 0,
)

/** One refresh's worth of new channels, films and series (What's new). */
@Serializable
data class Notice(
    val id: Long,
    val playlistId: String,
    val playlistName: String,
    val live: Int,
    val films: Int,
    val series: Int,
    /** The groups they went into, biggest first (up to 8). */
    val groups: List<NoticeGroup> = emptyList(),
    /** A few of the new items, to show and open (up to 60). */
    val items: List<String> = emptyList(),
    val read: Boolean = false,
    /** New episodes of a followed series ([show] is its name). */
    val episodes: Int = 0,
    val show: String = "",
) {
    /** "27 films · 3 channels · 2 series", or "2 new episodes of The Show" */
    fun summary(): String = if (episodes > 0 && show.isNotBlank()) {
        "$episodes new episode" + (if (episodes == 1) "" else "s") + " of $show"
    } else listOfNotNull(
        films.takeIf { it > 0 }?.let { "$it new film" + if (it == 1) "" else "s" },
        series.takeIf { it > 0 }?.let { "$it new series" },
        live.takeIf { it > 0 }?.let { "$it new channel" + if (it == 1) "" else "s" },
    ).joinToString(" · ")
}

/** (10.5) What's new forgets an entry 48 hours after it came (a notice's id is the time it was made). */
object Notices {
    const val KEEP_MS = 48L * 3_600_000L

    fun fresh(list: List<Notice>, now: Long): List<Notice> = list.filter { now - it.id < KEEP_MS }
}

@Serializable
data class NoticeGroup(val kind: Kind, val group: String, val count: Int)

val ADULT_GROUP = Regex("(?i)(xxx|adult|18\\s*\\+|porn)")

fun progressKey(playlistId: String, channelId: String) = "$playlistId|$channelId"

/** 64-bit FNV-1a hash, so ids stay stable across playlist refreshes. */
fun stableId(s: String): String {
    var h = 0xcbf29ce484222325UL.toLong()
    for (c in s) {
        h = h xor c.code.toLong()
        h *= 0x100000001b3L
    }
    return java.lang.Long.toUnsignedString(h, 36)
}

/**
 * Some providers list the same stream twice. Lists key their rows by id and crash on duplicates,
 * so later copies get "_2", "_3"… (the first keeps its id, so favourites stay put).
 */
/**
 * Refreshing rebuilds the whole playlist while the old one is still on screen. Swapping each fresh
 * entry for the identical one already in memory means a big playlist is never held twice (holding
 * two copies of 150,000 films, plus a playing 4K film's buffer, ran phones out of memory).
 */
fun interface Reuse {
    fun of(ch: Channel): Channel

    companion object {
        val NONE = Reuse { it }

        fun from(old: Map<String, Channel>): Reuse =
            if (old.isEmpty()) NONE else Reuse { ch -> old[ch.id]?.takeIf { it == ch } ?: ch }
    }
}

fun ensureUniqueIds(list: List<Channel>): List<Channel> {
    val seen = HashSet<String>(list.size * 2)
    var out: ArrayList<Channel>? = null
    // (8.67) Where the last copy of an id stopped: the next one starts there, not at 2 again (an id the
    // playlist repeats thousands of times took quadratic time). The ids come out the same: every number
    // below the last one given was already taken.
    var next: HashMap<String, Int>? = null
    for ((i, ch) in list.withIndex()) {
        if (seen.add(ch.id)) {
            out?.add(ch)
            continue
        }
        if (out == null) out = ArrayList<Channel>(list.size).apply { addAll(list.subList(0, i)) }
        val from = (next ?: HashMap<String, Int>().also { next = it })
        var n = from[ch.id] ?: 2
        while (!seen.add("${ch.id}_$n")) n++
        from[ch.id] = n + 1
        out.add(ch.copy(id = "${ch.id}_$n"))
    }
    return out ?: list
}

/** "tv.example.com" → "tv•••.com": enough to recognise, without showing the server's address. */
fun maskHost(host: String): String {
    val h = host.substringAfter("://").substringBefore('/').substringBefore(':').trim()
    if (h.isEmpty()) return "•••"
    val isIp = h.all { it.isDigit() || it == '.' }
    val tld = h.substringAfterLast('.', "")
    return if (isIp || tld.isEmpty() || tld == h) h.take(2) + "•••" else h.take(2) + "•••." + tld
}

private val URL_IN_TEXT = Regex("(?i)\\b(?:https?|rtmp|rtsp|udp)://[^\\s\"')]+")

/** Removes server addresses from a message before it is shown (errors can contain links or hosts). */
fun hideAddresses(text: String, vararg urls: String): String {
    var t = URL_IN_TEXT.replace(text) { maskHost(it.value) }
    for (u in urls) {
        val host = u.substringAfter("://").substringBefore('/').substringBefore(':').trim()
        if (host.length >= 4) t = t.replace(host, maskHost(host), ignoreCase = true)
    }
    return t
}

/** True for names that are really a server address (older versions named playlists after the host). */
fun looksLikeAddress(name: String): Boolean {
    val n = name.trim().lowercase()
    if (n.contains("://")) return true
    return Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+(:\\d+)?$").matches(n) && n.any { it == '.' }
}
