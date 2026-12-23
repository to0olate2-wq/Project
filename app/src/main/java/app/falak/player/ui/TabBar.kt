package app.falak.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.falak.player.R
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GroupFolders
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.isDividerName
import app.falak.player.record.RecState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.repo
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.focus.focusRestorer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import java.util.Date

/** Screen tests: "Arrange tab bar" open over the page (phones). */
internal var arrangeBarForTest by mutableStateOf(false)

/** Sports from the menu: the lists open with the day's matches over them. */
internal fun LibraryViewModel.openSports() {
    if (screen != Screen.LIBRARY) screen = Screen.LIBRARY
    sportsAsked = true
}

// ---------------------------------------------------------------------------------------------------------------
// The phone bar's tabs, yours to arrange (every look)
// ---------------------------------------------------------------------------------------------------------------

/** The tabs a phone's bar can hold ("Arrange tab bar"). */
internal object BarTabs {
    const val HOME = "home"
    const val LIVE = "live"
    const val SERIES = "series"
    const val MOVIES = "movies"
    const val MORE = "more"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val GUIDE = "guide"
    const val SPORTS = "sports"
    const val RECORDINGS = "recordings"
    const val DOWNLOADS = "downloads"
    const val FAVORITES = "favorites"

    val ALL = listOf(HOME, LIVE, SERIES, MOVIES, MORE, SETTINGS, SEARCH, GUIDE, SPORTS, RECORDINGS, DOWNLOADS, FAVORITES)

    /** A phone's bar holds five. */
    const val MAX = 5

    /** (8.76) Every look's phone bar can be arranged: known tabs once each, the look's own when nothing was saved,
     *  More always there (it reaches the rest). */
    fun of(saved: List<String>, look: String, max: Int = maxFor(look)): List<String> {
        val known = saved.filter { it in ALL }.distinct().ifEmpty { defaultFor(look) }
        return if (MORE in known) known.take(max).let { if (MORE in it) it else it.dropLast(1) + MORE } else known.take(max - 1) + MORE
    }

    /** (10.3, the owner: the same bar and menu in every look) every look reads Cinema's arrangement and order now;
     *  `classicTabs` / `classicMenu` are left unread (older versions still write them). */
    fun lookOf(@Suppress("UNUSED_PARAMETER") appLook: String): String = "cinema"

    /** Each look's bar as it comes (Classic's as before 8.76: the TV guide after Live TV, six tabs). */
    fun defaultFor(look: String): List<String> = when (look) {
        "classic" -> listOf(HOME, LIVE, GUIDE, MOVIES, SERIES, MORE)
        else -> listOf(HOME, LIVE, MOVIES, SERIES, MORE)
    }

    /**
     * (11.3) [bar] is the tabs on show, just moved, added to or taken from. Those of [whole] that can't show now
     * (Downloads with no download) go back to their places, so they come back later; the ones that don't fit leave.
     */
    fun withAway(whole: List<String>, bar: List<String>, max: Int, usable: (String) -> Boolean): List<String> {
        val away = whole.filter { !usable(it) && it !in bar }
        val out = bar.toMutableList()
        for (tab in away.take((max - bar.size).coerceAtLeast(0))) out.add(minOf(whole.indexOf(tab), out.size), tab)
        return out
    }

    /** Classic's flat bar holds six (64 dp each), the others five. */
    fun maxFor(look: String): Int = if (look == "classic") 6 else MAX

    /** The most a phone's bar holds at this width, (10.4, the owner) up to seven: each tab needs 48 dp beside the
     *  bar's 16 dp margins (five on a 320 dp phone, six from 360 dp, seven from 411 dp). */
    fun maxForWidth(widthDp: Int): Int = ((widthDp - 32 - 12) / 48).coerceIn(MAX, MOST)

    const val MOST = 7

    fun saved(s: app.falak.player.data.Settings, look: String): List<String> = when (look) {
        "classic" -> s.classicTabs
        else -> s.cinemaTabs
    }

    fun save(s: app.falak.player.data.Settings, look: String, tabs: List<String>): app.falak.player.data.Settings {
        val kept = if (tabs == defaultFor(look)) emptyList() else tabs
        return when (look) {
            "classic" -> s.copy(classicTabs = kept)
            else -> s.copy(cinemaTabs = kept)
        }
    }

    fun label(tab: String): String = when (tab) {
        HOME -> "Home"
        LIVE -> "Live"
        SERIES -> "Series"
        MOVIES -> "Films"
        MORE -> "More"
        SETTINGS -> "Settings"
        SEARCH -> "Search"
        GUIDE -> "TV guide"
        SPORTS -> "Sports"
        RECORDINGS -> "Recordings"
        DOWNLOADS -> "Downloads"
        FAVORITES -> "Favorites"
        else -> tab
    }

    fun section(tab: String): Section? = when (tab) {
        HOME -> Section.HOME
        LIVE -> Section.LIVE
        SERIES -> Section.SERIES
        MOVIES -> Section.MOVIES
        FAVORITES -> Section.FAVORITES
        else -> null
    }
}

@Composable
internal fun barTabIcon(tab: String): Painter = when (tab) {
    BarTabs.HOME -> painterResource(R.drawable.ic_nav_home)
    BarTabs.LIVE -> painterResource(R.drawable.ic_nav_live)
    BarTabs.SERIES -> painterResource(R.drawable.ic_nav_series)
    BarTabs.MOVIES -> painterResource(R.drawable.ic_nav_films)
    BarTabs.FAVORITES -> painterResource(R.drawable.ic_nav_favorites)
    BarTabs.SEARCH -> painterResource(R.drawable.ic_nav_search)
    BarTabs.GUIDE -> painterResource(R.drawable.ic_nav_guide)
    BarTabs.SPORTS -> painterResource(R.drawable.ic_nav_sports)
    BarTabs.RECORDINGS -> painterResource(R.drawable.ic_pl_record)
    BarTabs.DOWNLOADS -> rememberVectorPainter(downloadIcon())
    BarTabs.SETTINGS -> rememberVectorPainter(Icons.Outlined.Settings)
    else -> rememberVectorPainter(moreDotsIcon())
}

/** Three dots in a row (More), as a vector so it tints like the others. */
private fun moreDotsIcon(): androidx.compose.ui.graphics.vector.ImageVector =
    androidx.compose.ui.graphics.vector.ImageVector.Builder("more", 24.dp, 24.dp, 24f, 24f).apply {
        for (x in listOf(5f, 12f, 19f)) {
            addPath(
                androidx.compose.ui.graphics.vector.addPathNodes("M${x - 1.8f},12 a1.8,1.8 0 1,0 3.6,0 a1.8,1.8 0 1,0 -3.6,0 Z"),
                fill = androidx.compose.ui.graphics.SolidColor(Color.White),
            )
        }
    }.build()

/** Whether a tab can show here (a section the playlist has, Live TV for the guide and recordings…). */
@Composable
internal fun rememberUsableTabs(vm: LibraryViewModel, state: AppState): (String) -> Boolean {
    val sections = rememberSections(vm, state)
    val hasLive = vm.index.live.isNotEmpty()
    val kids = vm.kidsActive
    val hasDownloads = !kids && rememberDownloads().isNotEmpty()
    return { tab ->
        when (tab) {
            BarTabs.GUIDE -> hasLive
            BarTabs.SPORTS, BarTabs.RECORDINGS -> hasLive && !kids
            BarTabs.DOWNLOADS -> hasDownloads
            BarTabs.SETTINGS -> !kids
            else -> BarTabs.section(tab)?.let { it in sections } ?: true
        }
    }
}

/** What a tab opens. */
internal fun LibraryViewModel.openTab(tab: String) {
    when (tab) {
        BarTabs.MORE -> openFromMenu(Screen.MORE)
        BarTabs.SETTINGS -> openFromMenu(Screen.SETTINGS)
        BarTabs.SEARCH -> openSearch()
        BarTabs.GUIDE -> openFromMenu(Screen.GUIDE)
        BarTabs.SPORTS -> openSports()
        BarTabs.RECORDINGS -> openFromMenu(Screen.RECORDINGS)
        BarTabs.DOWNLOADS -> openFromMenu(Screen.DOWNLOADS)
        else -> BarTabs.section(tab)?.let { openSection(it) }
    }
}

/**
 * "Arrange tab bar" (the owner's picture): the bar as it is (drag a tab sideways to move it, down to take it out),
 * the tabs not in the bar (tap one to add it), and Restore defaults. More always stays: it reaches everything else.
 */
@Composable
fun ArrangeBarDialog(vm: LibraryViewModel, state: AppState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val usable = rememberUsableTabs(vm, state)
    // (8.76) The bar of the look in use (each look keeps its own).
    val look = BarTabs.lookOf(state.settings.appLook)
    val max = barTabsRoom()
    val whole = BarTabs.of(BarTabs.saved(state.settings, look), look, max)
    val bar = whole.filter(usable)
    val rest = BarTabs.ALL.filter { it !in bar && usable(it) }
    fun save(tabs: List<String>) = vm.updateSettings { BarTabs.save(it, look, BarTabs.withAway(whole, tabs, max, usable)) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF20262B), Color(0xFF3A2C24), Color(0xFF1C1A1A))))
                // (11.3: a phone on its side hasn't the height for all of it.)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                Box(
                    Modifier.size(44.dp).align(Alignment.CenterStart).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Text("Arrange tab bar", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.height(28.dp))
            ArrangeHeading("TAB BAR")
            // The bar: each tab can be dragged sideways (to move) or down (to take it out).
            BoxWithConstraints(Modifier.fillMaxWidth().zIndex(1f)) {
                val slot = (maxWidth - 16.dp) / max
                val slotPx = with(androidx.compose.ui.platform.LocalDensity.current) { slot.toPx() }
                val downPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        // (Not clipped: a tab dragged down follows the finger out of the bar.)
                        .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                        .border(1.dp, Color(0xFF8FC1FF).copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    bar.forEachIndexed { i, tab ->
                        var dx by remember(tab, bar) { mutableStateOf(0f) }
                        var dy by remember(tab, bar) { mutableStateOf(0f) }
                        var lifted by remember(tab, bar) { mutableStateOf(false) }
                        Column(
                            Modifier
                                .width(slot)
                                .fillMaxHeight()
                                .androidxGraphics(dx, dy, lifted)
                                .pointerInputDrag(
                                    key = tab to bar,
                                    onStart = { lifted = true },
                                    onDrag = { x, y -> dx += x; dy += y },
                                    onEnd = {
                                        lifted = false
                                        if (dy > downPx && tab != BarTabs.MORE) {
                                            save(bar - tab)
                                        } else {
                                            val to = (i + Math.round(dx / slotPx)).coerceIn(0, bar.size - 1)
                                            if (to != i) save(bar.toMutableList().apply { add(to, removeAt(i)) })
                                        }
                                        dx = 0f
                                        dy = 0f
                                    },
                                )
                                .clickable {
                                    // A tap: take it out (More stays).
                                    if (tab == BarTabs.MORE) {
                                        Toast.makeText(context, "More stays: it reaches everything else", Toast.LENGTH_SHORT).show()
                                    } else {
                                        save(bar - tab)
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(barTabIcon(tab), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(4.dp))
                            // (10.4) Seven slots on a phone: smaller names so "TV guide" and "Favorites" fit whole.
                            Text(
                                BarTabs.label(tab), fontFamily = Sans, fontWeight = FontWeight.Medium,
                                fontSize = if (max >= 7) 10.sp else if (max == 6) 11.sp else 12.sp,
                                color = Color.White, maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            ArrangeHeading("NOT IN THE BAR")
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (rest.isEmpty()) {
                    Text("Every tab is in the bar.", fontFamily = Sans, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
                }
                rest.forEach { tab ->
                    Row(
                        Modifier
                            .height(48.dp)
                            .focusRing(RoundedCornerShape(50))
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .clickable {
                                if (bar.size >= max) {
                                    Toast.makeText(context, "The bar holds $max: take one out first", Toast.LENGTH_SHORT).show()
                                } else {
                                    save(bar.filter { it != BarTabs.MORE } + tab + BarTabs.MORE)
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(barTabIcon(tab), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(BarTabs.label(tab), fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Drag an item to move it. Drag it down (or tap it) to remove it from the bar. Tap one below to add it. More always stays.",
                fontFamily = Sans,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Color.White.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .focusRing(RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable { vm.updateSettings { BarTabs.save(it, look, BarTabs.defaultFor(look)) } },
                contentAlignment = Alignment.Center,
            ) {
                Text("Restore defaults", fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White)
            }
        }
    }
}

@Composable
private fun ArrangeHeading(text: String) {
    Text(text, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
}

/** The dragged tab follows the finger, a little bigger. */
private fun Modifier.androidxGraphics(dx: Float, dy: Float, lifted: Boolean): Modifier = this.graphicsLayer {
    translationX = dx
    translationY = dy.coerceAtLeast(0f)
    val s = if (lifted) 1.1f else 1f
    scaleX = s
    scaleY = s
    alpha = if (lifted) 0.9f else 1f
}

/** A long press, then a drag ([onDrag] gets each step), then [onEnd]. */
private fun Modifier.pointerInputDrag(key: Any, onStart: () -> Unit, onDrag: (Float, Float) -> Unit, onEnd: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { onStart() },
                onDrag = { change, amount ->
                    change.consume()
                    onDrag(amount.x, amount.y)
                },
                onDragEnd = onEnd,
                onDragCancel = onEnd,
            )
        },
    )
