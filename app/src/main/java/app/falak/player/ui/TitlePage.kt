package app.falak.player.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * A film's page and a series' page (8.19), in the look of Home, Films and Series: the title's
 * picture behind the page (the same drawing as there, MarqueeBackdrop), its name in the big serif
 * over it, then the buttons and the story.
 *  - TV: the picture fills the screen and stays put (a poster alone: a wide slice of it on the
 *    right); the words keep to the left of it.
 *  - A phone held upright: the poster edge to edge at the top, the name over its lower part; it
 *    fades as the page scrolls.
 *  - Tablets and phones on their side: wide art across the top, or the poster standing on the right.
 */

/** How a title's page is laid out on this screen. */
internal class TitleStageInfo(
    val tv: Boolean,
    val portrait: Boolean,
    /** How tall the picture is. */
    val art: Dp,
    /** TV: back to the top of the page, so the name shows again when the remote comes back to the buttons. */
    val toTop: () -> Unit = {},
    /** (12.0) A tablet on its side: the title has the left half, something else the right one. */
    val half: Boolean = false,
)

/** The picture of a film or a series behind its page, the page over it, and Back at the top left. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun TitleStage(
    wide: String?,
    poster: String?,
    name: String,
    /** The page's list: where the picture scrolls with the page, it fades as the list moves. */
    list: LazyListState,
    onBack: () -> Unit,
    /** Back on a dark round of its own, so it reads over the words that scroll under it (10.8, Stremio's titles). */
    disc: Boolean = false,
    /** (12.0) The picture behind the left part only, this much of the width (the series page of a tablet on its side). */
    left: Float = 1f,
    content: @Composable (TitleStageInfo) -> Unit,
) {
    val tv = isTv()
    val page = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // (12.2) A tablet held upright: the wide picture whole across the top and the words under it, as on a phone; a poster
        // alone at the right of the words, no longer behind the episodes.
        val upright = !tv && left == 1f && maxWidth >= 600.dp && maxHeight > maxWidth
        val portrait = !tv && maxWidth < 600.dp && maxHeight > maxWidth || upright && !wide.isNullOrBlank()
        val art = when {
            tv -> maxHeight
            upright -> if (wide.isNullOrBlank()) maxHeight * 0.44f else minOf(maxHeight * 0.45f, maxWidth * 0.64f)
            portrait -> minOf(maxHeight * 0.52f, maxWidth * 1.25f)
            left < 1f -> maxHeight * 0.62f
            else -> maxHeight * 0.8f
        }
        MarqueeBackdrop(
            backdrop = wide?.takeIf { it.isNotBlank() },
            poster = poster?.takeIf { it.isNotBlank() },
            name = name,
            list = list,
            mode = when {
                // (12.2) Beside its episodes: the wide picture whole across the top; the poster fills it only when there is no other.
                !upright && portrait || (left < 1f && wide.isNullOrBlank()) -> ArtMode.PORTRAIT
                tv -> ArtMode.BAND
                else -> ArtMode.POSTER
            },
            scrolls = !tv,
            full = tv,
            modifier = Modifier.fillMaxWidth(left).height(art),
        )
        // (8.54) Seen on the TV emulator: Compose on a TV moves what the remote is on to 30% of the list's
        // height, so Play (inside the page's first item) scrolled the name and kicker off the top. Here the
        // page moves only as far as it must.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides PlainScroll,
        ) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            // (12.0) A group of its own: Down from Back or Search goes into it (below).
            // (Left or Right past the last button stays there: it went up to Search.)
            Box(
                Modifier.fillMaxSize().focusRequester(page).focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                }.focusGroup(),
            ) { content(
                TitleStageInfo(tv, portrait, art, toTop = {
                    if (list.firstVisibleItemIndex != 0 || list.firstVisibleItemScrollOffset != 0) {
                        scope.launch { list.animateScrollToItem(0) }
                    }
                }, half = left < 1f),
            ) }
        }
        // (Over the page, so it is there however far the page has scrolled.)
        // (11.4) The page's name slid along under the arrow. A TV has them at the top of the page only (its remote has a
        // Back key); a phone has the arrow on a round of its own once the page has moved.
        // (12.0, the owner: "the remote stays stuck at the top and doesn't come down"; the emulator: Up from Play lands on
        // Search, and Down did nothing there.) Compose looks for what is below by whole lists first, and the page's list
        // starts above these two (they stand on it), so it never counted as below. Down goes into the page by hand.
        val down = Modifier.onPreviewKeyEvent { e ->
            e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && runCatching { page.requestFocus() }.isSuccess
        }
        val atTop by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 24 } }
        if (!tv || atTop) IconButton(onClick = onBack, modifier = down.padding(start = pageMargin() - 12.dp, top = 6.dp).then(if (!tv && (disc || !atTop)) Modifier.background(Ink.copy(alpha = 0.6f), CircleShape) else Modifier)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper)
        }
        // The search of everything, opposite Back (8.48).
        if (!tv || atTop) SearchAnywhereButton(down.align(Alignment.TopEnd).padding(end = pageMargin() - 12.dp, top = 6.dp))
    }
}

/**
 * The top of a title's page: what it is, its name, a line about it, its story and its buttons.
 * On a TV the story comes before the buttons (as on Home); on a phone the buttons come first, in
 * reach of the thumb, and the story is whole.
 */
@Composable
internal fun TitleHead(
    stage: TitleStageInfo,
    kicker: String,
    name: String,
    meta: String,
    genre: String?,
    plot: String?,
    /** Its name as a picture (10.8, Stremio's titles); the name in words where there is none, or it doesn't load. */
    logo: String = "",
    buttons: @Composable () -> Unit,
) {
    val names: @Composable () -> Unit = {
        Kicker(kicker)
        Spacer(Modifier.height(6.dp))
        LogoOr(
            logo, name, androidx.compose.ui.layout.ContentScale.Fit,
            Modifier.height(if (stage.tv) 84.dp else 72.dp).widthIn(max = 340.dp),
            alignment = Alignment.BottomStart,
        ) {
            // (12.2) A long name in smaller letters, so its own page shows it whole (a TV cut it after two lines).
            val long = name.length > 38
            Text(
                name,
                fontFamily = Serif,
                fontWeight = FontWeight.Bold,
                fontSize = if (stage.tv) (if (long) 30.sp else 40.sp) else if (stage.portrait) (if (long) 26.sp else 30.sp) else if (long) 27.sp else 32.sp,
                lineHeight = if (stage.tv) (if (long) 36.sp else 46.sp) else if (stage.portrait) (if (long) 31.sp else 35.sp) else if (long) 33.sp else 38.sp,
                color = Paper,
                maxLines = if (stage.tv && !long) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (meta.isNotEmpty()) {
            Text(meta, style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
        if (!genre.isNullOrBlank()) {
            Text(genre, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
    val story: @Composable () -> Unit = {
        if (!plot.isNullOrBlank()) {
            Text(
                plot,
                style = MaterialTheme.typography.bodyLarge,
                color = if (stage.portrait) Paper else Muted,
                // A TV has no way to open a cut-off story: room for a long one, the rows still in reach.
                maxLines = if (stage.tv) 6 else if (stage.portrait) Int.MAX_VALUE else 8,
                overflow = TextOverflow.Ellipsis,
                // Readable line length on wide screens.
                modifier = Modifier.widthIn(max = 760.dp),
            )
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = pageMargin())) {
        if (stage.portrait) {
            // The name over the lower part of the poster.
            Box(Modifier.fillMaxWidth().height(stage.art - 4.dp)) {
                Column(Modifier.align(Alignment.BottomStart)) { names() }
            }
            Spacer(Modifier.height(16.dp))
            buttons()
            Spacer(Modifier.height(18.dp))
            story()
        } else {
            // Clear of Back; the words keep to the left of the picture.
            Spacer(Modifier.height(if (stage.tv) 60.dp else if (stage.half) stage.art * 0.42f else 56.dp))
            Column(Modifier.fillMaxWidth(if (stage.tv) 0.56f else if (stage.half) 1f else 0.6f)) {
                names()
                if (!plot.isNullOrBlank()) Spacer(Modifier.height(12.dp))
                story()
            }
            Spacer(Modifier.height(18.dp))
            // (8.54, seen on the TV emulator) Back up to the buttons from the rows below: the whole head again.
            Column(Modifier.onFocusChanged { if (stage.tv && it.hasFocus) stage.toTop() }) { buttons() }
        }
    }
}
