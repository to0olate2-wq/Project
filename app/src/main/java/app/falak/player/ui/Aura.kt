package app.falak.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GroupFolders
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.isDividerName
import app.falak.player.record.RecState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.repo
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.focus.focusRestorer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import java.util.Date

/*
 * The Aura look (8.73; the owner sent another app's pictures from Reddit and asked for a new look "with the same
 * details, without mistakes"). What it changes; everything else is the Cinema look's:
 *  - TV: the menu is one glass capsule along the top, centred: Home, Live TV, Series and Movies as an icon and a
 *    word, then the tools as icons (sports, search, TV guide…); the profile's picture on the left ([AuraTopMenu]).
 *  - TV, Home / Series / Movies: the picture fills the screen, the title under the remote (or the featured ones in
 *    turn) in big spaced letters with its year, kinds and rating, its story and one button ([AuraPanel]).
 *  - TV, Live TV ([AuraLive]): the lists on the left (Favorites, Recently watched, Recently added, the groups),
 *    the channels in the middle (what's on, its times and how far it has gone), the picture of the channel the
 *    remote is on and what comes next on the right; "Group ›" opens the guide view ([AuraGuide]): the picture
 *    and what's on above the channels' programmes. The logo's colour glows softly behind the page.
 *  - Phones: the bar has names under its icons and is yours to arrange ([AuraBar], [ArrangeBarDialog]).
 * Not taken from the pictures: a music section (playlists have no music).
 */

/** The side list's own lines in the Aura look's Live TV (a group otherwise). */
internal const val AURA_FAV = "\u0001fav"
internal const val AURA_RECENT = "\u0001recent"
internal const val AURA_ADDED = "\u0001added"
internal val AURA_LINES = setOf(AURA_FAV, AURA_RECENT, AURA_ADDED)

/** Screen tests: the channel row drawn as under the remote (rows can't take the focus in touch mode). */
internal var auraFocusedForTest by mutableStateOf<String?>(null)

/** Screen tests: "Arrange tab bar" open over the page (phones). */
internal var arrangeBarForTest by mutableStateOf(false)

/** How long the remote rests on a channel before its picture plays (as the Classic look). */
private const val AURA_DWELL_MS = 1_000L

/** How long the remote rests on a line of the side list before its channels show. */
private const val AURA_LINE_REST_MS = 300L

// ---------------------------------------------------------------------------------------------------------------
// The menu along the top (TV)
// ---------------------------------------------------------------------------------------------------------------

/**
 * The Aura look's menu on a TV: the profile's picture on the left, then one glass capsule in the middle with the
 * sections as an icon and a word (the one open lit), and the tools as icons. Sections open when the remote rests
 * on them (as the Cinema look's).
 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun AuraTopMenu(vm: LibraryViewModel, state: AppState, modifier: Modifier = Modifier) {
    val sections = rememberSections(vm, state)
    // As in the pictures: Home, Live TV, Series, Movies; Favorites and Recently watched (once used) after them; then
    // the tools. (8.77) In the order chosen in Settings → Look & start → Arrange the menu (TvMenu).
    val items = rememberTvMenu(vm, state)
    if (arrangeMenuForTest) ArrangeMenuDialog(vm, state) { arrangeMenuForTest = false }
    val shown = items.mapNotNull { TvMenu.section(it) }
    val screen = vm.screen
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val searching = screen == Screen.LIBRARY && (cinemaSearchOpen || vm.query.isNotEmpty())
    val playlist = vm.playlist
    val kids = vm.kidsActive
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    val unread = if (kids) 0 else state.notices.count { !it.read }
    val requesters = remember(shown) { shown.associateWith { FocusRequester() } }
    val fallback = requesters[current] ?: FocusRequester.Default
    val startFocus = remember { MenuStartFocus() }
    // Up from the page lands on the section open (not on the picture on the left, the nearest to the page's
    // left edge: the TV emulator showed it, 8.73).
    Row(
        modifier.fillMaxWidth().height(TOP_MENU_HEIGHT).focusRestorer(fallback).firstFocusOnSection(requesters[current], startFocus).padding(start = TV_SAFE_SIDE, end = TV_SAFE_SIDE, top = TV_SAFE_TOP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Who's watching: the profile's picture, as in the pictures. Only a picture for the remote (the TV emulator
        // showed Up landing on it, the nearest thing to the page's left edge); switching profiles is the capsule's
        // last button when there are profiles. A touch on it still opens the switch.
        ProfileCorner(vm, state, 38.dp)
        // (9.5) The safe area took 40 dp of the row: the capsule's room, the words' padding and the tools are a
        // little tighter so every item still shows (Settings had gone out of view at the end).
        Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF15161A).copy(alpha = 0.62f), RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    // (Scrolls sideways if a narrow screen can't hold every icon: none is ever out of reach.)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val end = TvMenu.sectionsEnd(items)
                val item: @Composable (String) -> Unit = { key ->
                    val s = TvMenu.section(key)
                    if (s != null) {
                        val selected = screen == Screen.LIBRARY && !searching && s == current
                        AuraTab(
                            navIcon(s),
                            navLabel(s),
                            // Favorites and Recently watched: icons only, as the tools.
                            word = s != Section.FAVORITES && s != Section.RECENT,
                            selected = selected,
                            requester = requesters.getValue(s),
                            openOnFocus = !selected && !searching,
                        ) {
                            cinemaSearchOpen = false
                            vm.openSection(s)
                        }
                    } else when (key) {
                        TvMenu.SPORTS -> AuraTab(tvMenuIcon(key), "Sports", word = false) { vm.openSports() }
                        TvMenu.PLAYLISTS -> AuraTab(tvMenuIcon(key), "Playlists", word = false) { vm.switcherOpen = true }
                        TvMenu.SEARCH -> AuraTab(tvMenuIcon(key), "Search", word = false, selected = searching) {
                            if (screen == Screen.LIBRARY) cinemaSearchOpen = true else vm.openSearch()
                        }
                        TvMenu.GUIDE -> AuraTab(tvMenuIcon(key), "TV guide", word = false, selected = screen == Screen.GUIDE) { vm.screen = Screen.GUIDE }
                        TvMenu.RECORDINGS -> AuraTab(tvMenuIcon(key), "Recordings", word = false, selected = screen == Screen.RECORDINGS, dot = recordingNow) {
                            vm.screen = Screen.RECORDINGS
                        }
                        TvMenu.DOWNLOADS -> AuraTab(tvMenuIcon(key), "Downloads", word = false, selected = screen == Screen.DOWNLOADS) { vm.screen = Screen.DOWNLOADS }
                        TvMenu.NEWS -> AuraTab(tvMenuIcon(key), "What's new", word = false, selected = screen == Screen.NOTICES, dot = unread > 0) {
                            vm.screen = Screen.NOTICES
                        }
                        TvMenu.UPDATE -> AuraTab(tvMenuIcon(key), "Update playlist", word = false, enabled = !vm.loading) { playlist?.let { vm.open(it, refresh = true) } }
                        else -> AuraTab(tvMenuIcon(key), "Settings", word = false, selected = screen in SETTINGS_SCREENS) { vm.screen = Screen.SETTINGS }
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
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items.drop(end).forEach { item(it) }
                    if (vm.profilesWanted(state)) ProfileButton(state, kids) { vm.choosingProfile = true }
                }
            }
        }
        // (8.91) The time on the right, as in the other looks (Settings and the like show it in their own heading).
        if (screen == Screen.LIBRARY) Clock() else Spacer(Modifier.width(38.dp))
    }
}

/** Sports from the menu: the lists open with the day's matches over them. */
internal fun LibraryViewModel.openSports() {
    if (screen != Screen.LIBRARY) screen = Screen.LIBRARY
    sportsAsked = true
}

/**
 * One item of the capsule: an icon and its word (the sections) or the icon alone (the tools). The section open is
 * a lit pill; the one the remote is on is brighter.
 */
@Composable
private fun AuraTab(
    icon: Painter,
    label: String,
    word: Boolean = true,
    selected: Boolean = false,
    dot: Boolean = false,
    enabled: Boolean = true,
    requester: FocusRequester? = null,
    openOnFocus: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // (Only while the focus moves; read in the draw phase.)
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS), label = "auraTab")
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .height(38.dp)
            .then(if (word) Modifier else Modifier.width(38.dp))
            .guideAnchor(label)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .openOnRest(openOnFocus && enabled && word, onOpen = onClick)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                val fill = (if (selected) 0.16f else 0f) + 0.16f * lit
                if (fill > 0.005f) drawRoundRect(Color.White.copy(alpha = fill), cornerRadius = r)
                if (lit > 0.01f) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.7f * lit),
                        cornerRadius = r,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                    )
                }
            }
            .clip(shape)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (word) 10.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(
                icon,
                contentDescription = if (word) null else label,
                tint = Color.White.copy(alpha = if (!enabled) 0.35f else if (selected || focused) 1f else 0.82f),
                modifier = Modifier.size(18.dp),
            )
            if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).size(7.dp).background(Signal, CircleShape))
        }
        if (word) {
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = if (selected || focused) 1f else 0.82f),
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The panel over the picture (TV: Home, Series, Movies)
// ---------------------------------------------------------------------------------------------------------------

/** Height of the Aura look's panel under the menu (TV): a row of big cards still fits under it on 540 dp. */
val AURA_PANEL = HOME_HEAD

/**
 * The title under the remote (or, before a card has the remote, the featured ones in turn): its name in big spaced
 * letters, "2026 · Drama · 1 h 52 min", its ratings, its story and one button. While the featured ones are shown,
 * ‹ › beside the button (and Left / Right on it) go to the one before or after, with dots for where you are.
 */
@Composable
fun AuraPanel(
    vm: LibraryViewModel,
    ch: Channel?,
    featured: Boolean,
    count: Int,
    current: Int,
    onCurrent: (Int) -> Unit,
    onPrimary: (Channel) -> Unit,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val epg by vm.epg.collectAsStateWithLifecycle()
    val tap = LocalCardTap.current
    val back = LocalReturnFocus.current?.row == HERO_ROW
    val context = LocalContext.current
    val repo = remember { context.repo }
    Column(modifier.fillMaxWidth().height(AURA_PANEL).onFocusChanged { onFocus(it.hasFocus) }) {
        Box(Modifier.fillMaxWidth(0.6f).weight(1f).padding(start = 4.dp, top = 8.dp)) {
            if (ch != null) {
                Crossfade(targetState = ch, label = "auraPanel", animationSpec = tween(180)) { item ->
                    val info = vm.heroInfo[item.id]
                    val now = System.currentTimeMillis()
                    // The IMDb rating once the title's details are here (the remote has rested on it).
                    val type = if (item.isSeriesFolder || item.kind == Kind.SERIES) "series" else "movie"
                    val imdb = rememberScores(if (info == null || item.kind == Kind.LIVE) null else item.id + "|" + info.year, type) {
                        val (name, year) = app.falak.player.data.TitleMatch.clean(item.name)
                        repo.imdbFor(type, name, year ?: info?.year?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toInt() })
                    }
                    Column {
                        AuraTitle(if (item.kind == Kind.LIVE) Epg.current(epg[item.epgKey], now)?.shownTitle ?: item.name else item.name)
                        Spacer(Modifier.height(8.dp))
                        val meta = if (item.kind == Kind.LIVE) {
                            val cur = Epg.current(epg[item.epgKey], now)
                            listOfNotNull(item.name, cur?.let { minutesLeft(it, now) })
                        } else {
                            listOfNotNull(
                                info?.year?.takeIf { it.isNotBlank() }?.take(4),
                                *info?.genre?.split(',', '/')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(2)?.toTypedArray().orEmpty(),
                                info?.duration?.takeIf { it.isNotBlank() },
                                item.info.takeIf { it.isNotBlank() },
                            )
                        }
                        if (meta.isNotEmpty()) {
                            Text(meta.joinToString("  ·  "), fontFamily = Sans, fontSize = 14.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val provider = ratingLabel(info?.rating?.takeIf { it.isNotBlank() } ?: item.rating)
                        if (imdb != null || provider != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                imdb?.let { RatingChip("IMDb", it.removePrefix("IMDb ").trim(), Color(0xFFF5C518)) }
                                if (imdb == null) provider?.let { RatingChip("★", it.removePrefix("★").trim(), Color(0xFF7FD3F7)) }
                            }
                        }
                        val story = if (item.kind == Kind.LIVE) Epg.current(epg[item.epgKey], now)?.desc else info?.plot
                        story?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, fontFamily = Sans, fontSize = 15.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.88f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (ch != null) {
            // (8.91) The button first, at the page's edge as in the other looks; ‹ dots › after it.
            Row(Modifier.padding(start = 4.dp, bottom = HOME_BUTTONS_BOTTOM), verticalAlignment = Alignment.CenterVertically) {
                val many = featured && count > 1
                val prev = { onCurrent((current - 1 + count) % count) }
                val next = { onCurrent((current + 1) % count) }
                AuraButton(
                    when {
                        ch.kind == Kind.LIVE -> "Watch"
                        ch.isSeriesFolder -> "Episodes"
                        else -> "Play"
                    },
                    Modifier
                        .comeBackHere(HERO_ROW, ch.id, also = back)
                        .onPreviewKeyEvent { e ->
                            if (!many || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft -> { prev(); true }
                                Key.DirectionRight -> { next(); true }
                                else -> false
                            }
                        },
                ) {
                    tap?.invoke(HERO_ROW, ch.id)
                    onPrimary(ch)
                }
                if (many) {
                    Spacer(Modifier.width(14.dp))
                    AuraArrow(left = true, onClick = prev)
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(count.coerceAtMost(10)) { i ->
                            val on = i == current % 10
                            Box(
                                Modifier
                                    .size(width = if (on) 16.dp else 5.dp, height = 5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = if (on) 0.95f else 0.35f)),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    AuraArrow(left = false, onClick = next)
                }
            }
        }
    }
}

/** The name in big spaced capitals (the pictures show the title's own lettering there; we write it). */
@Composable
private fun AuraTitle(name: String) {
    val short = name.length <= 14
    Text(
        name.uppercase(),
        fontFamily = Sans,
        fontWeight = if (short) FontWeight.Light else FontWeight.Normal,
        fontSize = if (short) 40.sp else if (name.length <= 26) 32.sp else 26.sp,
        letterSpacing = if (short) 12.sp else 3.sp,
        lineHeight = if (short) 46.sp else 36.sp,
        color = Color.White,
        maxLines = if (short) 1 else 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** "IMDb 8.7": a small dark chip with the source in its colour. */
@Composable
private fun RatingChip(source: String, value: String, color: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(source, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = color)
        Spacer(Modifier.width(5.dp))
        Text(value, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.White)
    }
}

/**
 * The white pill of the pictures. White at rest too since 8.75 (the owner OK'd the pictures: "one white button");
 * the remote on it adds the app's focus ring around it.
 */
@Composable
internal fun AuraButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val ink = Color(0xFF111214)
    Row(
        modifier
            .height(44.dp)
            .focusRing(shape)
            .clip(shape)
            .background(Color.White, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ink, maxLines = 1)
    }
}

/** ‹ or › beside the button (touch; the remote uses Left / Right on the button itself). */
@Composable
private fun AuraArrow(left: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .focusProperties { canFocus = false }
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (left) "Previous" else "Next",
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(24.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The glow behind the page (Live TV)
// ---------------------------------------------------------------------------------------------------------------

/**
 * The page's colour: the picture or logo of what the remote is on, read at a few pixels and stretched over the
 * screen (that is the softness: no blur needed, so it costs a TV box nothing), darkened so the writing stays
 * clear. Nothing when there is no picture.
 */
@Composable
fun AuraGlow(url: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // (Two layers over the window's own dark background, no more: the emulator check showed every full-screen
    // layer costing on each frame while a small picture plays.)
    Box(modifier.fillMaxSize()) {
        Crossfade(targetState = url, animationSpec = tween(500), label = "auraGlow") { u ->
            if (!u.isNullOrBlank()) {
                val request = remember(u) {
                    ImageRequest.Builder(context).data(u).size(12, 8).allowHardware(false).memoryCacheKey("glow:$u").build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize().alpha(0.55f),
                )
            }
        }
        // Darker towards the bottom, so the writing stays clear.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x660E0F12), Color(0xB30E0F12), Color(0xE60E0F12))),
            ),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Live TV (TV): lists | channels | picture and what's next
// ---------------------------------------------------------------------------------------------------------------

/**
 * The Aura look's Live TV on a TV. The lists on the left (resting on one shows its channels), the channels in the
 * middle (resting on one plays it in the picture on the right; OK = full screen), the picture and the programme
 * with what comes next on the right (no picture when previews are off: the channels take the room). "Group ›"
 * above the channels opens the guide view of that list.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun AuraLive(
    vm: LibraryViewModel,
    title: String,
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    favorites: List<Channel>,
    recent: List<Channel>,
    added: List<Channel>,
    locked: Set<String>,
    dead: Set<String>,
    last: Channel?,
    epg: Map<String, List<Program>>,
    now: Long,
    livePreview: Boolean,
    onPlay: (List<Channel>, Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onLocked: (String) -> Unit,
    modifier: Modifier,
) {
    // The list picked: kept in the view model, so coming back from the player shows the same one.
    val firstGroup = remember(groups, locked) { groups.keys.firstOrNull { it !in locked } }
    val picked = vm.auraLiveGroup?.takeIf { it in AURA_LINES || it in groups }
        ?: (last?.group?.takeIf { it in groups && it !in locked } ?: (if (favorites.isNotEmpty()) AURA_FAV else firstGroup))
    val lockedHere = picked != null && picked in locked
    val channels: List<Channel> = remember(picked, groups, favorites, recent, added, dead, lockedHere) {
        if (lockedHere) {
            emptyList()
        } else {
            when (picked) {
                AURA_FAV -> favorites
                AURA_RECENT -> recent
                AURA_ADDED -> added
                null -> emptyList()
                else -> groups[picked].orEmpty()
            }.filter { it.id !in dead }
        }
    }
    val heading = when (picked) {
        AURA_FAV -> "Favorites"
        AURA_RECENT -> "Recently watched"
        AURA_ADDED -> "Recently added"
        null -> title
        else -> tree.title(picked)
    }
    if (vm.auraGuide && !lockedHere) {
        BackHandler { vm.auraGuide = false }
        AuraGuide(vm, channels, heading, last, epg, now, livePreview, onPlay, onLongPress, modifier)
        return
    }
    // The channel the remote is on (or the one shown before it came into the list).
    var focusedId by remember { mutableStateOf(auraFocusedForTest) }
    var inList by remember { mutableStateOf(false) }
    val shownCh = remember(channels, focusedId, last) {
        channels.firstOrNull { it.id == focusedId }
            ?: channels.firstOrNull { it.id == last?.id }
            ?: channels.firstOrNull { !isDividerName(it.name) }
    }
    LaunchedEffect(shownCh?.id) { vm.auraGlow = shownCh?.shownLogo }
    val sideRequester = remember { FocusRequester() }
    // One requester per line of the lists (the same modifiers on every line: a line never loses the remote by changing).
    val sideRequesters = remember { HashMap<String, FocusRequester>() }
    // One requester per row (the same kind of modifier on every row, so a row never loses the remote by changing).
    val rowRequesters = remember(channels) { HashMap<String, FocusRequester>() }
    val start = remember(channels) {
        val i = channels.indexOfFirst { it.id == (last?.id ?: "") }
        if (i >= 0) i else channels.indexOfFirst { !isDividerName(it.name) }.coerceAtLeast(0)
    }
    // The row Right (from the lists) and the page's opening bring the remote to: the one it was on in this list,
    // else the one watched last, else the first.
    val toList: () -> Boolean = {
        val id = channels.firstOrNull { it.id == focusedId }?.id ?: channels.getOrNull(start)?.id
        id != null && runCatching { rowRequesters[id]?.requestFocus() }.isSuccess && rowRequesters[id] != null
    }
    val listRequester = object {
        fun requestFocus() {
            if (!toList()) throw IllegalStateException("not there yet")
        }
    }
    // The remote starts on the channels once, as the page opens (not when another list is picked on the left, and not
    // when the page was opened by the remote resting on Live TV in the menu: it stays there, Down comes in).
    LaunchedEffect(Unit) {
        if (NavKeys.upDown() || NavKeys.restOpened()) return@LaunchedEffect
        repeat(12) {
            delay(60)
            if (runCatching { listRequester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Row(modifier) {
        AuraSide(
            vm, title, groups, tree, favorites.size, recent.size, added.size, locked, picked,
            requesters = sideRequesters,
            toList = { runCatching { listRequester.requestFocus() } },
            // (9.5) 16 dp narrower, and the gaps 8 dp each: the safe area's room comes out of these, not the names.
            modifier = Modifier.width(216.dp).fillMaxHeight().focusRequester(sideRequester),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // "DOCU & REALITY ›": OK opens the guide view of this list.
            Row(
                Modifier
                    .padding(bottom = 10.dp)
                    .focusRing(RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !lockedHere && channels.isNotEmpty()) { vm.auraGuide = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(heading.uppercase(), fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 0.5.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "TV guide", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
            }
            when {
                lockedHere -> AuraNote("This group is locked", "Unlock") { picked?.let(onLocked) }
                channels.isEmpty() -> AuraNote(
                    when (picked) {
                        AURA_FAV -> "No favorites yet. Hold OK on a channel to add it."
                        AURA_RECENT -> "Nothing watched yet."
                        AURA_ADDED -> "No channels added lately."
                        else -> "No channels here"
                    },
                    null,
                ) {}
                else -> {
                    val state = rememberLazyListState()
                    LaunchedEffect(channels) { runCatching { state.scrollToItem((start - 2).coerceAtLeast(0)) } }
                    val open by rememberUpdatedState(onPlay)
                    val long by rememberUpdatedState(onLongPress)
                    LazyColumn(
                        Modifier.fillMaxSize().onFocusChanged { inList = it.hasFocus },
                        state = state,
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
                            if (isDividerName(c.name)) {
                                Text(
                                    c.name.trim { !it.isLetterOrDigit() }.ifBlank { c.name },
                                    fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.2.sp,
                                    color = Color.White.copy(alpha = 0.45f), maxLines = 1,
                                    modifier = Modifier.padding(start = 12.dp, top = 6.dp),
                                )
                            } else {
                                AuraChannelRow(
                                    c,
                                    epg[c.epgKey],
                                    now,
                                    playing = livePreview && inList && c.id == shownCh?.id,
                                    modifier = Modifier
                                        .focusRequester(rowRequesters.getOrPut(c.id) { FocusRequester() })
                                        .onPreviewKeyEvent { e ->
                                            // Left goes back to the list picked on the left (not the line beside this row).
                                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                                                runCatching { sideRequesters.getValue(picked ?: "").requestFocus() }.isSuccess ||
                                                    runCatching { sideRequester.requestFocus() }.isSuccess
                                            } else {
                                                false
                                            }
                                        }
                                        .onFocusChanged { if (it.isFocused) focusedId = c.id }
                                        .combinedClickable(onClick = { open(channels.filter { !isDividerName(it.name) }, c) }, onLongClick = { long(c) }),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (livePreview) {
            Spacer(Modifier.width(14.dp))
            AuraPreviewColumn(vm, shownCh, epg, now, active = inList, modifier = Modifier.width(292.dp).fillMaxHeight()) {
                shownCh?.let { c -> onPlay(channels.filter { !isDividerName(it.name) }, c) }
            }
        }
    }
}

/** A short line where the channels would be, with a button if there is something to do. */
@Composable
private fun AuraNote(text: String, button: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, fontFamily = Sans, fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f))
        if (button != null) {
            Spacer(Modifier.height(14.dp))
            AuraButton(button, onClick = onClick)
        }
    }
}

/**
 * The lists on the left, as in the pictures: the playlist's name, Favorites, then the playlist folded open with
 * Recently watched, Recently added and its groups (folders of groups fold open too). Resting on a line shows its
 * channels; OK or Right goes into them.
 */
@Composable
private fun AuraSide(
    vm: LibraryViewModel,
    title: String,
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    favorites: Int,
    recent: Int,
    added: Int,
    locked: Set<String>,
    picked: String?,
    requesters: HashMap<String, FocusRequester>,
    toList: () -> Unit,
    modifier: Modifier,
) {
    fun req(key: String) = requesters.getOrPut(key) { FocusRequester() }
    var playlistOpen by remember { mutableStateOf(true) }
    var open by remember(tree) { mutableStateOf(setOfNotNull(tree.folderOf(picked)?.name)) }
    val pick = remember(vm) { { g: String -> vm.auraLiveGroup = g } }
    val listState = rememberLazyListState()
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(bottom = 30.dp)) {
        item(key = "__title") { AuraSideHeading(title.uppercase()) }
        if (favorites > 0) {
            item(key = "__fav") {
                AuraSideLine(rememberVectorPainter(Icons.Filled.Favorite), "Favorites", picked == AURA_FAV, req(AURA_FAV), toList) { pick(AURA_FAV) }
            }
        }
        item(key = "__pl") {
            AuraSideLine(
                rememberVectorPainter(Icons.Filled.KeyboardArrowDown), title, false, req("\u0001pl"), toList,
                heading = true, turned = !playlistOpen, rest = false,
            ) { playlistOpen = !playlistOpen }
        }
        if (playlistOpen) {
            if (recent > 0) {
                item(key = "__recent") {
                    AuraSideLine(painterResource(R.drawable.ic_nav_recent), "Recently watched", picked == AURA_RECENT, req(AURA_RECENT), toList) { pick(AURA_RECENT) }
                }
            }
            if (added > 0) {
                item(key = "__added") {
                    AuraSideLine(painterResource(R.drawable.ic_nav_guide), "Recently added", picked == AURA_ADDED, req(AURA_ADDED), toList) { pick(AURA_ADDED) }
                }
            }
            item(key = "__line") { Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f))) }
            for (e in tree.entries) {
                when (e) {
                    is GroupFolders.Leaf -> item(key = "g:" + e.group) {
                        AuraGroupLine(e.group, e.label, groups[e.group]?.size ?: 0, e.group in locked, picked, req(e.group), toList, pick)
                    }
                    is GroupFolders.Folder -> {
                        item(key = "f:" + e.name) {
                            AuraSideLine(
                                rememberVectorPainter(Icons.Filled.KeyboardArrowDown), e.name, false, req("\u0001f:" + e.name), toList,
                                turned = e.name !in open, rest = false,
                            ) { open = if (e.name in open) open - e.name else open + e.name }
                        }
                        if (e.name in open) {
                            for (g in e.groups) {
                                item(key = "g:" + g.group) {
                                    Box(Modifier.padding(start = 14.dp)) {
                                        AuraGroupLine(g.group, g.label, groups[g.group]?.size ?: 0, g.group in locked, picked, req(g.group), toList, pick)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraGroupLine(
    group: String,
    label: String,
    count: Int,
    locked: Boolean,
    picked: String?,
    requester: FocusRequester,
    toList: () -> Unit,
    pick: (String) -> Unit,
) {
    AuraSideLine(
        painterResource(R.drawable.ic_nav_playlists),
        if (locked) "🔒 $label" else if (group == REPLAY_GROUP) "Replay" else label,
        group == picked,
        requester,
        toList,
        count = count.takeIf { !locked && it > 0 },
    ) { pick(group) }
}

@Composable
private fun AuraSideHeading(text: String) {
    Text(
        text,
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.4.sp,
        color = Color.White.copy(alpha = 0.5f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp),
    )
}

/**
 * One line of the side list. The one picked is a lit pill; the one under the remote brighter. Resting on it picks
 * it ([rest]); OK or Right goes into the channels.
 */
@Composable
private fun AuraSideLine(
    icon: Painter,
    label: String,
    selected: Boolean,
    requester: FocusRequester,
    toList: () -> Unit,
    heading: Boolean = false,
    turned: Boolean = false,
    rest: Boolean = true,
    count: Int? = null,
    onPick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val pickNow by rememberUpdatedState(onPick)
    LaunchedEffect(focused) {
        if (focused && rest && !selected) {
            delay(AURA_LINE_REST_MS)
            pickNow()
        }
    }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight && rest) {
                    if (!selected) pickNow()
                    toList()
                    true
                } else {
                    false
                }
            }
            .clip(shape)
            .background(Color.White.copy(alpha = (if (selected) 0.13f else 0f) + (if (focused) 0.14f else 0f)), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0.55f else 0f), shape)
            .clickable {
                if (rest) {
                    if (!selected) pickNow()
                    toList()
                } else {
                    pickNow()
                }
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (selected || focused) 0.95f else 0.65f),
            modifier = Modifier.size(16.dp).then(if (turned) Modifier.rotate(-90f) else Modifier),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (heading) label.uppercase() else label,
            fontFamily = Sans,
            fontWeight = if (heading) FontWeight.SemiBold else if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = if (heading) 12.sp else 15.sp,
            letterSpacing = if (heading) 1.2.sp else 0.sp,
            color = Color.White.copy(alpha = if (selected || focused) 1f else if (heading) 0.55f else 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null && (focused || selected)) {
            Text("$count", style = Tabular.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.5f))
        }
    }
}

/**
 * One channel: its logo, its name in capitals with what's on under it, and on the right the programme's times
 * with how far it has gone. The one under the remote is lit with an outline; "▶" marks the one playing on the right.
 */
@Composable
private fun AuraChannelRow(ch: Channel, programs: List<Program>?, now: Long, playing: Boolean, modifier: Modifier) {
    var focused by remember { mutableStateOf(ch.id == auraFocusedForTest) }
    val cur = remember(Same(programs), now / 60_000) { Epg.current(programs, now) }
    val time = rememberTimeFormat()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.14f else 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0.6f else 0f), shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 58.dp, height = 38.dp), contentAlignment = Alignment.Center) {
            LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) {
                Initials(ch.name, 12.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (playing) "▶ " else "") + ch.name.uppercase(),
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                cur?.shownTitle ?: " ",
                fontFamily = Sans,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (cur != null) {
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${time.format(Date(cur.start))} – ${time.format(Date(cur.stop))}",
                    style = Tabular.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                )
                Spacer(Modifier.height(5.dp))
                ProgressLine(cur, now, Modifier.width(92.dp))
            }
        }
    }
}

/** How far the programme has gone: white over a faint line. */
@Composable
private fun ProgressLine(p: Program, now: Long, modifier: Modifier) {
    val done = if (p.stop > p.start) ((now - p.start).toFloat() / (p.stop - p.start)).coerceIn(0f, 1f) else 0f
    Box(modifier.height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(Color.White.copy(alpha = 0.9f)))
    }
}

/**
 * On the right: the picture of the channel the remote is on (it plays after the remote rests, "LIVE" on it), the
 * channel, its programme, times and minutes left, the story; under it the next programmes.
 */
@Composable
private fun AuraPreviewColumn(
    vm: LibraryViewModel,
    ch: Channel?,
    epg: Map<String, List<Program>>,
    now: Long,
    active: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    var playing by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(ch?.id, active) {
        if (ch == null || !active) {
            playing = null
            return@LaunchedEffect
        }
        if (playing?.id == ch.id) return@LaunchedEffect
        playing = null
        delay(AURA_DWELL_MS)
        playing = ch
    }
    LaunchedEffect(playing) { if (playing != null) MiniPlayerState.close() }
    val time = rememberTimeFormat()
    val programs = ch?.let { epg[it.epgKey] }
    val cur = Epg.current(programs, now)
    val upcoming = remember(Same(programs), now / 60_000) {
        val from = cur?.stop ?: now
        programs.orEmpty().filter { it.start >= from }.take(4)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(8.dp),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
                val shown = playing
                if (ch != null && shown != null && shown.id == ch.id) {
                    PreviewPicture(
                        shown,
                        shown.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() },
                        onOpen = {
                            playing = null
                            onOpen()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (ch != null) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1A1B20)), contentAlignment = Alignment.Center) {
                        LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.4f).fillMaxHeight(0.45f)) {
                            Initials(ch.name, 24.sp)
                        }
                    }
                }
                Text(
                    "LIVE",
                    fontFamily = Sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = Color.White,
                    modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (ch != null) {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                    Text(ch.name.uppercase(), fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cur?.shownTitle ?: "Nothing in the TV guide", fontFamily = Sans, fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (cur != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${time.format(Date(cur.start))} – ${time.format(Date(cur.stop))}", style = Tabular.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.7f))
                            Spacer(Modifier.width(10.dp))
                            ProgressLine(cur, now, Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                            Text(minutesLeft(cur, now).removeSuffix(" left"), style = Tabular.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                        }
                        cur.desc?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, fontFamily = Sans, fontSize = 12.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.62f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (upcoming.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text("UP NEXT", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.4.sp, color = Color.White.copy(alpha = 0.5f))
                Spacer(Modifier.height(6.dp))
                upcoming.forEach { p ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text(time.format(Date(p.start)), style = Tabular.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.6f), maxLines = 1, modifier = Modifier.width(76.dp))
                        Text(p.shownTitle, fontFamily = Sans, fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The guide view (TV): the picture and what's on above the channels' programmes
// ---------------------------------------------------------------------------------------------------------------

private const val GUIDE_HALF_HOUR = 30 * 60_000L
private const val GUIDE_WINDOW_MS = 3 * 3_600_000L
private val GUIDE_CHANNEL = 210.dp

/**
 * The guide view of a list: at the top the picture of the channel the remote is on (it plays after a rest) and the
 * programme picked (its times, how far it has gone, its story); under it the channels with their programmes over
 * three hours from the half hour before now. Left / Right pick a programme in the row (the one picked is white),
 * Up / Down keep the same time. OK: on now (or past) plays the channel; later sets a reminder. Back: the list.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AuraGuide(
    vm: LibraryViewModel,
    channels: List<Channel>,
    heading: String,
    last: Channel?,
    epg: Map<String, List<Program>>,
    now: Long,
    livePreview: Boolean,
    onPlay: (List<Channel>, Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val list = remember(channels) { channels.filter { !isDividerName(it.name) } }
    val windowStart = remember(now / GUIDE_HALF_HOUR) { now / GUIDE_HALF_HOUR * GUIDE_HALF_HOUR - GUIDE_HALF_HOUR }
    val windowEnd = windowStart + GUIDE_WINDOW_MS
    var focusedId by remember { mutableStateOf(auraFocusedForTest) }
    var pickTime by remember { mutableLongStateOf(now) }
    var inGrid by remember { mutableStateOf(false) }
    val ch = list.firstOrNull { it.id == focusedId } ?: list.firstOrNull { it.id == last?.id } ?: list.firstOrNull()
    LaunchedEffect(ch?.id) { vm.auraGlow = ch?.shownLogo }
    val picked = ch?.let { c -> epg[c.epgKey]?.firstOrNull { it.start <= pickTime && it.stop > pickTime } }
    val time = rememberTimeFormat()
    val dayFormat = remember { java.text.SimpleDateFormat("EEE, MMM d", java.util.Locale.getDefault()) }
    Column(modifier) {
        // The top: the picture and the programme picked.
        Row(Modifier.fillMaxWidth().height(176.dp)) {
            if (livePreview) {
                AuraGuidePicture(vm, ch, active = inGrid, modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f)) {
                    ch?.let { onPlay(list, it) }
                }
                Spacer(Modifier.width(22.dp))
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 4.dp)) {
                if (ch == null) return@Column
                Text(ch.name.uppercase(), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.2.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Text(picked?.shownTitle ?: ch.name, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (picked != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${time.format(Date(picked.start))} – ${time.format(Date(picked.stop))}", style = Tabular.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.75f))
                        if (picked.start <= now && picked.stop > now) {
                            Spacer(Modifier.width(12.dp))
                            ProgressLine(picked, now, Modifier.width(150.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(minutesLeft(picked, now).removeSuffix(" left"), style = Tabular.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.75f))
                        }
                    }
                    picked.desc?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, fontFamily = Sans, fontSize = 13.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        // The times along the top.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val gridWidth = maxWidth - GUIDE_CHANNEL
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${dayFormat.format(Date(now))}  ${time.format(Date(now))}",
                        fontFamily = Sans, fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1,
                        modifier = Modifier.width(GUIDE_CHANNEL).padding(start = 4.dp),
                    )
                    Box(Modifier.width(gridWidth).fillMaxHeight()) {
                        repeat((GUIDE_WINDOW_MS / GUIDE_HALF_HOUR).toInt()) { i ->
                            Text(
                                time.format(Date(windowStart + i * GUIDE_HALF_HOUR)),
                                style = Tabular.copy(fontSize = 12.sp),
                                color = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.offset(x = gridWidth * (i.toFloat() / (GUIDE_WINDOW_MS / GUIDE_HALF_HOUR))).padding(start = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (list.isEmpty()) {
                    Text("No channels here", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(16.dp))
                    return@Column
                }
                val state = rememberLazyListState()
                val first = remember { FocusRequester() }
                val start = remember(list) { list.indexOfFirst { it.id == last?.id }.coerceAtLeast(0) }
                LaunchedEffect(list) {
                    runCatching { state.scrollToItem((start - 1).coerceAtLeast(0)) }
                    if (NavKeys.restOpened()) return@LaunchedEffect
                    repeat(10) {
                        delay(60)
                        if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
                    }
                }
                val open by rememberUpdatedState(onPlay)
                val long by rememberUpdatedState(onLongPress)
                LazyColumn(
                    Modifier.fillMaxSize().onFocusChanged { inGrid = it.hasFocus },
                    state = state,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                        AuraGuideRow(
                            c,
                            epg[c.epgKey],
                            now,
                            windowStart,
                            windowEnd,
                            gridWidth,
                            pickTime,
                            playing = livePreview && inGrid && c.id == ch?.id,
                            onMove = { pickTime = it },
                            modifier = Modifier
                                .then(if (i == start) Modifier.focusRequester(first) else Modifier)
                                .onFocusChanged { if (it.isFocused) focusedId = c.id },
                            onClick = {
                                val p = epg[c.epgKey]?.firstOrNull { it.start <= pickTime && it.stop > pickTime }
                                if (p != null && p.start > now) {
                                    val was = vm.isReminded(c, p)
                                    vm.toggleReminder(c, p)
                                    Toast.makeText(context, if (was) "Reminder off" else "I'll remind you when it starts", Toast.LENGTH_SHORT).show()
                                } else {
                                    open(list, c)
                                }
                            },
                            onLongClick = { long(c) },
                        )
                    }
                }
            }
        }
    }
}

/** The guide view's picture (as the list's, without the card round it). */
@Composable
private fun AuraGuidePicture(vm: LibraryViewModel, ch: Channel?, active: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    var playing by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(ch?.id, active) {
        if (ch == null || !active) {
            playing = null
            return@LaunchedEffect
        }
        if (playing?.id == ch.id) return@LaunchedEffect
        playing = null
        delay(AURA_DWELL_MS)
        playing = ch
    }
    LaunchedEffect(playing) { if (playing != null) MiniPlayerState.close() }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
        val shown = playing
        if (ch != null && shown != null && shown.id == ch.id) {
            PreviewPicture(shown, shown.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() }, onOpen = { playing = null; onOpen() }, modifier = Modifier.fillMaxSize())
        } else if (ch != null) {
            Box(Modifier.fillMaxSize().background(Color(0xFF1A1B20)), contentAlignment = Alignment.Center) {
                LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.4f).fillMaxHeight(0.45f)) {
                    Initials(ch.name, 24.sp)
                }
            }
        }
    }
}

/**
 * One channel of the guide view: "▶" when it plays above, its logo and name, then its programmes placed by their
 * times (the one on now lighter; under the remote the one picked is white with dark writing).
 */
@Composable
private fun AuraGuideRow(
    ch: Channel,
    programs: List<Program>?,
    now: Long,
    windowStart: Long,
    windowEnd: Long,
    gridWidth: Dp,
    pickTime: Long,
    playing: Boolean,
    onMove: (Long) -> Unit,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(ch.id == auraFocusedForTest) }
    val shown = remember(Same(programs), windowStart) { programs.orEmpty().filter { it.stop > windowStart && it.start < windowEnd } }
    val time = rememberTimeFormat()
    val density = androidx.compose.ui.platform.LocalDensity.current
    Row(
        modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(vertical = 2.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val at = shown.indexOfFirst { it.start <= pickTime && it.stop > pickTime }
                when (e.key) {
                    Key.DirectionRight -> {
                        val next = if (at >= 0) shown.getOrNull(at + 1) else shown.firstOrNull { it.start > pickTime }
                        if (next != null) onMove(next.start.coerceAtLeast(windowStart))
                        true
                    }
                    Key.DirectionLeft -> {
                        val prev = if (at > 0) shown[at - 1] else shown.lastOrNull { it.stop <= pickTime }
                        if (prev != null) onMove(maxOf(prev.start, windowStart))
                        // (At the first programme it stays: Back leaves the guide view.)
                        true
                    }
                    else -> false
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.width(GUIDE_CHANNEL).fillMaxHeight().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (playing) "▶" else " ", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(16.dp))
            Box(Modifier.size(width = 46.dp, height = 32.dp), contentAlignment = Alignment.Center) {
                LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) {
                    Initials(ch.name, 10.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(ch.name.uppercase(), fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.width(gridWidth).fillMaxHeight()) {
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(end = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text("No programme information", fontFamily = Sans, fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f), maxLines = 1)
                }
            }
            shown.forEach { p ->
                val from = (p.start.coerceAtLeast(windowStart) - windowStart).toFloat() / GUIDE_WINDOW_MS
                val to = (p.stop.coerceAtMost(windowEnd) - windowStart).toFloat() / GUIDE_WINDOW_MS
                val w = (gridWidth * (to - from) - 3.dp).coerceAtLeast(2.dp)
                val onNow = p.start <= now && p.stop > now
                val pickedHere = focused && p.start <= pickTime && p.stop > pickTime
                Column(
                    Modifier
                        .offset(x = gridWidth * from)
                        .width(w)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when {
                                pickedHere -> Color.White
                                onNow -> Color.White.copy(alpha = 0.16f)
                                else -> Color.White.copy(alpha = 0.06f)
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (with(density) { w.toPx() } > 28f) {
                        val ink = if (pickedHere) Color(0xFF111214) else Color.White.copy(alpha = if (onNow) 1f else 0.85f)
                        Text(p.shownTitle, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${time.format(Date(p.start))} – ${time.format(Date(p.stop))}", style = Tabular.copy(fontSize = 11.sp), color = ink.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Clip)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Phones: the bar with names, yours to arrange
// ---------------------------------------------------------------------------------------------------------------

/** The tabs a phone's bar can hold in the Aura look ("Arrange tab bar"). */
internal object AuraTabs {
    const val HOME = "home"
    const val LIVE = "live"
    const val SERIES = "series"
    const val MOVIES = "movies"
    const val MORE = "more"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val GUIDE = "guide"
    const val SPORTS = "sports"
    const val RECORDINGS = "recordings"
    const val DOWNLOADS = "downloads"
    const val FAVORITES = "favorites"

    val ALL = listOf(HOME, LIVE, SERIES, MOVIES, MORE, SETTINGS, SEARCH, GUIDE, SPORTS, RECORDINGS, DOWNLOADS, FAVORITES)

    /** The bar as it comes: Home, Live, Series, Movies, More. */
    val DEFAULT = listOf(HOME, LIVE, SERIES, MOVIES, MORE)

    /** A phone's bar holds five. */
    const val MAX = 5

    /** The bar from what was saved: known tabs once each, five at most, More always there (it reaches the rest). */
    fun of(saved: List<String>): List<String> = of(saved, "aura")

    /** (8.76) Every look's phone bar can be arranged: the look's own tabs when nothing was saved. */
    fun of(saved: List<String>, look: String): List<String> {
        val max = maxFor(look)
        val known = saved.filter { it in ALL }.distinct().ifEmpty { defaultFor(look) }
        return if (MORE in known) known.take(max).let { if (MORE in it) it else it.dropLast(1) + MORE } else known.take(max - 1) + MORE
    }

    /** "cinema", "classic" or "aura" (an old "spotlight" counts as Cinema). */
    fun lookOf(appLook: String): String = if (appLook == "classic" || appLook == "aura") appLook else "cinema"

    /** Each look's bar as it comes (Classic's as before 8.76: the TV guide after Live TV, six tabs). */
    fun defaultFor(look: String): List<String> = when (look) {
        "aura" -> DEFAULT
        "classic" -> listOf(HOME, LIVE, GUIDE, MOVIES, SERIES, MORE)
        else -> listOf(HOME, LIVE, MOVIES, SERIES, MORE)
    }

    /** Classic's flat bar holds six (64 dp each), the others five. */
    fun maxFor(look: String): Int = if (look == "classic") 6 else MAX

    fun saved(s: app.falak.player.data.Settings, look: String): List<String> = when (look) {
        "aura" -> s.auraTabs
        "classic" -> s.classicTabs
        else -> s.cinemaTabs
    }

    fun save(s: app.falak.player.data.Settings, look: String, tabs: List<String>): app.falak.player.data.Settings {
        val kept = if (tabs == defaultFor(look)) emptyList() else tabs
        return when (look) {
            "aura" -> s.copy(auraTabs = kept)
            "classic" -> s.copy(classicTabs = kept)
            else -> s.copy(cinemaTabs = kept)
        }
    }

    fun label(tab: String): String = when (tab) {
        HOME -> "Home"
        LIVE -> "Live"
        SERIES -> "Series"
        MOVIES -> "Films"
        MORE -> "More"
        SETTINGS -> "Settings"
        SEARCH -> "Search"
        GUIDE -> "TV guide"
        SPORTS -> "Sports"
        RECORDINGS -> "Recordings"
        DOWNLOADS -> "Downloads"
        FAVORITES -> "Favorites"
        else -> tab
    }

    fun section(tab: String): Section? = when (tab) {
        HOME -> Section.HOME
        LIVE -> Section.LIVE
        SERIES -> Section.SERIES
        MOVIES -> Section.MOVIES
        FAVORITES -> Section.FAVORITES
        else -> null
    }
}

@Composable
internal fun auraTabIcon(tab: String): Painter = when (tab) {
    AuraTabs.HOME -> painterResource(R.drawable.ic_nav_home)
    AuraTabs.LIVE -> painterResource(R.drawable.ic_nav_live)
    AuraTabs.SERIES -> painterResource(R.drawable.ic_nav_series)
    AuraTabs.MOVIES -> painterResource(R.drawable.ic_nav_films)
    AuraTabs.FAVORITES -> painterResource(R.drawable.ic_nav_favorites)
    AuraTabs.SEARCH -> painterResource(R.drawable.ic_nav_search)
    AuraTabs.GUIDE -> painterResource(R.drawable.ic_nav_guide)
    AuraTabs.SPORTS -> painterResource(R.drawable.ic_nav_sports)
    AuraTabs.RECORDINGS -> painterResource(R.drawable.ic_pl_record)
    AuraTabs.DOWNLOADS -> rememberVectorPainter(downloadIcon())
    AuraTabs.SETTINGS -> rememberVectorPainter(Icons.Outlined.Settings)
    else -> rememberVectorPainter(moreDotsIcon())
}

/** Three dots in a row (More), as a vector so it tints like the others. */
private fun moreDotsIcon(): androidx.compose.ui.graphics.vector.ImageVector =
    androidx.compose.ui.graphics.vector.ImageVector.Builder("more", 24.dp, 24.dp, 24f, 24f).apply {
        for (x in listOf(5f, 12f, 19f)) {
            addPath(
                androidx.compose.ui.graphics.vector.addPathNodes("M${x - 1.8f},12 a1.8,1.8 0 1,0 3.6,0 a1.8,1.8 0 1,0 -3.6,0 Z"),
                fill = androidx.compose.ui.graphics.SolidColor(Color.White),
            )
        }
    }.build()

/** Whether a tab can show here (a section the playlist has, Live TV for the guide and recordings…). */
@Composable
internal fun rememberUsableTabs(vm: LibraryViewModel, state: AppState): (String) -> Boolean {
    val sections = rememberSections(vm, state)
    val hasLive = vm.index.live.isNotEmpty()
    val kids = vm.kidsActive
    val hasDownloads = !kids && rememberDownloads().isNotEmpty()
    return { tab ->
        when (tab) {
            AuraTabs.GUIDE -> hasLive
            AuraTabs.SPORTS, AuraTabs.RECORDINGS -> hasLive && !kids
            AuraTabs.DOWNLOADS -> hasDownloads
            AuraTabs.SETTINGS -> !kids
            else -> AuraTabs.section(tab)?.let { it in sections } ?: true
        }
    }
}

/** What a tab opens. */
internal fun LibraryViewModel.openTab(tab: String) {
    when (tab) {
        AuraTabs.MORE -> screen = Screen.MORE
        AuraTabs.SETTINGS -> screen = Screen.SETTINGS
        AuraTabs.SEARCH -> openSearch()
        AuraTabs.GUIDE -> screen = Screen.GUIDE
        AuraTabs.SPORTS -> openSports()
        AuraTabs.RECORDINGS -> screen = Screen.RECORDINGS
        AuraTabs.DOWNLOADS -> screen = Screen.DOWNLOADS
        else -> AuraTabs.section(tab)?.let { openSection(it) }
    }
}

/** A phone's bar in the Aura look: the tabs you arranged, each an icon with its name under it. */
@Composable
fun AuraBar(vm: LibraryViewModel, state: AppState, modifier: Modifier) {
    val usable = rememberUsableTabs(vm, state)
    val tabs = AuraTabs.of(state.settings.auraTabs).filter(usable)
    val sections = rememberSections(vm, state)
    val current = vm.section.takeIf { it in sections } ?: sections.firstOrNull()
    val screen = vm.screen
    val unread = if (vm.kidsActive) 0 else state.notices.count { !it.read }
    val recordingNow = rememberRecordings().any { it.state == RecState.RECORDING }
    if (arrangeBarForTest) ArrangeBarDialog(vm, state) { arrangeBarForTest = false }
    FloatingBar(modifier, overPage = true) {
        tabs.forEach { tab ->
            val selected = when (tab) {
                AuraTabs.MORE -> screen == Screen.MORE
                AuraTabs.SETTINGS -> screen in SETTINGS_SCREENS
                AuraTabs.RECORDINGS -> screen == Screen.RECORDINGS
                AuraTabs.DOWNLOADS -> screen == Screen.DOWNLOADS
                else -> screen == Screen.LIBRARY && AuraTabs.section(tab) == current && vm.query.isEmpty()
            }
            AuraBarTab(
                auraTabIcon(tab),
                AuraTabs.label(tab),
                selected,
                dot = (tab == AuraTabs.MORE && (unread > 0 || recordingNow)) || (tab == AuraTabs.RECORDINGS && recordingNow),
            ) { vm.openTab(tab) }
        }
    }
}

@Composable
private fun AuraBarTab(icon: Painter, label: String, selected: Boolean, dot: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Column(
        modifier
            .width(62.dp)
            .height(48.dp)
            .guideAnchor(label)
            .focusRing(shape)
            .clip(shape)
            .background(if (selected) Color.White.copy(alpha = GLASS_LIT_FILL) else Color.Transparent, shape)
            .semantics { this.selected = selected }
            .clickable(onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(icon, contentDescription = null, tint = if (selected) Paper else Paper.copy(alpha = 0.78f), modifier = Modifier.size(20.dp))
            if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(7.dp).clip(CircleShape).background(Signal))
        }
        Spacer(Modifier.height(2.dp))
        Text(label, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = if (selected) Paper else Paper.copy(alpha = 0.78f), maxLines = 1, modifier = Modifier.semantics { contentDescription = label })
    }
}

/**
 * "Arrange tab bar" (the owner's picture): the bar as it is (drag a tab sideways to move it, down to take it out),
 * the tabs not in the bar (tap one to add it), and Restore defaults. More always stays: it reaches everything else.
 */
@Composable
fun ArrangeBarDialog(vm: LibraryViewModel, state: AppState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val usable = rememberUsableTabs(vm, state)
    // (8.76) The bar of the look in use (each look keeps its own).
    val look = AuraTabs.lookOf(state.settings.appLook)
    val max = AuraTabs.maxFor(look)
    val bar = AuraTabs.of(AuraTabs.saved(state.settings, look), look).filter(usable)
    val rest = AuraTabs.ALL.filter { it !in bar && usable(it) }
    fun save(tabs: List<String>) = vm.updateSettings { AuraTabs.save(it, look, tabs) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF20262B), Color(0xFF3A2C24), Color(0xFF1C1A1A))))
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                Box(
                    Modifier.size(44.dp).align(Alignment.CenterStart).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Text("Arrange tab bar", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.height(28.dp))
            ArrangeHeading("TAB BAR")
            // The bar: each tab can be dragged sideways (to move) or down (to take it out).
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val slot = (maxWidth - 16.dp) / max
                val slotPx = with(androidx.compose.ui.platform.LocalDensity.current) { slot.toPx() }
                val downPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color(0xFF8FC1FF).copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    bar.forEachIndexed { i, tab ->
                        var dx by remember(tab, bar) { mutableStateOf(0f) }
                        var dy by remember(tab, bar) { mutableStateOf(0f) }
                        var lifted by remember(tab, bar) { mutableStateOf(false) }
                        Column(
                            Modifier
                                .width(slot)
                                .fillMaxHeight()
                                .androidxGraphics(dx, dy, lifted)
                                .pointerInputDrag(
                                    key = tab to bar,
                                    onStart = { lifted = true },
                                    onDrag = { x, y -> dx += x; dy += y },
                                    onEnd = {
                                        lifted = false
                                        if (dy > downPx && tab != AuraTabs.MORE) {
                                            save(bar - tab)
                                        } else {
                                            val to = (i + Math.round(dx / slotPx)).coerceIn(0, bar.size - 1)
                                            if (to != i) save(bar.toMutableList().apply { add(to, removeAt(i)) })
                                        }
                                        dx = 0f
                                        dy = 0f
                                    },
                                )
                                .clickable {
                                    // A tap: take it out (More stays).
                                    if (tab == AuraTabs.MORE) {
                                        Toast.makeText(context, "More stays: it reaches everything else", Toast.LENGTH_SHORT).show()
                                    } else {
                                        save(bar - tab)
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(auraTabIcon(tab), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(AuraTabs.label(tab), fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            ArrangeHeading("NOT IN THE BAR")
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (rest.isEmpty()) {
                    Text("Every tab is in the bar.", fontFamily = Sans, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                }
                rest.forEach { tab ->
                    Row(
                        Modifier
                            .height(48.dp)
                            .focusRing(RoundedCornerShape(50))
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .clickable {
                                if (bar.size >= max) {
                                    Toast.makeText(context, "The bar holds $max: take one out first", Toast.LENGTH_SHORT).show()
                                } else {
                                    save(bar.filter { it != AuraTabs.MORE } + tab + AuraTabs.MORE)
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(auraTabIcon(tab), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(AuraTabs.label(tab), fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Drag an item to move it. Drag it down (or tap it) to remove it from the bar. Tap one below to add it. More always stays.",
                fontFamily = Sans,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Color.White.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .focusRing(RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable { save(AuraTabs.defaultFor(look)) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Restore defaults", fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White)
            }
        }
    }
}

@Composable
private fun ArrangeHeading(text: String) {
    Text(text, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
}

/** The dragged tab follows the finger, a little bigger. */
private fun Modifier.androidxGraphics(dx: Float, dy: Float, lifted: Boolean): Modifier = this.graphicsLayer {
    translationX = dx
    translationY = dy.coerceAtLeast(0f)
    val s = if (lifted) 1.1f else 1f
    scaleX = s
    scaleY = s
    alpha = if (lifted) 0.9f else 1f
}

/** A long press, then a drag ([onDrag] gets each step), then [onEnd]. */
private fun Modifier.pointerInputDrag(key: Any, onStart: () -> Unit, onDrag: (Float, Float) -> Unit, onEnd: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { onStart() },
                onDrag = { change, amount ->
                    change.consume()
                    onDrag(amount.x, amount.y)
                },
                onDragEnd = onEnd,
                onDragCancel = onEnd,
            )
        },
    )
