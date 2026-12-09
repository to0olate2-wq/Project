package app.falak.player.data

import android.content.Context

/**
 * (8.93) What each playlist held the last time it was open, and whether its last update failed: for the
 * Playlists page in Settings (counts of a playlist that isn't open aren't known otherwise). This device's,
 * SharedPreferences "playlist_notes", one line per playlist id: "channels|films|series|failedAt".
 */
object PlaylistNotes {
    data class Note(val channels: Int, val films: Int, val series: Int, val failedAt: Long = 0)

    fun encode(n: Note): String = "${n.channels}|${n.films}|${n.series}|${n.failedAt}"

    fun decode(s: String?): Note? {
        val p = s?.split('|') ?: return null
        if (p.size < 4) return null
        return runCatching { Note(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toLong()) }.getOrNull()
    }

    /** "12,480 channels · 61,300 films · 9,800 series", leaving out what it has none of ("" = nothing known). */
    fun countsLine(n: Note?): String {
        if (n == null) return ""
        fun part(count: Int, one: String, many: String) =
            if (count <= 0) null else String.format(java.util.Locale.US, "%,d %s", count, if (count == 1) one else many)
        return listOfNotNull(
            part(n.channels, "channel", "channels"),
            part(n.films, "film", "films"),
            part(n.series, "series", "series"),
        ).joinToString(" · ")
    }

    /** "Updated 2 h ago" from when the saved copy was written ([savedAt] 0 = none yet). */
    fun updatedLine(savedAt: Long, failed: Boolean, now: Long): String {
        if (failed) return "Couldn't update"
        if (savedAt <= 0L) return "Not downloaded yet"
        val min = ((now - savedAt) / 60_000L).coerceAtLeast(0)
        return when {
            min < 2 -> "Updated just now"
            min < 60 -> "Updated $min min ago"
            min < 24 * 60 -> "Updated ${min / 60} h ago"
            min < 48 * 60 -> "Updated yesterday"
            else -> "Updated ${min / (24 * 60)} days ago"
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("playlist_notes", Context.MODE_PRIVATE)

    fun get(ctx: Context, id: String): Note? = decode(prefs(ctx).getString(id, null))

    /** The lists were made: their counts, and the last update worked. */
    fun counts(ctx: Context, id: String, channels: Int, films: Int, series: Int) {
        val n = Note(channels, films, series)
        if (get(ctx, id) != n) prefs(ctx).edit().putString(id, encode(n)).apply()
    }

    fun failed(ctx: Context, id: String) {
        val old = get(ctx, id) ?: Note(0, 0, 0)
        prefs(ctx).edit().putString(id, encode(old.copy(failedAt = System.currentTimeMillis()))).apply()
    }

    fun forget(ctx: Context, id: String) {
        prefs(ctx).edit().remove(id).apply()
    }
}
