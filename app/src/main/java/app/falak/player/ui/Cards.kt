package app.falak.player.ui

import kotlinx.coroutines.ensureActive
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import app.falak.player.data.Channel
import app.falak.player.data.Program
import app.falak.player.data.Watch
import coil.compose.AsyncImage

/**
 * TV: the card (and the row it's in) to put the remote back on when coming back from a film,
 * its details or a series' episodes. [row] null: wherever that item is. [at]: when it was set
 * (an old one, from another page, is ignored).
 */
data class ReturnFocus(val row: String?, val id: String, val at: Long = System.currentTimeMillis())

/** (10.9) TV: the card (its row and id) the remote has just gone from: it didn't stay there. */
internal var cardLeft: Pair<String?, String>? = null

/** (10.9) The match's or film's card opened last ([MatchCard]) and the channel it opened. */
internal var matchOpened: Pair<String, String>? = null

/** The row a card sits in (the row's title), for [ReturnFocus]. */
val LocalRow = staticCompositionLocalOf<String?> { null }

/** (8.65) The channels of the row a card is in: what the player steps through when it's played from the panel above. */
val LocalRowChannels = staticCompositionLocalOf<List<Channel>?> { null }

/** Where the remote goes back to on this page (TV), while it is being put back. */
val LocalReturnFocus = androidx.compose.runtime.compositionLocalOf<ReturnFocus?> { null }

/** A card was picked (its row and id): remembered, so coming back puts the remote on it again. */
val LocalCardTap = staticCompositionLocalOf<((String?, String) -> Unit)?> { null }

/** Rows that keep their place while the page is away (Home, Films, Series), by row title. */
val LocalRowStates = staticCompositionLocalOf<((String) -> LazyListState)?> { null }

/** Takes the remote's focus when this card is where it should go back to (see [ReturnFocus]). */
@Composable
fun Modifier.comeBackHere(row: String?, id: String, also: Boolean = false): Modifier {
    val target = LocalReturnFocus.current
    val requester = remember { FocusRequester() }
    val seen = LocalCardSeen.current
    val match = also || (target != null && target.id == id && (target.row == null || target.row == row))
    // (8.81) Only the card the remote comes back to starts a job (every card on screen started one before).
    if (match) {
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { requester.requestFocus() }
        }
    }
    val here = this.focusRequester(requester)
    // (10.9) TV: where the remote is, for coming back to this page from any other.
    if (seen == null) return here
    val on = remember { booleanArrayOf(false) }
    return here.onFocusChanged {
        if (it.isFocused) {
            on[0] = true
            seen(row, id)
        } else if (on[0]) {
            on[0] = false
            cardLeft = row to id
        }
    }
}

/** "7.4" / "7.400" → "★ 7.4"; null when there is no useful rating. */
fun ratingLabel(raw: String): String? {
    if (raw.isEmpty()) return null
    ratingMemo[raw]?.let { return it.ifEmpty { null } }
    val v = raw.toDoubleOrNull()
    val label = if (v == null || v <= 0) null else "★ " + if (v % 1.0 == 0.0) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
    if (ratingMemo.size > 5_000) ratingMemo.clear()
    ratingMemo[raw] = label.orEmpty()
    return label
}

/** (8.81) Ratings are a few hundred different texts: each is formatted once, not on every card shown. */
private val ratingMemo = java.util.concurrent.ConcurrentHashMap<String, String>()

private const val NEW_WINDOW_SECONDS = 7 * 24 * 3600L

fun Channel.isNew(): Boolean = added > 0 && System.currentTimeMillis() / 1000 - added < NEW_WINDOW_SECONDS

/** Thin progress line drawn along the bottom edge of a card. */
@Composable
private fun EdgeProgress(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).background(Color(0x66000000))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(3.dp).background(Along))
    }
}

/** (8.90) Off where a panel above already names the card the remote is on (TV, Films and Series rows). */
val LocalPosterCaptions = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Film / series poster with its title underneath. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun PosterCard(
    ch: Channel,
    watched: Watch?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 120.dp,
    focusMe: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    val row = LocalRow.current
    val tap = LocalCardTap.current
    Column((if (width != null) modifier.width(width) else modifier.fillMaxWidth()).oneNode(ch.name)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .comeBackHere(row, ch.id, also = focusMe)
                .spotlights(ch)
                .cardFocus(shape)
                .clip(shape)
                .background(Ink3)
                .combinedClickable(onClick = { tap?.invoke(row, ch.id); onClick() }, onLongClick = onLongClick),
        ) {
            // No picture, or its link doesn't load: the name.
            LogoOr(ch.shownLogo, ch.name, ContentScale.Crop, Modifier.fillMaxSize()) {
                Text(
                    ch.name,
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                )
            }
            val details = LocalCardDetails.current
            if (ch.isNew()) {
                Text(
                    "NEW",
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    color = OnSignal,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .background(Signal, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            } else if (details) {
                qualityTag(ch)?.let { CardBadge(it, Amber, Modifier.align(Alignment.TopStart).padding(7.dp)) }
            }
            if (watched != null && watched.dur > 0) {
                EdgeProgress(watched.pos.toFloat() / watched.dur, Modifier.align(Alignment.BottomCenter))
            }
        }
        Spacer(Modifier.height(6.dp))
        if (!LocalPosterCaptions.current) {
            // (8.90) TV Films and Series rows: no lines under the poster (the panel above names it).
        } else if (LocalCardDetails.current) {
            // Sidebar look: title, then group on the left and rating on the right.
            Text(ch.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = captionSide(ch.name), textAlign = captionAlign(ch.name))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ch.group, fontFamily = Sans, fontSize = 11.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), textAlign = captionAlign(ch.group))
                ratingLabel(ch.rating)?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Amber, maxLines = 1)
                }
            }
        } else {
            Text(ch.name, style = MaterialTheme.typography.bodySmall, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = captionSide(ch.name), textAlign = captionAlign(ch.name))
            ratingLabel(ch.rating)?.let {
                Text(it, fontFamily = Sans, fontSize = 11.sp, color = Amber)
            }
        }
    }
}

/** Live channel tile: logo on ink, red LIVE mark, what's on and how far in. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ChannelCard(
    ch: Channel,
    current: Program?,
    now: Long,
    onClick: () -> Unit,
    width: Dp? = 200.dp,
    onLongClick: (() -> Unit)? = null,
    /** In a row of its own group (Live TV's rows): no LIVE mark, no group name under it. */
    plain: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    val row = LocalRow.current
    val tap = LocalCardTap.current
    Column((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).oneNode(ch.name)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .comeBackHere(row, ch.id)
                .spotlights(ch)
                .cardFocus(shape)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Ink3, Ink2)))
                .combinedClickable(onClick = { tap?.invoke(row, ch.id); onClick() }, onLongClick = onLongClick),
        ) {
            // No logo, or its link doesn't load: the name.
            LogoOr(ch.shownLogo, ch.name, ContentScale.Fit, Modifier.align(Alignment.Center).fillMaxSize(0.58f)) {
                Text(
                    ch.name,
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = Paper,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
            if (!plain) {
                Row(Modifier.align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiveDot(6.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("LIVE", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = Paper)
                }
            }
            // (11.1) A narrow tile has no room for it beside the logo: there it follows the name, as in the lists.
            if (!plain) ch.tidyQuality?.let { CardBadge(it, Amber, Modifier.align(Alignment.TopEnd).padding(7.dp)) }
            if (current != null) {
                val length = (current.stop - current.start).coerceAtLeast(1L).toFloat()
                EdgeProgress((now - current.start) / length, Modifier.align(Alignment.BottomCenter))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ch.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (plain) ch.tidyQuality?.let { Text(it, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Amber, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp)) }
        }
        Text(
            // (A plain card is narrow: what's on, without the time left, which its line under the logo shows.)
            current?.let { p -> if (plain) p.title else "${p.title}  ·  ${minutesLeft(p, now)}" } ?: if (plain) "" else app.falak.player.data.GroupFolders.plain(ch.group),
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A match in the sports hub (8.34): its channel's logo, LIVE or its start time, the match and the
 * channel (and how many more carry it).
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun MatchCard(
    m: app.falak.player.data.Sports.Match,
    now: Long,
    reminded: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    width: Dp = 220.dp,
    /** In place of "LIVE" (8.44, films on now: "1 h 20 min left"). */
    label: String? = null,
) {
    val ch = m.channels.first()
    val shape = RoundedCornerShape(8.dp)
    val row = LocalRow.current
    val tap = LocalCardTap.current
    val id = "match:" + m.title + "|" + m.start
    val live = m.live(now)
    Column(Modifier.width(width).oneNode(m.title)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .comeBackHere(row, id)
                .spotlights(ch)
                .cardFocus(shape)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Ink3, Ink2)))
                .combinedClickable(onClick = { tap?.invoke(row, id); matchOpened = id to ch.id; onClick() }, onLongClick = onLongClick),
        ) {
            LogoOr(ch.shownLogo, ch.name, ContentScale.Fit, Modifier.align(Alignment.Center).fillMaxSize(0.5f)) {
                Text(
                    // (12.5) A channel named after the match: only the rest of its name ("PPV 02"), the match is under the card.
                    if (m.fromName && m.beside.isNotEmpty()) m.beside else ch.name,
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = Paper,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
            Row(Modifier.align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (label != null) {
                    CardBadge(label, Paper)
                } else if (live) {
                    LiveDot(6.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("LIVE", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = Paper)
                } else {
                    CardBadge(hourMinute(m.start), Paper)
                }
            }
            if (reminded && !live) CardBadge("Reminder on", Amber, Modifier.align(Alignment.TopEnd).padding(7.dp))
            if (live) {
                val length = (m.stop - m.start).coerceAtLeast(1L).toFloat()
                EdgeProgress((now - m.start) / length, Modifier.align(Alignment.BottomCenter))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(m.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            ch.name + if (m.channels.size > 1) "  ·  +${m.channels.size - 1} more" else "",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "21:30" (or "9:30 PM", as the device shows times). */
@Composable
fun hourMinute(ms: Long): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return app.falak.player.data.AppDates.time(context).format(java.util.Date(ms))
}

/** A collection of films (8.34): the first film's poster, the collection's name and how many films. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun CollectionCard(c: app.falak.player.data.Collections.Collection, onClick: () -> Unit, /** Null: as wide as its place (a grid). */ width: Dp? = 120.dp) {
    val shape = RoundedCornerShape(8.dp)
    val row = LocalRow.current
    val tap = LocalCardTap.current
    val first = c.films.first()
    val id = "collection:" + c.name
    Column((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).oneNode(c.name)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .comeBackHere(row, id)
                .spotlights(first)
                .cardFocus(shape)
                .clip(shape)
                .background(Ink3)
                .combinedClickable(onClick = { tap?.invoke(row, id); onClick() }),
        ) {
            LogoOr(first.logo, c.name, ContentScale.Crop, Modifier.fillMaxSize()) {
                Text(
                    c.name,
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                )
            }
            CardBadge("${c.films.size} films", Paper, Modifier.align(Alignment.TopStart).padding(7.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(c.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun minutesLeft(p: Program, now: Long): String {
    val m = ((p.stop - now) / 60_000).coerceAtLeast(0)
    return if (m >= 60) "${m / 60}h ${m % 60}m left" else "${m}m left"
}

/**
 * (12.2) A row on a phone or a tablet runs to the edges of the screen (the page's margin is inside it): its last card was cut
 * off [side] before the edge, as if something stood there.
 */
internal fun Modifier.toEdges(side: Dp): Modifier = if (side <= 0.dp) this else layout { measurable, constraints ->
    val px = side.roundToPx()
    val p = measurable.measure(if (constraints.hasBoundedWidth) constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * px) else constraints)
    layout((p.width - 2 * px).coerceIn(constraints.minWidth, constraints.maxWidth), p.height) { p.place(-px, 0) }
}

/** How far [toEdges] goes: the page's margin where there is touch, nothing on a TV. */
@Composable
internal fun rowEdge(): Dp = if (isTv()) 0.dp else 16.dp

/** A titled horizontal shelf. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Shelf(
    title: String,
    onSeeAll: (() -> Unit)? = null,
    /** What the row is known by (its place, coming back to a card) when its title isn't that. */
    key: String = title,
    count: String? = null,
    /** The row's channels, when it is a row of channels (see [LocalRowChannels]). */
    channels: List<Channel>? = null,
    /** (11.6) A group behind the PIN: a lock before its name. */
    locked: Boolean = false,
    /** (12.0) TV: how tall "See all" is at the end of the row (as its cards; null: the row has a tile of its own). */
    seeAllHeight: Dp? = 180.dp,
    content: LazyListScope.() -> Unit,
) {
    // (12.0, the owner: "the remote moves oddly in films and series, goes to odd places"; found on the TV emulator) Up from
    // any card of a row went to "See all" at the far right, the only thing above it on the page, and the next Up came down
    // on a card at the right, row after row. On a TV it is the last thing in the row now; Up and Down go from row to row.
    val tv = isTv()
    val scroller = LocalHomeScroller.current
    // On Home, Films and Series the row keeps its place while the page is away.
    val rowState = LocalRowStates.current?.invoke(key) ?: androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.fillMaxWidth().pinToTop().padding(top = 22.dp)) {
        SectionHeader(title, onSeeAll.takeIf { !tv }, count, row = key, locked = locked)
        // The page itself scrolls whole rows into place (see HomeScroller); the row keeps the
        // normal sideways behaviour.
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides (scroller?.inner ?: LocalBringIntoViewSpec.current),
            LocalRow provides key,
            LocalRowChannels provides channels,
        ) {
            val edge = rowEdge()
            LazyRow(
                Modifier.toEdges(edge),
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp + edge, vertical = 10.dp),
            ) {
                content()
                if (tv && onSeeAll != null && seeAllHeight != null) {
                    item(key = SEE_ALL) { SeeAllTile(key, seeAllHeight, onSeeAll) }
                }
            }
        }
    }
}

/** (12.0) TV: the end of a row, everything that is in it. */
@Composable
private fun SeeAllTile(row: String, height: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.width(120.dp).height(height).comeBackHere(row, SEE_ALL).cardFocus(shape).clip(shape).background(Ink2).border(1.dp, Hairline, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("See all  →", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper, maxLines = 1, softWrap = false) }
}

/**
 * TV Home scrolling: a row that takes focus slides to the top of the screen, and the slideshow
 * shows whole when it takes focus, so nothing is ever left half on screen.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class HomeScroller(
    val state: LazyListState,
    val scope: kotlinx.coroutines.CoroutineScope,
    /** The normal bring-into-view behaviour, restored inside rows. */
    val inner: BringIntoViewSpec,
) {
    var viewport: LayoutCoordinates? = null

    /** Used by the page list: never scroll by itself, rows place themselves instead. */
    val manual = object : BringIntoViewSpec {
        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
    }

    private var pinning: Job? = null

    /**
     * Scrolls the page so the row in [target] starts at the top of the screen. A row the remote
     * brings in from off screen is only laid out in the frame after it takes focus, so it is
     * measured then; measuring it at once found nothing and left the page stuck on the slideshow.
     */
    fun pin(target: Array<LayoutCoordinates?>) {
        pinning?.cancel()
        pinning = scope.launch {
            // (12.0, seen on the TV emulator: after nine quick presses the row with the remote was left under the edge of the
            // screen, and the next one too.) The glide can be cut off by the list's own answer to the focus, and a row only
            // just made isn't in its place yet: looked at again until the row is where it belongs, or the page is at its end.
            var tries = 0
            var there = 0
            while (tries++ < 12 && there < 2) {
                withFrameNanos { }
                val me = target[0]
                val port = viewport
                if (me == null || port == null || !me.isAttached || !port.isAttached) continue
                val delta = port.localPositionOf(me, Offset.Zero).y
                if (kotlin.math.abs(delta) <= 1f) {
                    there++
                    continue
                }
                there = 0
                try {
                    // A quick, even glide (8.48): the default spring took longer to settle on TV boxes.
                    val moved = state.animateScrollBy(delta, androidx.compose.animation.core.tween(PIN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    if (kotlin.math.abs(moved) < 1f) return@launch
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // (Another row took the remote: that one's turn. Another scroll came in: once more.)
                    coroutineContext.ensureActive()
                }
            }
        }
    }
}

val LocalHomeScroller = staticCompositionLocalOf<HomeScroller?> { null }

/**
 * Scroll only as far as needed to show what the remote is on (8.54). On a TV (FEATURE_LEANBACK) Compose's
 * own default instead moves it to 30% of the list (its PivotBringIntoViewSpec); screen tests don't count as a
 * TV there, so only a TV or its emulator shows the difference.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
val PlainScroll: BringIntoViewSpec = object : BringIntoViewSpec {}

/** How long a row takes to slide to the top (TV). */
internal const val PIN_MS = 240

/** Scrolls the page so this element's top sits at the top of the screen when it gains focus. */
@Composable
fun Modifier.pinToTop(): Modifier {
    val scroller = LocalHomeScroller.current ?: return this
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        // (8.86) onPlaced, not onGloballyPositioned: the coordinates are only kept, read when the row takes the
        // focus; onGloballyPositioned made Compose work out every row's place on the screen at every frame of a
        // scroll (AndroidComposeView.recalculateWindowPosition in the owner's report).
        .onPlaced { holder[0] = it }
        .onFocusChanged { st -> if (st.hasFocus) scroller.pin(holder) }
}

/** (10.4, the owner) A name that starts in Arabic (or another right-to-left script) reads from the right: its caption
 *  under a poster stands at the right edge, as the name's own reading order (the app itself stays left to right). */
internal fun startsRightToLeft(text: String): Boolean {
    for (c in text) {
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
        }
    }
    return false
}

private fun captionSide(name: String): Modifier = if (startsRightToLeft(name)) Modifier.fillMaxWidth() else Modifier

private fun captionAlign(name: String): androidx.compose.ui.text.style.TextAlign =
    if (startsRightToLeft(name)) androidx.compose.ui.text.style.TextAlign.Right else androidx.compose.ui.text.style.TextAlign.Unspecified
