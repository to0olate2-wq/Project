@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.falak.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.data.ADULT_GROUP
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.data.mine
import app.falak.player.data.Watch
import app.falak.player.data.progressKey
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay

/*
 * Home, Films and Series, Marquee style: the featured title's picture across the top of the page
 * (behind the bars too), its name, rating and story with Play and More info; then rows of what to
 * watch. Films and Series: continue, the playlist's top ten, what's new, favorites and the
 * provider's groups, each with "See all"; picking a group (or "All") opens its full grid as before.
 * Home's rows are in HomeScreen.
 */

/** The page area the picture is drawn in: its height, where its top is on screen (px), and
 * whether there is room for the picture (TV, tablets, phones on their side). */
class MarqueeStageInfo(
    val height: Dp, val wide: Boolean, val portraitArt: Dp,
    /** (12.3) A place taller than a wide picture is (a tablet held upright): how far down the whole picture goes; else 0. */
    val whole: Dp,
    val top: () -> Float,
)

/** How far under a whole picture its title's words go: kind, name in two lines, rating, two lines of story, the buttons. */
private val HERO_WORDS = 232.dp

val LocalMarqueeStage = staticCompositionLocalOf<MarqueeStageInfo?> { null }

/**
 * How much of the page the picture covers: most of a TV, a little more of a short screen. Home's
 * is shorter, so the row under it (Continue watching) is in view at once.
 */
private fun marqueeFraction(height: Dp, section: Section? = null, portrait: Boolean = false, tv: Boolean = false): Float = when {
    // A phone held upright: the picture takes the top of the page, the Up next row still in view under it.
    portrait -> 0.68f
    // TV: the whole screen, behind the menu and the panel.
    tv -> 1f
    // A phone on its side (8.38): less picture, so the first row shows under it.
    height < 480.dp -> 0.7f
    // (12.0: Films and Series on a tablet too: "Up next" was cut under a picture that tall.)
    section == Section.HOME || height >= 640.dp -> 0.6f
    else -> 0.74f
}

/**
 * The titles a page features: new ones with a picture, else any with one; never from hidden,
 * locked or adult groups. Home: new films and series; Films or Series: new ones of that kind.
 */
@Composable
fun rememberMarqueeFeatured(vm: LibraryViewModel, section: Section, excluded: Set<String>): List<Channel> {
    val index = vm.index
    // (12.1) Glass: Home starts with what you were watching.
    val watching = vm.homeHero?.takeIf { section == Section.HOME && isGlass() && it.group !in excluded }
    if (watching != null) return remember(watching) { listOf(watching) }
    return remember(index, excluded, section) {
        fun shows(ch: Channel) = ch.logo.isNotBlank() && (excluded.isEmpty() || ch.group !in excluded) && !ADULT_GROUP.containsMatchIn(ch.group)
        when (section) {
            Section.HOME -> (index.newMovies.filter(::shows).take(4) + index.newSeries.filter(::shows).take(2))
                .ifEmpty { (index.movies.asSequence() + index.series.asSequence()).filter(::shows).take(5).toList() }
            Section.MOVIES, Section.SERIES -> {
                val kind = if (section == Section.MOVIES) Kind.MOVIE else Kind.SERIES
                val new = if (kind == Kind.MOVIE) index.newMovies else index.newSeries
                new.filter(::shows).take(6).ifEmpty { index.ofKind(kind).asSequence().filter(::shows).take(6).toList() }
            }
            else -> emptyList()
        }
    }
}

/** Which of [featured] is on show now. */
private fun marqueeSlot(vm: LibraryViewModel, section: Section, featured: List<Channel>): Int =
    if (featured.isEmpty()) 0 else (vm.marqueeIndex[section] ?: 0).mod(featured.size)

/**
 * A page (bars included) that can have the featured picture behind its top: the picture is drawn
 * first, and [content] over it. [landing] is the page showing it, when one is open (Home, or the
 * Films or Series front page: no group picked, nothing searched), else null.
 */
@Composable
fun MarqueeStage(
    vm: LibraryViewModel,
    landing: Section?,
    excluded: Set<String>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val top = remember { floatArrayOf(0f) }
    val tv = isTv()
    BoxWithConstraints(modifier.onGloballyPositioned { top[0] = it.positionInRoot().y }) {
        val height = maxHeight
        // TV, tablets and phones on their side: a wide picture; a phone held upright: its poster, edge to edge.
        val wide = tv || maxWidth >= 640.dp
        // A phone held upright: never taller than the poster shown across the width can fill (very tall screens).
        val portraitArt = minOf(height * marqueeFraction(height, portrait = true), maxWidth * 1.55f)
        val upright = !tv && wide && maxWidth < height * marqueeFraction(height, landing) * 1.7f
        val whole = if (upright) maxWidth * 9f / 16f else 0.dp
        val info = remember(height, wide, portraitArt, whole) { MarqueeStageInfo(height, wide, portraitArt, whole) { top[0] } }
        if (landing != null) {
            MarqueeBackdropFor(
                vm, landing, excluded, portrait = !wide,
                modifier = Modifier.fillMaxWidth().height(if (wide) height * marqueeFraction(height, landing, tv = tv) else portraitArt),
            )
        }
        CompositionLocalProvider(LocalMarqueeStage provides info) { content() }
    }
}

/** How long the remote rests on a card before the picture behind the page follows it (TV, 8.82). */
internal const val ART_REST_MS = 350L

/**
 * How long the remote rests on a card before the panel above the rows shows it (TV, 8.83): passing quickly along a
 * row no longer lays out a new name and story for every card (the owner's box: a third of the frames late on Films).
 */
internal const val PANEL_REST_MS = 180L

/** [value] once it has stayed the same for [ms] (at once the first time, and under the screen tests). */
@Composable
internal fun <T> rememberRested(value: T, ms: Long = ART_REST_MS): T {
    var shown by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != shown) {
            if (android.os.Build.FINGERPRINT != "robolectric") kotlinx.coroutines.delay(ms)
            shown = value
        }
    }
    return shown
}

/** What the picture behind the top of a page is drawn from (it cross-fades when any of it changes). */
private data class ArtKey(val wide: String?, val tall: String?, val mode: ArtMode, val name: String)

/** How the picture behind the top of a page is drawn. */
internal enum class ArtMode {
    /** Wide art filling the width; with a poster only, the poster standing on the right. */
    POSTER,

    /** TV: with a poster only, a wide slice of it on the right. */
    BAND,

    /** A phone held upright: the poster, edge to edge. */
    PORTRAIT,

    /** A channel: its logo on a tile on the right. */
    LOGO,
}

/** The picture of the title the page is showing (TV: of the card the remote is on). */
@Composable
private fun MarqueeBackdropFor(vm: LibraryViewModel, section: Section, excluded: Set<String>, portrait: Boolean, modifier: Modifier) {
    val tv = isTv()
    val featured = rememberMarqueeFeatured(vm, section, excluded)
    val target = (if (tv) vm.spotlight[section] else null) ?: featured.getOrNull(marqueeSlot(vm, section, featured)) ?: return
    // (8.82) TV: the picture follows the card once the remote rests there. It followed every card passed over, and
    // each change cross-faded two pictures over the whole screen: the owner's box drew a third of the frames late
    // on Films and Series while moving along a row (Home in Classic, which has no picture behind it, was smooth).
    val item = if (tv) rememberRested(target) else target
    MarqueeBackdrop(
        backdrop = vm.heroArt[item.id]?.takeIf { it.isNotBlank() },
        poster = item.logo.ifBlank { null },
        name = item.name,
        list = vm.marqueeStateFor(section),
        mode = when {
            item.kind == Kind.LIVE -> ArtMode.LOGO
            portrait -> ArtMode.PORTRAIT
            tv -> ArtMode.BAND
            else -> ArtMode.POSTER
        },
        // TV: the spotlight stays put, so its picture does too.
        scrolls = !tv,
        full = tv,
        middle = portrait,
        modifier = modifier,
    )
}

/**
 * The picture behind the top of the page (see [ArtMode]). Where the featured title scrolls with
 * the page ([scrolls]), it fades as the page scrolls past it ([list]).
 */
@Composable
internal fun MarqueeBackdrop(
    backdrop: String?,
    poster: String?,
    /** A channel's name, for its tile when it has no logo (or its link doesn't load). */
    name: String,
    list: androidx.compose.foundation.lazy.LazyListState,
    mode: ArtMode,
    scrolls: Boolean,
    /** The Cinema look on a TV: the picture covers the whole screen, the rows over its lower part. */
    full: Boolean = false,
    /** (12.1) A channel's logo in the middle of the page's width (a phone held upright), not at its right. */
    middle: Boolean = false,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val ground = Ink
    BoxWithConstraints(modifier) {
        val h = maxHeight
        val w = maxWidth
        // (12.2) A place taller than a wide picture is (a tablet held upright): the picture whole across the top, the
        // words under it. (Only with a wide picture; a poster alone stands at the right, beside the words.)
        val stands = mode == ArtMode.POSTER && !full && !backdrop.isNullOrBlank() && w < h * 1.7f
        val fadePx = with(LocalDensity.current) { (h * 0.7f).toPx() }.coerceAtLeast(1f)
        // Where the picture starts fading into the page (a channel's tile sits whole above it).
        val fadeFrom = when (mode) {
            ArtMode.LOGO -> 0.64f
            ArtMode.PORTRAIT -> 0.5f
            // (12.2, the owner, on a tablet: "the film's picture doesn't show whole") The poster ended below where the
            // fade began, so its lower half was lost: now it ends above it. A wide picture fades by itself (WholeArt).
            ArtMode.POSTER -> if (full) 0.45f else 0.86f
            else -> 0.45f
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Read while drawing: scrolling only redraws the picture.
                    alpha = when {
                        !scrolls -> 1f
                        list.firstVisibleItemIndex > 0 -> 0f
                        else -> (1f - list.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
                    }
                    // (12.6) A TV: the picture is the whole screen and the page behind it one colour, so that colour is laid over its
                    // lower part: the same to look at, without a layer as large as the screen made afresh at every frame of a change.
                    if (!full) compositingStrategy = CompositingStrategy.Offscreen
                }
                // The lower part fades out into the page (whatever is behind it), with no edge.
                .drawWithContent {
                    drawContent()
                    if (full) drawRect(Brush.verticalGradient(fadeFrom to Color.Transparent, 1f to ground))
                    else drawRect(Brush.verticalGradient(fadeFrom to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            ArtChange(ArtKey(backdrop, poster, mode, name)) { (wide, tall, m, title) ->
                Box(Modifier.fillMaxSize()) {
                    // Decoded very small, so only its colours show (not smears of its lettering).
                    val wash = remember(tall) {
                        tall?.takeIf { it.isNotBlank() }?.let { ImageRequest.Builder(context).data(it).size(6, 9).memoryCacheKey("$it#tint").build() }
                    }
                    when {
                        m == ArtMode.LOGO -> {
                            // Logos are small and often see-through: on a tile, clear of the bar above it.
                            Box(
                                Modifier
                                    .align(if (middle) Alignment.TopCenter else Alignment.TopEnd)
                                    .padding(top = if (middle) 104.dp else 74.dp, end = if (middle) 0.dp else 40.dp)
                                    .height(if (middle) 146.dp else 118.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Ink3),
                            ) {
                                LogoOr(tall.orEmpty(), null, ContentScale.Fit, Modifier.align(Alignment.Center).fillMaxSize(0.62f)) {
                                    Text(
                                        title,
                                        fontFamily = Serif,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 20.sp,
                                        lineHeight = 25.sp,
                                        color = Paper,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.Center).padding(14.dp),
                                    )
                                }
                            }
                        }
                        // (A little down from its top: a poster's faces are rarely at the very top.)
                        m == ArtMode.PORTRAIT && !tall.isNullOrBlank() -> AsyncImage(
                            model = tall,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(0f, -0.5f),
                            modifier = Modifier.fillMaxSize(),
                        )
                        !wide.isNullOrBlank() && m == ArtMode.POSTER && !full -> WholeArt(wide, w, h)
                        !wide.isNullOrBlank() -> AsyncImage(
                            model = wide,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = if (m == ArtMode.PORTRAIT) Alignment.Center else Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize(),
                        )
                        !tall.isNullOrBlank() && m == ArtMode.BAND -> {
                            // A poster only: a soft wash of it, and a wide slice of it on the right,
                            // fading in from the left so it has no edge.
                            AsyncImage(model = wash, contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.5f, modifier = Modifier.fillMaxSize())
                            AsyncImage(
                                model = tall,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alignment = BiasAlignment(0f, -0.5f),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.5f)
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Color.Black), blendMode = BlendMode.DstIn)
                                    },
                            )
                        }
                        !tall.isNullOrBlank() -> {
                            // A poster only: a soft wash of it, and the whole poster sharp on the right.
                            AsyncImage(model = wash, contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.5f, modifier = Modifier.fillMaxSize())
                            AsyncImage(
                                model = tall,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = h * 0.2f, end = 48.dp)
                                    // (12.2) A tall place (a tablet held upright): it ends over the words, which ran across its foot.
                                    .height(h * (if (w < h * 1.5f) 0.47f else 0.62f))
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
            }
            if (mode == ArtMode.PORTRAIT) {
                // Dark at the top for the bar, and under the name and buttons.
                Box(Modifier.fillMaxSize().background(barShade(0.12f, 0.24f)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.22f to Color.Transparent, 0.62f to Ink.copy(alpha = 0.94f))))
            } else if (stands) {
                Box(Modifier.fillMaxSize().background(barShade(0.12f, 0.24f)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.42f to Color.Transparent, 0.86f to Ink.copy(alpha = 0.94f))))
            } else {
                // Dark on the left for the words, and at the top for the bars.
                // (11.1) By day the words are dark, so the pale side reaches past the last button.
                Box(
                    Modifier.fillMaxSize().background(
                        if (LocalPalette.current.dark) Brush.horizontalGradient(0f to Ink.copy(alpha = 0.96f), 0.36f to Ink.copy(alpha = 0.78f), 0.66f to Color.Transparent)
                        else Brush.horizontalGradient(0f to Ink.copy(alpha = 0.96f), 0.48f to Ink.copy(alpha = 0.8f), 0.74f to Color.Transparent),
                    ),
                )
                Box(Modifier.fillMaxSize().background(barShade(0.16f, 0.32f)))
                // Darker where the rows are, so their names and cards read well over any picture.
                if (full) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 0.78f to Ink.copy(alpha = 0.9f))))
            }
        }
    }
}

/**
 * (12.6) From one picture to the next: the new one comes in over the one before, which stays as it is under it. A cross-fade
 * drew both see-through, each on a layer of its own as large as the picture, at every frame for 0.45 s: on a TV at rest
 * that was nearly all of Home's work.
 */
@Composable
private fun ArtChange(key: ArtKey, content: @Composable (ArtKey) -> Unit) {
    var under by remember { mutableStateOf<ArtKey?>(null) }
    var over by remember { mutableStateOf(key) }
    val seen = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(key) {
        if (key == over) return@LaunchedEffect
        under = over
        over = key
        seen.snapTo(0f)
        seen.animateTo(1f, tween(ART_CHANGE_MS))
        under = null
    }
    // (A logo or a poster on its wash doesn't cover what is under it: that one goes as this one comes.)
    val covers = !over.wide.isNullOrBlank() && over.mode != ArtMode.LOGO || over.mode == ArtMode.PORTRAIT
    for (k in listOfNotNull(under, over)) androidx.compose.runtime.key(k) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = if (k == over) seen.value else if (covers) 1f else 1f - seen.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) { content(k) }
    }
}

private const val ART_CHANGE_MS = 300

/**
 * (12.2) Tablets and phones on their side: a wide picture shown whole, never cut to the shape of its place. In a wide
 * place it stands at the right, as tall as the place, its left edge fading under the words; in a tall one across the top.
 */
@Composable
private fun BoxScope.WholeArt(url: String, width: Dp, height: Dp) {
    // Its own shape once it is here (nearly all are 16:9).
    var shape by remember(url) { mutableFloatStateOf(16f / 9f) }
    val w = minOf(width, height * shape)
    val beside = w < width
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { s ->
            val size = s.painter.intrinsicSize
            if (size.isSpecified && size.width > 0f && size.height > 0f) shape = (size.width / size.height).coerceIn(1.2f, 2.4f)
        },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .size(w, w / shape)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (beside) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color.Black), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0.7f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    )
}

/**
 * (11.1) Under the bar along the top: the page's own colour, so the bar's names and the time read over any picture
 * (dark words over a dark picture by day were hard to read), kept to [bar] of the height and gone by [end].
 */
@Composable
@ReadOnlyComposable
private fun barShade(bar: Float, end: Float): Brush {
    val day = !LocalPalette.current.dark
    return Brush.verticalGradient(0f to Ink.copy(alpha = if (day) 0.9f else 0.68f), bar to Ink.copy(alpha = if (day) 0.7f else 0.4f), end to Color.Transparent)
}

/**
 * The films' collections found in their names (8.34), never with one from a locked, hidden or adult group.
 * (8.49) Worked out away from the screen: finding the collections cleans every film's name, which
 * froze a TV box for 8 s and more on a big playlist when it ran here.
 */
@Composable
internal fun rememberCollections(vm: LibraryViewModel, excluded: Set<String>, most: Int): List<app.falak.player.data.Collections.Collection> {
    val index = vm.index
    val list by keptState(vm, "collections|$most|" + excluded.hashCode(), emptyList<app.falak.player.data.Collections.Collection>(), index, excluded, most) {
        BackgroundPass.settle()
        value = kotlinx.coroutines.withContext(BackgroundPass.dispatcher) {
            index.collections.filter { c -> c.films.none { it.group in excluded || ADULT_GROUP.containsMatchIn(it.group) } }.take(most)
        }
    }
    return list
}

/** The Films or Series page (no group chosen, nothing searched). */
@Composable
fun MarqueeBrowse(
    vm: LibraryViewModel,
    state: AppState,
    section: Section,
    groups: Map<String, List<Channel>>,
    excluded: Set<String>,
    locked: Set<String>,
    onOpen: (List<Channel>, Channel) -> Unit,
    onPlay: (List<Channel>, Channel) -> Unit,
    onGroup: (String?) -> Unit,
    onGroupOptions: (String) -> Unit,
) {
    val kind = section.kind ?: return
    val p = vm.playlist ?: return
    val index = vm.index
    val me = state.mine(p.id)
    val films = kind == Kind.MOVIE
    fun ok(ch: Channel) = excluded.isEmpty() || ch.group !in excluded

    val newOfKind = remember(index, excluded, kind) { (if (films) index.newMovies else index.newSeries).filter(::ok) }
    val featured = rememberMarqueeFeatured(vm, section, excluded)
    val repo = LocalContext.current.repo
    val continueOfKind = remember(state.progress, index, me, excluded, kind) {
        unfinished(state.progress, index, me, excluded, kind) { id, kept -> repo.watchUrl(p, id, kept) }.map { it.first }
    }
    val top = remember(index, excluded, kind) { index.trending.filter { it.kind == kind && ok(it) }.take(10) }
    val favIds = state.favorites[me].orEmpty()
    val favOfKind = remember(favIds, index, excluded, kind) { favIds.mapNotNull { index.byId[it] }.filter { it.kind == kind && ok(it) } }
    // A row for each of the provider's first groups (never locked or adult ones: those open
    // from the chips, with the PIN where there is one).
    val groupRows = remember(groups, locked) {
        groups.entries.asSequence()
            .filter { it.key !in locked && it.value.isNotEmpty() && !ADULT_GROUP.containsMatchIn(it.key) }
            .take(14)
            .map { it.key to it.value.take(24) }
            .toList()
    }
    // 8.34: popular now, "Because you watched", and (films) the collections found in the names.
    val popular = rememberPopular(vm, kind, excluded)
    val because = rememberBecause(vm, state, me, kind, excluded)
    val collections = if (films) rememberCollections(vm, excluded, 30) else emptyList()
    val allCount by keptState(vm, "allCount|$films", 0, groups, index) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            app.falak.player.data.Versions.oneEach(groups.values.flatten(), index.titleKeys).size
        }
    }
    LaunchedEffect(featured, continueOfKind) { vm.loadHeroArt((if (films) featured else emptyList()) + continueOfKind) }
    val watched = { ch: Channel -> state.progress[progressKey(me, ch.id)] }
    val sheet: (Channel) -> Unit = { ch -> vm.listSheetFor = ch }

    val tv = isTv()
    // (12.1) Glass: what you were watching, then what's new, then the Top 10 (the owner's order); a phone's groups are the
    // tabs over the page (LibraryScreen), a TV's its first line.
    val glass = isGlass()
    val continueRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (continueOfKind.isNotEmpty()) {
            item(key = "continue") {
                Box(Modifier.padding(top = if (tv) 10.dp else 16.dp)) {
                    ContinueRow(
                        continueOfKind, vm.heroArt, state.progress, me,
                        title = if (glass) "Continue watching" else UP_NEXT,
                        width = upNextWidth(tv),
                        onRemove = { vm.removeFromContinue(it) },
                    ) { ch -> onPlay(listOf(ch), ch) }
                }
            }
        }
    }
    val topRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (top.size >= 3) {
            item(key = "top") {
                RankShelf(if (films) "Top 10 films on your playlist" else "Top 10 series on your playlist", top, watched, { ch -> onOpen(top, ch) }, sheet)
            }
        }
    }
    val popularRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (popular.isNotEmpty()) {
            item(key = "popular") {
                Shelf(if (films) "Popular films now" else "Popular series now") {
                    items(popular, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { onOpen(popular, ch) }, onLongClick = { sheet(ch) }) }
                }
            }
        }
    }
    val becauseRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (because != null) {
            item(key = "because") {
                val (src, list) = because
                Shelf(becauseTitle(src), key = "because") {
                    items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { onOpen(list, ch) }, onLongClick = { sheet(ch) }) }
                }
            }
        }
    }
    val collectionsRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (collections.isNotEmpty()) {
            item(key = "collections") {
                Shelf("Collections") {
                    items(collections, key = { "c:" + it.name }) { c ->
                        CollectionCard(c, onClick = {
                            vm.sort = Sort.DEFAULT
                            onGroup(COLLECTION_FILTER + c.name)
                        })
                    }
                }
            }
        }
    }
    val newRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (newOfKind.isNotEmpty()) {
            item(key = "new") {
                Shelf(if (films) "New films" else "New series", onSeeAll = { vm.sort = Sort.NEWEST; onGroup(null) }) {
                    items(newOfKind, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { onOpen(newOfKind, ch) }, onLongClick = { sheet(ch) }) }
                }
            }
        }
    }
    val favRow: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (favOfKind.isNotEmpty()) {
            item(key = "fav") {
                Shelf(if (films) "Your favorite films" else "Your favorite series") {
                    items(favOfKind, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { onOpen(favOfKind, ch) }, onLongClick = { sheet(ch) }) }
                }
            }
        }
    }
    MarqueePage(vm, section, featured, onPlay, hero = tv || !glass) {
        if (glass && tv) item(key = "groups") {
            val tabs = remember(groups, locked, films) {
                glassTabs(listOf(GlassTab(FOR_YOU, "For you"), GlassTab(ALL_FILTER, if (films) "All films" else "All series")), groups.keys, emptyList(), locked, null, { it }, most = 60)
            }
            GlassTabs(
                tabs, FOR_YOU, onAll = null,
                onPick = { g -> if (g == ALL_FILTER) onGroup(null) else if (g != FOR_YOU) onGroup(g) },
                onOptions = { g -> if (g != ALL_FILTER && g != FOR_YOU) onGroupOptions(g) },
                modifier = Modifier.pinToTop(), side = 0.dp, comeBack = true,
            )
        } else if (!glass) item(key = "groups") {
            GroupPicker(
                all = if (films) "All films" else "All series",
                // (Each film once, as the list of them all shows them.)
                total = allCount,
                groups = groups,
                locked = locked,
                onGroup = onGroup,
                onOptions = onGroupOptions,
            )
        }
        if (glass) {
            continueRow()
            newRow()
            topRow()
            popularRow()
            becauseRow()
            favRow()
            collectionsRow()
        } else {
            continueRow()
            topRow()
            popularRow()
            becauseRow()
            collectionsRow()
            newRow()
            favRow()
        }
        items(groupRows, key = { "g:" + it.first }) { (name, list) ->
            Shelf(name, onSeeAll = { onGroup(name) }) {
                items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { onOpen(list, ch) }, onLongClick = { sheet(ch) }) }
            }
        }
    }
}

/**
 * The page under a featured picture (drawn by the page frame, see [MarqueeStage]), then [rows].
 * TV: the spotlight (the card the remote is on, see Spotlight.kt) stays at the top and the rows
 * move under it, each sliding to the top as the remote reaches it. A tablet or a phone on its
 * side: the featured title over its picture, scrolling with the rows. A phone held upright: the
 * same over its poster, edge to edge.
 */
@Composable
fun MarqueePage(
    vm: LibraryViewModel,
    section: Section,
    featured: List<Channel>,
    onPlay: (List<Channel>, Channel) -> Unit,
    /** Off for Live TV: no picture and no featured title on the page (a TV still names it at the top). */
    hero: Boolean = true,
    /** TV, Live TV (11.4): what is at the top right, beside the words about the channel: its picture. (Channel, the remote is on the page.) */
    beside: (@Composable (Channel, Boolean, Modifier) -> Unit)? = null,
    /** (12.1, Glass) How far a title was watched: what was started says "Resume" and how long is left. */
    watch: ((Channel) -> Watch?)? = null,
    rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val tv = isTv()
    val listState = vm.marqueeStateFor(section)
    val scope = rememberCoroutineScope()
    val inheritedSpec = LocalBringIntoViewSpec.current
    val scroller = remember(listState, tv) { if (tv) HomeScroller(listState, scope, inheritedSpec) else null }
    val stage = LocalMarqueeStage.current
    val density = LocalDensity.current
    var myTop by remember { mutableFloatStateOf(-1f) }
    // The remote is on the featured title: it stays put (pressing OK plays what you're reading).
    var heroFocused by remember { mutableStateOf(false) }
    val onPrimary: (Channel) -> Unit = { ch ->
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            // A channel (the Cinema panel's Watch): with the row the remote is in (Favorites, Recently
            // watched…: 8.65), else its group, so the next and previous channel go on there.
            ch.kind == Kind.LIVE -> onPlay(
                vm.spotlightRow[section]?.takeIf { vm.spotlight[section]?.id == ch.id && it.any { c -> c.id == ch.id } }
                    ?: vm.index.groupsOf(Kind.LIVE)[ch.group]?.takeIf { l -> l.any { it.id == ch.id } } ?: listOf(ch),
                ch,
            )
            else -> onPlay(listOf(ch), ch)
        }
    }
    val returning = rememberReturning(vm, listState)
    val rowStates = remember(vm, section) { { key: String -> vm.rowState(section, key) } }
    val tapMemory = remember(vm) { { row: String?, id: String -> vm.lastCard = ReturnFocus(row, id) } }
    // TV: the card the remote is on shows in the spotlight.
    val spotter: ((Channel, List<Channel>?) -> Unit)? = remember(vm, section, tv) {
        if (tv) ({ ch: Channel, row: List<Channel>? ->
            vm.spotlight[section] = ch
            vm.spotlightRow[section] = row
        }) else null
    }

    // The remote is on this page (not in the menu along the top).
    var here by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().onFocusChanged { here = it.hasFocus }.onGloballyPositioned { myTop = it.positionInRoot().y }) {
        val wide = stage?.wide == true
        val current = marqueeSlot(vm, section, featured)
        val item = featured.getOrNull(current)
        val spot = if (tv) vm.spotlight[section] else null
        // A series' details are a bigger download (every episode), so only the one on show.
        LaunchedEffect(item?.id) { if (item != null && item.isSeriesFolder) vm.loadHeroArt(listOf(item), series = true) }
        // TV: the story and wide picture of the card the remote rests on, once it has stayed a moment.
        LaunchedEffect(spot?.id) {
            val ch = spot ?: return@LaunchedEffect
            delay(if (ch.isSeriesFolder) 900 else 500)
            vm.loadHeroArt(listOf(ch), series = ch.isSeriesFolder)
        }
        // (12.6) Home may start with the channel watched last: what's on it now, not its provider's group.
        val guide = if (!tv && item?.kind == Kind.LIVE) vm.epg.collectAsStateWithLifecycle().value[item.epgKey] else null
        val live = item?.takeIf { !tv && it.kind == Kind.LIVE }?.let { ch ->
            val now = System.currentTimeMillis()
            app.falak.player.data.Epg.current(guide, now)?.let { "${it.title}  ·  ${minutesLeft(it, now)}" }
                ?: app.falak.player.data.GroupFolders.plain(ch.group)
        }
        // The hero's height: from the top of this list down to where the picture fades out.
        val heroHeight = if (stage == null) 0.dp else {
            val offset = if (myTop < 0) 110.dp else with(density) { (myTop - stage.top()).toDp() }
            val art = if (wide) stage.height * marqueeFraction(stage.height, section) else stage.portraitArt
            // (12.3, the owner) A tablet held upright: the words start at the picture's foot, not at the foot of the place it
            // could fill, a black gap under it. One height for every title, so the rows don't move as the titles take turns.
            val reach = if (stage.whole > 0.dp) minOf(art, stage.whole + HERO_WORDS.withText()) else art
            (reach - offset).coerceAtLeast(200.dp)
        }
        if (item != null) {
            // A new title every 7 seconds while the featured one is in view: on a TV until the
            // remote is on a card, elsewhere unless its buttons have the focus.
            // (10.1) Read through derivedStateOf: the scroll position changes at every frame of a scroll.
            val heroInView by remember(tv, listState) { derivedStateOf { tv || listState.firstVisibleItemIndex == 0 } }
            // (12.6, the owner: lighter) Not in Glass: a page left alone stands still. Swiping and the dots still change it.
            val turns = !isGlass()
            LaunchedEffect(current, featured.size, heroInView, heroFocused, spot == null, turns) {
                if (turns && featured.size > 1 && heroInView && !heroFocused && spot == null) {
                    delay(7_000)
                    vm.marqueeIndex[section] = (current + 1) % featured.size
                }
            }
        }

        CompositionLocalProvider(
            LocalHomeScroller provides scroller,
            LocalBringIntoViewSpec provides (scroller?.manual ?: inheritedSpec),
            LocalRowStates provides rowStates,
            LocalCardTap provides tapMemory,
            LocalReturnFocus provides returning,
            LocalSpotlight provides spotter,
            // (8.90, the owner's smoothness check: most of the Films and Series pages' work was laying out the two
            // lines under each poster as new ones came in) TV, Films and Series: posters only; the panel above names
            // the one the remote is on, with its year, kind and rating.
            LocalPosterCaptions provides !(tv && (section == Section.MOVIES || section == Section.SERIES)),
        ) {
            if (tv) {
                // The card the remote rests on; the one it is on when the panel's buttons have the remote (so Play
                // never acts on a card passed a moment before).
                val rested = rememberRested(spot, PANEL_REST_MS)
                val panelSpot = if (heroFocused) spot else rested
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth()) {
                        val about = panelSpot ?: item
                        if (beside != null && about != null) beside(about, spot != null && here, Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp))
                        CinemaPanel(vm, about, onPrimary, onFocus = { heroFocused = it }, short = !hero, watch = about?.let { watch?.invoke(it) })
                    }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().onPlaced { scroller?.viewport = it },
                        state = listState,
                        contentPadding = PaddingValues(bottom = 40.dp),
                    ) {
                        rows()
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 40.dp),
                ) {
                    if (item != null && hero) {
                        item(key = "hero") {
                            if (wide) {
                                MarqueeHero(
                                    item = item,
                                    info = vm.heroInfo[item.id],
                                    count = featured.size,
                                    current = current,
                                    height = heroHeight,
                                    onPrimary = onPrimary,
                                    onDetails = { ch -> vm.openDetails(ch) },
                                    onFocus = { heroFocused = it },
                                    compact = section == Section.HOME && (stage?.height ?: 0.dp) >= 480.dp,
                                    onCurrent = { vm.marqueeIndex[section] = it },
                                    tight = (stage?.height ?: 0.dp) < 480.dp,
                                    // (Under a whole picture nothing stands at their right: a poster alone does.)
                                    across = (stage?.whole ?: 0.dp) > 0.dp && !vm.heroArt[item.id].isNullOrBlank(),
                                    watch = watch?.invoke(item),
                                    known = vm.index.byId.containsKey(item.id),
                                    live = live,
                                )
                            } else {
                                PhoneHero(
                                    item = item,
                                    info = vm.heroInfo[item.id],
                                    count = featured.size,
                                    current = current,
                                    height = heroHeight,
                                    onCurrent = { vm.marqueeIndex[section] = it },
                                    onPrimary = onPrimary,
                                    onDetails = { ch -> vm.openDetails(ch) },
                                    onList = { ch -> vm.listSheetFor = ch },
                                    watch = watch?.invoke(item),
                                    known = vm.index.byId.containsKey(item.id),
                                    live = live,
                                )
                            }
                        }
                    }
                    rows()
                }
            }
        }
    }
}

/**
 * TV: back from a film, its details or episodes, the remote goes back to the card picked
 * (only just set: an old one belongs to another visit). [listState]: the page's rows. (11.3: Classic's Home too.)
 */
@Composable
internal fun rememberReturning(
    vm: LibraryViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    /** The page's first row (Classic's Home: under its first screen, which never slides away to look for a card). */
    firstRow: Int = 0,
): ReturnFocus? {
    val tv = isTv()
    val returning = vm.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 }
    LaunchedEffect(vm.returnFocus) {
        val card = vm.returnFocus
        if (card != null) {
            // (10.9) Its row isn't on screen (the remote was held up and stopped as the page still moved): one row up
            // or down from there. (Not after the player: the small picture has the remote then.)
            val began = android.os.SystemClock.uptimeMillis()
            delay(700)
            val from = listState.firstVisibleItemIndex
            // (11.3) A key pressed meanwhile: the remote is on its way elsewhere, and the page stays with it.
            if (tv && from >= firstRow && NavKeys.lastAt <= began && MiniPlayerState.request.value == null && !vm.remoteLanded(card)) {
                for (i in listOf(from - 1, from + 1, from)) {
                    if (i !in firstRow until listState.layoutInfo.totalItemsCount) continue
                    listState.scrollToItem(i)
                    delay(300)
                    if (vm.remoteLanded(card) || NavKeys.lastAt > began) break
                }
            }
            delay(1_800)
            vm.returnFocus = null
        }
    }
    return returning
}

/**
 * A phone held upright: the featured title's name, story and buttons over the lower part of its
 * picture (the page frame draws it edge to edge, behind the top bar too). A new title every 7
 * seconds, or swipe sideways for the next or the one before.
 */
@Composable
private fun PhoneHero(
    item: Channel,
    info: app.falak.player.data.VodInfo?,
    count: Int,
    current: Int,
    height: Dp,
    onCurrent: (Int) -> Unit,
    onPrimary: (Channel) -> Unit,
    onDetails: (Channel) -> Unit,
    /** The Cinema look: a My list button too (the buttons then have no icons but Play's, to fit). */
    onList: ((Channel) -> Unit)? = null,
    /** (12.1, Glass) Started before: "Continue", how far it is, and Resume with how long is left. */
    watch: Watch? = null,
    /** It is in the playlist: it has a page and can go on a list (not an episode, or one only remembered). */
    known: Boolean = true,
    /** (12.6) A channel: what's on it now. */
    live: String? = null,
) {
    val swipe = with(LocalDensity.current) { 56.dp.toPx() }
    val shown by rememberUpdatedState(current)
    val change by rememberUpdatedState(onCurrent)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(count) {
                if (count > 1) {
                    var moved = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { moved = 0f },
                        onDragEnd = {
                            if (moved <= -swipe) {
                                change((shown + 1) % count)
                            } else if (moved >= swipe) {
                                change((shown - 1 + count) % count)
                            }
                        },
                    ) { _, dx -> moved += dx }
                }
            },
    ) {
        // 8.59 (the owner: phones' symmetry): everything in the middle, like the dots under it.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = item to info,
                transitionSpec = { fadeIn(tween(300)).togetherWith(fadeOut(tween(150))) },
                label = "phoneHeroText",
            ) { (ch, details) ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Kicker(
                            when {
                                startedOf(watch) -> "Continue"
                                ch.kind == Kind.LIVE -> "Last channel"
                                ch.isNew() && ch.isSeriesFolder -> "New series"
                                ch.isNew() -> "New film"
                                ch.isSeriesFolder -> "Series"
                                else -> "Film"
                            },
                        )
                        qualityTag(ch)?.let {
                            Spacer(Modifier.width(8.dp))
                            CardBadge(it, Paper)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        ch.name,
                        fontFamily = Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        color = Paper,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    val meta = live?.takeIf { ch.kind == Kind.LIVE } ?: listOfNotNull(
                        ratingLabel(details?.rating?.takeIf { it.isNotBlank() } ?: ch.rating),
                        details?.year?.takeIf { it.isNotBlank() }?.take(4),
                        (details?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',') ?: app.falak.player.data.GroupFolders.plain(ch.group).takeIf { it.isNotBlank() }),
                        details?.duration?.takeIf { it.isNotBlank() },
                    ).joinToString("  ·  ")
                    if (meta.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(meta, fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                    details?.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Spacer(Modifier.height(6.dp))
                        Text(plot, fontFamily = Sans, fontSize = 13.sp, lineHeight = 19.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
            if (watch != null && startedOf(watch)) {
                Box(Modifier.padding(top = 12.dp).width(200.dp).height(3.dp).thinProgress(watch.pos.toFloat() / watch.dur, Signal))
            }
            Spacer(Modifier.height(14.dp))
            // The buttons stay put while the titles change; they act on the one shown.
            // 8.56 (the owner picked "C" for phones): Play keeps its word (white since 11.2), the others are round glass icons.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(
                    // (A narrow phone has no room for how long is left beside the two round buttons: the line over them says how far.)
                    resumeWords(watch)?.let { if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) "Resume" else it }
                        ?: if (item.isSeriesFolder) "Episodes" else if (item.kind == Kind.LIVE) "Watch" else "Play",
                    Icons.Filled.PlayArrow,
                ) { onPrimary(item) }
                if (!item.isSeriesFolder && item.kind != Kind.LIVE && known) GlassButton(null, Icons.Outlined.Info, label = "More info") { onDetails(item) }
                if (onList != null && known) GlassButton(null, Icons.Filled.FavoriteBorder, label = "My list") { onList(item) }
            }
            if (count > 1) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(count) { i ->
                        Box(
                            Modifier
                                .width(if (i == current) 16.dp else 6.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (i == current) Paper else Paper.copy(alpha = 0.35f)),
                        )
                    }
                }
            }
        }
    }
}

/** The featured title over its picture: kicker, name, rating and story, Play and More info. */
@Composable
private fun MarqueeHero(
    item: Channel,
    info: app.falak.player.data.VodInfo?,
    count: Int,
    current: Int,
    height: Dp,
    onPrimary: (Channel) -> Unit,
    onDetails: (Channel) -> Unit,
    /** The remote is on the featured title's buttons (it stops changing meanwhile). */
    onFocus: (Boolean) -> Unit,
    /** Home: a shorter picture, so the name takes one line. */
    compact: Boolean = false,
    /** Touch screens (8.38): swipe sideways, or tap the arrows, for the next or the one before. */
    onCurrent: ((Int) -> Unit)? = null,
    /** A phone on its side (8.38): the name on one line, the story on one, less space between. */
    tight: Boolean = false,
    /** (12.3) The words take the page's width. */
    across: Boolean = false,
    /** (12.1, Glass) Started before: its button says Resume and how long is left. */
    watch: Watch? = null,
    known: Boolean = true,
    /** (12.6) A channel: what's on it now. */
    live: String? = null,
) {
    val tv = isTv()
    val tap = LocalCardTap.current
    // Back from it: the remote goes to Play again.
    val back = LocalReturnFocus.current?.row == HERO_ROW
    val swipe = with(LocalDensity.current) { 56.dp.toPx() }
    val shown by rememberUpdatedState(current)
    val change by rememberUpdatedState(onCurrent)
    val touch = !tv && onCurrent != null && count > 1
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .pinToTop()
            .onFocusChanged { onFocus(it.hasFocus) }
            .then(
                if (touch) {
                    Modifier.pointerInput(count) {
                        var moved = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { moved = 0f },
                            onDragEnd = {
                                if (moved <= -swipe) change?.invoke((shown + 1) % count)
                                else if (moved >= swipe) change?.invoke((shown - 1 + count) % count)
                            },
                        ) { _, dx -> moved += dx }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (tv) 0.54f else if (across) 1f else 0.6f).padding(start = 4.dp, bottom = if (tight) 10.dp else 16.dp)) {
            AnimatedContent(
                targetState = item to info,
                transitionSpec = { fadeIn(tween(if (tv) 200 else 350)).togetherWith(fadeOut(tween(150))) },
                label = "marqueeText",
            ) { (ch, details) ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Kicker(
                            when {
                                startedOf(watch) -> "Continue"
                                ch.kind == Kind.LIVE -> "Last channel"
                                ch.isNew() && ch.isSeriesFolder -> "New series"
                                ch.isNew() -> "New film"
                                ch.isSeriesFolder -> "Series"
                                else -> "Film"
                            },
                        )
                        qualityTag(ch)?.let {
                            Spacer(Modifier.width(10.dp))
                            CardBadge(it, Paper)
                        }
                    }
                    Spacer(Modifier.height(if (tight) 4.dp else 8.dp))
                    Text(
                        ch.name,
                        fontFamily = Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (tight) 26.sp else if (compact) 36.sp else if (tv) 44.sp else 32.sp,
                        lineHeight = if (tight) 30.sp else if (compact) 40.sp else if (tv) 48.sp else 36.sp,
                        color = Paper,
                        maxLines = if (tight || compact && tv) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = live?.takeIf { ch.kind == Kind.LIVE } ?: listOfNotNull(
                        ratingLabel(details?.rating?.takeIf { it.isNotBlank() } ?: ch.rating),
                        details?.year?.takeIf { it.isNotBlank() }?.take(4),
                        (details?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',') ?: app.falak.player.data.GroupFolders.plain(ch.group).takeIf { it.isNotBlank() }),
                        details?.duration?.takeIf { it.isNotBlank() },
                    ).joinToString("   ·   ")
                    if (meta.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(meta, fontFamily = Sans, fontSize = if (tv) 15.sp else 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    details?.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Spacer(Modifier.height(8.dp))
                        Text(plot, fontFamily = Sans, fontSize = if (tv) 15.sp else 13.sp, lineHeight = if (tv) 22.sp else 19.sp, color = Muted, maxLines = if (tight) 1 else 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(if (tight) 10.dp else 16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperButton(
                    resumeWords(watch) ?: if (item.isSeriesFolder) "Episodes" else if (item.kind == Kind.LIVE) "Watch" else "Play",
                    Icons.Filled.PlayArrow,
                    Modifier.comeBackHere(HERO_ROW, item.id, also = back),
                ) {
                    tap?.invoke(HERO_ROW, item.id)
                    onPrimary(item)
                }
                if (!item.isSeriesFolder && item.kind != Kind.LIVE && known) {
                    GhostButton("More info", Icons.Outlined.Info) {
                        tap?.invoke(HERO_ROW, item.id)
                        onDetails(item)
                    }
                }
            }
        }
        if (count > 1) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = if (touch) 0.dp else 8.dp, bottom = if (touch) 14.dp else 30.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Touch screens: the one before and the next, as buttons beside the dots.
                if (touch) HeroArrow(next = false) { change?.invoke((shown - 1 + count) % count) }
                repeat(count) { i ->
                    Box(
                        Modifier
                            .width(if (i == current) 22.dp else 10.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (i == current) Paper else Paper.copy(alpha = 0.35f)),
                    )
                }
                if (touch) HeroArrow(next = true) { change?.invoke((shown + 1) % count) }
            }
        }
    }
}

/** ‹ or › beside the featured title's dots (touch screens, 8.38): a 40 dp round button. */
@Composable
private fun HeroArrow(next: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Ink.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (next) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = if (next) "Next" else "Previous",
                tint = Paper,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** The Continue watching row's name. */
const val UP_NEXT = "Up next"

/** How wide the Continue watching ("Up next") cards are. */
fun upNextWidth(tv: Boolean): Dp = if (tv) 280.dp else 252.dp

/** The group chips' row, and the "All" chip in it, for coming back to the one picked (see [ReturnFocus]). */
const val GROUP_ROW = "\u0000groups"
const val ALL_CHIP = "\u0000all"

/** The featured title's buttons, for coming back to them (see [ReturnFocus]). */
const val HERO_ROW = "\u0000hero"

/** "All films" and the provider's groups as chips; a locked group asks for the PIN when picked. */
@Composable
private fun GroupPicker(
    all: String,
    total: Int,
    groups: Map<String, List<Channel>>,
    locked: Set<String>,
    onGroup: (String?) -> Unit,
    onOptions: (String) -> Unit,
) {
    val names = remember(groups) { groups.keys.toList() }
    val scroller = LocalHomeScroller.current
    val rowState = LocalRowStates.current?.invoke(GROUP_ROW) ?: androidx.compose.foundation.lazy.rememberLazyListState()
    CompositionLocalProvider(LocalBringIntoViewSpec provides (scroller?.inner ?: LocalBringIntoViewSpec.current)) {
        val edge = rowEdge()
        LazyRow(
            Modifier.toEdges(edge).fillMaxWidth().pinToTop().padding(top = 6.dp),
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp + edge, vertical = 4.dp),
        ) {
            item(key = "__all") {
                TagChip("$all · ${countLabel(total)}", false, modifier = Modifier.comeBackHere(GROUP_ROW, ALL_CHIP)) { onGroup(null) }
            }
            items(names, key = { "g:$it" }) { g ->
                TagChip(
                    g, false,
                    onLongClick = { onOptions(g) },
                    modifier = Modifier.comeBackHere(GROUP_ROW, g),
                    icon = if (g in locked) androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Lock) else null,
                ) { onGroup(g) }
            }
        }
    }
}

/** The playlist's top ten: big outlined numbers with the posters over their edge. */
@Composable
internal fun RankShelf(
    title: String,
    list: List<Channel>,
    watched: (Channel) -> app.falak.player.data.Watch?,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
) {
    val tv = isTv()
    val posterWidth = if (tv) 112.dp else 96.dp
    val numberSize = if (tv) 112.sp else 92.sp
    val stroke = with(LocalDensity.current) { 2.dp.toPx() }
    Shelf(title) {
        itemsIndexed(list, key = { _, ch -> ch.id }) { i, ch ->
            Row {
                // The number tucks under the poster's left edge.
                Box(
                    Modifier.height(posterWidth * 1.5f).layout { m, c ->
                        val pl = m.measure(c)
                        val tuck = 14.dp.roundToPx()
                        layout((pl.width - tuck).coerceAtLeast(0), pl.height) { pl.place(0, 0) }
                    },
                ) {
                    Text(
                        "${i + 1}",
                        style = TextStyle(
                            fontFamily = Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = numberSize,
                            lineHeight = numberSize,
                            color = Paper.copy(alpha = 0.55f),
                            drawStyle = Stroke(width = stroke),
                        ),
                        softWrap = false,
                        modifier = Modifier.align(Alignment.BottomStart).offset(y = numberSize.value.dp * 0.16f),
                    )
                }
                PosterCard(ch, watched(ch), onClick = { onOpen(ch) }, width = posterWidth, onLongClick = { onLongPress(ch) })
            }
        }
    }
}
