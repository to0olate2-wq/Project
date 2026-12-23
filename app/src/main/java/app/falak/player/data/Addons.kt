package app.falak.player.data

import app.falak.player.torrent.TorrentSource
import app.falak.player.torrent.Torrents
import app.falak.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/*
 * Stremio-style add-ons (8.12): the user adds an add-on's link (its manifest.json); the app asks it
 * for lists of films and series ("catalogs"), their details ("meta") and links to play ("streams").
 * The format is open: https://github.com/Stremio/stremio-addon-sdk/tree/master/docs/api
 *
 * One place for all of them (10.8, the owner): the playlists show a single entry, "Stremio", and every add-on works
 * inside it: lists are its rows, links the sources on a film's page, subtitles go to the player (see [Addons.jobs]).
 *
 * Owner's choices: GitHub version only (not on Google Play, see [Addons.enabled]); only links the
 * player can open (web links). Torrent links are counted and left out (no torrent engine). No
 * add-on comes with the app: users add their own links.
 */

data class AddonCatalog(
    val type: String,
    val id: String,
    val name: String,
    /** It can be searched ("search" extra). */
    val searchable: Boolean,
    /** Only with a search (or another required extra that isn't a pick from [genres]): not shown as a row. */
    val needsExtra: Boolean,
    /**
     * What the list can be narrowed to (its "genre" extra's options): genres, or whatever the
     * add-on calls so: Cinemeta's "New" lists are picked by year here.
     */
    val genres: List<String> = emptyList(),
    /** One of [genres] has to be picked (Cinemeta's "New" needs its year): the first is shown as the row. */
    val genreRequired: Boolean = false,
    /** It has more pages (the "skip" extra). */
    val paged: Boolean = false,
)

data class AddonResource(val name: String, val types: List<String>?, val idPrefixes: List<String>?)

data class Addon(
    /** The add-on's base link (no trailing "/manifest.json"). */
    val url: String,
    val id: String,
    val name: String,
    val description: String,
    val logo: String,
    val types: List<String>,
    val catalogs: List<AddonCatalog>,
    val resources: List<AddonResource>,
    val idPrefixes: List<String>?,
    /** The add-on has to be set up on its own web page first (its link then carries the settings). */
    val configurationRequired: Boolean,
) {
    /** It answers [resource] for this type and id (by its declared types and id prefixes). */
    fun supports(resource: String, type: String, id: String): Boolean {
        val r = resources.firstOrNull { it.name == resource } ?: return false
        val types = r.types ?: this.types
        if (types.isNotEmpty() && type !in types) return false
        val prefixes = r.idPrefixes ?: idPrefixes
        return prefixes.isNullOrEmpty() || prefixes.any { id.startsWith(it) }
    }
}

/** A film or series in an add-on's list (kept as it is in My list, see Settings.addonSaved). */
@kotlinx.serialization.Serializable
data class AddonItem(
    val addonUrl: String,
    val id: String,
    val type: String,
    val name: String,
    val poster: String = "",
    val year: String = "",
    val rating: String = "",
    /** What the list itself says about it (10.8), for the large title over the rows: its wide picture, its name as a picture, its story, its genres. */
    val background: String = "",
    val logo: String = "",
    val about: String = "",
    val genres: List<String> = emptyList(),
) {
    /** As it is kept in My list: without the words, which are read again on its page. */
    fun kept() = copy(about = "", genres = emptyList())
}

/**
 * A film or series of an add-on that was started (8.23): the portal's "Continue watching". One per
 * title, the film or episode watched last. Its link isn't kept (add-ons' links change): carrying
 * on means picking a link again, and the player then starts where it was left.
 */
@kotlinx.serialization.Serializable
data class AddonWatch(
    val type: String,
    /** The title (a series, not its episode). */
    val id: String,
    val name: String,
    val poster: String = "",
    /** What was played: the film's id, or the episode's ("tt…:1:2"). */
    val videoId: String,
    /** The episode ("S1 E2 · Its name"); empty for a film. */
    val label: String = "",
    val pos: Long = 0,
    val dur: Long = 0,
    val at: Long = 0,
    /** The episode was watched to its end (the series stays in the row, to pick the next one). */
    val done: Boolean = false,
) {
    /** The season of the episode ("tt…:1:2" → 1), to open the series on it. */
    val season: Int? get() = if (type == "series") videoId.split(':').let { it.getOrNull(it.size - 2)?.toIntOrNull() } else null
}

data class AddonVideo(
    /** What to ask streams for (usually "tt…:season:episode"). */
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val released: String,
    val overview: String,
    /** A picture of the episode (10.8). */
    val thumbnail: String = "",
)

data class AddonMeta(
    val id: String,
    val type: String,
    val name: String,
    val poster: String,
    val background: String,
    val description: String,
    val year: String,
    val runtime: String,
    val genres: List<String>,
    val rating: String,
    val videos: List<AddonVideo>,
    /** Its actors' names (8.29: each opens the actor's page) and directors. */
    val cast: List<String> = emptyList(),
    val director: List<String> = emptyList(),
    /** Its name as a picture (10.8). */
    val logo: String = "",
)

/** A link the player can open, from one add-on. */
data class AddonStream(
    val addonName: String,
    val url: String,
    /** The add-on's short name for it (often the quality: "1080p"). */
    val name: String,
    /** More about it: file name, size, source (several lines). */
    val description: String,
    val userAgent: String,
    val referrer: String,
    /** A torrent link (8.16): [url] is empty until it has been got ready to play (see Torrents). */
    val torrent: TorrentSource? = null,
    /** Subtitles that come with this link itself. */
    val subs: List<AddonSub> = emptyList(),
)

/** A subtitle file an add-on offers for a film or episode (8.24). [lang] as the add-on writes it ("ara", "en", "Arabic"). */
data class AddonSub(val addonName: String, val lang: String, val url: String)

data class AddonStreams(
    val playable: List<AddonStream>,
    /** How many torrent links there are (shown only where torrents play, see [torrentLinks]). */
    val torrents: Int,
    /** Other links left out (YouTube, "open in a browser"). */
    val others: Int,
    /** Add-ons that didn't answer. */
    val failed: List<String>,
    /** The torrent links themselves: played by the GitHub version (8.16), counted and left out elsewhere. */
    val torrentLinks: List<AddonStream> = emptyList(),
)

object Addons {
    /** GitHub version only: never on Google Play (its rules on apps that can reach pirated films). */
    val enabled: Boolean get() = BuildConfig.ADDONS || enabledForTest

    /** Screenshot tests (which run the Play version). */
    @Volatile
    internal var enabledForTest = false

    /**
     * Cinemeta, Stremio's own lists of films and series (posters and descriptions, no links): offered
     * in one tap when the add-ons added only find links. Never added by itself.
     */
    const val STANDARD_LISTS = "https://v3-cinemeta.strem.io"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * A link as people paste it → the add-on's base link, or null when it isn't one.
     * "stremio://host/path/manifest.json" → "https://host/path"; a trailing "/manifest.json" or "/"
     * goes; plain "host/path" gets https.
     */
    fun normalize(link: String): String? {
        var s = link.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        s = when {
            s.startsWith("stremio://", ignoreCase = true) -> "https://" + s.substring("stremio://".length)
            s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true) -> s
            s.contains("://") -> return null
            else -> "https://$s"
        }
        s = s.substringBefore('#')
        if (s.endsWith("/manifest.json", ignoreCase = true)) s = s.dropLast("/manifest.json".length)
        s = s.trimEnd('/')
        val host = s.substringAfter("://").substringBefore('/')
        if (host.isEmpty() || !host.contains('.') && !host.startsWith("localhost") && !host.contains(':')) return null
        return s
    }

    fun manifestUrl(base: String) = "$base/manifest.json"

    // ---------- Continue watching (Settings.addonWatch, newest first) ----------

    private const val MAX_WATCH = 40

    /** Something starts playing: its title goes first (where it was left is kept if it is the same film or episode). */
    fun noteStart(list: List<AddonWatch>, e: AddonWatch, now: Long): List<AddonWatch> {
        val before = list.firstOrNull { it.type == e.type && it.id == e.id }
        val same = before?.takeIf { it.videoId == e.videoId && !it.done }
        val entry = e.copy(pos = same?.pos ?: 0, dur = same?.dur ?: 0, at = now, done = false)
        return (listOf(entry) + list.filterNot { it.type == e.type && it.id == e.id }).take(MAX_WATCH)
    }

    /**
     * The player says how far it is. Watched to the end: a film leaves the row, a series stays
     * (its next episode is picked on its page). Closed in the first half minute without having
     * been watched before: it was only looked at, and leaves too.
     */
    fun noteProgress(list: List<AddonWatch>, videoId: String, pos: Long, dur: Long, finished: Boolean, now: Long): List<AddonWatch> {
        val e = list.firstOrNull { it.videoId == videoId } ?: return list
        val next = when {
            finished -> if (e.type == "series") e.copy(pos = 0, dur = dur, at = now, done = true) else null
            pos < 30_000 -> if (e.pos == 0L && !e.done) null else return list
            else -> e.copy(pos = pos, dur = dur, at = now, done = false)
        }
        val rest = list.filterNot { it.videoId == videoId }
        return if (next == null) rest else listOf(next) + rest
    }

    /** What an add-on does inside Stremio (10.8). */
    enum class Job(val label: String) {
        /** Rows of films and series. */
        LISTS("Lists"),

        /** Links to play on a film's page. */
        SOURCES("Sources"),

        /** Subtitles for the player. */
        SUBTITLES("Subtitles"),

        /** Descriptions, cast and episodes. */
        DETAILS("Details"),
    }

    fun jobs(a: Addon): List<Job> = buildList {
        fun has(name: String) = a.resources.any { it.name == name }
        // (A list nobody can open or search isn't one: OpenSubtitles says "catalogs": [].)
        if (a.catalogs.any { !it.needsExtra || it.searchable }) add(Job.LISTS)
        if (has("stream")) add(Job.SOURCES)
        if (has("subtitles")) add(Job.SUBTITLES)
        if (has("meta")) add(Job.DETAILS)
    }

    /** Which add-ons find links (Torrentio and the like), and which only bring lists and details (Cinemeta). */
    fun hasLinks(a: Addon): Boolean = a.resources.any { it.name == "stream" }

    /**
     * "catalog/movie/top.json", or with a pick, a search or a later page:
     * "catalog/movie/top/genre=Action&skip=100.json", "catalog/movie/top/search=the%20matrix.json".
     */
    fun catalogPath(c: AddonCatalog, search: String? = null, skip: Int = 0, genre: String? = null): String {
        val extras = buildList {
            if (!genre.isNullOrBlank()) add("genre=" + enc(genre))
            if (!search.isNullOrBlank()) add("search=" + enc(search.trim()))
            if (skip > 0) add("skip=$skip")
        }
        val tail = if (extras.isEmpty()) "" else "/" + extras.joinToString("&")
        return "catalog/${enc(c.type)}/${enc(c.id)}$tail.json"
    }

    fun metaPath(type: String, id: String) = "meta/${enc(type)}/${enc(id)}.json"

    fun streamPath(type: String, id: String) = "stream/${enc(type)}/${enc(id)}.json"

    // (":" stays: legal in a path, and how ids such as "tt…:1:2" are asked for.)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", ":")

    // ---------- reading what add-ons answer (leniently: add-ons differ) ----------

    fun parseManifest(base: String, text: String): Addon {
        val o = json.parseToJsonElement(text) as? JsonObject ?: throw IOException("Not an add-on (no manifest)")
        val id = o.str("id")
        val name = o.str("name")
        if (id.isEmpty() && name.isEmpty()) throw IOException("Not an add-on (no name)")
        val resources = (o["resources"] as? JsonArray).orEmpty().mapNotNull { r ->
            when (r) {
                is JsonPrimitive -> r.contentOrNull?.let { AddonResource(it, null, null) }
                is JsonObject -> r.str("name").takeIf { it.isNotEmpty() }?.let {
                    AddonResource(it, r.strings("types"), r.strings("idPrefixes"))
                }
                else -> null
            }
        }
        val catalogs = (o["catalogs"] as? JsonArray).orEmpty().mapNotNull { c ->
            (c as? JsonObject)?.let { cat ->
                val extras = (cat["extra"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val required = extras.filter { it.bool("isRequired") }.map { it.str("name") } +
                    cat.strings("extraRequired").orEmpty()
                val supported = extras.map { it.str("name") } + cat.strings("extraSupported").orEmpty()
                // The picks: the "genre" extra's options, or the older "genres" list beside it.
                val genres = (extras.firstOrNull { it.str("name") == "genre" }?.strings("options")?.takeIf { it.isNotEmpty() }
                    ?: cat.strings("genres").orEmpty()).filter { it.isNotBlank() }.distinct()
                val genreRequired = "genre" in required
                AddonCatalog(
                    type = cat.str("type"),
                    id = cat.str("id"),
                    name = cat.str("name").ifEmpty { cat.str("id") },
                    searchable = "search" in supported || "search" in required,
                    // A list that needs a pick is shown with its first one; one that needs a search
                    // (or anything else) only answers when asked.
                    needsExtra = required.any { it != "genre" } || (genreRequired && genres.isEmpty()),
                    genres = genres,
                    genreRequired = genreRequired,
                    paged = "skip" in supported,
                ).takeIf { it.type.isNotEmpty() && it.id.isNotEmpty() }
            }
            // (11.3) Listed twice, a list was two rows of the same name to the page, which closed the app.
        }.distinctBy { it.type + "|" + it.id }
        val hints = o["behaviorHints"] as? JsonObject
        return Addon(
            url = base,
            id = id.ifEmpty { base },
            name = name.ifEmpty { id },
            description = o.str("description"),
            logo = o.str("logo"),
            types = o.strings("types").orEmpty(),
            catalogs = catalogs,
            resources = resources,
            idPrefixes = o.strings("idPrefixes"),
            configurationRequired = hints?.bool("configurationRequired") == true,
        )
    }

    /** [type]: the list's own kind, for titles that don't say theirs. */
    fun parseCatalog(addonUrl: String, text: String, type: String = ""): List<AddonItem> {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
        return (o["metas"] as? JsonArray).orEmpty().mapNotNull { m ->
            (m as? JsonObject)?.let {
                AddonItem(
                    addonUrl = addonUrl,
                    id = it.str("id"),
                    type = it.str("type").ifEmpty { type },
                    name = it.str("name"),
                    poster = it.str("poster"),
                    year = it.str("releaseInfo").ifEmpty { it.str("year") },
                    rating = it.str("imdbRating"),
                    background = it.str("background"),
                    logo = it.str("logo"),
                    about = it.str("description").trim().take(400),
                    genres = (it.strings("genres") ?: it.strings("genre").orEmpty()).filter { g -> g.isNotBlank() }.take(3),
                ).takeIf { item -> item.id.isNotEmpty() && item.name.isNotEmpty() }
            }
        }.distinctBy { it.id }
    }

    fun parseMeta(text: String): AddonMeta? {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return null
        val m = o["meta"] as? JsonObject ?: return null
        val videos = (m["videos"] as? JsonArray).orEmpty().mapNotNull { v ->
            (v as? JsonObject)?.let {
                AddonVideo(
                    id = it.str("id"),
                    title = it.str("title").ifEmpty { it.str("name") },
                    season = it.int("season"),
                    episode = it.int("episode").takeIf { e -> e > 0 } ?: it.int("number"),
                    released = it.str("released").take(10),
                    overview = it.str("overview").ifEmpty { it.str("description") },
                    thumbnail = it.str("thumbnail"),
                ).takeIf { video -> video.id.isNotEmpty() }
            }
            // (11.3) The same for an episode listed twice.
        }.distinctBy { it.id }.sortedWith(compareBy({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.episode }))
        return AddonMeta(
            id = m.str("id"),
            type = m.str("type"),
            name = m.str("name"),
            poster = m.str("poster"),
            background = m.str("background"),
            description = m.str("description"),
            year = m.str("releaseInfo").ifEmpty { m.str("year") },
            runtime = m.str("runtime"),
            genres = m.strings("genres") ?: m.strings("genre").orEmpty(),
            rating = m.str("imdbRating"),
            videos = videos,
            cast = people(m, "cast", "Cast"),
            director = people(m, "director", "Directors"),
            logo = m.str("logo"),
        )
    }

    fun parseStreams(addonName: String, text: String): AddonStreams {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return AddonStreams(emptyList(), 0, 0, emptyList())
        var others = 0
        val playable = ArrayList<AddonStream>()
        val torrentLinks = ArrayList<AddonStream>()
        for (e in (o["streams"] as? JsonArray).orEmpty()) {
            val s = e as? JsonObject ?: continue
            val url = s.str("url")
            when {
                s.str("infoHash").isNotEmpty() || url.startsWith("magnet:", ignoreCase = true) -> {
                    val fileIdx = (s["fileIdx"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                    val fileName = (s["behaviorHints"] as? JsonObject)?.str("filename").orEmpty()
                    val source = TorrentSource.cleanHash(s.str("infoHash"))?.let { hash ->
                        TorrentSource(
                            hash,
                            fileIdx,
                            TorrentSource.trackersFrom(s.strings("sources").orEmpty()),
                            fileName,
                        )
                    } ?: TorrentSource.fromMagnet(url, fileIdx, fileName)
                    if (source == null) {
                        others++
                    } else {
                        torrentLinks += AddonStream(
                            addonName = addonName,
                            url = "",
                            name = s.str("name"),
                            description = s.str("description").ifEmpty { s.str("title") },
                            userAgent = "",
                            referrer = "",
                            torrent = source,
                            subs = subsIn(addonName, s),
                        )
                    }
                }
                url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> {
                    val headers = ((s["behaviorHints"] as? JsonObject)?.get("proxyHeaders") as? JsonObject)
                        ?.get("request") as? JsonObject
                    playable += AddonStream(
                        addonName = addonName,
                        url = url,
                        name = s.str("name"),
                        description = s.str("description").ifEmpty { s.str("title") },
                        userAgent = headers?.headerValue("User-Agent").orEmpty(),
                        referrer = (headers?.headerValue("Referer") ?: headers?.headerValue("Referrer")).orEmpty(),
                        subs = subsIn(addonName, s),
                    )
                }
                else -> others++
            }
        }
        return AddonStreams(playable, torrentLinks.size, others, emptyList(), torrentLinks)
    }

    /** Several add-ons' answers as one list, each link once. */
    fun together(answers: List<AddonStreams>) = AddonStreams(
        playable = answers.flatMap { it.playable }.distinctBy { it.url },
        torrents = answers.sumOf { it.torrents },
        others = answers.sumOf { it.others },
        failed = answers.flatMap { it.failed },
        torrentLinks = answers.flatMap { it.torrentLinks }.distinctBy { Torrents.keyOf(it.torrent!!) },
    )

    // ---------- subtitles (8.24) ----------

    fun subtitlesPath(type: String, id: String) = "subtitles/${enc(type)}/${enc(id)}.json"

    /** {"subtitles":[{"id":…,"url":"https://…","lang":"ara"}]}: the ones with a link. */
    fun parseSubtitles(addonName: String, text: String): List<AddonSub> {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
        return subsIn(addonName, o)
    }

    private fun subsIn(addonName: String, o: JsonObject): List<AddonSub> =
        (o["subtitles"] as? JsonArray).orEmpty().mapNotNull { e ->
            val s = e as? JsonObject ?: return@mapNotNull null
            val url = s.str("url")
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return@mapNotNull null
            AddonSub(addonName, s.str("lang").ifEmpty { s.str("language") }, url)
        }

    // (Codes add-ons use that Java names differently.)
    private val OTHER_CODES = mapOf(
        "fre" to "fra", "ger" to "deu", "chi" to "zho", "dut" to "nld", "gre" to "ell", "cze" to "ces", "rum" to "ron",
        "per" to "fas", "slo" to "slk", "alb" to "sqi", "arm" to "hye", "baq" to "eus", "bur" to "mya", "geo" to "kat",
        "ice" to "isl", "mac" to "mkd", "may" to "msa", "wel" to "cym", "pob" to "por", "pb" to "pt", "ze" to "zh",
    )

    /** (11.3) Android's languages, read once: "ara" → "ar", "arabic" → "ar" (each look-up went through all of them). */
    private val CODES: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        for (two in java.util.Locale.getISOLanguages()) {
            val l = java.util.Locale(two)
            runCatching { l.isO3Language }.getOrNull()?.let { if (it.length == 3 && it !in out) out[it] = two }
            val name = l.getDisplayLanguage(java.util.Locale.ENGLISH).lowercase(java.util.Locale.ROOT)
            if (name.length > 3 && name !in out) out[name] = two
        }
        out
    }

    /** "ara", "ar", "Arabic" → "ar" (two letters where there are two); what isn't known stays as written, lower case. */
    fun langCode(lang: String): String {
        val l = lang.trim().lowercase(java.util.Locale.ROOT)
        if (l.isEmpty()) return ""
        val code = OTHER_CODES[l] ?: l
        if (code.length == 2) return code
        // Three letters, or a name: "Arabic", "Brazilian Portuguese".
        return CODES[code] ?: code
    }

    /** "ara" → "Arabic"; what isn't known as it is written. */
    fun langName(lang: String): String {
        val code = langCode(lang)
        if (code.isEmpty()) return "Unknown"
        val name = java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH)
        return if (name.isBlank() || name.equals(code, ignoreCase = true)) lang.trim() else name
    }

    /** The subtitles in your language first ([want]: "ar"), then English, then the rest by language. */
    fun sortSubs(subs: List<AddonSub>, want: String): List<AddonSub> {
        val w = langCode(want)
        // (11.3) Each language worked out once: a popular film has hundreds of files, and they are sorted as its page is drawn.
        val places = subs.mapTo(HashSet()) { it.lang }.associateWith { lang ->
            val c = langCode(lang)
            (if (c == w) 0 else if (c == "en") 1 else 2) to langName(lang)
        }
        return subs.sortedWith(compareBy<AddonSub> { places.getValue(it.lang).first }.thenBy { places.getValue(it.lang).second })
    }

    /** The languages on offer, each once, as [sortSubs] orders them: its code → the file to take first. */
    fun subLanguages(subs: List<AddonSub>, want: String): List<Pair<String, AddonSub>> =
        sortSubs(subs, want).distinctBy { it.lang }.map { langCode(it.lang) to it }.filter { it.first.isNotEmpty() }.distinctBy { it.first }

    /**
     * A subtitle file as text. Most are UTF-8 (or say what they are with a mark at the start);
     * the rest are old Windows files in the writing of their language: read as that, so Arabic
     * (or Russian, Greek, Turkish, Hebrew…) doesn't come out as rows of odd letters.
     */
    fun subtitleText(bytes: ByteArray, lang: String): String {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        if (starts(0xEF, 0xBB, 0xBF)) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (starts(0xFF, 0xFE) || starts(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16).removePrefix("\uFEFF")
        val utf8 = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            null
        }
        if (utf8 != null) return utf8
        val page = when (langCode(lang)) {
            "ar", "fa", "ur" -> "windows-1256"
            "ru", "uk", "bg", "sr", "mk", "be" -> "windows-1251"
            "el" -> "windows-1253"
            "tr" -> "windows-1254"
            "he" -> "windows-1255"
            "pl", "cs", "sk", "hu", "ro", "hr", "sl" -> "windows-1250"
            "lt", "lv", "et" -> "windows-1257"
            "vi" -> "windows-1258"
            "th" -> "windows-874"
            else -> "windows-1252"
        }
        val set = try {
            java.nio.charset.Charset.forName(page)
        } catch (e: Exception) {
            Charsets.ISO_8859_1
        }
        return String(bytes, set)
    }

    // ---------- one-tap Play (8.24) ----------

    /** "2160p", "1080p", "720p", "480p" from what the add-on wrote about a link; "" when it doesn't say. */
    fun quality(s: AddonStream): String {
        val text = (s.name + " " + s.description).lowercase(java.util.Locale.ROOT)
        return when {
            Regex("\\b(2160p|4k|uhd)\\b").containsMatchIn(text) -> "2160p"
            Regex("\\b(1080p|fhd)\\b").containsMatchIn(text) -> "1080p"
            Regex("\\b720p\\b").containsMatchIn(text) -> "720p"
            Regex("\\b(480p|sd)\\b").containsMatchIn(text) -> "480p"
            else -> ""
        }
    }

    /** What kind of link it is, kept when you pick one (Settings.addonPick): "Torrentio|1080p|t". */
    fun linkKind(s: AddonStream): String = listOf(s.addonName, quality(s), if (s.torrent != null) "t" else "h").joinToString("|")

    /**
     * The link one tap plays: the one most like the kind picked last (the same quality counts most,
     * then the same add-on, then torrent or not), the earliest of those (add-ons put their best
     * first). Nothing picked before: the first link.
     */
    fun pickLink(links: List<AddonStream>, last: String): AddonStream? {
        if (links.isEmpty()) return null
        val want = last.split('|')
        if (want.size != 3) return links.first()
        return links.maxByOrNull { s ->
            (if (quality(s) == want[1]) 4 else 0) + (if (s.addonName == want[0]) 2 else 0) + (if ((s.torrent != null) == (want[2] == "t")) 1 else 0)
        }
    }

    private fun JsonObject.str(key: String): String = when (val v = this[key]) {
        is JsonPrimitive -> v.contentOrNull.orEmpty()
        else -> ""
    }

    private fun JsonObject.int(key: String): Int = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0

    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.contentOrNull == "true"

    /**
     * People of a title's page: the add-on's list ([key], "cast"), else its links of that
     * [category] (Cinemeta's newer pages: {"name":…, "category":"Cast", "url":"stremio:///search…"}).
     */
    private fun people(m: JsonObject, key: String, category: String): List<String> {
        val listed = m.strings(key).orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
        if (listed.isNotEmpty()) return listed.distinct().take(15)
        return (m["links"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if (o.str("category").equals(category, ignoreCase = true)) o.str("name").trim().ifEmpty { null } else null
        }.distinct().take(15)
    }

    private fun JsonObject.strings(key: String): List<String>? = when (val v = this[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> v.contentOrNull?.let { listOf(it) }
        else -> null
    }

    private fun JsonObject.headerValue(name: String): String? =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.let { (it as? JsonPrimitive)?.contentOrNull }

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}

/** Asks add-ons over the network (each answer is small JSON). */
class AddonClient(private val http: OkHttpClient) {
    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("Empty answer")
            // An add-on's answer is small; a huge one isn't an add-on.
            if (body.contentLength() > MAX_BYTES) throw IOException("Answer too big")
            body.string().also { if (it.length > MAX_BYTES) throw IOException("Answer too big") }
        }
    }

    suspend fun manifest(base: String): Addon = Addons.parseManifest(base, get(Addons.manifestUrl(base)))

    suspend fun catalog(a: Addon, c: AddonCatalog, search: String? = null, skip: Int = 0, genre: String? = null): List<AddonItem> =
        Addons.parseCatalog(a.url, get("${a.url}/${Addons.catalogPath(c, search, skip, genre)}"), c.type)

    /** The details, from the add-on the item came from if it can, else the first one that can. */
    suspend fun meta(addons: List<Addon>, item: AddonItem): AddonMeta? {
        val order = addons.sortedByDescending { it.url == item.addonUrl }.filter { it.supports("meta", item.type, item.id) }
        for (a in order) {
            val meta = try {
                Addons.parseMeta(get("${a.url}/${Addons.metaPath(item.type, item.id)}"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e // (11.3: another title was opened meanwhile; its page was emptied by this one's end)
            } catch (e: Exception) {
                null
            }
            if (meta != null && meta.name.isNotEmpty()) return meta
        }
        return null
    }

    /**
     * Links from every add-on that has them for this film or episode, asked at the same time. [onPart] gets what
     * is here so far each time one answers (10.8): with every add-on in one place, a slow one no longer holds back
     * the rest. The order stays the add-ons' own.
     */
    suspend fun streams(addons: List<Addon>, type: String, id: String, onPart: (AddonStreams) -> Unit = {}): AddonStreams = coroutineScope {
        val asked = addons.filter { it.supports("stream", type, id) }
        val answers = arrayOfNulls<AddonStreams>(asked.size)
        val lock = Any()
        asked.mapIndexed { i, a ->
            async {
                val got = try {
                    Addons.parseStreams(a.name, get("${a.url}/${Addons.streamPath(type, id)}"))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AddonStreams(emptyList(), 0, 0, listOf(a.name))
                }
                val (all, last) = synchronized(lock) {
                    answers[i] = got
                    Addons.together(answers.filterNotNull()) to answers.all { it != null }
                }
                if (!last) onPart(all)
            }
        }.awaitAll()
        Addons.together(answers.filterNotNull())
    }

    /** The subtitles the add-ons have for a film or episode (the ones that don't answer are left out). */
    suspend fun subtitles(addons: List<Addon>, type: String, id: String): List<AddonSub> = coroutineScope {
        addons.filter { it.supports("subtitles", type, id) }.map { a ->
            async {
                try {
                    Addons.parseSubtitles(a.name, get("${a.url}/${Addons.subtitlesPath(type, id)}"))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }.awaitAll().flatten().distinctBy { it.url }
    }

    companion object {
        private const val MAX_BYTES = 8_000_000L
    }
}
