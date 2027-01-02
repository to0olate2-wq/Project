package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** (12.6) The same channel elsewhere in the playlist: found as before, without cleaning every channel's name. */
class OtherCopiesTest {
    private val r = Random(12)
    private val starts = listOf("", "AR: ", "AR | ", "[AE] ", "UK | ", "VIP | UK | ", "UK - ", "|FR| ", "US: ")
    private val names = listOf("MBC 1", "MBC1", "beIN Sports 1", "BEIN SPORTS 2", "Sky Sports News", "A&E", "A and E", "Canal+", "Canal+ Série", "قناة الجزيرة", "TF1", "Téva", "Al Jazeera")
    private val ends = listOf("", " HD", " FHD", " 4K", " SD", " (Backup)", " [HEVC]", " ᴴᴰ", " HD 1080p")
    private val groups = listOf("Arabic", "UK | Entertainment", "FR | TNT", "VIP", "Sports")

    private val live = List(6_000) {
        Channel(id = "l$it", name = starts.random(r) + names.random(r) + ends.random(r), group = groups.random(r), url = "http://h/live/$it.ts", kind = Kind.LIVE)
    }

    /** As the player looked until 12.5. */
    private fun before(ch: Channel, excluded: Set<String>): List<String> {
        val key = sameChannelKey(ch)
        val rank = qualityRank(ch)
        return live.filter { it.id != ch.id && it.url != ch.url && it.group !in excluded && sameChannelKey(it) == key }.sortedBy { c ->
            val q = qualityRank(c)
            if (q == rank) 0 else if (q < rank) 10 + (rank - q) else 20 + (q - rank)
        }.map { it.id }
    }

    @Test
    fun findsWhatItFoundBefore() {
        for (ch in live.take(150)) assertEquals(ch.name, before(ch, setOf("VIP")).take(12), OtherCopies.find(ch, live, setOf("VIP")).map { it.id })
    }

    @Test
    fun aNamePassedOverCouldNotBeIt() {
        for (a in live.take(300)) for (b in live.subList(300, 500)) {
            if (normName(a.name) == normName(b.name)) assertTrue("${a.name} / ${b.name}", OtherCopies.mayBe(normName(a.name), b.name))
        }
    }

    @Test
    fun stopsWhenTheChannelWasChanged() = assertTrue(OtherCopies.find(live[0], live, emptySet()) { true }.isEmpty())
}
