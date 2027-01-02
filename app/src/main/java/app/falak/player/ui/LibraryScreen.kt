package app.falak.player.ui

import app.falak.player.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalContext
import app.falak.player.data.GroupFolders
import app.falak.player.data.isDividerName
import app.falak.player.data.Habits
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.data.mine
import app.falak.player.repo
import app.falak.player.data.ADULT_GROUP
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Downloads
import app.falak.player.data.DEFAULT_LIST
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.SearchIndex
import app.falak.player.data.Watch
import app.falak.player.data.progressKey
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(vm: LibraryViewModel, state: AppState, onPlay: (List<Channel>, Channel) -> Unit) {
    val p = vm.playlist ?: return
    val index = vm.index
    val epg by vm.epg.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val favIds = state.favorites[state.mine(p.id)].orEmpty()
    val recentIds = state.recents[state.mine(p.id)].orEmpty()
    val lists = state.favLists[state.mine(p.id)].orEmpty()
    val savedList = vm.savedList.takeIf { id -> id == DEFAULT_LIST || lists.any { it.id == id } } ?: DEFAULT_LIST
    val savedIds = if (savedList == DEFAULT_LIST) favIds else lists.firstOrNull { it.id == savedList }?.ids.orEmpty()
    // The star lights up when an item is in any of your lists.
    val favSet = remember(favIds, lists) { HashSet<String>(favIds).apply { lists.forEach { addAll(it.ids) } } }
    var editList by remember { mutableStateOf<app.falak.player.data.FavList?>(null) }
    var newList by remember { mutableStateOf(false) }
    val locked = rememberLockedGroups(vm, state)
    val downloads = rememberDownloads()
    // Hidden groups, plus (in kids mode) every group not chosen for kids.
    val hidden = remember(state.settings.hiddenGroups, state.settings.kidsMode, state.settings.kidsGroups, vm.kidsActive, p.id, index) {
        state.settings.hiddenGroups[p.id].orEmpty().toHashSet().apply { addAll(vm.kidsHidden(state.settings, index)) }
    }
    val excluded = remember(locked, hidden) { if (hidden.isEmpty()) locked else locked + hidden }
    var pinForGroup by remember { mutableStateOf<String?>(null) }
    var groupMenu by remember { mutableStateOf<String?>(null) }

    val sections = rememberSections(vm, state)
    val section = vm.section.takeIf { it in sections } ?: sections.firstOrNull() ?: Section.LIVE
    val kind = section.kind
    val showGroups = kind != null
    // The Classic look (8.60, Classic.kt): Live TV opens on its groups (8.61, the owner: "groups first, Left = guide").
    // (8.76, the owner: Films and Series "on the portal" like the other looks) Films and Series open on their front
    // page of rows too; a row's "See all" or a category is Classic's list (ClassicVodPage), Back returns to the rows.
    val classic = isClassic()
    // (9.8) The Grid look on a TV: Live TV, Films and Series open on their list of everything (no front page);
    // the groups and the menu open over it from the left ([gridPanel], Grid.kt).
    val tvForm = isTv()
    val gridTv = isGrid() && tvForm
    // (12.1) The Glass look (Glass.kt): Live TV is one page over the channel playing, Films and Series have the groups as tabs.
    val glass = isGlass()
    val glassLive = glass && section == Section.LIVE && vm.query.isBlank()
    val glassVod = glass && !isTablet() && (section == Section.MOVIES || section == Section.SERIES) && vm.query.isBlank()
    val stage = remember { GlassStage() }
    // (12.0) A tablet: Live TV's groups beside their channels, a category beside its posters (Tablet.kt), in every look.
    val tablet = isTablet()
    val tabletLive = tablet && !glass && section == Section.LIVE && vm.query.isBlank()
    val gridList = gridTv && vm.query.isBlank() && (section == Section.LIVE || section == Section.MOVIES || section == Section.SERIES)
    var gridPanel by remember { mutableStateOf(GridPanel.NONE) }
    LaunchedEffect(section) { gridPanel = GridPanel.NONE }
    // (10.5, the owner: Grid's Films and Series had no way back to what you were watching) the categories start with
    // Continue watching (this profile's films or episodes not finished) and Recently added; the page opens on
    // Continue watching when there is something in it.
    val gridVodKind = if ((gridTv || tablet) && (kind == Kind.MOVIE || kind == Kind.SERIES)) kind else null
    val me = state.mine(p.id)
    val context = LocalContext.current
    val gridContinue: List<Channel> = remember(gridVodKind, state.progress, index, me, excluded) {
        if (gridVodKind == null) emptyList()
        else unfinished(state.progress, index, me, excluded, gridVodKind, most = 40) { id, kept -> context.repo.watchUrl(p, id, kept) }.map { it.first }
    }
    // (11.3; the owner: every look has everything) then what the other looks' Films and Series pages have as rows:
    // Top 10, Popular now, Because you watched, and the films' collections.
    val gridTop = remember(gridVodKind, index, excluded) {
        if (gridVodKind == null) emptyList() else index.trending.filter { it.kind == gridVodKind && it.group !in excluded }.take(10)
    }
    val gridPopular = key(gridVodKind) { if (gridVodKind == null) emptyList() else rememberPopular(vm, gridVodKind, excluded) }
    val gridBecause = key(gridVodKind) { if (gridVodKind == null) null else rememberBecause(vm, state, me, gridVodKind, excluded) }
    val gridCollections = if (gridVodKind == Kind.MOVIE) rememberCollections(vm, excluded, 300) else emptyList()
    val q = vm.query.trim()
    // (8.70, the owner: the results changed as he opened Live TV, Films, Series or History) Something typed opens
    // the search's own page, everything that matches, whatever section was open; only its "See all" shows one
    // section's matches. Picking another section closes the search (see below).
    val everything = q.isNotEmpty() && !vm.searchFromHome
    val isVod = section == Section.MOVIES || section == Section.SERIES
    val sort = if (isVod) vm.sort else Sort.DEFAULT
    // Films, Series and Live TV: no group is their front page (rows); "All" is every title as a
    // grid, every channel as the list.
    // (11.4) TV: the remote goes to the first film, series or channel of a group just picked (it went up to the menu).
    // Grid's panel and Classic's Live TV do it themselves.
    val toFirst = tvForm && !gridTv && (isVod || section == Section.LIVE && !classic)
    val selectGroup: (String?) -> Unit = { g ->
        when (g) {
            // (11.3) Not a list: the matches have a page of their own (11.7).
            SPORTS_GROUP -> vm.screen = Screen.SPORTS
            in locked -> pinForGroup = g
            else -> vm.openGroup(section, g ?: if (isVod || section == Section.LIVE) ALL_FILTER else null, toFirst)
        }
    }
    // Hold OK / a long press on a group: its menu (never on the app's own groups; "Replay" can be hidden: 11.3).
    val groupOptions: (String) -> Unit = { g -> if (!vm.kidsActive && (g == REPLAY_GROUP || !isOwnGroup(g))) groupMenu = g }
    val base: List<Channel> = when (section) {
        Section.HOME -> index.all
        Section.FAVORITES -> remember(savedIds, index) { savedIds.mapNotNull { index.byId[it] } }
        Section.RECENT -> remember(recentIds, index) { recentIds.mapNotNull { index.byId[it] } }
        else -> index.ofKind(kind!!)
    }
    val allGroups: Map<String, List<Channel>> = if (kind != null) index.groupsOf(kind) else emptyMap()
    val plainGroups = remember(allGroups, hidden) { if (hidden.isEmpty()) allGroups else allGroups.filterKeys { it !in hidden } }
    // (8.71, the owner) Live TV's first group is "Replay": every channel whose provider keeps its past programmes
    // (catch-up), from the groups shown. Only when there are some.
    // (11.3) Never one of a group behind the PIN, nor an adult one: this row and its picture showed them.
    val groupMap = remember(plainGroups, kind, hidden, locked, excluded, gridContinue, gridVodKind, gridTop, gridPopular, gridBecause, gridCollections) {
        if (gridVodKind != null) {
            val recent = if (gridVodKind == Kind.MOVIE) index.newMovies else index.newSeries
            return@remember LinkedHashMap<String, List<Channel>>(plainGroups.size + 6).apply {
                if (gridContinue.isNotEmpty()) put(CONTINUE_GROUP, gridContinue)
                val shownRecent = recent.filter { it.group in plainGroups && (locked.isEmpty() || it.group !in locked) }
                if (shownRecent.isNotEmpty()) put(RECENT_GROUP, shownRecent)
                if (gridTop.size >= 3) put(TOP_GROUP, gridTop)
                if (gridPopular.isNotEmpty()) put(POPULAR_GROUP, gridPopular)
                gridBecause?.let { put(BECAUSE_GROUP, it.second) }
                // (One film of each: as many as there are collections. The page draws the collections' own cards.)
                if (gridCollections.isNotEmpty()) put(COLLECTIONS_GROUP, gridCollections.map { it.films.first() })
                putAll(plainGroups)
            }
        }
        if (kind != Kind.LIVE || REPLAY_GROUP in hidden) return@remember plainGroups
        val replay = plainGroups.entries.flatMap { (g, l) ->
            if (g in locked || ADULT_GROUP.containsMatchIn(g)) emptyList() else l.filter { it.hasCatchup && !isDividerName(it.name) }
        }
        if (replay.isEmpty()) plainGroups else LinkedHashMap<String, List<Channel>>(plainGroups.size + 1).apply {
            put(REPLAY_GROUP, replay)
            putAll(plainGroups)
        }
    }
    // "All channels" opens on your own channels: favorites, then what you often watch around now
    // (learned on this device, see Habits), as tiles above the list.
    val quarter = now / (15 * 60_000L)
    val oftenIds by keptState(vm, "often|$me|${section == Section.LIVE}", emptyList<String>(), me, quarter, section == Section.LIVE) {
        value = if (section != Section.LIVE) emptyList() else withContext(Dispatchers.IO) {
            runCatching { Habits.forNow(Habits.read(context.filesDir), me, System.currentTimeMillis()) }.getOrDefault(emptyList())
        }
    }
    // (11.3) Classic's and Grid's lists of groups: what Cinema's Live TV has as rows, as lines under Favorites, while there
    // is something in them. Sports and films as there: not in the Kids profile, never from a hidden, locked or adult group.
    val ownLines = (classic || tablet || glass) && kind == Kind.LIVE
    val sportsNow = if (ownLines && !vm.kidsActive) rememberSports(vm, epg, now, excluded) else emptyList()
    val filmsNow = if (ownLines && !vm.kidsActive) rememberFilmsOnNow(vm, epg, now, excluded) else emptyList()
    val liveOwn: Map<String, List<Channel>> = remember(ownLines, recentIds, oftenIds, index, excluded, sportsNow, filmsNow) {
        if (!ownLines) return@remember emptyMap()
        LinkedHashMap<String, List<Channel>>().apply {
            val recent = recentIds.mapNotNull { index.byId[it] }
                .filter { it.kind == Kind.LIVE && it.group !in excluded && !ADULT_GROUP.containsMatchIn(it.group) }
                .take(app.falak.player.data.PlayFrom.RECENT_ROW)
            if (recent.isNotEmpty()) put(RECENT_LIVE_GROUP, recent)
            // (One channel for each match: the line says how many matches there are.)
            if (sportsNow.isNotEmpty()) put(SPORTS_GROUP, sportsNow.map { it.channels.first() })
            if (filmsNow.isNotEmpty()) put(FILMS_NOW_GROUP, filmsNow.map { it.channels.first() }.distinctBy { it.id })
            // (What is usually watched around this hour, learned on this device: Habits.)
            val often = oftenIds.mapNotNull { index.byId[it] }
                .filter { it.kind == Kind.LIVE && it.group !in excluded && !ADULT_GROUP.containsMatchIn(it.group) }.take(6)
            if (often.isNotEmpty()) put(OFTEN_GROUP, often)
        }
    }
    // (11.3) One of the app's own groups that isn't there (its last film was finished, or another look was chosen since):
    // as if none was picked. It was an empty page.
    val asked = vm.group?.takeUnless { it in OWN_GROUPS && it !in groupMap && it !in liveOwn }
    // (12.1) Glass's Live TV opens on the group of the channel watched last, else your favorites, else everything.
    val glassStart = remember(glassLive, p.id, index) {
        if (!glassLive) null else {
            val last = state.lastLive[me]?.let { index.byId[it] }?.group?.takeIf { it in plainGroups && it !in excluded }
            last ?: if (favIds.any { id -> index.byId[id]?.let { it.kind == Kind.LIVE && it.group !in excluded } == true }) FAV_FILTER else ALL_FILTER
        }
    }
    val group = if (showGroups) {
        asked ?: glassStart ?: if (tabletLive) ALL_FILTER else if (gridList) (if (gridContinue.isNotEmpty()) CONTINUE_GROUP else ALL_FILTER) else null
    } else {
        null
    }
    // Live TV's front page is open: a row for each group (LiveRows.kt).
    val liveFront = section == Section.LIVE && group == null && q.isEmpty()
    // The group the chips and the group list show as picked ("All" for every title).
    val pickedGroup = group.takeUnless { it == ALL_FILTER }
    // Home, or the Films or Series front page, is open: its featured picture goes behind the bars too.
    // (8.75) Classic's Home has no big picture behind it (a set-top box's start page).
    val landing = section.takeIf { q.isEmpty() && ((section == Section.HOME && !classic) || (isVod && group == null)) }

    // Filtering and sorting run on a background thread, so taps stay instant on big playlists.
    val favOfKind: List<Channel> = remember(favIds, index, kind) {
        if (kind == null) emptyList() else favIds.mapNotNull { index.byId[it] }.filter { it.kind == kind }
    }
    val visibleTotal = remember(plainGroups) { plainGroups.values.sumOf { it.size } }
    // (11.3) Live TV as a grid is Cinema's: on a TV Classic and Grid have their own page of programmes, which it took away.
    val ownLivePage = classic && tvForm
    val gridView = section.name in state.settings.gridSections && !(section == Section.LIVE && (ownLivePage || glass))
    // Live TV for a big playlist (GroupsUi.kt): the groups folded into folders, a window to find one
    // by typing, and the groups watched lately for the short chip row.
    val liveTree = remember(groupMap, state.settings.groupFolders, kind) {
        val names = groupMap.keys.toList()
        if (kind == Kind.LIVE && state.settings.groupFolders) GroupFolders.build(names) else GroupFolders.flat(names)
    }
    val manyGroups = kind == Kind.LIVE && (liveTree.hasFolders || groupMap.size > MANY_GROUPS)
    val latelyGroups = remember(recentIds, index, groupMap, kind) {
        if (kind != Kind.LIVE) emptyList() else recentIds.asSequence().mapNotNull { index.byId[it] }
            .filter { it.kind == Kind.LIVE && it.group in groupMap }.map { it.group }.distinct().take(4).toList()
    }
    val favLive = remember(favOfKind, excluded, section) {
        if (section != Section.LIVE) emptyList() else favOfKind.filter { it.group !in excluded }
    }
    val mineFav = remember(favLive) { favLive.take(12) }
    val mineOften = remember(oftenIds, index, excluded, mineFav) {
        val shown = mineFav.mapTo(HashSet()) { it.id }
        oftenIds.mapNotNull { index.byId[it] }.filter { it.kind == Kind.LIVE && it.group !in excluded && it.id !in shown }.take(6)
    }
    val mineShown = section == Section.LIVE && !gridView && !glass && group == ALL_FILTER && q.isEmpty() && (mineFav.isNotEmpty() || mineOften.isNotEmpty())
    // With a search: every match in the section (all of them from Home), best first (see
    // SearchIndex), and the best five for the row under the search box.
    // Channels that didn't work lately are left out of Live TV's rows and lists (8.24, see DeadChannels);
    // "Show" under a list's heading brings that list's back while it is open.
    var showDead by rememberSaveable(section, group) { mutableStateOf(false) }
    val deadMarks = state.dead[p.id]
    val deadIds = remember(deadMarks, state.settings.hideDead, now / 3_600_000) {
        if (!state.settings.hideDead) emptySet() else app.falak.player.data.DeadChannels.hidden(deadMarks, now)
    }
    val deadHere = remember(deadIds, group, groupMap, liveOwn, base, section, excluded) {
        if (section != Section.LIVE || deadIds.isEmpty() || group == null || group == FAV_FILTER) {
            0
        } else {
            // (11.3) Only those "Show" can show.
            (if (group == ALL_FILTER) base else (groupMap[group] ?: liveOwn[group]).orEmpty()).count { it.id in deadIds && it.group !in excluded }
        }
    }
    // (10.9) What this page of the lists is known by: its scroll and the remote's place are kept under it, one for each
    // group, order and search. The list shown says where it belongs ([Listed]), so the last group's list is never
    // drawn at the next one's place; the page come back to starts from the list it had.
    val placeKey = vm.listKey(section, group) + listOf(if (section == Section.FAVORITES) savedList else "", sort.name, if (everything) "*$q" else q).joinToString("|")
    SideEffect { vm.listsShown(placeKey) }
    val target = (if (everything) Section.HOME else section) to q.isEmpty()
    val result by produceState<Listed?>(
        remember { vm.lastListed?.takeIf { it.key == placeKey && it.index === index && it.excluded == excluded } },
        base, group, q, sort, excluded, groupMap, liveOwn[group ?: ""], favOfKind, section, deadIds, showDead, everything,
    ) {
        if (q.isNotEmpty()) delay(160)
        val searchedAt = android.os.SystemClock.elapsedRealtime()
        value = withContext(Dispatchers.Default) {
            val allowed: (Channel) -> Boolean = { ch -> excluded.isEmpty() || ch.group !in excluded }
            val out = when {
                // (Each film or series once, as the other lists show them: 8.35.)
                q.isNotEmpty() && (everything || section == Section.HOME || kind != null) ->
                    app.falak.player.data.Versions.oneEach(index.search.find(q, stop = { !isActive }) { ch -> (everything || kind == null || ch.kind == kind) && allowed(ch) }, index.titleKeys)
                q.isNotEmpty() -> SearchIndex.rank(base, q, allowed)
                else -> {
                    val src = when (group) {
                        null, ALL_FILTER -> base
                        FAV_FILTER -> favOfKind
                        // A collection of films (8.34, Films' "Collections" row).
                        else -> groupMap[group] ?: liveOwn[group] ?: if (group.startsWith(COLLECTION_FILTER)) {
                            index.collections.firstOrNull { it.name == group.removePrefix(COLLECTION_FILTER) }?.films.orEmpty()
                        } else {
                            emptyList()
                        }
                    }
                    val inGroup = if (excluded.isEmpty()) src else src.filter(allowed)
                    // (Favorites keep theirs: you chose them.)
                    if (section == Section.LIVE && group != FAV_FILTER && deadIds.isNotEmpty() && !showDead) inGroup.filter { it.id !in deadIds } else inGroup
                }
            }
            val top = if (q.isEmpty()) emptyList() else out.take(5)
            val sorted = when (if (everything) Sort.DEFAULT else sort) {
                Sort.DEFAULT -> out
                Sort.NEWEST -> out.sortedByDescending { it.added }
                // Compare without making a lowercase copy of a name on every comparison: on 100,000 films
                // that churned millions of strings.
                Sort.AZ -> out.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                Sort.RATING -> out.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            }
            Listed(placeKey, target, sorted, top, index, excluded)
        }
        // (8.69) How long a search took, for the device check (counts only, never what was typed).
        if (q.isNotEmpty()) android.util.Log.i("FalakTiming", "search: ${q.length} letters, ${value?.list?.size} found in ${android.os.SystemClock.elapsedRealtime() - searchedAt} ms")
    }
    LaunchedEffect(result) { result?.let { vm.lastListed = it } }
    val visible = result?.list
    val list = visible.orEmpty()
    val sorts = remember(base, isVod) {
        if (!isVod) emptyList() else Sort.entries.filter { s ->
            when (s) {
                Sort.NEWEST -> base.any { it.added > 0 }
                // (11.1) Reading "" or "0" as a number for every film of a list with no ratings took long; those are skipped.
                Sort.RATING -> base.any { f -> f.rating.any { it in '1'..'9' } && (f.rating.toDoubleOrNull() ?: 0.0) > 0 }
                else -> true
            }
        }
    }

    // The search box opened: names' sounds get worked out meanwhile, for searches in the other script.
    val searchOpen = vm.searchFocused || vm.query.isNotEmpty()
    // (8.69: on a quiet thread, and stopped when the search closes: it took the processor from the search itself.)
    LaunchedEffect(searchOpen, index) { if (searchOpen) withContext(QuietWork.dispatcher) { index.search.warmSounds(stop = { !isActive }) } }
    // The search bar is always there: "searching" just means something is typed.
    val searchOn = vm.query.isNotEmpty()
    // Coming back from the player: scroll to (and on TV focus) what was playing.
    val focusId = vm.focusId
    // Back on the lists: the remote goes back to the card it came from (TV; see ReturnFocus).
    LaunchedEffect(vm.listsShownAgain) { vm.onLibraryShown(placeKey) }
    val posters = isVod && (gridTv || glass || gridView && !(classic && isTv()))
    LaunchedEffect(vm.firstOf, result) {
        val wanted = vm.firstOf ?: return@LaunchedEffect
        val r = result?.takeIf { it.key == placeKey } ?: return@LaunchedEffect
        // (Gone elsewhere meanwhile, or back from the player: the remote's place is known.)
        if (r.key.startsWith(wanted) && vm.focusId == null) {
            vm.focusId = (r.list.firstOrNull { it.kind != Kind.LIVE || !isDividerName(it.name) } ?: r.list.firstOrNull())?.id
        }
        vm.firstOf = null
    }
    LaunchedEffect(focusId, visible) {
        val id = focusId ?: return@LaunchedEffect
        // (12.1) A phone's Glass category starts with a title across the page.
        val lead = if (glassVod && !tvForm) 1 else 0
        // Home, the search's page and the Films, Series and Live TV front pages put the remote back themselves.
        if (landing != null || liveFront || target.first == Section.HOME) {
            vm.focusId = null
            return@LaunchedEffect
        }
        val items = result?.takeIf { it.key == placeKey }?.list ?: return@LaunchedEffect
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) {
            vm.focusId = null
            return@LaunchedEffect
        }
        // (The tiles of your own channels are the list's first item.)
        // (10.9) Only when it isn't on screen already: the list stays exactly as it was left.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        if (posters || section == Section.LIVE && gridView) {
            val grid = vm.gridState(placeKey)
            val seen = grid.layoutInfo.visibleItemsInfo.any { it.index == idx + lead && it.offset.y + it.size.height / 2 in grid.layoutInfo.viewportStartOffset..grid.layoutInfo.viewportEndOffset }
            if (!seen) grid.scrollToItem(idx + lead)
        } else {
            val rows = vm.listState(placeKey)
            val row = idx + (if (mineShown) 1 else 0)
            val seen = rows.layoutInfo.visibleItemsInfo.any { it.index == row && it.offset + it.size / 2 in rows.layoutInfo.viewportStartOffset..rows.layoutInfo.viewportEndOffset }
            if (!seen) rows.scrollToItem((row - 2).coerceAtLeast(0))
        }
        delay(400)
        vm.focusId = null
    }
    // Opening something found by a search remembers the search (Recent, under the search box).
    val openFrom: (List<Channel>, Channel) -> Unit = { row, ch ->
        if (q.isNotEmpty()) vm.rememberSearch(q)
        when {
            ch.isSeriesFolder -> vm.openSeries(ch)
            ch.kind == Kind.MOVIE && index.byId.containsKey(ch.id) -> vm.openDetails(ch)
            // (11.3) An episode to go on with (Grid's Continue watching) plays by itself: "next" was another show's.
            ch.kind != Kind.LIVE -> onPlay(listOf(ch), ch)
            // The player steps through items of the same kind (never from a channel into a film).
            else -> onPlay(if (row.all { it.kind == ch.kind }) row else row.filter { it.kind == ch.kind }, ch)
        }
    }
    val openItem: (Channel) -> Unit = { ch -> openFrom(list, ch) }
    LaunchedEffect(q.isEmpty()) { if (q.isEmpty()) vm.searchFromHome = false }
    // Another section picked from the menu while searching closes the search (a section of its own opens), except
    // the one "See all" opened and Home (the results again).
    var lastSection by remember { mutableStateOf(section) }
    LaunchedEffect(section) {
        if (section != lastSection) {
            val seeAll = vm.searchFromHome && section == vm.seeAllSection
            val backFromSeeAll = !vm.searchFromHome && section == vm.seeAllFrom
            if (!seeAll && !backFromSeeAll && section != Section.HOME) {
                if (vm.query.isNotEmpty()) {
                    vm.query = ""
                    vm.searchFromHome = false
                }
                // (12.2) Its box too, with nothing typed in it: it stayed open over the next pages.
                cinemaSearchOpen = false
            }
            if (!vm.searchFromHome) vm.seeAllFrom = null
            lastSection = section
        }
    }
    // Recent searches show while the search bar (or the row itself) has the focus.
    var assistFocused by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { vm.searchFocused = false } }
    val showRecent = !vm.kidsActive && (vm.searchFocused || assistFocused)

    // (9.8) Grid: Home is only where the search shows; with nothing searched Live TV opens instead.
    LaunchedEffect(gridTv, section, vm.query.isEmpty(), cinemaSearchOpen) {
        if (gridTv && section == Section.HOME && vm.query.isEmpty() && !cinemaSearchOpen) {
            sections.firstOrNull { it == Section.LIVE || it == Section.MOVIES || it == Section.SERIES }?.let { vm.openSection(it) }
        }
    }
    // (11.3) Grid's pages that aren't channels or posters (Favorites, Recently watched) had no way out: no menu along the top,
    // and nothing opened Grid's. Left at the page's edge (below), Back and the Menu key open it.
    var menuByBack by remember { mutableStateOf(false) }
    val gridPage = gridTv && kind == null && section != Section.HOME && vm.query.isEmpty() && !cinemaSearchOpen
    val onMenuKey by rememberUpdatedState {
        val here = vm.query.isEmpty() && !cinemaSearchOpen && !vm.choosingProfile && !vm.choosingPlaylist && !vm.startingUp
        if (here) {
            gridPanel = if (gridPanel == GridPanel.MENU) GridPanel.NONE else GridPanel.MENU
            menuByBack = false
        }
        here
    }
    DisposableEffect(gridTv) {
        val key: (() -> Boolean)? = if (gridTv) ({ onMenuKey() }) else null
        MenuFocus.gridMenu = key
        onDispose { if (MenuFocus.gridMenu === key) MenuFocus.gridMenu = null }
    }
    BackHandler(enabled = searchOn || vm.hasBehind || (if (tabletLive || glassLive) false else if (classic) vm.group != null else group != null) || (liveFront && vm.liveFolder != null) || (!gridTv && section != Section.HOME && Section.HOME in sections)) {
        when {
            // "See all" from the results: back to them (over the section that was open), search kept.
            searchOn && vm.searchFromHome -> {
                vm.searchFromHome = false
                vm.section = vm.seeAllFrom ?: Section.HOME
            }
            searchOn -> vm.query = ""
            // (10.9) Opened from a row of Home, or from More: back there.
            vm.hasBehind -> vm.back()
            group != null && !tabletLive && !glassLive -> {
                // (10.9) The front page again, with the remote on what it was opened from: a chip, a collection, "See all".
                val card = if (gridTv || !tvForm) null else vm.frontCard(section)
                // The Films or Series front page again, with the remote on the chip picked.
                if (isVod) vm.returnFocus = ReturnFocus(GROUP_ROW, group.takeUnless { it == ALL_FILTER } ?: ALL_CHIP)
                // Live TV's rows again, with the remote on the row that was opened.
                if (section == Section.LIVE) {
                    vm.returnFocus = when (group) {
                        ALL_FILTER -> ReturnFocus(GROUP_ROW, ALL_CHIP)
                        FAV_FILTER -> favLive.firstOrNull()?.let { ReturnFocus(LIVE_FAV_ROW, it.id) }
                        else -> groupMap[group]?.firstOrNull { !isDividerName(it.name) }?.let { ReturnFocus(group, it.id) }
                    }
                }
                if (card != null) vm.returnFocus = card
                // (11.3) Grid: a collection was opened from the page of collections.
                if (gridTv && group.startsWith(COLLECTION_FILTER)) {
                    vm.returnFocus = ReturnFocus(null, "collection:" + group.removePrefix(COLLECTION_FILTER))
                    vm.group = COLLECTIONS_GROUP
                } else {
                    vm.group = null
                }
            }
            // Live TV's rows with a folder picked: every group's rows again.
            liveFront && vm.liveFolder != null -> vm.liveFolder = null
            // (10.5, the owner: moving between pages easier) TV: Back first brings the remote up to the menu (onto
            // this page's icon); Back again goes Home.
            MenuFocus.bringUp() -> Unit
            else -> {
                vm.section = Section.HOME
                // (12.2) The remote is in the menu: onto Home too (it stayed lit on the page just left).
                if (MenuFocus.inMenu) MenuFocus.asked++
            }
        }
    }

    // (After the page's own Back, so these come before it: with a group open, Back closed that and left the panel standing.)
    val gridPanelOpen = gridPanel != GridPanel.NONE || gridPanelForTest != GridPanel.NONE
    BackHandler(enabled = gridPage && !gridPanelOpen && !vm.hasBehind) {
        gridPanel = GridPanel.MENU
        menuByBack = true
    }
    BackHandler(enabled = gridPanelOpen) {
        gridPanel = GridPanel.NONE
        gridPanelForTest = GridPanel.NONE
        // (Where Back brought the menu, Back again is the first page, as from the menu along the top. Right stays here.)
        if (gridPage && menuByBack && !vm.hasBehind) {
            sections.firstOrNull { it == Section.LIVE || it == Section.MOVIES || it == Section.SERIES }?.let { vm.openSection(it, remote = true) }
        }
    }

    val tv = isTv()
    // The live channel watched last (never one from a hidden or locked group), for the phone's bar under Live TV.
    val lastId = state.lastLive[state.mine(p.id)]
    val lastWatched = remember(lastId, index, excluded) {
        lastId?.let { index.byId[it] }?.takeIf { it.kind == Kind.LIVE && it.group !in excluded }
    }
    val miniOpen by MiniPlayerState.request.collectAsStateWithLifecycle()

    // Everything under the top bar: progress, errors, Home or the section's lists.
    @Composable
    fun Body(modifier: Modifier) {
        Column(modifier) {
            // A playlist update (asked for or automatic) says so above the lists, which stay usable;
            // then "Playlist updated" for a few seconds, or why it didn't work.
            val err = vm.error?.takeIf { index.all.isNotEmpty() }
            val note = vm.updateNote
            when {
                (vm.loading || vm.refreshing) && index.all.isNotEmpty() -> {
                    UpdateLine("Updating playlist…", Muted)
                    BusyLine(Modifier.fillMaxWidth().padding(top = 4.dp).height(2.dp))
                }
                err != null -> UpdateLine("Couldn't update the playlist: $err", MaterialTheme.colorScheme.error)
                note != null && note.ok ->
                    UpdateLine(if (note.added > 0) "Playlist updated · ${note.added} new" else "Playlist updated", Muted)
                note != null && vm.loadedAt > 0 ->
                    UpdateLine("Couldn't update the playlist · last updated ${ageText(vm.loadedAt)}", MaterialTheme.colorScheme.error)
            }
            if (index.all.isNotEmpty()) {
                val chipSeen: ((String?, String) -> Unit)? = remember(placeKey, tv) { if (tv) ({ row, id -> vm.noteCard(placeKey, row, id) }) else null }
                CompositionLocalProvider(
                    LocalCardSeen provides chipSeen,
                    LocalReturnFocus provides vm.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 },
                ) { SearchAssist(
                    query = vm.query,
                    recent = vm.recentSearches,
                    showRecent = showRecent,
                    top = result?.top.orEmpty(),
                    onRecent = { vm.query = it },
                    onClearRecent = { vm.clearRecentSearches() },
                    onOpen = { ch -> openFrom(listOf(ch), ch) },
                    modifier = Modifier.onFocusChanged { assistFocused = it.hasFocus },
                ) }
            }

            when {
                vm.loading && index.all.isEmpty() -> Centered {
                    val step by vm.loadProgress.collectAsStateWithLifecycle()
                    CircularProgressIndicator(color = Signal, strokeWidth = 2.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (vm.fromSaved) "Opening your playlist" else "Downloading your playlist",
                        fontFamily = Serif, fontSize = 18.sp, color = Paper,
                    )
                    Text(
                        when {
                            // The provider's server failed part-way: say so, rather than seem stuck.
                            step.retry > 0 -> "Your provider's server is slow to answer. Trying again (${step.retry} of ${Downloads.TRIES})…"
                            step.count > 0 -> "${countLabel(step.count)} so far"
                            vm.fromSaved -> "From the copy saved on this device."
                            else -> "Big playlists take a moment the first time."
                        },
                        fontSize = 13.sp, lineHeight = 19.sp, color = Muted, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                vm.error != null && index.all.isEmpty() -> Centered {
                    Text("Something went wrong", fontFamily = Serif, fontSize = 20.sp, color = Paper)
                    Spacer(Modifier.height(6.dp))
                    Text(vm.error.orEmpty(), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    Spacer(Modifier.height(16.dp))
                    PaperButton("Try again") { vm.open(p, refresh = true) }
                    // No internet: what's downloaded still plays.
                    if (!vm.kidsActive && downloads.any { it.state == app.falak.player.data.OfflineState.DONE }) {
                        Spacer(Modifier.height(10.dp))
                        GhostButton("Watch your downloads", downloadIcon()) { vm.screen = Screen.DOWNLOADS }
                    }
                }
                else -> AnimatedContent(
                    targetState = target,
                    transitionSpec = {
                        if (tv) {
                            // TV: one quick fade; the old page goes at once (no two full pages drawn together).
                            fadeIn(tween(150)).togetherWith(ExitTransition.None)
                        } else {
                            (fadeIn(tween(260, delayMillis = 60)) + slideInVertically(tween(320)) { it / 40 })
                                .togetherWith(fadeOut(tween(140)))
                        }
                    },
                    label = "section",
                    modifier = Modifier.fillMaxSize().padding(top = if (glassLive && !tvForm) 0.dp else 8.dp),
                ) { (shown, noQuery) ->
                    // (10.9) This page's own list and its scroll; the page fading away keeps what it had.
                    val held = remember { arrayOfNulls<Listed>(1) }
                    result?.let { if (it.target == (shown to noQuery)) held[0] = it }
                    val mine = held[0]
                    val visible = mine?.list
                    val list = visible.orEmpty()
                    val key = mine?.key ?: placeKey
                    val rowsAt = vm.listState(key)
                    val gridAt = vm.gridState(key)
                    val seen: ((String?, String) -> Unit)? = remember(key, tv) { if (tv) ({ row, id -> vm.noteCard(key, row, id) }) else null }
                    CompositionLocalProvider(LocalCardSeen provides seen) {
                    if (shown == Section.HOME && noQuery && classic) {
                        // (8.75) Classic's own Home: the channel watched last, your channels, Continue watching.
                        ClassicHome(vm, state, excluded, epg, now, onPlay)
                    } else if (shown == Section.HOME && noQuery) {
                        HomeContent(vm, state, excluded, epg, now, onPlay)
                    } else if (shown == Section.HOME) {
                        ComeBackCards(vm) { SearchResults(vm, state, q, visible, excluded, epg, now, openFrom, rowsAt) }
                    } else if (glass && noQuery && shown == Section.LIVE) {
                        // (12.1) Glass: one page, whatever the group (it is a tab).
                        val own = remember(liveOwn, favOfKind.isEmpty()) {
                            listOfNotNull(
                                if (favOfKind.isNotEmpty()) GlassTab(FAV_FILTER, "Favorites") else null,
                                if (RECENT_LIVE_GROUP in liveOwn) GlassTab(RECENT_LIVE_GROUP, "Recently watched") else null,
                                if (SPORTS_GROUP in liveOwn) GlassTab(SPORTS_GROUP, "Sports today", press = true) else null,
                                if (FILMS_NOW_GROUP in liveOwn) GlassTab(FILMS_NOW_GROUP, "Films on now") else null,
                                if (OFTEN_GROUP in liveOwn) GlassTab(OFTEN_GROUP, "Often on now") else null,
                            )
                        }
                        val open = group ?: ALL_FILTER
                        val tabs = remember(own, groupMap, latelyGroups, locked, liveTree, open in groupMap, open.takeIf { it in groupMap }) {
                            glassTabs(own + GlassTab(ALL_FILTER, "All channels"), groupMap.keys, latelyGroups, locked, open, { if (it == REPLAY_GROUP) "Replay" else liveTree.title(it) })
                        }
                        val pick: (String) -> Unit = { g -> if (g == ALL_FILTER) selectGroup(null) else selectGroup(g) }
                        if (tvForm) GlassLive(
                            vm, stage, visible, tabs, open, favSet, epg, now, rowsAt,
                            livePreview = state.settings.livePreview, level = state.settings.glassLevel,
                            lastId = lastId, focusId = focusId,
                            onGroup = pick,
                            // (The remote stays on the tabs: its list comes under them.)
                            onGroupRest = { g -> vm.openGroup(Section.LIVE, g) },
                            onOpen = openItem, onLongPress = { ch -> vm.listSheetFor = ch },
                            onGroups = { gridPanel = GridPanel.GROUPS },
                            onOptions = groupOptions,
                            dead = deadHere, deadShown = showDead, onDead = { showDead = !showDead },
                            covered = gridPanel != GridPanel.NONE,
                        ) else {
                            val tapped = vm.peekAt[key]
                            LaunchedEffect(tapped) { if (tapped != null) vm.glassOn = tapped }
                            val onSide = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
                            if (tablet && onSide) FalakTheme(dark = true, accent = currentAccentKey(), glass = true) { GlassTabletLive(
                                vm, visible, tabs, open, favSet, epg, now, rowsAt,
                                livePreview = state.settings.livePreview,
                                pickedId = tapped ?: vm.glassOn ?: lastId, tapped = tapped != null,
                                onPick = { ch ->
                                    vm.glassOn = ch.id
                                    vm.peekAt[key] = ch.id
                                },
                                onGroup = pick,
                                onOpen = { ch -> openFrom(if (list.any { it.id == ch.id }) list else index.groupsOf(Kind.LIVE)[ch.group].orEmpty().ifEmpty { listOf(ch) }, ch) },
                                onLongPress = { ch -> vm.listSheetFor = ch },
                                onOptions = groupOptions,
                                onStar = { ch -> vm.onStar(ch) },
                            ) { m ->
                                GroupColumn(
                                    groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked, selectGroup, groupOptions, { vm.screen = Screen.GROUPS },
                                    onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                                    modifier = m, listState = vm.listState("groups|" + Section.LIVE.name), own = liveOwn,
                                )
                            } } else GlassPhoneLive(
                                vm, visible, tabs, open, favSet, epg, now, rowsAt,
                                livePreview = state.settings.livePreview,
                                pickedId = tapped ?: vm.glassOn ?: lastId, tapped = tapped != null,
                                onPick = { ch ->
                                    vm.glassOn = ch.id
                                    vm.peekAt[key] = ch.id
                                },
                                onGroup = pick,
                                onOpen = { ch -> openFrom(if (list.any { it.id == ch.id }) list else index.groupsOf(Kind.LIVE)[ch.group].orEmpty().ifEmpty { listOf(ch) }, ch) },
                                onLongPress = { ch -> vm.listSheetFor = ch },
                                onGroups = { groupFinderOpen = true },
                                onOptions = groupOptions,
                                onGuide = { vm.screen = Screen.GUIDE },
                                // (12.2) Here, not on Home: Back from the search is Live TV again (it left the app).
                                onSearch = { cinemaSearchOpen = true },
                                onStar = { ch -> vm.onStar(ch) },
                                dead = deadHere, deadShown = showDead, onDead = { showDead = !showDead },
                            )
                        }
                    } else if (glass && !tvForm && !tablet && noQuery && (shown == Section.MOVIES || shown == Section.SERIES)) {
                        // (12.1) Glass on a phone: "For you" and the categories as tabs, over the page itself.
                        val films = shown == Section.MOVIES
                        val open = group ?: FOR_YOU
                        val tabs = remember(films, groupMap, locked, open, favOfKind.isEmpty()) {
                            val first = listOfNotNull(
                                GlassTab(FOR_YOU, "For you"),
                                if (favOfKind.isNotEmpty()) GlassTab(FAV_FILTER, "Favorites") else null,
                                GlassTab(ALL_FILTER, if (films) "All films" else "All series"),
                                if (open.startsWith(COLLECTION_FILTER)) GlassTab(open, open.removePrefix(COLLECTION_FILTER)) else null,
                            )
                            glassTabs(first, groupMap.keys, emptyList(), locked, open, { it }, most = 60)
                        }
                        Column(Modifier.fillMaxSize()) {
                            GlassTabs(
                                tabs, open, onAll = { groupFinderOpen = true },
                                onPick = { g -> if (g == FOR_YOU) vm.openGroup(shown, null) else if (g == ALL_FILTER) selectGroup(null) else selectGroup(g) },
                                onOptions = groupOptions, side = 0.dp,
                            )
                            if (group == null) MarqueeBrowse(
                                vm, state, shown, groupMap, excluded, locked,
                                onOpen = openFrom, onPlay = onPlay, onGroup = selectGroup, onGroupOptions = groupOptions,
                            ) else if (visible != null) GlassCategory(
                                vm, tabs.firstOrNull { it.key == open }?.label ?: open, list, gridAt, state.progress, me, series = !films,
                                sorts = sorts, sort = sort,
                                onOpen = openItem,
                                onPlay = { ch -> if (ch.isSeriesFolder) vm.openSeries(ch) else onPlay(listOf(ch), ch) },
                                onLongPress = { ch -> vm.listSheetFor = ch },
                                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    } else if (glass && tvForm && noQuery && group != null && (shown == Section.MOVIES || shown == Section.SERIES)) {
                        // (12.1) Glass on a TV: the category's title and its groups over the picture of the one the remote is on.
                        val films = shown == Section.MOVIES
                        val open = group
                        val tabs = remember(films, groupMap, locked, open, favOfKind.isEmpty()) {
                            val first = listOfNotNull(
                                GlassTab(FOR_YOU, "For you"),
                                if (favOfKind.isNotEmpty()) GlassTab(FAV_FILTER, "Favorites") else null,
                                GlassTab(ALL_FILTER, if (films) "All films" else "All series"),
                                if (open.startsWith(COLLECTION_FILTER)) GlassTab(open, open.removePrefix(COLLECTION_FILTER)) else null,
                            )
                            glassTabs(first, groupMap.keys, emptyList(), locked, open, { it }, most = 60)
                        }
                        var spot by remember(key) { mutableStateOf<Channel?>(null) }
                        val head = spot ?: list.firstOrNull()
                        LaunchedEffect(head) { if (head != null) vm.spotlight[shown] = head }
                        Column(Modifier.fillMaxSize()) {
                            if (head != null) GridTitleHead(
                                vm, head, state.progress[progressKey(me, head.id)],
                                kicker = "${tabs.firstOrNull { it.key == open }?.label.orEmpty()} · ${countLabel(list.size)}",
                                series = !films, modifier = Modifier.padding(start = 4.dp), clock = false,
                            ) { if (sorts.size > 1) SortMenu(sorts, sort) { vm.sort = it } }
                            GlassTabs(
                                tabs, open, onAll = null,
                                onPick = { g -> if (g == FOR_YOU) vm.openGroup(shown, null) else if (g == ALL_FILTER) selectGroup(null) else selectGroup(g) },
                                onOptions = groupOptions, side = 0.dp,
                            )
                            CompositionLocalProvider(LocalSpotlight provides { ch, _ -> spot = ch }, LocalPosterCaptions provides false) {
                                if (visible != null) PosterGrid(
                                    list, gridAt, state.progress, me, focusId, openItem,
                                    { ch -> vm.listSheetFor = ch }, Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        }
                    } else if (tablet && !glass && noQuery && shown == Section.LIVE) {
                        val picked = vm.peekAt[key]
                        val wanted = picked ?: lastId
                        val at = remember(list, wanted) {
                            val i = list.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
                            (i until list.size).firstOrNull { !isDividerName(list[it].name) } ?: i
                        }
                        val one = list.getOrNull(at)
                        TabletLive(
                            vm, groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked, liveOwn,
                            onSelect = selectGroup, onOptions = groupOptions,
                            onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                            title = when (pickedGroup) {
                                null -> "All channels"
                                FAV_FILTER -> "Favorites"
                                else -> liveTree.title(pickedGroup)
                            },
                            count = list.size,
                            shown = one, number = at + 1, tapped = picked != null,
                            epg = epg, now = now,
                            livePreview = state.settings.livePreview,
                            isFav = one != null && one.id in favSet,
                            onWatch = { one?.let(openItem) },
                        ) { m ->
                            Column(m) {
                                if (deadHere > 0) {
                                    androidx.compose.material3.TextButton(onClick = { showDead = !showDead }) {
                                        Text(deadWords(deadHere, showDead), fontFamily = Sans, fontSize = 13.sp, color = Muted)
                                    }
                                }
                                if (visible != null) ChannelList(
                                    list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                    progress = state.progress, playlistId = state.mine(p.id),
                                    onOpen = { ch -> if (one?.id == ch.id) openItem(ch) else vm.peekAt[key] = ch.id },
                                    onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                    focusId = focusId, modifier = Modifier.weight(1f).fillMaxWidth(),
                                    peek = true, peekCompact = true, shownId = one?.id,
                                )
                            }
                        }
                    } else if (classic && noQuery && group == null && shown == Section.LIVE) {
                        ClassicGroupsPage(
                            vm = vm,
                            back = vm.classicLiveGroup?.takeIf { it == FAV_FILTER || it in groupMap || it in liveOwn },
                            title = p.name,
                            groups = groupMap, tree = liveTree, total = visibleTotal, favorites = favLive.size,
                            locked = locked, onSelect = selectGroup,
                            onOptions = groupOptions,
                            onManage = { vm.screen = Screen.GROUPS },
                            own = liveOwn,
                            onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                            last = lastWatched,
                            epg = epg, now = now,
                            livePreview = state.settings.livePreview,
                            onPlay = { ch -> openFrom(index.groupsOf(Kind.LIVE)[ch.group]?.takeIf { l -> l.any { it.id == ch.id } } ?: listOf(ch), ch) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (noQuery && group == null && shown == Section.LIVE) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                LiveRows(
                                    vm, groupMap, liveTree, visibleTotal, favLive, mineOften, latelyGroups, locked, deadIds,
                                    // A TV names the channel watched last, then your favorites, until the remote is on a card.
                                    featured = remember(lastWatched, mineFav, groupMap, locked, deadIds) {
                                        (listOfNotNull(lastWatched) + mineFav).distinctBy { it.id }.take(5).ifEmpty {
                                            // (8.54, seen on the TV emulator) Nothing watched yet and no favorites: the
                                            // first channels, not an empty space above the rows.
                                            groupMap.entries.asSequence().filter { it.key !in locked && !ADULT_GROUP.containsMatchIn(it.key) }
                                                .flatMap { it.value.asSequence() }
                                                .filter { !isDividerName(it.name) && it.id !in deadIds }
                                                .take(5).toList()
                                        }
                                    },
                                    epg = epg, now = now,
                                    onPlay = openFrom,
                                    onGroup = selectGroup,
                                    onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                                    onLongPress = { ch -> vm.listSheetFor = ch },
                                )
                            }
                            // Phones held upright: the channel watched last, one tap away under the rows.
                            if (lastWatched != null && miniOpen == null && LocalShell.current == ShellMode.BAR) {
                                ResumeBar(lastWatched, Epg.current(epg[lastWatched.epgKey], now)) {
                                    onPlay(index.groupsOf(Kind.LIVE)[lastWatched.group]?.takeIf { l -> l.any { it.id == lastWatched.id } } ?: listOf(lastWatched), lastWatched)
                                }
                            }
                        }
                    } else if (noQuery && group == null && (shown == Section.MOVIES || shown == Section.SERIES)) {
                        MarqueeBrowse(
                            // (A tablet's own first categories are rows of this page already.)
                            vm, state, shown, if (tablet) plainGroups else groupMap, excluded, locked,
                            onOpen = openFrom,
                            onPlay = onPlay,
                            onGroup = selectGroup,
                            onGroupOptions = groupOptions,
                        )
                    } else {
                        // (11.3) Grid's Favorites and Recently watched: Left with nothing more on the left opens the menu.
                        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                        val leftOpensMenu = if (gridTv && shown.kind == null && noQuery) Modifier.onKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft) return@onKeyEvent false
                            if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)) {
                                gridPanel = GridPanel.MENU
                                menuByBack = false
                            }
                            true
                        } else Modifier
                        BoxWithConstraints(Modifier.fillMaxSize().then(leftOpensMenu)) {
                            val wide = maxWidth >= 720.dp
                            val roomy = maxWidth >= 1000.dp
                            val asGrid = shown.name in state.settings.gridSections && !(shown == Section.LIVE && ownLivePage)
                            // TV, Live TV as a list (8.43, the owner's picture): the picture and what's on above
                            // the list, one bar for the group, the view, sorting and search (no chips, no column).
                            // 8.59 (the owner: phones the same as the TV): a phone's lists of channels too, the picture
                            // above them; a tap shows a channel there, a second tap (or a tap on it) full screen.
                            val compact = !tv && !wide
                            // The Classic look on a TV (8.60): the picture, what's on, and the channels' programmes.
                            val classicTv = classic && tv && wide && shown == Section.LIVE && noQuery
                            val classicVod = classic && !gridTv && tv && wide && (shown == Section.MOVIES || shown == Section.SERIES) && noQuery
                            val gridVod = gridTv && wide && (shown == Section.MOVIES || shown == Section.SERIES) && noQuery
                            val peek = !classicTv && shown == Section.LIVE && (tv && wide || compact) && noQuery && !asGrid
                            // Classic (8.61): the groups are Live TV's first page; going "to the groups" goes back there.
                            val openGroups: () -> Unit = { if (gridTv) gridPanel = GridPanel.GROUPS else if (classic) vm.group = null else groupFinderOpen = true }
                            val groupsVisible = showGroups && q.isEmpty() && groupMap.size > 1
                            val content: @Composable (Modifier) -> Unit = { m ->
                                when {
                                    visible == null -> Box(m)
                                    classicTv -> Box(m) {
                                        ClassicLive(
                                            vm = vm,
                                            list = list,
                                            groupTitle = when (pickedGroup) {
                                                null -> "All channels"
                                                FAV_FILTER -> "Favorites"
                                                else -> liveTree.title(pickedGroup)
                                            },
                                            favIds = favSet,
                                            epg = epg,
                                            now = now,
                                            state = rowsAt,
                                            livePreview = state.settings.livePreview,
                                            focusId = focusId,
                                            onOpen = openItem,
                                            onLongPress = { ch -> vm.listSheetFor = ch },
                                            onGroups = openGroups,
                                            modifier = Modifier.fillMaxSize(),
                                            grid = gridTv,
                                            dead = deadHere,
                                            deadShown = showDead,
                                            onDead = { showDead = !showDead },
                                        )
                                    }
                                    peek -> Box(m) {
                                        // (10.9) A phone: what was tapped is kept with the list, and is the channel
                                        // watched last after zapping in the player.
                                        var remoteOn by remember { mutableStateOf<String?>(null) }
                                        val focusedId = if (compact) vm.peekAt[key] else remoteOn
                                        var here by remember { mutableStateOf(false) }
                                        // Opened full screen from here: no picture until the remote moves on.
                                        var opened by remember { mutableStateOf(false) }
                                        LaunchedEffect(focusedId) { if (focusedId == null || focusedId != vm.focusId) opened = false }
                                        val wanted = focusedId ?: peekFocusedForTest ?: if (compact) lastId else null
                                        // (8.54) Never a divider line in the picture above: the channel after it.
                                        val at = remember(list, wanted) {
                                            val i = list.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
                                            (i until list.size).firstOrNull { !isDividerName(list[it].name) } ?: i
                                        }
                                        val focusedCh = list.getOrNull(at)
                                        val head: @Composable (Modifier) -> Unit = { size ->
                                            LivePeekHead(
                                                vm = vm,
                                                ch = focusedCh,
                                                number = at + 1,
                                                epg = epg,
                                                now = now,
                                                // A phone has no remote resting on a row: what was tapped plays.
                                                // 8.63: a phone on Wi-Fi plays it without a tap (mobile data: after one).
                                                active = (if (compact) focusedId != null || !onMobileData(LocalContext.current) else here) && !opened,
                                                livePreview = state.settings.livePreview,
                                                onOpen = { focusedCh?.let { ch -> opened = true; openItem(ch) } },
                                                modifier = if (compact) size else Modifier.fillMaxWidth().height(PEEK_HEIGHT.withText()),
                                                compact = compact,
                                            )
                                        }
                                        val under: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
                                            PeekBar(
                                                title = when (pickedGroup) {
                                                    null -> "All channels"
                                                    FAV_FILTER -> "Favorites"
                                                    else -> liveTree.title(pickedGroup)
                                                },
                                                count = list.size,
                                                onGroups = if (groupMap.size > 1 || favOfKind.isNotEmpty()) openGroups else null,
                                                sorts = sorts,
                                                sort = sort,
                                                onSort = { vm.sort = it },
                                                onGrid = { vm.setGridView(shown, true) },
                                                onGuide = { vm.screen = Screen.GUIDE },
                                                onSearch = { cinemaSearchOpen = true },
                                                compact = compact,
                                                modifier = Modifier,
                                            )
                                            if (deadHere > 0) {
                                                androidx.compose.material3.TextButton(onClick = { showDead = !showDead }) {
                                                    Text(
                                                        deadWords(deadHere, showDead),
                                                        fontFamily = Sans,
                                                        fontSize = 13.sp,
                                                        color = Muted,
                                                    )
                                                }
                                            }
                                            ChannelList(
                                                list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                                progress = state.progress, playlistId = state.mine(p.id),
                                                onOpen = { ch ->
                                                    if (compact && focusedId != ch.id) {
                                                        // First tap: in the picture above; the next one: full screen.
                                                        vm.peekAt[key] = ch.id
                                                        opened = false
                                                    } else {
                                                        opened = true
                                                        openItem(ch)
                                                    }
                                                },
                                                onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                                focusId = focusId, modifier = Modifier.weight(1f).fillMaxWidth(),
                                                onFocus = { ch -> remoteOn = ch.id },
                                                peek = true,
                                                peekCompact = compact,
                                                shownId = if (compact) focusedCh?.id else null,
                                            )
                                        }
                                        // (11.1) A phone on its side: the picture across the width filled the screen, with no
                                        // channel to be seen. It is on the left there, as on the page of groups (10.7).
                                        val screen = androidx.compose.ui.platform.LocalConfiguration.current
                                        if (compact && screen.screenWidthDp > screen.screenHeightDp) {
                                            Row(Modifier.fillMaxSize().onFocusChanged { here = it.hasFocus }) {
                                                head(Modifier.width(minOf(screen.screenWidthDp.dp * 0.42f, (screen.screenHeightDp.dp - 170.dp).coerceAtLeast(80.dp) * 16f / 9f)))
                                                Spacer(Modifier.width(18.dp))
                                                Column(Modifier.weight(1f).fillMaxHeight(), content = under)
                                            }
                                        } else {
                                            Column(Modifier.fillMaxSize().onFocusChanged { here = it.hasFocus }) {
                                                head(Modifier.fillMaxWidth())
                                                Spacer(Modifier.height(8.dp))
                                                under()
                                            }
                                        }
                                    }
                                    // TV, Live TV as a list: the channel the remote is on, beside it.
                                    shown == Section.LIVE && tv && wide && !asGrid -> {
                                        var focusedId by remember { mutableStateOf<String?>(null) }
                                        var here by remember { mutableStateOf(false) }
                                        // Opened full screen from here: no preview until the remote moves on.
                                        var opened by remember { mutableStateOf(false) }
                                        LaunchedEffect(focusedId) { opened = false }
                                        val focusedCh = remember(list, focusedId) { list.firstOrNull { it.id == focusedId } ?: list.firstOrNull() }
                                        Row(m.onFocusChanged { here = it.hasFocus }) {
                                            ChannelList(
                                                list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                                progress = state.progress, playlistId = state.mine(p.id),
                                                onOpen = { ch -> opened = true; openItem(ch) }, onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                                focusId = focusId, modifier = Modifier.weight(0.6f).fillMaxHeight(),
                                                onFocus = { ch -> focusedId = ch.id },
                                                header = if (mineShown) ({
                                                    YourChannels(
                                                        mineFav, mineOften, epg, now,
                                                        onOpen = { row, ch -> opened = true; openFrom(row, ch) },
                                                        onLongPress = { ch -> vm.listSheetFor = ch },
                                                        onFocus = { ch -> focusedId = ch.id },
                                                    )
                                                }) else null,
                                            )
                                            Spacer(Modifier.width(24.dp))
                                            LivePreviewPane(
                                                vm = vm,
                                                ch = focusedCh,
                                                list = list,
                                                epg = epg,
                                                now = now,
                                                active = here && !opened,
                                                livePreview = state.settings.livePreview,
                                                onPlay = { l, ch -> opened = true; openFrom(l, ch) },
                                                modifier = Modifier.weight(0.4f).fillMaxHeight(),
                                            )
                                        }
                                    }
                                    shown.kind != null && !asGrid -> ChannelList(
                                        list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                        progress = state.progress, playlistId = state.mine(p.id),
                                        onOpen = openItem, onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                        focusId = focusId, modifier = m,
                                        header = if (mineShown && shown == Section.LIVE) ({
                                            YourChannels(mineFav, mineOften, epg, now, onOpen = openFrom, onLongPress = { ch -> vm.listSheetFor = ch }, onFocus = null)
                                        }) else null,
                                    )
                                    shown == Section.LIVE -> ChannelGrid(
                                        list, epg, now, gridAt, openItem, { ch -> vm.listSheetFor = ch }, m,
                                    )
                                    isVod -> PosterGrid(
                                        list, gridAt, state.progress, me, focusId, openItem,
                                        { ch -> vm.listSheetFor = ch }, m,
                                    )
                                    shown == Section.FAVORITES -> Column(m) {
                                        if (noQuery) {
                                            ListChips(lists, favIds.size, savedList, { vm.savedList = it }, { editList = it }) { newList = true }
                                        }
                                        ChannelList(
                                            list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                            progress = state.progress, playlistId = state.mine(p.id),
                                            onOpen = openItem, onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                            focusId = focusId, modifier = Modifier.weight(1f).fillMaxWidth(),
                                            emptyText = if (savedList == DEFAULT_LIST) "Tap the star on any channel, film or series to add it to Favorites."
                                            else "This list is empty. Long-press any channel, film or series and tick this list.",
                                        )
                                    }
                                    else -> ChannelList(
                                        list = list, favIds = favSet, epg = epg, now = now, state = rowsAt,
                                        progress = state.progress, playlistId = state.mine(p.id),
                                        onOpen = openItem, onFav = { ch -> vm.onStar(ch) }, onLongPress = { ch -> vm.listSheetFor = ch },
                                        focusId = focusId, modifier = m,
                                    )
                                }
                            }
                            // A header with the count, sort and grid/list, then the groups as chips
                            // with counts (the menu already takes the left).
                            Column(Modifier.fillMaxSize()) {
                                if (peek || classicTv) {
                                    content(Modifier.weight(1f).fillMaxWidth())
                                } else if (gridVod) {
                                    // (9.8) Grid: the categories beside the posters; Left on the categories opens the menu.
                                    ClassicCategories(
                                        label = if (shown == Section.MOVIES) "Films" else "Series",
                                        groups = groupMap, tree = liveTree, total = visibleTotal, favorites = favOfKind.size,
                                        selected = if (pickedGroup?.startsWith(COLLECTION_FILTER) == true) COLLECTIONS_GROUP else pickedGroup,
                                        locked = locked, onSelect = selectGroup,
                                        onOptions = groupOptions,
                                        onManage = { vm.screen = Screen.GROUPS },
                                        onLeft = { gridPanel = GridPanel.MENU },
                                        groupsAt = vm.listState("groups|" + shown.name),
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                    ) { cm ->
                                        // (10.5) Above the posters: the title the remote is on (Grid.kt), not a heading.
                                        var gridSpot by remember(list) { mutableStateOf<Channel?>(null) }
                                        var gridFinish by remember(pickedGroup) { mutableStateOf(false) }
                                        val headCh = gridSpot?.takeIf { f -> list.any { it.id == f.id } } ?: list.firstOrNull()
                                        val groupTitle = when (pickedGroup) {
                                            null -> if (shown == Section.MOVIES) "All films" else "All series"
                                            FAV_FILTER -> "Favorites"
                                            BECAUSE_GROUP -> gridBecause?.let { becauseTitle(it.first) } ?: "Because you watched"
                                            else -> pickedGroup.removePrefix(COLLECTION_FILTER).removePrefix("\u25B6 ").removePrefix("\u2726 ")
                                        }
                                        if (pickedGroup == COLLECTIONS_GROUP) {
                                            // (11.3) The collections themselves; OK on one opens its films (Back: here again).
                                            Column(cm) {
                                                WithClock {
                                                    SectionHead(
                                                        title = groupTitle,
                                                        count = gridCollections.size,
                                                        unit = if (gridCollections.size == 1) "collection" else "collections",
                                                        sorts = emptyList(),
                                                        sort = sort,
                                                        onSort = {},
                                                        grid = null,
                                                        onGrid = {},
                                                    )
                                                }
                                                ComeBackCards(vm) {
                                                    CollectionGrid(gridCollections, gridAt, Modifier.weight(1f).fillMaxWidth()) { c ->
                                                        vm.sort = Sort.DEFAULT
                                                        selectGroup(COLLECTION_FILTER + c.name)
                                                        // (The card is gone: the remote goes to the first film.)
                                                        vm.focusId = c.films.first().id
                                                    }
                                                }
                                            }
                                        } else Box(cm) {
                                            if (headCh != null) GridArt(vm, headCh, Modifier.align(Alignment.TopEnd))
                                            Column(Modifier.fillMaxSize()) {
                                            if (headCh == null) {
                                                WithClock {
                                                    SectionHead(
                                                        title = groupTitle,
                                                        count = list.size,
                                                        unit = if (shown == Section.MOVIES) (if (list.size == 1) "film" else "films") else "series",
                                                        sorts = sorts,
                                                        sort = sort,
                                                        onSort = { vm.sort = it },
                                                        grid = null,
                                                        onGrid = { vm.setGridView(shown, it) },
                                                    )
                                                }
                                            } else {
                                                GridTitleHead(
                                                    vm, headCh, state.progress[progressKey(me, headCh.id)],
                                                    kicker = "$groupTitle · ${list.size}",
                                                    series = shown == Section.SERIES,
                                                    // (11.3) As at the end of the other looks' Continue watching.
                                                    under = { if (pickedGroup == CONTINUE_GROUP && list.size >= 2) GhostButton("What can I finish?", modifier = Modifier.background(Ink.copy(alpha = 0.7f), RoundedCornerShape(50))) { gridFinish = true } },
                                                ) { if (sorts.size > 1) SortMenu(sorts, sort) { vm.sort = it } }
                                            }
                                            if (gridFinish) {
                                                FinishDialog(list, state.progress, me, onDismiss = { gridFinish = false }) { ch ->
                                                    gridFinish = false
                                                    onPlay(listOf(ch), ch)
                                                }
                                            }
                                            CompositionLocalProvider(LocalSpotlight provides { ch, _ -> gridSpot = ch }) {
                                                PosterGrid(
                                                    list, gridAt, state.progress, me, focusId, openItem,
                                                    { ch -> vm.listSheetFor = ch }, Modifier.weight(1f).fillMaxWidth(),
                                                    minCell = 124.dp,
                                                )
                                            }
                                            }
                                        }
                                    }
                                } else if (tablet && noQuery && (shown == Section.MOVIES || shown == Section.SERIES)) {
                                    // (12.0) A tablet: the categories beside the posters.
                                    val films = shown == Section.MOVIES
                                    ClassicCategories(
                                        label = if (films) "Films" else "Series",
                                        groups = groupMap, tree = liveTree, total = visibleTotal, favorites = favOfKind.size,
                                        selected = if (pickedGroup?.startsWith(COLLECTION_FILTER) == true) COLLECTIONS_GROUP else pickedGroup,
                                        locked = locked, onSelect = selectGroup,
                                        onOptions = groupOptions,
                                        onManage = { vm.screen = Screen.GROUPS },
                                        groupsAt = vm.listState("groups|" + shown.name),
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                    ) { cm ->
                                        Column(cm) {
                                            val collections = pickedGroup == COLLECTIONS_GROUP
                                            SectionHead(
                                                title = when (pickedGroup) {
                                                    null -> if (films) "All films" else "All series"
                                                    FAV_FILTER -> "Favorites"
                                                    BECAUSE_GROUP -> gridBecause?.let { becauseTitle(it.first) } ?: "Because you watched"
                                                    else -> pickedGroup.removePrefix(COLLECTION_FILTER).removePrefix("\u25B6 ").removePrefix("\u2726 ")
                                                },
                                                count = if (collections) gridCollections.size else list.size,
                                                unit = when {
                                                    collections -> if (gridCollections.size == 1) "collection" else "collections"
                                                    films -> if (list.size == 1) "film" else "films"
                                                    else -> "series"
                                                },
                                                sorts = if (collections) emptyList() else sorts,
                                                sort = sort,
                                                onSort = { vm.sort = it },
                                                grid = null,
                                                onGrid = {},
                                            )
                                            if (collections) CollectionGrid(gridCollections, gridAt, Modifier.weight(1f).fillMaxWidth()) { c ->
                                                vm.sort = Sort.DEFAULT
                                                selectGroup(COLLECTION_FILTER + c.name)
                                            } else PosterGrid(
                                                list, gridAt, state.progress, me, focusId, openItem,
                                                { ch -> vm.listSheetFor = ch }, Modifier.weight(1f).fillMaxWidth(),
                                                minCell = if (roomy) 150.dp else 116.dp,
                                            )
                                        }
                                    }
                                } else if (classicVod) {
                                    // Classic (8.75, "option A" of the pictures): category buttons on top, the titles as a
                                    // list and the one the remote is on beside it (was 8.60's categories beside a grid).
                                    ClassicVodPage(
                                        vm = vm,
                                        series = shown == Section.SERIES,
                                        groups = groupMap, total = visibleTotal, favorites = favOfKind.size,
                                        selected = pickedGroup, onSelect = selectGroup,
                                        list = list,
                                        head = {
                                            SectionHead(
                                                title = when (pickedGroup) {
                                                    null -> if (shown == Section.MOVIES) "All films" else "All series"
                                                    FAV_FILTER -> "Favorites"
                                                    else -> pickedGroup.removePrefix(COLLECTION_FILTER)
                                                },
                                                count = list.size,
                                                unit = if (shown == Section.MOVIES) (if (list.size == 1) "film" else "films") else "series",
                                                sorts = sorts,
                                                sort = sort,
                                                onSort = { vm.sort = it },
                                                grid = null,
                                                onGrid = { vm.setGridView(shown, it) },
                                            )
                                        },
                                        rows = rowsAt,
                                        focusId = focusId,
                                        onOpen = { ch -> if (ch.isSeriesFolder) vm.openSeries(ch) else vm.openDetails(ch) },
                                        // (11.3) By itself, as on its page and in Cinema (the whole category was its queue).
                                        onPlay = { ch -> onPlay(listOf(ch), ch) },
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        onLongPress = { ch -> vm.listSheetFor = ch },
                                        watched = { ch -> state.progress[progressKey(me, ch.id)] },
                                        locked = locked,
                                        onOptions = groupOptions,
                                        onManage = { vm.screen = Screen.GROUPS },
                                    )
                                } else {
                                WithClock(gridTv && noQuery) { SectionHead(
                                    title = when {
                                        !noQuery -> "Results"
                                        // A group of a folder is named with it ("UK · Sports").
                                        shown == Section.LIVE -> when (pickedGroup) {
                                            null -> "All channels"
                                            FAV_FILTER -> "Favorites"
                                            else -> liveTree.title(pickedGroup)
                                        }
                                        // (11.4) The category's name when one is picked, as on a TV's Classic (it said "All films").
                                        shown == Section.MOVIES -> when (pickedGroup) {
                                            null -> "All films"
                                            FAV_FILTER -> "Favorites"
                                            else -> if (pickedGroup.startsWith(COLLECTION_FILTER)) pickedGroup.removePrefix(COLLECTION_FILTER) + " collection" else pickedGroup
                                        }
                                        shown == Section.SERIES -> when (pickedGroup) {
                                            null -> "All series"
                                            FAV_FILTER -> "Favorites"
                                            else -> pickedGroup
                                        }
                                        shown == Section.RECENT -> "Recently watched"
                                        else -> shown.label
                                    },
                                    count = list.size,
                                    unit = when (shown) {
                                        Section.LIVE -> if (list.size == 1) "channel" else "channels"
                                        Section.MOVIES -> if (list.size == 1) "film" else "films"
                                        Section.SERIES -> "series"
                                        else -> if (list.size == 1) "item" else "items"
                                    },
                                    sorts = sorts,
                                    sort = sort,
                                    onSort = { vm.sort = it },
                                    grid = if (shown.kind != null && !(shown == Section.LIVE && ownLivePage)) asGrid else null,
                                    onGrid = { vm.setGridView(shown, it) },
                                ) }
                                if (shown == Section.LIVE && noQuery && deadHere > 0) {
                                    androidx.compose.material3.TextButton(onClick = { showDead = !showDead }) {
                                        Text(
                                            deadWords(deadHere, showDead),
                                            fontFamily = Sans,
                                            fontSize = 13.sp,
                                            color = Muted,
                                        )
                                    }
                                }
                                val groupsWanted = groupsVisible || (showGroups && q.isEmpty() && favOfKind.isNotEmpty())
                                // TV, Live TV as a list: three columns (groups, channels, what's on), so the
                                // groups are a column beside the channels rather than chips above them.
                                val columns = groupsWanted && shown == Section.LIVE && tv && wide && !asGrid
                                if (groupsWanted && !columns) {
                                    if (manyGroups && shown == Section.LIVE) {
                                        // Many groups: a short row and a window to find one, not hundreds of chips.
                                        GroupBar(
                                            groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked, latelyGroups, selectGroup,
                                            groupOptions, { vm.screen = Screen.GROUPS },
                                        ) { groupFinderOpen = true }
                                    } else {
                                        FilterChips(groupMap, visibleTotal, favOfKind.size, pickedGroup, locked, selectGroup, groupOptions) { vm.screen = Screen.GROUPS }
                                    }
                                }
                                if (columns) {
                                    Row(Modifier.weight(1f).fillMaxWidth()) {
                                        GroupColumn(
                                            groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked, selectGroup,
                                            groupOptions, { vm.screen = Screen.GROUPS },
                                            onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                                            listState = vm.listState("groups|" + shown.name),
                                            modifier = Modifier.width(if (liveTree.hasFolders) 204.dp else 184.dp).fillMaxHeight(),
                                        )
                                        Spacer(Modifier.width(18.dp))
                                        content(Modifier.weight(1f).fillMaxHeight())
                                    }
                                } else {
                                    content(Modifier.weight(1f).fillMaxWidth())
                                }
                                // Phones held upright, Live TV: the channel watched last, one tap away under
                                // the list (not while it is already playing small in the corner).
                                if (shown == Section.LIVE && noQuery && lastWatched != null && miniOpen == null && LocalShell.current == ShellMode.BAR) {
                                    ResumeBar(lastWatched, Epg.current(epg[lastWatched.epgKey], now)) {
                                        val row = list.takeIf { l -> l.any { it.id == lastWatched.id } }
                                            ?: index.groupsOf(Kind.LIVE)[lastWatched.group]
                                            ?: listOf(lastWatched)
                                        onPlay(row, lastWatched)
                                    }
                                }
                                } // (not peek)
                            }
                        }
                    }
                    }
                }
            }

        }
    }

    SidebarFrame(
        vm, state, p, section,
        // (12.1) Glass: a TV's categories have the picture behind them too; a phone's Films and Series start with their rows.
        if (glassVod) section.takeIf { tvForm } else landing,
        excluded, hasDownloads = !vm.kidsActive && downloads.isNotEmpty(),
        behind = if (glassLive && tvForm) ({ GlassBackdrop(vm, stage, state.settings.glassLevel) }) else null,
        full = glassLive && !tvForm,
    ) { m -> Body(m) }

    // (9.8) The Grid look on a TV: the groups (Live TV) and the menu over the page, from the left.
    val panel = if (gridPanelForTest != GridPanel.NONE) gridPanelForTest else gridPanel
    if ((gridTv || glassLive && tvForm) && panel != GridPanel.NONE) {
        val close = {
            gridPanel = GridPanel.NONE
            gridPanelForTest = GridPanel.NONE
            // (12.1) Glass: the remote goes back to the channel it left.
            if (glassLive && vm.firstOf == null) vm.focusId = stage.about?.id
        }
        if (section == Section.LIVE) {
            GridGroupsPanel(
                groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked,
                own = liveOwn,
                onFind = if (manyGroups) ({ groupFinderOpen = true }) else null,
                menuOpen = panel == GridPanel.MENU,
                onSelect = selectGroup,
                onOptions = groupOptions,
                onManage = { vm.screen = Screen.GROUPS },
                onMenu = { gridPanel = GridPanel.MENU },
                onClose = close,
            ) { mm -> GridMenuPanel(vm, state, mm) { if (panel == GridPanel.MENU) gridPanel = GridPanel.GROUPS else close() } }
        } else {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = close))
                GridMenuPanel(vm, state, Modifier.width(200.dp).fillMaxHeight(), onClose = close)
            }
        }
    }

    editList?.let { l -> ListEditDialog(vm, l) { editList = null } }
    if (newList) {
        NewListDialog(onDismiss = { newList = false }) { name ->
            vm.createList(name, null)?.let { vm.savedList = it }
            newList = false
        }
    }

    groupMenu?.let { g ->
        GroupMenu(vm, kind, g) { groupMenu = null }
    }

    if (groupFinderOpen && (kind == Kind.LIVE || glassVod)) {
        GroupFinderDialog(
            groupMap, liveTree, visibleTotal, favOfKind.size, pickedGroup, locked, latelyGroups,
            onPick = { g ->
                groupFinderOpen = false
                // (Classic's page of groups: back from it, the remote is on this one.)
                if (g != SPORTS_GROUP && kind == Kind.LIVE) vm.classicLiveGroup = g
                selectGroup(g)
            },
            onOptions = { g ->
                if (!vm.kidsActive && (g == REPLAY_GROUP || !isOwnGroup(g))) {
                    groupFinderOpen = false
                    groupMenu = g
                }
            },
            onManage = {
                groupFinderOpen = false
                vm.screen = Screen.GROUPS
            },
            onDismiss = { groupFinderOpen = false },
            all = when (kind) { Kind.MOVIE -> "All films"; Kind.SERIES -> "All series"; else -> "All channels" },
            own = liveOwn,
        )
    }

    pinForGroup?.let { g ->
        PinDialog(
            title = "Enter PIN to open “$g”",
            onDismiss = { pinForGroup = null },
            onSubmit = { pin ->
                val ok = vm.tryUnlock(pin)
                if (ok) {
                    vm.openGroup(section, g, toFirst)
                    pinForGroup = null
                }
                ok
            },
        )
    }
}

/** Groups currently hidden behind the parental PIN for the open playlist. */
@Composable
fun rememberLockedGroups(vm: LibraryViewModel, state: AppState): Set<String> {
    val p = vm.playlist
    val s = state.settings
    val active = p != null && s.pin.isNotEmpty() && !vm.unlocked
    val explicit = if (p != null) s.lockedGroups[p.id].orEmpty() else emptyList()
    val all = vm.channels
    return remember(all, active, explicit, s.lockAdult) {
        if (!active) {
            emptySet()
        } else {
            all.mapTo(LinkedHashSet()) { it.group }
                .filterTo(HashSet()) { g -> g in explicit || (s.lockAdult && ADULT_GROUP.containsMatchIn(g)) }
        }
    }
}

/** Phones, under the Live TV list: the channel watched last and what's on it now; a tap plays it. */
@Composable
private fun ResumeBar(ch: Channel, current: Program?, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 8.dp)
            .clip(shape)
            .background(Ink3)
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(64.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(Ink2), contentAlignment = Alignment.Center) {
            LogoOr(ch.shownLogo, null, ContentScale.Fit, Modifier.fillMaxSize(0.8f)) { Initials(ch.name, 13.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull("Last watched", current?.title?.takeIf { it.isNotBlank() }).joinToString("  ·  "),
                fontFamily = Sans,
                fontSize = 12.sp,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Filled.PlayArrow, contentDescription = "Watch ${ch.name}", tint = Paper, modifier = Modifier.size(28.dp))
    }
}

/** (11.3) A list's heading with the time at its right: Grid's pages have no menu along the top to show it. */
@Composable
private fun WithClock(on: Boolean = true, head: @Composable () -> Unit) {
    if (!on) {
        head()
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { head() }
        Clock(Modifier.padding(start = 16.dp))
    }
}

/** (11.3) Grid's Films: the collections found in the films' names, as cards. */
@Composable
private fun CollectionGrid(
    list: List<app.falak.player.data.Collections.Collection>,
    state: LazyGridState,
    modifier: Modifier,
    onOpen: (app.falak.player.data.Collections.Collection) -> Unit,
) {
    val remote = rememberGridRemote()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        state = state,
        modifier = modifier.gridRemote(remote, state, list.size),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        gridItemsIndexed(list, key = { _, c -> "c:" + c.name }) { i, c -> Box(Modifier.gridCard(remote, i)) { CollectionCard(c, onClick = { onOpen(c) }, width = null) } }
    }
}

@Composable
private fun PosterGrid(
    list: List<Channel>,
    state: LazyGridState,
    progress: Map<String, Watch>,
    playlistId: String,
    focusId: String?,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    modifier: Modifier,
    /** The Grid look's films and series: four in a row beside the categories (11.4; 10.5 had five smaller ones). */
    minCell: androidx.compose.ui.unit.Dp? = null,
) {
    if (list.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Nothing here yet", color = Muted) }
        return
    }
    val remote = rememberGridRemote()
    LazyVerticalGrid(
        // The Sidebar look fits more, smaller posters per row (with their details underneath).
        columns = GridCells.Adaptive(
            when {
                minCell != null -> minCell
                LocalCardDetails.current -> if (isTv()) 116.dp else 100.dp
                isTv() -> 140.dp
                else -> 108.dp
            },
        ),
        state = state,
        modifier = modifier.gridRemote(remote, state, list.size),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        gridItemsIndexed(list, key = { _, ch -> ch.id }) { i, ch ->
            PosterCard(
                ch, progress[progressKey(playlistId, ch.id)], onClick = { onOpen(ch) }, modifier = Modifier.gridCard(remote, i), width = null,
                focusMe = ch.id == focusId, onLongClick = { onLongPress(ch) },
            )
        }
    }
}

@Composable
private fun ChannelList(
    list: List<Channel>,
    favIds: Set<String>,
    epg: Map<String, List<Program>>,
    now: Long,
    state: LazyListState,
    progress: Map<String, Watch>,
    playlistId: String,
    onOpen: (Channel) -> Unit,
    onFav: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    focusId: String?,
    modifier: Modifier,
    emptyText: String = "Nothing here yet",
    /** The remote moved onto a row. */
    onFocus: ((Channel) -> Unit)? = null,
    /** Drawn above the first row, scrolling with the list (Live TV's tiles of your own channels). */
    header: (@Composable () -> Unit)? = null,
    /** TV, Live TV under the picture (8.43): wide rows with now and next, the one under the remote white. */
    peek: Boolean = false,
    /** 8.59: a phone's rows under the picture (two lines, no "next"); [shownId] = the one in the picture. */
    peekCompact: Boolean = false,
    shownId: String? = null,
) {
    if (list.isEmpty()) {
        Box(modifier.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Text(emptyText, color = Muted, textAlign = TextAlign.Center)
        }
        return
    }
    // The remote goes round: down on the last one comes back to the first.
    val loop = rememberFocusLoop()
    // (10.9) TV: the row the remote is on, for coming back to this list from any page.
    val seen = LocalCardSeen.current
    fun noted(ch: Channel): Modifier =
        if (seen == null && onFocus == null) Modifier else Modifier.onFocusChanged {
            if (it.hasFocus) seen?.invoke(null, ch.id)
            if (it.isFocused) onFocus?.invoke(ch)
        }
    LazyColumn(
        modifier.focusLoop(loop, state, list.size, offset = if (header != null) 1 else 0),
        state = state,
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        if (header != null) item(key = "__header") { header() }
        itemsIndexed(list, key = { _, ch -> ch.id }) { i, ch ->
            if (peek) {
                val programs = epg[ch.epgKey]
                if (peekCompact) {
                    PhonePeekRow(i + 1, ch, Epg.current(programs, now), ch.id in favIds, now, ch.id == shownId, { onOpen(ch) }, { onLongPress(ch) }, Modifier.loopItem(loop, i))
                    return@itemsIndexed
                }
                PeekRow(
                    i + 1, ch, Epg.current(programs, now), Epg.next(programs, now), ch.id in favIds, now, { onOpen(ch) }, { onLongPress(ch) }, ch.id == focusId,
                    Modifier.loopItem(loop, i).then(noted(ch)),
                )
                return@itemsIndexed
            }
            val current = if (ch.kind == Kind.LIVE) Epg.current(epg[ch.epgKey], now) else null
            val watched = if (ch.kind != Kind.LIVE) progress[progressKey(playlistId, ch.id)] else null
            ChannelRow(
                i + 1, ch, current, watched, ch.id in favIds, now, { onOpen(ch) }, { onFav(ch) }, { onLongPress(ch) }, ch.id == focusId,
                Modifier.loopItem(loop, i).then(noted(ch)),
            )
            Rule()
        }
    }
}

/** Editorial list row: number, logo, name, what's on now with time left, a quiet star. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun ChannelRow(
    number: Int,
    ch: Channel,
    current: Program?,
    watched: Watch?,
    isFav: Boolean,
    now: Long,
    onClick: () -> Unit,
    onFav: () -> Unit,
    onLongClick: () -> Unit,
    focusMe: Boolean,
    modifier: Modifier,
) {
    // 8.57 ("C" on phones): rounder, and the channel you were on is lit glass.
    val shape = RoundedCornerShape(12.dp)
    val isLive = ch.kind == Kind.LIVE
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusMe) {
        if (focusMe) {
            delay(120)
            runCatching { focus.requestFocus() }
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (focusMe) {
                    Modifier.background(Paper.copy(alpha = GLASS_LIT_FILL * 0.6f), shape).border(1.dp, Paper.copy(alpha = 0.5f), shape)
                } else {
                    Modifier
                },
            )
            .focusRequester(focus)
            .focusRing(shape)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The provider's divider lines ("##### NEWS #####", 8.54): a quiet heading as on a TV, not a channel
        // with a logo, programmes and a star.
        if (isLive && isDividerName(ch.name)) {
            Spacer(Modifier.width(34.dp))
            Text(
                ch.name.trim { !it.isLetterOrDigit() }.ifBlank { ch.name },
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                color = Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
        if (isLive) {
            Text(
                "$number",
                style = Tabular.copy(fontSize = 13.sp),
                color = Faint,
                textAlign = TextAlign.End,
                modifier = Modifier.width(34.dp).padding(end = 10.dp),
            )
        }
        Box(
            Modifier
                .size(if (isLive) 56.dp else 46.dp, if (isLive) 42.dp else 68.dp)
                .clip(RoundedCornerShape(if (isLive) 10.dp else 6.dp))
                .background(Ink3),
            contentAlignment = Alignment.Center,
        ) {
            LogoOr(
                url = ch.shownLogo,
                contentDescription = null,
                contentScale = if (isLive) ContentScale.Fit else ContentScale.Crop,
                modifier = if (isLive) Modifier.fillMaxSize().padding(5.dp) else Modifier.fillMaxSize(),
            ) { Initials(ch.name, if (isLive) 14.sp else 13.sp) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ch.name,
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Paper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // Tidy channel list: the quality the provider's name gave.
                ch.tidyQuality?.let {
                    Text("  $it", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.sp, color = Amber)
                }
                if (ch.hasCatchup) {
                    Text("  REPLAY", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.sp, color = Muted)
                }
            }
            when {
                current != null -> {
                    Text(
                        "${current.title}  ·  ${minutesLeft(current, now)}",
                        fontFamily = Sans,
                        fontSize = 12.sp,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val length = (current.stop - current.start).coerceAtLeast(1L).toFloat()
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(4.dp)).background(Hairline)) {
                        Box(Modifier.fillMaxWidth(((now - current.start) / length).coerceIn(0f, 1f)).height(3.dp).clip(RoundedCornerShape(4.dp)).background(Along))
                    }
                }
                !isLive -> {
                    Text(
                        ch.info.ifBlank { listOfNotNull(ratingLabel(ch.rating), ch.group).joinToString("  ·  ") },
                        fontFamily = Sans,
                        fontSize = 12.sp,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (watched != null && watched.dur > 0) {
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(Hairline)) {
                            Box(Modifier.fillMaxWidth((watched.pos.toFloat() / watched.dur).coerceIn(0f, 1f)).height(2.dp).background(Along))
                        }
                    }
                }
                else -> Text(ch.group, fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1)
            }
        }
        IconButton(onClick = onFav) {
            Icon(
                Icons.Filled.Star,
                contentDescription = if (isFav) "In your lists" else "Save",
                tint = if (isFav) Amber else Faint.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
        }
    }
}

/**
 * TV, Live TV under the picture (8.43, the owner's picture): number, logo, name and quality, what's on now
 * with how far it is, then what's next. The row the remote is on turns white and says "Full screen"
 * (OK opens it); a favorite has its star.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PeekRow(
    number: Int,
    ch: Channel,
    current: Program?,
    next: Program?,
    isFav: Boolean,
    now: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    focusMe: Boolean,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    val focus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(focusMe) {
        if (focusMe) {
            delay(120)
            runCatching { focus.requestFocus() }
        }
    }
    val timeFormat = rememberTimeFormat()
    // (Screen tests: rows can't take the focus in touch mode, so the one named is drawn as if it had.)
    val focused = hasFocus || (peekFocusedForTest != null && ch.id == peekFocusedForTest)
    // (11.3) By day the row under the remote is dark with light words, as a button is: white on the pale page didn't show.
    val night = LocalPalette.current.dark
    val dark = if (night) Color(0xFF121110) else Ink
    val ink = if (focused) dark else Paper
    val soft = if (focused) dark.copy(alpha = 0.62f) else Muted
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .height(40.dp)
            .focusRequester(focus)
            .onFocusChanged { hasFocus = it.isFocused }
            .clip(shape)
            .background(
                when {
                    focused -> if (night) Color.White else Paper
                    focusMe -> Signal.copy(alpha = 0.10f)
                    else -> Color.Transparent
                },
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The provider's divider lines ("##### NEWS #####"): a quiet heading, no number, logo or programmes.
        if (isDividerName(ch.name)) {
            Spacer(Modifier.width(40.dp))
            Text(
                ch.name.trim { !it.isLetterOrDigit() }.ifBlank { ch.name },
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                color = if (focused) soft else Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
        Text("$number", style = Tabular.copy(fontSize = 13.sp), color = if (focused) soft else Faint, maxLines = 1, modifier = Modifier.width(40.dp))
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(Ink3),
            contentAlignment = Alignment.Center,
        ) {
            LogoOr(
                url = ch.shownLogo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
            ) { Initials(ch.name, 10.sp) }
        }
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(0.30f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                ch.name,
                fontFamily = Sans,
                fontSize = 15.sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            ch.tidyQuality?.let { q ->
                Spacer(Modifier.width(7.dp))
                Text(
                    q,
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = soft,
                    maxLines = 1,
                    modifier = Modifier.border(1.dp, soft.copy(alpha = 0.6f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(0.38f)) {
            Text(
                current?.title ?: "",
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (current != null && current.stop > current.start) {
                val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
                Box(
                    Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp)
                        .then(if (focused) Modifier.thinProgress(done, dark, dark.copy(alpha = 0.14f)) else Modifier.thinProgress(done)),
                )
            }
        }
        Spacer(Modifier.width(18.dp))
        Box(Modifier.weight(0.32f), contentAlignment = Alignment.CenterEnd) {
            if (focused) {
                Text("Full screen", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = dark, maxLines = 1)
            } else if (next != null) {
                Text(
                    "${timeFormat.format(java.util.Date(next.start))} ${next.title}",
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (isFav) Icon(painterResource(R.drawable.ic_pl_star_outline), contentDescription = "Favorite", tint = if (focused) dark else Amber, modifier = Modifier.size(17.dp))
        }
        } // (not a divider)
    }
}

/**
 * 8.59, a phone's channel under the picture (the TV's [PeekRow] on a narrow screen): number, logo, name, what's on
 * now with how far it is; the one in the picture is lit glass ("Tap again for full screen").
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PhonePeekRow(
    number: Int,
    ch: Channel,
    current: Program?,
    isFav: Boolean,
    now: Long,
    shown: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .heightIn(min = 60.dp)
            .clip(shape)
            .then(
                if (shown) {
                    Modifier.background(tint(if (LocalPalette.current.dark) GLASS_LIT_FILL else GLASS_FILL)).border(1.dp, tint(GLASS_EDGE * 3), shape)
                } else {
                    Modifier
                },
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isDividerName(ch.name)) {
            Text(
                ch.name.trim { !it.isLetterOrDigit() }.ifBlank { ch.name },
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                color = Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 34.dp).weight(1f),
            )
            return@Row
        }
        Text("$number", style = Tabular.copy(fontSize = 13.sp), color = if (shown) Paper else Faint, maxLines = 1, modifier = Modifier.width(34.dp))
        Box(Modifier.size(width = 52.dp, height = 40.dp).clip(RoundedCornerShape(8.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(url = ch.shownLogo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp)) {
                Initials(ch.name, 12.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                QualityMark(ch)
            }
            Text(
                if (shown) "Tap again for full screen" else current?.title.orEmpty(),
                fontFamily = Sans,
                fontSize = 13.sp,
                color = if (shown) Paper else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (current != null && current.stop > current.start) {
                val done = ((now - current.start).toFloat() / (current.stop - current.start)).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).thinProgress(done))
            }
        }
        if (isFav) {
            Spacer(Modifier.width(10.dp))
            Icon(painterResource(R.drawable.ic_pl_star_outline), contentDescription = "Favorite", tint = Amber, modifier = Modifier.size(17.dp))
        }
    }
}

/** Screen tests: the TV list row drawn as under the remote (see [PeekRow]). */
internal var peekFocusedForTest by mutableStateOf<String?>(null)

/** One quiet line above the lists about the playlist's update. */
@Composable
private fun UpdateLine(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
    )
}
