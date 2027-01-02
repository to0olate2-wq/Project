package app.falak.player.data

/**
 * The same channel listed elsewhere in the playlist, for one that won't play: same quality first, then lower, then higher.
 *
 * (12.6, a report from a TV: "screen froze for 9 s" in here) Every live channel's name was cleaned for this on the main
 * thread, again for each copy tried: seconds of standing still at each channel that didn't work, some 20 s for 57,000
 * channels on the owner's box. Now it is asked off the main thread, once a channel, and names that can't be it are passed over at a glance.
 */
object OtherCopies {
    /** As many as are ever tried, and some whose address turns out to be one already tried. */
    private const val MOST = 12

    fun find(ch: Channel, live: List<Channel>, excluded: Set<String>, stop: () -> Boolean = { false }): List<Channel> {
        val key = sameChannelKey(ch)
        val name = key.substringAfter(':')
        val found = ArrayList<Channel>()
        for ((i, c) in live.withIndex()) {
            if (i and 0xFF == 0 && stop()) return emptyList()
            if (!mayBe(name, c.name) || c.id == ch.id || c.group in excluded || sameChannelKey(c) != key || c.url == ch.url) continue
            found += c
        }
        val rank = qualityRank(ch)
        return found.sortedBy { c ->
            val r = qualityRank(c)
            when {
                r == rank -> 0
                r < rank -> 10 + (rank - r)
                else -> 20 + (r - rank)
            }
        }.take(MOST)
    }

    /**
     * False only when [raw] can't be cleaned into [name] ([normName]): cleaning only takes letters away, so a plain name has
     * all of them in that order. One with "&" (it becomes "and") or anything but plain letters has to be cleaned to know.
     */
    internal fun mayBe(name: String, raw: String): Boolean {
        var at = 0
        for (c in raw) {
            if (c.code > 127 || c == '&') return true
            if (at < name.length && c.lowercaseChar() == name[at]) at++
        }
        return at == name.length
    }
}
