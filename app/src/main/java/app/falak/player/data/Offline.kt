package app.falak.player.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

/** Where a download stands. */
@Serializable
enum class OfflineState { QUEUED, RUNNING, PAUSED, FAILED, DONE }

/**
 * A film or episode saved on this device to watch without internet: what it is (enough to show
 * and play it with no playlist loaded), where it comes from, and how far the download has got.
 */
@Serializable
data class OfflineItem(
    /** The channel id (a film's or an episode's). */
    val id: String,
    val playlistId: String,
    val name: String,
    val kind: Kind,
    val logo: String = "",
    /** Episodes: "S1 · E2 · Title". */
    val info: String = "",
    val seriesId: String = "",
    val group: String = "",
    val url: String,
    val userAgent: String = "",
    val referrer: String = "",
    /** The finished file (absolute path), once done. */
    val file: String = "",
    /** Whole size in bytes (0 while unknown). */
    val size: Long = 0,
    /** Bytes saved so far. */
    val done: Long = 0,
    val state: OfflineState = OfflineState.QUEUED,
    /** Why it stopped (failed), shown under it. */
    val note: String = "",
    val addedAt: Long = 0,
    /** Episodes: the series' name and poster (an episode's own name rarely says which series). */
    val show: String = "",
    val showPoster: String = "",
    /** (11.3) Episodes: the series' group (an episode's own is its season), for locked and hidden groups. */
    val showGroup: String = "",
    /** (11.3) What its files are called, without the ending; "" on downloads from before (the id alone then). */
    val fileName: String = "",
) {
    /** (11.3) Two providers can use one number for two films: a download is known by its playlist too. */
    val key: String get() = "$playlistId|$id"

    val fraction: Float get() = if (size > 0) (done.toFloat() / size).coerceIn(0f, 1f) else 0f

    /** "S1 · E3" from an episode's "S1 · E3 · 45 min" (empty for films). */
    val episodeMark: String get() = if (show.isBlank()) "" else info.split(" · ").take(2).joinToString(" · ")

    /** What to call it on its own: a film's name, or "Harbour Lights · S1 · E3". */
    val title: String get() = if (show.isBlank()) name else listOf(show, episodeMark).filter { it.isNotBlank() }.joinToString(" · ")

    /** The download in progress, before it is renamed to its finished name. */
    val partName: String get() = "$baseName.part"

    val baseName: String get() = fileName.ifEmpty { safeName(id) }

    /** The item as a playable channel (the player uses the saved file, see OfflineCenter.fileFor). */
    fun asChannel(): Channel = Channel(
        id = id, name = name, group = group, url = url, logo = logo, kind = kind,
        seriesId = seriesId, info = info, userAgent = userAgent, referrer = referrer,
    )

    companion object {
        /** A file name from an id ("m123" → "m123"; anything odd becomes "_"). */
        fun safeName(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)

        /**
         * (11.3) The download of film or episode [ch] of playlist [playlistId]: the same address (played from the
         * Downloads page over another playlist, or from the same provider added again), else its number in that playlist.
         */
        fun find(list: List<OfflineItem>, ch: Channel, playlistId: String?): OfflineItem? {
            val same = list.filter { it.id == ch.id }
            return same.firstOrNull { it.url == ch.url } ?: same.firstOrNull { it.playlistId == playlistId }
        }

        /**
         * (11.6) Where a film or episode saved from [url] is now: the same file under the login playlist [p] has today. A
         * download not finished yet kept the server, name and password it was added with, so after they were changed it
         * was refused for good, and "Try again" asked the old address again. Another kind of link stays as it is.
         */
        fun addressNow(url: String, p: Playlist): String {
            val login = when {
                p.isPortal || p.isCombined -> null
                p.type == SourceType.XTREAM -> Triple(XtreamApi.normalize(p.url), p.username, p.password)
                p.type == SourceType.M3U_URL -> XtreamApi.fromM3uLink(p.url)
                else -> null
            } ?: return url
            val parts = url.toHttpUrlOrNull()?.pathSegments ?: return url
            if (parts.size < 4) return url
            val (kind, user, pass, file) = parts.takeLast(4)
            if (kind != "movie" && kind != "series") return url
            // An M3U's films can be on another server than its link: with the same login they stay where they are.
            if (p.type != SourceType.XTREAM && user == login.second && pass == login.third) return url
            val base = login.first.toHttpUrlOrNull() ?: return url
            return base.newBuilder().addPathSegment(kind).addPathSegment(login.second).addPathSegment(login.third).addPathSegment(file)
                .build().toString()
        }

        /**
         * (11.6) The film [item] is in a list just loaded: by its number, or (an M3U's numbers come from the links, so
         * they are all new ones after its link was changed) by its name and file.
         */
        fun inList(item: OfflineItem, byId: (String) -> Channel?, films: List<Channel>): Channel? {
            byId(item.id)?.let { return it }
            if (item.kind != Kind.MOVIE) return null
            val file = item.url.substringBefore('?').substringAfterLast('/')
            if (file.isEmpty()) return null
            return films.firstOrNull { it.name == item.name && it.url.substringBefore('?').substringAfterLast('/') == file }
        }

        /**
         * (11.3) True when [item], of [group] ("" not known), mustn't show: a hidden group, one behind the PIN
         * ([unlocked]: it was given), and with [kids] every one not chosen for kids.
         */
        fun shut(item: OfflineItem, group: String, s: Settings, unlocked: Boolean, kids: Boolean): Boolean {
            val id = item.playlistId
            if (kids && group !in s.kidsGroups[id].orEmpty()) return true
            if (group.isEmpty()) return false
            if (group in s.hiddenGroups[id].orEmpty()) return true
            return s.pin.isNotEmpty() && !unlocked &&
                (group in s.lockedGroups[id].orEmpty() || (s.lockAdult && ADULT_GROUP.containsMatchIn(group)))
        }
    }
}

/** The list of downloads, kept in a small file next to the app's other data. */
object OfflineStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val serializer = ListSerializer(OfflineItem.serializer())

    fun read(file: File): List<OfflineItem> =
        SafeFile.read(file) { json.decodeFromString(serializer, it) } ?: emptyList()

    /** (Saved from the main thread too: no waiting for the disk, the `.bak` copy is the safety net.) */
    fun write(file: File, items: List<OfflineItem>) = SafeFile.write(file, json.encodeToString(serializer, items), sync = false)

    /** The finished file's extension: from the address, else the type the server gave, else mp4. */
    fun extensionFor(url: String, contentType: String): String {
        val fromUrl = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (fromUrl in VIDEO_EXTENSIONS) return fromUrl
        val type = contentType.lowercase()
        return when {
            "matroska" in type -> "mkv"
            "webm" in type -> "webm"
            "quicktime" in type -> "mov"
            "x-msvideo" in type || "avi" in type -> "avi"
            "mp2t" in type -> "ts"
            else -> "mp4"
        }
    }

    /** "bytes 100-199/1234" → 1234. */
    fun totalFromContentRange(header: String?): Long? =
        header?.substringAfterLast('/')?.trim()?.toLongOrNull()?.takeIf { it > 0 }

    /** True for answers that are a list of parts (HLS) or a page, not a video file to save. */
    fun notAFile(contentType: String): Boolean {
        val t = contentType.lowercase()
        return "mpegurl" in t || "dash+xml" in t || t.startsWith("text/") || "json" in t
    }

    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "m4v", "webm", "ts", "wmv", "flv", "mpg", "mpeg", "3gp")
}
