package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Settings

/**
 * (8.77, the owner: the TV menu arranged like the phone's bar) The TV's top menu as an ordered list of what shows:
 * the sections and the tools, each look its own (`Settings.cinemaMenu` / `classicMenu`, this device's;
 * empty = the look's own menu). Settings always stays (it is the way back here). The menu draws the items in
 * this order: everything up to the last section in the sections' row (where the remote lands first), then the rest
 * after a thin line, as before.
 */
internal object TvMenu {
    const val HOME = "home"
    const val LIVE = "live"
    const val MOVIES = "movies"
    const val SERIES = "series"
    const val FAVORITES = "favorites"
    const val RECENT = "recent"
    const val SPORTS = "sports"
    const val SEARCH = "search"
    const val GUIDE = "guide"
    const val RECORDINGS = "recordings"
    const val DOWNLOADS = "downloads"
    const val NEWS = "news"
    const val UPDATE = "update"
    /** (8.92) The quick playlist switcher (shown with two playlists or more, or a playlist and Stremio). */
    const val PLAYLISTS = "playlists"
    const val SETTINGS = "settings"

    val ALL = listOf(HOME, LIVE, MOVIES, SERIES, FAVORITES, RECENT, PLAYLISTS, SPORTS, SEARCH, GUIDE, RECORDINGS, DOWNLOADS, NEWS, UPDATE, SETTINGS)

    private val SECTIONS = mapOf(
        HOME to Section.HOME, LIVE to Section.LIVE, MOVIES to Section.MOVIES,
        SERIES to Section.SERIES, FAVORITES to Section.FAVORITES, RECENT to Section.RECENT,
    )

    fun section(key: String): Section? = SECTIONS[key]

    /**
     * Each look's menu as it comes. (9.7, the owner OK'd it: 12 icons were too many) Recently watched, Recordings,
     * What's new and Update playlist are left out (Home's rows, Settings → Recordings & reminders, Settings → Help
     * and about, Settings → Playlists have them); "Arrange the menu" puts them back. Playlists and Downloads show
     * only when there is something behind them (two playlists or more, a download).
     */
    fun defaultFor(look: String): List<String> = when (look) {
        "classic" -> listOf(HOME, LIVE, GUIDE, MOVIES, SERIES, FAVORITES, PLAYLISTS, SEARCH, DOWNLOADS, SETTINGS)
        else -> listOf(HOME, LIVE, MOVIES, SERIES, FAVORITES, PLAYLISTS, SEARCH, GUIDE, DOWNLOADS, SETTINGS)
    }

    /** What shows, in order: known items once each, Settings always (at the end when it was left out). */
    fun of(saved: List<String>, look: String): List<String> {
        val known = saved.filter { it in ALL }.distinct().ifEmpty { defaultFor(look) }
        return if (SETTINGS in known) known else known + SETTINGS
    }

    fun saved(s: Settings, look: String): List<String> = when (look) {
        "classic" -> s.classicMenu
        else -> s.cinemaMenu
    }

    fun save(s: Settings, look: String, shown: List<String>): Settings {
        val kept = of(shown, look).let { if (it == defaultFor(look)) emptyList() else it }
        return when (look) {
            "classic" -> s.copy(classicMenu = kept)
            else -> s.copy(cinemaMenu = kept)
        }
    }

    /** The arranging window's list: what shows (in order), then what is left out (in the look's own order). */
    fun rows(shown: List<String>, look: String): List<String> =
        shown + (defaultFor(look) + ALL).distinct().filter { it !in shown }

    /** [key] moved one place up (−1) or down (+1) among what shows. */
    fun moved(shown: List<String>, key: String, by: Int): List<String> {
        val i = shown.indexOf(key)
        val j = i + by
        if (i < 0 || j < 0 || j >= shown.size) return shown
        return shown.toMutableList().also { it[i] = it[j]; it[j] = key }
    }

    /** [key] shown (at the end) or left out; Settings can't be left out. */
    fun toggled(shown: List<String>, key: String): List<String> = when {
        key == SETTINGS -> shown
        key in shown -> shown - key
        else -> shown + key
    }

    /**
     * (11.3) The Grid look's side menu, from what the menu along the top has ([shown], see [rememberTvMenu]): no Home (Grid
     * has none). Never arranged ([arranged] false): the lines it always had, in their order, then the rest that shows
     * (Playlists, Downloads). Arranged: the order chosen. [recordings]: Recordings can be used; it always has a line here.
     */
    fun gridItems(shown: List<String>, arranged: Boolean, recordings: Boolean): List<String> {
        val items = shown.filter { it != HOME }
        val all = if (recordings && RECORDINGS !in items) items + RECORDINGS else items
        return if (arranged) all else GRID_ORDER.filter { it in all } + all.filter { it !in GRID_ORDER }
    }

    private val GRID_ORDER = listOf(LIVE, GUIDE, MOVIES, SERIES, FAVORITES, RECORDINGS, SEARCH, SETTINGS)

    /** Where the sections' row ends: after the last section shown (0 = no section). */
    fun sectionsEnd(items: List<String>): Int = items.indexOfLast { it in SECTIONS } + 1

    fun label(key: String): String = when (key) {
        SPORTS -> "Sports"
        PLAYLISTS -> "Playlists"
        SEARCH -> "Search"
        GUIDE -> "TV guide"
        RECORDINGS -> "Recordings"
        DOWNLOADS -> "Downloads"
        NEWS -> "What's new"
        UPDATE -> "Update playlist"
        SETTINGS -> "Settings"
        else -> section(key)?.let { navLabel(it) } ?: key
    }
}

@Composable
internal fun tvMenuIcon(key: String): Painter {
    val section = TvMenu.section(key)
    if (section != null) return navIcon(section)
    return when (key) {
        TvMenu.SPORTS -> painterResource(R.drawable.ic_nav_sports)
        TvMenu.PLAYLISTS -> painterResource(R.drawable.ic_nav_playlists)
        TvMenu.SEARCH -> painterResource(R.drawable.ic_nav_search)
        TvMenu.GUIDE -> painterResource(R.drawable.ic_nav_guide)
        TvMenu.RECORDINGS -> painterResource(R.drawable.ic_pl_record)
        TvMenu.DOWNLOADS -> rememberVectorPainter(downloadIcon())
        TvMenu.NEWS -> rememberVectorPainter(Icons.Outlined.Notifications)
        TvMenu.UPDATE -> rememberVectorPainter(Icons.Outlined.Refresh)
        else -> rememberVectorPainter(Icons.Outlined.Settings)
    }
}

/** Screen tests: the arranging window over the page (opened by the menu, always on screen on a TV). */
internal var arrangeMenuForTest by mutableStateOf(false)

/** The look whose menu is drawn ("cinema" or "classic"). */
internal fun menuLookOf(s: Settings): String = BarTabs.lookOf(s.appLook)

/**
 * What the TV menu shows right now, in the order chosen: items with nothing behind them stay out (a section with
 * nothing in it, the guide without live channels, Recordings and Sports in the Kids profile, Downloads with none…).
 */
@Composable
internal fun rememberTvMenu(vm: LibraryViewModel, state: AppState): List<String> {
    val sections = rememberSections(vm, state)
    val hasLive = vm.index.live.isNotEmpty()
    val kids = vm.kidsActive
    val hasDownloads = !kids && rememberDownloads().isNotEmpty()
    val playlist = vm.playlist
    val several = switchable(state)
    val look = menuLookOf(state.settings)
    val saved = TvMenu.saved(state.settings, look)
    return remember(sections, hasLive, kids, hasDownloads, playlist != null, several, look, saved) {
        TvMenu.of(saved, look).filter { key ->
            val s = TvMenu.section(key)
            when {
                s != null -> s in sections
                key == TvMenu.SPORTS || key == TvMenu.RECORDINGS -> hasLive && !kids
                key == TvMenu.GUIDE -> hasLive
                key == TvMenu.DOWNLOADS -> hasDownloads
                key == TvMenu.NEWS -> !kids
                key == TvMenu.UPDATE -> playlist != null
                key == TvMenu.PLAYLISTS -> several && !kids
                else -> true
            }
        }
    }
}

/**
 * Settings → Look & start → "Arrange the menu" (TV): the menu's items as a list, top = left. OK on an item shows it
 * or leaves it out; ▲ ▼ beside it move it. Made for the remote (no dragging), and works by touch too.
 */
@Composable
fun ArrangeMenuDialog(vm: LibraryViewModel, state: AppState, onDismiss: () -> Unit) {
    val look = menuLookOf(state.settings)
    val shown = TvMenu.of(TvMenu.saved(state.settings, look), look)
    val rows = TvMenu.rows(shown, look)
    fun save(list: List<String>) = vm.updateSettings { TvMenu.save(it, look, list) }
    // The remote stays on the item (or its arrow) it moved, wherever that went.
    var focusKey by remember { mutableStateOf<Pair<String, Int>?>(TvMenu.HOME to 0) }
    val listState = rememberLazyListState()
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(620.dp)
                    .fillMaxHeight(0.92f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Ink2)
                    .border(1.dp, Hairline, RoundedCornerShape(18.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            ) {
                Text("Arrange the menu", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper)
                Spacer(Modifier.height(4.dp))
                Text(
                    "OK shows or hides an item; ▲ ▼ move it. The top of the list is the left of the menu. Settings always stays.",
                    fontFamily = Sans, fontSize = 13.sp, color = Muted,
                )
                Spacer(Modifier.height(12.dp))
                // The menu as it will look.
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Paper.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val end = TvMenu.sectionsEnd(shown)
                    shown.forEachIndexed { i, key ->
                        if (i == end && end > 0) Box(Modifier.width(1.dp).height(16.dp).background(Paper.copy(alpha = 0.3f)))
                        Icon(tvMenuIcon(key), contentDescription = null, tint = Paper, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(rows, key = { _, k -> k }) { i, key ->
                        val on = key in shown
                        val first = i == 0
                        val last = i == shown.size - 1
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArrangeMenuLine(
                                key, on,
                                focusHere = focusKey == key to 0,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (key != TvMenu.SETTINGS) {
                                    focusKey = key to 0
                                    save(TvMenu.toggled(shown, key))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            ArrangeArrow("▲", enabled = on && !first, focusHere = focusKey == key to -1) {
                                focusKey = key to -1
                                save(TvMenu.moved(shown, key, -1))
                            }
                            Spacer(Modifier.width(6.dp))
                            ArrangeArrow("▼", enabled = on && !last, focusHere = focusKey == key to 1) {
                                focusKey = key to 1
                                save(TvMenu.moved(shown, key, 1))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ArrangeMenuButton("Done", solid = true, onClick = onDismiss)
                    ArrangeMenuButton("Restore defaults") {
                        focusKey = TvMenu.HOME to 0
                        save(TvMenu.defaultFor(look))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrangeMenuLine(key: String, on: Boolean, focusHere: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(focusHere) { if (focusHere) runCatching { requester.requestFocus() } }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .height(44.dp)
            .focusRequester(requester)
            .focusRing(shape)
            .clip(shape)
            .background(if (on) Paper.copy(alpha = 0.07f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(tvMenuIcon(key), contentDescription = null, tint = if (on) Paper else Faint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(TvMenu.label(key), fontFamily = Sans, fontSize = 15.sp, color = if (on) Paper else Muted, modifier = Modifier.weight(1f), maxLines = 1)
        Text(
            when {
                key == TvMenu.SETTINGS -> "Always shown"
                on -> "Shown"
                else -> "Hidden"
            },
            fontFamily = Sans, fontSize = 13.sp, color = if (on) Signal else Faint,
        )
    }
}

@Composable
private fun ArrangeArrow(text: String, enabled: Boolean, focusHere: Boolean, onClick: () -> Unit) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(focusHere) { if (focusHere) runCatching { requester.requestFocus() } }
    Box(
        Modifier
            .size(44.dp)
            .focusRequester(requester)
            .focusRing(CircleShape)
            .clip(CircleShape)
            .background(Paper.copy(alpha = if (enabled) 0.1f else 0.03f))
            // (Still takes the remote when it can't move further: the remote isn't thrown elsewhere.)
            .clickable { if (enabled) onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 15.sp, color = if (enabled) Paper else Faint)
    }
}

@Composable
private fun ArrangeMenuButton(text: String, solid: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .height(42.dp)
            .focusRing(shape)
            .clip(shape)
            .background(if (solid) Paper else Paper.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (solid) Ink else Paper)
    }
}
