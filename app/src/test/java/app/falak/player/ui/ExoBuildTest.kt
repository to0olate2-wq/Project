package app.falak.player.ui

import app.falak.player.data.Settings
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
