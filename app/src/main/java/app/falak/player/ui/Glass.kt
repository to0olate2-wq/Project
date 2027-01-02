package app.falak.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Program
import app.falak.player.data.TileWords
import app.falak.player.data.Watch
import app.falak.player.data.done
import app.falak.player.data.isDividerName
import app.falak.player.data.progressKey
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Date

/*
 * The Glass look (12.1; the owner saw the pictures and asked for it as a look he picks himself): the picture is the screen,
 * the lists are see-through glass over it and go away when they aren't needed.
 *  - TV, Live TV ([GlassLive]): the channel the remote rests on plays behind the whole page; over it what's on, a line of
 *    groups and four channels with their programmes on see-through glass (how see-through: `Settings.glassLevel`). OK = the
 *    list goes away and the channel goes on; Back brings it again, the channel still playing behind. Left = every group.
 *  - TV, everywhere: the menu along the top shows only while the remote is in it (AppShell).
 *  - Phone, Live TV ([GlassPhoneLive]): one page, the picture edge to edge on top (swipe it: the next channel), what's
 *    on, the groups as tabs (swipe the list: the next one), the channels.
 *  - Films and Series: "For you" (Continue watching, New, Top 10, then the categories) and the categories as tabs.
 *  - Home starts with what you were watching.
 * Everything else is Cinema's. Not on tablets (they have their own pages, Tablet.kt).
 */

/** (Proposal) The bench build: the page as it is released, to draw it beside the proposal. */
var glassAsReleased = false

/** How dark the glass is over the picture: "light", "medium" or "dark" (`Settings.glassLevel`). */
internal fun glassAlpha(level: String): Float = when (level) {
    "light" -> 0.34f
    "dark" -> 0.8f
    else -> 0.56f
}

/** What Live TV's page and the picture behind it share (TV): the channel on show and the one playing. */
@Stable
internal class GlassStage {
    /** The channel the page is about (the remote's). */
    var about by mutableStateOf<Channel?>(null)

    /** The one playing behind, once it does. */
    var playing by mutableStateOf<Channel?>(null)
}

/**
 * The channel playing on a Glass page: [ch] after [dwellMs] on it, and the one before goes on until then (the other looks'
 * small pictures go black as the remote moves). What was left playing small as the full player closed goes on here
 * ([onTaken]), so on this page there is no small window in the corner.
 */
@Composable
internal fun rememberStagePicture(vm: LibraryViewModel, ch: Channel?, on: Boolean, dwellMs: Long, onTaken: (Channel) -> Unit): MutableState<Channel?> {
    val playing = remember { mutableStateOf<Channel?>(null) }
    val mini by MiniPlayerState.request.collectAsStateWithLifecycle()
    val taken by rememberUpdatedState(onTaken)
    LaunchedEffect(mini, on) {
        val m = mini ?: return@LaunchedEffect
        if (!on || m.playlistId != vm.playlist?.id) return@LaunchedEffect
        // (A frame without a picture: the same channel starts anew; its last player went with the full player.)
        playing.value = null
        withFrameNanos { }
        MiniPlayerState.close()
        taken(m.channel)
        playing.value = m.channel
    }
    LaunchedEffect(ch?.id, on, mini == null) {
        if (!on) {
            playing.value = null
            return@LaunchedEffect
        }
        val c = ch ?: return@LaunchedEffect
        if (mini != null || playing.value?.id == c.id) return@LaunchedEffect
        delay(dwellMs)
        playing.value = c
    }
    return playing
}

/** TV: behind the whole Live TV page, the channel playing; its logo on a quiet ground until it does. */
@Composable
internal fun GlassBackdrop(vm: LibraryViewModel, stage: GlassStage, level: String) {
    val ink = Ink
    val dark = glassAlpha(level)
    // Until a channel's picture comes: its logo on a quiet ground.
    val quiet: @Composable (Channel?) -> Unit = { ch ->
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink3, ink)))) {
            if (ch != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 116.dp, end = 74.dp).size(width = 250.dp, height = 120.dp), contentAlignment = Alignment.Center) {
                LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) { Initials(ch.name, 54.sp) }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        val playing = stage.playing
        if (playing != null) {
            PreviewPicture(
                playing,
                playing.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() },
                onOpen = {},
                modifier = Modifier.fillMaxSize().background(Color.Black),
                bare = true,
                cover = { quiet(playing) },
            )
        } else {
            quiet(stage.about)
        }
        // Under the words and the list only: the rest of the picture stays as it is.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to ink.copy(alpha = 0.6f), 0.17f to Color.Transparent, 0.24f to Color.Transparent,
                    0.44f to ink.copy(alpha = 0.36f + dark * 0.4f), 1f to ink.copy(alpha = 0.44f + dark * 0.5f),
                ),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ink.copy(alpha = 0.62f), 0.55f to Color.Transparent)))
    }
}

/** One of the groups along a Glass page. */
internal class GlassTab(val key: String, val label: String, val locked: Boolean = false, /** It opens only when pressed (another page). */ val press: Boolean = false)

/** The key of the first tab of Films and Series: their front page. */
internal const val FOR_YOU = "\u0000forYou"

/** The tabs of [groups]: the app's own first, then the ones watched lately, then the rest; the one open always among them. */
internal fun glassTabs(
    first: List<GlassTab>,
    groups: Collection<String>,
    lately: List<String>,
    locked: Set<String>,
    selected: String?,
    title: (String) -> String,
    most: Int = 24,
): List<GlassTab> {
    val names = LinkedHashSet<String>()
    names += lately.filter { it in groups }
    for (g in groups) {
        if (names.size >= most) break
        // (Proposal) A provider's line between its groups ("##### UK #####") is no group to open.
        if (!glassAsReleased && isDividerName(g)) continue
        names += g
    }
    if (selected != null && first.none { it.key == selected } && selected in groups) names += selected
    return first + names.map { GlassTab(it, title(it), it in locked) }
}

/**
 * The line of groups: a square button for all of them, then names; the one open has a line in the accent colour under it.
 * On a TV resting on a name opens it where [onRest] is given (the remote stays here), OK opens it and goes to its first.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun GlassTabs(
    tabs: List<GlassTab>,
    selected: String?,
    onAll: (() -> Unit)?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRest: ((String) -> Unit)? = null,
    onOptions: ((String) -> Unit)? = null,
    side: androidx.compose.ui.unit.Dp = 16.dp,
    onHere: (Boolean) -> Unit = {},
    /** A TV's front page of films or series: back from a group, the remote goes to its name here. */
    comeBack: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tv = isTv()
    val row = rememberLazyListState()
    val at = tabs.indexOfFirst { it.key == selected }
    val open = remember { FocusRequester() }
    val back = if (comeBack) LocalReturnFocus.current?.takeIf { it.row == GROUP_ROW }?.id else null
    LaunchedEffect(selected, tabs.size) {
        // (Its name has to be there to take the remote.)
        if (back != null) row.scrollToItem((tabs.indexOfFirst { tabCard(it.key) == back } - 1).coerceAtLeast(0))
        if (at < 0 || back != null) return@LaunchedEffect
        withFrameNanos { }
        val info = row.layoutInfo
        val seen = info.visibleItemsInfo.any { it.index == at && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }
        if (!seen) row.animateScrollToItem((at - 1).coerceAtLeast(0))
    }
    Row(
        // (Without the button in front the first name stands where the page's other words do.)
        modifier.fillMaxWidth().height(44.dp.withText()).onFocusChanged { onHere(it.hasFocus) }.padding(start = side).offset(x = if (onAll == null) (-8).dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        if (onAll != null) {
            Box(
                Modifier.size(38.dp).focusRing(shape).glass(shape).clickable(onClick = onAll).semantics { contentDescription = "All groups" },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_pl_channels), contentDescription = null, tint = Paper, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
        }
        LazyRow(
            Modifier
                .weight(1f)
                // Coming from the list or from the menu, the remote lands on the group that is open.
                .focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) runCatching { open.requestFocus() }
                    }
                }
                .focusGroup()
                .notesSideways(),
            state = row,
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(end = 16.dp),
        ) {
            items(tabs, key = { it.key }) { t ->
                val picked = t.key == selected
                var focused by remember { mutableStateOf(false) }
                val signal = Signal
                val lit = tint(0.18f)
                Row(
                    Modifier
                        .height(40.dp.withText())
                        .then(if (picked) Modifier.focusRequester(open) else Modifier)
                        .then(if (comeBack) Modifier.comeBackHere(GROUP_ROW, tabCard(t.key)) else Modifier)
                        .then(if (tv && onRest != null) Modifier.openOnRest(!picked && !t.press && !t.locked) { onRest(t.key) } else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .drawBehind {
                            if (focused) drawRoundRect(lit, cornerRadius = CornerRadius(12.dp.toPx()))
                            if (picked) {
                                val inset = 12.dp.toPx()
                                drawRoundRect(
                                    signal, topLeft = Offset(inset, size.height - 4.dp.toPx()), size = Size(size.width - inset * 2, 3.dp.toPx()),
                                    cornerRadius = CornerRadius(2.dp.toPx()),
                                )
                            }
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClick = { onPick(t.key) }, onLongClick = onOptions?.let { o -> { o(t.key) } })
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (t.locked) Icon(Icons.Filled.Lock, contentDescription = null, tint = Muted, modifier = Modifier.padding(end = 5.dp).size(13.dp))
                    Text(
                        t.label,
                        fontFamily = Sans,
                        fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 15.sp,
                        color = if (picked || focused) Paper else Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 230.dp),
                    )
                }
            }
        }
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(side))
        }
    }
}

/** What a name on the front page is known by for coming back to it (as the other looks' chips). */
private fun tabCard(key: String): String = if (key == ALL_FILTER) ALL_CHIP else key

/** How long the remote rests on a channel before it plays behind the page. */
private const val GLASS_REST_MS = 1_000L

private const val HALF_HOUR = 30 * 60_000L

/** Channels in view under Live TV's words. */
private const val GLASS_ROWS = 4
private val GLASS_ROW = 50.dp

/** (Proposal) And once the remote goes down the list. */
private const val GLASS_ROWS_DEEP = 6

/**
 * TV, Live TV: over the channel playing behind the page ([GlassBackdrop], drawn by the page's frame), what's on in large
 * letters, the groups, and four channels with their programmes on see-through glass.
 */
@Composable
internal fun GlassLive(
    vm: LibraryViewModel,
    stage: GlassStage,
    /** Null: the group is still being read. */
    list: List<Channel>?,
    tabs: List<GlassTab>,
    selected: String,
    favIds: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyListState,
    livePreview: Boolean,
    level: String,
    /** The channel watched last: where the page opens. */
    lastId: String?,
    focusId: String?,
    onGroup: (String) -> Unit,
    onGroupRest: (String) -> Unit,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onGroups: () -> Unit,
    onOptions: (String) -> Unit,
    dead: Int,
    deadShown: Boolean,
    onDead: () -> Unit,
    /** Something is open over the page (the groups): nothing takes the remote. */
    covered: Boolean,
) {
    val rows = list.orEmpty()
    var focusedId by remember { mutableStateOf<String?>(null) }
    var here by remember { mutableStateOf(false) }
    var onTabs by remember { mutableStateOf(false) }
    // (Proposal) Going down the list: more channels, fewer words.
    var deep by remember { mutableStateOf(false) }
    val open by rememberUpdatedState(onOpen)
    val longPress by rememberUpdatedState(onLongPress)
    val groupsKey by rememberUpdatedState(onGroups)
    val toGroups = remember { { groupsKey() } }

    val wanted = classicFocusedForTest ?: focusedId ?: focusId ?: lastId
    val at = remember(rows, wanted) {
        val i = rows.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
        (i until rows.size).firstOrNull { !isDividerName(rows[it].name) } ?: i
    }
    // The page's own first place: the channel watched last when this group has it.
    val startId = remember(rows) { rows.getOrNull(at)?.id }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(rows.isEmpty()) {
        // (Its row has to be there to take the remote.)
        if (!started && rows.isNotEmpty() && at > 0 && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) {
            state.scrollToItem((at - 1).coerceAtLeast(0))
        }
    }
    // Along the groups the channel playing goes on, whatever the first of each is.
    val about = if (onTabs || (!here && stage.playing != null && focusedId == null)) stage.playing ?: rows.getOrNull(at) else rows.getOrNull(at)
    val taken = remember { mutableStateOf<String?>(null) }
    val playing = rememberStagePicture(vm, about.takeIf { taken.value == null || it?.id == taken.value }, livePreview, GLASS_REST_MS) { c ->
        focusedId = c.id
        taken.value = c.id
    }
    // (Back from the player: until the remote is on that channel nothing else starts.)
    LaunchedEffect(taken.value, about?.id) {
        if (taken.value != null) {
            if (about?.id != taken.value) delay(2_500)
            taken.value = null
        }
    }
    androidx.compose.runtime.SideEffect {
        if (stage.about?.id != about?.id) stage.about = about
        if (stage.playing !== playing.value) stage.playing = playing.value
    }
    androidx.compose.runtime.DisposableEffect(stage) {
        onDispose {
            stage.playing = null
            stage.about = null
        }
    }

    val windowStart = remember(now / HALF_HOUR) { now / HALF_HOUR * HALF_HOUR }
    val time = rememberTimeFormat()
    Column(Modifier.fillMaxSize().padding(bottom = 20.dp), verticalArrangement = Arrangement.Bottom) {
        GlassWords(about, epg, now, small = deep)
        Spacer(Modifier.height(if (deep) 6.dp else 10.dp))
        GlassTabs(
            tabs, selected, onAll = onGroups, onPick = onGroup, onRest = onGroupRest, onOptions = onOptions, side = 0.dp,
            onHere = {
                onTabs = it
                if (it) {
                    started = true
                    deep = false
                }
            },
        ) {
            Text("◀ All groups", fontFamily = Sans, fontSize = 12.sp, color = Muted, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 18.dp))
        }
        if (dead > 0) DeadLine(dead, deadShown, takeFocus = list != null && rows.isEmpty() && !covered, onLeft = toGroups, onClick = onDead)
        Spacer(Modifier.height(8.dp))
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Ink.copy(alpha = glassAlpha(level)))
                .border(1.dp, tint(0.14f), shape)
                .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp)
                .onFocusChanged { here = it.hasFocus },
        ) {
            Row(Modifier.fillMaxWidth().height(22.dp.withText()), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (list == null) " " else countLabel(rows.size) + if (rows.size == 1) " channel" else " channels",
                    fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1, modifier = Modifier.width(CHANNEL_CELL).padding(start = 8.dp),
                )
                repeat(4) { i ->
                    Text(
                        time.format(Date(windowStart + i * HALF_HOUR)), style = Tabular.copy(fontSize = 12.sp), color = Faint, maxLines = 1, softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // (A short group is a short piece of glass: more of the picture. While a group is read, the last one's height.)
            val high = remember { intArrayOf(GLASS_ROWS) }
            if (list != null) high[0] = rows.size.coerceIn(1, if (deep) GLASS_ROWS_DEEP else GLASS_ROWS)
            val tall by androidx.compose.animation.core.animateDpAsState(GLASS_ROW * high[0], tween(200), label = "glassRows")
            BoxWithConstraints(Modifier.fillMaxWidth().height(tall)) {
                val gridWidth = maxWidth - CHANNEL_CELL
                if (rows.isEmpty()) {
                    if (list != null) Text("No channels here", color = Muted, modifier = Modifier.align(Alignment.Center))
                    return@BoxWithConstraints
                }
                val loop = rememberFocusLoop()
                val seen = LocalCardSeen.current
                LazyColumn(Modifier.fillMaxSize().focusLoop(loop, state, rows.size), state = state) {
                    itemsIndexed(rows, key = { _, c -> c.id }) { i, c ->
                        val onFocus = remember(c.id, seen) {
                            {
                                if (!glassAsReleased && focusedId != null && focusedId != c.id) deep = true
                                focusedId = c.id
                                started = true
                                seen?.invoke(null, c.id)
                                Unit
                            }
                        }
                        val onClick = remember(c) { { open(c) } }
                        val onLong = remember(c) { { longPress(c) } }
                        ClassicGuideRow(
                            number = i + 1,
                            ch = c,
                            programs = epg[c.epgKey],
                            isFav = c.id in favIds,
                            now = now,
                            windowStart = windowStart,
                            gridWidth = gridWidth,
                            shown = c.id == about?.id,
                            focusMe = !covered && (c.id == focusId || (!started && !onTabs && focusId == null && c.id == startId)),
                            onFocus = onFocus,
                            onClick = onClick,
                            onLongClick = onLong,
                            onLeft = toGroups,
                            modifier = Modifier.loopItem(loop, i),
                            grid = true,
                            times = time,
                        )
                    }
                }
            }
        }
    }
}

/** What's on [ch], in large letters over the picture. The same height whatever there is to say, so nothing under it moves. */
@Composable
private fun GlassWords(ch: Channel?, epg: Map<String, List<Program>>, now: Long, small: Boolean = false) {
    val time = rememberTimeFormat()
    Column(Modifier.fillMaxWidth(0.72f).height((if (small) 30.dp else 118.dp).withText()), verticalArrangement = Arrangement.Bottom) {
        if (ch == null) return@Column
        val programs = epg[ch.epgKey]
        val current = Epg.current(programs, now)
        if (small) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveDot(6.dp)
                Text("  " + ch.nameAndQuality, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1)
                if (current != null) {
                    Text("   " + current.shownTitle, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("   " + minutesLeft(current, now), style = Tabular.copy(fontSize = 13.sp), color = Muted, maxLines = 1)
                }
            }
            return@Column
        }
        val next = Epg.next(programs, now)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot(6.dp)
            Spacer(Modifier.width(8.dp))
            Text(ch.nameAndQuality, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            current?.shownTitle?.takeIf { it.isNotBlank() } ?: ch.name,
            fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = if (glassAsReleased) 34.sp else 30.sp, lineHeight = if (glassAsReleased) 40.sp else 36.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            listOfNotNull(
                current?.let { "${time.format(Date(it.start))} – ${time.format(Date(it.stop))}" },
                current?.let { minutesLeft(it, now) },
                next?.takeIf { it.title.isNotBlank() }?.let { "Next ${time.format(Date(it.start))}  ${it.title}" },
            ).joinToString("   ·   ").ifBlank { "Nothing in the TV guide" },
            style = Tabular.copy(fontSize = 14.sp), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (current != null && current.stop > current.start) {
            val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
            Box(Modifier.padding(top = if (glassAsReleased) 9.dp else 6.dp).width(280.dp).height(3.dp).thinProgress(done, Signal))
        }
        // (Proposal) What it is about, as the other looks say it.
        if (!glassAsReleased && current != null && current.desc.isNotBlank()) Text(
            current.desc, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = Paper.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ---------- phone, Live TV ----------

/** (Phone) The sound of the channel on the page is off: kept while the app is open. */
internal var glassMuted by mutableStateOf(false)

/** A round button on the picture: light on dark glass whatever the theme. */
@Composable
private fun OnPicture(icon: androidx.compose.ui.graphics.painter.Painter, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = OnBlack, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * A phone's Live TV in one page: the channel playing edge to edge on top, what's on, the groups as tabs and the open one's
 * channels. A tap on a channel plays it above, a second one (or the picture) full screen.
 */
@Composable
internal fun GlassPhoneLive(
    vm: LibraryViewModel,
    list: List<Channel>?,
    tabs: List<GlassTab>,
    selected: String,
    favIds: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyListState,
    livePreview: Boolean,
    /** The channel tapped, or the one watched last. */
    pickedId: String?,
    tapped: Boolean,
    onPick: (Channel) -> Unit,
    onGroup: (String) -> Unit,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onGroups: () -> Unit,
    onOptions: (String) -> Unit,
    onGuide: () -> Unit,
    onSearch: () -> Unit,
    onStar: (Channel) -> Unit,
    dead: Int,
    deadShown: Boolean,
    onDead: () -> Unit,
) {
    val rows = list.orEmpty()
    // The channel on the picture stays there while another group is looked at.
    var held by remember { mutableStateOf<Channel?>(null) }
    val at = remember(rows, pickedId) {
        val i = rows.indexOfFirst { it.id == pickedId }
        if (i >= 0) i else -1
    }
    val first = remember(rows) { rows.firstOrNull { !isDividerName(it.name) } }
    val shown = rows.getOrNull(at) ?: held ?: vm.index.byId[pickedId ?: ""]?.takeIf { it.kind == app.falak.player.data.Kind.LIVE } ?: first
    LaunchedEffect(shown?.id) { if (shown != null) held = shown }
    val onData = onMobileData(LocalContext.current)
    // On Wi-Fi it plays by itself; on mobile data once a channel is tapped.
    var touched by remember { mutableStateOf(false) }
    var hold by remember { mutableStateOf(false) }
    val playing by rememberStagePicture(vm, shown, livePreview && (!onData || tapped || touched || hold), if (tapped || touched) 120L else 500L) { c ->
        hold = true
        held = c
        onPick(c)
    }
    val step: (Int) -> Unit = { by ->
        val from = rows.indexOfFirst { it.id == shown?.id }
        var i = if (from < 0) (if (by > 0) 0 else rows.lastIndex) else from + by
        while (i in rows.indices && isDividerName(rows[i].name)) i += by
        rows.getOrNull(i)?.let { c ->
            touched = true
            onPick(c)
        }
    }
    val open: () -> Unit = { shown?.let(onOpen) }
    val shared by produceState(TileWords.NONE, rows) {
        value = withContext(BackgroundPass.dispatcher) { TileWords.of(rows, { it.shownLogo }) { !isActive } }
    }
    val screen = LocalConfiguration.current
    val wide = screen.screenWidthDp > screen.screenHeightDp
    val picture: @Composable (Modifier) -> Unit = { m ->
        GlassPicture(vm, shown, playing, epg, now, m, open, step, onGuide, onSearch)
    }
    val under: @Composable ColumnScope.() -> Unit = {
        GlassTabs(tabs, selected, onAll = onGroups, onPick = onGroup, onOptions = onOptions)
        if (dead > 0) {
            Text(
                deadWords(dead, deadShown), fontFamily = Sans, fontSize = 12.sp, color = Muted,
                modifier = Modifier.clickable(onClick = onDead).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val swipe = with(LocalDensity.current) { 72.dp.toPx() }
        val keys by rememberUpdatedState(tabs.filter { !it.press }.map { it.key })
        val here by rememberUpdatedState(selected)
        val pick by rememberUpdatedState(onGroup)
        Box(
            // Swipe the list: the next group, or the one before.
            Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                var moved = 0f
                detectHorizontalDragGestures(
                    onDragStart = { moved = 0f },
                    onDragEnd = {
                        val i = keys.indexOf(here)
                        if (moved <= -swipe) keys.getOrNull(i + 1)?.let(pick) else if (moved >= swipe) keys.getOrNull(i - 1)?.let(pick)
                    },
                ) { _, dx -> moved += dx }
            },
        ) {
            if (list != null && rows.isEmpty()) {
                Text("Nothing here yet", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 32.dp)) {
                    itemsIndexed(rows, key = { _, c -> c.id }) { i, c ->
                        GlassRow(i + 1, c, Epg.current(epg[c.epgKey], now), c.id in favIds, now, c.id == shown?.id, shared.of(c), { onLongPress(c) }) {
                            if (c.id == shown?.id && playing?.id == c.id) onOpen(c) else {
                                touched = true
                                onPick(c)
                            }
                        }
                    }
                }
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(minOf(screen.screenWidthDp.dp * 0.46f, (screen.screenHeightDp.dp - 110.dp).coerceAtLeast(120.dp) * 16f / 9f))) {
                picture(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                GlassNow(shown, rows, epg, now, favIds, onStar)
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 6.dp, end = 8.dp), content = under)
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            picture(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            GlassNow(shown, rows, epg, now, favIds, onStar)
            under()
        }
    }
}

/** The channel playing on a phone's Live TV page, with its few buttons; swiped sideways: the next channel. */
@Composable
private fun GlassPicture(
    vm: LibraryViewModel,
    shown: Channel?,
    playing: Channel?,
    epg: Map<String, List<Program>>,
    now: Long,
    modifier: Modifier,
    onOpen: () -> Unit,
    onStep: (Int) -> Unit,
    onGuide: () -> Unit,
    onSearch: () -> Unit,
) {
    var player by remember { mutableStateOf<Player?>(null) }
    LaunchedEffect(player, glassMuted) { player?.volume = if (glassMuted) 0f else 1f }
    // Watched here as in the full player: the phone's screen stays on while it plays.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view, playing != null) {
        view.keepScreenOn = playing != null
        onDispose { view.keepScreenOn = false }
    }
    val step by rememberUpdatedState(onStep)
    val open by rememberUpdatedState(onOpen)
    val swipe = with(LocalDensity.current) { 56.dp.toPx() }
    Box(modifier.background(Color.Black)) {
        if (playing != null && playing.id == shown?.id) {
            PreviewPicture(
                playing, playing.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() }, onOpen = {}, modifier = Modifier.fillMaxSize(),
                onPlayer = { player = it },
                cover = { GlassCover(playing) },
            )
        } else if (shown != null) {
            GlassCover(shown)
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var moved = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { moved = 0f },
                        onDragEnd = { if (moved <= -swipe) step(1) else if (moved >= swipe) step(-1) },
                    ) { _, dx -> moved += dx }
                }
                .clickable(interactionSource = null, indication = null) { open() }
                .semantics { contentDescription = "Full screen" },
        )
        Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            OnPicture(painterResource(R.drawable.ic_nav_guide), "TV guide", onClick = onGuide)
            OnPicture(painterResource(R.drawable.ic_nav_search), "Search", onClick = onSearch)
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp)) {
            OnPicture(painterResource(if (glassMuted) R.drawable.ic_sound_off else R.drawable.ic_sound_on), if (glassMuted) "Sound on" else "Sound off") { glassMuted = !glassMuted }
            OnPicture(painterResource(R.drawable.ic_full_screen), "Full screen", onClick = onOpen)
        }
        val current = shown?.let { Epg.current(epg[it.epgKey], now) }
        if (current != null && current.stop > current.start) {
            val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(Signal))
            }
        }
    }
}

/** In the picture's place until it comes: the channel's logo. */
@Composable
private fun GlassCover(ch: Channel) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B2826), Color(0xFF141211)))), contentAlignment = Alignment.Center) {
        LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.36f).fillMaxHeight(0.4f)) {
            Text(initialsOf(ch.name), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, color = OnBlack.copy(alpha = 0.7f))
        }
    }
}

/** Under the picture: what's on, on which channel and how long it has left, what's next, and the star. */
@Composable
private fun GlassNow(ch: Channel?, rows: List<Channel>, epg: Map<String, List<Program>>, now: Long, favIds: Set<String>, onStar: (Channel) -> Unit) {
    if (ch == null) return
    val time = rememberTimeFormat()
    val programs = epg[ch.epgKey]
    val current = Epg.current(programs, now)
    val next = Epg.next(programs, now)
    val number = remember(rows, ch.id) { rows.indexOfFirst { it.id == ch.id } + 1 }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                current?.shownTitle?.takeIf { it.isNotBlank() } ?: ch.name,
                fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    if (number > 0) "$number  ${ch.nameAndQuality}" else ch.nameAndQuality,
                    current?.let { minutesLeft(it, now) },
                ).joinToString("  ·  "),
                fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                next?.takeIf { it.title.isNotBlank() }?.let { "Next ${time.format(Date(it.start))}  ${it.title}" } ?: if (current == null) "Nothing in the TV guide" else " ",
                style = Tabular.copy(fontSize = 13.sp), color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
        }
        val fav = ch.id in favIds
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable { onStar(ch) }.semantics { contentDescription = if (fav) "In your lists" else "Add to favorites" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(if (fav) R.drawable.ic_pl_star else R.drawable.ic_pl_star_outline), contentDescription = null, tint = if (fav) Amber else Muted, modifier = Modifier.size(22.dp))
        }
    }
}

/** The tiles' colours, each deep enough for white words. */
private val TILES = listOf(
    Color(0xFF1F5E8C), Color(0xFF7A3E8E), Color(0xFF9A3B3B), Color(0xFF2F6E4F), Color(0xFF8A5A1E), Color(0xFF3F4FA0), Color(0xFF8C2F62), Color(0xFF256B73),
)

/** A channel on a phone's Live TV page: its logo (or a coloured tile that says which it is), its name and what's on. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun GlassRow(
    number: Int,
    ch: Channel,
    current: Program?,
    isFav: Boolean,
    now: Long,
    shown: Boolean,
    /** What its tile says (see [TileWords]); null: its logo. */
    word: String?,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    if (isDividerName(ch.name)) {
        Text(
            ch.name.trim { !it.isLetterOrDigit() }.ifBlank { ch.name },
            fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.2.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
        )
        return
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(shape)
            .pickedLine(shown, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tile = RoundedCornerShape(8.dp)
        if (word != null) {
            Box(
                Modifier.size(width = 72.dp, height = 46.dp).clip(tile).background(TILES[TileWords.colour(word, TILES.size)]).padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    word, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = (if (word.split(' ').maxOf { it.length } <= 6) 13 else 11).sp.atMost(1f), lineHeight = 14.sp.atMost(1f), color = Color.White,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Box(Modifier.size(width = 72.dp, height = 46.dp).clip(tile).background(Ink3), contentAlignment = Alignment.Center) {
                LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(5.dp)) { Initials(ch.name, 13.sp) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$number", style = Tabular.copy(fontSize = 13.sp), color = Faint, maxLines = 1, softWrap = false, modifier = Modifier.padding(end = 7.dp))
                Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                QualityMark(ch)
            }
            Text(current?.title.orEmpty(), fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != null && current.stop > current.start) {
                val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(2.dp).thinProgress(done))
            }
        }
        if (isFav) {
            Spacer(Modifier.width(10.dp))
            Icon(painterResource(R.drawable.ic_pl_star), contentDescription = "Favorite", tint = Amber, modifier = Modifier.size(15.dp))
        }
    }
}

// ---------- films and series ----------

/** A phone's category of films or series: its first title large, then every one, three in a row. */
@Composable
internal fun GlassCategory(
    vm: LibraryViewModel,
    title: String,
    list: List<Channel>,
    state: LazyGridState,
    progress: Map<String, Watch>,
    me: String,
    series: Boolean,
    sorts: List<Sort>,
    sort: Sort,
    onOpen: (Channel) -> Unit,
    onPlay: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    modifier: Modifier,
) {
    if (list.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Nothing here yet", color = Muted) }
        return
    }
    val top = list.first()
    LaunchedEffect(top.id) { vm.loadHeroArt(listOf(top), series = series) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        state = state,
        modifier = modifier,
        contentPadding = PaddingValues(bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "__top", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                GlassTitle(top, vm.heroInfo[top.id], vm.heroArt[top.id], progress[progressKey(me, top.id)], series, onPlay = { onPlay(top) }, onOpen = { onOpen(top) })
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text("  ${countLabel(list.size)}", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, softWrap = false)
                    }
                    if (sorts.size > 1) SortMenu(sorts, sort) { vm.sort = it }
                }
            }
        }
        gridItemsIndexed(list, key = { _, ch -> ch.id }) { _, ch ->
            PosterCard(ch, progress[progressKey(me, ch.id)], onClick = { onOpen(ch) }, width = null, onLongClick = { onLongPress(ch) })
        }
    }
}

/** One title across the page: its picture, its name and a few facts over the lower part, Play. */
@Composable
private fun GlassTitle(
    ch: Channel,
    info: app.falak.player.data.VodInfo?,
    art: String?,
    watch: Watch?,
    series: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val short = LocalConfiguration.current.screenHeightDp < 480
    Box(Modifier.fillMaxWidth().height((if (short) 170.dp else 250.dp).withText()).clip(shape).background(Ink3).clickable(onClick = onOpen)) {
        AsyncImage(
            model = art?.takeIf { it.isNotBlank() } ?: ch.logo, contentDescription = null, contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(ch.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 27.sp, color = OnBlack, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    ratingLabel(info?.rating?.takeIf { it.isNotBlank() } ?: ch.rating),
                    info?.year?.takeIf { it.isNotBlank() }?.take(4),
                    info?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',')?.trim(),
                    info?.duration?.takeIf { it.isNotBlank() },
                ).joinToString("  ·  ")
                if (facts.isNotEmpty()) Text(facts, fontFamily = Sans, fontSize = 13.sp, color = OnBlack.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            Row(
                Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(OnBlack).clickable(onClick = onPlay).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color(0xFF121110), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (series) "Episodes" else if (startedOf(watch)) "Resume" else "Play", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color(0xFF121110), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Started and not finished. */
internal fun startedOf(w: Watch?): Boolean = w != null && w.dur > 0 && w.pos > 0 && !w.done

/** "Resume · 34 min left", for what was started and not finished; else null. */
internal fun resumeWords(w: Watch?): String? =
    if (w == null || !startedOf(w)) null else "Resume  ·  ${((w.dur - w.pos) / 60_000L).coerceAtLeast(1)} min left"

/** TV: what the page says over the picture instead of the menu: the time, and that the menu is up there. */
@Composable
internal fun BoxScope.GlassTopHint(shown: Boolean) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "glassHint")
    if (alpha <= 0.01f) return
    Box(Modifier.align(Alignment.TopEnd).padding(top = TV_SAFE_TOP, end = TV_SAFE_SIDE).height(58.dp).alpha(alpha), contentAlignment = Alignment.CenterEnd) {
        Clock(Modifier.offset(x = 10.dp).background(Ink.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
    }
    // (12.2) On the time's own line.
    Box(Modifier.align(Alignment.TopCenter).padding(top = TV_SAFE_TOP).height(58.dp).alpha(alpha), contentAlignment = Alignment.Center) {
        Text(
            "▲ Menu", fontFamily = Sans, fontSize = 12.sp, color = Muted,
            modifier = Modifier.background(Ink.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

// ---------- tablet on its side, Live TV (proposal) ----------

/**
 * A tablet's Live TV: the channel fills the page, the channels stand over it on glass at the left, what's on at the right foot with what can
 * be done with it. The groups open beside the channels. A tap on the picture is the full screen; swiped, the next channel.
 */
@Composable
internal fun GlassTabletLive(
    vm: LibraryViewModel,
    list: List<Channel>?,
    tabs: List<GlassTab>,
    selected: String,
    favIds: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyListState,
    livePreview: Boolean,
    pickedId: String?,
    tapped: Boolean,
    onPick: (Channel) -> Unit,
    onGroup: (String) -> Unit,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onOptions: (String) -> Unit,
    onStar: (Channel) -> Unit,
    groups: @Composable (Modifier) -> Unit,
) {
    val rows = list.orEmpty()
    var held by remember { mutableStateOf<Channel?>(null) }
    val first = remember(rows) { rows.firstOrNull { !isDividerName(it.name) } }
    val shown = rows.firstOrNull { it.id == pickedId } ?: held ?: vm.index.byId[pickedId ?: ""]?.takeIf { it.kind == app.falak.player.data.Kind.LIVE } ?: first
    LaunchedEffect(shown?.id) { if (shown != null) held = shown }
    val onData = onMobileData(LocalContext.current)
    val playing by rememberStagePicture(vm, shown, livePreview && (!onData || tapped), 300L) { c ->
        held = c
        onPick(c)
    }
    var groupsOpen by remember { mutableStateOf(false) }
    val shared by produceState(TileWords.NONE, rows) {
        value = withContext(BackgroundPass.dispatcher) { TileWords.of(rows, { it.shownLogo }) { !isActive } }
    }
    val step: (Int) -> Unit = { by ->
        var i = rows.indexOfFirst { it.id == shown?.id } + by
        while (i in rows.indices && isDividerName(rows[i].name)) i += by
        rows.getOrNull(i)?.let(onPick)
    }
    val go by rememberUpdatedState(step)
    val swipe = with(LocalDensity.current) { 72.dp.toPx() }
    val ink = Color(0xFF0F0E0D)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val p = playing
        if (p != null && p.id == shown?.id) {
            PreviewPicture(
                p, p.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() }, onOpen = {}, modifier = Modifier.fillMaxSize(),
                bare = true, cover = { GlassCover(p) }, fill = true,
            )
        } else if (shown != null) {
            GlassCover(shown)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.42f to Color.Transparent, 1f to ink.copy(alpha = 0.86f))))
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    var moved = 0f
                    detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragEnd = { if (moved <= -swipe) go(1) else if (moved >= swipe) go(-1) }) { _, dx -> moved += dx }
                }
                .clickable(interactionSource = null, indication = null) { shown?.let(onOpen) }
                .semantics { contentDescription = "Full screen" },
        )
        Row(Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompositionLocalProvider2 {
                if (groupsOpen) groups(Modifier.width(250.dp).fillMaxHeight().windowGlass(WindowGlass.PANEL).padding(horizontal = 8.dp, vertical = 12.dp))
                Column(Modifier.width(400.dp).fillMaxHeight().windowGlass(WindowGlass.PANEL).padding(top = 10.dp)) {
                    GlassTabs(tabs, selected, onAll = { groupsOpen = !groupsOpen }, onPick = onGroup, onOptions = onOptions, side = 12.dp)
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 14.dp)) {
                        itemsIndexed(rows, key = { _, c -> c.id }) { i, c ->
                            GlassRow(i + 1, c, Epg.current(epg[c.epgKey], now), c.id in favIds, now, c.id == shown?.id, shared.of(c), { onLongPress(c) }) {
                                if (c.id == shown?.id) onOpen(c) else onPick(c)
                            }
                        }
                    }
                }
            }
            if (shown != null) TabletWords(vm, shown, rows, epg, now, shown.id in favIds, few = groupsOpen, { onOpen(shown) }, { onStar(shown) }, Modifier.weight(1f).align(Alignment.Bottom).padding(start = 18.dp, end = 10.dp, bottom = 8.dp))
        }
    }
}

/** The glass here stands over a playing picture. */
@Composable
private fun CompositionLocalProvider2(content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalOverPicture provides true, content = content)

@Composable
private fun TabletWords(
    vm: LibraryViewModel, ch: Channel, rows: List<Channel>, epg: Map<String, List<Program>>, now: Long, fav: Boolean, few: Boolean,
    onWatch: () -> Unit, onStar: () -> Unit, modifier: Modifier,
) {
    val time = rememberTimeFormat()
    val programs = epg[ch.epgKey]
    val current = Epg.current(programs, now)
    val number = remember(rows, ch.id) { rows.indexOfFirst { it.id == ch.id } + 1 }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot(6.dp)
            Text("  " + (if (number > 0) "$number  ·  " else "") + ch.nameAndQuality, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            current?.shownTitle?.takeIf { it.isNotBlank() } ?: ch.name,
            fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, color = Paper, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            listOfNotNull(current?.let { "${time.format(Date(it.start))} – ${time.format(Date(it.stop))}" }, current?.let { minutesLeft(it, now) }).joinToString("   ·   ").ifBlank { "Nothing in the TV guide" },
            style = Tabular.copy(fontSize = 14.sp), color = Muted, maxLines = 1, modifier = Modifier.padding(top = 4.dp),
        )
        if (current != null && current.stop > current.start) {
            val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
            Box(Modifier.padding(top = 10.dp).width(320.dp).height(3.dp).thinProgress(done, Signal))
        }
        if (current != null && current.desc.isNotBlank()) Text(
            current.desc, fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp).widthIn(max = 620.dp),
        )
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperButton("Full screen", Icons.Filled.PlayArrow, onClick = onWatch)
            GlassIcon(painterResource(if (fav) R.drawable.ic_pl_star else R.drawable.ic_pl_star_outline), if (fav) "In Favorites" else "Favorite", tint = if (fav) Amber else Paper, onClick = onStar)
            if (!vm.kidsActive) GlassIcon(painterResource(R.drawable.ic_pl_record), "Record") { vm.recordFor = ch }
            GlassIcon(painterResource(R.drawable.ic_nav_guide), "TV guide") { vm.openFromMenu(Screen.GUIDE) }
        }
        val coming = programs.orEmpty().filter { it.start >= (current?.stop ?: now) }.take(if (few) 2 else 3)
        if (coming.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            coming.forEach { c ->
                CompositionLocalProvider2 {
                    Column(Modifier.weight(1f).windowGlass(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp)) {
                        Text(time.format(Date(c.start)), style = Tabular.copy(fontSize = 12.sp), color = Muted, maxLines = 1)
                        Text(c.shownTitle, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
