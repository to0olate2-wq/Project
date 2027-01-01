@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.falak.player.ui

import androidx.compose.material.icons.outlined.Notifications
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.layout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import app.falak.player.data.AppState
import app.falak.player.data.Catchup
import app.falak.player.data.Channel
import app.falak.player.data.GuideCell
import app.falak.player.data.ShortShows
import app.falak.player.data.GroupFolders
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.mine
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.Date

private val MinuteWidth = 4.dp
private val RowHeight = 62.dp
private val ChannelColumn = 150.dp

/**
 * (9.5) Phones upright: the channels took 150 dp of a 411 dp screen, so programmes were cut ("Th", "Na"). There the
 * column is narrower (a smaller logo, the name on two lines), the rows lower, and each programme says its times.
 */
// (12.0: 104 dp broke "Entertainment" in two.)
private val PhoneChannelColumn = 114.dp
private val PhoneRowHeight = 56.dp
private const val HALF_HOUR = 30 * 60_000L

/** Timeline guide: channels down the side, programmes across, all rows scroll together. */
@Composable
fun GuideScreen(vm: LibraryViewModel, state: AppState, onPlay: (List<Channel>, Channel) -> Unit) {
    vm.playlist ?: return
    // (10.9) The guide has a group of its own: the live group the lists were on when it opened, else the one it was
    // on last (a films group open on the lists left it empty).
    remember {
        val g = vm.group?.takeIf { !isOwnGroup(it) && it in vm.index.groupsOf(Kind.LIVE) }
        if (g != null && g != vm.guideFrom) vm.guideGroup = g
        vm.guideFrom = g
        g
    }
    val phoneGuide = isPhone()
    val tv = isTv()
    val channelColumn = if (phoneGuide) PhoneChannelColumn else ChannelColumn
    val epg by vm.epg.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    // (12.2) Kept while another page is over the guide (a film from it, Settings).
    var day by rememberSaveable { mutableIntStateOf(0) }
    // (11.3) Counts the returns to the guide that found "now" gone from view: the hours shown start afresh then.
    var hoursAnew by remember { mutableIntStateOf(0) }
    val windowStart = remember(day, hoursAnew) {
        if (day == 0) {
            System.currentTimeMillis() / HALF_HOUR * HALF_HOUR - 2 * HALF_HOUR
        } else {
            val cal = java.util.Calendar.getInstance()
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            cal.add(java.util.Calendar.DAY_OF_YEAR, day)
            cal.timeInMillis
        }
    }
    val windowEnd = windowStart + if (day == 0) 28 * HALF_HOUR else 48 * HALF_HOUR
    val totalWidth = xOf(windowEnd, windowStart)
    val locked = rememberLockedGroups(vm, state)
    val hidden = remember(state.settings.hiddenGroups, state.settings.kidsMode, state.settings.kidsGroups, vm.kidsActive, vm.playlist?.id, vm.index) {
        vm.playlist?.let { state.settings.hiddenGroups[it.id] }.orEmpty().toHashSet().apply { addAll(vm.kidsHidden(state.settings, vm.index)) }
    }
    val group = vm.guideGroup?.takeIf { it in vm.index.groupsOf(Kind.LIVE) }
    val all = vm.channels
    // Only channels that actually have programmes (empty rows were just noise); worked out off
    // the main thread so the guide opens at once even with thousands of channels.
    val guidedOrNull by produceState<List<Channel>?>(null, all, locked, hidden, Same(epg)) {
        value = try {
            withContext(Dispatchers.Default) {
                val hiddenSet = hidden.toHashSet()
                all.filter { it.kind == Kind.LIVE && it.group !in locked && it.group !in hiddenSet && !epg[it.epgKey].isNullOrEmpty() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val guided = guidedOrNull.orEmpty()
    // (12.0, the owner: with a channel open in the guide there was no way to another group.) The groups are one button that
    // is always there, over the picture too, and opens the same list to choose from as Live TV's.
    val guideGroups = remember(guided) { guided.groupBy { it.group } }
    val tree = remember(guideGroups, state.settings.groupFolders) {
        val names = guideGroups.keys.toList()
        if (state.settings.groupFolders) GroupFolders.build(names) else GroupFolders.flat(names)
    }
    val recentIds = vm.playlist?.let { state.recents[state.mine(it.id)] }.orEmpty()
    val lately = remember(recentIds, vm.index, guideGroups) {
        recentIds.asSequence().mapNotNull { vm.index.byId[it] }.filter { it.kind == Kind.LIVE && it.group in guideGroups }.map { it.group }.distinct().take(4).toList()
    }
    var choosing by remember { mutableStateOf(false) }
    // Counts the groups picked here: a TV's remote goes to the first channel of the one picked.
    var picked by remember { mutableIntStateOf(0) }
    val channels = remember(guided, group) { if (group == null) guided else guideGroups[group].orEmpty() }
    val hScroll = rememberScrollState()
    val density = LocalDensity.current
    // (8.82) The part of the day the rows draw programmes for: what is in view and a screen's width on each side,
    // moved in steps of half a screen (so scrolling changes it now and then, not at every frame). The rows made a
    // box for every programme of the 14 hours shown (on the owner's box 40% of the guide's frames came late).
    val screenPx = with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    val shownPx by remember(screenPx) {
        derivedStateOf {
            val step = (screenPx / 2).coerceAtLeast(1)
            val at = hScroll.value / step * step
            (at - screenPx)..(at + step + 2 * screenPx)
        }
    }
    LaunchedEffect(day, hoursAnew) {
        val target = if (day == 0) with(density) { xOf(System.currentTimeMillis() - HALF_HOUR, windowStart).roundToPx() } else 0
        hScroll.scrollTo(target.coerceAtLeast(0))
    }
    // (11.3) Back from a match of two hours the guide still stood at the time it was left. Hours scrolled to on
    // purpose stay ("now" wasn't in view as it was left), unless today's hours are over.
    val startNow by rememberUpdatedState(windowStart)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        fun nowInView(): Boolean = with(density) {
            val at = xOf(System.currentTimeMillis(), startNow).roundToPx()
            val room = (MinuteWidth * (28 * 30)).roundToPx() - hScroll.maxValue
            at >= hScroll.value && at <= hScroll.value + room
        }
        var wasInView = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasInView = day == 0 && nowInView()
                Lifecycle.Event.ON_START -> if (day == 0) {
                    val over = System.currentTimeMillis() >= startNow + 28 * HALF_HOUR
                    if (over || (wasInView && !nowInView())) hoursAnew++
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val replayDays = remember(channels) { channels.maxOfOrNull { it.catchupDays }?.coerceAtMost(3) ?: 0 }
    val timeFormat = rememberTimeFormat()
    // (9.5) A phone's programme boxes: "8:30–9:00", no AM/PM (a half-hour box has room for that much).
    val guideContext = LocalContext.current
    val shortTimes = remember(guideContext) {
        java.text.SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(guideContext)) "HH:mm" else "h:mm", app.falak.player.data.AppDates.locale)
    }
    var details by remember { mutableStateOf<Pair<Channel, Program>?>(null) }
    // (12.0) A box of several short programmes that was pressed: their list.
    var several by remember { mutableStateOf<Pair<Channel, GuideCell>?>(null) }
    // The channel playing small above the guide (picking it again opens it full screen) and the
    // programme search (null = closed). Kept in the view model so tests can set them up.
    val preview = vm.guidePreview
    val searching = vm.guideSearch != null
    val query = vm.guideSearch.orEmpty()
    DisposableEffect(Unit) { onDispose { vm.guidePreview = null } }
    val full: (List<Channel>, Channel) -> Unit = { list, ch ->
        vm.guidePreview = null
        onPlay(list, ch)
    }
    val pick: (List<Channel>, Channel) -> Unit = { list, ch ->
        if (vm.guidePreview?.id == ch.id) full(list, ch) else vm.guidePreview = ch
    }
    // Programmes with a reminder, by channel (a bell on them in the guide).
    val openId = vm.playlist?.id
    val remindedAt = remember(state.reminders, openId) {
        state.reminders.filter { it.playlistId == openId }.groupBy({ it.channelId }, { it.start }).mapValues { it.value.toHashSet() }
    }
    val hits by produceState<List<Pair<Channel, Program>>?>(null, query, guided, Same(epg)) {
        val q = query.trim()
        if (q.length < 2) {
            value = null
            return@produceState
        }
        delay(250) // typing
        value = withContext(Dispatchers.Default) { searchGuide(guided, epg, q, System.currentTimeMillis()) }
    }

    val back: () -> Unit = {
        vm.guidePreview = null
        vm.guideSearch = null
        vm.closePage()
    }
    // Back stops the preview first, then closes the search, then leaves the guide.
    BackHandler {
        when {
            vm.guidePreview != null -> vm.guidePreview = null
            vm.guideSearch != null -> vm.guideSearch = null
            else -> back()
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = pageMargin())) {
        PageHeader("TV Guide", onBack = back, search = false) {
            IconButton(onClick = { vm.guideSearch = if (searching) null else "" }) {
                Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, contentDescription = "Search programmes", tint = Paper)
            }
            IconButton(onClick = { vm.loadGuide(force = true) }, enabled = !vm.guideLoading) {
                Icon(Icons.Filled.Refresh, contentDescription = "Reload guide", tint = Paper)
            }
        }
        if (vm.guideLoading) BusyLine(Modifier.fillMaxWidth())
        if (vm.guideStatus.isNotEmpty()) {
            // (8.99) "Add one in Settings → Playlists & channels": a button that opens it.
            HintText(
                vm.guideStatus,
                onOpen = { vm.openSettingsAt(it) },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        preview?.let { ch ->
            GuidePreviewPane(
                ch = ch,
                userAgent = ch.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() },
                programs = epg[ch.epgKey],
                now = now,
                onOpen = { full(if (ch in channels) channels else guided, ch) },
            )
        }
        if (searching) {
            GuideSearch(
                query = query,
                onQuery = { vm.guideSearch = it },
                hits = hits,
                now = now,
                timeFormat = timeFormat,
                onHit = { ch, prog ->
                    val live = now >= prog.start && now < prog.stop
                    if (live) pick(guided, ch) else details = ch to prog
                },
                onHitLong = { ch, prog -> details = ch to prog },
                alertOn = vm.hasAlertWord(query) && state.alertWords.isNotEmpty(),
                onAlert = { vm.toggleAlertWord(query) },
            )
        } else {
            // (10.5, the owner: crowded) one row: the group the guide shows, then the days, a thin line between.
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (guideGroups.size > 1 || group != null) {
                    GroupPill(if (group == null) "All channels" else tree.title(group), channels.size, if (phoneGuide) 200.dp else 340.dp) { choosing = true }
                    Box(Modifier.padding(horizontal = 12.dp).width(1.dp).height(22.dp).background(Hairline))
                }
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(((-replayDays)..1).toList(), key = { "d:$it" }) { d ->
                        TagChip(
                            when (d) {
                                0 -> "Today"
                                -1 -> "Yesterday"
                                1 -> "Tomorrow"
                                else -> java.text.SimpleDateFormat("EEE d", app.falak.player.data.AppDates.locale)
                                    .format(Date(System.currentTimeMillis() + d * 86_400_000L))
                            },
                            d == day,
                        ) { day = d }
                    }
                }
            }

            // Time ruler
            Row(Modifier.fillMaxWidth().height(26.dp)) {
                Spacer(Modifier.width(channelColumn + 4.dp))
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                    Box(Modifier.width(totalWidth).fillMaxHeight()) {
                        var t = windowStart
                        while (t < windowEnd) {
                            val labelX = xOf(t, windowStart)
                            Text(
                                timeFormat.format(Date(t)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                // A label already scrolling out of view is hidden rather than cut in half.
                                modifier = Modifier
                                    .offset(x = labelX)
                                    .padding(start = 4.dp)
                                    .layout { measurable, constraints ->
                                        val placeable = measurable.measure(constraints)
                                        val cut = hScroll.value > labelX.roundToPx()
                                        layout(placeable.width, placeable.height) { if (!cut) placeable.place(0, 0) }
                                    },
                            )
                            t += HALF_HOUR
                        }
                    }
                }
            }

            if (channels.isEmpty()) {
                Centered {
                    when {
                        guidedOrNull == null || vm.guideLoading || (epg.isEmpty() && vm.guideStatus.isEmpty()) -> {
                            CircularProgressIndicator(color = Signal, strokeWidth = 2.dp)
                            Spacer(Modifier.height(12.dp))
                            Text("Loading the TV guide…", color = Muted)
                        }
                        guided.isNotEmpty() -> {
                            Text("No guide information for ${group.orEmpty()}.", color = Muted)
                            Spacer(Modifier.height(12.dp))
                            PaperButton("Show all channels with a guide") { vm.guideGroup = null }
                        }
                        else -> HintText(
                            "No guide information yet. Add guide sources in Settings → Playlists & channels.",
                            // (The line above may have its button already.)
                            onOpen = if (SettingsLinks.find(vm.guideStatus).isEmpty()) ({ t -> vm.openSettingsAt(t) }) else null,
                            color = Muted,
                            fontSize = 16.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            } else {
                // The remote goes round: down on the last channel comes back to the first.
                val loop = rememberFocusLoop()
                // (10.9) Opened again, or back from a channel: the same channel, on now.
                val rows = vm.listState("guide|$group|")
                // TV: the remote on it too, as long as it hasn't been moved.
                val seen = LocalCardSeen.current
                val came = LocalReturnFocus.current
                var goTo by remember { mutableStateOf(came ?: if (tv) vm.cardAt(GUIDE_PLACE) else null) }
                LaunchedEffect(hoursAnew) {
                    // (Other hours are drawn: the programme the remote was on may be gone from them.)
                    if (hoursAnew > 0 && tv) goTo = vm.cardAt(GUIDE_PLACE)
                    delay(2_500)
                    goTo = null
                }
                // TV: the small picture closed: the channel it was playing.
                LaunchedEffect(vm.returnFocus) {
                    val r = vm.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 } ?: return@LaunchedEffect
                    val at = channels.indexOfFirst { it.id == r.id }
                    if (at >= 0 && rows.layoutInfo.visibleItemsInfo.none { it.index == at }) rows.scrollToItem((at - 2).coerceAtLeast(0))
                    goTo = ReturnFocus(null, r.id)
                    delay(2_500)
                    goTo = null
                    vm.returnFocus = null
                }
                // TV: a group picked here: its first channel.
                LaunchedEffect(picked) {
                    if (picked == 0 || !tv) return@LaunchedEffect
                    rows.scrollToItem(0)
                    goTo = channels.firstOrNull()?.let { ReturnFocus(null, it.id) }
                    delay(2_500)
                    goTo = null
                }
                CompositionLocalProvider(LocalReturnFocus provides goTo) {
                LazyColumn(Modifier.fillMaxSize().focusLoop(loop, rows, channels.size), state = rows, contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(channels, key = { _, ch -> ch.id }) { i, ch ->
                        Box(Modifier.loopItem(loop, i)) {
                            GuideRow(
                                ch = ch,
                                programs = epg[ch.epgKey],
                                windowStart = windowStart,
                                windowEnd = windowEnd,
                                totalWidth = totalWidth,
                                now = now,
                                hScroll = hScroll,
                                shownPx = shownPx,
                                previewing = preview?.id == ch.id,
                                onChannel = { pick(channels, ch) },
                                onChannelLong = { vm.listSheetFor = ch },
                                onLeft = if (tv && (guideGroups.size > 1 || group != null)) ({ choosing = true }) else null,
                                onProgram = { prog ->
                                    // On now: preview first, full screen on the second press.
                                    val live = now >= prog.start && now < prog.stop
                                    if (live) pick(channels, ch) else details = ch to prog
                                },
                                onProgramLong = { prog -> details = ch to prog },
                                onSeveral = { cell -> several = ch to cell },
                                reminded = remindedAt[ch.id].orEmpty(),
                                compactTimes = if (phoneGuide) shortTimes else null,
                                cellTimes = shortTimes,
                                onRemote = if (tv) ({ vm.noteCard(GUIDE_PLACE, null, ch.id); seen?.invoke(null, ch.id) }) else null,
                            )
                        }
                    }
                }
                }
            }
        }
    }

    several?.let { (ch, cell) ->
        ShortShowsList(ch, cell, now, timeFormat, remindedAt[ch.id].orEmpty(), onClose = { several = null }) { prog ->
            several = null
            // (As its own box: on now, the channel; else what can be done with it: a reminder, a recording, a replay.)
            if (now >= prog.start && now < prog.stop) pick(channels, ch) else details = ch to prog
        }
    }
    if (choosing) {
        GroupFinderDialog(
            guideGroups, tree, guided.size, 0, group, emptySet(), lately,
            onPick = { g ->
                choosing = false
                vm.guideGroup = g
                vm.listToTop("guide|$g|")
                picked++
            },
            onOptions = {},
            onManage = {
                choosing = false
                vm.guidePreview = null
                vm.screen = Screen.GROUPS
            },
            onDismiss = { choosing = false },
        )
    }

    details?.let { (ch, prog) ->
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(prog.title.ifBlank { ch.name }) },
            text = {
                Column {
                    Text(
                        "${ch.name} · ${timeFormat.format(Date(prog.start))}–${timeFormat.format(Date(prog.stop))}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (prog.desc.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(prog.desc, maxLines = 12, overflow = TextOverflow.Ellipsis)
                    }
                    // Record it (or every episode), or save a past one's replay.
                    GuideRecordActions(vm, ch, prog, now, replayUrl = { vm.replay(ch, prog, System.currentTimeMillis())?.url }) { details = null }
                }
            },
            confirmButton = {
                Row {
                    // Coming up: a reminder 2 minutes before it starts.
                    if (prog.start > now) {
                        val on = state.reminders.any { it.isFor(openId, ch.id, prog.start) }
                        TextButton(onClick = { vm.toggleReminder(ch, prog) }) {
                            Icon(Icons.Outlined.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (on) "Reminder set · cancel" else "Remind me")
                        }
                    }
                    if (Catchup.canReplay(ch, prog, now)) {
                        val live = now >= prog.start && now < prog.stop
                        TextButton(onClick = {
                            details = null
                            // (11.3: the small picture lets go of its connection first.)
                            vm.guidePreview = null
                            val item = vm.replay(ch, prog, now)
                            if (item != null) onPlay(listOf(item), item)
                        }) { Text(if (live) "Watch from start" else "Watch replay") }
                    }
                    TextButton(onClick = { details = null; full(if (ch in channels) channels else guided, ch) }) { Text("Watch live") }
                }
            },
            dismissButton = { TextButton(onClick = { details = null }) { Text("Close") } },
        )
    }
}

/** The group a page shows, with how many channels it has: opens the list to choose another. [most]: its width at most. */
@Composable
internal fun GroupPill(name: String, count: Int, most: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .widthIn(max = most)
            .focusRing(shape)
            .glass(shape)
            .clickable(onClick = onClick)
            .tall()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = Paper, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text("  ${countLabel(count)}  ▾", color = Muted, fontFamily = Sans, fontSize = 13.sp, maxLines = 1, softWrap = false)
    }
}

/** The channel the remote was on in the guide (see `vm.cardAt`). */
internal const val GUIDE_PLACE = "guide"

private fun xOf(time: Long, windowStart: Long): Dp = MinuteWidth * ((time - windowStart) / 60_000L).toInt()

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun GuideRow(
    ch: Channel,
    programs: List<Program>?,
    windowStart: Long,
    windowEnd: Long,
    totalWidth: Dp,
    now: Long,
    hScroll: ScrollState,
    /** Where programmes are made, in the row's pixels (see `shownPx` above). */
    shownPx: IntRange,
    previewing: Boolean,
    onChannel: () -> Unit,
    onChannelLong: () -> Unit,
    onProgram: (Program) -> Unit,
    onProgramLong: (Program) -> Unit,
    /** (12.0) A box of several short programmes: their list. */
    onSeveral: (GuideCell) -> Unit,
    /** Start times of this channel's programmes with a reminder. */
    reminded: Set<Long> = emptySet(),
    /** (9.5) A phone: the narrow layout, each programme with its times in this format. */
    compactTimes: java.text.DateFormat? = null,
    /** The times in a box of several (a TV's boxes have none otherwise: the hours are along the top). */
    cellTimes: java.text.DateFormat,
    /** (10.9) TV: the remote is on this row. */
    onRemote: (() -> Unit)? = null,
    /** (12.0) TV: Left on the channel's name, the first thing in the row (the groups, as in Live TV). */
    onLeft: (() -> Unit)? = null,
) {
    val compact = compactTimes != null
    val colors = MaterialTheme.colorScheme
    val cellShape = RoundedCornerShape(8.dp)
    // The programme on now takes the remote when the guide is come back to; with none, the channel.
    val onNow = programs?.any { now >= it.start && now < it.stop && it.stop > windowStart && it.start < windowEnd } == true
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onRemote != null) Modifier.onFocusChanged { if (it.hasFocus) onRemote() } else Modifier)
            .height((if (compact) PhoneRowHeight else RowHeight).withText(1.6f))
            .padding(vertical = 2.dp),
    ) {
        Row(
            Modifier
                .width(if (compact) PhoneChannelColumn else ChannelColumn)
                .fillMaxHeight()
                .then(if (onRemote != null && !onNow) Modifier.comeBackHere(null, ch.id) else Modifier)
                .then(
                    if (onLeft == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onLeft(); true } else false
                    },
                )
                .focusRing(cellShape)
                .panel(cellShape, raised = true)
                .then(if (previewing) Modifier.border(1.5.dp, Paper, cellShape) else Modifier)
                .combinedClickable(onClick = onChannel, onLongClick = onChannelLong)
                .oneNode(ch.name)
                // (12.0) A name on two lines and its replay under it: the replay was cut.
                .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = if (ch.hasCatchup) 2.dp else if (compact) 5.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(if (compact) 26.dp else 36.dp, if (compact) 22.dp else 28.dp), contentAlignment = Alignment.Center) {
                LogoOr(
                    url = ch.shownLogo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                ) { Initials(ch.name, if (compact) 9.sp else 11.sp) }
            }
            Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
            Column {
                Text(
                    ch.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = if (compact) 11.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    lineHeight = if (compact) 13.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    // (11.2, seen on the owner's phone: "UK: SKY SPORT N…", "SPORT A…", "SPORT F…" one under the other.)
                    maxLines = if (compact && !ch.hasCatchup) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (ch.hasCatchup) {
                    Text(if (compact) "⟲ ${ch.catchupDays}d" else "⟲ ${ch.catchupDays}d replay", style = MaterialTheme.typography.labelSmall, color = Signal)
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
            // "Now": one line down the page, behind the names (it shows through the programme on now, see-through itself).
            Box(Modifier.width(totalWidth).fillMaxHeight().nowLine(xOf(now, windowStart), Signal, 4.dp)) {
                val inWindow = programs?.filter { it.stop > windowStart && it.start < windowEnd }.orEmpty()
                if (inWindow.isEmpty()) {
                    Text(
                        "No guide information",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        // (11.3: on another day than today, at the start of what is in view.)
                        modifier = (if (now in windowStart until windowEnd) Modifier.offset(x = xOf(now, windowStart)) else Modifier.offset { IntOffset(hScroll.value, 0) })
                            .padding(start = 8.dp, top = 18.dp),
                    )
                }
                // Only the programmes in [shownPx], and one more on each side, so the remote moving Left or Right
                // always finds the next one (the row then scrolls and the next ones are made).
                val density = LocalDensity.current
                // (12.0) Short programmes one after another share a box (ShortShows): alone they had no room for a name.
                val cells = remember(Same(programs), windowStart, windowEnd) { ShortShows.cells(inWindow) }
                val first = cells.indexOfFirst { with(density) { xOf(minOf(it.stop, windowEnd), windowStart).roundToPx() } >= shownPx.first }
                val last = cells.indexOfLast { with(density) { xOf(maxOf(it.start, windowStart), windowStart).roundToPx() } <= shownPx.last }
                val made = if (first < 0 || last < 0 || first > last) {
                    if (first >= 0) cells.subList(maxOf(0, first - 1), minOf(cells.size, first + 1))
                    else cells.takeLast(1)
                } else {
                    cells.subList(maxOf(0, first - 1), minOf(cells.size, last + 2))
                }
                for (cell in made) {
                    key(cell.start, cell.stop, cell.programs.first().title) {
                        val prog = cell.named(now)
                        val start = maxOf(cell.start, windowStart)
                        val end = minOf(cell.stop, windowEnd)
                        val live = now >= prog.start && now < prog.stop
                        val shape = RoundedCornerShape(8.dp)
                        val cellX = xOf(start, windowStart)
                        val cellWidth = MinuteWidth * ((end - start) / 60_000L).toInt().coerceAtLeast(3)
                        Box(
                            Modifier
                                .offset(x = cellX)
                                .width(cellWidth)
                                .fillMaxHeight()
                                .padding(horizontal = 1.dp)
                                .then(if (onRemote != null && live) Modifier.comeBackHere(null, ch.id) else Modifier)
                                .focusRing(shape)
                                .clip(shape)
                                .background(
                                    if (live) Paper.copy(alpha = 0.13f) else Ink2,
                                )
                                .combinedClickable(onClick = { if (cell.several) onSeveral(cell) else onProgram(prog) }, onLongClick = { if (cell.several) onSeveral(cell) else onProgramLong(prog) })
                                .oneNode(if (cell.several) "${prog.title}, ${cell.programs.size} short shows" else prog.title)
                                // (11.3) A quarter of an hour had no name at all: it has room for one with less around it.
                                .padding(horizontal = if (cellWidth < 74.dp) 4.dp else 8.dp, vertical = 6.dp),
                        ) {
                            Column(
                                // A programme that started before the visible part keeps its title in view
                                // (read while placing, so scrolling doesn't recompose the guide).
                                modifier = Modifier.layout { measurable, constraints ->
                                    // Scrolling re-places the title only (no recomposition). A sliver of a
                                    // programme too narrow to read shows no title at all.
                                    val hidden = (hScroll.value - cellX.roundToPx()).coerceAtLeast(0)
                                    val keep = (if (hidden > 0) 56.dp else 28.dp).roundToPx()
                                    val visible = constraints.maxWidth - hidden
                                    if (visible < keep) {
                                        layout(constraints.maxWidth, 0) {}
                                    } else {
                                        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = visible))
                                        layout(constraints.maxWidth, placeable.height) { placeable.place(hidden, 0) }
                                    }
                                },
                            ) {
                                val bell = cell.programs.any { it.start in reminded }
                                val weight = if (live) FontWeight.SemiBold else FontWeight.Normal
                                val pad = if (cellWidth < 74.dp) 4.dp else 8.dp
                                val whole = (if (Catchup.canReplay(ch, prog, now) && !live) "⟲ " else "") + prog.title
                                val name = cellTitle(whole, cellWidth - pad * 2 - 2.dp - (if (bell) 16.dp else 0.dp), weight)
                                Row {
                                    if (bell) Icon(Icons.Outlined.Notifications, contentDescription = "Reminder set", tint = Paper, modifier = Modifier.padding(end = 3.dp, top = 2.dp).size(13.dp))
                                    Text(
                                        name ?: whole,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = weight,
                                        // (Its first word alone is too long for the cell: one line of it, cut with dots.)
                                        maxLines = if (compact || name == null || cell.several) 1 else 2,
                                        softWrap = name != null,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (cell.several || compactTimes != null) {
                                    val f = compactTimes ?: cellTimes
                                    Text(
                                        when {
                                            // (On now: until when; the box goes on past it.)
                                            cell.several && live -> "until ${f.format(Date(prog.stop))} · ${cell.programs.size} short shows"
                                            cell.several -> "${cell.programs.size} short shows · ${f.format(Date(cell.start))}–${f.format(Date(cell.stop))}"
                                            else -> "${f.format(Date(prog.start))}–${f.format(Date(prog.stop))}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * (11.4) A short programme's name with no word broken in two ("Champi / onship"): the words that fit whole, then dots. Null:
 * not even the first one does. Only narrow cells are measured.
 */
@Composable
private fun cellTitle(title: String, room: androidx.compose.ui.unit.Dp, weight: FontWeight): String? {
    if (room >= 150.dp) return title
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    // (As the text will be drawn: a little larger on a TV, see Words.kt.)
    val style = MaterialTheme.typography.bodySmall.let { it.copy(fontWeight = weight, fontSize = (it.fontSize.value + if (isTv()) 1f else 0f).sp) }
    return remember(title, room, density, style) {
        val most = with(density) { room.toPx() }
        val words = title.split(' ')
        val wide = words.indexOfFirst { w -> w.length > 3 && measurer.measure(w, style, softWrap = false, maxLines = 1).size.width > most }
        when {
            wide < 0 -> title
            words.take(wide).none { w -> w.any { it.isLetterOrDigit() } } -> null
            else -> words.take(wide).joinToString(" ") + "…"
        }
    }
}

@Composable
internal fun rememberTimeFormat(): java.text.DateFormat {
    val context = LocalContext.current
    return remember(context) { app.falak.player.data.AppDates.time(context) }
}

/**
 * (12.0) The short programmes in one box of the guide, each with its time: from the right on a TV or a tablet, from the
 * bottom on a phone. The one on now is lit and has the remote; those over are dim.
 */
@Composable
private fun ShortShowsList(
    ch: Channel,
    cell: GuideCell,
    now: Long,
    times: java.text.DateFormat,
    reminded: Set<Long>,
    onClose: () -> Unit,
    onPick: (Program) -> Unit,
) {
    val words = "${cell.programs.size} short shows · ${times.format(Date(cell.start))} – ${times.format(Date(cell.stop))}"
    val start = remember(cell) { cell.programs.indexOfFirst { it.stop > System.currentTimeMillis() }.coerceAtLeast(0) }
    val lines: @Composable () -> Unit = {
        val first = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(8) {
                delay(40)
                if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        cell.programs.forEachIndexed { i, prog ->
            val shape = RoundedCornerShape(12.dp)
            val live = now >= prog.start && now < prog.stop
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (i == start) Modifier.focusRequester(first) else Modifier)
                    .focusRing(shape)
                    .clip(shape)
                    .then(if (live) Modifier.background(Paper.copy(alpha = GLASS_LIT_FILL)) else Modifier)
                    .combinedClickable(onClick = { onPick(prog) })
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(times.format(Date(prog.start)), fontFamily = Sans, fontSize = 13.sp, color = if (live) Signal else Muted, maxLines = 1, modifier = Modifier.width(76.dp))
                Text(
                    prog.title,
                    fontFamily = Sans,
                    fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 15.sp,
                    color = if (prog.stop <= now) Faint else Paper,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (prog.start in reminded) Icon(Icons.Outlined.Notifications, contentDescription = "Reminder set", tint = Paper, modifier = Modifier.padding(start = 8.dp).size(16.dp))
            }
        }
    }
    if (isPhone()) ChoiceSheet(ch.name, words, oneAnswer = false, onClose = onClose, content = lines)
    else ChoicePanel(ch.name, words, oneAnswer = false, onClose = onClose, content = lines)
}
