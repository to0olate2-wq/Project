package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticesTest {
    private fun n(id: Long) = Notice(id = id, playlistId = "p", playlistName = "P", live = 1, films = 0, series = 0)

    @Test
    fun entriesLeaveAfterTwoDays() {
        val now = 1_000_000_000_000L
        val list = listOf(n(now - 60_000), n(now - 47 * 3_600_000L), n(now - 48 * 3_600_000L), n(now - 9 * 86_400_000L))
        assertEquals(listOf(list[0], list[1]), Notices.fresh(list, now))
    }
}
