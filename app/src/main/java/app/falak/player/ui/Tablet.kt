package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Catchup
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GroupFolders
import app.falak.player.data.Program
import app.falak.player.record.RecState
import java.util.Date

/*
 * Tablets (12.0; the owner has an 11-inch one, saw the pictures and said yes): not a look of its own, the same look laid
 * out for the room there is. The app knows a tablet by itself (isTablet: Android says how wide the screen is), so there is
 * nothing to choose. The menu stays at the left with names, on every page; Live TV is the groups, their channels and the
 * one picked with what's next on it; a category of films is beside its posters; a series' episodes are beside its story;
 * Settings has its pages beside the open one. Turned upright, the picture goes on top.
 */

/** The pages a tablet keeps its menu beside, besides [SHELL_SCREENS]. */
internal val TABLET_SCREENS: Set<Screen> = setOf(Screen.GUIDE, Screen.DETAILS, Screen.SERIES, Screen.PERSON)

/** The tablet's menu: your picture, the pages with their names, Settings at the foot. */
@Composable
internal fun TabletRail(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val sections = rememberSections(vm, state)
    val screen = vm.screen
    val kids = vm.kidsActive
    val hasLive = vm.index.live.isNotEmpty()
    val searching = screen == Screen.LIBRARY && (cinemaSearchOpen || vm.query.isNotEmpty())
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    // (A film's page belongs to the section it was opened from.)
    val lit = if (!searching && (screen == Screen.LIBRARY || screen == Screen.DETAILS || screen == Screen.SERIES || screen == Screen.PERSON)) current else null
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    val news = !kids && state.notices.any { !it.read }
    Row(modifier.width(railWidth()).background(Ink2)) {
        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp)) { ProfileCorner(vm, state, 40.dp) }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                fun open(s: Section) {
                    cinemaSearchOpen = false
                    vm.openSection(s)
                }
                for (s in listOf(Section.HOME, Section.LIVE)) if (s in sections) RailItem(navIcon(s), navLabel(s), lit == s) { open(s) }
                if (hasLive && !kids) RailItem(painterResource(R.drawable.ic_nav_sports), "Sports", screen == Screen.SPORTS) { vm.openFromMenu(Screen.SPORTS) }
                for (s in listOf(Section.MOVIES, Section.SERIES, Section.FAVORITES)) if (s in sections) RailItem(navIcon(s), navLabel(s), lit == s) { open(s) }
                if (hasLive) RailItem(painterResource(R.drawable.ic_nav_guide), "TV guide", screen == Screen.GUIDE) { vm.openFromMenu(Screen.GUIDE) }
                RailItem(painterResource(R.drawable.ic_nav_search), "Search", searching) {
                    if (screen == Screen.LIBRARY) cinemaSearchOpen = true else vm.openSearch()
                }
            }
            // Recently watched, Recordings, Downloads, What's new, updating the playlist: as on a phone.
            RailItem(
                null, "More",
                lit == Section.RECENT || screen == Screen.MORE || screen == Screen.RECORDINGS || screen == Screen.DOWNLOADS || screen == Screen.NOTICES,
                dot = recordingNow || news,
            ) { vm.openFromMenu(Screen.MORE) }
            Spacer(Modifier.height(2.dp))
            RailItem(tvMenuIcon(TvMenu.SETTINGS), "Settings", screen in SETTINGS_SCREENS) { vm.openFromMenu(Screen.SETTINGS) }
            Spacer(Modifier.height(10.dp))
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
    }
}

/** One page of the menu: its icon and its name; the open one lit glass. [icon] null: the three dots of More. */
@Composable
private fun RailItem(icon: Painter?, label: String, selected: Boolean, dot: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tint = if (selected) Paper else Muted
    Column(
        Modifier
            .guideAnchor(label)
            .width(76.dp)
            .height(58.dp)
            .focusRing(shape)
            .clip(shape)
            .pickedLine(selected, shape)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp)) else MoreDots(tint, 23.dp)
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(7.dp).clip(CircleShape).background(Signal))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontFamily = Sans, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, fontSize = 12.sp, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Live TV on a tablet: the groups, the open group's channels and the channel picked: its picture, what's on, what can be done
 * with it and what's next. A tap on a channel shows it there, a second one (or Watch) opens it full screen. Upright: the
 * picture on top, the groups and channels under it.
 */
@Composable
internal fun TabletLive(
    vm: LibraryViewModel,
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    own: Map<String, List<Channel>>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onFind: (() -> Unit)?,
    title: String,
    count: Int,
    /** The channel shown at the side (the one tapped, else the one watched last or the first), and whether it was tapped. */
    shown: Channel?,
    number: Int,
    tapped: Boolean,
    epg: Map<String, List<Program>>,
    now: Long,
    livePreview: Boolean,
    isFav: Boolean,
    onWatch: () -> Unit,
    /** The channels of the open group (a list with its place, see LibraryScreen). */
    channels: @Composable (Modifier) -> Unit,
) {
    val screen = LocalConfiguration.current
    val side = screen.screenWidthDp >= 1000 && screen.screenWidthDp > screen.screenHeightDp
    // Opened full screen from here: no picture until another channel is picked.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(shown?.id) { opened = false }
    val watch = { opened = true; onWatch() }
    val active = (tapped || !onMobileData(LocalContext.current)) && !opened
    val column: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text("Live TV", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Paper, modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 10.dp))
            GroupColumn(
                groups, tree, total, favorites, selected, locked, onSelect, onOptions, { vm.screen = Screen.GROUPS },
                onFind = onFind,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                listState = vm.listState("groups|" + Section.LIVE.name),
                own = own,
            )
        }
    }
    val list: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(countLabel(count), style = Tabular.copy(fontSize = 14.sp), color = Faint, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
            }
            channels(Modifier.weight(1f).fillMaxWidth())
        }
    }
    if (side) {
        Row(Modifier.fillMaxSize()) {
            column(Modifier.width(210.dp).fillMaxHeight())
            Spacer(Modifier.width(14.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
            Spacer(Modifier.width(8.dp))
            list(Modifier.weight(0.42f).fillMaxHeight())
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(6.dp))
                TabletNow(vm, shown, number, epg, now, active, livePreview, isFav, watch, next = 12)
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            // (Half the height at most: a large picture, and the lists still in reach.)
            val wide = (screen.screenHeightDp.dp * 0.36f) * 16f / 9f
            Column(Modifier.align(Alignment.CenterHorizontally).width(minOf(wide, screen.screenWidthDp.dp - railWidth() - 32.dp))) {
                TabletNow(vm, shown, number, epg, now, active, livePreview, isFav, watch, next = 0)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
            Row(Modifier.weight(1f).fillMaxWidth()) {
                column(Modifier.width(220.dp).fillMaxHeight())
                Spacer(Modifier.width(10.dp))
                list(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** The channel picked: the picture and what's on (as a phone's, larger), its buttons, and the [next] programmes. */
@Composable
private fun TabletNow(
    vm: LibraryViewModel,
    ch: Channel?,
    number: Int,
    epg: Map<String, List<Program>>,
    now: Long,
    active: Boolean,
    livePreview: Boolean,
    isFav: Boolean,
    onWatch: () -> Unit,
    next: Int,
) {
    LivePeekHead(vm, ch, number, epg, now, active, livePreview, onWatch, Modifier.fillMaxWidth(), compact = true)
    if (ch == null) return
    val programs = epg[ch.epgKey]
    val current = Epg.current(programs, now)
    Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        PaperButton("Watch", Icons.Filled.PlayArrow, onClick = onWatch)
        if (current != null && Catchup.canReplay(ch, current, now)) {
            GlassButton(null, Icons.Filled.Refresh, label = "From the start") {
                vm.replay(ch, current, now)?.let { vm.autoPlay = listOf(it) to it }
            }
        }
        GlassIcon(painterResource(if (isFav) R.drawable.ic_pl_star else R.drawable.ic_pl_star_outline), if (isFav) "In Favorites" else "Favorite", tint = if (isFav) Amber else Paper) { vm.onStar(ch) }
        if (!vm.kidsActive) GlassIcon(painterResource(R.drawable.ic_pl_record), "Record") { vm.recordFor = ch }
        GlassButton(null, Icons.Outlined.DateRange, label = "TV guide") { vm.openFromMenu(Screen.GUIDE) }
    }
    if (next <= 0) return
    val coming = remember(Same(programs), now / 60_000L, next) { programs.orEmpty().filter { it.start >= (current?.stop ?: now) }.take(next) }
    if (coming.isEmpty()) return
    val times = rememberTimeFormat()
    Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 24.dp)) {
        Kicker("Next on this channel", color = Faint)
        Spacer(Modifier.height(4.dp))
        coming.forEach { prog ->
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(times.format(Date(prog.start)), style = Tabular.copy(fontSize = 13.sp), color = Muted, maxLines = 1, modifier = Modifier.width(78.dp))
                Text(prog.shownTitle, fontFamily = Sans, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val m = ((prog.stop - prog.start) / 60_000L).toInt()
                Text(if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min", style = Tabular.copy(fontSize = 13.sp), color = Faint, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
            }
            Rule()
        }
    }
}

/** A round glass button with one of our own icons. */
@Composable
internal fun GlassIcon(icon: Painter, label: String, tint: androidx.compose.ui.graphics.Color = Paper, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).focusRing(CircleShape).glass(CircleShape).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp)) }
}
