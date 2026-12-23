package app.falak.player.ui

import app.falak.player.data.Playlist
import app.falak.player.data.Reminder
import app.falak.player.data.Settings
import app.falak.player.data.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** (11.3) Small rules of the library's view model: pure, no Android. */
class LibraryRulesTest {
    private val p = Playlist("p1", "Home", SourceType.XTREAM, "http://one.example:80", "user", "pass")

    @Test
    fun whatAChangeOnAnotherDeviceAsksFor() {
        fun of(now: Playlist) = PlaylistChange.of(p, now).let { Triple(it.login, it.source, it.guide) }
        // A name, a shifted guide: nothing to download.
        assertEquals(Triple(false, false, false), of(p.copy(name = "Living room", epgShiftMinutes = 60)))
        // Another address, password, or playlists in a combined one: the lists again.
        assertEquals(Triple(true, true, false), of(p.copy(url = "http://two.example:80")))
        assertEquals(Triple(true, true, false), of(p.copy(password = "new")))
        assertEquals(Triple(true, true, false), of(p.copy(sources = listOf("a", "b"))))
        assertEquals(Triple(false, true, false), of(p.copy(userAgent = "VLC")))
        // Guide links: the guide alone.
        assertEquals(Triple(false, false, true), of(p.copy(extraEpg = listOf("http://guide.example/epg.xml"))))
        assertEquals(Triple(false, false, true), of(p.copy(epgUrl = "http://guide.example/epg.xml")))
    }

    @Test
    fun aReminderIsOfItsOwnPlaylist() {
        val r = Reminder("p1", "l7", "News", "Tonight", 1_000L, 2_000L)
        assertTrue(r.isFor("p1", "l7", 1_000L))
        assertFalse(r.isFor("p2", "l7", 1_000L))
        assertFalse(r.isFor("p1", "l7", 2_000L))
        assertFalse(r.isFor(null, "l7", 1_000L))
    }

    @Test
    fun whatsNewKeepsLockedAndHiddenGroupsOut() {
        val s = Settings(pin = "1234", lockedGroups = mapOf("p1" to listOf("Drama")), hiddenGroups = mapOf("p1" to listOf("News")))
        assertTrue(keptFromNews(s, "p1", "Drama"))
        assertTrue(keptFromNews(s, "p1", "News"))
        assertTrue(keptFromNews(s, "p1", "XXX Adults"))
        assertFalse(keptFromNews(s, "p1", "Sports"))
        assertFalse(keptFromNews(s, "p2", "Drama"))
        // No PIN: nothing is locked, hidden groups are still hidden.
        val open = s.copy(pin = "")
        assertFalse(keptFromNews(open, "p1", "Drama"))
        assertFalse(behindPin(open, "p1", "XXX Adults"))
        assertTrue(keptFromNews(open, "p1", "News"))
    }
}
