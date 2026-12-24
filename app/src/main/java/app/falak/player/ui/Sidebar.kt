package app.falak.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import app.falak.player.data.mine
import app.falak.player.data.AppState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Playlist
import app.falak.player.data.Program
import app.falak.player.data.SourceType
import app.falak.player.data.Watch
import app.falak.player.data.progressKey
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.FlowRow

/*
 * The "Sidebar" look (Settings → Appearance → Look): a side menu instead of tabs, a search bar on
 * top, big "Continue watching" cards, and every section as a grid with filter chips and counts.
 * It changes only the frame and the cards; the lists, search, groups and focus logic are the same
 * as in the classic look, which stays one tap away in Settings.
 */

/** The filter chip that shows only favorites of the open section (not a real group name). */
const val FAV_FILTER = "\u0000favorites"

/** (8.71) Live TV's group of the channels with catch-up (made in LibraryScreen, not a provider's group). */
const val REPLAY_GROUP = "\u27F2 Replay"

/** (10.5) The Grid look's first categories of Films and Series (made in LibraryScreen, not a provider's groups). */
const val CONTINUE_GROUP = "\u25B6 Continue watching"
const val RECENT_GROUP = "\u2726 Recently added"

/** (11.3) The rows Cinema has on its pages, as groups in the looks whose Films, Series and Live TV are lists of groups. */
const val TOP_GROUP = "\u2726 Top 10"
const val POPULAR_GROUP = "\u2726 Popular now"
const val BECAUSE_GROUP = "\u2726 Because you watched"
const val COLLECTIONS_GROUP = "\u2726 Collections"
const val RECENT_LIVE_GROUP = "\u2726 Recently watched"
const val SPORTS_GROUP = "\u2726 Sports today"
const val FILMS_NOW_GROUP = "\u2726 Films on now"
const val OFTEN_GROUP = "\u2726 Often on at this time"

/** Every group of the app's own making (see [isOwnGroup]): there is nothing to arrange, pin or lock in them. */
internal val OWN_GROUPS = setOf(
    REPLAY_GROUP, CONTINUE_GROUP, RECENT_GROUP, TOP_GROUP, POPULAR_GROUP, BECAUSE_GROUP, COLLECTIONS_GROUP,
    RECENT_LIVE_GROUP, SPORTS_GROUP, FILMS_NOW_GROUP, OFTEN_GROUP,
)

/** Every film (or series) of the section as a grid: "All" picked on the Films or Series page. */
const val ALL_FILTER = "\u0000all"

/** Poster cards show their group, rating and picture quality under the title (Sidebar look). */
val LocalCardDetails = staticCompositionLocalOf { false }

/** "4K" / "FHD" / "HD" when the name or group says so. */
private val TAG_4K = Regex("(?i)\\b(4k|uhd|2160p?|3840p?)\\b")
private val TAG_FHD = Regex("(?i)\\b(fhd|1080p?)\\b")
private val TAG_HD = Regex("(?i)\\b(hd|720p?)\\b")

/** (8.81) Each name and group worked out once ("" = no mark): the patterns were made again on every card shown. */
private val qualityMemo = java.util.concurrent.ConcurrentHashMap<String, String>()

fun qualityTag(ch: Channel): String? {
    ch.tidyQuality?.let { return it }
    val s = ch.name + " " + ch.group
    qualityMemo[s]?.let { return it.ifEmpty { null } }
    val tag = when {
        TAG_4K.containsMatchIn(s) -> "4K"
        TAG_FHD.containsMatchIn(s) -> "FHD"
        TAG_HD.containsMatchIn(s) -> "HD"
        else -> null
    }
    if (qualityMemo.size > 20_000) qualityMemo.clear()
    qualityMemo[s] = tag.orEmpty()
    return tag
}

fun countLabel(n: Int): String = String.format(java.util.Locale.US, "%,d", n)

// ---------- the frame: top bar and page (the menu around it is the app's, see AppShell) ----------

@Composable
fun SidebarFrame(
    vm: LibraryViewModel,
    state: AppState,
    p: Playlist,
    section: Section,
    /** The Films or Series front page, when it is the one open (see [MarqueeStage]). */
    landing: Section?,
    excluded: Set<String>,
    /** There are downloads: a button for their page in the top bar. */
    hasDownloads: Boolean = false,
    body: @Composable (Modifier) -> Unit,
) {
    val tv = isTv()
    val index = vm.index
    val hasGuide = index.live.isNotEmpty()
    val shell = LocalShell.current
    // The Cinema look on a TV: the menu along the top has the sections and the tools, so this
    // page's own bar is only drawn for searching (opened from the menu's Search).
    val topMenu = shell == ShellMode.TOP
    // (10.7, the owner) A phone's top bar has the same circles upright and on its side (there your picture is on the
    // rail with the tabs, and the guide, the bell and the search stay on the right).
    val phoneSide = shell == ShellMode.RAIL && isPhone()
    val phoneBar = shell == ShellMode.BAR || phoneSide
    // (9.8) The Grid look's lists on a TV have no menu along the top and no bar of their own either (Grid.kt): the
    // bar only while searching, as under the top menu.
    val gridTv = tv && isGrid() && shell == ShellMode.NONE
    val bare = topMenu || gridTv
    val searching = bare && (cinemaSearchOpen || vm.query.isNotEmpty())
    BackHandler(enabled = bare && cinemaSearchOpen && vm.query.isEmpty()) { cinemaSearchOpen = false }
    // TV: the page's name (a greeting on Home) at the top left; the search is a box beside it.
    val title = if (!tv) null else when {
        bare -> "Search"
        vm.query.isNotEmpty() -> "Search"
        section == Section.HOME -> greeting()
        else -> navLabel(section)
    }
    val subtitle = if (!tv || bare || vm.query.isNotEmpty()) null else when (val g = vm.group) {
        null, ALL_FILTER -> null
        FAV_FILTER -> "Favorites"
        else -> g
    }
    CompositionLocalProvider(LocalCardDetails provides true) {
        // The Films and Series pages' picture goes behind the top bar too.
        // (While the Cinema look's search box is open the page has no picture: it would sit under the box.)
        MarqueeStage(vm, if (searching) null else landing, excluded, Modifier.fillMaxSize()) {
            // (9.5) TV: the page's own 4 dp inside make the safe area's 48 dp.
            Column(Modifier.fillMaxSize().padding(horizontal = if (tv) TV_SAFE_SIDE - 4.dp else 16.dp).padding(top = if (topMenu) TOP_MENU_HEIGHT else if (gridTv) TV_SAFE_TOP else 0.dp)) {
                // Phones (8.38): the bar slides away while the page is scrolled down ([Chrome]), never
                // while something is typed in it.
                val chrome = LocalChrome.current
                androidx.compose.animation.AnimatedVisibility(
                    visible = chrome == null || !chrome.hidden || vm.query.isNotEmpty() || vm.searchFocused,
                    enter = androidx.compose.animation.expandVertically(),
                    exit = androidx.compose.animation.shrinkVertically(),
                ) {
                if (!bare || searching) SidebarTopBar(
                    query = vm.query,
                    scope = section.label,
                    onQuery = { vm.query = it },
                    onMenu = null,
                    // The rail has the guide; the bottom bar hasn't.
                    hasGuide = hasGuide && (shell != ShellMode.RAIL || phoneSide) && !topMenu,
                    loading = vm.loading,
                    onGuide = { vm.screen = Screen.GUIDE },
                    onRefresh = { vm.open(p, refresh = true) },
                    unread = state.notices.count { !it.read },
                    onNotices = { vm.screen = Screen.NOTICES },
                    // (Phones with the bottom bar: Downloads is under More.)
                    onDownloads = if (hasDownloads && !phoneBar) ({ vm.screen = Screen.DOWNLOADS }) else null,
                    // (8.75) Phones with the bottom bar have the profile's picture on the left instead.
                    profileButton = if (vm.profilesWanted(state) && !phoneBar) {
                        { ProfileButton(state, vm.kidsActive) { vm.choosingProfile = true } }
                    } else {
                        null
                    },
                    kids = vm.kidsActive,
                    onSearchFocus = { vm.searchFocused = it },
                    voiceLang = VoiceSearch.language(state.settings.voiceLang),
                    onVoiceLang = { vm.switchVoiceLanguage() },
                    title = title,
                    subtitle = subtitle,
                    brand = phoneBar,
                    corner = { if (!phoneSide) ProfileCorner(vm, state, 34.dp, named = title == null) },
                    tools = !bare,
                    // Opened from the menu: the box takes the remote, ready to type in.
                    focusSearch = bare && cinemaSearchOpen,
                    searchAsked = vm.searchAsked,
                )
                }
                body(Modifier.fillMaxSize())
            }
        }
    }
}

// ---------- slim side rail (TV, tablets, phones on their side) ----------

@Composable
internal fun railWidth(): Dp = if (isTv()) 76.dp else 64.dp

/**
 * Icons only, so the page gets the width: the sections in the middle, then the guide and
 * Recordings; the playlist and Settings at the bottom. Where you are is orange with a mark at the
 * edge; the one the remote is on turns white. TV: while the remote is on the rail it opens over
 * the page's edge with each icon's name (the page itself doesn't move).
 */
@Composable
fun SideRail(
    sections: List<Section>,
    /** The section open (null: a page such as Settings is open instead). */
    selected: Section?,
    hasGuide: Boolean,
    onSelect: (Section) -> Unit,
    onGuide: () -> Unit,
    onPlaylists: (() -> Unit)?,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    settingsOpen: Boolean = false,
    /** The Recordings page (null: no button, e.g. no live channels or the Kids profile). */
    onRecordings: (() -> Unit)? = null,
    recordingsOpen: Boolean = false,
    /** Something is being recorded: a red dot on Recordings. */
    recordingNow: Boolean = false,
    /** The Add-ons page (null: no button: the Play version, or the Kids profile). */
    onAddons: (() -> Unit)? = null,
    addonsOpen: Boolean = false,
) {
    val tv = isTv()
    val closed = railWidth()
    // 8.61 (the owner picked "icons only"): the rail no longer opens over the page with the names; on a TV the
    // name of the icon under the remote shows as a small label beside it, and a section opens when the remote
    // rests on it after Up / Down (never when the focus only lands on the rail).
    val open = false
    Row(modifier.width(closed).background(Ink2).notesUpDown()) {
        // Short screens (a phone on its side): the icons shrink so every one stays in view.
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val slots = sections.size + (if (hasGuide) 1 else 0) + (if (onRecordings != null) 1 else 0) + (if (onAddons != null) 1 else 0) + (if (onPlaylists != null) 2 else 1)
            val fixed = (if (tv) 20 + 32 + 14 + 16 else 14 + 28 + 10 + 10) + 9
            // A phone on its side: closer together and a little smaller, so all of them fit.
            val gap = if (maxHeight < 480.dp) 4.dp else 6.dp
            val fit = (maxHeight - fixed.dp - gap * (slots + 1)) / slots
            // (24 dp at the least on phones: with every section, Add-ons included, a phone on its side has 11.)
            val box = fit.coerceIn(if (tv) 32.dp else 24.dp, if (tv) 46.dp else 44.dp)
            // Everything keeps its place from the left edge, so nothing moves when the rail opens.
            val brand = if (tv) 32.dp else 28.dp
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(if (tv) 20.dp else 14.dp))
                Box(Modifier.padding(start = (closed - brand) / 2)) { BrandMark(brand) }
                Spacer(Modifier.height(if (tv) 14.dp else 10.dp))
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                ) {
                    sections.forEach { s -> RailIcon(navIcon(s), navLabel(s), s == selected, box, closed, open, opensOnRest = tv) { onSelect(s) } }
                    if (hasGuide) RailIcon(rememberVectorPainter(Icons.Outlined.DateRange), "TV guide", false, box, closed, open, onClick = onGuide)
                    if (onRecordings != null) {
                        RailIcon(painterResource(R.drawable.ic_pl_record), "Recordings", recordingsOpen, box, closed, open, dot = recordingNow, onClick = onRecordings)
                    }
                    if (onAddons != null) RailIcon(painterResource(R.drawable.ic_nav_addons), "Add-ons", addonsOpen, box, closed, open, onClick = onAddons)
                }
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    // A short rule sets the playlist and Settings apart from the sections.
                    Box(Modifier.padding(start = (closed - 24.dp) / 2, top = 4.dp, bottom = 4.dp).width(24.dp).height(1.dp).background(Hairline))
                    if (onPlaylists != null) RailIcon(painterResource(R.drawable.ic_nav_playlists), "Playlists", false, box, closed, open, onClick = onPlaylists)
                    RailIcon(rememberVectorPainter(Icons.Outlined.Settings), "Settings", settingsOpen, box, closed, open, onClick = onSettings)
                }
                Spacer(Modifier.height(if (tv) 16.dp else 10.dp))
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
    }
}

/** The rail's width on a TV while the remote is on it (icons with their names). */
private val RAIL_OPEN = 212.dp

/**
 * One button of the rail: a square icon ([closedWidth] wide rail), or with the rail [open] the
 * icon and its name. Closed, the name is only read out by TalkBack.
 */
@Composable
private fun RailIcon(
    icon: Painter,
    label: String,
    selected: Boolean,
    box: Dp,
    closedWidth: Dp,
    open: Boolean,
    dot: Boolean = false,
    /** A section (TV): opens when the remote rests on it after Up / Down. */
    opensOnRest: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val tv = isTv()
    val shape = RoundedCornerShape(box * 0.3f)
    val bg by animateColorAsState(
        when {
            focused -> Paper
            selected -> Signal.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        tween(150),
        label = "railIconBg",
    )
    val tint = when {
        focused -> Ink
        selected -> Signal
        else -> Muted
    }
    val side = (closedWidth - box) / 2
    // (Where the guide points at it: the icon's square at the rail's edge.)
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(start = side).size(box).guideAnchor(label))
        // The section you're in: a short orange mark on the rail's edge.
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(Signal),
            )
        }
        Row(
            Modifier
                .padding(start = side)
                // (Always a width, never a different kind of size: the button keeps the remote's focus as the rail opens.)
                .width(if (open) RAIL_OPEN - side * 2 else box)
                .height(box)
                .onFocusChanged { focused = it.isFocused }
                .openOnRest(opensOnRest && !selected, moved = NavKeys::upDown, onOpen = onClick)
                .clip(shape)
                .background(bg)
                // TalkBack says which page is open.
                .semantics { this.selected = selected }
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(box), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size((box * 0.52f).coerceIn(18.dp, 24.dp)))
                if (dot) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = box * 0.2f, end = box * 0.2f)
                            .size(7.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Signal),
                    )
                }
            }
            // (8.63, the owner: no names beside the icons; TalkBack still reads them.)
            if (open) {
                Text(
                    label,
                    fontFamily = Sans,
                    fontSize = 15.sp,
                    fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                    color = when {
                        focused -> Ink
                        selected -> Paper
                        else -> Muted
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                )
            }
        }
    }
}

// ---------- menu items (the rail, the player's Menu) ----------

@Composable
internal fun navIcon(s: Section): Painter = when (s) {
    Section.HOME -> painterResource(R.drawable.ic_nav_home)
    Section.LIVE -> painterResource(R.drawable.ic_nav_live)
    Section.MOVIES -> painterResource(R.drawable.ic_nav_films)
    Section.SERIES -> painterResource(R.drawable.ic_nav_series)
    Section.FAVORITES -> painterResource(R.drawable.ic_nav_favorites)
    Section.RECENT -> painterResource(R.drawable.ic_nav_recent)
}

internal fun navLabel(s: Section): String = if (s == Section.LIVE) "Live TV" else s.label

@Composable
internal fun NavItem(
    icon: Painter,
    label: String,
    count: Int?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bg by animateColorAsState(if (selected) Ink3 else Color.Transparent, tween(180), label = "navBg")
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .focusRing(shape)
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Signal else Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            fontFamily = Sans,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Paper else Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null && count > 0) {
            Text(countLabel(count), style = Tabular.copy(fontSize = 11.sp), color = Faint)
        }
    }
}

// ---------- top bar ----------

@Composable
fun SidebarTopBar(
    query: String,
    scope: String,
    onQuery: (String) -> Unit,
    onMenu: (() -> Unit)?,
    hasGuide: Boolean,
    loading: Boolean,
    onGuide: () -> Unit,
    onRefresh: () -> Unit,
    unread: Int = 0,
    onNotices: () -> Unit = {},
    /** Who's watching (when there are profiles). */
    profileButton: (@Composable () -> Unit)? = null,
    kids: Boolean = false,
    /** The search box gained or lost the focus. */
    onSearchFocus: (Boolean) -> Unit = {},
    /** Voice search's language ("ar" / "en"), and switching it. */
    voiceLang: String = "en",
    onVoiceLang: () -> Unit = {},
    /** The Downloads page, when there are downloads. */
    onDownloads: (() -> Unit)? = null,
    /** TV: the page's name at the left (the search box then sits beside it, narrower). */
    title: String? = null,
    subtitle: String? = null,
    /** Phones with the bottom bar: the app's mark at the left ([corner] in its place when given: 8.75). */
    brand: Boolean = false,
    corner: (@Composable () -> Unit)? = null,
    /** The buttons at the right (off where the menu along the top has them: the Cinema look on a TV). */
    tools: Boolean = true,
    /** The search box takes the focus when this turns true. */
    focusSearch: Boolean = false,
    /** The search shortcut (8.40): a new number = take the cursor. */
    searchAsked: Int = 0,
) {
    val tv = isTv()
    val searchFocus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Phones with the bottom bar (8.56, "C"): the box folds into a see-through magnifier until it is asked for.
    val folding = brand && !tv
    var open by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    val folded = folding && !open && query.isEmpty()
    // TV (8.63; the emulator check: Classic opened on Home with the remote in the box and the keyboard up): the
    // box is a button for the remote; OK (or a search asked for) puts the cursor in it and brings the keyboard.
    // Passing over it never opens the keyboard.
    var typing by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    LaunchedEffect(typing) {
        if (tv && typing) {
            delay(40)
            runCatching { searchFocus.requestFocus() }
        }
    }
    // (10.9) Back from a film found by the search: the results have the remote, not the box (nor the keyboard).
    val results = remember { booleanArrayOf(query.isNotEmpty()) }
    LaunchedEffect(focusSearch, searchAsked) {
        val back = results[0]
        results[0] = false
        if (!back && (focusSearch || searchAsked > 0)) {
            open = true
            typing = true
            delay(120)
            runCatching { searchFocus.requestFocus() }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = if (tv && tools) 18.dp else if (tv) 4.dp else 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onMenu != null) {
            IconButton(onClick = onMenu, modifier = Modifier.padding(end = 4.dp)) {
                Icon(Icons.Outlined.Menu, contentDescription = "Menu", tint = Paper)
            }
        }
        // (10.2, the audit: on a 320 dp phone the bell and the refresh button went off the screen) the picture and
        // the playlist's name take only the room the buttons leave; the name is cut first.
        val cornerFills = brand && folded && title == null
        // (11.1) A narrow phone (or large text): while searching, the box has the picture's and the name's room too (it
        // was too short to show what was typed).
        val narrow = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } < 400f
        if (brand && (cornerFills || !narrow || folded)) {
            Box(if (cornerFills) Modifier.weight(1f) else Modifier, contentAlignment = Alignment.CenterStart) {
                if (corner != null) corner() else BrandMark(28.dp)
            }
            if (!cornerFills) Spacer(Modifier.width(10.dp))
        }
        // TV with the menu along the top (8.51): the box right beside "Search", on the left, above the
        // results, so Down from it lands on the first result (from the right it reached "See all").
        val boxLeft = tv && !tools && title != null
        if (title != null) {
            Column((if (boxLeft) Modifier else Modifier.weight(1f)).padding(end = if (boxLeft) 24.dp else 16.dp)) {
                Text(title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val shape = RoundedCornerShape(12.dp)
        // (10.4, the audit: the circles touched each other) 8 dp between them, and the buttons keep their 40 dp (Material's
        // 48 dp touch size had widened them so they overlapped; 40 dp is still easy to tap).
        val glassTool = if (folding) Modifier.padding(start = 8.dp).size(40.dp).glass(CircleShape) else Modifier
        if (folded) {
            if (!cornerFills) Spacer(Modifier.weight(1f))
            CompositionLocalProvider(androidx.compose.material3.LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified) { IconButton(
                onClick = {
                    open = true
                    hadFocus = false
                },
                modifier = Modifier.guideAnchor("Search").size(40.dp).glass(CircleShape),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = "Search", tint = Paper, modifier = Modifier.size(20.dp))
            } }
        } else Row(
            // Takes the free width up to a comfortable 560 dp; the buttons stay at the far right.
            // With a title beside it (TV): a narrower box.
            (if (boxLeft) Modifier.weight(1f, fill = false).widthIn(min = 360.dp, max = 640.dp) else if (title != null) Modifier.width(330.dp) else Modifier.weight(1f).widthIn(max = 560.dp))
                .guideAnchor("Search")
                .then(if (tv && !typing) Modifier.focusRing(shape).clickable { typing = true } else Modifier)
                .panel(shape)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = Faint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (query.isEmpty()) {
                    Text(
                        if (scope == "Home") "Search channels, films and series" else "Search ${scope.lowercase()}",
                        color = Faint,
                        fontFamily = Sans,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    // The keyboard's Search key (8.51): the keyboard goes and the remote moves to the results.
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                        keyboard?.hide()
                        if (tv) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
                    }),
                    textStyle = TextStyle(color = Paper, fontFamily = Sans, fontSize = 14.sp),
                    cursorBrush = SolidColor(Signal),
                    modifier = Modifier.fillMaxWidth()
                        .focusProperties { canFocus = !tv || typing }
                        .focusRequester(searchFocus).onFocusChanged {
                        onSearchFocus(it.isFocused)
                        // TV: once the cursor leaves the box, it is a button again.
                        if (tv) {
                            if (it.isFocused) fieldFocused = true else if (fieldFocused) { fieldFocused = false; typing = false }
                        }
                        // (Phones, 8.56) Left empty: it folds back into the magnifier.
                        if (it.isFocused) hadFocus = true else if (hadFocus && folding) open = false
                    },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
            // The microphone while the box is empty (typed text keeps the room).
            if (query.isEmpty()) LocalVoiceSearch.current?.let { speak -> VoiceButtons(voiceLang, speak, onVoiceLang) }
        }
        // Opened from the magnifier: the cursor goes straight in.
        if (folding && open) LaunchedEffect(Unit) {
            delay(60)
            runCatching { searchFocus.requestFocus() }
        }
        if (tools) CompositionLocalProvider(
            androidx.compose.material3.LocalMinimumInteractiveComponentSize provides
                if (folding) androidx.compose.ui.unit.Dp.Unspecified else androidx.compose.material3.LocalMinimumInteractiveComponentSize.current,
        ) { Row(Modifier.padding(start = if (folding) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tv) Clock(Modifier.padding(horizontal = 8.dp))
            val small = if (folding) Modifier.size(20.dp) else Modifier
            if (hasGuide) {
                IconButton(onClick = onGuide, modifier = Modifier.guideAnchor("TV guide").then(glassTool)) { Icon(Icons.Outlined.DateRange, contentDescription = "TV guide", tint = Paper, modifier = small) }
            }
            profileButton?.invoke()
            if (onDownloads != null) {
                IconButton(onClick = onDownloads, modifier = glassTool) { Icon(downloadIcon(), contentDescription = "Downloads", tint = Paper, modifier = small) }
            }
            if (!kids) NoticeBell(unread, glassTool, onNotices)
            // (10.5, the owner: some places are crowded) a phone's top bar keeps search, the guide and What's new;
            // updating the playlist by hand (rarely needed: it updates by itself) is in More.
            if (!folding) {
                IconButton(onClick = onRefresh, enabled = !loading, modifier = glassTool) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh playlist", tint = Paper, modifier = small)
                }
            }
        } }
    }
}

// ---------- section header, sort, view, filters ----------

@Composable
fun SectionHead(
    title: String,
    count: Int,
    unit: String,
    sorts: List<Sort>,
    sort: Sort,
    onSort: (Sort) -> Unit,
    grid: Boolean?,
    onGrid: (Boolean) -> Unit,
) {
    val tv = isTv()
    // (11.1) On a narrow phone (or with large text) the order and the view go on a line of their own: beside them the
    // page's name had no room left and showed as "…".
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                fontFamily = Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (tv) 26.sp else 22.sp,
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "${countLabel(count)} $unit",
                style = Tabular.copy(fontSize = 12.sp),
                color = Muted,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.background(Ink3, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
            if (sorts.size > 1) SortMenu(sorts, sort, onSort)
            if (grid != null) {
                Spacer(Modifier.width(8.dp))
                ViewToggle(grid, onGrid)
            }
        }
    }
}

@Composable
internal fun SortMenu(sorts: List<Sort>, sort: Sort, onSort: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box {
        Row(
            Modifier
                .focusRing(shape)
                .clip(shape)
                .border(1.dp, Hairline, shape)
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = "Sort", tint = Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            if (isTv()) {
                Text("Sort", fontFamily = Sans, fontSize = 12.sp, color = Faint)
                Spacer(Modifier.width(6.dp))
            }
            Text(sort.label, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Paper, maxLines = 1)
            Text("  ▾", fontSize = 11.sp, color = Muted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sorts.forEach { s ->
                DropdownMenuItem(
                    text = { Text(s.label, fontWeight = if (s == sort) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = {
                        onSort(s)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ViewToggle(grid: Boolean, onGrid: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(Modifier.border(1.dp, Hairline, shape).padding(3.dp)) {
        listOf(true to R.drawable.ic_view_grid, false to R.drawable.ic_view_list).forEach { (g, icon) ->
            val sel = g == grid
            val inner = RoundedCornerShape(7.dp)
            Box(
                Modifier
                    .size(34.dp, 30.dp)
                    .focusRing(inner)
                    .clip(inner)
                    .background(if (sel) Ink3 else Color.Transparent)
                    .clickable { onGrid(g) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = if (g) "Show as grid" else "Show as list",
                    tint = if (sel) Paper else Faint,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** "All 1,452", "★ Favorites 3", then each group with how many items it has. */
@Composable
fun FilterChips(
    groups: Map<String, List<Channel>>,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
) {
    val names = remember(groups) { groups.keys.toList() }
    LazyRow(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        item(key = "__all") { CountChip("All", total, selected == null) { onSelect(null) } }
        if (favorites > 0) {
            item(key = "__fav") { CountChip("★ Favorites", favorites, selected == FAV_FILTER) { onSelect(FAV_FILTER) } }
        }
        items(names, key = { "g:$it" }) { g ->
            CountChip(
                if (g in locked) "🔒 $g" else g,
                if (g in locked) null else groups[g]?.size,
                selected == g,
                onLongClick = { onOptions(g) },
            ) { onSelect(g) }
        }
        item(key = "__manage") { CountChip("Edit groups", null, false, onClick = onManage) }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun CountChip(label: String, count: Int?, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val paper = Paper
    val bg by animateColorAsState(paper.copy(alpha = if (selected) GLASS_LIT_FILL else GLASS_FILL), tween(200), label = "countChipBg")
    val fg = Paper
    Row(
        Modifier
            .focusRing(shape)
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, paper.copy(alpha = if (selected) 0.8f else GLASS_EDGE), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontFamily = Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
        if (count != null) {
            Spacer(Modifier.width(7.dp))
            Text(countLabel(count), style = Tabular.copy(fontSize = 11.sp), color = fg.copy(alpha = 0.55f), maxLines = 1)
        }
    }
}

// ---------- big "Continue watching" cards ----------

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ContinueRow(
    items: List<Channel>,
    art: Map<String, String>,
    progress: Map<String, Watch>,
    playlistId: String,
    title: String = "Continue watching",
    width: Dp? = null,
    /** (8.70) Hold OK / a long press on a film or episode: it leaves the row, as watched (asked first). */
    onRemove: ((Channel) -> Unit)? = null,
    onOpen: (Channel) -> Unit,
) {
    val tv = isTv()
    var removing by remember { mutableStateOf<Channel?>(null) }
    // "What can I finish?" (8.42): the row's last card, once there are two films or episodes to choose from.
    var finishOpen by remember { mutableStateOf(false) }
    val canFinish = items.count { it.kind != Kind.LIVE } >= 2
    val scroller = LocalHomeScroller.current
    val rowState = LocalRowStates.current?.invoke(title) ?: androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.fillMaxWidth().pinToTop().padding(top = 6.dp)) {
        Box(Modifier.padding(start = 4.dp, bottom = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Paper)
        }
        // On a TV page that places whole rows itself (see HomeScroller), the row still scrolls
        // sideways to the card the remote moves to.
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides (scroller?.inner ?: LocalBringIntoViewSpec.current),
            LocalRow provides title,
        ) {
            LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                items(items, key = { "cw:" + it.id }) { ch ->
                    ContinueCard(
                        ch, art[ch.id], progress[progressKey(playlistId, ch.id)], width ?: if (tv) 320.dp else 270.dp,
                        onLongClick = if (onRemove != null && ch.kind != Kind.LIVE) ({ removing = ch }) else null,
                    ) { onOpen(ch) }
                }
                if (canFinish) {
                    item(key = "cw:finish") { FinishCard(width ?: if (tv) 320.dp else 270.dp) { finishOpen = true } }
                }
            }
        }
    }
    removing?.let { ch -> RemoveDialog(ch, title, onDismiss = { removing = null }) { onRemove?.invoke(ch) } }
    if (finishOpen) {
        FinishDialog(items, progress, playlistId, onDismiss = { finishOpen = false }) { ch ->
            finishOpen = false
            onOpen(ch)
        }
    }
}

/** Hold OK / a long press on something started: "Remove from Continue watching?" (one question in every look, 11.3). */
@Composable
internal fun RemoveDialog(ch: Channel, title: String, onDismiss: () -> Unit, onRemove: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove from $title?") },
        text = { Text("“${ch.name}” leaves this row and counts as watched.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onDismiss()
                onRemove()
            }) { Text("Remove") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The card that asks "What can I finish?" (as tall as the row's cards, a little narrower). */
@Composable
private fun FinishCard(width: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val row = LocalRow.current
    Box(
        Modifier
            .width(width * 0.62f)
            .height(width * 9f / 16f)
            .comeBackHere(row, "cw:finish")
            .cardFocus(shape)
            .clip(shape)
            .background(Ink3)
            .border(1.dp, Color(0x1FFFFFFF), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_pl_hop), contentDescription = null, tint = Signal, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(10.dp))
            Text("What can I finish?", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 2)
            Text("In the time you have", fontFamily = Sans, fontSize = 12.sp, color = Muted, maxLines = 1)
        }
    }
}

/** Pick the time you have; what you started that ends within it, and when it would end. */
@Composable
internal fun FinishDialog(items: List<Channel>, progress: Map<String, Watch>, playlistId: String, onDismiss: () -> Unit, onOpen: (Channel) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var minutes by remember { mutableStateOf(60) }
    val byId = remember(items) { items.associateBy { it.id } }
    val picks = remember(progress, playlistId, minutes, byId) {
        app.falak.player.data.Finish.fits(progress, playlistId, minutes).mapNotNull { p -> byId[p.id]?.let { it to p } }
    }
    val clock = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val now = remember(minutes) { System.currentTimeMillis() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What can I finish?") },
        text = {
            Column {
                Text("I have", fontFamily = Sans, fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                ChipFlow {
                    app.falak.player.data.Finish.CHOICES.forEach { m ->
                        TagChip(if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60}½ h", minutes == m) { minutes = m }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (picks.isEmpty()) {
                    Text(
                        "Nothing you started ends in that time. Films not started yet aren't counted: your provider gives their length only once they play.",
                        fontFamily = Sans,
                        fontSize = 14.sp,
                        color = Muted,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(picks, key = { it.first.id }) { (ch, p) ->
                            val ends = clock.format(java.util.Date(now + p.leftMs))
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .cardFocus(RoundedCornerShape(10.dp))
                                    .clickable { onOpen(ch) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                            ) {
                                Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    (if (p.guessed) "Next episode · about " else "") + app.falak.player.data.Finish.length(p.leftMs) +
                                        (if (p.guessed) "" else " left") + " · ends at $ends",
                                    fontFamily = Sans,
                                    fontSize = 13.sp,
                                    color = Muted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ContinueCard(ch: Channel, backdrop: String?, watched: Watch?, width: Dp, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val row = LocalRow.current
    val tap = LocalCardTap.current
    Box(
        Modifier
            .width(width)
            .aspectRatio(16f / 9f)
            .comeBackHere(row, ch.id)
            .spotlights(ch)
            .cardFocus(shape)
            .clip(shape)
            .background(Ink3)
            .combinedClickable(onClick = { tap?.invoke(row, ch.id); onClick() }, onLongClick = onLongClick)
            .oneNode(ch.name),
    ) {
        val live = ch.kind == Kind.LIVE
        val picture = backdrop?.takeIf { it.isNotBlank() } ?: ch.logo.ifBlank { null }
        if (live) {
            // A channel (the Cinema look's Up next): its logo whole on the tile, never cropped like a poster.
            // (In the upper part: the name and "watched last" are along the bottom.)
            LogoOr(ch.shownLogo, ch.name, ContentScale.Fit, Modifier.align(Alignment.TopCenter).padding(top = 20.dp).fillMaxHeight(0.46f).fillMaxWidth(0.5f)) {}
            Row(Modifier.align(Alignment.TopStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LiveDot(6.dp)
                Spacer(Modifier.width(5.dp))
                Text("LIVE", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = Paper)
            }
        } else if (picture != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = if (backdrop.isNullOrBlank()) Alignment.TopCenter else Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE6000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
            Text(
                ch.name,
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val left = watched?.takeIf { it.dur > 0 }?.let { ((it.dur - it.pos) / 60_000).coerceAtLeast(1) }
            Text(
                if (live) "Live TV  ·  watched last" else listOfNotNull(ch.info.ifBlank { null }, left?.let { "$it min left" }).joinToString("  ·  ").ifBlank { ch.group },
                fontFamily = Sans,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (watched != null && watched.dur > 0) {
            val done = (watched.pos.toFloat() / watched.dur).coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth(done).height(3.dp).background(Signal))
            }
        }
    }
}

// ---------- live channels as a grid ----------

@Composable
fun ChannelGrid(
    list: List<Channel>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyGridState,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    modifier: Modifier,
) {
    if (list.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Nothing here yet", color = Muted) }
        return
    }
    // The remote goes round: down on the last row comes back to the first channel.
    val loop = rememberFocusLoop()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (isTv()) 210.dp else 160.dp),
        state = state,
        modifier = modifier.focusLoop(loop, state, list.size),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(list, key = { _, ch -> ch.id }) { i, ch ->
            Box(Modifier.loopItem(loop, i)) {
                ChannelCard(
                    ch, if (ch.kind == Kind.LIVE) Epg.current(epg[ch.epgKey], now) else null, now,
                    onClick = { onOpen(ch) }, width = null, onLongClick = { onLongPress(ch) },
                )
            }
        }
    }
}

/** (11.3) The quality a cleaned name gave up ("FHD", "4K"), small after the name in every list: two copies of a channel read the same without it. */
@Composable
internal fun QualityMark(ch: Channel) {
    val q = ch.tidyQuality ?: return
    Text(q, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Amber, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
}

/** The same in one line of words ("Atlas News FHD"). */
internal val Channel.nameAndQuality: String get() = tidyQuality?.let { "$name $it" } ?: name

/** "3 that didn't work are hidden · Show" (11.3: one wording for every look's list). */
internal fun deadWords(count: Int, shown: Boolean): String =
    if (shown) "Hide the $count that didn't work" else "$count that didn't work ${if (count == 1) "is" else "are"} hidden · Show"

/** Small badge in a card's corner ("4K", "NEW"). */
@Composable
fun CardBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    // (11.1) The badge is black by day too: its words keep the night's light colours there (they were dark on dark).
    val palette = LocalPalette.current
    val color = when (color) {
        palette.paper -> OnBlack
        palette.amber -> AmberOnBlack
        else -> color
    }
    Text(
        text,
        fontFamily = Sans,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 1.sp,
        color = color,
        modifier = modifier
            .background(Color(0xCC000000), RoundedCornerShape(5.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
