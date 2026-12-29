package app.falak.player.ui

import android.os.Bundle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProduceStateScope
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.falak.player.data.Channel
import app.falak.player.data.LibraryIndex
import app.falak.player.data.SeriesInfo
import app.falak.player.data.VodInfo

/*
 * Coming back to where you were (10.9; the owner: "it doesn't remember what I had open and doesn't return to it when
 * I go back: in Settings, after watching a channel, anywhere"). One memory for every page, phone and TV, every look:
 *
 *  - The way back ([Place], LibraryViewModel.back): opening a page keeps the one it was opened from, as it stood (its
 *    section and group, its Settings page and row, its film or series). Back shows it again. Pages opened from the
 *    menu or the tabs go back to the lists.
 *  - Each page keeps its own state (scrolls, chips, typed text) until it is closed: a SaveableStateHolder in
 *    MainActivity, by the page's number ([Place.uid]). The lists' scrolls are in the view model, one for each group.
 *  - TV: the card or row the remote was on, by page ([LocalCardSeen]); coming back puts the remote on it.
 *  - Rows worked out away from the screen (popular, collections…) start from what they last showed ([keptState]): a
 *    page that came back without them for a moment lost its place.
 *  - Android closing the app in the background ([SavedPlaces]): within half an hour the same page opens again.
 *
 * Not remembered on purpose: what was typed in a search once it is closed, windows, the guide's hour (it opens on
 * now), anything after another profile or playlist is chosen, groups behind the PIN, and after leaving the app.
 */

/** The lists' page number in the state holder: there is only ever one of it. */
internal const val LISTS_UID = 0L

/** A page as it stood when another was opened from it. */
internal class Place(
    val screen: Screen,
    val uid: Long,
    val section: Section = Section.HOME,
    val group: String? = null,
    val folder: String? = null,
    val sort: Sort = Sort.DEFAULT,
    val list: String = app.falak.player.data.DEFAULT_LIST,
    val page: SettingsPage? = null,
    val focus: String? = null,
    /** The Settings page opened straight from another page: Back from it leaves Settings. */
    val entry: SettingsPage? = null,
    val film: Channel? = null,
    val film2: VodInfo? = null,
    val series: Channel? = null,
    val series2: SeriesInfo? = null,
    val person: PersonOpen? = null,
    val arrange: LibraryViewModel.ArrangeTarget? = null,
)

/** Pages that can be behind themselves (a film opened from a film's page); the others are only once on the way back. */
internal val STACKED_SCREENS = setOf(Screen.DETAILS, Screen.SERIES, Screen.PERSON, Screen.SETTINGS)

/** The way back never grows longer than this. */
internal const val MAX_TRAIL = 30

/** What the lists show and where it belongs, so an old list is never shown at another one's place. */
internal class Listed(
    val key: String,
    /** The section shown, and whether nothing is searched. */
    val target: Pair<Section, Boolean>,
    val list: List<Channel>,
    val top: List<Channel>,
    val index: LibraryIndex,
    val excluded: Set<String>,
)

/** A group of the app's own ("All", Favorites, Replay, Recently added, a collection), not one of the provider's. */
internal fun isOwnGroup(g: String): Boolean =
    g.startsWith("\u0000") || g in OWN_GROUPS

/** TV: told which card or row (its row and id) the remote is on, so coming back puts it there again. */
internal val LocalCardSeen = staticCompositionLocalOf<((String?, String) -> Unit)?> { null }

/** The page has just been come back to: it keeps its scroll, and its first button doesn't take the remote. */
internal val LocalComingBack = staticCompositionLocalOf { false }

/** The number of the page around ([Place.uid]). */
internal val LocalPlaceUid = staticCompositionLocalOf { LISTS_UID }

/** The "See all" of a row, for coming back to it (see [ReturnFocus]). */
internal const val SEE_ALL = "\u0000see-all"

/**
 * Around a page opened over the lists (a film, an actor, Downloads…): the TV's remote comes back to the card it was
 * on when Back shows the page again.
 */
@Composable
internal fun PageMemory(vm: LibraryViewModel, uid: Long, content: @Composable () -> Unit) {
    val tv = isTv()
    val key = "page|$uid"
    val back = remember(uid) { vm.cameBackTo == uid }
    val card = remember(uid) { if (back && tv) vm.cardAt(key) else null }
    val target = remember(uid) { androidx.compose.runtime.mutableStateOf(card) }
    LaunchedEffect(uid) {
        if (target.value != null) {
            kotlinx.coroutines.delay(2_500)
            target.value = null
        }
    }
    val seen: ((String?, String) -> Unit)? = remember(uid, tv) { if (tv) ({ row, id -> vm.noteCard(key, row, id) }) else null }
    CompositionLocalProvider(
        LocalCardSeen provides seen,
        LocalReturnFocus provides target.value,
        LocalComingBack provides back,
        LocalPlaceUid provides uid,
        content = content,
    )
}

/** Around cards of the lists that aren't in a front page (search results, Classic's Home): the same for them. */
@Composable
internal fun ComeBackCards(vm: LibraryViewModel, content: @Composable () -> Unit) {
    val tv = isTv()
    val returning = vm.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 }
    LaunchedEffect(vm.returnFocus) {
        if (vm.returnFocus != null) {
            kotlinx.coroutines.delay(2_500)
            vm.returnFocus = null
        }
    }
    CompositionLocalProvider(LocalReturnFocus provides returning, content = content)
}

/** produceState that starts from what [name] last gave, so a page come back to has all its rows at once. */
@android.annotation.SuppressLint("ProduceStateDoesNotAssignValue") // [producer] does
@Composable
internal fun <T> keptState(vm: LibraryViewModel, name: String, empty: T, vararg keys: Any?, producer: suspend ProduceStateScope<T>.() -> Unit): State<T> {
    val state = produceState(remember { vm.kept(name, empty) }, *keys, producer = producer)
    LaunchedEffect(name, state.value) { vm.keep(name, state.value) }
    return state
}

/**
 * The place kept while the app is in the background (MainActivity.onSaveInstanceState), in case Android closes it:
 * names and numbers only, never an address.
 */
internal class SavedPlaces(
    val at: Long,
    val playlistId: String,
    val profile: String,
    val places: List<Bundle>,
    val lists: Bundle,
    val grids: Bundle,
    val cards: Bundle,
) {
    fun toBundle() = Bundle().apply {
        putLong("at", at)
        putString("playlist", playlistId)
        putString("profile", profile)
        putParcelableArrayList("places", ArrayList(places))
        putBundle("lists", lists)
        putBundle("grids", grids)
        putBundle("cards", cards)
    }

    companion object {
        const val KEY = "places"

        /** Older than this, the app starts afresh. */
        const val FRESH_MS = 30 * 60_000L

        fun of(b: Bundle?): SavedPlaces? {
            b ?: return null
            @Suppress("DEPRECATION")
            val places = b.getParcelableArrayList<Bundle>("places") ?: return null
            return SavedPlaces(
                b.getLong("at"), b.getString("playlist") ?: return null, b.getString("profile").orEmpty(), places,
                b.getBundle("lists") ?: Bundle(), b.getBundle("grids") ?: Bundle(),
                b.getBundle("cards") ?: Bundle(),
            )
        }

        fun pack(p: Place) = Bundle().apply {
            putString("screen", p.screen.name)
            putLong("uid", p.uid)
            putString("section", p.section.name)
            putString("group", p.group)
            putString("folder", p.folder)
            putString("sort", p.sort.name)
            putString("list", p.list)
            putString("page", p.page?.name)
            putString("focus", p.focus)
            putString("entry", p.entry?.name)
            putString("item", (if (p.screen == Screen.SERIES) p.series else if (p.screen == Screen.DETAILS) p.film else null)?.id)
            putString("person", p.person?.name)
        }

        /** The page kept in [b], or null when it can't be opened again (its film is gone, or its group is in [excluded]: it needs a PIN). */
        fun unpack(b: Bundle, index: LibraryIndex, excluded: Set<String>): Place? {
            val screen = Screen.entries.firstOrNull { it.name == b.getString("screen") } ?: return null
            val item = b.getString("item")?.let { index.byId[it] }
            val person = b.getString("person")
            when (screen) {
                Screen.DETAILS, Screen.SERIES -> if (item == null || item.group in excluded) return null
                Screen.PERSON -> if (person == null) return null
                Screen.LIBRARY, Screen.SETTINGS, Screen.GUIDE, Screen.MORE, Screen.DOWNLOADS, Screen.RECORDINGS, Screen.NOTICES, Screen.SPORTS -> Unit
                else -> return null
            }
            return Place(
                screen = screen,
                uid = b.getLong("uid"),
                section = Section.entries.firstOrNull { it.name == b.getString("section") } ?: Section.HOME,
                group = b.getString("group"),
                folder = b.getString("folder"),
                sort = Sort.entries.firstOrNull { it.name == b.getString("sort") } ?: Sort.DEFAULT,
                list = b.getString("list") ?: app.falak.player.data.DEFAULT_LIST,
                page = SettingsPage.entries.firstOrNull { it.name == b.getString("page") },
                focus = b.getString("focus"),
                entry = SettingsPage.entries.firstOrNull { it.name == b.getString("entry") },
                film = item.takeIf { screen == Screen.DETAILS },
                series = item.takeIf { screen == Screen.SERIES },
                person = person?.let { PersonOpen(it, null) },
            )
        }
    }
}

/** The lists' scroll places by name, the ones used longest ago dropped first. */
internal class ScrollPlaces {
    private val lists = lru<LazyListState>()
    private val grids = lru<LazyGridState>()

    private fun <T> lru() = object : LinkedHashMap<String, T>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean = size > MAX
    }

    fun list(key: String): LazyListState = lists.getOrPut(key) { LazyListState() }

    fun grid(key: String): LazyGridState = grids.getOrPut(key) { LazyGridState() }

    /** Where the list and the grid [key] are now (null: never shown). */
    fun where(key: String): List<Pair<Int, Int>?> = listOf(
        lists[key]?.let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset },
        grids[key]?.let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset },
    )

    /** Back to what [where] gave. */
    fun putBack(key: String, at: List<Pair<Int, Int>?>) {
        at[0]?.let { (i, off) -> lists[key]?.requestScrollToItem(i, off) }
        at[1]?.let { (i, off) -> grids[key]?.requestScrollToItem(i, off) }
    }

    /** The places whose name starts with [prefix] go back to the top. */
    fun toTop(prefix: String) {
        lists.entries.toList().forEach { (k, s) -> if (k.startsWith(prefix)) s.requestScrollToItem(0) }
        grids.entries.toList().forEach { (k, s) -> if (k.startsWith(prefix)) s.requestScrollToItem(0) }
    }

    fun clear() {
        lists.clear()
        grids.clear()
    }

    fun saveLists() = Bundle().apply {
        lists.entries.toList().takeLast(KEPT).forEach { (k, s) -> if (s.moved()) putIntArray(k, intArrayOf(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset)) }
    }

    fun saveGrids() = Bundle().apply {
        grids.entries.toList().takeLast(KEPT).forEach { (k, s) ->
            if (s.firstVisibleItemIndex > 0 || s.firstVisibleItemScrollOffset > 0) putIntArray(k, intArrayOf(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset))
        }
    }

    fun restore(l: Bundle, g: Bundle) {
        for (k in l.keySet()) l.getIntArray(k)?.takeIf { it.size == 2 }?.let { lists[k] = LazyListState(it[0], it[1]) }
        for (k in g.keySet()) g.getIntArray(k)?.takeIf { it.size == 2 }?.let { grids[k] = LazyGridState(it[0], it[1]) }
    }

    private fun LazyListState.moved() = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0

    private companion object {
        const val MAX = 200
        const val KEPT = 40
    }
}
