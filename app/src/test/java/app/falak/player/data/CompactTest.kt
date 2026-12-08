package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** (8.87) The compact tables answer exactly like the maps they replace. */
class CompactTest {
    private fun ch(id: String, name: String = id) = Channel(id = id, name = name, group = "g", url = "u", kind = Kind.MOVIE)

    @Test
    fun idLookupIsTheSameAsAssociateBy() {
        val rnd = java.util.Random(3)
        val list = (0 until 20_000).map { ch("id" + rnd.nextInt(15_000), "n$it") }
        val ref = list.associateBy { it.id }
        val m = ChannelById(list)
        assertEquals(ref.size, m.size)
        for ((k, v) in ref) assertSame(v, m[k])
        assertNull(m["nope"])
        assertFalse(m.containsKey("nope"))
        assertEquals(ref, m)
    }

    @Test
    fun titleKeysAreTheSameAsAHashMap() {
        val rnd = java.util.Random(5)
        val pairs = (0 until 30_000).map { "id" + rnd.nextInt(25_000) to "k" + rnd.nextInt(4_000) }
        val ref = HashMap<String, String>()
        val b = TitleKeys.Builder()
        for ((id, k) in pairs) {
            ref[id] = k
            b.add(id, k)
        }
        val keys = b.build()
        assertEquals(ref, keys)
        val groups = ref.entries.groupBy({ it.value }, { it.key })
        for ((k, ids) in groups) assertEquals(ids.toSet(), keys.copies(k).toSet())
        assertTrue(keys.copies("none").isEmpty())
        assertEquals(ref, TitleKeys.of(ref))
    }

    @Test
    fun copiesKeepThePlaylistsOrder() {
        val list = listOf(ch("1", "EN - Dune (2021)"), ch("2", "Heat (1995)"), ch("3", "Dune (2021) 4K"), ch("4", "Heat (1995)"))
        val keys = Versions.keys(list)
        val dune = keys["1"]!!
        assertEquals(listOf("1", "3"), (keys as TitleKeys).copies(dune))
        assertNull(keys["x"])
    }

    @Test
    fun theSequelCheckNeverSkipsAMark() {
        val names = listOf(
            "Rocky II", "Rocky Partii", "Toy Story 3", "Saw X", "Chapterone", "Part Two", "الجزء الأول", "Heat",
            "The Matrix", "Hawaii", "Max", "Someone", "John Wick: Chapter 4", "Dune  ", "Vol. 3",
        )
        val mark = Regex(
            "(?i)[\\s:–—-]+(?:(?:part|chapter|episode|vol(?:ume)?\\.?|الجزء|جزء)\\s*)?" +
                "(?:\\d{1,2}|[ivx]{1,5}|one|two|three|four|five|six|seven|eight|nine|ten|الأول|الثاني|الثالث|الرابع|الخامس)\\s*$",
        )
        for (n in names) if (mark.containsMatchIn(n)) assertTrue(n, Collections.mayEndWithMark(n))
        assertFalse(Collections.mayEndWithMark("Heat"))
        assertFalse(Collections.mayEndWithMark("The Matrix Reloaded"))
    }
}
