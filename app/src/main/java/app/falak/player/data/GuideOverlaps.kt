package app.falak.player.data

/**
 * (11.7, the owner's TV: "The Invoking" and "Asmodexia" written over each other) Some guides list one channel twice
 * under the same name (two feeds of it, or a guide and its older copy), so two programmes are on at the same time: the
 * guide drew one over the other, and "now" and "next" mixed the two. After [clear] a channel has one programme at a time.
 */
object GuideOverlaps {
    /** Neighbours that run into each other by this much at most only had their times rounded: the first is cut. */
    private const val SLACK_MS = 5 * 60_000L
    private const val JOINED_MS = 60_000L

    private class Lane {
        val list = ArrayList<Program>()
        var time = 0L
        var joins = 0
    }

    /** [list] (by start) with one programme at a time; [list] itself when that is already so. */
    fun clear(list: List<Program>): List<Program> {
        var tangled = false
        for (i in 1 until list.size) if (list[i].start < list[i - 1].stop) { tangled = true; break }
        if (!tangled) return list
        val sorted = list.sortedBy { it.start }

        // Each run of programmes that follow on from each other. Two feeds in one list come apart into two.
        val lanes = ArrayList<Lane>()
        for (p in sorted) {
            val lane = lanes.filter { fits(it.list.last(), p) }
                .minWithOrNull(compareBy({ kotlin.math.abs(p.start - it.list.last().stop) }, { -it.time }))
                ?: Lane().also { lanes += it }
            if (lane.list.isNotEmpty() && kotlin.math.abs(p.start - lane.list.last().stop) <= JOINED_MS) lane.joins++
            lane.list += p
            lane.time += p.stop - p.start
        }
        // The fullest one is the channel's (the first of those about as full).
        val most = lanes.maxOf { it.time }
        val main = lanes.first { it.time >= most * 9 / 10 }
        // Nothing follows on: not two feeds, but end times that are too late. Each ends where the next one starts.
        if (main.joins * 2 < main.list.size - 1 || lanes.sumOf { it.joins } == 0) return cut(sorted)

        val out = ArrayList(main.list)
        for (lane in lanes) {
            if (lane === main) continue
            // What the others have for a time it says nothing about.
            for (p in lane.list) {
                val at = out.binarySearchBy(p.start) { it.start }
                if (at >= 0) continue
                val i = -at - 1
                if ((i == 0 || fits(out[i - 1], p)) && (i == out.size || fits(p, out[i]))) out.add(i, p)
            }
        }
        return cut(out)
    }

    /** [next] can come after [p]: it starts once [p] is over, or a few minutes before. */
    private fun fits(p: Program, next: Program): Boolean {
        val over = p.stop - next.start
        return over <= 0 || (over <= SLACK_MS && over * 2 <= minOf(p.stop - p.start, next.stop - next.start))
    }

    /** Each programme ends where the next one starts, at the latest; of two that start together the first stays. */
    private fun cut(list: List<Program>): List<Program> {
        val out = ArrayList<Program>(list.size)
        for (p in list) {
            val before = out.lastOrNull()
            if (before != null && before.start == p.start) continue
            if (before != null && before.stop > p.start) out[out.size - 1] = before.copy(stop = p.start)
            out += p
        }
        return out
    }
}
