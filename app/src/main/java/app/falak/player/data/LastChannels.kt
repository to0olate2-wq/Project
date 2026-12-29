package app.falak.player.data

/**
 * (11.8, the owner asked for it, as TiviMate has) The channels watched last, for the row at the foot of a TV's
 * picture ([app.falak.player.ui.LastChannelsRow]). No Android in it: LastChannelsTest.
 */
object LastChannels {
    /** At most this many cards. */
    const val MOST = 10

    /** A channel reached with the channel keys counts as watched after this long (passed over, it doesn't). */
    const val WATCHED_MS = 10_000L

    /**
     * The live channels of [recents] (newest first), without the one on now and without what is hidden, locked or not
     * for Kids ([excluded]). A grown-up group's channel isn't shown to whoever holds the remote, unless one is on now.
     */
    fun pick(recents: List<String>, byId: Map<String, Channel>, on: Channel?, excluded: Set<String>, most: Int = MOST): List<Channel> {
        val grownUp = on != null && ADULT_GROUP.containsMatchIn(on.group)
        val out = ArrayList<Channel>(most)
        for (id in recents) {
            if (out.size >= most) break
            if (id == on?.id) continue
            val ch = byId[id] ?: continue
            if (ch.kind != Kind.LIVE || ch.group in excluded) continue
            if (!grownUp && ADULT_GROUP.containsMatchIn(ch.group)) continue
            out += ch
        }
        return out
    }

    /**
     * The list ▲ ▼ go on in once [ch] is picked, and its place there: the list playing now when it holds it, else the
     * one before it, else its own group.
     */
    fun listFor(ch: Channel, now: List<Channel>, before: List<Channel>?, group: List<Channel>?): Pair<List<Channel>, Int> {
        for (l in listOf(now, before, group)) {
            val at = l?.indexOfFirst { it.id == ch.id } ?: -1
            if (l != null && at >= 0) return l to at
        }
        return listOf(ch) to 0
    }
}
