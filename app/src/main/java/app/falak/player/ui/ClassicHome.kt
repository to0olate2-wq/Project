@file:OptIn(ExperimentalFoundationApi::class)

package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.isDividerName
import app.falak.player.data.progressKey
import app.falak.player.data.mine
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import java.util.Date
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign

/**
 * (8.75) Home in the Classic look (the owner OK'd the picture): a set-top box's start page, no big pictures. The
 * channel watched last playing small with what's on and Watch / TV guide / All channels, then two lists: your
 * favorite channels with what's on now (the channels watched lately when there are no favorites), and Continue
 * watching. TV: the picture and the lists side by side; phones: one column.
 *
 * (11.3; the owner: every look has everything) Under that first screen, as it was, come the rows of Cinema's Home
 * ([homeRows], as Settings → Home rows has them), without the two lists already here. TV: Down from the lists; each
 * row slides to the top as the remote reaches it ([HomeScroller]), Up from the first brings the first screen back.
 */
@Composable
internal fun ClassicHome(
    vm: LibraryViewModel,
    state: AppState,
    locked: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    onPlay: (List<Channel>, Channel) -> Unit,
) {
    val p = vm.playlist ?: return
    val index = vm.index
    val me = state.mine(p.id)
    val tv = isTv()
    fun ok(ch: Channel) = locked.isEmpty() || ch.group !in locked
    val home = rememberHomeData(vm, state, p, locked, epg, now, onPlay)
    val channels = home.favLive.ifEmpty { home.recentLive }
    val channelsTitle = if (home.favLive.isNotEmpty()) "Favorite channels" else "Recently watched"
    val continueWatching = home.continueWatching
    val here = setOf("continue", if (home.favLive.isNotEmpty()) "favLive" else "recentLive")
    val watchedLast = remember(state.lastLive[me], index, locked) {
        state.lastLive[me]?.let { index.byId[it] }?.takeIf { it.kind == Kind.LIVE && ok(it) }
    }
    val lead = watchedLast ?: channels.firstOrNull() ?: remember(index, locked) { index.live.firstOrNull { ok(it) && !isDividerName(it.name) } }
    val openItem: (Channel) -> Unit = { ch ->
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            ch.kind == Kind.MOVIE && index.byId.containsKey(ch.id) -> vm.openDetails(ch)
            // (11.3) By itself, as in Cinema: "next" went to another show's episode.
            else -> onPlay(listOf(ch), ch)
        }
    }
    // (11.3) With its group, so the next and previous channel work (as Cinema's Up next).
    val playLast: () -> Unit = {
        lead?.let { ch -> onPlay(index.groupsOf(Kind.LIVE)[ch.group]?.takeIf { l -> l.any { it.id == ch.id } } ?: listOf(ch), ch) }
    }
    val allChannels: () -> Unit = {
        vm.openListOver(Section.LIVE, ALL_FILTER)
    }
    var removing by remember { mutableStateOf<Channel?>(null) }
    var finishOpen by remember { mutableStateOf(false) }

    val head: @Composable (Modifier) -> Unit = { m ->
        ClassicNowPlaying(vm, lead, watchedLast != null, epg, now, playLast, { vm.screen = Screen.GUIDE }, allChannels, tv, state.settings.livePreview, m)
    }
    // (11.1) Both lists make only the lines in view: with 150 favourites every line was made each time Home opened.
    val channelLine: @Composable (Int) -> Unit = { i ->
        channels.getOrNull(i)?.let { ch -> ClassicChannelLine(i + 1, ch, epg, now, { vm.listSheetFor = ch }) { onPlay(channels, ch) } }
    }
    // "What can I finish?" is the list's last line, once there are two to choose from (as the row's last card in Cinema).
    val continueLines = continueWatching.size + if (continueWatching.size >= 2) 1 else 0
    val continueLine: @Composable (Int) -> Unit = { i ->
        val ch = continueWatching.getOrNull(i)
        if (ch == null) {
            ClassicFinishLine { finishOpen = true }
        } else {
            val w = state.progress[progressKey(me, ch.id)]
            ClassicContinueLine(ch, w?.pos ?: 0, w?.dur ?: 0, { removing = ch }) { openItem(ch) }
        }
    }

    HomeFromTopInNewLook(vm, "classic")
    val page = vm.marqueeStateFor(Section.HOME)
    val scope = rememberCoroutineScope()
    val inherited = LocalBringIntoViewSpec.current
    val scroller = remember(page, tv) { if (tv) HomeScroller(page, scope, inherited) else null }
    val returning = rememberReturning(vm, page, firstRow = 1)
    // Coming back, each list opens at the line left. (Kept here: the first screen goes while the rows are looked at.)
    val channelsAt = rememberLazyListState(remember { (channels.indexOfFirst { it.id == returning?.id } - 3).coerceAtLeast(0) })
    val continueAt = rememberLazyListState(remember { (continueWatching.indexOfFirst { it.id == returning?.id } - 3).coerceAtLeast(0) })
    val rowStates = remember(vm) { { key: String -> vm.rowState(Section.HOME, key) } }
    val tapMemory = remember(vm) { { row: String?, id: String -> vm.lastCard = ReturnFocus(row, id) } }
    CompositionLocalProvider(
        LocalHomeScroller provides scroller,
        LocalBringIntoViewSpec provides (scroller?.manual ?: inherited),
        LocalRowStates provides rowStates,
        LocalCardTap provides tapMemory,
        LocalReturnFocus provides returning,
    ) {
        if (tv) {
            LazyColumn(Modifier.fillMaxSize().onPlaced { scroller?.viewport = it }, state = page) {
                item(key = "first") {
                    // (8.91) The top block as tall as Cinema's panel and starting where it does, with its buttons on
                    // the same line; the page's left edge where theirs is.
                    // (11.5) Nothing watched and no favorites yet: no empty boxes, the rows (Top 10, new films…) come up instead.
                    // With only one of the two, it has the whole width.
                    val none = channels.isEmpty() && continueWatching.isEmpty()
                    Column((if (none) Modifier.fillMaxWidth() else Modifier.fillParentMaxSize()).pinToTop().padding(start = 4.dp, bottom = 16.dp)) {
                        head(Modifier.fillMaxWidth().height(HOME_HEAD.withText()))
                        if (!none) {
                            Spacer(Modifier.height(18.dp))
                            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                if (channels.isNotEmpty()) ClassicPanel(channelsTitle, "On now", channels.size, channelsAt, Modifier.weight(1.1f).fillMaxHeight(), channelLine)
                                if (continueWatching.isNotEmpty()) ClassicPanel("Continue watching", null, continueLines, continueAt, Modifier.weight(1f).fillMaxHeight(), continueLine)
                            }
                        }
                    }
                }
                homeRows(home, skip = here)
                item(key = "foot") { Spacer(Modifier.height(40.dp)) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = page, // (11.1) From edge to edge of the page, as every other page (it was set in twice).
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = BAR_HEIGHT + 24.dp)) {
                item(key = "now") { head(Modifier.fillMaxWidth()) }
                if (channels.isNotEmpty()) panelLines("channels", channelsTitle, "On now", channels.size, channelLine)
                if (continueWatching.isNotEmpty()) panelLines("continue", "Continue watching", null, continueLines, continueLine)
                homeRows(home, skip = here)
            }
        }
    }

    removing?.let { ch -> RemoveDialog(ch, "Continue watching", onDismiss = { removing = null }) { vm.removeFromContinue(ch) } }
    if (finishOpen) {
        FinishDialog(continueWatching, state.progress, me, onDismiss = { finishOpen = false }) { ch ->
            finishOpen = false
            onPlay(listOf(ch), ch)
        }
    }
}

/** The channel watched last, playing small (TV; phones on Wi-Fi), with what's on and three buttons. */
@Composable
private fun ClassicNowPlaying(
    vm: LibraryViewModel,
    ch: Channel?,
    /** [ch] is the channel watched last (false: nothing watched yet, a favorite or the first one stands there). */
    last: Boolean,
    epg: Map<String, List<Program>>,
    now: Long,
    onWatch: () -> Unit,
    onGuide: () -> Unit,
    onAll: () -> Unit,
    tv: Boolean,
    livePreview: Boolean,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val timeFormat = rememberTimeFormat()
    val playHere = tv || remember { !onMobileData(context) }
    var playing by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(ch?.id, livePreview, playHere) {
        playing = null
        if (ch == null || !livePreview || !playHere) return@LaunchedEffect
        delay(1_200L)
        playing = ch
    }
    LaunchedEffect(playing) { if (playing != null) MiniPlayerState.close() }
    val shape = RoundedCornerShape(8.dp)
    val picture: @Composable (Modifier) -> Unit = { m ->
        Box(m.clip(shape).background(Color.Black).border(1.dp, Hairline, shape)) {
            val shown = playing
            if (ch != null && shown != null && shown.id == ch.id) {
                PreviewPicture(shown, shown.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() }, onOpen = { playing = null; onWatch() }, modifier = Modifier.fillMaxSize())
            } else if (ch != null) {
                ReadmePicture(ch.name, Modifier.fillMaxSize())
                if (ch.id.isEmpty()) Box(Modifier.fillMaxSize().background(Ink3), contentAlignment = Alignment.Center) {
                    LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.3f).fillMaxHeight(0.4f)) { Initials(ch.name, 28.sp) }
                }
            }
            Text(
                "LIVE",
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = OnSignal,
                modifier = Modifier.padding(10.dp).clip(RoundedCornerShape(4.dp)).background(Signal).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
    val programs = ch?.let { epg[it.epgKey] }
    val current = Epg.current(programs, now)
    val next = Epg.next(programs, now)
    val info: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(
                if (ch == null) "No channel yet" else if (last) "${ch.nameAndQuality} · watched last" else ch.nameAndQuality,
                fontFamily = Sans,
                fontSize = 14.sp,
                color = Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                current?.shownTitle ?: ch?.name ?: "Live TV",
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = if (tv) 28.sp else 21.sp,
                lineHeight = if (tv) 33.sp else 26.sp,
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (current != null) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${timeFormat.format(Date(current.start))} – ${timeFormat.format(Date(current.stop))}", style = Tabular.copy(fontSize = 15.sp), color = Muted)
                    Spacer(Modifier.width(10.dp))
                    Text(minutesLeft(current, now), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Signal)
                }
                if (current.stop > current.start) {
                    val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = if (tv) 8.dp else 10.dp).fillMaxWidth().height(4.dp).thinProgress(done, Signal))
                }
                if (tv && current.desc.isNotBlank()) {
                    Text(current.desc, fontFamily = Sans, fontSize = 15.sp, lineHeight = 21.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
            if (next != null) {
                Text("Next ${timeFormat.format(Date(next.start))} · ${next.title}", style = Tabular.copy(fontSize = 14.sp), color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (tv) 4.dp else 6.dp))
            }
            // (8.91) TV: the buttons at the block's foot, on the same line as the other looks' buttons.
            if (tv) Spacer(Modifier.weight(1f).heightIn(min = 12.dp)) else Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(bottom = if (tv) HOME_BUTTONS_BOTTOM else 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaperButton("Watch", Icons.Filled.PlayArrow, enabled = ch != null, onClick = onWatch)
                OutlinePill(if (tv) "TV guide" else "Guide", painterResource(R.drawable.ic_nav_guide), onClick = onGuide)
                if (tv && LocalDensity.current.fontScale <= 1.15f) OutlinePill("Channels", painterResource(R.drawable.ic_nav_live), onClick = onAll)
            }
        }
    }
    if (tv) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // (11.1) The picture keeps its size; with larger text only the words get more room.
            picture(Modifier.height(HOME_HEAD).aspectRatio(16f / 9f))
            info(Modifier.weight(1f).fillMaxHeight())
        }
    } else if (LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }) {
        // (11.1) A phone on its side: the picture on the left (across the width it filled the screen).
        Row(modifier.clip(shape).background(Ink2).border(1.dp, Hairline, shape), verticalAlignment = Alignment.CenterVertically) {
            picture(Modifier.weight(0.42f).aspectRatio(16f / 9f))
            info(Modifier.weight(0.58f).padding(14.dp))
        }
    } else {
        Column(modifier.clip(shape).background(Ink2).border(1.dp, Hairline, shape)) {
            picture(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            info(Modifier.fillMaxWidth().padding(14.dp))
        }
    }
}

private val PANEL = 8.dp

/** The heading line of a panel: its name, and a word about it on the right. */
@Composable
private fun PanelHead(title: String, note: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Paper, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(12.dp))
        // (At the panel's right edge; what an empty list is for may take two lines rather than being cut.)
        if (note != null) Text(note, fontFamily = Sans, fontSize = 13.sp, lineHeight = 17.sp, color = Faint, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** TV: a flat panel with a heading line, its [count] lines scrolling within it. */
@Composable
private fun ClassicPanel(title: String, note: String?, count: Int, list: LazyListState, modifier: Modifier, line: @Composable (Int) -> Unit) {
    val shape = RoundedCornerShape(PANEL)
    Column(modifier.clip(shape).background(Ink2).border(1.dp, Hairline, shape)) {
        PanelHead(title, note)
        // (The page places whole rows itself, see HomeScroller; the panel scrolls to its line as any list.)
        CompositionLocalProvider(LocalBringIntoViewSpec provides (LocalHomeScroller.current?.inner ?: LocalBringIntoViewSpec.current)) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) { items(count) { line(it) } }
        }
    }
}

/** Phones: the same panel as lines of the page's own list, so only the lines in view are made. */
private fun LazyListScope.panelLines(key: String, title: String, note: String?, count: Int, line: @Composable (Int) -> Unit) {
    item(key = key) { Box(Modifier.padding(top = 18.dp).fillMaxWidth().panelPart(first = true, last = count == 0)) { PanelHead(title, note) } }
    items(count, contentType = { key }) { i -> Box(Modifier.fillMaxWidth().panelPart(first = false, last = i == count - 1)) { line(i) } }
}

/** One stretch of a panel: its fill and side lines, with the rounded corners only at the panel's own ends. */
@Composable
private fun Modifier.panelPart(first: Boolean, last: Boolean): Modifier {
    val fill = Ink2
    val edge = Hairline
    return clipToBounds().drawBehind {
        val r = PANEL.toPx()
        val w = 1.dp.toPx()
        val up = if (first) 0f else r * 2
        val down = if (last) 0f else r * 2
        drawRoundRect(fill, Offset(0f, -up), Size(size.width, size.height + up + down), CornerRadius(r))
        drawRoundRect(edge, Offset(w / 2, w / 2 - up), Size(size.width - w, size.height - w + up + down), CornerRadius(r - w / 2), Stroke(w))
    }
}

/** One channel: number, logo, name, what's on now and how far it is. */
@Composable
private fun ClassicChannelLine(number: Int, ch: Channel, epg: Map<String, List<Program>>, now: Long, onLongClick: () -> Unit, onClick: () -> Unit) {
    val current = Epg.current(epg[ch.epgKey], now)
    ClassicLine("channels", ch.id, onLongClick, onClick) {
        Text("$number", style = Tabular.copy(fontSize = 13.sp), color = Faint, modifier = Modifier.width(24.dp))
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp)) { Initials(ch.name, 11.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                QualityMark(ch)
            }
            Text(current?.shownTitle ?: "Nothing in the TV guide", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current != null && current.stop > current.start) {
            ClassicBar(((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f))
        }
    }
}

/** A film or episode to go on with: its picture, name, time left and how far it is. */
@Composable
private fun ClassicContinueLine(ch: Channel, pos: Long, dur: Long, onLongClick: () -> Unit, onClick: () -> Unit) {
    ClassicLine("continue", ch.id, onLongClick, onClick) {
        Box(Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(4.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) { Initials(ch.name, 12.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (dur > 0) {
                val left = ((dur - pos) / 60_000L).coerceAtLeast(1)
                Text("$left min left", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1)
            }
        }
        if (dur > 0) ClassicBar((pos.toFloat() / dur).coerceIn(0f, 1f))
    }
}

/** (11.3) "What can I finish?", the last line of Continue watching ([FinishDialog]). */
@Composable
private fun ClassicFinishLine(onClick: () -> Unit) {
    ClassicLine("continue", "cw:finish", null, onClick) {
        Box(Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(4.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_pl_hop), contentDescription = null, tint = Signal, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("What can I finish?", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("In the time you have", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1)
        }
    }
}

@Composable
private fun ClassicBar(done: Float) {
    Box(Modifier.padding(start = 10.dp).width(80.dp).height(3.dp).thinProgress(done))
}

@Composable
private fun ClassicLine(row: String, id: String, onLongClick: (() -> Unit)?, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    val tap = LocalCardTap.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .comeBackHere(row, id)
            .focusRing(shape)
            .clip(shape)
            .combinedClickable(onClick = { tap?.invoke(row, id); onClick() }, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
