package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) Downloads told apart by their playlist too, and kept behind the PIN with their group. */
class OfflineTest {
    private fun item(playlist: String, id: String = "m1234", url: String = "http://$playlist/movie/$id.mp4", fileName: String = "") =
        OfflineItem(id = id, playlistId = playlist, name = "Film of $playlist", kind = Kind.MOVIE, url = url, group = "Drama", fileName = fileName)

    private fun film(playlist: String, id: String = "m1234") =
        Channel(id = id, name = "Film", group = "Drama", url = "http://$playlist/movie/$id.mp4", kind = Kind.MOVIE)

    @Test
    fun theSameNumberInTwoPlaylistsIsTwoFilms() {
        val list = listOf(item("a"))
        assertEquals("a", OfflineItem.find(list, film("a"), "a")?.playlistId)
        assertNull(OfflineItem.find(list, film("b"), "b"))
        val both = list + item("b")
        assertEquals("b", OfflineItem.find(both, film("b"), "b")?.playlistId)
        assertNotEquals(both[0].key, both[1].key)
        // From the Downloads page with the other playlist open: the one that was pressed.
        assertEquals("a", OfflineItem.find(both, both[0].asChannel(), "b")?.playlistId)
        // The provider's address changed: still the download of that playlist.
        assertEquals("a", OfflineItem.find(list, film("a").copy(url = "http://new/movie/m1234.mp4"), "a")?.playlistId)
    }

    @Test
    fun filesOfBeforeKeepTheirNames() {
        assertEquals("m1234.part", item("a").partName)
        assertEquals("m1234_a.part", item("a", fileName = OfflineItem.safeName("m1234_a")).partName)
    }

    @Test
    fun lockedAndHiddenGroupsStayOut() {
        val s = Settings(pin = "1234", lockedGroups = mapOf("a" to listOf("Drama")), hiddenGroups = mapOf("a" to listOf("Old")), kidsGroups = mapOf("a" to listOf("Cartoons")))
        val i = item("a")
        assertTrue(OfflineItem.shut(i, "Drama", s, unlocked = false, kids = false))
        assertFalse(OfflineItem.shut(i, "Drama", s, unlocked = true, kids = false))
        assertFalse(OfflineItem.shut(i, "Drama", s.copy(pin = ""), unlocked = false, kids = false))
        assertTrue(OfflineItem.shut(i, "Old", s, unlocked = true, kids = false))
        assertTrue(OfflineItem.shut(i, "XXX", s, unlocked = false, kids = false))
        // Another playlist's group of the same name is its own.
        assertFalse(OfflineItem.shut(item("b"), "Drama", s, unlocked = false, kids = false))
        assertFalse(OfflineItem.shut(i, "", s, unlocked = false, kids = false))
        assertFalse(OfflineItem.shut(i, "Cartoons", s, unlocked = false, kids = true))
        assertTrue(OfflineItem.shut(i, "Comedy", s, unlocked = true, kids = true))
    }
}
