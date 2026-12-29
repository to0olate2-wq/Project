package app.falak.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMatchTest {
    @Test
    fun languagesMatchWhateverCodeTheStreamUses() {
        assertTrue(TrackMatch.sameLanguage("ar", "ara"))
        assertTrue(TrackMatch.sameLanguage("arb", "ar"))
        assertTrue(TrackMatch.sameLanguage("en-US", "eng"))
        assertTrue(TrackMatch.sameLanguage("ger", "de"))
        assertFalse(TrackMatch.sameLanguage("en", "fr"))
        assertFalse(TrackMatch.sameLanguage(null, "en"))
    }

    @Test
    fun rememberedValues() {
        assertEquals("lang:ar", TrackMatch.valueFor("ar", "Arabic"))
        assertEquals("name:Commentary", TrackMatch.valueFor(null, " Commentary "))
        assertEquals("name:Track 2", TrackMatch.valueFor("und", "Track 2"))
    }

    @Test
    fun picksByLanguageThenByName() {
        val exo = listOf<Pair<String?, String>>("en" to "English", "ara" to "Arabic", null to "Commentary")
        assertEquals(1, TrackMatch.pick("lang:ar", exo))
        assertEquals(2, TrackMatch.pick("name:commentary", exo))
        assertEquals(-1, TrackMatch.pick("lang:fr", exo))
        // VLC lists names only.
        val vlc = listOf<Pair<String?, String>>(null to "Track 1 - [English]", null to "Track 2 - [Arabic]")
        assertEquals(1, TrackMatch.pick("lang:ar", vlc))
        assertEquals(0, TrackMatch.pick("lang:eng", vlc))
        assertEquals(-1, TrackMatch.pick("off", vlc))
    }

    /** 11.7: one pick for every channel, or every film and series. */
    @Test
    fun onePickForEverything() {
        // VLC's names say the language at their end; the number in front is another one elsewhere.
        assertEquals("lang:ar", TrackMatch.valueForAll("name:Track 2 - [Arabic]"))
        assertEquals("lang:ar", TrackMatch.valueForAll("name:Arabic - [ara]"))
        assertEquals("name:Track 1 - [SDH]", TrackMatch.valueForAll("name:Track 1 - [SDH]"))
        assertEquals("name:Commentary", TrackMatch.valueForAll("name:Commentary"))
        assertEquals("off", TrackMatch.valueForAll("off"))

        val film = listOf<Pair<String?, String>>("en" to "English", "ara" to "Arabic")
        assertEquals(1, TrackMatch.pickForAll("lang:ar", film, "en"))
        // No Arabic there: never another language instead.
        assertEquals(-1, TrackMatch.pickForAll("lang:ar", listOf("en" to "English", "fr" to "French"), "en"))
        assertEquals(-1, TrackMatch.pickForAll("lang:ar", listOf(null to "Track 1 - [English]", null to "French SDH"), "en"))
        // One that doesn't say its language is shown; closed captions that don't are English.
        assertEquals(1, TrackMatch.pickForAll("lang:ar", listOf("en" to "English", "und" to "Track 2"), "en"))
        assertEquals(-1, TrackMatch.pickForAll("lang:ar", listOf(null to "Closed captions (CC1)"), "en"))
        assertEquals(0, TrackMatch.pickForAll("lang:en", listOf(null to "Closed captions (CC1)"), "en"))
        // A pick without a language: by its name, else the language in Settings.
        assertEquals(0, TrackMatch.pickForAll("name:Track 7", film, "en"))
        assertEquals(-1, TrackMatch.pickForAll("off", emptyList(), "en"))
    }

    @Test
    fun whatIsLookedFor() {
        val own = TrackMemory.Choice("lang:en", "off")
        val all = TrackMemory.Choice(null, "lang:ar")
        assertEquals("off", TrackMemory.wanted(own, all, same = false)!!.text)
        assertEquals("lang:ar", TrackMemory.wanted(own, all, same = true)!!.text)
        assertEquals("lang:en", TrackMemory.wanted(own, all, same = true)!!.audio)
        assertEquals("lang:ar", TrackMemory.wanted(null, all, same = true)!!.text)
        assertEquals("off", TrackMemory.wanted(own, null, same = true)!!.text)
        // Auto captions stay the channel's own.
        assertEquals("auto", TrackMemory.wanted(TrackMemory.Choice(null, "auto"), all, same = true)!!.text)
        assertEquals("Arabic", TrackMatch.shown("lang:ara"))
        assertEquals(null, TrackMatch.shown("off"))
    }

    /** 11.7: subtitles nobody picked: in the device's language, when the sound isn't in it. */
    @Test
    fun subtitlesWhenNeeded() {
        val subs = listOf<Pair<String?, String>>("eng" to "English", "ara" to "Arabic")
        assertEquals(1, TrackMatch.needed(subs, "en" to "English", "ar"))
        assertEquals(-1, TrackMatch.needed(subs, "ar" to "Arabic", "ar"))
        assertEquals(-1, TrackMatch.needed(subs, "en" to "English", "en"))
        assertEquals(0, TrackMatch.needed(subs, "fr" to "French", "en"))
        assertEquals("never another language", -1, TrackMatch.needed(subs, "en" to "English", "fr"))
        // Sound that doesn't say its language: English, as far as anyone knows.
        assertEquals(1, TrackMatch.needed(subs, null to "Stereo", "ar"))
        assertEquals(1, TrackMatch.needed(subs, null, "ar"))
        assertEquals(-1, TrackMatch.needed(subs, "und" to "Stereo", "en"))
        // A channel's closed captions are its own words.
        assertEquals(-1, TrackMatch.needed(listOf("spa" to "Closed captions (CC1) \u00b7 Spanish"), null, "es"))
        // VLC gives names only.
        val vlc = listOf<Pair<String?, String>>(null to "Track 1 - [English]", null to "Track 2 - [Arabic]")
        assertEquals(1, TrackMatch.needed(vlc, null to "Track 1 - [English]", "ar"))
        assertEquals(-1, TrackMatch.needed(vlc, null to "Track 1 - [Arabic]", "ar"))
    }
}
