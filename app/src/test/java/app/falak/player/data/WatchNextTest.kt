package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** (11.3) What leaves the TV's "Play next" row when its group is locked or hidden. */
class WatchNextTest {
    @Test
    fun titlesOfLockedGroupsOfEveryProfile() {
        val groups = mapOf("m1" to "Locked", "m2" to "Drama", "s9" to "Locked")
        val progress = mapOf(
            "p|m1" to Watch(1, 2),
            "p|m2" to Watch(1, 2),
            "p@kid|m1" to Watch(1, 2),
            // An episode: its series' group. One nobody knows stays.
            "p|e5" to Watch(1, 2, seriesId = "9"),
            "p|e6" to Watch(1, 2, seriesId = "77"),
            // Another playlist whose name starts the same.
            "p2|m1" to Watch(1, 2),
        )
        assertEquals(setOf("p|m1", "p@kid|m1", "p|e5"), WatchNext.inGroups(progress, "p", { groups[it] }) { it == "Locked" })
    }
}
