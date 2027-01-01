@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.falak.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.data.ADULT_GROUP
import app.falak.player.data.AppState
import app.falak.player.data.Catchup
import app.falak.player.data.Channel
import app.falak.player.data.MatchWords
import app.falak.player.data.SearchQuery
import app.falak.player.data.SportKind
import app.falak.player.data.Sports
import app.falak.player.record.RecState
import app.falak.player.record.RecordCenter
import app.falak.player.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Sports, a page of its own (11.7; the owner picked shape "A" from pictures; a window over the lists before). At the left the
 * matches found in the TV guide (data/Discover.kt, data/MatchWords.kt): on now, later today, tomorrow. At the right the one the
 * remote is on: its channel playing small, every channel showing it (the clearest first), from its start where the provider
 * keeps it, record, a second match beside it. Phones upright: the match picked large on top, the list under it. The same in
 * every look. No scores: a guide has none.
 */

/** Screen tests: "channels" or "add" (the two windows of the match picked). */
internal var sportsWindowForTest by mutableStateOf("")

/** "My teams" and "All" among the sports picked at the top. */
private const val ALL_SPORTS = ""
private const val MY_TEAMS = "mine"

/** (12.5) The part of the page for matches that only a channel's name has. */
private const val ON_EVENT_CHANNELS = "On event channels"

/** The first moment of the day [days] after [now]'s. */
internal fun dayStart(now: Long, days: Int): Long = Calendar.getInstance().run {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_MONTH, days)
    timeInMillis
}

/** The page's parts: what each is called, and its matches. */
internal fun sportsParts(matches: List<Sports.Match>, now: Long): List<Pair<String, List<Sports.Match>>> {
    val tomorrow = dayStart(now, 1)
    val (named, timed) = matches.partition { it.written != null }
    return listOf(
        "Live now" to timed.filter { it.live(now) },
        "Later today" to timed.filter { !it.live(now) && it.start < tomorrow },
        "Tomorrow" to timed.filter { !it.live(now) && it.start >= tomorrow },
        // (12.5) Written in the channel's name without saying whose time it is: never worked out, only shown.
        ON_EVENT_CHANNELS to named,
    ).filter { it.second.isNotEmpty() }
}

/** Every match until tomorrow's end; null while they are being looked for. */
@Composable
private fun rememberSportsDays(vm: LibraryViewModel, now: Long, excluded: Set<String>): List<Sports.Match>? {
    val epg by vm.epg.collectAsStateWithLifecycle()
    val index = vm.index
    val slot = now / 300_000
    val list by keptState<List<Sports.Match>?>(vm, "sportsDays|" + excluded.hashCode(), null, index, Same(epg), slot, excluded) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val at = System.currentTimeMillis()
                val live = index.live.filter { (excluded.isEmpty() || it.group !in excluded) && !ADULT_GROUP.containsMatchIn(it.group) }
                Sports.find(live, epg, at, dayStart(at, 2) - at, 300, listAt = vm.listAt(), untimed = true)
            }.getOrDefault(emptyList())
        }
    }
    return list
}

/** TV: the first match, the one picked (Left from its side goes back to it) and its first button (Right goes there). */
private class SportsFocus {
    val first = FocusRequester()
    val row = FocusRequester()
    val button = FocusRequester()
}

/** This key goes to [to] when it is on the page (else wherever Compose finds something). */
private fun Modifier.leadsTo(key: Key, to: FocusRequester): Modifier = onPreviewKeyEvent { e ->
    e.type == KeyEventType.KeyDown && e.key == key && runCatching { to.requestFocus() }.isSuccess
}

/** What can be done with a match, worked out once for every shape of the page. */
private class MatchDo(
    val watch: () -> Unit,
    val fromStart: (() -> Unit)?,
    val remind: () -> Unit,
    val reminded: Boolean,
    val record: (() -> Unit)?,
    val recording: RecState?,
    val add: (() -> Unit)?,
)

@Composable
fun SportsScreen(vm: LibraryViewModel, state: AppState, onPlay: (List<Channel>, Channel) -> Unit) {
    val p = vm.playlist
    BackHandler { vm.closePage() }
    if (p == null || vm.kidsActive) {
        LaunchedEffect(Unit) { vm.closePage() }
        return
    }
    val tv = isTv()
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(20_000)
            value = System.currentTimeMillis()
        }
    }
    val excluded = rememberExcluded(vm, state)
    val found = rememberSportsDays(vm, now, excluded)
    val all = remember(found, now) { found?.filter { it.stop > now } }
    // "My teams" are the alert words: a team followed here is one of them.
    val mine = remember(all, state.alertWords) {
        val words = state.alertWords.map { SearchQuery(it) }.filter { !it.isEmpty }
        if (words.isEmpty()) emptySet() else all.orEmpty().filter { m -> words.any { it.score(m.title) >= 400 } }.mapTo(HashSet()) { it.key }
    }
    var picked by rememberSaveable { mutableStateOf(ALL_SPORTS) }
    val kinds = remember(all) { SportKind.entries.filter { k -> all.orEmpty().any { it.read?.kind == k } } }
    val filter = if (picked == ALL_SPORTS || picked == MY_TEAMS || kinds.any { it.name == picked }) picked else ALL_SPORTS
    val shown = remember(all, filter, mine) {
        when (filter) {
            ALL_SPORTS -> all.orEmpty()
            MY_TEAMS -> all.orEmpty().filter { it.key in mine }
            else -> all.orEmpty().filter { it.read?.kind?.name == filter }
        }
    }
    val parts = remember(shown, now) { sportsParts(shown, now) }
    var atKey by rememberSaveable { mutableStateOf<String?>(null) }
    val at = shown.firstOrNull { it.key == atKey } ?: parts.firstOrNull()?.second?.first()

    // The channels that didn't work lately come last.
    val deadMarks = state.dead[p.id]
    val dead = remember(deadMarks, now / 3_600_000) { app.falak.player.data.DeadChannels.hidden(deadMarks, now) }
    // (And before them, while it is on, those that start it later than the others or are done with it.)
    fun channelsOf(m: Sports.Match): List<Channel> {
        if (m.channels.size < 2) return m.channels
        val live = m.live(now)
        return m.channels.sortedBy { ch -> (if (ch.id in dead) 2 else 0) + (if (live && m.on(ch).let { now !in it.start until it.stop }) 1 else 0) }
    }

    // What was opened full screen from here isn't played small again until another one is picked.
    var opened by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf<Sports.Match?>(null) }
    var addTo by remember { mutableStateOf<Pair<Sports.Match, Channel>?>(null) }
    val recordings = rememberRecordings()
    val play: (Sports.Match, Channel) -> Unit = { m, ch ->
        opened = m.key
        onPlay(channelsOf(m), ch)
    }
    val liveNow = remember(all, now) { all.orEmpty().filter { it.live(now) } }
    val ownPlayer = state.settings.player != app.falak.player.player.Engine.EXTERNAL.key

    fun doing(m: Sports.Match, ch: Channel): MatchDo {
        val live = m.live(now)
        val prog = m.on(ch)
        val planned = recordings.firstOrNull { r ->
            !r.replay && (r.state == RecState.SCHEDULED || r.state == RecState.RECORDING) &&
                m.channels.any { it.id == r.channelId && m.on(it).start == r.progStart }
        }
        // (Nothing says when it starts or ends: it can only be opened.)
        val timed = m.written == null
        val replayOn = if (!live || !timed) null else (listOf(ch) + channelsOf(m)).firstOrNull { Catchup.canReplay(it, m.on(it), now) }
        return MatchDo(
            watch = { play(m, ch) },
            fromStart = replayOn?.let { c ->
                {
                    val item = vm.replay(c, m.on(c), System.currentTimeMillis())
                    if (item == null) {
                        Toast.makeText(context, "This match can't be played from its start", Toast.LENGTH_SHORT).show()
                    } else {
                        opened = m.key
                        onPlay(listOf(item), item)
                    }
                }
            },
            remind = { openMatch(vm, m, now, context, onPlay) },
            reminded = matchReminded(state, p.id, m),
            record = if (!timed) null else ({
                val r = planned
                when {
                    r == null -> {
                        val made = RecordCenter.schedule(p, ch, prog)
                        val said = when {
                            made == null -> "This match can't be recorded"
                            !live && made.state == RecState.SCHEDULED -> "Planned: it's in Recordings"
                            else -> "Recording now: it's in Recordings"
                        }
                        val over = made != null && RecordCenter.overDailyLimit(made)
                        Toast.makeText(
                            context,
                            if (over) said + ". " + app.falak.player.record.BackgroundLimit.NOTE else said,
                            if (over) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
                        ).show()
                    }
                    r.state == RecState.RECORDING -> RecordCenter.stop(r.id)
                    else -> RecordCenter.cancel(r.id)
                }
            }),
            recording = planned?.state,
            add = if (live && ownPlayer && liveNow.any { it.key != m.key }) ({ addTo = m to ch }) else null,
        )
    }

    // A TV opened on it by OK: the remote on the first match (not when it only rests on the menu's tab, nor coming back).
    val focus = remember { SportsFocus() }
    val coming = LocalReturnFocus.current != null
    val hasSome = parts.isNotEmpty()
    LaunchedEffect(hasSome) {
        if (!tv || !hasSome || coming || NavKeys.restOpened()) return@LaunchedEffect
        repeat(6) {
            delay(60)
            if (runCatching { focus.first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    val chips: @Composable RowScope.() -> Unit = {
        TagChip("All", filter == ALL_SPORTS) { picked = ALL_SPORTS }
        TagChip("My teams", filter == MY_TEAMS) { picked = MY_TEAMS }
        for (k in kinds) TagChip(k.label, filter == k.name) { picked = k.name }
    }
    val list: @Composable (Modifier, (@Composable () -> Unit)?) -> Unit = { m, head ->
        MatchList(vm, state, p.id, parts, at, mine, now, tv, focus, m, head, onRest = { atKey = it.key }) { match, again ->
            atKey = match.key
            when {
                // A phone: the first tap shows it large, the second opens it (as in Live TV's lists).
                !tv && !again -> Unit
                match.live(now) -> play(match, channelsOf(match).first())
                else -> openMatch(vm, match, now, context, onPlay)
            }
        }
    }
    // The remote on another match: what's played small may start again.
    LaunchedEffect(at?.key) { if (opened != null && opened != at?.key) opened = null }

    Column(Modifier.fillMaxSize().padding(horizontal = pageMargin())) {
        if (tv) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sports", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Paper)
                Spacer(Modifier.width(20.dp))
                Row(
                    Modifier.weight(1f).focusRestorer().horizontalScroll(rememberScrollState()).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = chips,
                )
            }
        } else {
            PageHeader("Sports", onBack = { vm.closePage() })
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = chips,
            )
        }
        when {
            all == null || (all.isEmpty() && vm.guideLoading) -> {
                BusyLine(Modifier.fillMaxWidth())
                Text("Looking for matches in your TV guide…", fontFamily = Sans, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 14.dp))
                return@Column
            }
            at == null -> {
                NoMatches(vm, filter)
                return@Column
            }
        }
        val match = at ?: return@Column
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 600.dp) {
                // Two sides: the list, and the match the remote is on (a moment after it stops there).
                val rested = if (tv) rememberRested(match.key, PANEL_REST_MS) else match.key
                val about = shown.firstOrNull { it.key == rested } ?: match
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    list(Modifier.weight(1.12f).fillMaxHeight(), null)
                    MatchSide(
                        vm, state, about, channelsOf(about), now, tv, focus,
                        playing = opened != about.key,
                        doing = { doing(about, it) },
                        onChannel = { play(about, it) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                val card: @Composable () -> Unit = {
                    MatchCardLarge(
                        vm, state, match, channelsOf(match), now,
                        playing = opened != match.key,
                        doing = doing(match, channelsOf(match).first()),
                        onChannels = { choose = match },
                    )
                }
                if (maxHeight >= 560.dp) {
                    Column {
                        card()
                        Spacer(Modifier.height(6.dp))
                        list(Modifier.weight(1f).fillMaxWidth(), null)
                    }
                } else {
                    // A small screen: it scrolls away with the list.
                    list(Modifier.fillMaxSize(), card)
                }
            }
        }
    }

    LaunchedEffect(sportsWindowForTest) {
        choose = at.takeIf { sportsWindowForTest == "channels" }
        addTo = at?.takeIf { sportsWindowForTest == "add" }?.let { it to channelsOf(it).first() }
    }
    choose?.let { m -> MatchChannels(m, channelsOf(m), onDismiss = { choose = null }) { ch -> play(m, ch) } }
    addTo?.let { (m, ch) ->
        ChoiceWindow("Which match beside it?", m.title, onDismiss = { addTo = null }) { first ->
            liveNow.filter { it.key != m.key }.take(40).forEachIndexed { i, other ->
                TagChip(other.title, false, modifier = if (i == 0) first else Modifier) {
                    addTo = null
                    context.repo.playBeside = channelsOf(other)
                    play(m, ch)
                }
            }
        }
    }
}

/** A list to choose from: at the right on a TV, from the bottom on a phone (as a setting's choices). */
@Composable
internal fun ChoiceWindow(title: String, words: String, onDismiss: () -> Unit, lines: @Composable (Modifier) -> Unit) {
    if (!isTv()) {
        ChoiceSheet(title, words, true, onDismiss) { lines(Modifier) }
        return
    }
    ChoicePanel(title, words, true, onDismiss) {
        // (Nothing is picked yet: the remote on the first line.)
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(6) {
                delay(50)
                if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        Column { lines(Modifier.focusRequester(first)) }
    }
}

/** Every channel showing [m]: which one. */
@Composable
internal fun MatchChannels(m: Sports.Match, channels: List<Channel>, onDismiss: () -> Unit, onPick: (Channel) -> Unit) {
    ChoiceWindow(m.title, if (sharpest(channels)) "On ${channels.size} channels, the clearest first." else "On ${channels.size} channels.", onDismiss) { first ->
        channels.forEachIndexed { i, ch ->
            TagChip(listOf(ch.name, channelWords(ch)).filter { it.isNotEmpty() }.joinToString("  ·  "), false, modifier = if (i == 0) first else Modifier) {
                onDismiss()
                onPick(ch)
            }
        }
    }
}

/** The first one says it is clearer than the last (with nothing said there is no clearest). */
private fun sharpest(channels: List<Channel>): Boolean =
    channels.size > 1 && Sports.clearness(channels.first()) > channels.minOf { Sports.clearness(it) } &&
        Sports.clearness(channels.first()) == channels.maxOf { Sports.clearness(it) }

/** "4K · UK | Sports": what tells one channel of a match from another. */
private fun channelWords(ch: Channel): String =
    listOf(qualityTag(ch).orEmpty(), ch.group.trim()).filter { it.isNotEmpty() }.joinToString(" · ")

/** "Football · Premier League", as much as the guide says. */
private fun matchWords(m: Sports.Match): String = m.read?.let { r ->
    listOf(r.sport, r.league, if (m.again) "Repeat" else "").filter { it.isNotEmpty() }.joinToString(" · ")
}.orEmpty()

@Composable
private fun MatchList(
    vm: LibraryViewModel,
    state: AppState,
    playlistId: String,
    parts: List<Pair<String, List<Sports.Match>>>,
    at: Sports.Match?,
    mine: Set<String>,
    now: Long,
    tv: Boolean,
    focus: SportsFocus,
    modifier: Modifier,
    /** A small phone: the match picked, above the list. */
    head: (@Composable () -> Unit)?,
    /** TV: the remote is on it. */
    onRest: (Sports.Match) -> Unit,
    /** Chosen; true: it was the one picked already. */
    onPick: (Sports.Match, Boolean) -> Unit,
) {
    val firstKey = parts.firstOrNull()?.second?.first()?.key
    val place = vm.listState("sports")
    if (head != null) {
        // (Picked further down: the large one is at the top.)
        var last by remember { mutableStateOf(at?.key) }
        LaunchedEffect(at?.key) {
            if (last != at?.key) place.animateScrollToItem(0)
            last = at?.key
        }
    }
    LazyColumn(
        modifier,
        state = place,
        contentPadding = PaddingValues(top = 2.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (head != null) item(key = "head") { head() }
        for ((name, matches) in parts) {
            item(key = "part:$name") {
                Text(
                    name,
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = if (name == "Live now") Signal else Muted,
                    modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 6.dp),
                )
            }
            items(matches, key = { it.key }) { m ->
                MatchRow(
                    m, now, tv,
                    picked = m.key == at?.key,
                    mine = m.key in mine,
                    reminded = matchReminded(state, playlistId, m),
                    focus = focus,
                    first = m.key == firstKey,
                    onRest = { onRest(m) },
                    onClick = { onPick(m, m.key == at?.key) },
                )
            }
        }
    }
}

@Composable
private fun MatchRow(
    m: Sports.Match,
    now: Long,
    tv: Boolean,
    picked: Boolean,
    mine: Boolean,
    reminded: Boolean,
    focus: SportsFocus,
    first: Boolean,
    onRest: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var on by remember { mutableStateOf(false) }
    val lit = tv && on
    val live = m.live(now)
    val own = m.written
    val at = if (own != null) own.substringAfterLast(' ').takeIf { ':' in it } ?: "–" else if (live) "LIVE" else hourMinute(m.start)
    // (Its date beside the other words: the time has little room.)
    val words = listOf(matchWords(m), own.orEmpty().substringBeforeLast(' ', if (own.orEmpty().contains(':')) "" else own.orEmpty()))
        .filter { it.isNotEmpty() }.joinToString(" · ")
    val right = when {
        reminded -> "Reminder on"
        mine -> "My team"
        m.channels.size > 1 -> "${m.channels.size} channels"
        else -> ""
    }
    // (White under the remote, dark by day, as Live TV's list.)
    val ink = if (lit) Ink else Paper
    val quiet = if (lit) Ink.copy(alpha = 0.75f) else Muted
    val time: @Composable (Modifier) -> Unit = { w ->
        Text(
            at,
            fontFamily = Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (lit) Ink else if (live && own == null) Signal else Paper.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false,
            modifier = w,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (first) Modifier.focusRequester(focus.first) else Modifier)
            .then(if (picked) Modifier.focusRequester(focus.row) else Modifier)
            .comeBackHere(null, m.key)
            .onFocusChanged {
                on = it.isFocused
                if (it.isFocused && tv) onRest()
            }
            .then(if (tv) Modifier.leadsTo(Key.DirectionRight, focus.button) else Modifier)
            .clip(shape)
            .then(if (lit) Modifier.background(Paper) else Modifier.pickedLine(picked, shape))
            .clickable(onClick = onClick)
            .oneNode(listOf(at, m.title, words, right).filter { it.isNotEmpty() }.joinToString(", "))
            .padding(horizontal = 12.dp, vertical = if (tv) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tv) time(Modifier.width(80.dp))
        TeamMarks(m, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // (A phone has no room for the right-hand words beside the time: they are here.)
            val under = if (tv) words else listOf(words, right).filter { it.isNotEmpty() }.joinToString(" · ")
            Text(
                under.ifEmpty { m.beside.ifEmpty { if (m.fromName) m.channels.first().group else m.channels.first().name } },
                fontFamily = Sans,
                fontSize = 12.sp,
                color = quiet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (!tv) time(Modifier) else if (right.isNotEmpty()) Text(right, fontFamily = Sans, fontSize = 12.sp, color = quiet, maxLines = 1, softWrap = false)
    }
}

// (Plain colours of our own, chosen by the side's name: a club's badge and colours belong to the club.)
private val MARKS = listOf(0xFFB3352B, 0xFF2B5EA8, 0xFF6A4A9E, 0xFF1F7A54, 0xFF9C5210, 0xFF34495E, 0xFF0F6E78, 0xFF8A2F5E).map { Color(it) }

private fun markAt(name: String): Int = Math.floorMod(app.falak.player.data.TitleMatch.norm(name).hashCode(), MARKS.size)

/** The two sides as circles with their first letters; one circle for a race or a show with no sides. */
@Composable
private fun TeamMarks(m: Sports.Match, size: Dp) {
    val teams = m.read?.teams
    val one: @Composable (String, Int, Modifier) -> Unit = { name, color, mod ->
        Box(mod.size(size).background(MARKS[color], CircleShape), contentAlignment = Alignment.Center) {
            Text(
                MatchWords.letters(name),
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.37f).sp.atMost(1f),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
    Box(Modifier.width(size * 1.86f)) {
        if (teams == null) {
            one(m.title, markAt(m.title), Modifier.align(Alignment.Center))
        } else {
            val a = markAt(teams.home)
            val b = markAt(teams.away).let { if (it == a) (it + 3) % MARKS.size else it }
            one(teams.away, b, Modifier.align(Alignment.CenterEnd))
            one(teams.home, a, Modifier.align(Alignment.CenterStart))
        }
    }
}

/** On now: its channel playing small ([CornerPicture]); later: the two sides and when. */
@Composable
private fun MatchPicture(vm: LibraryViewModel, state: AppState, m: Sports.Match, ch: Channel, now: Long, playing: Boolean, onOpen: () -> Unit, modifier: Modifier) {
    if (m.live(now)) {
        val tv = isTv()
        val context = LocalContext.current
        // (A phone plays it on Wi-Fi only, as Live TV's lists do.)
        val here = tv || remember { !onMobileData(context) }
        CornerPicture(vm, ch, active = playing && here, livePreview = state.settings.livePreview, onOpen = onOpen, modifier = modifier)
        return
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Ink3), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TeamMarks(m, 58.dp)
            Spacer(Modifier.height(12.dp))
            Text(startsIn(m.start - now), fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper)
        }
    }
}

/** "Starts in 45 min", "Starts in 3 h 10 min". */
internal fun startsIn(ms: Long): String {
    val m = ((ms + 59_999) / 60_000).toInt().coerceAtLeast(1)
    return "Starts in " + when {
        m < 60 -> "$m min"
        m % 60 == 0 -> "${m / 60} h"
        else -> "${m / 60} h ${m % 60} min"
    }
}

/** "Football · Premier League · 8:00 PM–10:00 PM". */
@Composable
private fun matchLine(m: Sports.Match, ch: Channel, now: Long): String {
    m.written?.let { own ->
        return listOf(matchWords(m), if (own.isEmpty()) "The channel gives no time" else "$own, as the channel writes it").filter { it.isNotEmpty() }.joinToString(" · ")
    }
    // (As this channel has it: another may start or end it later.)
    val times = m.on(ch).let { hourMinute(it.start) + "–" + hourMinute(it.stop) }
    val day = if (!m.live(now) && m.start >= dayStart(now, 1)) "Tomorrow $times" else times
    return listOf(matchWords(m), day).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Its buttons in one row, the main one first. [first]: the remote comes to it from the list. */
@Composable
private fun MatchButtons(m: Sports.Match, now: Long, doing: MatchDo, first: Modifier, onChannels: (() -> Unit)?) {
    if (m.live(now)) {
        PaperButton("Watch", modifier = first, compact = true, onClick = doing.watch)
        doing.fromStart?.let { OutlinePill("From the start", null, compact = true, onClick = it) }
    } else {
        PaperButton(if (doing.reminded) "Reminder on" else "Remind me", modifier = first, compact = true, onClick = doing.remind)
    }
    if (onChannels != null) OutlinePill("Channels", null, compact = true, onClick = onChannels)
    doing.record?.let {
        val said = when (doing.recording) {
            RecState.RECORDING -> "Stop recording"
            RecState.SCHEDULED -> "Don't record"
            else -> "Record"
        }
        OutlinePill(said, null, compact = true, onClick = it)
    }
    doing.add?.let { OutlinePill("Add a match", null, compact = true, onClick = it) }
}

/** "My teams": a side followed is an alert word, so its matches are also told about before they start. */
@Composable
private fun FollowChips(vm: LibraryViewModel, state: AppState, m: Sports.Match) {
    val teams = m.read?.teams ?: return
    val context = LocalContext.current
    for (name in listOf(teams.home, teams.away)) {
        // (Read again when the words change.)
        val on = remember(state.alertWords, name) { vm.hasAlertWord(name) }
        TagChip(if (on) "Following $name" else "Follow $name", on, icon = rememberVectorPainter(if (on) Icons.Filled.Star else Icons.Outlined.Star)) {
            vm.toggleAlertWord(name)
            Toast.makeText(context, if (on) "$name isn't followed any more" else "In My teams: you'll be told before its matches", Toast.LENGTH_SHORT).show()
        }
    }
}

/** The match picked, beside the list (TVs, tablets, a phone on its side). */
@Composable
private fun MatchSide(
    vm: LibraryViewModel,
    state: AppState,
    m: Sports.Match,
    channels: List<Channel>,
    now: Long,
    tv: Boolean,
    focus: SportsFocus,
    playing: Boolean,
    doing: (Channel) -> MatchDo,
    onChannel: (Channel) -> Unit,
    modifier: Modifier,
) {
    // The channel in the picture: the clearest, or the one the remote went to in the list under it.
    var on by remember(m.key) { mutableStateOf(channels.first().id) }
    val ch = channels.firstOrNull { it.id == on } ?: channels.first()
    val back = if (tv) Modifier.leadsTo(Key.DirectionLeft, focus.row) else Modifier
    // (A TV would scroll what the remote is on to a third of the way down: the picture went out of view.)
    CompositionLocalProvider(LocalBringIntoViewSpec provides PlainScroll) {
        val place = rememberLazyListState()
        LaunchedEffect(m.key) { place.scrollToItem(0) }
        LazyColumn(modifier, state = place, contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp, start = 5.dp, end = 5.dp)) {
            item(key = "picture") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    // (A phone on its side: the buttons under it stay in view.)
                    val tall = minOf(maxWidth * 9f / 16f, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.39f)
                    MatchPicture(vm, state, m, ch, now, playing, onOpen = { onChannel(ch) }, modifier = Modifier.fillMaxWidth().height(tall))
                }
            }
            item(key = "words") {
                Text(
                    m.title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    matchLine(m, ch, now), fontFamily = Sans, fontSize = 13.sp, color = Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
            item(key = "buttons") {
                ChipFlow(Modifier.padding(top = 10.dp, bottom = 8.dp)) {
                    MatchButtons(m, now, doing(ch), if (tv) Modifier.focusRequester(focus.button).then(back) else Modifier, onChannels = null)
                }
            }
            items(channels, key = { "ch:" + it.id }) { c ->
                ChannelLine(
                    c, best = c.id == channels.first().id && sharpest(channels),
                    later = m.on(c).start.takeIf { m.live(now) && it > now },
                    shown = channels.size > 1 && c.id == ch.id, modifier = back, onRest = { if (tv) on = c.id }) {
                    if (m.live(now)) onChannel(c) else doing(c).remind()
                }
                Rule()
            }
            if (m.read?.teams != null) {
                item(key = "teams") { ChipFlow(Modifier.padding(top = 14.dp)) { FollowChips(vm, state, m) } }
            }
            val story = m.on(ch).desc
            if (story.isNotBlank()) {
                item(key = "story") {
                    Text(story, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = Muted, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                }
            }
        }
    }
}

/** A channel showing the match: its name, its quality and its group. */
@Composable
/* [later]: when it starts there, on now on another. */
private fun ChannelLine(ch: Channel, best: Boolean, later: Long?, shown: Boolean, modifier: Modifier, onRest: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onRest() }
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            ch.name, fontFamily = Sans, fontWeight = if (shown) FontWeight.SemiBold else FontWeight.Medium, fontSize = 14.sp, color = Paper,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            (if (later != null) "from " + hourMinute(later) + " · " else "") + channelWords(ch) + if (best) " · clearest" else "", fontFamily = Sans, fontSize = 12.sp, color = Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}

/** A phone upright: the match picked, large over the list. */
@Composable
private fun MatchCardLarge(
    vm: LibraryViewModel,
    state: AppState,
    m: Sports.Match,
    channels: List<Channel>,
    now: Long,
    playing: Boolean,
    doing: MatchDo,
    onChannels: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val live = m.live(now) && m.written == null
    Column(Modifier.fillMaxWidth().clip(shape).background(Ink2).border(1.dp, Hairline, shape)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tall = minOf(maxWidth * 9f / 16f, 220.dp)
            MatchPicture(vm, state, m, channels.first(), now, playing, onOpen = doing.watch, modifier = Modifier.fillMaxWidth().height(tall))
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                if (live) "Live now · until ${hourMinute(m.on(channels.first()).stop)}" else matchLine(m, channels.first(), now),
                fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (live) Signal else Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                m.title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = Paper,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
            if (live && matchWords(m).isNotEmpty()) {
                Text(matchWords(m), fontFamily = Sans, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // One row that goes on sideways: what a match can do, then its two sides to follow.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MatchButtons(m, now, doing, Modifier, onChannels = onChannels.takeIf { channels.size > 1 })
            FollowChips(vm, state, m)
        }
    }
}

/** Nothing to show: why, and what helps. */
@Composable
private fun NoMatches(vm: LibraryViewModel, filter: String) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (filter == MY_TEAMS) "None of your teams plays until tomorrow" else "No matches found",
            fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Paper, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        val words = Modifier.widthIn(max = 520.dp)
        if (filter == MY_TEAMS) {
            Text(
                "Choose a match and “Follow” one of its sides: its matches are listed here, and you're told before they start.",
                fontFamily = Sans, fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center, modifier = words,
            )
        } else {
            Text(
                "This page is made from the TV guide of the sports channels you can see, and from channels named after a match. There are none of either now.",
                fontFamily = Sans, fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center, modifier = words,
            )
            Spacer(Modifier.height(16.dp))
            GhostButton("TV guide settings") { vm.openSettingsPage(SettingsPage.PLAYLISTS) }
        }
    }
}
