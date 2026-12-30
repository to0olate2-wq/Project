package app.falak.player.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** (8.99) "Settings → …" hints are buttons: each must lead to a page, and to the setting it names. */
class SettingsLinksTest {
    private fun one(text: String): SettingsTarget? = SettingsLinks.find(text).singleOrNull()?.target

    @Test
    fun aPageItsSettingAndAPageOpenedFromAnother() {
        assertEquals(SettingsTarget(SettingsPage.PLAYLISTS, null, "Playlists & channels"), one("Add guide sources in Settings → Playlists & channels."))
        assertEquals(SettingsTarget(SettingsPage.PLAYLISTS, "groups", "Show & hide groups"), one("Settings → Playlists & channels → Show & hide groups."))
        assertEquals(SettingsTarget(SettingsPage.CONNECTION, null, "Connection"), one("Settings → Fix a problem & help → Connection."))
        assertEquals(SettingsTarget(SettingsPage.CONNECTION, "first", "Check the connection"), one("Settings → Fix a problem & help → Connection → Check the connection measures"))
        assertEquals(SettingsTarget(SettingsPage.SUBTITLE_STYLE, "inTime", "In time with the speech"), one("(Settings → Watching → Sound & subtitles → Subtitle style → In time with the speech)"))
        assertEquals(SettingsTarget(SettingsPage.ABOUT, "update", "Check for updates"), one("try again (Settings → Fix a problem & help → Check for updates)."))
        assertEquals(SettingsTarget(SettingsPage.APPEARANCE, "openLast", "When the app opens"), one("Change this in Settings → Look & start → When the app opens"))
    }

    @Test
    fun theWordsAfterASettingStayWords() {
        val text = "Settings → Look & start → Look → Classic: Live TV opens"
        val h = SettingsLinks.find(text).single()
        assertEquals("look", h.target.key)
        assertEquals("Settings → Look & start → Look", text.substring(h.start, h.end))
    }

    @Test
    fun twoHintsAndNoneThatIsNotOurs() {
        val both = SettingsLinks.find("Later: Settings → Playlists & channels → Add-ons, or Settings → Playlists & channels.")
        assertEquals(listOf(SettingsPage.ADDONS, SettingsPage.PLAYLISTS), both.map { it.target.page })
        // "and" after a name doesn't spoil it.
        assertEquals(2, SettingsLinks.find("Settings → Look & start and Settings → Watching → Player buttons").size)
        // The TV's own settings, and old names, aren't buttons.
        assertTrue(SettingsLinks.find("Allow it in the TV's Settings → Apps → Special app access").isEmpty())
        assertTrue(SettingsLinks.find("tap one in Settings → Profiles to change it").isEmpty())
        assertTrue(SettingsLinks.find("Settings → Playlists & TV guide").isEmpty())
    }

    @Test
    fun thePlayersWayBackIn() {
        val t = SettingsTarget(SettingsPage.SOUND, "online", "Online subtitles")
        assertEquals("SETTINGS:SOUND:online", t.encode())
        assertEquals(t, SettingsLinks.decode(t.encode()))
        assertEquals(SettingsTarget(SettingsPage.DEVICES, null, "Family & devices"), SettingsLinks.decode("SETTINGS:DEVICES"))
        assertNull(SettingsLinks.decode("SETTINGS:NOPE"))
    }

    /** Every hint written in the app reads to its end: a page renamed later would leave a hint pointing nowhere. */
    @Test
    fun everyHintInTheAppLeadsSomewhere() {
        val bad = mutableListOf<String>()
        var seen = 0
        sources().filter { it.name != "SettingsLinks.kt" }.forEach { f ->
            // Literals split over lines ("…in Settings → " + "Look & start…") read as one.
            val text = f.readText().replace("&amp;", "&").replace(Regex("\"\\s*\\+\\s*\"", RegexOption.MULTILINE), "")
            text.lines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) return@forEach
                var from = 0
                while (true) {
                    val at = line.indexOf("Settings → ", from)
                    if (at < 0) break
                    from = at + 1
                    val before = line.substring(0, at)
                    // A comment after the code, and Android's own settings, aren't the app's words.
                    val comment = before.indexOf("// ").takeIf { it >= 0 && before.substring(0, it).count { c -> c == '"' } % 2 == 0 }
                    if (comment != null || before.endsWith("TV's ")) continue
                    seen++
                    val rest = line.substring(at)
                    val h = SettingsLinks.find(rest).firstOrNull()
                    when {
                        h == null || h.start != 0 -> bad += "${f.name}: $rest"
                        // Stopped on a page with more names after it: a page or setting it doesn't know.
                        h.target.key == null && rest.startsWith(SettingsLinks.ARROW, h.end) -> bad += "${f.name}: $rest"
                    }
                }
            }
        }
        assertTrue("found only $seen hints", seen >= 20)
        println("SettingsLinksTest: $seen hints read")
        assertTrue("Hints that lead nowhere:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /** Each setting a hint can name has its row's focus key in SettingsScreen. */
    @Test
    fun everySettingNamedHasItsRow() {
        val screen = sources().first { it.name == "SettingsScreen.kt" }.readText()
        val missing = SettingsLinks.ROWS.values.flatten().map { it.second }.distinct()
            .filterNot { screen.contains("focusAt(\"$it\")") || screen.contains("hubAt(\"$it\")") }
        assertTrue("No row with focusAt for: $missing", missing.isEmpty())
    }

    private fun sources(): List<File> {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }
}
