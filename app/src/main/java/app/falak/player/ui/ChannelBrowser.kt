package app.falak.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Program
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos

/**
 * Sizes shared with the player, which fits the picture into the free space beside the browser
 * (above it on a phone held upright).
 */
object BrowserLayout {
    // (12.2) [tv]: a TV or a tablet; a tablet had a phone's narrow list, with half of each programme's name.
    // (10.5, the owner: "change where the list opens and its size") narrower, on the left.
    fun channelsWidthDp(tv: Boolean): Int = if (tv) 360 else 300
    fun groupsWidthDp(tv: Boolean): Int = if (tv) 220 else 150

    /** Upright phones: the picture sits on top across the full width, the list below it. */
    const val PORTRAIT_GROUPS_DP = 140

    /** Width taken by the browser in landscape, in dp. */
    fun panelWidthDp(tv: Boolean, showGroups: Boolean): Int =
        channelsWidthDp(tv) + if (showGroups) groupsWidthDp(tv) else 0
}

/**
 * In-player browser. It opens on the channels of the playing channel's group; Left (or the Groups
 * button) brings in the list of groups. The picture keeps playing beside it. Picking a live channel
 * plays it there; picking the channel that is already playing goes back to full screen.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ChannelBrowser(
    open: Boolean,
    showGroups: Boolean,
    groups: Map<String, List<Channel>>,
    currentId: String?,
    /** (8.65) the list the player was opened from: shown first when the current channel is in it. */
    startIn: String? = null,
    epg: Map<String, List<Program>>,
    favorites: Set<String> = emptySet(),
    canFavorite: (Channel) -> Boolean = { false },
    onFavorite: (Channel) -> Unit = {},
    onShowGroups: (Boolean) -> Unit,
    onPick: (List<Channel>, Channel) -> Unit,
    onClose: () -> Unit,
) {
    val tv = isTv()
    val timeFormat = rememberTimeFormat()
    // (8.71) On its side the list is a glass panel over the whole picture; upright it stays under the picture.
    // (10.5) On the left now (it was on the right), so it comes in from the left.
    val side = -1
    AnimatedVisibility(
        visible = open,
        enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { side * it / 3 } + fadeIn(tween(220)),
        exit = slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { side * it / 3 } + fadeOut(tween(180)),
    ) {
        // This content is disposed after the exit animation, so plain remember resets on every open.
        val startGroup = remember {
            startIn?.takeIf { g -> groups[g]?.any { it.id == currentId } == true }
                ?: groups.entries.firstOrNull { e -> e.value.any { it.id == currentId } }?.key ?: groups.keys.firstOrNull()
        }
        // `group` follows the remote instantly; the channel list follows once it rests for a moment,
        // so holding up/down through many groups stays smooth.
        var group by remember { mutableStateOf(startGroup) }
        var shown by remember { mutableStateOf(startGroup) }
        LaunchedEffect(group) {
            if (group != shown) {
                delay(160)
                shown = group
            }
        }
        val channels = groups[shown].orEmpty()
        val now = remember { System.currentTimeMillis() }
        val currentFocus = remember { FocusRequester() }
        val firstFocus = remember { FocusRequester() }
        val groupFocus = remember { FocusRequester() }

        // The remote goes to the groups when they appear, and back to the channels when they close.
        // (10.5, the owner: the list must open with the remote on the channel playing) when that channel is in the
        // group shown, only it takes the remote (tried for up to a second while the list comes in), never the first.
        LaunchedEffect(showGroups) {
            val playingHere = groups[shown].orEmpty().any { it.id == currentId }
            repeat(if (playingHere && !showGroups) 24 else 8) {
                delay(45)
                val ok = if (showGroups) {
                    runCatching { groupFocus.requestFocus() }.isSuccess
                } else if (playingHere) {
                    runCatching { currentFocus.requestFocus() }.isSuccess
                } else {
                    runCatching { firstFocus.requestFocus() }.isSuccess
                }
                if (ok) return@LaunchedEffect
            }
            if (!showGroups) runCatching { firstFocus.requestFocus() }
        }

        // Tapping the picture (outside the list) closes the browser.
        BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } }) {
            val portrait = maxHeight > maxWidth
            val tablet = isTablet()
            val top = if (portrait) maxWidth * 9f / 16f else 0.dp
            val groupsWidth = (if (portrait) BrowserLayout.PORTRAIT_GROUPS_DP else BrowserLayout.groupsWidthDp(tv || tablet)).dp
            val panelShape = RoundedCornerShape(if (tv) 26.dp else 20.dp)
            val edge = if (tv) 24.dp else 12.dp
            Row(
                Modifier
                    .then(
                        if (portrait) {
                            Modifier.fillMaxWidth().padding(top = top).fillMaxHeight().background(Ink.copy(alpha = 0.97f))
                        } else {
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(top = edge, bottom = edge, start = edge)
                                .fillMaxHeight()
                                .clip(panelShape)
                                .background(Color(0xE6201E1C), panelShape)
                                .border(1.dp, Paper.copy(alpha = 0.18f), panelShape)
                        },
                    )
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                // Groups: only when asked for.
                AnimatedVisibility(
                    visible = showGroups,
                    enter = expandHorizontally(tween(180)) + fadeIn(tween(180)),
                    exit = shrinkHorizontally(tween(160)) + fadeOut(tween(120)),
                ) {
                    Row(Modifier.fillMaxHeight()) {
                        Column(Modifier.width(groupsWidth).fillMaxHeight().padding(top = 22.dp)) {
                            Box(Modifier.padding(start = 18.dp, bottom = 8.dp)) { Kicker("Groups", color = Muted) }
                            val groupNames = remember(groups) { groups.keys.toList() }
                            val groupState = rememberLazyListState(
                                initialFirstVisibleItemIndex = (groupNames.indexOf(group) - 3).coerceAtLeast(0),
                            )
                            LazyColumn(
                                state = groupState,
                                contentPadding = PaddingValues(bottom = 24.dp),
                                // Right (or OK) goes back to the channels of the group the remote is on.
                                modifier = Modifier.onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                                        shown = group
                                        onShowGroups(false)
                                        true
                                    } else {
                                        false
                                    }
                                },
                            ) {
                                itemsIndexed(groupNames, key = { _, g -> g }) { _, g ->
                                    val sel = g == group
                                    val shape = RoundedCornerShape(8.dp)
                                    val own = remember { FocusRequester() }
                                    Text(
                                        g,
                                        fontFamily = Sans,
                                        fontSize = 14.sp,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (sel) Paper else Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .focusRequester(if (sel) groupFocus else own)
                                            .onFocusChanged { if (it.isFocused) group = g }
                                            .rowFocus(shape, if (sel) Paper.copy(alpha = GLASS_LIT_FILL * 0.7f) else Color.Transparent)
                                            .clickable {
                                                group = g
                                                shown = g
                                                onShowGroups(false)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
                    }
                }

                // Channels of the selected group
                Column(
                    Modifier
                        .then(if (portrait) Modifier.weight(1f) else Modifier.width(BrowserLayout.channelsWidthDp(tv || tablet).dp))
                        .fillMaxHeight()
                        .padding(top = 16.dp),
                ) {
                    Row(Modifier.padding(start = 8.dp, bottom = 6.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!showGroups) {
                            val shape = RoundedCornerShape(50)
                            Row(
                                Modifier
                                    .rowFocus(shape, Ink3)
                                    .clickable { onShowGroups(true) }
                                    .padding(start = 4.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
                                Text("Groups", fontFamily = Sans, fontSize = 12.sp, color = Muted)
                            }
                            Spacer(Modifier.width(10.dp))
                        } else {
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            shown.orEmpty(),
                            fontFamily = Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${channels.size}", style = Tabular.copy(fontSize = 13.sp), color = Faint)
                    }
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = (channels.indexOfFirst { it.id == currentId } - 4).coerceAtLeast(0),
                    )
                    // (10.5) The playing channel in the middle of the list.
                    LaunchedEffect(shown) {
                        val i = channels.indexOfFirst { it.id == currentId }
                        listState.scrollToItem((if (i >= 0) i - 4 else 0).coerceAtLeast(0))
                        if (i >= 0) {
                            withFrameNanos { }
                            val seen = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
                            listState.scrollToItem((i - seen / 2).coerceAtLeast(0))
                        }
                    }
                    // (10.5) CH ± a page at a time, numbers typed jump to that line; the rows that are drawn keep
                    // their focus handles so the remote can be put on the one wanted.
                    val rowFocus = remember { HashMap<Int, FocusRequester>() }
                    var focusedRow by remember { mutableStateOf(-1) }
                    val scope = rememberCoroutineScope()
                    var typedNumber by remember { mutableStateOf("") }
                    fun goTo(target: Int) {
                        if (channels.isEmpty()) return
                        val to = target.coerceIn(0, channels.lastIndex)
                        scope.launch {
                            val seen = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
                            listState.scrollToItem((to - seen / 2).coerceAtLeast(0))
                            repeat(6) {
                                withFrameNanos { }
                                if (rowFocus[to]?.let { f -> runCatching { f.requestFocus() }.isSuccess } == true) return@launch
                            }
                        }
                    }
                    LaunchedEffect(typedNumber) {
                        if (typedNumber.isEmpty()) return@LaunchedEffect
                        delay(1_200)
                        typedNumber.toIntOrNull()?.let { goTo(it - 1) }
                        typedNumber = ""
                    }
                    // Down on the last channel comes back to the first; up on the first goes to the last.
                    val loop = rememberFocusLoop()
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 24.dp),
                        // Left brings in the groups.
                        modifier = Modifier.weight(1f).focusLoop(loop, listState, channels.size, up = true).onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val native = e.nativeKeyEvent
                            val page = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(2) - 1
                            val at = focusedRow.coerceAtLeast(0)
                            val digit = native.keyCode - android.view.KeyEvent.KEYCODE_0
                            when {
                                e.key == Key.DirectionLeft -> { onShowGroups(true); true }
                                // CH+ / Page down: a page further (held, a line at a time); CH− / Page up: back.
                                e.key == Key.ChannelUp || e.key == Key.PageDown -> { goTo(at + if (native.repeatCount > 0) 1 else page); true }
                                e.key == Key.ChannelDown || e.key == Key.PageUp -> { goTo(at - if (native.repeatCount > 0) 1 else page); true }
                                digit in 0..9 && native.repeatCount == 0 -> {
                                    if (typedNumber.length < 4) typedNumber += digit.toString()
                                    true
                                }
                                else -> false
                            }
                        },
                    ) {
                        itemsIndexed(channels, key = { _, ch -> ch.id }) { i, ch ->
                            val playing = ch.id == currentId
                            val shape = RoundedCornerShape(8.dp)
                            val own = remember { FocusRequester() }
                            val prog = Epg.current(epg[ch.epgKey], now)
                            val handle = when {
                                playing -> currentFocus
                                i == 0 -> firstFocus
                                else -> own
                            }
                            androidx.compose.runtime.DisposableEffect(i, handle) {
                                rowFocus[i] = handle
                                onDispose { if (rowFocus[i] === handle) rowFocus.remove(i) }
                            }
                            var lit by remember { mutableStateOf(false) }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .onFocusChanged { f ->
                                        lit = f.isFocused
                                        if (f.isFocused) focusedRow = i
                                    }
                                    .loopItem(loop, i)
                                    .focusRequester(handle)
                                    .rowFocus(shape, if (playing) Signal.copy(alpha = 0.16f) else Color.Transparent)
                                    // Hold OK (or long-press) to add or remove it from Favorites.
                                    .combinedClickable(
                                        onClick = { onPick(channels, ch) },
                                        onLongClick = { if (canFavorite(ch)) onFavorite(ch) },
                                    )
                                    .padding(horizontal = 10.dp, vertical = if (tv) 6.dp else 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${i + 1}",
                                    style = Tabular.copy(fontSize = 12.sp),
                                    color = if (playing) Signal else Faint,
                                    modifier = Modifier.width(32.dp),
                                )
                                Box(
                                    Modifier.size(if (tv) 44.dp else 48.dp, if (tv) 28.dp else 30.dp).clip(RoundedCornerShape(4.dp)).background(Ink3),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LogoOr(
                                        url = ch.shownLogo,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(4.dp),
                                    ) { Initials(ch.name, 12.sp) }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (prog != null) {
                                        val length = (prog.stop - prog.start).coerceAtLeast(1L).toFloat()
                                        // (10.5) What's on and how far it is, on one line.
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                if (lit || playing) "${prog.title}  ·  ${minutesLeft(prog, now)}" else prog.title,
                                                fontFamily = Sans,
                                                fontSize = 12.sp,
                                                color = Muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (tv) {
                                                Spacer(Modifier.width(8.dp))
                                                Box(Modifier.width(44.dp).height(3.dp).clip(RoundedCornerShape(4.dp)).background(Hairline)) {
                                                    Box(Modifier.fillMaxWidth(((now - prog.start) / length).coerceIn(0f, 1f)).height(3.dp).background(Along))
                                                }
                                            }
                                        }
                                        // (12.2) With a finger the line stands under the name: beside it, it took half of the name's room.
                                        if (!tv) {
                                            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(4.dp)).background(Hairline)) {
                                                Box(Modifier.fillMaxWidth(((now - prog.start) / length).coerceIn(0f, 1f)).height(2.dp).background(Along))
                                            }
                                        }
                                    }
                                    // TV (8.44, the owner): what's on next too; (10.5) for the channel under the remote
                                    // and the one playing only, so more channels fit.
                                    if (tv && (lit || playing)) {
                                        Epg.next(epg[ch.epgKey], now)?.let { next ->
                                            Text(
                                                "Next ${timeFormat.format(java.util.Date(next.start))}  ${next.title}",
                                                fontFamily = Sans,
                                                fontSize = 12.sp,
                                                color = Faint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(top = 4.dp),
                                            )
                                        }
                                    }
                                }
                                if (playing) {
                                    Spacer(Modifier.width(8.dp))
                                    LiveDot(7.dp)
                                }
                                if (canFavorite(ch)) {
                                    // Its own stop for the remote: right from the row, then OK.
                                    val fav = ch.id in favorites
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        Modifier
                                            // (10.5) smaller, so the rows are lower and more channels fit
                                            .size(if (tv) 30.dp else 36.dp)
                                            .rowFocus(CircleShape, Color.Transparent)
                                            .clickable { onFavorite(ch) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.Star,
                                            contentDescription = if (fav) "Remove from Favorites" else "Add to Favorites",
                                            tint = if (fav) Amber else Faint.copy(alpha = 0.5f),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // (10.5) TV: what the keys do, under the list.
                    if (tv) {
                        Text(
                            if (typedNumber.isNotEmpty()) "Go to $typedNumber…" else "▲▼ move  ·  CH ± page  ·  ◀ groups  ·  OK play",
                            fontFamily = Sans,
                            fontSize = 11.sp,
                            color = Faint,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The row the remote is on: a light fill and a paper outline, easy to see from the sofa. */
@Composable
private fun Modifier.rowFocus(shape: Shape, base: Color): Modifier {
    var focused by remember { mutableStateOf(false) }
    // (8.48) The fill and the outline fade in; only the drawing follows the animation.
    val lit by androidx.compose.animation.core.animateFloatAsState(
        if (focused) 1f else 0f,
        androidx.compose.animation.core.tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS),
        label = "rowFocus",
    )
    val paper = Paper
    return this
        .onFocusChanged { focused = it.isFocused }
        .clip(shape)
        .background(base)
        .drawBehind { if (lit > 0.01f) drawRect(paper.copy(alpha = 0.16f * lit)) }
        .focusOutline(shape, paper) { lit }
}
