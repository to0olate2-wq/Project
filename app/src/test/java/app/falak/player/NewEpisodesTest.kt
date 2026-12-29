package app.falak.player

import app.falak.player.data.FollowedSeries
import org.junit.Assert.assertEquals
import org.junit.Test

/** (11.6) Which followed series are asked about, and in what order. */
class NewEpisodesTest {
    @Test
    fun theOnesAskedLongestAgoFirst() {
        val now = 100 * NewEpisodes.CHECK_MS
        val all = listOf(
            FollowedSeries("fresh", "Fresh", checkedAt = now - 60_000L),
            FollowedSeries("day", "Day", checkedAt = now - 4 * NewEpisodes.CHECK_MS),
            FollowedSeries("never", "Never", checkedAt = 0L),
        )
        assertEquals(listOf("never", "day"), NewEpisodes.due(all, now).map { it.seriesId })
        // A long list takes turns: 25 now, the others next time.
        val many = List(40) { FollowedSeries("s$it", "S$it", checkedAt = it.toLong()) }
        assertEquals((0 until 25).map { "s$it" }, NewEpisodes.due(many, now).map { it.seriesId })
    }
}
