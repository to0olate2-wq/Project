package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** (12.1) What the Glass look writes on a channel's tile where several share a logo, or have none. */
class TileWordsTest {
    private fun ch(name: String, logo: String = "") = Channel(id = name, name = name, group = "g", url = "u", logo = logo, kind = Kind.LIVE)

    @Test fun sharedLogoSaysWhatTellsTheChannelApart() {
        val list = listOf("UK: Sky Sports Football HD", "UK: Sky Sports Golf HD", "UK: Sky Sports Main Event 4K", "UK: Sky Sports F1").map { ch(it, "sky.png") }
        val shared = TileWords.of(list)
        assertEquals(listOf("FOOTBALL", "GOLF", "MAIN EVENT", "F1"), list.map { shared.of(it) })
    }

    @Test fun ownLogoStays() {
        val list = listOf(ch("BBC One", "one.png"), ch("BBC Two", "two.png"), ch("Dubai TV HD", "d.png"), ch("Dubai TV FHD", "d.png"), ch("Dubai TV 4K", "d.png"))
        val shared = TileWords.of(list)
        list.forEach { assertNull(it.name, shared.of(it)) }
    }

    @Test fun noLogoSaysTheName() {
        val list = listOf(ch("AR | Atlas News FHD"), ch("beIN Sports 1"), ch("beIN Sports 2"), ch("beIN Sports 3"))
        val shared = TileWords.of(list)
        assertEquals(listOf("ATLAS NEWS", "BEIN 1", "BEIN 2", "BEIN 3"), list.map { shared.of(it) })
    }

    @Test fun longWordsAreCut() {
        assertEquals("ENTERTAI. 1", TileWords.of(listOf(ch("UK | Entertainment 1"))).of(ch("UK | Entertainment 1")))
    }

    @Test fun sameWordSameColour() {
        assertEquals(TileWords.colour("GOLF", 8), TileWords.colour("GOLF", 8))
        listOf("GOLF", "F1", "أخبار", "").forEach { assert(TileWords.colour(it, 8) in 0..7) }
    }
}
