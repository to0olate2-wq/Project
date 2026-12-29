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

    /** (11.6) A new server, name or password: the same file under it; other links stay. */
    @Test
    fun anUnfinishedDownloadFollowsItsPlaylistsLogin() {
        val p = Playlist("a", "A", SourceType.XTREAM, "http://new.tv:8080/", username = "me", password = "se/cret")
        val was = "http://old.tv/movie/me/1234/55.mkv"
        assertEquals("http://new.tv:8080/movie/me/se%2Fcret/55.mkv", OfflineItem.addressNow(was, p))
        assertEquals("http://new.tv:8080/series/me/se%2Fcret/7.mp4", OfflineItem.addressNow("http://old.tv/series/x/y/7.mp4", p))
        // As it is already: the same.
        val now = OfflineItem.addressNow(was, p)
        assertEquals(now, OfflineItem.addressNow(now, p))
        // A link of another kind, a combined playlist, a file: nothing to go by.
        assertEquals("http://cdn.tv/film.mkv", OfflineItem.addressNow("http://cdn.tv/film.mkv", p))
        assertEquals(was, OfflineItem.addressNow(was, Playlist("c", "C", SourceType.M3U_FILE, "", sources = listOf("a"))))
        assertEquals(was, OfflineItem.addressNow(was, Playlist("m", "M", SourceType.M3U_URL, "http://portal.tv/c/", mac = "00:1A:79:00:00:01")))
        // An M3U link that carries the login: with the same login its films stay on their own server.
        val m3u = Playlist("l", "L", SourceType.M3U_URL, "http://new.tv/get.php?username=me&password=1234&type=m3u_plus")
        assertEquals(was, OfflineItem.addressNow(was, m3u))
        assertEquals("http://new.tv/movie/me/9/55.mkv", OfflineItem.addressNow(was, m3u.copy(url = "http://new.tv/get.php?username=me&password=9")))
    }

    @Test
    fun aFilmIsFoundInAnotherListByItsNameAndFile() {
        val i = item("a", url = "http://old/movie/u/1/55.mkv")
        val there = Channel(id = "zz", name = "Film of a", group = "Drama", url = "http://old/movie/u/2/55.mkv", kind = Kind.MOVIE)
        assertEquals("zz", OfflineItem.inList(i, { null }, listOf(film("b"), there))?.id)
        assertNull(OfflineItem.inList(i, { null }, listOf(there.copy(name = "Another film"))))
        assertEquals("m1234", OfflineItem.inList(i, { film("a") }, emptyList())?.id)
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
