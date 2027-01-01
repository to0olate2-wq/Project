package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.Addons
import app.falak.player.data.AppState
import app.falak.player.record.RecState

/*
 * The Cinema look (8.18; Settings → Look & start → Look, this device's; the default, and the base of Classic):
 *  - TV: the menu along the top of the screen (ShellMode.TOP, icons since 8.42). The page's own top bar is only
 *    drawn while searching.
 *  - TV, Home / Films / Series: the picture fills the screen behind everything; the panel under
 *    the menu (CinemaPanel, Spotlight.kt) shows the card the remote is on, with Play, More info and
 *    My list; the rows move under it.
 *  - Everywhere: "Continue watching" is a row of big cards named "Up next", on Home with the
 *    live channel watched last in it.
 *  - A phone held upright: a taller picture and a My list button; the bar along the bottom stays.
 * Tablets and phones on their side keep the rail.
 */

/** The height of the menu along the top of a TV (the Cinema look). */
/**
 * (9.5) The TV's safe area (Google's TV layouts: 48 dp at the sides, 27 dp at the top), so a TV or box that zooms
 * the picture a little (overscan) never cuts the menu or the first letters of a page. Pictures behind the pages
 * still fill the screen. The menu row keeps its 56 dp; [TOP_MENU_HEIGHT] adds the room above it.
 */
val TV_SAFE_TOP = 22.dp
val TV_SAFE_SIDE = 48.dp
// (10.6, the owner picked "B": a name under every icon) the menu's buttons are 58 dp tall now (were 40).
val TOP_MENU_HEIGHT = 72.dp + TV_SAFE_TOP

/** (11.3) The menu's longest names, written a little smaller where ten buttons share the row ("Downlo…"). */
private val WIDE_LABELS = setOf("Downloads", "Recordings", "What's new")

/** (10.6) How wide each button of the TV menu is: as wide as the screen leaves for that many (56–76 dp). */
private val LocalMenuItemWidth = androidx.compose.runtime.staticCompositionLocalOf { 72.dp }

/** The Cinema look on a TV: the search box is open under the menu (it is also shown while there is something typed). */
internal var cinemaSearchOpen by mutableStateOf(false)

/** (8.74) A key was pressed while the remote was in the top menu, in this run of the app: [firstFocusOnSection] is done. */
private var menuKeyPressed = false

/** Screen tests put the remote where their picture needs it: off there, except in its own test. */
private val underTests = android.os.Build.FINGERPRINT == "robolectric"
private var menuFirstFocusInTests = false

internal fun resetMenuFirstFocusForTest() {
    menuKeyPressed = false
    menuFirstFocusInTests = true
}

/** (8.74) Whether the remote is on one of the menu's sections (see [firstFocusOnSection]). */
internal class MenuStartFocus {
    var sectionsFocused by mutableStateOf(false)
}

/** Put on the row of the menu's sections. */
internal fun Modifier.menuSections(start: MenuStartFocus): Modifier = onFocusChanged { start.sectionsFocused = it.hasFocus }

/**
 * (8.74) After the app starts, Android puts the remote on the menu's icon nearest the middle of the screen by itself:
 * that was the Search icon (the 8.73 audit's emulator walk), so Up did nothing and Right opened the TV guide. Until
 * a key is pressed in the menu, the remote landing on a tool there goes to the section that is open ([target])
 * instead. A page that takes the remote keeps it; after the first key the menu is left alone.
 */
@Composable
internal fun Modifier.firstFocusOnSection(target: androidx.compose.ui.focus.FocusRequester?, start: MenuStartFocus): Modifier {
    var hasFocus by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(hasFocus, start.sectionsFocused, target) {
        if (!hasFocus || start.sectionsFocused || menuKeyPressed || target == null) return@LaunchedEffect
        if (underTests && !menuFirstFocusInTests) return@LaunchedEffect
        // (Tried again over the next frames: at start the section may not be ready to take the remote yet.)
        repeat(10) {
            if (!hasFocus || start.sectionsFocused || menuKeyPressed) return@LaunchedEffect
            runCatching { target.requestFocus() }
            androidx.compose.runtime.withFrameNanos { }
        }
    }
    return this
        .onPreviewKeyEvent {
            if (it.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) menuKeyPressed = true
            false
        }
        .onFocusChanged { hasFocus = it.hasFocus }
}

/**
 * The menu along the top of a TV: the playlist's sections as words (where you are is underlined;
 * the one the remote is on turns white), then the tools as icons. No background of its own: the
 * page's picture shows behind it.
 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun TopMenu(vm: LibraryViewModel, state: AppState, modifier: Modifier = Modifier) {
    val sections = rememberSections(vm, state)
    val items = rememberTvMenu(vm, state)
    if (arrangeMenuForTest) ArrangeMenuDialog(vm, state) { arrangeMenuForTest = false }
    val screen = vm.screen
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val searching = screen == Screen.LIBRARY && (cinemaSearchOpen || vm.query.isNotEmpty())
    val playlist = vm.playlist
    val kids = vm.kidsActive
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    val unread = if (kids) 0 else state.notices.count { !it.read }
    // 8.55 (the owner picked "C, floating dock"): every section and tool as an icon in one see-through capsule in
    // the middle, the clock on the right. No names: the icons speak for themselves. On the left the profile's
    // picture (8.75; it was the app's mark), as in every look.
    // (10.3, the owner: "the same bar in every look", glass, icons only) one menu for every look: the glass capsule,
    // the same icons in the same order (Classic's flat box and its date line are gone), the time on the right on
    // every page.
    Row(
        modifier
            .fillMaxWidth()
            .height(TOP_MENU_HEIGHT)
            .padding(start = TV_SAFE_SIDE, end = TV_SAFE_SIDE, top = TV_SAFE_TOP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // (8.91) The same room on both sides, so the menu sits in the middle of the screen whatever is on the right.
        // (12.2) Just the time's own room: the rest goes to the buttons, whose names touched their edges.
        val side = 88.dp
        Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) { ProfileCorner(vm, state, 38.dp) }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            // 8.49: the remote resting on a section opens it; coming up from the page lands on the one open.
            val requesters = remember(sections) { sections.associateWith { androidx.compose.ui.focus.FocusRequester() } }
            // (A section left out of the menu: the remote coming up lands where Compose puts it.)
            val fallback = requesters[current]?.takeIf { current != null && items.any { TvMenu.section(it) == current } } ?: androidx.compose.ui.focus.FocusRequester.Default
            val startFocus = remember { MenuStartFocus() }
            // (10.5, the owner: moving between pages should be easier) Back (or the remote's Menu key) from a page
            // brings the remote up here, onto the page open, before Back goes Home or asks to leave.
            val asked = MenuFocus.asked
            androidx.compose.runtime.LaunchedEffect(asked) {
                if (asked == 0) return@LaunchedEffect
                val target = requesters[current]?.takeIf { fallback != androidx.compose.ui.focus.FocusRequester.Default } ?: return@LaunchedEffect
                repeat(5) {
                    if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                    kotlinx.coroutines.delay(40)
                }
            }
            androidx.compose.runtime.DisposableEffect(Unit) {
                MenuFocus.shown++
                onDispose {
                    MenuFocus.shown--
                    MenuFocus.inMenu = false
                    vm.menuFocused(false)
                }
            }
            // (10.6) Each button's width: what the screen leaves between the picture and the clock, shared by them all.
            val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
            val count = items.size + (if (vm.profilesWanted(state)) 1 else 0)
            val itemW = ((screenW - TV_SAFE_SIDE * 2 - side * 2 - 24.dp - 12.dp - 20.dp) / count.coerceAtLeast(1) - 2.dp)
                .coerceIn(56.dp, 76.dp)
            androidx.compose.runtime.CompositionLocalProvider(LocalMenuItemWidth provides itemW) {
            Row(
                Modifier
                    // (12.0, found on the TV emulator) Left or Right past the end of a row on the page went up here: the
                    // menu is only reached by Up (or Back).
                    .focusProperties {
                        onEnter = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                    }
                    .focusGroup()
                    .onFocusChanged {
                        // (10.9) Where the page was as the remote came up: Back from Settings goes there, not to the
                        // last section it passed on the way.
                        if (it.hasFocus != MenuFocus.inMenu) vm.menuFocused(it.hasFocus)
                        MenuFocus.inMenu = it.hasFocus
                    }
                    .glass(RoundedCornerShape(50))
                    // (8.74) The whole capsule: coming up from the page lands on the open section
                    // (not on the nearest icon), and so does the remote's first visit after the app starts.
                    .focusRestorer(fallback)
                    .firstFocusOnSection(requesters[current]?.takeIf { fallback != androidx.compose.ui.focus.FocusRequester.Default }, startFocus)
                    // (Scrolls sideways if a narrow screen can't hold every icon: none is ever out of reach.)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // (8.77) The items in the order chosen (Settings → Look & start → Arrange the menu): up to the last
                // section in the sections' row, the rest after the thin line.
                val end = TvMenu.sectionsEnd(items)
                val item: @Composable (String) -> Unit = { key ->
                    val s = TvMenu.section(key)
                    if (s != null) {
                        val selected = screen == Screen.LIBRARY && !searching && s == current
                        // (Not while searching, 8.51: passing over the sections lost the search and its results.)
                        MenuTool(navIcon(s), navLabel(s), selected = selected, mark = true, requester = requesters.getValue(s), openOnFocus = !selected && !searching) {
                            cinemaSearchOpen = false
                            vm.openSection(s)
                        }
                    } else when (key) {
                        TvMenu.SEARCH -> MenuTool(tvMenuIcon(key), "Search", selected = searching) {
                            // On the lists: their own search (this section's). From any other page (8.48): everything.
                            if (screen == Screen.LIBRARY) cinemaSearchOpen = true else vm.openSearch()
                        }
                        TvMenu.GUIDE -> MenuTool(tvMenuIcon(key), "TV guide", selected = screen == Screen.GUIDE) { vm.openFromMenu(Screen.GUIDE) }
                        TvMenu.SPORTS -> MenuTool(
                            tvMenuIcon(key), "Sports", selected = screen == Screen.SPORTS, mark = true,
                            // (11.7) Among the sections it opens as they do, by the remote resting on it.
                            openOnFocus = screen != Screen.SPORTS && !searching && items.indexOf(key) < TvMenu.sectionsEnd(items),
                        ) {
                            cinemaSearchOpen = false
                            vm.openSports()
                        }
                        TvMenu.PLAYLISTS -> MenuTool(tvMenuIcon(key), "Playlists") { vm.switcherOpen = true }
                        TvMenu.RECORDINGS -> MenuTool(tvMenuIcon(key), "Recordings", selected = screen == Screen.RECORDINGS, dot = recordingNow) {
                            vm.openFromMenu(Screen.RECORDINGS)
                        }
                        TvMenu.DOWNLOADS -> MenuTool(tvMenuIcon(key), "Downloads", selected = screen == Screen.DOWNLOADS) { vm.openFromMenu(Screen.DOWNLOADS) }
                        TvMenu.NEWS -> MenuTool(tvMenuIcon(key), "What's new", selected = screen == Screen.NOTICES, dot = unread > 0) {
                            vm.openFromMenu(Screen.NOTICES)
                        }
                        TvMenu.UPDATE -> MenuTool(tvMenuIcon(key), "Update playlist", enabled = !vm.loading) { playlist?.let { vm.open(it, refresh = true) } }
                        else -> MenuTool(tvMenuIcon(key), "Settings", selected = screen in SETTINGS_SCREENS) { vm.openFromMenu(Screen.SETTINGS) }
                    }
                }
                if (end > 0) {
                    Row(
                        Modifier.focusRestorer(fallback).notesSideways().menuSections(startFocus),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items.take(end).forEach { item(it) }
                    }
                    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(34.dp).background(Paper.copy(alpha = 0.25f)))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items.drop(end).forEach { item(it) }
                    if (vm.profilesWanted(state)) ProfileButton(state, kids) { vm.choosingProfile = true }
                }
            }
            }
        }
        // (10.3) The time on every page, in the same place (Settings and Recordings no longer show their own).
        Box(Modifier.width(side), contentAlignment = Alignment.CenterEnd) { Clock() }
    }
}

/**
 * One icon of the menu (8.55: no name, the owner): a see-through circle grows round it while the remote is on
 * it, and a small dot under it marks the section that is open. Its name is read out (contentDescription).
 */
@Composable
private fun MenuTool(
    icon: Painter,
    label: String,
    selected: Boolean = false,
    dot: Boolean = false,
    enabled: Boolean = true,
    /** A section (8.42): where you are also gets the small orange dot under it. */
    mark: Boolean = false,
    requester: androidx.compose.ui.focus.FocusRequester? = null,
    /** A section not open yet (8.49): the remote resting on it opens it. */
    openOnFocus: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // (8.48) Only while the focus moves; read in the draw phase.
    val lit by androidx.compose.animation.core.animateFloatAsState(
        if (focused) 1f else 0f,
        androidx.compose.animation.core.tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS),
        label = "menuTool",
    )
    val paper = Paper
    val signal = Signal
    val markIt = mark && selected
    // (10.6, the owner picked "B") the icon with its name under it; a rounded box lights up under the remote and a
    // short orange line under the name marks the section open.
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .width(LocalMenuItemWidth.current)
            .height(58.dp)
            .guideAnchor(label)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .openOnRest(openOnFocus && enabled && mark, onOpen = onClick)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (lit > 0.01f) {
                    val r = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx())
                    val edge = 1.5.dp.toPx()
                    drawRoundRect(paper.copy(alpha = GLASS_LIT_FILL * lit), cornerRadius = r)
                    drawRoundRect(
                        paper.copy(alpha = 0.8f * lit),
                        topLeft = androidx.compose.ui.geometry.Offset(edge / 2, edge / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - edge, size.height - edge),
                        cornerRadius = r,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(edge),
                    )
                }
                if (markIt) {
                    val y = size.height - 4.dp.toPx()
                    drawLine(signal, androidx.compose.ui.geometry.Offset(size.width / 2 - 9.dp.toPx(), y), androidx.compose.ui.geometry.Offset(size.width / 2 + 9.dp.toPx(), y), strokeWidth = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            .clip(shape)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (enabled) paper.copy(alpha = if (focused || selected) 1f else 0.82f) else Faint
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Text(
                label,
                fontFamily = Sans,
                // (The names stay whole on a device with large text: there is no more room for them.)
                // (11.3) The three widest a little smaller where ten buttons share the menu: it said "Downlo…".
                fontSize = (if (LocalMenuItemWidth.current < 66.dp && label in WIDE_LABELS) 10.sp else 11.sp).atMost(1f),
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (enabled) paper.copy(alpha = if (focused || selected) 1f else 0.7f) else Faint,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, start = 1.dp, end = 1.dp),
            )
        }
        if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = (-12).dp, y = 7.dp).size(7.dp).background(Signal, CircleShape))
    }
}

/** Settings → Appearance → Look: one of the two looks, with a small drawing of it. */
@Composable
internal fun LookOption(
    label: String, about: String, selected: Boolean, look: String, modifier: Modifier = Modifier,
    /** (12.2) A phone: the drawing at the left and the words beside it (three side by side broke their words in two). */
    line: Boolean = false,
    onClick: () -> Unit,
) {
    val cinema = look == "cinema"
    val shape = RoundedCornerShape(12.dp)
    val block = RoundedCornerShape(4.dp)
    val drawing: @Composable () -> Unit = {
        Box(
            (if (line) Modifier.width(124.dp) else Modifier.fillMaxWidth()).height(84.dp).clip(RoundedCornerShape(8.dp))
                .then(
                    Modifier.background(if (cinema) Ink3 else Ink2),
                )
                .padding(7.dp),
        ) {
            if (cinema) {
                // Words along the top, a name over a full picture, big cards along the bottom.
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(4) { i -> Box(Modifier.width(14.dp).height(3.dp).clip(block).background(if (i == 0) Paper else Faint)) }
                    }
                    Box(Modifier.width(54.dp).height(7.dp).clip(block).background(Paper))
                    Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { Box(Modifier.weight(1f).fillMaxHeight().clip(block).background(Ink)) }
                    }
                }
            } else if (look == "glass") {
                // Glass (12.1): the picture is the whole box, a name over it and a see-through list at its foot.
                Box(Modifier.fillMaxSize().clip(block).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Signal.copy(alpha = 0.75f), Amber.copy(alpha = 0.45f), Ink)))) {
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.width(46.dp).height(6.dp).clip(block).background(Color.White))
                        Column(Modifier.fillMaxWidth().clip(block).background(Color.Black.copy(alpha = 0.5f)).padding(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(3) { i ->
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(Modifier.width(12.dp).height(6.dp).clip(block).background(Color.White.copy(alpha = 0.35f)))
                                    Box(Modifier.weight(1f).height(6.dp).clip(block).background(Color.White.copy(alpha = if (i == 1) 0.95f else 0.25f)))
                                }
                            }
                        }
                    }
                }
            } else {
                // Classic (8.60; its menu is along the top since 8.73): a picture and what's on, the guide's rows under it.
                // (11.3) Grid's own drawing: no menu, what's on at the left and the picture at the right.
                val grid = look == "grid"
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!grid) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(4) { i -> Box(Modifier.width(14.dp).height(3.dp).clip(block).background(if (i == 0) Paper else Faint)) }
                            }
                        }
                        Row(Modifier.fillMaxWidth().height(if (grid) 26.dp else 20.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (!grid) Box(Modifier.width(36.dp).fillMaxHeight().clip(block).background(Ink))
                            Column(if (grid) Modifier.weight(1f) else Modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.width(36.dp).height(5.dp).clip(block).background(Paper))
                                Box(Modifier.width(26.dp).height(3.dp).clip(block).background(Faint))
                            }
                            if (grid) Box(Modifier.width(44.dp).fillMaxHeight().clip(block).background(Ink))
                        }
                        repeat(4) { i ->
                            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.width(16.dp).fillMaxHeight().clip(block).background(Ink3))
                                Box(Modifier.weight(if (i % 2 == 0) 1.4f else 0.8f).fillMaxHeight().clip(block).background(if (i == 1) Paper else Ink3))
                                Box(Modifier.weight(1f).fillMaxHeight().clip(block).background(Ink3))
                            }
                        }
                    }
                }
            }
        }
    }
    val name = @Composable { Text(label, fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Paper else Muted, maxLines = 1, modifier = Modifier.padding(start = 2.dp)) }
    val frame = modifier
        .focusRing(shape)
        .clip(shape)
        .border(if (selected) 2.dp else 1.dp, if (selected) Paper else Hairline, shape)
        .clickable(onClick = onClick)
        .padding(8.dp)
    if (line) {
        Row(frame, verticalAlignment = Alignment.CenterVertically) {
            drawing()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                name()
                Text(about, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = Muted, modifier = Modifier.padding(start = 2.dp, top = 2.dp))
            }
        }
    } else {
        Column(frame) {
            drawing()
            Spacer(Modifier.height(8.dp))
            name()
            Text(about, fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Muted, minLines = 2, modifier = Modifier.padding(start = 2.dp, top = 2.dp))
        }
    }
}

/**
 * (10.5) The TV's menu along the top: whether the remote is in it, and asking for the remote to go there (Back or
 * Menu pressed on a page). Only while the menu is on screen ([shown]).
 */
object MenuFocus {
    var inMenu by androidx.compose.runtime.mutableStateOf(false)
    var asked by androidx.compose.runtime.mutableIntStateOf(0)
    @Volatile var shown = 0

    /** True when the remote was sent up to the menu (it wasn't there); false: Back does what it did before. */
    fun bringUp(): Boolean {
        if (shown <= 0 || inMenu) return false
        asked++
        return true
    }

    /** (11.3) Grid's lists have no menu along the top: the remote's Menu key opens their own from the left (set by LibraryScreen). */
    var gridMenu: (() -> Boolean)? = null

    /** The remote's Menu key: up to the menu along the top, or Grid's menu over the page. */
    fun menuKey(): Boolean = bringUp() || gridMenu?.invoke() == true
}
