package app.falak.player.player

import android.content.Context

/**
 * The picture sizes (0 Fit, 1 Fill, 2 Zoom) picked in the player, each kept for the channel, film or series it
 * was picked on (11.5). Whatever has none plays in the size of Settings → Watching → Picture size. Kept on this
 * device; the 1,000 most recent.
 */
class PictureSizes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("picture_sizes", Context.MODE_PRIVATE)

    val isEmpty: Boolean get() = prefs.all.isEmpty()

    fun get(key: String): Int? =
        prefs.getString(key, null)?.substringAfter(SEP, "")?.toIntOrNull()?.takeIf { it in 0..2 }

    /** [size] null: [key] has none of its own any more. */
    fun set(key: String, size: Int?, now: Long = System.currentTimeMillis()) {
        val edit = prefs.edit()
        if (size == null) edit.remove(key) else edit.putString(key, "$now$SEP$size")
        // Oldest ones out.
        val all = prefs.all
        if (size != null && all.size >= MAX) {
            all.entries
                .filter { it.key != key }
                .sortedBy { (it.value as? String)?.substringBefore(SEP)?.toLongOrNull() ?: 0L }
                .take(all.size - MAX + 50)
                .forEach { edit.remove(it.key) }
        }
        edit.apply()
    }

    fun clear() = prefs.edit().clear().apply()

    companion object {
        private const val SEP = "|"
        internal const val MAX = 1_000

        /** The channel a replay ("cu:<channel>:<start>", Catchup.asItem) is of; any other id as it is. */
        fun channelOf(id: String): String =
            if (id.startsWith("cu:")) id.removePrefix("cu:").substringBeforeLast(':') else id
    }
}
