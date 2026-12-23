package app.falak.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import app.falak.player.data.done
import app.falak.player.data.mine
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import java.util.Date
import kotlinx.coroutines.delay

/**
 * (8.75) Home in the Classic look (the owner OK'd the picture): a set-top box's start page, no big pictures. The
 * channel watched last playing small with what's on and Watch / TV guide / All channels, then two lists: your
 * favorite channels with what's on now (the channels watched lately when there are no favorites), and Continue
 * watching. TV: the picture and the lists side by side; phones: one column.
 */
@Composable
internal fun ClassicHome(
    vm: LibraryViewModel,
    state: AppState,
    locked: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    onPlay: (List<Channel>, Channel) -> Unit,
) = ComeBackCards(vm) {
    val p = vm.playlist ?: return@ComeBackCards
    val index = vm.index
    val me = state.mine(p.id)
    val tv = isTv()
    fun ok(ch: Channel) = locked.isEmpty() || ch.group !in locked
    val favIds = state.favorites[me].orEmpty()
    val recentIds = state.recents[me].orEmpty()
    val favLive = remember(favIds, index, locked) { favIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) } }
    val recentLive = remember(recentIds, index, locked) {
        recentIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) }.take(app.falak.player.data.PlayFrom.RECENT_ROW)
    }
    val channels = favLive.ifEmpty { recentLive }
    val channelsTitle = if (favLive.isNotEmpty()) "Favorite channels" else "Recently watched"
    val continueWatching = remember(state.progress, index, me, locked) {
        state.progress.entries.toList().asReversed()
            .filter { it.key.startsWith("$me|") && !it.value.done }
            .mapNotNull { (key, w) ->
                val id = key.substringAfter('|')
                val ch = index.byId[id] ?: if (w.url.isNotBlank()) {
                    Channel(id = id, name = w.title, group = "", url = w.url, logo = w.image, kind = w.kind)
                } else {
                    null
                }
                ch?.takeIf { it.kind != Kind.LIVE && ok(it) }?.let { it to w }
            }
            .take(20)
    }
    val lastLive = remember(state.lastLive[me], index, locked, channels) {
        state.lastLive[me]?.let { index.byId[it] }?.takeIf { it.kind == Kind.LIVE && ok(it) }
            ?: channels.firstOrNull()
            ?: index.live.firstOrNull { ok(it) && !isDividerName(it.name) }
    }
    val openItem: (Channel) -> Unit = { ch ->
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            ch.kind == Kind.MOVIE && index.byId.containsKey(ch.id) -> vm.openDetails(ch)
            else -> onPlay(continueWatching.map { it.first }, ch)
        }
    }
    val playLast: () -> Unit = { lastLive?.let { onPlay(channels.takeIf { l -> l.any { c -> c.id == it.id } } ?: listOf(it), it) } }
    val allChannels: () -> Unit = {
        vm.openListOver(Section.LIVE, ALL_FILTER)
    }

    val head: @Composable (Modifier) -> Unit = { m -> ClassicNowPlaying(vm, lastLive, epg, now, playLast, { vm.screen = Screen.GUIDE }, allChannels, tv, state.settings.livePreview, m) }
    val channelList: @Composable (Modifier) -> Unit = { m ->
        ClassicPanel(tv, channelsTitle, if (channels.isEmpty()) "Press ☆ on a channel to keep it here" else "On now", m) {
            channels.forEachIndexed { i, ch -> ClassicChannelLine(i + 1, ch, epg, now) { onPlay(channels, ch) } }
        }
    }
    val continueList: @Composable (Modifier) -> Unit = { m ->
        ClassicPanel(tv, "Continue watching", if (continueWatching.isEmpty()) "Films and episodes you stop show here" else null, m) {
            continueWatching.forEach { (ch, w) -> ClassicContinueLine(ch, w.pos, w.dur) { openItem(ch) } }
        }
    }

    if (tv) {
        // (8.91) The top block as tall as Cinema's panel and starting where it does, with its buttons on
        // the same line; the page's left edge where theirs is.
        Column(Modifier.fillMaxSize().padding(start = 4.dp, bottom = 16.dp)) {
            head(Modifier.fillMaxWidth().height(HOME_HEAD))
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                channelList(Modifier.weight(1.1f).fillMaxHeight())
                continueList(Modifier.weight(1f).fillMaxHeight())
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BAR_HEIGHT + 24.dp)) {
            item(key = "now") { head(Modifier.fillMaxWidth()) }
            item(key = "channels") { channelList(Modifier.fillMaxWidth().padding(top = 18.dp)) }
            item(key = "continue") { continueList(Modifier.fillMaxWidth().padding(top = 18.dp)) }
        }
    }
}

/** The channel watched last, playing small (TV; phones on Wi-Fi), with what's on and three buttons. */
@Composable
private fun ClassicNowPlaying(
    vm: LibraryViewModel,
    ch: Channel?,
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
    val shape = RoundedCornerShape(6.dp)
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
                color = Color.White,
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
                if (ch == null) "No channel yet" else "${ch.name} · watched last",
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
                    Box(Modifier.padding(top = if (tv) 8.dp else 10.dp).fillMaxWidth().height(4.dp).background(Ink3)) {
                        Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(Signal))
                    }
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
                ClassicButton("Watch", rememberVectorPainter(Icons.Filled.PlayArrow), solid = true, enabled = ch != null, onClick = onWatch)
                ClassicButton(if (tv) "TV guide" else "Guide", painterResource(R.drawable.ic_nav_guide), onClick = onGuide)
                if (tv) ClassicButton("Channels", painterResource(R.drawable.ic_nav_live), onClick = onAll)
            }
        }
    }
    if (tv) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            picture(Modifier.fillMaxHeight().aspectRatio(16f / 9f))
            info(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier.clip(shape).background(Ink2).border(1.dp, Hairline, shape)) {
            picture(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            info(Modifier.fillMaxWidth().padding(14.dp))
        }
    }
}

/** A flat panel with a heading line (Classic's lists). */
@Composable
private fun ClassicPanel(tv: Boolean, title: String, note: String?, modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Column(modifier.clip(shape).background(Ink2).border(1.dp, Hairline, shape)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Paper, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(12.dp).weight(1f))
            if (note != null) Text(note, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        // TV: the panel scrolls within the page; phones: the page itself scrolls.
        Column(if (tv) Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) { content() }
    }
}

/** One channel: number, logo, name, what's on now and how far it is. */
@Composable
private fun ClassicChannelLine(number: Int, ch: Channel, epg: Map<String, List<Program>>, now: Long, onClick: () -> Unit) {
    val current = Epg.current(epg[ch.epgKey], now)
    ClassicLine("channels", ch.id, onClick) {
        Text("$number", style = Tabular.copy(fontSize = 13.sp), color = Faint, modifier = Modifier.width(24.dp))
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(5.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp)) { Initials(ch.name, 11.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(current?.shownTitle ?: "Nothing in the TV guide", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current != null && current.stop > current.start) {
            ClassicBar(((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f))
        }
    }
}

/** A film or episode to go on with: its picture, name, time left and how far it is. */
@Composable
private fun ClassicContinueLine(ch: Channel, pos: Long, dur: Long, onClick: () -> Unit) {
    ClassicLine("continue", ch.id, onClick) {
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

@Composable
private fun ClassicBar(done: Float) {
    Box(Modifier.padding(start = 10.dp).width(80.dp).height(3.dp).background(Ink3)) {
        Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(Signal))
    }
}

@Composable
private fun ClassicLine(row: String, id: String, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .comeBackHere(row, id)
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Classic's button: square-cornered, the accent filled or a thin outline. */
@Composable
internal fun ClassicButton(text: String, icon: Painter?, solid: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    val ink = if (solid) Color.White else Paper
    Row(
        Modifier
            .height(44.dp)
            .focusRing(shape)
            .clip(shape)
            .then(if (solid) Modifier.background(Signal) else Modifier.border(1.dp, Paper.copy(alpha = 0.3f), shape))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = ink, maxLines = 1)
    }
}
