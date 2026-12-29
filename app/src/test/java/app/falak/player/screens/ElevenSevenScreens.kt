package app.falak.player.screens

import androidx.media3.common.C
import app.falak.player.player.TrackMemory
import app.falak.player.repo
import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.rememberTrack
import app.falak.player.ui.sameTracks
import app.falak.player.ui.setSameTracks
import app.falak.player.ui.wantedTracks
import app.falak.player.ui.zap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 11.7: subtitles and audio picked in the player: each title's own, or the same for all. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSameSubtitlesFilmScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvSameSubtitlesFilm() = playerSteps(tv = true, settings = { it.copy(sameTracksLive = false, sameTracksVod = false) }, live = false) { player, shoot ->
        settle()
        // Each film its own, as before.
        player.rememberTrack(C.TRACK_TYPE_TEXT, "lang:ar")
        player.rememberTrack(C.TRACK_TYPE_AUDIO, "lang:en")
        assertEquals("lang:ar", player.wantedTracks()?.text)
        player.previewDrawer("subs")
        settle()
        shoot("e7-1-tv-film-own")
        player.zap(1)
        settle()
        assertNull("another film has nothing yet", player.wantedTracks())
        player.zap(-1)
        settle()

        // The same for all films and series: every film, and what is picked next too.
        player.setSameTracks(true, C.TRACK_TYPE_AUDIO)
        // Turned on where the film has no subtitles: Arabic stays the pick, not "Off".
        player.zap(1)
        settle()
        player.setSameTracks(true, C.TRACK_TYPE_TEXT)
        assertEquals("lang:ar", player.wantedTracks()?.text)
        player.zap(-1)
        settle()
        assertTrue(player.sameTracks())
        assertTrue(player.repo.state.value.settings.sameTracksVod)
        assertFalse("channels are left alone", player.repo.state.value.settings.sameTracksLive)
        player.previewDrawer("subs")
        settle()
        shoot("e7-2-tv-film-all")
        player.zap(1)
        settle()
        assertEquals("lang:ar", player.wantedTracks()?.text)
        assertEquals("lang:en", player.wantedTracks()?.audio)
        player.rememberTrack(C.TRACK_TYPE_TEXT, "name:Track 3 - [French]")
        player.zap(-1)
        settle()
        assertEquals("lang:fr", player.wantedTracks()?.text)

        // Off again: each film has what was picked on it.
        player.setSameTracks(false, C.TRACK_TYPE_TEXT)
        assertEquals("lang:ar", player.wantedTracks()?.text)
        player.zap(1)
        settle()
        assertEquals("name:Track 3 - [French]", player.wantedTracks()?.text)
    }
}

/** 11.7: the same on live channels; a film's pick is never a channel's. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSameSubtitlesLiveScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSameSubtitlesLive() = playerSteps(tv = false, settings = { it.copy(sameTracksLive = true) }) { player, _ ->
        TrackMemory(player).setText(TrackMemory.ALL_VOD, "lang:de")
        assertNull(player.wantedTracks()?.text)
        player.rememberTrack(C.TRACK_TYPE_TEXT, "lang:ar")
        player.zap(1)
        settle()
        assertEquals("lang:ar", player.wantedTracks()?.text)
        // Auto captions are that channel's own, and what the app remembers by itself is nobody's choice for all.
        player.rememberTrack(C.TRACK_TYPE_TEXT, "auto")
        assertEquals("auto", player.wantedTracks()?.text)
        player.zap(1)
        settle()
        player.rememberTrack(C.TRACK_TYPE_TEXT, "off", byHand = false)
        assertEquals("lang:ar", player.wantedTracks()?.text)
        // Off picked by hand is off everywhere.
        player.rememberTrack(C.TRACK_TYPE_TEXT, "off")
        player.zap(1)
        settle()
        assertEquals("off", player.wantedTracks()?.text)
    }
}

/** 11.7: the two switches in Settings, and what they say is in use. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSameSubtitlesSettingsScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSameSubtitlesSettings() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        TrackMemory(app).apply {
            setText(TrackMemory.ALL_VOD, "lang:ar")
            setAudio(TrackMemory.ALL_VOD, "lang:en")
        }
        vm.updateSettings { it.copy(sameTracksLive = false) }
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.SOUND
        settle()
        swipeUp()
        shoot("e7-3-phone-settings")
        swipeUp()
        shoot("e7-4-phone-settings-more")
    }
}
