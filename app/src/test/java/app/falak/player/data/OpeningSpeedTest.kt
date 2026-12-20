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

    /** (8.67) Names cleaned on several cores, then kept on disk and read back, give what cleaning one by one gives. */
    @Test
    fun keptTidyNamesAreTheSame() {
        val r = Random(5)
        val parts = listOf("AR: ", "|UK| ", "[AE] ", "FR - ", "", "", "MBC ", "BBC One", "beIN Sports ", "Al Jazeera",
            " FHD", " HD", " ᴴᴰ", " 4K", " (Backup)", " [HEVC]", " ★", " 1080p", " (English)", "  ", " 50fps", " SD", "قناة ")
        fun name() = List(r.nextInt(1, 6)) { parts[r.nextInt(parts.size)] }.joinToString("") + r.nextInt(0, 300)
        val list = List(5_000) { i -> Channel(id = "c$i", name = name(), group = "g", url = "u$i", kind = if (i % 7 == 0) Kind.MOVIE else Kind.LIVE) }
        fun shown(l: List<Channel>) = l.map { it.name to it.tidyQuality }
        // As before 8.67: each name cleaned on its own.
        val expected = list.map { ch ->
            if (ch.kind != Kind.LIVE) ch.name to null
            else Tidy.cleanName(ch.name).let { d -> if (d == ch.name) ch.name to null else d to Tidy.qualityLabel(ch.name) }
        }
        val file = java.io.File.createTempFile("tidy", ".bin").apply { delete(); deleteOnExit() }
        Tidy.loadMemo(file, "first") // nothing kept yet
        assertEquals(expected, shown(Tidy.apply(list, clean = true, merge = false).all))
        assertTrue(Tidy.memoGrew())
        Tidy.saveMemo(file, list.filter { it.kind == Kind.LIVE })
        Tidy.loadMemo(file, "second")
        assertTrue(!Tidy.memoGrew())
        assertEquals(expected, shown(Tidy.apply(list, clean = true, merge = false).all))
        assertTrue("every name came from the file", !Tidy.memoGrew())
        // A damaged file: cleaned again, same names.
        file.writeBytes(byteArrayOf(0x54, 0x44, 0x59, 0x31, 0, 0, 0, 1, 0, 0, 0, 9, 1, 2))
        Tidy.loadMemo(file, "third")
        assertEquals(expected, shown(Tidy.apply(list, clean = true, merge = false).all))
    }

    /**
     * (10.0) Merging duplicates with its keys kept on disk (and worked out on several cores) shows the same
     * channels, versions and order as working every key out again; an 8.68-9.9 file (version 1) is read as nothing.
     */
    @Test
    fun keptMergeKeysAreTheSame() {
        val r = Random(11)
        val parts = listOf("AR: ", "|UK| ", "[AE] ", "", "", "MBC ", "BBC One", "beIN Sports ", "Al Jazeera", " FHD", " HD",
            " ᴴᴰ", " 4K", " (Backup)", " (English)", " SD", "قناة ", " 1")
        fun name() = List(r.nextInt(1, 4)) { parts[r.nextInt(parts.size)] }.joinToString("") + r.nextInt(0, 40)
        val list = List(6_000) { i ->
            Channel(id = "m$i", name = name(), group = "g${i % 5}", url = "u$i", kind = if (i % 9 == 0) Kind.MOVIE else Kind.LIVE)
        }
        fun summary(t: Tidy.Result) = Triple(t.shown.map { it.id }, t.all.map { it.name }, t.versions.mapValues { (_, v) -> v.map { it.id } })
        val file = java.io.File.createTempFile("tidy", ".bin").apply { delete(); deleteOnExit() }
        Tidy.loadMemo(file, "m-first")
        val fresh = summary(Tidy.apply(list, clean = true, merge = true))
        assertTrue(fresh.third.isNotEmpty())
        assertTrue(Tidy.memoGrew())
        Tidy.saveMemo(file, list.filter { it.kind == Kind.LIVE })
        Tidy.loadMemo(file, "m-second")
        assertTrue(!Tidy.memoGrew())
        assertEquals(fresh, summary(Tidy.apply(list, clean = true, merge = true)))
        assertTrue("every key came from the file", !Tidy.memoGrew())
        // Merging alone (names not cleaned) gives the same channels as before keys were kept.
        Tidy.loadMemo(file, "m-third")
        val mergeOnly = summary(Tidy.apply(list, clean = false, merge = true))
        Tidy.loadMemo(java.io.File(file.path + ".none"), "m-fourth")
        assertEquals(mergeOnly, summary(Tidy.apply(list, clean = false, merge = true)))
        // A file from 8.68-9.9 (version 1): worked out again and written anew.
        file.writeBytes(byteArrayOf(0x54, 0x44, 0x59, 0x31, 0, 0, 0, 1, 0, 0, 0, 0))
        Tidy.loadMemo(file, "m-fifth")
        assertTrue(Tidy.memoGrew())
        assertEquals(fresh, summary(Tidy.apply(list, clean = true, merge = true)))
    }

    /** (8.69) A search in several parts side by side finds the same, in the same order, as one pass. */
    @Test
    fun searchInPartsIsTheSame() {
        val r = Random(9)
        val words = listOf("news", "sport", "beIN", "MBC", "Al Jazeera", "الجزيرة", "film", "the", "matrix", "kids", "HD", "ام بي سي")
        val list = List(25_000) { i ->
            Channel(id = "s$i", name = List(r.nextInt(1, 4)) { words[r.nextInt(words.size)] }.joinToString(" ") + " " + r.nextInt(50),
                group = "g${i % 7}", url = "u$i", kind = Kind.entries[i % 3])
        }
        val index = SearchIndex(list)
        for (q in listOf("n", "news", "spor", "al jaz", "الجزيره", "matrx", "mbc 1", "zzz")) {
            val one = index.find(q, Int.MAX_VALUE, { false }, 1) { it.group != "g3" }.map { it.id }
            for (parts in 2..4) {
                assertEquals("“$q” in $parts parts", one, index.find(q, Int.MAX_VALUE, { false }, parts) { it.group != "g3" }.map { it.id })
            }
            assertEquals(one.take(7), index.find(q, 7, { false }, 3) { it.group != "g3" }.map { it.id })
        }
        // Stopped at once: nothing.
        assertEquals(emptyList<String>(), index.find("news", Int.MAX_VALUE, { true }, 2) { true }.map { it.id })
    }
}
