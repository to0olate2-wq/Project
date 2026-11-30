package app.falak.player.data

/**
 * Which list the player is stepping through (8.65; the owner: a channel opened from Favorites,
 * Recently watched or its group must go on in THAT list, and the TV's channel list in the player
 * must open there too).
 *
 * The player only gets the list itself (every place that plays something hands over its row),
 * so its name is found from its channels: the same channels as Favorites, one of your lists,
 * Recently watched or a group. A list with a few channels left out (channels that don't work are
 * hidden, locked ones…) still counts; a short list taken from a big group (a match's channels, a
 * search) doesn't, and is "Now playing".
 */
object PlayFrom {
    const val FAVORITES = "★ Favorites"
    const val RECENT = "Recently watched"
    const val NOW = "Now playing"

    /** Channels in Home's "Recently watched" row. */
    const val RECENT_ROW = 20

    private const val PREFS = "play_from"

    /** Keeps where [channelId] of playlist [playlistId] was played from (null: its group). This device's. */
    fun keep(context: android.content.Context, playlistId: String, channelId: String, name: String?) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putString(playlistId, if (name == null) "" else "$channelId\n$name").apply()
    }

    /** The name kept by [keep] when [channelId] was the one played, else null. */
    fun kept(context: android.content.Context, playlistId: String, channelId: String): String? {
        val v = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(playlistId, null) ?: return null
        val cut = v.indexOf('\n')
        return if (cut > 0 && v.substring(0, cut) == channelId) v.substring(cut + 1) else null
    }

    /** Name of one of your own lists, as the player's channel list shows it. */
    fun listName(name: String): String = "★ $name"

    /**
     * The name of [queue] among [candidates] (name → channels, in the order to prefer when two fit
     * equally), or null when none is it.
     */
    fun name(queue: List<Channel>, candidates: Map<String, List<Channel>>): String? {
        if (queue.isEmpty()) return null
        val ids = queue.map { it.id }
        // The very same list first.
        for ((name, list) in candidates) {
            if (list.size == ids.size && list.indices.all { list[it].id == ids[it] }) return name
        }
        // Then the one holding all of it with the fewest left out (at most a tenth of it, or 2).
        val want = ids.toHashSet()
        var best: String? = null
        var bestExtra = Int.MAX_VALUE
        for ((name, list) in candidates) {
            if (list.size < want.size) continue
            val extra = list.size - want.size
            if (extra >= bestExtra || extra > maxOf(2, list.size / 10)) continue
            val have = HashSet<String>(list.size * 2)
            list.forEach { have.add(it.id) }
            if (have.containsAll(want)) {
                best = name
                bestExtra = extra
            }
        }
        return best
    }

    /**
     * The lists a channel of [kind] can be played from, by the names the player shows: Favorites,
     * your own lists, Recently watched, then every group not left out.
     */
    fun candidates(
        kind: Kind,
        byId: Map<String, Channel>,
        groups: Map<String, List<Channel>>,
        favorites: List<String>,
        favLists: List<FavList>,
        recents: List<String>,
        excluded: Set<String>,
    ): LinkedHashMap<String, List<Channel>> {
        val out = LinkedHashMap<String, List<Channel>>()
        fun pick(ids: List<String>) = ids.mapNotNull { byId[it] }.filter { it.kind == kind && it.group !in excluded }
        pick(favorites).takeIf { it.isNotEmpty() }?.let { out[FAVORITES] = it }
        for (l in favLists) pick(l.ids).takeIf { it.isNotEmpty() }?.let { out[listName(l.name)] = it }
        // (As many as Home's "Recently watched" row shows.)
        pick(recents).take(RECENT_ROW).takeIf { it.isNotEmpty() }?.let { out[RECENT] = it }
        for ((g, list) in groups) if (g !in excluded && g !in out) out[g] = list
        return out
    }
}
