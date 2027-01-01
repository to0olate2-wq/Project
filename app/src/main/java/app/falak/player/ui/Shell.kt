package app.falak.player.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.res.vectorResource
import app.falak.player.data.Addons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.mine
import app.falak.player.record.RecState

/*
 * The app's menu around its pages (with a playlist open): a slim rail of icons on the left (TV,
 * tablets, phones on their side; on a TV it opens with names while the remote is on it) or a bar
 * along the bottom (phones held upright:
 * Home, Live, Films, Series, More). Settings, Recordings, Downloads and What's new open inside
 * it, so the menu never goes away while you move between them.
 */

/** Where the menu is: a rail on the left, a bar at the bottom, words along the top (the Cinema look on a TV), or none (full pages). */
enum class ShellMode { NONE, RAIL, BAR, TOP }

/** The menu around the page on show; pages use it for Back (to More) and to leave out what the menu already has. */
val LocalShell = staticCompositionLocalOf { ShellMode.NONE }

/** Height of the bottom bar (phones held upright). */
val BAR_HEIGHT = 56.dp

/** The pages drawn inside the menu: the lists, More, and the pages opened from them. */
// (Not Add-ons since 8.23: it is a portal of its own, with its own Home, Films, Series and My list.)
val SHELL_SCREENS: Set<Screen> = setOf(Screen.LIBRARY, Screen.MORE, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.NOTICES, Screen.SPORTS) + SETTINGS_SCREENS

/** The menu for [screen]: none before a playlist is open, or on full-screen pages. */
fun shellMode(hasPlaylist: Boolean, screen: Screen, tv: Boolean, width: Dp, grid: Boolean = false, tablet: Boolean = false): ShellMode = when {
    !hasPlaylist || screen !in SHELL_SCREENS && !(tablet && screen in TABLET_SCREENS) -> ShellMode.NONE
    // (9.8) The Grid look's lists on a TV: no menu along the top; Left opens the groups, then the menu (Grid.kt).
    tv && grid && screen == Screen.LIBRARY -> ShellMode.NONE
    // TVs (8.42; the owner: the menu "up, not down or on the side", icons only): every look uses the menu along
    // the top (Classic too since 8.73: the owner, "the icons all on top"; it had the rail at the side, 8.60);
    // tablets and phones on their side keep the rail.
    tv -> ShellMode.TOP
    width >= 600.dp -> ShellMode.RAIL
    else -> ShellMode.BAR
}

/** The sections the open playlist has (Home, Live, Films, Series; Favorites and Recent once used). */
@Composable
fun rememberSections(vm: LibraryViewModel, state: AppState): List<Section> {
    val p = vm.playlist
    val index = vm.index
    val hasFav = p != null && (state.favorites[state.mine(p.id)].orEmpty().isNotEmpty() || state.favLists[state.mine(p.id)].orEmpty().isNotEmpty())
    val hasRecent = p != null && state.recents[state.mine(p.id)].orEmpty().isNotEmpty()
    val hidden = p?.let { state.settings.hiddenGroups[it.id] }
    // The Classic look (8.60 had no Home; 8.63, the owner: "In classic theme no home button!": it has one again).
    val classic = isClassic()
    val shown = remember(index, hasFav, hasRecent, hidden, classic) {
        val off = hidden.orEmpty().toHashSet()
        Section.entries.filter { s ->
            when (s) {
                Section.HOME -> index.all.isNotEmpty()
                Section.FAVORITES -> hasFav
                Section.RECENT -> hasRecent
                // 8.57 (the owner: "hide live channels / films / series"): every group of a kind hidden = no
                // section for it in the menu.
                else -> s.kind != null && index.ofKind(s.kind).isNotEmpty() &&
                    index.groupsOf(s.kind).keys.let { groups -> groups.isEmpty() || groups.any { it !in off } }
            }
        }
    }
    // The page open when its whole kind was hidden: Home instead of an empty page.
    LaunchedEffect(shown) {
        if (vm.section.kind != null && vm.section !in shown && Section.HOME in shown) vm.openSection(Section.HOME)
        // (Classic) Home asked for (the player's house, a shortcut…): the first section instead.
        if (classic && vm.section !in shown) shown.firstOrNull { it.kind != null }?.let { vm.section = it }
    }
    return shown
}

/** "Good morning", "Good afternoon" or "Good evening" (the TV's Home). */
fun greeting(hour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

/**
 * The page with the menu beside or under it. The page keeps its place in the composition whatever
 * the menu does, so turning a phone (bar ↔ rail) doesn't reset it.
 */
@Composable
fun AppShell(vm: LibraryViewModel, state: AppState, mode: ShellMode, content: @Composable () -> Unit) {
    // Phones (8.38): the bars slide away while a page is scrolled down, back on the way up ([Chrome]).
    val phone = isPhone()
    val chrome = remember { Chrome() }
    // (10.7: a page of Settings too: a short one can't be scrolled to bring the bar back.)
    LaunchedEffect(vm.screen, vm.section, vm.group, vm.settingsPage, mode) { chrome.show() }
    // 8.59 (the device check): while the keyboard is up the bar went over the results just above it: away then.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboard = phone && WindowInsets.isImeVisible
    // (12.2) Read only while placing and drawing: the shell was composed again at every frame of the bar's slide.
    val barGone = androidx.compose.animation.core.animateDpAsState(
        // (8.56: the floating bar reaches BAR_FLOAT higher, its fade too.)
        if (phone && mode == ShellMode.BAR && (chrome.hidden || keyboard)) BAR_HEIGHT + BAR_FLOAT else 0.dp,
        label = "barGone",
    )
    val start = if (mode == ShellMode.RAIL) railWidth() else 0.dp
    val barRoom = if (mode == ShellMode.BAR) Modifier.layout { measurable, constraints ->
        val b = (BAR_HEIGHT - barGone.value).coerceAtLeast(0.dp).roundToPx()
        val p = measurable.measure(constraints.offset(vertical = -b))
        layout(p.width, (p.height + b).coerceIn(constraints.minHeight, constraints.maxHeight)) { p.place(0, 0) }
    } else Modifier
    // The menu along the top: the lists draw their picture behind it (and leave its room themselves).
    val top = if (mode == ShellMode.TOP && vm.screen != Screen.LIBRARY) TOP_MENU_HEIGHT else 0.dp
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = start, top = top)
                .then(barRoom)
                .then(if (phone) Modifier.nestedScroll(chrome.connection) else Modifier),
        ) {
            CompositionLocalProvider(LocalShell provides mode, LocalChrome provides (if (phone) chrome else null)) { content() }
        }
        when (mode) {
            ShellMode.RAIL -> if (phone) {
                PhoneRail(vm, state, Modifier.align(Alignment.CenterStart).fillMaxHeight())
            } else {
                TabletRail(vm, state, Modifier.align(Alignment.CenterStart).fillMaxHeight())
            }
            ShellMode.BAR -> BottomBar(
                vm, state,
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, barGone.value.roundToPx()) }
                    // (10.7, seen on the phone emulator: its top edge stayed in sight behind Android's own bar.)
                    .graphicsLayer { alpha = (1f - barGone.value / (BAR_HEIGHT + BAR_FLOAT)).coerceIn(0f, 1f) },
            )
            ShellMode.TOP -> {
                // (12.1) Glass: on the lists the menu shows only while the remote is in it (or the guide points at it).
                val away = isGlass() && vm.screen == Screen.LIBRARY && !MenuFocus.inMenu && vm.query.isEmpty() && !cinemaSearchOpen && Guide.steps == null
                val seen by androidx.compose.animation.core.animateFloatAsState(if (away) 0f else 1f, androidx.compose.animation.core.tween(180), label = "glassMenu")
                // (Over the channel playing: a shade of the page behind the names.)
                if (isGlass() && vm.screen == Screen.LIBRARY && vm.section == Section.LIVE) {
                    val ink = Ink
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(TOP_MENU_HEIGHT + 50.dp).graphicsLayer { alpha = seen }
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to ink.copy(alpha = 0.92f), 0.6f to ink.copy(alpha = 0.8f), 1f to androidx.compose.ui.graphics.Color.Transparent)),
                    )
                }
                TopMenu(vm, state, Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = seen })
                if (isGlass() && vm.screen == Screen.LIBRARY) GlassTopHint(away)
            }
            ShellMode.NONE -> Unit
        }
    }
}

/** The phone's tabs as arranged, which one is open, and what they need to draw. */
private class PhoneTabs(val tabs: List<String>, val lit: String?, val moreDot: Boolean, val recordingNow: Boolean)

/** (10.7) The same tabs for a phone upright (the bar) and on its side (the rail). */
@Composable
private fun rememberPhoneTabs(vm: LibraryViewModel, state: AppState): PhoneTabs {
    val sections = rememberSections(vm, state)
    // (8.76) The bar can be arranged (Settings → Look & start → Arrange tab bar). (10.3, the owner) one bar for every
    // look: the same glass icons in the same order.
    val usable = rememberUsableTabs(vm, state)
    val tabs = BarTabs.of(state.settings.cinemaTabs, barTabsRoom()).filter(usable)
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val screen = vm.screen
    val unread = if (vm.kidsActive) 0 else state.notices.count { !it.read }
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    // Favorites, Recent and the pages opened from More light up More (when no tab of their own is on the bar).
    val lit = tabs.firstOrNull { tab ->
        when (tab) {
            BarTabs.MORE -> false
            BarTabs.SETTINGS -> screen in SETTINGS_SCREENS
            BarTabs.RECORDINGS -> screen == Screen.RECORDINGS
            BarTabs.DOWNLOADS -> screen == Screen.DOWNLOADS
            BarTabs.GUIDE -> screen == Screen.GUIDE
            BarTabs.SPORTS -> screen == Screen.SPORTS
            BarTabs.SEARCH -> false
            else -> screen == Screen.LIBRARY && BarTabs.section(tab) == current
        }
    }
    return PhoneTabs(tabs, lit, unread > 0 || recordingNow, recordingNow)
}

/** How many tabs a phone's bar holds: by its narrow side, so turning the phone never drops one. */
@Composable
internal fun barTabsRoom(): Int = androidx.compose.ui.platform.LocalConfiguration.current
    .let { BarTabs.maxForWidth(minOf(it.screenWidthDp, it.screenHeightDp)) }

@Composable
private fun PhoneTabIcon(tab: String, tint: Color, size: Dp) {
    val section = BarTabs.section(tab)
    when {
        tab == BarTabs.MORE -> MoreDots(tint, size)
        section != null -> Icon(navIcon(section), contentDescription = null, tint = tint, modifier = Modifier.size(size))
        else -> Icon(barTabIcon(tab), contentDescription = null, tint = tint, modifier = Modifier.size(size))
    }
}

/**
 * A phone on its side (10.7, the owner: the buttons at the bottom must be the ones that move to the side): your picture
 * on top, then the bar's own tabs in the same order, More included. The top bar keeps its circles on the right.
 */
@Composable
private fun PhoneRail(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val menu = rememberPhoneTabs(vm, state)
    if (arrangeBarForTest) ArrangeBarDialog(vm, state) { arrangeBarForTest = false }
    // (The rail's ground reaches the screen's edges, behind the camera's cut-out and Android's bars.)
    val ground = Ink2
    Row(
        modifier.width(railWidth()).drawBehind {
            val far = 200.dp.toPx()
            drawRect(ground, Offset(-far, -far), androidx.compose.ui.geometry.Size(size.width + far, size.height + 2 * far))
        },
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val n = menu.tabs.size.coerceAtLeast(1)
            // The picture's room, then what is left shared by the tabs (44 dp each at most).
            val side = ((maxHeight - 68.dp - 4.dp * n) / n).coerceIn(30.dp, 44.dp)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                ProfileCorner(vm, state, 34.dp)
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    menu.tabs.forEach { tab ->
                        BarTab(
                            side = side,
                            icon = { tint -> PhoneTabIcon(tab, tint, 22.dp) },
                            label = BarTabs.section(tab)?.label ?: BarTabs.label(tab),
                            selected = if (tab == BarTabs.MORE) menu.lit == null else tab == menu.lit,
                            dot = (tab == BarTabs.MORE && menu.moreDot) || (tab == BarTabs.RECORDINGS && menu.recordingNow),
                        ) { vm.openTab(tab) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
    }
}

// ---------- the bottom bar (phones held upright) ----------

@Composable
private fun BottomBar(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val menu = rememberPhoneTabs(vm, state)
    val tabs = menu.tabs
    val lit = menu.lit
    if (arrangeBarForTest) ArrangeBarDialog(vm, state) { arrangeBarForTest = false }
    // (10.4) Five tabs or fewer: bigger icons (each tab has more room).
    val iconSize = if (tabs.size <= BarTabs.MAX) 24.dp else 22.dp
    FloatingBar(modifier, overPage = true, fill = true) {
        tabs.forEach { tab ->
            val section = BarTabs.section(tab)
            BarTab(
                modifier = Modifier.weight(1f),
                wide = true,
                icon = { tint -> PhoneTabIcon(tab, tint, iconSize) },
                label = when {
                    section != null -> section.label
                    else -> BarTabs.label(tab)
                },
                selected = if (tab == BarTabs.MORE) lit == null else tab == lit,
                // A red dot: something new in What's new, or a recording under way.
                dot = (tab == BarTabs.MORE && menu.moreDot) || (tab == BarTabs.RECORDINGS && menu.recordingNow),
            ) { vm.openTab(tab) }
        }
    }
}

/** How far the floating bar's fade reaches up over the page's foot (8.56). */
internal val BAR_FLOAT = 14.dp

/**
 * Phones (8.56, the owner picked "C" for phones too): the bar's icons in one see-through capsule. [overPage] =
 * laid over the page (AppShell): the page's foot fades under it, [BAR_FLOAT] above its own room.
 */
@Composable
internal fun FloatingBar(
    modifier: Modifier,
    overPage: Boolean = false,
    /** (10.4, the owner: the bar sat in the middle only) the capsule across the width, its tabs spread evenly. */
    fill: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val ink = Ink
    // (10.3, the owner: the same bar in every look) Classic's flat bar with names is gone.
    Box(
        modifier
            .height(if (overPage) BAR_HEIGHT + BAR_FLOAT else BAR_HEIGHT)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to ink.copy(alpha = if (overPage) 0f else 1f),
                    0.4f to ink.copy(alpha = 0.94f),
                    1f to ink,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .padding(top = if (overPage) BAR_FLOAT else 0.dp)
                .then(if (fill) Modifier.fillMaxWidth().padding(horizontal = 16.dp) else Modifier)
                .glass(RoundedCornerShape(50))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (fill) 4.dp else 6.dp),
            content = content,
        )
    }
}

@Composable
internal fun BarTab(
    icon: @Composable (Color) -> Unit,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    dot: Boolean = false,
    /** (10.4, the owner: fewer tabs = bigger tabs, no empty room) the tab takes its share of the bar's width
     *  (the caller gives it `weight(1f)`); the page you're on is then a lit pill across that share. */
    wide: Boolean = false,
    /** A round tab's size (the rail of a phone on its side). */
    side: Dp = 44.dp,
    onClick: () -> Unit,
) {
    // Icons only (8.42, the owner: "just the logo is enough"); the name is still read out by TalkBack.
    // 8.56 ("C"): the page you're on is a lit see-through circle.
    val paper = Paper
    val shape = if (wide) RoundedCornerShape(50) else CircleShape
    Box(
        modifier
            .then(if (wide) Modifier.height(48.dp) else Modifier.size(side))
            .guideAnchor(label)
            .focusRing(shape)
            .drawBehind {
                if (selected) {
                    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    val edge = 1.5.dp.toPx()
                    drawRoundRect(paper.copy(alpha = GLASS_LIT_FILL), cornerRadius = r)
                    drawRoundRect(
                        paper.copy(alpha = 0.8f),
                        topLeft = Offset(edge / 2f, edge / 2f),
                        size = androidx.compose.ui.geometry.Size(size.width - edge, size.height - edge),
                        cornerRadius = r,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(edge),
                    )
                }
            }
            .clip(shape)
            // TalkBack says which tab is open.
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.semantics { contentDescription = label }) {
            icon(if (selected) paper else Muted)
            if (dot) Box(Modifier.align(Alignment.TopEnd).padding(start = 18.dp).size(7.dp).clip(CircleShape).background(Signal))
        }
    }
}

/** Three dots side by side: More. */
@Composable
internal fun MoreDots(tint: Color, side: androidx.compose.ui.unit.Dp = 22.dp) {
    Canvas(Modifier.size(side)) {
        val r = size.minDimension / 11f
        val y = size.height / 2f
        for (i in -1..1) drawCircle(tint, r, Offset(size.width / 2f + i * size.width / 3.4f, y))
    }
}

// ---------- More (phones held upright) ----------

/** What the bottom bar has no room for: your lists, the guide, recordings, downloads, What's new, playlists, Settings. */
@Composable
fun MoreScreen(vm: LibraryViewModel, state: AppState) {
    val p = vm.playlist ?: return
    BackHandler { vm.back() }
    val sections = rememberSections(vm, state)
    val favCount = remember(state.favorites, state.favLists, p.id) {
        (state.favorites[state.mine(p.id)].orEmpty() + state.favLists[state.mine(p.id)].orEmpty().flatMap { it.ids }).toSet().size
    }
    val recordings = rememberRecordings()
    val recordingNow = recordings.any { it.state == RecState.RECORDING }
    val savedRecordings = recordings.count { it.state == RecState.DONE }
    val downloads = rememberDownloads()
    val unread = state.notices.count { !it.read }
    val hasLive = vm.index.live.isNotEmpty()
    val kids = vm.kidsActive
    // (12.0) A tablet's menu has these beside the page already.
    val inMenu = isTablet()
    var secondScreen by remember { mutableStateOf(SecondScreenTest.answer != null) }
    if (secondScreen) SecondScreenDialog(vm) { secondScreen = false }
    // A page opened from here: Back there comes back here.
    fun open(screen: Screen) {
        vm.screen = screen
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
    ) {
        item(key = "head") {
            Column(Modifier.padding(start = 4.dp, bottom = 14.dp)) {
                Text("More", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Paper)
                Text(p.name, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Search from here too (8.48): Home's search, through everything.
        if (!inMenu) item(key = "search") { MoreRow(painterResource(R.drawable.ic_nav_search), "Search") { vm.openSearch() } }
        if (Section.FAVORITES in sections && !inMenu) {
            item(key = "fav") {
                MoreRow(rememberVectorPainter(Icons.Outlined.Star), "Favorites & lists", count = favCount) { vm.openListOver(Section.FAVORITES, null) }
            }
        }
        if (hasLive && !inMenu) {
            item(key = "guide") { MoreRow(painterResource(R.drawable.ic_nav_guide), "TV guide") { open(Screen.GUIDE) } }
        }
        // (11.3) The day's matches (a tab for them is off until "Arrange tab bar" adds it).
        if (hasLive && !kids && !inMenu) {
            item(key = "sports") { MoreRow(painterResource(R.drawable.ic_nav_sports), "Sports") { open(Screen.SPORTS) } }
        }
        if (Section.RECENT in sections) {
            item(key = "recent") { MoreRow(painterResource(R.drawable.ic_nav_recent), "Recently watched") { vm.openListOver(Section.RECENT, null) } }
        }
        if (hasLive && !kids) {
            item(key = "rec") {
                MoreRow(
                    painterResource(R.drawable.ic_pl_record),
                    "Recordings",
                    count = savedRecordings.takeIf { !recordingNow },
                    badge = if (recordingNow) "REC" else null,
                ) { open(Screen.RECORDINGS) }
            }
        }
        if (!kids) {
            item(key = "downloads") {
                MoreRow(rememberVectorPainter(downloadIcon()), "Downloads", count = downloads.size) { open(Screen.DOWNLOADS) }
            }
            item(key = "news") {
                MoreRow(rememberVectorPainter(Icons.Outlined.Notifications), "What's new", badge = if (unread > 0) unread.toString() else null) { open(Screen.NOTICES) }
            }
            // (8.61: Add-ons and Playlists are in Settings now.)
        }
        // (10.5) Updating the playlist by hand: from the top bar's circles to here.
        vm.playlist?.let { open ->
            item(key = "update") {
                MoreRow(
                    rememberVectorPainter(Icons.Outlined.Refresh),
                    "Update playlist",
                    detail = if (vm.loading) "Updating…" else if (vm.loadedAt > 0) "Updated ${ageText(vm.loadedAt)}" else null,
                ) { if (!vm.loading) vm.open(open, refresh = true) }
            }
        }
        // 8.42: the linked TV's second screen (once this phone is linked with a device).
        // (11.3) Not in the Kids profile: it shows what the TV plays and is the TV's remote.
        if (state.sync.key.isNotEmpty() && !kids) {
            item(key = "second") {
                MoreRow(painterResource(R.drawable.ic_pl_tv), "Second screen", detail = "What the TV plays, and its remote") { secondScreen = true }
            }
        }
        if (!inMenu) item(key = "gap") { Spacer(Modifier.height(14.dp)) }
        if (!inMenu) item(key = "settings") { MoreRow(rememberVectorPainter(Icons.Outlined.Settings), "Settings") { open(Screen.SETTINGS) } }
    }
}

@Composable
private fun MoreRow(
    icon: Painter,
    title: String,
    count: Int? = null,
    badge: String? = null,
    detail: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge != null) {
            Text(
                badge,
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = OnSignal,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Signal).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
        } else if (count != null && count > 0) {
            Text(countLabel(count), style = Tabular.copy(fontSize = 13.sp), color = Faint)
            Spacer(Modifier.width(8.dp))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Faint, modifier = Modifier.size(20.dp))
    }
}
