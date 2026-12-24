package app.falak.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * (8.99, the owner picked it after 8.98) Where a "Settings → Page → Setting" hint in the app's words leads:
 * the page, and the setting on it ([key]: its focus key in SettingsScreen's `focusAt`; null: the page itself).
 */
data class SettingsTarget(val page: SettingsPage, val key: String?, val label: String) {
    /** For the player's way back into the app (`leaveTo` → `navigate`). */
    fun encode(): String = "SETTINGS:" + page.name + (key?.let { ":$it" } ?: "")
}

/** One hint found in a text: where it is ([start] until [end]) and where it leads. */
data class SettingsHint(val start: Int, val end: Int, val target: SettingsTarget)

/**
 * Reads "Settings → …" hints. Each step after "Settings → " is a page's name (a page opened from another page
 * only after it), then at most one setting of that page; the words after the setting (a choice, say) stay words.
 * A hint whose first name isn't a page of Settings (the TV's own "Settings → Apps") isn't one.
 */
object SettingsLinks {
    const val ARROW = " → "
    private const val START = "Settings → "

    /** Pages by the names hints use (their titles, and the row that opens a page of its own). */
    private val PAGE_NAMES: List<Pair<String, SettingsPage>> =
        SettingsPage.entries.map { it.title to it } + ("Connection & troubleshooting" to SettingsPage.CONNECTION)

    /**
     * The settings a hint can name, on each page, with the focus key their row has in SettingsScreen. Keep these in
     * step with SettingsScreen (SettingsLinksTest checks that every hint in the app reads to its end).
     */
    val ROWS: Map<SettingsPage, List<Pair<String, String>>> = mapOf(
        SettingsPage.APPEARANCE to listOf(
            "Look" to "look",
            "Home rows" to "homeRows",
            "When the app opens" to "openLast",
            "Arrange tab bar" to "arrange",
            "Arrange the menu" to "arrange",
        ),
        SettingsPage.PLAYBACK to listOf(
            "Still watching?" to "stillWatching",
            "Ask “Still watching?”" to "stillWatching",
            "Skip intro and credits buttons" to "skips",
        ),
        SettingsPage.SOUND to listOf(
            "Sound timing" to "soundTiming",
            "Online subtitles" to "online",
        ),
        SettingsPage.SUBTITLE_STYLE to listOf(
            "In time with the speech" to "inTime",
        ),
        SettingsPage.CONNECTION to listOf(
            "Check the connection" to "first",
        ),
        SettingsPage.PLAYLISTS to listOf(
            "Clean channel names" to "cleanNames",
            "Show & hide groups" to "groups",
            "Guide sources" to "guideSources",
            "Add free guides by themselves" to "autoGuides",
            "Add an add-on" to "addons",
        ),
        SettingsPage.FAMILY to listOf(
            "Profiles" to "profiles",
            "Locked groups" to "locks",
        ),
        SettingsPage.DEVICES to listOf(
            "Save a backup file" to "backup",
            "Restore from a backup file" to "restore",
            "Your devices" to "devices",
            "Phone remote" to "remote",
        ),
        SettingsPage.ABOUT to listOf(
            "Check for updates" to "first",
            "Show the guide again" to "guide",
            "What changed in this version" to "changes",
        ),
    )

    /** Every hint in [text], in order. */
    fun find(text: String): List<SettingsHint> {
        val out = mutableListOf<SettingsHint>()
        var from = 0
        while (true) {
            val at = text.indexOf(START, from)
            if (at < 0) break
            val read = read(text, at + START.length)
            if (read != null) {
                out += SettingsHint(at, read.first, read.second)
                from = read.first
            } else {
                from = at + START.length
            }
        }
        return out
    }

    /** The hint starting with "Settings → " at the start of [path] ("Settings → Player → Connection"). */
    fun target(path: String): SettingsTarget? = read(path, if (path.startsWith(START)) START.length else 0)?.second

    /** The player's "SETTINGS:PAGE:key" back into a target (null: Settings' first page). */
    fun decode(where: String): SettingsTarget? {
        val parts = where.split(':')
        if (parts.firstOrNull() != "SETTINGS") return null
        val page = SettingsPage.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
        val key = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }
        val label = key?.let { k -> ROWS[page]?.firstOrNull { it.second == k }?.first } ?: page.title
        return SettingsTarget(page, key, label)
    }

    /** From [i]: the end of the names read, and where they lead; null when the first isn't a page. */
    private fun read(text: String, start: Int): Pair<Int, SettingsTarget>? {
        var i = start
        var page: SettingsPage? = null
        var key: String? = null
        var label = ""
        while (true) {
            val nextPage = PAGE_NAMES
                .filter { (_, p) -> if (page == null) p.parent == null else p.parent == page }
                .filter { (name, _) -> named(text, i, name) }
                .maxByOrNull { it.first.length }
            val row = page?.let { p -> ROWS[p].orEmpty().filter { named(text, i, it.first) }.maxByOrNull { it.first.length } }
            when {
                // The longer name wins ("Connection & troubleshooting" over a setting called "Connection").
                nextPage != null && (row == null || nextPage.first.length >= row.first.length) -> {
                    page = nextPage.second
                    label = nextPage.first
                    i += nextPage.first.length
                }
                row != null -> {
                    key = row.second
                    label = row.first
                    i += row.first.length
                    break
                }
                else -> break
            }
            if (!text.startsWith(ARROW, i)) break
            // A name must follow the arrow, or the arrow isn't part of the hint.
            val after = i + ARROW.length
            val more = PAGE_NAMES.any { (name, p) -> p.parent == page && named(text, after, name) } ||
                page?.let { ROWS[it] }.orEmpty().any { named(text, after, it.first) }
            if (!more) break
            i = after
        }
        val p = page ?: return null
        return i to SettingsTarget(p, key, label)
    }

    /** [name] is written at [i] as a whole name: not the start of a longer word or name. */
    private fun named(text: String, i: Int, name: String): Boolean {
        if (!text.startsWith(name, i)) return false
        val end = i + name.length
        if (end == text.length) return true
        val c = text[end]
        if (c.isLetterOrDigit() || c == '&' || c == '’' || c == '\'') return false
        // "Playlists & TV guide" (the page's old name) isn't "Playlists".
        return !text.startsWith(" & ", end)
    }
}

/**
 * A text with its "Settings → …" hints: the hints lit, and under the text a button for each that opens Settings on
 * that setting ([onOpen]; null: words only, e.g. inside Settings itself). OK on the remote or a tap presses it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HintText(
    text: String,
    onOpen: ((SettingsTarget) -> Unit)?,
    modifier: Modifier = Modifier,
    color: Color = Muted,
    fontSize: TextUnit = 14.sp,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    buttonModifier: Modifier = Modifier,
) {
    val hints = remember(text) { SettingsLinks.find(text) }
    val lit = Signal
    val shown = remember(text, hints, lit) {
        buildAnnotatedString {
            var at = 0
            hints.forEach { h ->
                append(text.substring(at, h.start))
                withStyle(SpanStyle(color = lit, fontWeight = FontWeight.Medium)) { append(text.substring(h.start, h.end)) }
                at = h.end
            }
            append(text.substring(at))
        }
    }
    val center = textAlign == TextAlign.Center
    Column(modifier, horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(shown, fontFamily = Sans, fontSize = fontSize, lineHeight = lineHeight, color = color, textAlign = textAlign)
        if (onOpen != null && hints.isNotEmpty()) {
            FlowRow(
                Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, if (center) Alignment.CenterHorizontally else Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                hints.map { it.target }.distinct().forEachIndexed { i, t ->
                    SettingsLinkButton(t, if (i == 0) buttonModifier else Modifier) { onOpen(t) }
                }
            }
        }
    }
}

/** A hint's button: "Open" and the setting's name. */
@Composable
fun SettingsLinkButton(target: SettingsTarget, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TagChip("Open " + target.label, selected = false, modifier = modifier, onClick = onClick)
}
