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
import androidx.compose.material3.Text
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
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.progressKey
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
 * The start page, Marquee style (see MarqueePage): the featured new film or series over its
 * picture (on a phone held upright, the tall poster card), then Continue watching and the
 * playlist's Top 10, what you watch (For this hour, Recently watched), what's new (New films, New
 * series), then your own favorites and lists. The provider's groups are on the Live, Films and
 * Series pages.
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
    val index = vm.index
    // This profile's favorites, recents, lists and Continue watching.
    val me = state.mine(p.id)
    val favIds = state.favorites[me].orEmpty()
    val recentIds = state.recents[me].orEmpty()
    fun ok(ch: Channel) = locked.isEmpty() || ch.group !in locked

    val continueWatching = remember(state.progress, index, me, locked) {
        state.progress.entries.toList().asReversed()
            .filter { it.key.startsWith("$me|") && !it.value.done }
            .mapNotNull { (key, w) ->
                val id = key.substringAfter('|')
                index.byId[id] ?: if (w.url.isNotBlank()) {
                    Channel(id = id, name = w.title, group = "", url = w.url, logo = w.image, kind = w.kind)
                } else {
                    null
                }
            }
            .filter(::ok)
            .take(20)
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
    val sheet: (Channel) -> Unit = { ch -> vm.listSheetFor = ch }
    val recentLive = remember(recentIds, index, locked) {
        recentIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && ok(it) }.take(app.falak.player.data.PlayFrom.RECENT_ROW)
    }
    // The channels you usually watch around this time of day (learned on this device, see Habits).
    val context = LocalContext.current
    val quarter = now / (15 * 60_000L)
    val forNowIds by produceState(emptyList<String>(), me, quarter) {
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
    // The featured titles: only what you can see (never hidden, locked or adult groups).
    val hero = rememberMarqueeFeatured(vm, Section.HOME, locked)
    // Ramadan mode: where today stands, and the provider's Ramadan series.
    val ramadan = rememberRamadan()
    val ramadanTitles = remember(ramadan?.first, ramadan?.second is app.falak.player.data.Ramadan.Phase.Eid, index, locked) {
        val r = ramadan ?: return@remember null
        if (r.second is app.falak.player.data.Ramadan.Phase.Eid) null else app.falak.player.data.Ramadan.titles(index, r.first, locked)
    }
    LaunchedEffect(hero, continueWatching) { vm.loadHeroArt(hero + continueWatching) }
    // The Cinema look: the row is "Up next", bigger, with the live channel watched last in it.
    val cinema = isCinema()
    val lastLiveId = state.lastLive[me]
    val upNext = remember(cinema, continueWatching, lastLiveId, index, locked) {
        val live = if (cinema) lastLiveId?.let { index.byId[it] }?.takeIf { it.kind == Kind.LIVE && ok(it) } else null
        if (live == null) continueWatching else continueWatching.take(2) + live + continueWatching.drop(2)
    }

    val openItem: (List<Channel>, Channel) -> Unit = { row, ch ->
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            ch.kind == Kind.MOVIE && index.byId.containsKey(ch.id) -> vm.openDetails(ch)
            else -> onPlay(row, ch)
        }
    }
    val seeAll: (Section, String?, Sort) -> Unit = { section, group, sort ->
        vm.section = section
        // Films and Series: every title as a grid, not their front page. Live TV: its rows.
        vm.group = group ?: if (section == Section.MOVIES || section == Section.SERIES) ALL_FILTER else null
        vm.sort = sort
    }
    val watched = { ch: Channel -> state.progress[progressKey(me, ch.id)] }
    val tvHome = isTv()
    // Saved on this device to watch without internet (not shown in kids mode).
    val downloads = rememberDownloads()
    val hasDownloads = !vm.kidsActive && downloads.any { it.state == app.falak.player.data.OfflineState.DONE }
    // Recordings saved on this device (not in kids mode either).
    val recordings = rememberRecordings()
    val hasRecordings = !vm.kidsActive && recordings.any { it.state == app.falak.player.record.RecState.DONE || it.state == app.falak.player.record.RecState.RECORDING }
    val rows = HomeRows.shown(state.settings)
    // 8.34: the sports hub, groups pinned here, popular now and "Because you watched".
    val sports = if ("sports" in rows && !vm.kidsActive) rememberSports(vm, epg, now, locked) else emptyList()
    val pinned = remember(state.settings.homePins, index, locked, p.id) {
        vm.pinnedGroups(state.settings).mapNotNull { (kind, g) ->
            if (g in locked) return@mapNotNull null
            val list = index.groupsOf(kind)[g]?.take(30).orEmpty()
            if (list.isEmpty()) null else Triple(kind, g, list)
        }
    }
    val popularFilms = if ("popular" in rows) rememberPopular(vm, Kind.MOVIE, locked) else emptyList()
    val popularSeries = if ("popular" in rows) rememberPopular(vm, Kind.SERIES, locked) else emptyList()
    val because = if ("because" in rows) rememberBecause(vm, state, me, null, locked) else null

    MarqueePage(vm, Section.HOME, hero, onPlay) {
        if (ramadan != null) {
            item(key = "ramadan") { RamadanCard(ramadan.second) }
        }
        ramadanTitles?.takeIf { it.first.isNotEmpty() }?.let { (list, group) ->
            item(key = "ramadanTitles") {
                val section = if (list.first().kind == Kind.SERIES) Section.SERIES else Section.MOVIES
                Shelf("Ramadan series", onSeeAll = { seeAll(section, group, Sort.NEWEST) }) {
                    items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
                }
            }
        }
        // The rows in the order chosen (Settings → Appearance → Home rows), without those switched off.
        for (row in rows) {
            when (row) {
                "continue" -> if (upNext.isNotEmpty()) {
                    item(key = "continue") {
                        // (TV: right under the spotlight.)
                        Box(Modifier.padding(top = if (tvHome) 10.dp else 16.dp)) {
                            ContinueRow(
                                upNext, vm.heroArt, state.progress, me,
                                title = if (cinema && !isAura()) UP_NEXT else "Continue watching",
                                width = upNextWidth(cinema, tvHome),
                                onRemove = { vm.removeFromContinue(it) },
                            ) { ch ->
                                // A channel: with its group, so the next and previous channel work.
                                val row = if (ch.kind == Kind.LIVE) index.groupsOf(Kind.LIVE)[ch.group]?.takeIf { l -> l.any { it.id == ch.id } } else null
                                onPlay(row ?: listOf(ch), ch)
                            }
                        }
                    }
                }
                "downloads" -> if (hasDownloads) {
                    item(key = "downloads") { DownloadsShelf(vm, downloads, onPlay) }
                }
                "recordings" -> if (hasRecordings) {
                    item(key = "recordings") { RecordingsShelf(vm, recordings, onPlay) }
                }
                "sports" -> if (sports.isNotEmpty()) {
                    item(key = "sports") { SportsShelf(vm, state, sports, now, onPlay) }
                }
                "pinned" -> for ((kind, g, list) in pinned) {
                    item(key = "pin:" + kind.name + "|" + g) {
                        if (kind == Kind.LIVE) {
                            LiveShelf(g, list, epg, now, onPlay, onLongPress = sheet) { seeAll(Section.LIVE, g, Sort.DEFAULT) }
                        } else {
                            Shelf(g, key = "pin:" + kind.name + "|" + g, onSeeAll = { seeAll(if (kind == Kind.MOVIE) Section.MOVIES else Section.SERIES, g, Sort.DEFAULT) }) {
                                items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
                            }
                        }
                    }
                }
                "popular" -> {
                    if (popularFilms.isNotEmpty()) {
                        item(key = "popularFilms") {
                            Shelf("Popular films now") {
                                items(popularFilms, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(popularFilms, ch) }, onLongClick = { sheet(ch) }) }
                            }
                        }
                    }
                    if (popularSeries.isNotEmpty()) {
                        item(key = "popularSeries") {
                            Shelf("Popular series now") {
                                items(popularSeries, key = { it.id }) { ch -> PosterCard(ch, null, onClick = { openItem(popularSeries, ch) }, onLongClick = { sheet(ch) }) }
                            }
                        }
                    }
                }
                "because" -> if (because != null) {
                    item(key = "because") {
                        val (src, list) = because
                        Shelf(becauseTitle(src), key = "because") {
                            items(list, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(list, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
                "top" -> if (top.isNotEmpty()) {
                    item(key = "top") {
                        RankShelf("Top 10 on your playlist", top, watched, { ch -> openItem(top, ch) }, sheet)
                    }
                }
                "forThisHour" -> if (forThisHour.isNotEmpty()) {
                    item(key = "forThisHour") {
                        LiveShelf("For this hour", forThisHour, epg, now, onPlay, onLongPress = sheet, onSeeAll = null)
                    }
                }
                "recentLive" -> if (recentLive.isNotEmpty()) {
                    item(key = "recentLive") {
                        LiveShelf("Recently watched", recentLive, epg, now, onPlay, onLongPress = sheet) { seeAll(Section.RECENT, null, Sort.DEFAULT) }
                    }
                }
                "newMovies" -> if (newMovies.isNotEmpty()) {
                    item(key = "newMovies") {
                        Shelf("New films", onSeeAll = { seeAll(Section.MOVIES, null, Sort.NEWEST) }) {
                            items(newMovies, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(newMovies, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
                "newSeries" -> if (newSeries.isNotEmpty()) {
                    item(key = "newSeries") {
                        Shelf("New series", onSeeAll = { seeAll(Section.SERIES, null, Sort.NEWEST) }) {
                            items(newSeries, key = { it.id }) { ch -> PosterCard(ch, null, onClick = { openItem(newSeries, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
                "favLive" -> if (favLive.isNotEmpty()) {
                    item(key = "favLive") {
                        LiveShelf("Favorite channels", favLive, epg, now, onPlay, onLongPress = sheet) {
                            vm.savedList = app.falak.player.data.DEFAULT_LIST
                            seeAll(Section.FAVORITES, null, Sort.DEFAULT)
                        }
                    }
                }
                "favVod" -> if (favVod.isNotEmpty()) {
                    item(key = "favVod") {
                        Shelf("Favorite films & series", onSeeAll = { seeAll(Section.FAVORITES, null, Sort.DEFAULT) }) {
                            items(favVod, key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(favVod, ch) }, onLongClick = { sheet(ch) }) }
                        }
                    }
                }
                "lists" -> items(myLists, key = { "list:" + it.first.id }) { (l, live, vod) ->
                    val open = { vm.section = Section.FAVORITES; vm.savedList = l.id }
                    Column {
                        if (live.isNotEmpty()) {
                            LiveShelf(l.name, live.take(30), epg, now, { _, ch -> onPlay(live, ch) }, onLongPress = sheet) { open() }
                        }
                        if (vod.isNotEmpty()) {
                            Shelf(if (live.isNotEmpty()) "${l.name} · films & series" else l.name, onSeeAll = open) {
                                items(vod.take(30), key = { it.id }) { ch -> PosterCard(ch, watched(ch), onClick = { openItem(vod, ch) }, onLongClick = { sheet(ch) }) }
                            }
                        }
                    }
                }
            }
        }
        // A new playlist with no films and nothing watched yet: say what will appear here.
        val empty = hero.isEmpty() && !hasDownloads && !hasRecordings && forThisHour.isEmpty() && recentLive.isEmpty() && upNext.isEmpty() &&
            top.isEmpty() && newMovies.isEmpty() && newSeries.isEmpty() && favLive.isEmpty() && favVod.isEmpty() && myLists.isEmpty() &&
            sports.isEmpty() && pinned.isEmpty() && popularFilms.isEmpty() && popularSeries.isEmpty() && because == null
        if (empty) {
            item(key = "empty") {
                EmptyHome(if (index.live.isNotEmpty()) ({ seeAll(Section.LIVE, null, Sort.DEFAULT) }) else null)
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
    onLongPress: ((Channel) -> Unit)? = null,
    onSeeAll: (() -> Unit)?,
) {
    Shelf(title, onSeeAll = onSeeAll, channels = list) {
        items(list, key = { it.id }) { ch ->
            ChannelCard(
                ch, Epg.current(epg[ch.epgKey], now), now, onClick = { onPlay(list, ch) },
                onLongClick = onLongPress?.let { f -> { f(ch) } },
            )
        }
    }
}
