package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** (8.67) The quicker ways of opening a big playlist give exactly what the old ones gave. */
class OpeningSpeedTest {
    /** ensureUniqueIds as it was until 8.66 (each copy of an id searched from _2 again). */
    private fun oldUniqueIds(list: List<Channel>): List<Channel> {
        val seen = HashSet<String>()
        val out = ArrayList<Channel>()
        for (ch in list) {
            if (seen.add(ch.id)) {
                out += ch
                continue
            }
            var n = 2
            while (!seen.add("${ch.id}_$n")) n++
            out += ch.copy(id = "${ch.id}_$n")
        }
        return out
    }

    private fun ch(id: String, added: Long = 0, kind: Kind = Kind.MOVIE, seriesId: String = "") =
        Channel(id = id, name = "n$id", group = "g", url = if (seriesId.isEmpty()) "u$id" else "", kind = kind, seriesId = seriesId, added = added)

    @Test
    fun uniqueIdsAreTheSameAsBefore() {
        val r = Random(7)
        repeat(200) {
            // Few ids, many copies, and ids that look like the ones made for copies ("5_2").
            val list = List(r.nextInt(0, 300)) {
                val base = r.nextInt(0, 12).toString()
                ch(if (r.nextInt(5) == 0) "${base}_${r.nextInt(2, 6)}" else base)
            }
            assertEquals(oldUniqueIds(list).map { it.id }, ensureUniqueIds(list).map { it.id })
        }
    }

    @Test
    fun manyCopiesOfOneIdAreQuick() {
        val list = List(40_000) { ch("same") }
        val t0 = System.nanoTime()
        val ids = ensureUniqueIds(list).map { it.id }
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(40_000, ids.toSet().size)
        assertEquals("same_40000", ids.last())
        assertTrue("took $ms ms", ms < 5_000)
    }

    @Test
    fun newestAreTheSameAsSorting() {
        val r = Random(11)
        repeat(300) {
            val list = List(r.nextInt(0, 400)) { i ->
                // Few dates, so many share one: the order among them must stay the playlist's.
                val series = r.nextInt(4) == 0
                ch("$i", added = if (r.nextInt(6) == 0) 0 else r.nextLong(1, 20), kind = if (series) Kind.SERIES else Kind.MOVIE,
                    seriesId = if (series && r.nextBoolean()) "s$i" else "")
            }
            val n = r.nextInt(1, 50)
            assertEquals(
                list.filter { it.added > 0 }.sortedByDescending { it.added }.take(n).map { it.id },
                LibraryIndex.newest(list, n) { true }.map { it.id },
            )
            assertEquals(
                list.filter { it.isSeriesFolder && it.added > 0 }.sortedByDescending { it.added }.take(n).map { it.id },
                LibraryIndex.newest(list, n) { it.isSeriesFolder }.map { it.id },
            )
        }
    }
}
