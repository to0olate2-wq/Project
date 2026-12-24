package app.falak.player.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (10.7) The search of the settings: what it finds, and that it knows every setting there is. */
class SettingsSearchTest {
    private fun titles(q: String, tv: Boolean = false) = SettingsSearch.find(q, tv).map { it.title }

    @Test
    fun aNameAndTheWordsPeopleUse() {
        assertEquals("Subtitle language", titles("subtitle").first { it.startsWith("Subtitle") })
        assertTrue("Show subtitles automatically" in titles("subtitles"))
        assertTrue("Blocked server names" in titles("dns"))
        assertTrue("Sound timing" in titles("audio delay"))
        assertTrue("Picture size" in titles("zoom"))
        assertEquals("Mini player", titles("mini").first())
        assertTrue(titles("").isEmpty())
        assertTrue(titles("qqqq").isEmpty())
    }

    @Test
    fun arabicWords() {
        assertTrue("Show subtitles automatically" in titles("ترجمة"))
        assertTrue("Prayer times" in titles("أذان"))
        assertTrue("City" in titles("مدينة"))
        assertTrue("Kids mode" in titles("اطفال"))
    }

    @Test
    fun onlyThisDevicesSettings() {
        assertTrue("Arrange tab bar" in titles("arrange"))
        assertTrue("Arrange the menu" !in titles("arrange"))
        assertTrue("Arrange the menu" in titles("arrange", tv = true))
    }

    /** (11.3) Settings that aren't on their page now aren't found. */
    @Test
    fun onlySettingsThatAreThere() {
        fun found(q: String, here: SettingsSearch.Here) = SettingsSearch.find(q, tv = false) { SettingsSearch.there(it, here) }.map { it.title }
        val bare = SettingsSearch.Here(playlist = false, account = false, alarmsOff = false, phone = false, updates = false, kids = false)
        val full = SettingsSearch.Here(playlist = true, account = true, alarmsOff = true, phone = true, updates = true, kids = false)
        for (name in listOf("Subscription", "Guide sources", "Allow alarms & reminders", "Arrange tab bar", "Check for updates", "Kids mode")) {
            assertTrue(name, name !in found(name, bare))
            assertTrue(name, name in found(name, full))
        }
        // An M3U playlist has no account to read.
        assertTrue("Subscription" !in found("subscription", SettingsSearch.Here(true, false, true, true, true, false)))
        assertTrue("Theme" in found("theme", bare))
    }

    /** Every setting written in SettingsScreen is in the index, and the index names nothing that isn't there. */
    @Test
    fun everySettingIsThere() {
        val screen = source("SettingsScreen.kt")
        val text = screen + source("RemindersPage.kt") + source("PrayerUi.kt")
        val rows = Regex("""(?:SwitchRow|ClickRow|ChoiceBlock|PictureChoice|LanguageRow)\(\s*(?:title = )?"([^"$]+)"""").findAll(text).map { it.groupValues[1] }.toSet()
        assertTrue("only ${rows.size} settings read", rows.size > 60)
        // Not settings: links at the end of a page.
        val left = setOf("Add-ons and combined playlists", "Stremio", "Open Stremio", "Add, switch off or remove add-ons")
        val known = SettingsSearch.ALL.map { it.title }.toSet()
        assertTrue("Not in SettingsSearch.ALL: ${rows - known - left}", (rows - known - left).isEmpty())
        val missing = SettingsSearch.ALL.filter { !it.wholePage && !text.contains("\"${it.title}\"") }.map { it.title }
        assertTrue("In SettingsSearch.ALL but not a setting: $missing", missing.isEmpty())
        // What a hidden setting waits for is a setting itself.
        assertTrue(SettingsSearch.ALL.mapNotNull { it.after }.all { a -> SettingsSearch.ALL.any { it.title == a } })
    }

    private fun source(name: String): String {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        return root.walkTopDown().first { it.name == name }.readText()
    }
}
