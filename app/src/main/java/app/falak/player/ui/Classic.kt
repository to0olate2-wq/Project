package app.falak.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GroupFolders
import app.falak.player.data.Program
import app.falak.player.data.isDividerName
import kotlinx.coroutines.delay
import java.util.Date

/*
 * The Classic look (8.60; the owner: "replace [Spotlight] to TiviMate style… rename it", saw pictures A–F and said
 * "Okay", named it "Classic"). It works like TiviMate, drawn our own way (our icons, colours and fonts):
 *  - Live TV opens on its groups ([ClassicGroupsPage], 8.61); Up reaches the menu along the top (8.73; it was a
 *    rail at the side, reached by Left, until then).
 *  - TV, a group ([ClassicLive]): the picture of the channel the remote is on at the top left (it plays after the
 *    remote rests), what's on at the top right, then the channels with their programmes over the next two hours.
 *    Left or Back go back to the groups. OK plays full screen.
 *  - Phones: a group is the 8.59 list under the picture; its group button goes back to the groups.
 *  - TV, Films and Series: the categories in a column beside the grid ([ClassicCategories]).
 *  - The player: OK on a live channel opens the channel list, Right the controls (PlayerActivity).
 *  - No Home: the menu is TV, TV guide, Films, Series… (Shell.kt).
 */

private const val CLASSIC_DWELL_MS = 1_200L
private const val WINDOW_MS = 2 * 3_600_000L
private const val HALF_HOUR = 30 * 60_000L

/**
 * Live TV's first page in the Classic look (8.61; the owner picked "groups first, Left = guide"): the groups, and
 * beside them (TV) or above them (phones) the picture of the channel watched last with what's on. OK / a tap on a
 * group opens its channels; Left (TV) opens the full TV guide. From the channels, Left or Back come back here.
 */
@Composable
internal fun ClassicGroupsPage(
    vm: LibraryViewModel,
    /** (8.64) the group opened last, back from it: on top with the remote on it. */
    back: String? = null,
    title: String,
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    locked: Set<String>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
    last: Channel?,
    epg: Map<String, List<Program>>,
    now: Long,
    livePreview: Boolean,
    onPlay: (Channel) -> Unit,
    modifier: Modifier,
    /** (11.3) The app's own lines under Favorites (see [GroupColumn]), and "Find a group" where there are many. */
    own: Map<String, List<Channel>> = emptyMap(),
    onFind: (() -> Unit)? = null,
) {
    val tv = isTv()
    val context = androidx.compose.ui.platform.LocalContext.current
    // 8.63 (the owner: preview "without pressing each time"): on a TV the picture follows the group the remote
    // rests on (its first channel; the one watched last when it is in that group); before that, the channel
    // watched last. Locked groups show nothing of theirs.
    var restingOn by remember { mutableStateOf<String?>("\u0001") }
    val shownCh = remember(last, groups, own, locked, restingOn) {
        fun firstOf(list: List<Channel>?) = list?.firstOrNull { !isDividerName(it.name) }
        val group = restingOn
        when {
            group == "\u0001" || group == null || group == FAV_FILTER -> null
            group in locked -> null
            else -> (groups[group] ?: own[group])?.let { l -> l.firstOrNull { it.id == last?.id } ?: firstOf(l) }
        } ?: last ?: groups.entries.asSequence().filter { it.key !in locked }.flatMap { it.value.asSequence() }
            .firstOrNull { !isDividerName(it.name) }
    }
    // A phone plays it too, but only on Wi-Fi (not on mobile data).
    val playHere = tv || remember { !onMobileData(context) }
    val number = remember(shownCh, groups) { shownCh?.let { c -> (groups[c.group]?.indexOfFirst { it.id == c.id } ?: -1) + 1 } ?: 0 }
    val head: @Composable (Modifier) -> Unit = { m ->
        if (shownCh != null) {
            LivePeekHead(
                vm = vm,
                ch = shownCh,
                number = number.coerceAtLeast(1),
                epg = epg,
                now = now,
                active = playHere,
                livePreview = livePreview,
                // (A phone: its channel is the one watched last, which changes by itself on coming back.)
                waits = !tv,
                onOpen = { onPlay(shownCh) },
                modifier = m,
                compact = true,
            )
        }
    }
    // (8.69) The same lambdas every time: the remote moving along the groups changes [restingOn], and new lambdas
    // here redrew the whole group column at every step.
    val select by androidx.compose.runtime.rememberUpdatedState(onSelect)
    // (Sports today opens a window over this page: there is no list to come back from.)
    val pickGroup = remember(vm) { { g: String? -> if (g != SPORTS_GROUP) vm.classicLiveGroup = g; select(g) } }
    val rest = remember {
        { g: String? ->
            restingOn = g
            vm.classicRest = g ?: "\u0000"
        }
    }
    // (10.9) Back from Settings, the guide…: the group the remote was on (not the one opened last).
    val cameBack = LocalComingBack.current
    val list: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(
                "GROUPS · ${title.uppercase()}",
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.4.sp,
                color = Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 8.dp),
            )
            GroupColumn(
                groups, tree, total, favorites,
                // The group of the channel watched last is marked.
                back ?: last?.group ?: "\u0000", locked,
                pickGroup,
                onOptions, onManage,
                onFind = onFind,
                // TV: the remote starts on the groups (8.61; the TV emulator showed it in the search box, keyboard up).
                takeFocus = tv,
                onRest = if (tv) rest else null,
                listState = vm.listState("groups|LIVE"),
                focusOn = vm.classicRest?.takeIf { cameBack } ?: back ?: last?.group,
                own = own,
                // (8.62, the owner: Left on the groups no longer opens the TV guide; it reaches the menu.)
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
    if (tv) {
        Row(modifier) {
            list(Modifier.width(400.dp).fillMaxHeight().background(Ink2, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 12.dp))
            Spacer(Modifier.width(26.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                head(Modifier.fillMaxWidth())
                Spacer(Modifier.weight(1f))
                Text(
                    "OK opens a group  ·  ▲ Menu",
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = Faint,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
        }
    } else {
        androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
            // (10.7, the owner) A phone on its side: the picture across the width filled the page and the groups were
            // below the screen (nothing scrolled). There the picture is on the left, no taller than its room, and the
            // groups scroll on the right.
            val room = maxHeight
            val wide = maxWidth
            if (wide > room) {
                Row(Modifier.fillMaxSize()) {
                    head(Modifier.width(minOf(wide * 0.46f, (room - HEAD_WORDS).coerceAtLeast(80.dp) * 16f / 9f)))
                    Spacer(Modifier.width(18.dp))
                    list(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    head(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    list(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** What's on under the small picture (its channel, the programme, its times), a phone on its side. */
private val HEAD_WORDS = 104.dp

/**
 * TV, Films and Series in the Grid look (8.60's Classic, back in 9.8): the categories (all, favorites, the provider's
 * groups) in a column beside [content] (the grid with its heading). OK on one shows it.
 */
@Composable
internal fun ClassicCategories(
    label: String,
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier,
    /** (9.8, the Grid look) Left on the categories (the menu). */
    onLeft: (() -> Unit)? = null,
    /** (10.9) The categories' place. */
    groupsAt: LazyListState,
    content: @Composable (Modifier) -> Unit,
) {
    Row(modifier) {
        Column(
            Modifier.width(240.dp).fillMaxHeight().background(Ink2, RoundedCornerShape(12.dp))
                .then(
                    if (onLeft == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onLeft(); true } else false
                    },
                )
                .padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            Text(
                "${label.uppercase()} · ${countLabel(total)}",
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.4.sp,
                color = Faint,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp, bottom = 8.dp),
            )
            GroupColumn(
                groups, tree, total, favorites, selected, locked, onSelect, onOptions, onManage,
                onFind = null,
                listState = groupsAt,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                allLabel = "All ${label.lowercase()}",
            )
        }
        Spacer(Modifier.width(22.dp))
        content(Modifier.weight(1f).fillMaxHeight())
    }
}

/**
 * TV, Live TV in the Classic look: the picture and what's on above, the channels and their programmes over the next
 * two hours below. The row the remote is on is shown above; OK plays it full screen; Left opens the groups.
 */
@Composable
internal fun ClassicLive(
    vm: LibraryViewModel,
    list: List<Channel>,
    groupTitle: String,
    favIds: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyListState,
    livePreview: Boolean,
    focusId: String?,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onGroups: () -> Unit,
    modifier: Modifier,
    /** (9.8) The Grid look: what's on at the left and the picture at the right, the programme under the remote lit. */
    grid: Boolean = false,
    /** (11.3) How many here didn't work lately (left out, or shown: [deadShown]), and showing or hiding them. */
    dead: Int = 0,
    deadShown: Boolean = false,
    onDead: () -> Unit = {},
) {
    var focusedId by remember { mutableStateOf<String?>(null) }
    var here by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    // (8.61, smoother: the rows get the same lambdas each time, so moving the remote redraws only the two rows
    // whose look changes, not every row on screen.)
    val open by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val longPress by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    val groupsKey by androidx.compose.runtime.rememberUpdatedState(onGroups)
    val toGroups = remember { { groupsKey() } }
    LaunchedEffect(focusedId) { opened = false }
    val wanted = focusedId ?: classicFocusedForTest ?: focusId
    val at = remember(list, wanted) {
        val i = list.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
        (i until list.size).firstOrNull { !isDividerName(list[it].name) } ?: i
    }
    val ch = list.getOrNull(at)
    val startId = remember(list) { list.firstOrNull { !isDividerName(it.name) }?.id }
    // (Only until the remote is on a row once: afterwards nothing pulls it back to the first channel.)
    var started by remember(list) { mutableStateOf(false) }
    // The two hours shown: from the half hour that has begun.
    val windowStart = remember(now / HALF_HOUR) { now / HALF_HOUR * HALF_HOUR }
    val timeFormat = rememberTimeFormat()
    Column(modifier.onFocusChanged { here = it.hasFocus }) {
        ClassicHead(vm, ch, at + 1, groupTitle, epg, now, active = here && !opened, livePreview = livePreview, grid = grid) {
            ch?.let { c -> opened = true; onOpen(c) }
        }
        Spacer(Modifier.height(14.dp))
        // The times along the top of the programmes.
        Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$groupTitle · ${countLabel(list.size)}",
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(CHANNEL_CELL).padding(start = 8.dp, end = 8.dp),
            )
            // (11.3) Each time stands over its half hour: the hint on the right took its width from this row alone, so the
            // times came up to 90 dp before their programmes. It is written over the end of the last half hour now.
            Box(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(4) { i ->
                        Text(
                            timeFormat.format(Date(windowStart + i * HALF_HOUR)),
                            style = Tabular.copy(fontSize = 13.sp),
                            color = Faint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text("◀ Groups", fontFamily = Sans, fontSize = 12.sp, color = Faint, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        // (11.3) The channels left out since they didn't work: said, and one press away, as in Cinema.
        if (dead > 0) DeadLine(dead, deadShown, takeFocus = list.isEmpty(), onLeft = toGroups, onClick = onDead)
        if (list.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No channels here", color = Muted)
            }
            return@Column
        }
        val loop = rememberFocusLoop()
        val seen = LocalCardSeen.current
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val gridWidth = maxWidth - CHANNEL_CELL
            LazyColumn(
                Modifier.fillMaxSize().focusLoop(loop, state, list.size),
                state = state,
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                    val onFocus = remember(c.id, seen) {
                        {
                            focusedId = c.id
                            started = true
                            seen?.invoke(null, c.id)
                            Unit
                        }
                    }
                    val onClick = remember(c) {
                        {
                            opened = true
                            open(c)
                        }
                    }
                    val onLong = remember(c) { { longPress(c) } }
                    ClassicGuideRow(
                        number = i + 1,
                        ch = c,
                        programs = epg[c.epgKey],
                        isFav = c.id in favIds,
                        now = now,
                        windowStart = windowStart,
                        gridWidth = gridWidth,
                        shown = c.id == ch?.id,
                        // 8.63 (the owner: opening a group left the remote on the menu): the first channel
                        // (or the one coming back from the player) takes it.
                        focusMe = c.id == focusId || (!started && focusId == null && c.id == startId),
                        onFocus = onFocus,
                        onClick = onClick,
                        onLongClick = onLong,
                        onLeft = toGroups,
                        modifier = Modifier.loopItem(loop, i),
                        grid = grid,
                    )
                }
            }
        }
    }
}

/** "3 that didn't work are hidden · Show", over the channels; Left goes to the groups from here too. */
@Composable
internal fun DeadLine(count: Int, shown: Boolean, takeFocus: Boolean, onLeft: () -> Unit, onClick: () -> Unit) {
    val focus = remember { FocusRequester() }
    // (Nothing else to stand on where every channel of the group is left out.)
    LaunchedEffect(takeFocus) {
        if (takeFocus) {
            delay(120)
            if (!NavKeys.upDown() && !NavKeys.restOpened()) runCatching { focus.requestFocus() }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Text(
        deadWords(count, shown),
        fontFamily = Sans,
        fontSize = 13.sp,
        color = Muted,
        maxLines = 1,
        modifier = Modifier
            .padding(bottom = 4.dp)
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onLeft(); true } else false
            }
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}

internal val CHANNEL_CELL = 250.dp

@Composable
private fun ClassicHead(
    vm: LibraryViewModel,
    ch: Channel?,
    number: Int,
    groupTitle: String,
    epg: Map<String, List<Program>>,
    now: Long,
    active: Boolean,
    livePreview: Boolean,
    grid: Boolean = false,
    onOpen: () -> Unit,
) {
    var playing by rememberSmallPicture(ch, active && livePreview, CLASSIC_DWELL_MS)
    val timeFormat = rememberTimeFormat()
    val picture: @Composable () -> Unit = {
        // (11.1) As tall as the row at the ordinary text size; with larger text only the words get more room.
        Box(Modifier.height(if (grid) 232.dp else CLASSIC_HEAD).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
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
                Box(Modifier.fillMaxSize().background(Ink3), contentAlignment = Alignment.Center) {
                    LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.36f).fillMaxHeight(0.42f)) {
                        Initials(ch.name, 30.sp)
                    }
                }
            }
            // (Classic's is small, with the same words beside it.)
            if (ch != null && grid) {
                Text(
                    "$number · ${ch.nameAndQuality}",
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = OnBlack,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().height((if (grid) 240.dp else CLASSIC_HEAD).withText())) {
        if (!grid) {
            picture()
            Spacer(Modifier.width(26.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 2.dp)) {
            if (ch == null) return@Column
            val programs = epg[ch.epgKey]
            val current = Epg.current(programs, now)
            val next = Epg.next(programs, now)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 40.dp, height = 30.dp).clip(RoundedCornerShape(8.dp)).background(Ink3), contentAlignment = Alignment.Center) {
                    LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp)) {
                        Initials(ch.name, 10.sp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    listOf("$number", ch.nameAndQuality, groupTitle).joinToString(" · "),
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                // (The clock is in the top bar beside the search box; the Grid look has none: here.)
                if (grid) Clock()
            }
            Spacer(Modifier.height(if (grid) 10.dp else 4.dp))
            Text(
                current?.shownTitle ?: ch.name,
                fontFamily = Serif,
                fontWeight = FontWeight.Bold,
                fontSize = if (grid) 28.sp else 23.sp,
                lineHeight = if (grid) 33.sp else 28.sp,
                color = Paper,
                maxLines = if (grid) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (current != null) {
                Spacer(Modifier.height(if (grid) 8.dp else 3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${timeFormat.format(Date(current.start))} – ${timeFormat.format(Date(current.stop))}",
                        style = Tabular.copy(fontSize = 14.sp),
                        color = Muted,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("● ${minutesLeft(current, now)}", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Signal, maxLines = 1)
                }
                if (current.stop > current.start) {
                    val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 8.dp).widthIn(max = 340.dp).fillMaxWidth().height(4.dp).thinProgress(done, Signal))
                }
                // (11.4) Classic: the programme's story is in the guide (OK on it); the rows get its room here.
                current.desc?.takeIf { grid && it.isNotBlank() }?.let { desc ->
                    Spacer(Modifier.height(10.dp))
                    Text(desc, fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text("Nothing in the TV guide", fontFamily = Sans, fontSize = 14.sp, color = Muted)
            }
            if (next != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Next · ${timeFormat.format(Date(next.start))} ${next.title}",
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (grid) {
            Spacer(Modifier.width(26.dp))
            picture()
        }
    }
}

/** (11.4, the owner's pick) Classic's picture and what's on: 138 dp, so that five channels are in view under it (three with 232). */
private val CLASSIC_HEAD = 138.dp

/** One channel and its programmes over the window; the one the remote is on (or shown above) is lit glass. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ClassicGuideRow(
    number: Int,
    ch: Channel,
    programs: List<Program>?,
    isFav: Boolean,
    now: Long,
    windowStart: Long,
    gridWidth: androidx.compose.ui.unit.Dp,
    shown: Boolean,
    focusMe: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier,
    grid: Boolean = false,
    /** (12.1) Glass: what starts later says when, in front of its name. */
    times: java.text.DateFormat? = null,
) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focusMe) {
        if (focusMe) {
            delay(120)
            // (8.64: not while the remote is going along the side menu.)
            if (!NavKeys.upDown() && !NavKeys.restOpened()) runCatching { focus.requestFocus() }
        }
    }
    val lit = focused || (classicFocusedForTest != null && ch.id == classicFocusedForTest)
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(vertical = 3.dp)
            .focusRequester(focus)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                    onLeft()
                    true
                } else {
                    false
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isDividerName(ch.name)) {
            Text(
                ch.name.trim { !it.isLetterOrDigit() }.ifBlank { ch.name },
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                color = if (lit) Paper else Faint,
                maxLines = 1,
                modifier = Modifier.padding(start = 48.dp),
            )
            return@Row
        }
        // (11.3) No programme on now to light up: the outline is on the channel (only a faint tint said where the remote was).
        val alone = lit && Epg.current(programs, now) == null
        Row(
            Modifier
                .width(CHANNEL_CELL - 8.dp)
                .fillMaxHeight()
                .clip(shape)
                .background(if (lit) tint(0.08f) else Color.Transparent)
                .then(if (alone) Modifier.border(1.5.dp, tint(0.75f), shape) else Modifier)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$number", style = Tabular.copy(fontSize = 13.sp), color = Faint, maxLines = 1, modifier = Modifier.width(38.dp))
            Box(Modifier.size(width = 40.dp, height = 30.dp).clip(RoundedCornerShape(8.dp)).background(Ink3), contentAlignment = Alignment.Center) {
                LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp)) {
                    Initials(ch.name, 10.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ch.name,
                    fontFamily = Sans,
                    fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Paper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                QualityMark(ch)
            }
            if (isFav) Text("★", fontSize = 12.sp, color = Amber, modifier = Modifier.padding(start = 4.dp))
        }
        Spacer(Modifier.width(8.dp))
        // The programmes, placed by their times over the window, over the line of "now".
        val nowAt = (gridWidth - 8.dp) * ((now - windowStart).toFloat() / WINDOW_MS)
        val nowColor = Signal
        Box(Modifier.width(gridWidth - 8.dp).fillMaxHeight().nowLine(nowAt, Signal, 6.dp)) {
            val end = windowStart + WINDOW_MS
            val paper = Paper
            val ink = Ink
            val dark = LocalPalette.current.dark
            val shownProgs = remember(Same(programs), windowStart) { app.falak.player.data.ShortShows.cells(programs.orEmpty().filter { it.stop > windowStart && it.start < end }) }
            val density = LocalDensity.current
            if (shownProgs.isEmpty()) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(tint(0.04f)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Text("No programme information", fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1)
                }
            }
            // (12.0) Short programmes one after another share a box, named after the one on now (ShortShows).
            shownProgs.forEach { cell ->
                val prog = cell.named(now)
                val from = ((cell.start.coerceAtLeast(windowStart) - windowStart).toFloat() / WINDOW_MS)
                val to = ((cell.stop.coerceAtMost(end) - windowStart).toFloat() / WINDOW_MS)
                val x = (gridWidth - 8.dp) * from
                val w = ((gridWidth - 8.dp) * (to - from) - 4.dp).coerceAtLeast(2.dp)
                val onNow = cell.start <= now && cell.stop > now
                val cellShape = RoundedCornerShape(8.dp)
                Box(
                    Modifier
                        .offset(x = x)
                        .width(w)
                        .fillMaxHeight()
                        .clip(cellShape)
                        .background(
                            when {
                                // (9.8) Grid: the programme under the remote is a light box with dark letters.
                                grid && onNow && lit -> paper
                                onNow && (lit || shown) -> tint(if (dark) GLASS_LIT_FILL else GLASS_FILL + 0.06f)
                                onNow -> tint(0.09f)
                                else -> tint(0.04f)
                            },
                        )
                        // (Grid's light box hides what is behind it: the line again, on the box.)
                        .then(if (grid && onNow && lit) Modifier.nowLine(nowAt - x, nowColor, 0.dp) else Modifier)
                        .then(if (onNow && lit) Modifier.border(1.5.dp, tint(0.75f), cellShape) else Modifier)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (with(density) { w.toPx() } > 24f) {
                        val at = times?.takeIf { cell.start > now }?.format(Date(cell.start))?.let { "$it  " }.orEmpty()
                        Text(
                            at + if (cell.several) "${prog.title}  ·  ${cell.programs.size} short shows" else prog.title,
                            fontFamily = Sans,
                            fontWeight = if (onNow && lit) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 14.sp,
                            color = if (grid && onNow && lit) ink else if (onNow) Paper else Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Screen tests: the Classic guide row drawn as under the remote (rows can't take the focus in touch mode). */
internal var classicFocusedForTest by mutableStateOf<String?>(null)
