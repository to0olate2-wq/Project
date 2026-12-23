package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.GroupFolders
import app.falak.player.data.done
import kotlinx.coroutines.delay

/*
 * The Grid look on a TV (9.8; the owner: TiviMate's way of working "under another name", not the default; he saw the
 * pictures and said yes). Live TV opens on the guide (ClassicLive with `grid`: what's on at the left and the picture
 * at the right, the channels and their programmes under it); Left on a channel opens the groups over the page
 * ([GridGroupsPanel]), Left again the menu beside them ([GridMenuPanel]); Right or Back closes them. Films and Series
 * are the categories beside the posters (ClassicCategories); Left on the categories opens the menu. The pages have no
 * menu along the top (shellMode). Phones show Classic's pages.
 */

/** What is open over the Grid look's pages: nothing, the groups, or the menu (beside the groups on Live TV). */
internal enum class GridPanel { NONE, GROUPS, MENU }

/** Screen tests: a panel open over the page. */
internal var gridPanelForTest by mutableStateOf(GridPanel.NONE)

private val GRID_GROUPS_WIDTH = 300.dp
private val GRID_MENU_WIDTH = 200.dp

/** The groups over Live TV's guide: the list at the left, the page dimmed beside it. */
@Composable
internal fun GridGroupsPanel(
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    menuOpen: Boolean,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
    onMenu: () -> Unit,
    onClose: () -> Unit,
    menu: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onClose))
        Row(Modifier.fillMaxHeight()) {
            if (menuOpen) menu(Modifier.width(GRID_MENU_WIDTH).fillMaxHeight())
            Column(
                Modifier
                    .width(GRID_GROUPS_WIDTH)
                    .fillMaxHeight()
                    .background(Ink2)
                    .padding(start = 16.dp, end = 12.dp, top = 24.dp, bottom = 12.dp)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { if (!menuOpen) onMenu(); !menuOpen }
                            Key.DirectionRight -> { onClose(); true }
                            else -> false
                        }
                    },
            ) {
                Text("Groups", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Paper, modifier = Modifier.padding(start = 10.dp, bottom = 10.dp))
                GroupColumn(
                    groups, tree, total, favorites, selected, locked,
                    onSelect = { g -> onSelect(g); onClose() },
                    onOptions = onOptions,
                    onManage = onManage,
                    onFind = null,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    takeFocus = !menuOpen,
                )
            }
        }
    }
}

/** The menu at the left edge: the profile, the pages, then Settings. Right goes back to what it opened from. */
@Composable
internal fun GridMenuPanel(vm: LibraryViewModel, state: AppState, modifier: Modifier, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { first.requestFocus() }
    }
    val sections = rememberSections(vm, state)
    val hasLive = vm.index.live.isNotEmpty()
    val kids = vm.kidsActive
    fun go(action: () -> Unit) {
        onClose()
        action()
    }
    Column(
        modifier
            .background(Ink)
            .padding(horizontal = 12.dp, vertical = 22.dp)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { onClose(); true } else false
            },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.padding(start = 6.dp, bottom = 14.dp)) { ProfileCorner(vm, state, 34.dp, named = true) }
        val items = buildList<Triple<String, @Composable () -> Painter, () -> Unit>> {
            if (Section.LIVE in sections) add(Triple("TV", { painterResource(R.drawable.ic_nav_live) }, { vm.openSection(Section.LIVE, remote = true) }))
            if (hasLive) add(Triple("TV guide", { painterResource(R.drawable.ic_nav_guide) }, { vm.openFromMenu(Screen.GUIDE) }))
            if (Section.MOVIES in sections) add(Triple("Films", { painterResource(R.drawable.ic_nav_films) }, { vm.openSection(Section.MOVIES, remote = true) }))
            if (Section.SERIES in sections) add(Triple("Series", { painterResource(R.drawable.ic_nav_series) }, { vm.openSection(Section.SERIES, remote = true) }))
            if (Section.FAVORITES in sections) add(Triple("Favorites", { painterResource(R.drawable.ic_nav_favorites) }, { vm.openSection(Section.FAVORITES, remote = true) }))
            if (hasLive && !kids) add(Triple("Recordings", { painterResource(R.drawable.ic_pl_record) }, { vm.openFromMenu(Screen.RECORDINGS) }))
            add(Triple("Search", { painterResource(R.drawable.ic_nav_search) }, { vm.openSearch() }))
            if (!kids) add(Triple("Settings", { rememberVectorPainter(Icons.Outlined.Settings) }, { vm.openFromMenu(Screen.SETTINGS) }))
        }
        items.forEachIndexed { i, (label, icon, action) ->
            GridMenuLine(icon(), label, if (i == 0) Modifier.focusRequester(first) else Modifier) { go(action) }
        }
    }
}

@Composable
private fun GridMenuLine(icon: Painter, label: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .guideAnchor(label)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) Paper else Color.Transparent, shape)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) Ink else Paper
        Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * (10.5, the owner: Grid's Films and Series) Above the posters: the title the remote is on (or the first), its year,
 * kind, length and rating, how much is left when it was started, and its story once the remote rests on it
 * ([VodInfo] read after 0.4 s, as Classic's film pane). [trailing] = the count and the sort menu.
 */
@Composable
internal fun GridTitleHead(
    vm: LibraryViewModel,
    ch: Channel,
    watch: app.falak.player.data.Watch?,
    kicker: String,
    series: Boolean,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    LaunchedEffect(ch.id) {
        delay(400)
        vm.loadHeroArt(listOf(ch), series = series)
    }
    val info = vm.heroInfo[ch.id]
    Row(modifier.fillMaxWidth().height(GRID_HEAD), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(kicker.uppercase(), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Signal, maxLines = 1)
            Text(
                ch.name, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Paper, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
            val left = watch?.takeIf { it.dur > 0 && it.pos > 0 && !it.done }?.let { ((it.dur - it.pos) / 60_000L).coerceAtLeast(1) }
            val rating = info?.rating?.takeIf { it.isNotBlank() && it != "0" } ?: ch.rating.takeIf { it.isNotBlank() && it != "0" }
            // (11.1) The short facts first: a long group's name ("TOP MOVIES 4K …") cut the rating and the time left off.
            val meta = listOfNotNull(
                rating?.let { "★ ${it.take(3)}" },
                left?.let { "$it min left" },
                info?.year?.takeIf { it.isNotBlank() }?.take(4),
                info?.duration?.takeIf { it.isNotBlank() },
                info?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',')?.trim() ?: ch.group.takeIf { it.isNotBlank() && !it.startsWith("\u0000") },
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, fontFamily = Sans, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            val plot = info?.plot.orEmpty()
            if (plot.isNotBlank()) {
                Text(plot, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = Faint, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
        trailing()
    }
}

/** (10.5) The height of [GridTitleHead]: the same whatever the title, so the posters never move. */
internal val GRID_HEAD = 112.dp
