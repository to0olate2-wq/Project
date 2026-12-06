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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
val SHELL_SCREENS: Set<Screen> = setOf(Screen.LIBRARY, Screen.MORE, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.NOTICES) + SETTINGS_SCREENS

/** The menu for [screen]: none before a playlist is open, or on full-screen pages. */
fun shellMode(hasPlaylist: Boolean, screen: Screen, tv: Boolean, width: Dp, cinema: Boolean = false, classic: Boolean = false): ShellMode = when {
    !hasPlaylist || screen !in SHELL_SCREENS -> ShellMode.NONE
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
    val aura = isAura()
    val chrome = remember { Chrome() }
    LaunchedEffect(vm.screen, vm.section, vm.group, mode) { chrome.show() }
    // 8.59 (the device check): while the keyboard is up the bar went over the results just above it: away then.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboard = phone && WindowInsets.isImeVisible
    val barGone by androidx.compose.animation.core.animateDpAsState(
        // (8.56: the floating bar reaches BAR_FLOAT higher, its fade too.)
        if (phone && mode == ShellMode.BAR && (chrome.hidden || keyboard)) BAR_HEIGHT + BAR_FLOAT else 0.dp,
        label = "barGone",
    )
    val start = if (mode == ShellMode.RAIL) railWidth() else 0.dp
    val bottom = if (mode == ShellMode.BAR) (BAR_HEIGHT - barGone).coerceAtLeast(0.dp) else 0.dp
    // The menu along the top: the lists draw their picture behind it (and leave its room themselves).
    val top = if (mode == ShellMode.TOP && vm.screen != Screen.LIBRARY) TOP_MENU_HEIGHT else 0.dp
    Box(Modifier.fillMaxSize()) {
        // The Aura look's Live TV (8.73): the colour of the channel the remote is on glows behind the whole page.
        if (aura && mode == ShellMode.TOP && vm.screen == Screen.LIBRARY && vm.section == Section.LIVE && vm.query.isEmpty()) {
            AuraGlow(vm.auraGlow)
        }
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = start, top = top, bottom = bottom)
                .then(if (phone) Modifier.nestedScroll(chrome.connection) else Modifier),
        ) {
            CompositionLocalProvider(LocalShell provides mode, LocalChrome provides (if (phone) chrome else null)) { content() }
        }
        when (mode) {
            ShellMode.RAIL -> ShellRail(vm, state, Modifier.align(Alignment.CenterStart).fillMaxHeight())
            ShellMode.BAR -> if (aura) {
                AuraBar(vm, state, Modifier.align(Alignment.BottomCenter).fillMaxWidth().offset(y = barGone))
            } else {
                BottomBar(vm, state, Modifier.align(Alignment.BottomCenter).fillMaxWidth().offset(y = barGone))
            }
            ShellMode.TOP -> if (aura) AuraTopMenu(vm, state, Modifier.align(Alignment.TopCenter)) else TopMenu(vm, state, Modifier.align(Alignment.TopCenter))
            ShellMode.NONE -> Unit
        }
    }
}

/** Opens a section of the lists (from Settings, Recordings… too). */
internal fun LibraryViewModel.openSection(s: Section) {
    screen = Screen.LIBRARY
    section = s
    group = null
}

@Composable
private fun ShellRail(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val sections = rememberSections(vm, state)
    val screen = vm.screen
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    val hasLive = vm.index.live.isNotEmpty()
    SideRail(
        sections = sections,
        selected = if (screen == Screen.LIBRARY) current else null,
        hasGuide = hasLive,
        onSelect = { s -> vm.openSection(s) },
        onGuide = { vm.screen = Screen.GUIDE },
        // (8.61: Playlists and Add-ons are in Settings now.)
        onPlaylists = null,
        onSettings = { vm.screen = Screen.SETTINGS },
        settingsOpen = screen in SETTINGS_SCREENS,
        // Recordings: live channels to record, and never in the Kids profile.
        onRecordings = if (hasLive && !vm.kidsActive) ({ vm.screen = Screen.RECORDINGS }) else null,
        recordingsOpen = screen == Screen.RECORDINGS,
        recordingNow = recordingNow,
        // Add-ons: GitHub version only, never in the Kids profile.
        onAddons = null,
        addonsOpen = screen == Screen.ADDONS,
        modifier = modifier,
    )
}

// ---------- the bottom bar (phones held upright) ----------

@Composable
private fun BottomBar(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val sections = rememberSections(vm, state)
    val classic = isClassic()
    // (8.76) Cinema's and Classic's bars can be arranged like Aura's (Settings → Look & start → Arrange tab bar);
    // nothing arranged = the bar as before (Classic: the TV guide right after TV, as in TiviMate's menu).
    val look = if (classic) "classic" else "cinema"
    val usable = rememberUsableTabs(vm, state)
    val tabs = AuraTabs.of(AuraTabs.saved(state.settings, look), look).filter(usable)
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val screen = vm.screen
    val unread = if (vm.kidsActive) 0 else state.notices.count { !it.read }
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    // Favorites, Recent and the pages opened from More light up More (when no tab of their own is on the bar).
    val lit = tabs.firstOrNull { tab ->
        when (tab) {
            AuraTabs.MORE -> false
            AuraTabs.SETTINGS -> screen in SETTINGS_SCREENS
            AuraTabs.RECORDINGS -> screen == Screen.RECORDINGS
            AuraTabs.DOWNLOADS -> screen == Screen.DOWNLOADS
            AuraTabs.GUIDE -> screen == Screen.GUIDE
            AuraTabs.SEARCH, AuraTabs.SPORTS -> false
            else -> screen == Screen.LIBRARY && AuraTabs.section(tab) == current
        }
    }
    if (arrangeBarForTest) ArrangeBarDialog(vm, state) { arrangeBarForTest = false }
    FloatingBar(modifier, overPage = true) {
        tabs.forEach { tab ->
            val section = AuraTabs.section(tab)
            BarTab(
                icon = { tint ->
                    when {
                        tab == AuraTabs.MORE -> MoreDots(tint)
                        section != null -> Icon(navIcon(section), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                        else -> Icon(auraTabIcon(tab), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    }
                },
                label = when {
                    classic && tab == AuraTabs.LIVE -> "TV"
                    section != null -> section.label
                    else -> AuraTabs.label(tab)
                },
                selected = if (tab == AuraTabs.MORE) lit == null else tab == lit,
                // A red dot: something new in What's new, or a recording under way.
                dot = (tab == AuraTabs.MORE && (unread > 0 || recordingNow)) || (tab == AuraTabs.RECORDINGS && recordingNow),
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
internal fun FloatingBar(modifier: Modifier, overPage: Boolean = false, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val ink = Ink
    // (8.75) Classic: a flat bar across the bottom, the tabs with their names (its pictures).
    if (isClassic()) {
        val line = Hairline
        Row(
            modifier
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .background(Ink2)
                .drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            content = content,
        )
        return
    }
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
                .glass(RoundedCornerShape(50))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
    onClick: () -> Unit,
) {
    // Icons only (8.42, the owner: "just the logo is enough"); the name is still read out by TalkBack.
    // 8.56 ("C"): the page you're on is a lit see-through circle.
    val paper = Paper
    if (isClassic()) {
        // (8.75) Classic: the icon with its name under it; the open page has a bar on top.
        val signal = Signal
        Column(
            modifier
                .width(64.dp)
                .height(BAR_HEIGHT)
                .guideAnchor(label)
                .drawBehind { if (selected) drawRect(signal, topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.25f, 0f), size = androidx.compose.ui.geometry.Size(size.width * 0.5f, 3.dp.toPx())) }
                .semantics { this.selected = selected }
                .clickable(role = Role.Tab, onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box {
                icon(if (selected) paper else Muted)
                if (dot) Box(Modifier.align(Alignment.TopEnd).padding(start = 18.dp).size(7.dp).clip(CircleShape).background(Signal))
            }
            Text(label, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = if (selected) paper else Muted, maxLines = 1)
        }
        return
    }
    Box(
        modifier
            .size(44.dp)
            .guideAnchor(label)
            .focusRing(CircleShape)
            .drawBehind {
                if (selected) {
                    drawCircle(paper.copy(alpha = GLASS_LIT_FILL))
                    drawCircle(paper.copy(alpha = 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
            }
            .clip(CircleShape)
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
private fun MoreDots(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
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
    BackHandler { vm.screen = Screen.LIBRARY }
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
    var secondScreen by remember { mutableStateOf(SecondScreenTest.answer != null) }
    if (secondScreen) SecondScreenDialog(vm) { secondScreen = false }
    // A page opened from here: Back there comes back here.
    fun open(screen: Screen) {
        vm.backToMore = true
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
        item(key = "search") { MoreRow(painterResource(R.drawable.ic_nav_search), "Search") { vm.openSearch() } }
        if (Section.FAVORITES in sections) {
            item(key = "fav") {
                MoreRow(rememberVectorPainter(Icons.Outlined.Star), "Favorites & lists", count = favCount) { vm.openSection(Section.FAVORITES) }
            }
        }
        if (hasLive) {
            item(key = "guide") { MoreRow(painterResource(R.drawable.ic_nav_guide), "TV guide") { open(Screen.GUIDE) } }
        }
        if (Section.RECENT in sections) {
            item(key = "recent") { MoreRow(painterResource(R.drawable.ic_nav_recent), "Recently watched") { vm.openSection(Section.RECENT) } }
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
        // 8.42: the linked TV's second screen (once this phone is linked with a device).
        if (state.sync.key.isNotEmpty()) {
            item(key = "second") {
                MoreRow(painterResource(R.drawable.ic_pl_tv), "Second screen", detail = "What the TV plays, and its remote") { secondScreen = true }
            }
        }
        item(key = "gap") { Spacer(Modifier.height(14.dp)) }
        item(key = "settings") { MoreRow(rememberVectorPainter(Icons.Outlined.Settings), "Settings") { open(Screen.SETTINGS) } }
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
    val shape = RoundedCornerShape(10.dp)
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
