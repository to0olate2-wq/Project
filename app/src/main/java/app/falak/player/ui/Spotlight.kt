package app.falak.player.ui

import androidx.compose.runtime.remember
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.VodInfo
import app.falak.player.data.Watch
import kotlinx.coroutines.delay

/*
 * TV: the top of Home, Films and Series shows the card the remote is on ([CinemaPanel]; 8.14's Spotlight look,
 * removed in 9.7, started it). A channel: what's on now, how long is left and what's next. A film or series: its
 * rating, year and story, with its picture behind (see MarqueeStage). Before the remote is on a card, the page's
 * featured titles take turns there.
 */

/** TV: cards tell the page which one the remote is on (null: the page has no spotlight). */
val LocalSpotlight = staticCompositionLocalOf<((Channel, List<Channel>?) -> Unit)?> { null }

/** A card that shows in the spotlight while the remote is on it. */
@Composable
fun Modifier.spotlights(ch: Channel): Modifier {
    val spot = LocalSpotlight.current ?: return this
    // (8.65) with its row, so the panel's Watch goes on in that row, not the channel's group.
    val row = LocalRowChannels.current
    return this.onFocusChanged { if (it.isFocused) spot(ch, row) }
}

/**
 * (8.91, the owner: the three looks' buttons and rows should sit in the same places) The top block of Home, Films and
 * Series on a TV is this tall in every look (Cinema's panel, Classic's channel watched last), with its
 * buttons, 44 dp, at its foot ([HOME_BUTTONS_BOTTOM] up): so the buttons and the first row are on the same lines.
 */
val HOME_HEAD = 212.dp
val HOME_BUTTONS_BOTTOM = 6.dp
val CINEMA_PANEL = HOME_HEAD
internal val LIVE_PANEL = 190.dp

/**
 * The Cinema look, TV: what the spotlight says about [ch] (the card the remote is on, or the
 * featured title before it is on one), in bigger letters over the full-screen picture, with
 * buttons for it: press Up from a row to reach them. The card itself still opens with OK.
 */
@Composable
fun CinemaPanel(
    vm: LibraryViewModel,
    ch: Channel?,
    /** Play (a film or a channel), or open a series' episodes. */
    onPrimary: (Channel) -> Unit,
    /** The remote is on the panel's buttons. */
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Live TV's front page (11.4): less tall, so the first row of channels is whole under it, with its names and programmes. */
    short: Boolean = false,
    /** (12.1, Glass) How far [ch] was watched: "Continue", and Resume with how long is left. */
    watch: Watch? = null,
) {
    val epg by vm.epg.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val tap = LocalCardTap.current
    val back = LocalReturnFocus.current?.row == HERO_ROW
    Column(modifier.fillMaxWidth().height((if (short) LIVE_PANEL else CINEMA_PANEL).withText()).onFocusChanged { onFocus(it.hasFocus) }) {
        Box(Modifier.fillMaxWidth(0.58f).weight(1f).padding(start = 4.dp, top = 6.dp)) {
            if (ch != null) {
                AnimatedContent(
                    targetState = ch,
                    contentKey = { it.id },
                    transitionSpec = { fadeIn(tween(160)).togetherWith(fadeOut(tween(90))) },
                    label = "cinemaPanel",
                ) { item ->
                    if (item.kind == Kind.LIVE) {
                        LiveSpot(item, epg[item.epgKey], now)
                    } else {
                        TitleSpot(item, vm.heroInfo[item.id], watch.takeIf { item.id == ch.id })
                    }
                }
            }
        }
        if (ch != null) {
            // In the playlist (not something only remembered from Continue watching): it has a page and can go on a list.
            val known = vm.index.byId.containsKey(ch.id)
            // 8.55 (the owner picked "C"): Play keeps its word (white since 11.2), the others are round glass icons.
            // (12.0) From the menu or from the rows the remote comes onto Play, not onto whichever button is straight under it
            // (the heart, under "Films").
            val main = remember { FocusRequester() }
            Row(
                Modifier.padding(start = 4.dp, bottom = HOME_BUTTONS_BOTTOM).focusProperties {
                    onEnter = { if (requestedFocusDirection == FocusDirection.Down || requestedFocusDirection == FocusDirection.Up) main.requestFocus() }
                }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                PaperButton(
                    when {
                        ch.kind == Kind.LIVE -> "Watch"
                        ch.isSeriesFolder -> "Episodes"
                        startedOf(watch) -> resumeWords(watch).orEmpty()
                        else -> "Play"
                    },
                    Icons.Filled.PlayArrow,
                    Modifier.focusRequester(main).comeBackHere(HERO_ROW, ch.id, also = back),
                ) {
                    tap?.invoke(HERO_ROW, ch.id)
                    onPrimary(ch)
                }
                if (known && ch.kind == Kind.MOVIE) {
                    GlassButton(null, Icons.Outlined.Info, label = "More info") {
                        tap?.invoke(HERO_ROW, ch.id)
                        vm.openDetails(ch)
                    }
                }
                if (known) GlassButton(null, Icons.Filled.FavoriteBorder, label = "My list") { vm.listSheetFor = ch }
            }
        }
    }
}

@Composable
private fun LiveSpot(ch: Channel, guide: List<Program>?, now: Long) {
    val current = Epg.current(guide, now)
    val next = Epg.next(guide, now)
    val time = rememberTimeFormat()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot(6.dp)
            Spacer(Modifier.width(7.dp))
            Kicker(if (current != null) "Live now" else "Live TV")
            ch.tidyQuality?.let {
                Spacer(Modifier.width(10.dp))
                CardBadge(it, Amber)
            }
        }
        Spacer(Modifier.height(6.dp))
        SpotTitle(current?.title?.takeIf { it.isNotBlank() } ?: ch.name)
        Spacer(Modifier.height(4.dp))
        SpotLine(
            if (current != null) {
                "${ch.name}   ·   ${time.format(java.util.Date(current.start))} – ${time.format(java.util.Date(current.stop))}   ·   ${minutesLeft(current, now)}"
            } else {
                app.falak.player.data.GroupFolders.plain(ch.group).ifBlank { " " }
            },
        )
        if (current != null) {
            val length = (current.stop - current.start).coerceAtLeast(1L).toFloat()
            Spacer(Modifier.height(9.dp))
            Box(Modifier.width(280.dp).height(3.dp).clip(RoundedCornerShape(4.dp)).background(Paper.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(((now - current.start) / length).coerceIn(0f, 1f)).height(3.dp).background(Signal))
            }
        }
        val under = when {
            next != null && next.title.isNotBlank() -> "Next   ·   ${time.format(java.util.Date(next.start))}   ${next.title}"
            current != null && current.desc.isNotBlank() -> current.desc
            else -> null
        }
        if (under != null) {
            Spacer(Modifier.height(9.dp))
            Text(under, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TitleSpot(ch: Channel, details: VodInfo?, watch: Watch? = null) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Kicker(
                when {
                    startedOf(watch) -> "Continue"
                    ch.isNew() && ch.kind == Kind.SERIES -> "New series"
                    ch.isNew() -> "New film"
                    ch.kind == Kind.SERIES -> "Series"
                    else -> "Film"
                },
            )
            qualityTag(ch)?.let {
                Spacer(Modifier.width(10.dp))
                CardBadge(it, Paper)
            }
        }
        Spacer(Modifier.height(6.dp))
        SpotTitle(ch.name)
        val meta = listOfNotNull(
            ratingLabel(details?.rating?.takeIf { it.isNotBlank() } ?: ch.rating),
            details?.year?.takeIf { it.isNotBlank() }?.take(4),
            (details?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',') ?: app.falak.player.data.GroupFolders.plain(ch.group).takeIf { it.isNotBlank() }),
            details?.duration?.takeIf { it.isNotBlank() },
            ch.info.takeIf { it.isNotBlank() },
        ).joinToString("   ·   ")
        Spacer(Modifier.height(4.dp))
        SpotLine(meta.ifEmpty { " " })
        if (watch != null && startedOf(watch)) {
            Box(Modifier.padding(top = 9.dp).width(280.dp).height(3.dp).thinProgress(watch.pos.toFloat() / watch.dur, Signal))
        }
        details?.plot?.takeIf { it.isNotBlank() }?.let { plot ->
            Spacer(Modifier.height(6.dp))
            Text(plot, fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SpotTitle(text: String) {
    Text(
        text,
        fontFamily = Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        color = Paper,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SpotLine(text: String) {
    Text(text, fontFamily = Sans, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
