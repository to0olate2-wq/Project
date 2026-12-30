package app.falak.player.data

/** One box of the TV guide: a programme, or a few short ones together ([ShortShows]). */
class GuideCell(val programs: List<Program>) {
    val start: Long get() = programs.first().start
    val stop: Long get() = programs.last().stop
    val several: Boolean get() = programs.size > 1

    /** The programme the box is named after: the one on at [now], else the first. */
    fun named(now: Long): Program = programs.firstOrNull { now >= it.start && now < it.stop } ?: programs.first()
}

/**
 * (12.0, the owner: "a channel with several shows in a short time comes out as many boxes that don't show what's in them, or
 * only dots") Short programmes one after another share one box of about an hour, wide enough for a name; pressing it lists
 * them with their times. A programme long enough for its name keeps its own box, and so does a short one alone.
 */
object ShortShows {
    /** Shorter than this has no room for its name in the guide (4 dp a minute). */
    const val SHORT_MS = 20 * 60_000L

    /** About how much one box holds. */
    private const val BOX_MS = 60 * 60_000L

    /** More nothing than this between two programmes: not one after another. */
    private const val GAP_MS = 5 * 60_000L

    fun cells(programs: List<Program>): List<GuideCell> {
        if (programs.none { it.stop - it.start < SHORT_MS }) return programs.map { GuideCell(listOf(it)) }
        val out = ArrayList<GuideCell>(programs.size)
        var i = 0
        while (i < programs.size) {
            var end = i
            while (end < programs.size && programs[end].let { it.stop - it.start < SHORT_MS } &&
                (end == i || programs[end].start - programs[end - 1].stop in 0..GAP_MS)
            ) end++
            if (end - i < 2) {
                out += GuideCell(listOf(programs[i]))
                i++
                continue
            }
            boxes(programs.subList(i, end), out)
            i = end
        }
        return out
    }

    /** A run of short programmes in boxes of about an hour each, never one alone at the end. */
    private fun boxes(run: List<Program>, out: MutableList<GuideCell>) {
        val from = run.first().start
        val total = (run.last().stop - from).coerceAtLeast(1L)
        val n = ((total + BOX_MS / 2) / BOX_MS).toInt().coerceIn(1, run.size / 2)
        val parts = run.groupBy { ((it.start - from) * n / total).toInt().coerceIn(0, n - 1) }.values.map { it.toMutableList() }
        val joined = ArrayList<MutableList<Program>>()
        for (p in parts) if (p.size == 1 && joined.isNotEmpty()) joined.last() += p else joined += p
        if (joined.size > 1 && joined[0].size == 1) {
            joined[1].addAll(0, joined[0])
            joined.removeAt(0)
        }
        for (p in joined) out += GuideCell(p.toList())
    }
}
