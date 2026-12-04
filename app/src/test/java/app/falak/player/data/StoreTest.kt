package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The saved playlist and guide files: group listing for the phone page, and guide scope. */
class StoreTest {
    private fun tmp(name: String) = File.createTempFile(name, ".bin").apply { deleteOnExit() }

    @Test
    fun groupsAreListedPerKindInPlaylistOrder() {
        val list = listOf(
            Channel(id = "1", name = "One", group = "News", url = "u1", catchupDays = 2, catchupType = "xc", userAgent = "ua"),
            Channel(id = "2", name = "Two", group = "Sports", url = "u2", logo = "l", tvgId = "t"),
            Channel(id = "3", name = "Three", group = "News", url = "u3"),
            Channel(id = "m1", name = "Film", group = "TOP MOVIES 4K", url = "m", kind = Kind.MOVIE, rating = "7.1", added = 5),
            Channel(id = "s1", name = "Show", group = "Drama", url = "", kind = Kind.SERIES, seriesId = "9", info = "i"),
        )
        val f = tmp("playlist")
        Store.writePlaylist(f, PlaylistCache(list, "http://guide", "Asia/Dubai", 42))
        val groups = Store.readGroups(f)
        assertEquals(listOf("News" to 2, "Sports" to 1), groups.getValue(Kind.LIVE).toList())
        assertEquals(listOf("TOP MOVIES 4K" to 1), groups.getValue(Kind.MOVIE).toList())
        assertEquals(listOf("Drama" to 1), groups.getValue(Kind.SERIES).toList())
        // The full reader still agrees with the file.
        assertEquals(list, Store.readPlaylist(f).channels)
    }

    /** (8.67) The saved copy read in parts side by side is the same list as read entry by entry. */
    @Test
    fun readingInPartsGivesTheSameList() {
        val r = kotlin.random.Random(3)
        val kinds = Kind.entries
        val letters = "abcçé٣中 /:"
        fun text(max: Int) = if (r.nextInt(3) == 0) "" else String(CharArray(r.nextInt(1, max)) { letters[r.nextInt(letters.length)] })
        for (size in listOf(0, 1, 2, 7, 1000, 1003)) {
            val list = List(size) { i ->
                Channel(
                    id = "id$i", name = text(30), group = "g${r.nextInt(5)}", url = text(80), logo = text(40), tvgId = text(10),
                    kind = kinds[r.nextInt(kinds.size)], userAgent = if (r.nextBoolean()) "" else "ua${r.nextInt(2)}",
                    referrer = if (r.nextBoolean()) "" else "ref", seriesId = text(6), info = text(50), added = r.nextLong(),
                    rating = text(4), catchupDays = r.nextInt(0, 8), catchupType = if (r.nextBoolean()) "" else "xc",
                    catchupSource = text(20),
                )
            }
            val f = tmp("parts")
            Store.writePlaylist(f, PlaylistCache(list, "http://guide", "Asia/Dubai", 42))
            val plain = Store.readPlaylistPlain(f)
            for (parts in 1..4) {
                val inParts = Store.readPlaylistParallel(f, parts, parallelFrom = 0)
                assertEquals("size $size, $parts parts", plain.channels, inParts.channels)
                assertEquals(list, inParts.channels)
                assertEquals(plain.epgUrl, inParts.epgUrl)
                assertEquals(plain.serverTz, inParts.serverTz)
                assertEquals(plain.savedAt, inParts.savedAt)
            }
            assertEquals(list, Store.readPlaylist(f).channels)
        }
    }

    @Test
    fun guideSkipsChannelsOutsideTheWantedOnes() {
        fun p(t: Long) = Program(t, t + 1_800_000, "Show $t", "About $t")
        val programs = mapOf("a" to listOf(p(0), p(1_800_000)), "b" to listOf(p(0)), "c" to listOf(p(0)))
        val f = tmp("guide")
        Store.writeGuide(f, GuideCache(1_000, programs, 3, 3, listOf(GuideChannel("x", "X", "src")), scope = setOf("a", "b", "c")))

        val all = Store.readGuide(f)
        assertEquals(setOf("a", "b", "c"), all.programs.keys)
        assertEquals(setOf("a", "b", "c"), all.scope)

        val some = Store.readGuide(f, only = setOf("a", "d"))
        assertEquals(setOf("a"), some.programs.keys)
        assertEquals(programs.getValue("a"), some.programs.getValue("a"))
        assertEquals(1, some.matched)
        assertEquals(2, some.total)
        assertEquals("X", some.channels.single().name)
        // "d" was never looked for: a download is needed before it can have a guide.
        assertTrue("d" !in some.scope)
    }

    @Test
    fun filmsStayFilmsInTheSavedGuide() {
        // 8.44: the film mark rides on the length's sign; an older file (no marks) still reads the same.
        val programs = mapOf(
            "a" to listOf(Program(0, 5_400_000, "A Film", "", film = true), Program(5_400_000, 7_200_000, "The News", "")),
        )
        val f = tmp("guide")
        Store.writeGuide(f, GuideCache(1_000, programs, 1, 1, emptyList(), scope = setOf("a")))
        val back = Store.readGuide(f).programs.getValue("a")
        assertEquals(programs.getValue("a"), back)
        assertEquals(listOf(true, false), back.map { it.film })
        assertEquals(listOf(5_400_000L, 7_200_000L), back.map { it.stop })
    }

    @Test
    fun tagsAndLogosStayInTheSavedGuide() {
        // 8.71: "New" / "S2 E5" and the guide's channel logos are kept; a hidden channel's logo isn't read.
        val programs = mapOf(
            "a" to listOf(Program(0, 1_800_000, "Show", "", tag = "New · S2 E5"), Program(1_800_000, 3_600_000, "News", "")),
            "b" to listOf(Program(0, 1_800_000, "Other", "")),
        )
        val f = tmp("guide-tags")
        Store.writeGuide(
            f,
            GuideCache(
                1_000, programs, 2, 2, listOf(GuideChannel("x", "X", "src", "https://logo/x.png")), setOf("a", "b"),
                logos = mapOf("a" to "https://logo/x.png", "b" to "https://logo/b.png"),
            ),
        )
        val back = Store.readGuide(f, only = setOf("a"))
        assertEquals(listOf("New · S2 E5", ""), back.programs.getValue("a").map { it.tag })
        assertEquals(mapOf("a" to "https://logo/x.png"), back.logos)
        assertEquals("https://logo/x.png", back.channels.single().icon)
        assertTrue("b" !in back.programs)
    }

    @Test
    fun episodeNumbersReadAsShown() {
        assertEquals("S2 E5", Epg.episodeLabel("xmltv_ns", "1.4.0/1"))
        assertEquals("E3", Epg.episodeLabel("xmltv_ns", ".2."))
        assertEquals("S2 E5", Epg.episodeLabel("onscreen", "S02E05"))
        assertEquals("S10 E12", Epg.episodeLabel(null, "S10 E12"))
        assertEquals("S3 E7", Epg.episodeLabel("onscreen", "3x07"))
        assertEquals("E14", Epg.episodeLabel("onscreen", "Ep. 14"))
        assertEquals("", Epg.episodeLabel("dd_progid", "EP012345670015"))
        assertEquals("", Epg.episodeLabel("onscreen", "Part One"))
    }
}
