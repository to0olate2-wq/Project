package app.falak.player.ui

import app.falak.player.data.Settings
import app.falak.player.data.subtitleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9.3: what decides whether a small picture's player can be taken over, and the new defaults. */
class ExoBuildTest {
    @Test
    fun aSmallPicturesPlayerFitsOnlyWhenBuiltTheSameWay() {
        val s = Settings()
        assertEquals(ExoBuild.recipe(s, false, false), ExoBuild.recipe(s.copy(accent = "blue"), false, false))
        assertNotEquals(ExoBuild.recipe(s, false, false), ExoBuild.recipe(s, true, false))
        assertNotEquals(ExoBuild.recipe(s, false, false), ExoBuild.recipe(s.copy(levelVolume = !s.levelVolume), false, false))
        assertNotEquals(ExoBuild.recipe(s, false, false), ExoBuild.recipe(s.copy(audioLang = "fr"), false, false))
        assertNotEquals(ExoBuild.recipe(s, false, false), ExoBuild.recipe(s, false, true))
    }

    @Test
    fun aPictureStartsWithEnoughToGoOn() {
        // (12.6) Never left to Media3: its newer versions start with 1 s and go on with 2 s, and live channels stopped again and again.
        assertEquals(2_500, ExoBuild.startMs)
        assertEquals(5_000, ExoBuild.againMs)
    }

    @Test
    fun soundFollowsTheDeviceUnlessPicked() {
        val s = Settings()
        assertEquals("", s.audioLang)
        assertTrue(s.mergeDuplicates)
        assertEquals(java.util.Locale.getDefault().language.ifBlank { null }, ExoBuild.audioLanguage(s))
        assertEquals("ar", ExoBuild.audioLanguage(s.copy(audioLang = "ar")))
    }

    @Test
    fun subtitlesFollowTheDeviceUnlessPicked() {
        val s = Settings()
        // (11.7) From the start: the device's language, when it is needed, the last pick used everywhere.
        assertEquals("", s.subtitleLang)
        assertEquals("needed", s.subtitleMode)
        assertEquals("the switch before 11.7, on", "always", s.copy(subtitlesOn = true).subtitleMode)
        assertEquals("off", s.copy(subtitlesOn = true, subtitleShow = "off").subtitleMode)
        assertTrue(s.sameTracksLive && s.sameTracksVod)
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("ar", "EG"))
            assertEquals("ar", ExoBuild.subtitleLanguage(s.copy(subtitleLang = "")))
            assertEquals("fr", ExoBuild.subtitleLanguage(s.copy(subtitleLang = "fr")))
        } finally {
            java.util.Locale.setDefault(before)
        }
    }
}
