@file:OptIn(ExperimentalFoundationApi::class)

package app.falak.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.done
import app.falak.player.data.mine
import app.falak.player.data.Habits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.progressKey
import app.falak.player.data.LibraryIndex
import app.falak.player.data.PortalLinks
import app.falak.player.data.Ramadan
import app.falak.player.data.Sports
import app.falak.player.data.Watch
import app.falak.player.data.OfflineItem
import app.falak.player.record.Recording
import app.falak.player.record.recordingLocked
import app.falak.player.repo
import androidx.compose.foundation.lazy.LazyListScope
import app.falak.player.data.ADULT_GROUP
import coil.compose.AsyncImage
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind

/**
 * (11.3) What this profile ([me]: "playlist" or "playlist@profile") started and hasn't finished, the latest first: one
 * for Home, Films, Series and every look (there were four copies). Nothing of a group in [excluded] (locked, hidden,
 * not for kids): an episode isn't in the lists, so it goes by its series' group (it showed, and played, without the PIN).
 */
internal fun unfinished(
    progress: Map<String, Watch>,
    index: LibraryIndex,
    me: String,
    excluded: Set<String>,
    /** Films or series only (null: both). */
    kind: Kind? = null,
    most: Int = 20,
    /** An item's id and the link kept for it, made right for this run and this device (see Repository.watchUrl). */
    url: (String, String) -> String = { _, kept -> PortalLinks.fix(kept) },
): List<Pair<Channel, Watch>> {
    val shows by lazy(LazyThreadSafetyMode.NONE) { index.series.associateBy { it.seriesId } }
    return progress.entries.toList().asReversed().asSequence()
        .filter { it.key.startsWith("$me|") && !it.value.done }
        .mapNotNull { (key, w) ->
            val id = key.substringAfter('|')
            val listed = index.byId[id]
            when {
                listed != null -> listed to w
                w.url.isBlank() -> null
                else -> {
                    val show = if (excluded.isEmpty() || w.seriesId.isEmpty()) null else index.byId["s" + w.seriesId] ?: shows[w.seriesId]
                    if (show != null && show.group in excluded) null
                    else Channel(id = id, name = w.title, group = "", url = url(id, w.url), logo = w.image, kind = w.kind) to w
                }
            }
        }
        .filter { (ch, _) -> ch.kind != Kind.LIVE && (kind == null || ch.kind == kind) && ch.group !in excluded }
        .take(most)
        .toList()
}

/**
 * (11.3) What Home's rows are made of. One for every look: Cinema's Home is these rows under its featured titles, and
 * Classic's has them under its first screen ([ClassicHome]), so a row can't be in one look and missing in the other.
 */
internal class HomeData(
    val vm: LibraryViewModel,
    val state: AppState,
    /** This profile's key (see [mine]). */
    val me: String,
    val epg: Map<String, List<Program>>,
    val now: Long,
    val onPlay: (List<Channel>, Channel) -> Unit,
    /** Started and not finished, and the same with the channel watched last in third place ("Up next"). */
    val continueWatching: List<Channel>,
    val upNext: List<Channel>,
    val favLive: List<Channel>,
    val favVod: List<Channel>,
    val myLists: List<Triple<app.falak.player.data.FavList, List<Channel>, List<Channel>>>,
    val recentLive: List<Channel>,
    val forThisHour: List<Channel>,
    val newMovies: List<Channel>,
    val newSeries: List<Channel>,
    val top: List<Channel>,
    val ramadan: Pair<Ramadan.Span, Ramadan.Phase>?,
    val ramadanTitles: Pair<List<Channel>, String?>?,
    val downloads: List<OfflineItem>,
    val hasDownloads: Boolean,
    val recordings: List<Recording>,
    val hasRecordings: Boolean,
    /** The rows shown, in the order chosen (Settings → Look & start → Home rows). */
    val rows: List<String>,
    val sports: List<Sports.Match>,
    val pinned: List<Triple<Kind, String, List<Channel>>>,
    val popularFilms: List<Channel>,
    val popularSeries: List<Channel>,
    val because: Pair<Channel, List<Channel>>?,
) {
    /** Nothing to show in any row. */
    val empty: Boolean
        get() = !hasDownloads && !hasRecordings && forThisHour.isEmpty() && recentLive.isEmpty() && upNext.isEmpty() &&
            top.isEmpty() && newMovies.isEmpty() && newSeries.isEmpty() && favLive.isEmpty() && favVod.isEmpty() && myLists.isEmpty() &&
            sports.isEmpty() && pinned.isEmpty() && popularFilms.isEmpty() && popularSeries.isEmpty() && because == null
}

/** Works out Home's rows (see [HomeData]). */
@Composable
internal fun rememberHomeData(
    vm: LibraryViewModel,
    state: AppState,
    /** The playlist open. */
    playlist: app.falak.player.data.Playlist,
    locked: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    onPlay: (List<Channel>, Channel) -> Unit,
): HomeData {
    val index = vm.index
    // This profile's favorites, recents, lists and Continue watching.
    val me = state.mine(playlist.id)
    val favIds = state.favorites[me].orEmpty()
    val recentIds = state.recents[me].orEmpty()
    fun ok(ch: Channel) = locked.isEmpty() || ch.group !in locked

    val context = LocalContext.current
    val continueWatching = remember(state.progress, index, me, locked) {
        unfinished(state.progress, index, me, locked) { id, kept -> context.repo.watchUrl(playlist, id, kept) }.map { it.first }
    }
    val favLive = remember(favIds, index, locked) { favIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) } }
    val favVod = remember(favIds, index, locked) { favIds.mapNotNull { index.byId[it] }.filter { it.kind != Kind.LIVE && ok(it) } }
    // Your own lists get a shelf each (live channels and videos separately).
    val myLists = remember(state.favLists, me, index, locked) {
        state.favLists[me].orEmpty().map { l ->
            val items = l.ids.mapNotNull { index.byId[it] }.filter(::ok)
            Triple(l, items.filter { it.kind == Kind.LIVE }, items.filter { it.kind != Kind.LIVE })
        }.filter { it.second.isNotEmpty() || it.third.isNotEmpty() }
    }
    val recentLive = remember(recentIds, index, locked) {
        recentIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) }.take(app.falak.player.data.PlayFrom.RECENT_ROW)
    }
    // The channels you usually watch around this time of day (learned on this device, see Habits).
    val quarter = now / (15 * 60_000L)
    val forNowIds by keptState(vm, "forNow|$me", emptyList<String>(), me, quarter) {
        value = withContext(Dispatchers.IO) {
            runCatching { Habits.forNow(Habits.read(context.filesDir), me, System.currentTimeMillis()) }.getOrDefault(emptyList())
        }
    }
    val forThisHour = remember(forNowIds, index, locked) {
        forNowIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) }
    }
    val newMovies = remember(index, locked) { index.newMovies.filter(::ok) }
    val newSeries = remember(index, locked) { index.newSeries.filter(::ok) }
    val top = remember(index, locked) { index.trending.filter(::ok).take(10) }
    // Ramadan mode: where today stands, and the provider's Ramadan series.
    val ramadan = rememberRamadan()
    val ramadanTitles = remember(ramadan?.first, ramadan?.second is Ramadan.Phase.Eid, index, locked) {
        val r = ramadan ?: return@remember null
        if (r.second is Ramadan.Phase.Eid) null else Ramadan.titles(index, r.first, locked)
    }
    // The row is "Up next", bigger, with the live channel watched last in it.
    val lastLiveId = state.lastLive[me]
    val upNext = remember(continueWatching, lastLiveId, index, locked) {
        val live = lastLiveId?.let { index.byId[it] }?.takeIf { it.kind == Kind.LIVE && ok(it) }
        if (live == null) continueWatching else continueWatching.take(2) + live + continueWatching.drop(2)
    }
    // Saved on this device to watch without internet (not shown in kids mode).
    val downloads = rememberDownloads()
    val hasDownloads = !vm.kidsActive && downloads.any { it.state == app.falak.player.data.OfflineState.DONE }
    // Recordings saved on this device (not in kids mode either; never those of a group behind the PIN: 11.3).
    val recordings = rememberRecordings().filterNot { recordingLocked(it, state.settings, vm.unlocked) }
    val hasRecordings = !vm.kidsActive && recordings.any { it.state == app.falak.player.record.RecState.DONE || it.state == app.falak.player.record.RecState.RECORDING }
    val rows = HomeRows.shown(state.settings)
    // 8.34: the sports hub, groups pinned here, popular now and "Because you watched".
    val sports = if ("sports" in rows && !vm.kidsActive) rememberSports(vm, epg, now, locked) else emptyList()
    val pinned = remember(state.settings.homePins, index, locked, playlist.id) {
        vm.pinnedGroups(state.settings).mapNotNull { (kind, g) ->
            if (g in locked) return@mapNotNull null
            val list = index.groupsOf(kind)[g]?.take(30).orEmpty()
            if (list.isEmpty()) null else Triple(kind, g, list)
        }
    }
    val popularFilms = if ("popular" in rows) rememberPopular(vm, Kind.MOVIE, locked) else emptyList()
    val popularSeries = if ("popular" in rows) rememberPopular(vm, Kind.SERIES, locked) else emptyList()
    val because = if ("because" in rows) rememberBecause(vm, state, me, null, locked) else null
    return HomeData(
        vm = vm, state = state, me = me, epg = epg, now = now, onPlay = onPlay,
        continueWatching = continueWatching, upNext = upNext, favLive = favLive, favVod = favVod, myLists = myLists,
        recentLive = recentLive, forThisHour = forThisHour, newMovies = newMovies, newSeries = newSeries, top = top,
        ramadan = ramadan, ramadanTitles = ramadanTitles, downloads = downloads, hasDownloads = hasDownloads,
        recordings = recordings, hasRecordings = hasRecordings, rows = rows, sports = sports, pinned = pinned,
        popularFilms = popularFilms, popularSeries = popularSeries, because = because,
    )
}

/** Home's rows, in the order chosen; [skip]: the ones the page already has (Classic's first screen). */
internal fun LazyListScope.homeRows(home: HomeData, skip: Set<String> = emptySet()) {
    val vm = home.vm
    val state = home.state
    val me = home.me
    val epg = home.epg
    val now = home.now
    val onPlay = home.onPlay
    val sheet: (Channel) -> Unit = { ch -> vm.listSheetFor = ch }
    val openItem: (List<Channel>, Channel) -> Unit = { row, ch ->
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            ch.kind == Kind.MOVIE && vm.index.byId.containsKey(ch.id) -> vm.openDetails(ch)
            else -> onPlay(row, ch)
        }
    }
    val seeAll: (Section, String?, Sort) -> Unit = { section, group, sort ->
        // Films and Series: every title as a grid, not their front page. Live TV: its rows. (10.9) Back comes back here.
        vm.openListOver(section, group ?: if (section == Section.MOVIES || section == Section.SERIES) ALL_FILTER else null, sort)
    }
    val watched = { ch: Channel -> state.progress[progressKey(me, ch.id)] }

    home.ramadan?.let { r ->
        item(key = "ramadan") {
            if (isTv() && skip.isNotEmpty()) {
                // Under Classic's first screen the page only stops where the remote does: the card is a stop.
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.pinToTop().padding(top = 10.dp).focusRing(shape).focusable()) { RamadanCard(r.second) }
            } else {
                RamadanCard(r.second)
            }
        }
    }
    home.ramadanTitles?.takeIf { it.first.isNotEmpty() }?.let { (list, group) ->
        item(key = "ramadanTitles") {
            val section = if (list.first().kind == Kind.SERIES) Section.SERIES else Section.MOVIES
            Shelf("Ramadan series", onSeeAll = { seeAll(section, group, Sort.NEWEST) }) {
                items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
            }
        }
    }
    // The rows in the order chosen (Settings → Look & start → Home rows), without those switched off.
    for (row in home.rows) {
        if (row in skip) continue
        when (row) {
            "continue" -> if (home.upNext.isNotEmpty()) {
                item(key = "continue") {
                    val tv = isTv()
                    val glass = isGlass()
                    // (TV: right under the spotlight.)
                    Box(Modifier.padding(top = if (tv) 10.dp else 16.dp)) {
                        ContinueRow(
                            home.upNext, vm.heroArt, state.progress, me,
                            title = if (glass) "Yours" else UP_NEXT,
                            width = upNextWidth(tv),
                            onRemove = { vm.removeFromContinue(it) },
                        ) { ch ->
                            // A channel: with its group, so the next and previous channel work.
                            val group = if (ch.kind == Kind.LIVE) vm.index.groupsOf(Kind.LIVE)[ch.group]?.takeIf { l -> l.any { it.id == ch.id } } else null
                            onPlay(group ?: listOf(ch), ch)
                        }
                    }
                }
            }
            "downloads" -> if (home.hasDownloads) {
                item(key = "downloads") { DownloadsShelf(vm, home.downloads, onPlay) }
            }
            "recordings" -> if (home.hasRecordings) {
                item(key = "recordings") { RecordingsShelf(vm, home.recordings, onPlay) }
            }
            "sports" -> if (home.sports.isNotEmpty()) {
                item(key = "sports") { SportsShelf(vm, state, home.sports, now, onPlay) }
            }
            "pinned" -> for ((kind, g, list) in home.pinned) {
                val key = "pin:" + kind.name + "|" + g
                item(key = key) {
                    if (kind == Kind.LIVE) {
                        LiveShelf(g, list, epg, now, onPlay, key = key, onLongPress = sheet) { seeAll(Section.LIVE, g, Sort.DEFAULT) }
                    } else {
                        Shelf(g, key = key, onSeeAll = { seeAll(if (kind == Kind.MOVIE) Section.MOVIES else Section.SERIES, g, Sort.DEFAULT) }) {
                            items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
            }
            "popular" -> {
                if (home.popularFilms.isNotEmpty()) {
                    item(key = "popularFilms") {
                        Shelf("Popular films now") {
                            items(home.popularFilms, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(home.popularFilms, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
                if (home.popularSeries.isNotEmpty()) {
                    item(key = "popularSeries") {
                        Shelf("Popular series now") {
                            items(home.popularSeries, key = { it.id }) { ch -> PosterCard(ch, null, onClick = { openItem(home.popularSeries, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
            }
            "because" -> home.because?.let { (src, list) ->
                item(key = "because") {
                    Shelf(becauseTitle(src), key = "because") {
                        items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
                    }
                }
            }
            "top" -> if (home.top.isNotEmpty()) {
                item(key = "top") {
                    RankShelf("Top 10 on your playlist", home.top, watched, { ch -> openItem(home.top, ch) }, sheet)
                }
            }
            "forThisHour" -> if (home.forThisHour.isNotEmpty()) {
                item(key = "forThisHour") {
                    LiveShelf("For this hour", home.forThisHour, epg, now, onPlay, onLongPress = sheet, onSeeAll = null)
                }
            }
            "recentLive" -> if (home.recentLive.isNotEmpty()) {
                item(key = "recentLive") {
                    LiveShelf("Recently watched", home.recentLive, epg, now, onPlay, onLongPress = sheet) { seeAll(Section.RECENT, null, Sort.DEFAULT) }
                }
            }
            "newMovies" -> if (home.newMovies.isNotEmpty()) {
                item(key = "newMovies") {
                    Shelf("New films", onSeeAll = { seeAll(Section.MOVIES, null, Sort.NEWEST) }) {
                        items(home.newMovies, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(home.newMovies, ch) }, onLongClick = { sheet(ch) }) }
                    }
                }
            }
            "newSeries" -> if (home.newSeries.isNotEmpty()) {
                item(key = "newSeries") {
                    Shelf("New series", onSeeAll = { seeAll(Section.SERIES, null, Sort.NEWEST) }) {
                        items(home.newSeries, key = { it.id }) { ch -> PosterCard(ch, null, onClick = { openItem(home.newSeries, ch) }, onLongClick = { sheet(ch) }) }
                    }
                }
            }
            "favLive" -> if (home.favLive.isNotEmpty()) {
                item(key = "favLive") {
                    LiveShelf("Favorite channels", home.favLive, epg, now, onPlay, onLongPress = sheet) {
                        vm.openListOver(Section.FAVORITES, null, list = app.falak.player.data.DEFAULT_LIST)
                    }
                }
            }
            "favVod" -> if (home.favVod.isNotEmpty()) {
                item(key = "favVod") {
                    Shelf("Favorite films & series", onSeeAll = { seeAll(Section.FAVORITES, null, Sort.DEFAULT) }) {
                        items(home.favVod, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(home.favVod, ch) }, onLongClick = { sheet(ch) }) }
                    }
                }
            }
            "lists" -> items(home.myLists, key = { "list:" + it.first.id }) { (l, live, vod) ->
                val open = { vm.openListOver(Section.FAVORITES, null, list = l.id) }
                Column {
                    if (live.isNotEmpty()) {
                        // (11.3) Each row its own key: a list named as a pinned group ("Sports") shared its place.
                        LiveShelf(l.name, live.take(30), epg, now, { _, ch -> onPlay(live, ch) }, key = "list:" + l.id, onLongPress = sheet) { open() }
                    }
                    if (vod.isNotEmpty()) {
                        Shelf(if (live.isNotEmpty()) "${l.name} · films & series" else l.name, onSeeAll = open, key = "list:" + l.id + "|vod") {
                            items(vod.take(30), key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(vod, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
            }
        }
    }
}

/** (11.3) Another look was chosen since Home was last shown: it opens at its top (each look's Home is a page of its own). */
@Composable
internal fun HomeFromTopInNewLook(vm: LibraryViewModel, look: String) {
    LaunchedEffect(look) {
        val before = vm.kept("homeLook", look)
        vm.keep("homeLook", look)
        if (before != look) vm.marqueeStateFor(Section.HOME).scrollToItem(0)
    }
}

/**
 * The start page, Marquee style (see MarqueePage): the featured new film or series over its
 * picture (on a phone held upright, the tall poster card), then Continue watching and the
 * playlist's Top 10, what you watch (For this hour, Recently watched), what's new (New films, New
 * series), then your own favorites and lists ([homeRows]). The provider's groups are on the Live,
 * Films and Series pages.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun HomeContent(
    vm: LibraryViewModel,
    state: AppState,
    locked: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    onPlay: (List<Channel>, Channel) -> Unit,
) {
    val p = vm.playlist ?: return
    val home = rememberHomeData(vm, state, p, locked, epg, now, onPlay)
    // (12.1) Glass: Home starts with what you were watching, and its rows with "Yours".
    val glass = isGlass()
    if (glass) {
        val first = home.continueWatching.firstOrNull() ?: home.upNext.firstOrNull()
        LaunchedEffect(first) { vm.homeHero = first }
        // A page at its top stays there as rows come above the first one ("Yours", the Top 10): the list held on to the row
        // that was first, and "Yours" was out of sight. Not while the remote is on the page.
        val page = vm.marqueeStateFor(Section.HOME)
        val tv = isTv()
        LaunchedEffect(page) {
            var top = vm.kept("glassHomeTop", true)
            androidx.compose.runtime.snapshotFlow { Triple(page.firstVisibleItemIndex, page.firstVisibleItemScrollOffset, page.isScrollInProgress) }
                .collect { (row, by, moving) ->
                    if (row == 0 && by == 0) top = true
                    else if (moving || tv && !MenuFocus.inMenu) top = false
                    else if (top) page.scrollToItem(0)
                    vm.keep("glassHomeTop", top)
                }
        }
        // It starts with what you were watching, not with the card the remote was on last time.
        if (isTv()) LaunchedEffect(Unit) { if (MenuFocus.inMenu) vm.spotlight.remove(Section.HOME) }
    }
    // The featured titles: only what you can see (never hidden, locked or adult groups).
    val hero = rememberMarqueeFeatured(vm, Section.HOME, locked)
    val continueWatching = home.continueWatching
    LaunchedEffect(hero, continueWatching) { vm.loadHeroArt(hero + continueWatching) }
    HomeFromTopInNewLook(vm, if (glass) "glass" else "cinema")

    MarqueePage(vm, Section.HOME, hero, onPlay, watch = if (glass) ({ ch -> state.progress[progressKey(home.me, ch.id)] }) else null) {
        homeRows(home)
        // A new playlist with no films and nothing watched yet: say what will appear here.
        if (hero.isEmpty() && home.empty) {
            item(key = "empty") {
                EmptyHome(if (vm.index.live.isNotEmpty()) ({ vm.openListOver(Section.LIVE, null, Sort.DEFAULT) }) else null)
            }
        }
    }
}

/** Home before there's anything to show on it. */
@Composable
private fun EmptyHome(onBrowse: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().pinToTop().padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Your Home fills up as you watch",
            fontFamily = Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            color = Paper,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Channels you've watched, films and series to continue, and what's trending and new will show up here.",
            fontFamily = Sans,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        if (onBrowse != null) {
            Spacer(Modifier.height(18.dp))
            PaperButton("Browse channels", Icons.Filled.PlayArrow, onClick = onBrowse)
        }
    }
}

@Composable
private fun LiveShelf(
    title: String,
    list: List<Channel>,
    epg: Map<String, List<Program>>,
    now: Long,
    onPlay: (List<Channel>, Channel) -> Unit,
    /** What the row is known by (see [Shelf]). */
    key: String = title,
    onLongPress: ((Channel) -> Unit)? = null,
    onSeeAll: (() -> Unit)?,
) {
    Shelf(title, onSeeAll = onSeeAll, key = key, channels = list, seeAllHeight = 112.dp) {
        items(list, key = { it.id }) { ch ->
            ChannelCard(
                ch, Epg.current(epg[ch.epgKey], now), now, onClick = { onPlay(list, ch) },
                onLongClick = onLongPress?.let { f -> { f(ch) } },
            )
        }
    }
}
