package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** (8.92) Which playlist the app opens with (data/StartPlaylist.kt): pure rules. */
class StartPlaylistTest {
    private val a = Playlist("a", "A", SourceType.XTREAM, "http://a")
    private val b = Playlist("b", "B", SourceType.M3U_URL, "http://b")
    private val c = Playlist("c", "C", SourceType.M3U_URL, "http://c")

    private fun state(settings: Settings = Settings(), last: String? = "a", byProfile: Map<String, String> = emptyMap()) =
        AppState(playlists = listOf(a, b, c), lastPlaylistId = last, lastPlaylistFor = byProfile, settings = settings)

    @Test
    fun olderSettingsKeepTheirMeaning() {
        assertEquals(StartPlaylist.LAST, StartPlaylist.mode(Settings()))
        assertEquals(StartPlaylist.ASK, StartPlaylist.mode(Settings(openLast = false)))
        assertEquals(StartPlaylist.THIS, StartPlaylist.mode(Settings(openLast = false, openWith = "this")))
    }

    @Test
    fun eachProfileOpensItsOwn() {
        val s = state(byProfile = mapOf("" to "b", "p1" to "c"))
        assertEquals(StartPlaylist.Open(b), StartPlaylist.choose(s, ""))
        assertEquals(StartPlaylist.Open(c), StartPlaylist.choose(s, "p1"))
        // A profile with nothing of its own: the one watched last on this device.
        assertEquals(StartPlaylist.Open(a), StartPlaylist.choose(s, "p2"))
        // A removed playlist is not opened.
        assertEquals(StartPlaylist.Open(a), StartPlaylist.choose(state(byProfile = mapOf("" to "gone")), ""))
    }

    @Test
    fun askAndAlwaysThisOne() {
        assertEquals(StartPlaylist.Ask, StartPlaylist.choose(state(Settings(openWith = "ask")), ""))
        assertEquals(StartPlaylist.Open(c), StartPlaylist.choose(state(Settings(openWith = "this", openWithId = "c")), ""))
        // The chosen one was removed: the one watched last.
        assertEquals(StartPlaylist.Open(a), StartPlaylist.choose(state(Settings(openWith = "this", openWithId = "gone")), ""))
    }

    @Test
    fun nothingKnownYet() {
        assertEquals(StartPlaylist.Ask, StartPlaylist.choose(state(last = null), ""))
        val one = AppState(playlists = listOf(a))
        assertEquals(StartPlaylist.Open(a), StartPlaylist.choose(one, ""))
        assertEquals(StartPlaylist.Nothing, StartPlaylist.choose(AppState(), ""))
    }
}
