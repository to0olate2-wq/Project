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
import androidx.compose.material3.Text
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
 * The Cinema look (8.18; Settings → Appearance → Look, this device's). What differs from Spotlight:
 *  - TV: the menu is words along the top of the screen (ShellMode.TOP) instead of the rail, with
 *    the tools (search, guide, recordings…) as icons beside them that show their name while the
 *    remote is on them. The page's own top bar is only drawn while searching.
 *  - TV, Home / Films / Series: the picture fills the screen behind everything; the panel under
 *    the menu (CinemaPanel, Spotlight.kt) shows the card the remote is on, with Play, More info and
 *    My list; the rows move under it.
 *  - Everywhere: "Continue watching" is a row of big cards named "Up next", on Home with the
 *    live channel watched last in it.
 *  - A phone held upright: a taller picture and a My list button; the bar along the bottom stays.
 * Tablets and phones on their side keep the rail. Live TV, the player, Settings and the other
 * pages are the same in both looks.
 */

/** The height of the menu along the top of a TV (the Cinema look). */
/**
 * (9.5) The TV's safe area (Google's TV layouts: 48 dp at the sides, 27 dp at the top), so a TV or box that zooms
 * the picture a little (overscan) never cuts the menu or the first letters of a page. Pictures behind the pages
 * still fill the screen. The menu row keeps its 56 dp; [TOP_MENU_HEIGHT] adds the room above it.
 */
val TV_SAFE_TOP = 22.dp
val TV_SAFE_SIDE = 48.dp
val TOP_MENU_HEIGHT = 56.dp + TV_SAFE_TOP

/** The Cinema look on a TV: the search box is open under the menu (it is also shown while there is something typed). */
internal var cinemaSearchOpen by mutableStateOf(false)

/** (8.75) Classic's menu: the day and the time ("Sat 6 Dec · 20:45"), as on a set-top box. */
@Composable
private fun ClassicDateTime() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val format = remember(context) {
        val time = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        java.text.SimpleDateFormat("EEE d MMM · $time", java.util.Locale.getDefault())
    }
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    Text(format.format(java.util.Date(now)), style = Tabular.copy(fontSize = 15.sp), color = Paper, maxLines = 1, softWrap = false)
}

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
    // (8.75) Classic: one flat bar across the screen, the icons from the left, the date and time on the right.
    val classic = isClassic()
    val bar = Ink2
    val line = Hairline
    Row(
        modifier
            .fillMaxWidth()
            .height(TOP_MENU_HEIGHT)
            .padding(start = TV_SAFE_SIDE, end = TV_SAFE_SIDE, top = TV_SAFE_TOP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // (8.91) The same room on both sides, so the menu sits in the middle of the screen whatever is on the right.
        val side = if (classic) 150.dp else 72.dp
        Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) { ProfileCorner(vm, state, 38.dp) }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            // 8.49: the remote resting on a section opens it; coming up from the page lands on the one open.
            val requesters = remember(sections) { sections.associateWith { androidx.compose.ui.focus.FocusRequester() } }
            // (A section left out of the menu: the remote coming up lands where Compose puts it.)
            val fallback = requesters[current]?.takeIf { current != null && items.any { TvMenu.section(it) == current } } ?: androidx.compose.ui.focus.FocusRequester.Default
            val startFocus = remember { MenuStartFocus() }
            Row(
                Modifier
                    // (8.91, the owner) Classic: a flat box in the middle, as the other looks' capsules.
                    .then(if (classic) Modifier.clip(RoundedCornerShape(12.dp)).background(bar, RoundedCornerShape(12.dp)).border(1.dp, line, RoundedCornerShape(12.dp)) else Modifier.glass(RoundedCornerShape(50)))
                    // (8.74) The whole capsule, as in Aura: coming up from the page lands on the open section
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
                        // (Classic, 8.75: the guide marked like a section when it sits among them.)
                        TvMenu.GUIDE -> MenuTool(tvMenuIcon(key), "TV guide", selected = screen == Screen.GUIDE, mark = classic) { vm.screen = Screen.GUIDE }
                        TvMenu.SPORTS -> MenuTool(tvMenuIcon(key), "Sports") { vm.openSports() }
                        TvMenu.PLAYLISTS -> MenuTool(tvMenuIcon(key), "Playlists") { vm.switcherOpen = true }
                        TvMenu.RECORDINGS -> MenuTool(tvMenuIcon(key), "Recordings", selected = screen == Screen.RECORDINGS, dot = recordingNow) {
                            vm.screen = Screen.RECORDINGS
                        }
                        TvMenu.DOWNLOADS -> MenuTool(tvMenuIcon(key), "Downloads", selected = screen == Screen.DOWNLOADS) { vm.screen = Screen.DOWNLOADS }
                        TvMenu.NEWS -> MenuTool(tvMenuIcon(key), "What's new", selected = screen == Screen.NOTICES, dot = unread > 0) {
                            vm.screen = Screen.NOTICES
                        }
                        TvMenu.UPDATE -> MenuTool(tvMenuIcon(key), "Update playlist", enabled = !vm.loading) { playlist?.let { vm.open(it, refresh = true) } }
                        else -> MenuTool(tvMenuIcon(key), "Settings", selected = screen in SETTINGS_SCREENS) { vm.screen = Screen.SETTINGS }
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
                    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(22.dp).background(Paper.copy(alpha = 0.25f)))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items.drop(end).forEach { item(it) }
                    if (vm.profilesWanted(state)) ProfileButton(state, kids) { vm.choosingProfile = true }
                }
            }
        }
        // (Settings, Recordings and the like show the time in their own heading.)
        Box(Modifier.width(side), contentAlignment = Alignment.CenterEnd) {
            if (classic) ClassicDateTime() else if (screen == Screen.LIBRARY) Clock()
        }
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
    // (8.75) Classic: flat, a rounded square under the remote and a bar under the open section.
    val flat = isClassic()
    Box(
        Modifier
            .size(40.dp)
            .guideAnchor(label)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .openOnRest(openOnFocus && enabled && mark, onOpen = onClick)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (flat) {
                    val r = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
                    if (lit > 0.01f) {
                        drawRoundRect(paper.copy(alpha = 0.14f * lit), cornerRadius = r)
                        drawRoundRect(paper.copy(alpha = 0.85f * lit), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                    }
                    if (markIt) {
                        val w = 3.dp.toPx()
                        drawRect(signal, topLeft = androidx.compose.ui.geometry.Offset(8.dp.toPx(), size.height - w), size = androidx.compose.ui.geometry.Size(size.width - 16.dp.toPx(), w))
                    }
                    return@drawBehind
                }
                if (lit > 0.01f) {
                    drawCircle(paper.copy(alpha = GLASS_LIT_FILL * lit))
                    drawCircle(paper.copy(alpha = 0.8f * lit), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
                if (markIt) drawCircle(signal, radius = 2.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height - 4.dp.toPx()))
            }
            .clip(if (flat) RoundedCornerShape(6.dp) else CircleShape)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) paper.copy(alpha = if (focused || selected) 1f else 0.82f) else Faint,
            modifier = Modifier.size(20.dp),
        )
        if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = (-7).dp, y = 7.dp).size(7.dp).background(Signal, CircleShape))
    }
}

/** Settings → Appearance → Look: one of the two looks, with a small drawing of it. */
@Composable
internal fun LookOption(label: String, about: String, selected: Boolean, look: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cinema = look == "cinema"
    val shape = RoundedCornerShape(12.dp)
    val block = RoundedCornerShape(3.dp)
    Column(
        modifier
            .focusRing(shape)
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Signal else Hairline, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(8.dp))
                .then(
                    if (look == "aura") {
                        Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF243038), Color(0xFF4A3226), Color(0xFF1C1B1E))))
                    } else {
                        Modifier.background(if (cinema) Ink3 else Ink2)
                    },
                )
                .padding(7.dp),
        ) {
            if (look == "aura") {
                // Aura (8.73): a capsule menu in the middle, the lists, the channels, the picture and what's next.
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            repeat(4) { i -> Box(Modifier.width(12.dp).height(4.dp).clip(block).background(if (i == 1) Color.White else Color.White.copy(alpha = 0.4f))) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Column(Modifier.width(16.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(5) { i -> Box(Modifier.fillMaxWidth().height(3.dp).clip(block).background(Color.White.copy(alpha = if (i == 3) 0.8f else 0.3f))) }
                        }
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(5) { i -> Box(Modifier.fillMaxWidth().weight(1f).clip(block).background(Color.White.copy(alpha = if (i == 0) 0.3f else 0.1f))) }
                        }
                        Column(Modifier.width(26.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.fillMaxWidth().height(17.dp).clip(block).background(Color.Black.copy(alpha = 0.6f)))
                            Box(Modifier.fillMaxWidth().weight(1f).clip(block).background(Color.White.copy(alpha = 0.12f)))
                        }
                    }
                }
            } else if (cinema) {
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
            } else {
                // Classic (8.60): the menu at the side, a picture and what's on at the top, the guide's rows under it.
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.width(9.dp).fillMaxHeight().clip(block).background(Ink3))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.width(40.dp).fillMaxHeight().clip(block).background(Ink))
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.width(36.dp).height(5.dp).clip(block).background(Paper))
                                Box(Modifier.width(26.dp).height(3.dp).clip(block).background(Faint))
                            }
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
        Spacer(Modifier.height(8.dp))
        Text(label, fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Paper else Muted, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
        Text(about, fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Muted, minLines = 2, modifier = Modifier.padding(start = 2.dp, top = 2.dp))
    }
}
