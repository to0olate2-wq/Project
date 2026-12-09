package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** (8.93) The Playlists page's notes: kept and read back, and how they are said. */
class PlaylistNotesTest {
    @Test
    fun keptAndReadBack() {
        val n = PlaylistNotes.Note(12_480, 61_300, 9_800, 123L)
        assertEquals(n, PlaylistNotes.decode(PlaylistNotes.encode(n)))
        assertNull(PlaylistNotes.decode(null))
        assertNull(PlaylistNotes.decode("1|2"))
        assertNull(PlaylistNotes.decode("a|b|c|d"))
    }

    @Test
    fun countsLeaveOutWhatIsNone() {
        assertEquals("12,480 channels · 61,300 films · 9,800 series", PlaylistNotes.countsLine(PlaylistNotes.Note(12_480, 61_300, 9_800)))
        assertEquals("840 channels", PlaylistNotes.countsLine(PlaylistNotes.Note(840, 0, 0)))
        assertEquals("1 channel · 1 film", PlaylistNotes.countsLine(PlaylistNotes.Note(1, 1, 0)))
        assertEquals("", PlaylistNotes.countsLine(null))
    }

    @Test
    fun whenItWasUpdated() {
        val now = 10L * 24 * 3_600_000
        assertEquals("Not downloaded yet", PlaylistNotes.updatedLine(0, false, now))
        assertEquals("Couldn't update", PlaylistNotes.updatedLine(now - 1000, true, now))
        assertEquals("Updated just now", PlaylistNotes.updatedLine(now - 60_000, false, now))
        assertEquals("Updated 5 min ago", PlaylistNotes.updatedLine(now - 5 * 60_000, false, now))
        assertEquals("Updated 2 h ago", PlaylistNotes.updatedLine(now - 2 * 3_600_000, false, now))
        assertEquals("Updated yesterday", PlaylistNotes.updatedLine(now - 30 * 3_600_000L, false, now))
        assertEquals("Updated 3 days ago", PlaylistNotes.updatedLine(now - 3 * 24 * 3_600_000L, false, now))
    }
}
