package app.falak.player.ui

import app.falak.player.BuildConfig
import app.falak.player.data.PlayFrom
import app.falak.player.data.AddonClient
import app.falak.player.data.Addons
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.falak.player.CrashReports
import app.falak.player.data.mine
import app.falak.player.data.TvHomeRow
import app.falak.player.data.WatchNext
import app.falak.player.data.Account
import app.falak.player.data.AccountStore
import app.falak.player.data.Accounts
import app.falak.player.data.AppState
import app.falak.player.data.KIDS_PROFILE
import app.falak.player.data.Catchup
import app.falak.player.data.Channel
import app.falak.player.data.DEFAULT_LIST
import app.falak.player.data.GuideSuggestion
import app.falak.player.data.suggestGuides
import app.falak.player.data.Kind
import app.falak.player.data.LibraryIndex
import app.falak.player.data.LoadProgress
import kotlinx.coroutines.flow.MutableStateFlow
import app.falak.player.data.SearchText
import app.falak.player.data.Alerts
import app.falak.player.data.Reminder
import app.falak.player.data.ProgramAlert
import app.falak.player.data.Playlist
import app.falak.player.data.StartPlaylist
import app.falak.player.data.Program
import app.falak.player.data.SeriesInfo
import app.falak.player.data.Settings
import app.falak.player.data.VodInfo
import app.falak.player.data.progressKey
import app.falak.player.data.SourceType
import app.falak.player.data.XtreamApi
import app.falak.player.repo
import app.falak.player.update.UpdateInfo
import app.falak.player.update.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

enum class Screen { PLAYLISTS, LIBRARY, SERIES, DETAILS, GUIDE, SETTINGS, GROUPS, SYNC, NOTICES, KIDS, LOCKS, PROFILES, REMOTE, PRAYER, DOWNLOADS, ARRANGE, RECORDINGS, MORE, ADDONS, PERSON, SPORTS }

/** An actor's page (8.29): by name (a cast list), or the person already found (the search). */
data class PersonOpen(val name: String, val found: app.falak.player.data.People.Person?)

/** Settings and the pages it opens (Back from those returns to the Settings page they came from). */
val SETTINGS_SCREENS = setOf(Screen.SETTINGS, Screen.SYNC, Screen.PROFILES, Screen.REMOTE, Screen.PRAYER, Screen.KIDS, Screen.LOCKS, Screen.GROUPS)

/** Pages that need the PIN while kids mode is on. */
val KIDS_LOCKED = setOf(Screen.PLAYLISTS, Screen.SETTINGS, Screen.GROUPS, Screen.SYNC, Screen.NOTICES, Screen.KIDS, Screen.LOCKS, Screen.PROFILES, Screen.REMOTE, Screen.PRAYER, Screen.DOWNLOADS, Screen.ARRANGE, Screen.RECORDINGS, Screen.ADDONS)

enum class Sort(val label: String) { DEFAULT("Default"), NEWEST("Newest"), AZ("A–Z"), RATING("Top rated") }

enum class Section(val label: String, val kind: Kind?) {
    HOME("Home", null),
    LIVE("Live", Kind.LIVE),
    MOVIES("Films", Kind.MOVIE),
    SERIES("Series", Kind.SERIES),
    FAVORITES("Favorites", null),
    RECENT("Recent", null),
}

/** (10.9) TV: a card the remote stays on this long is where it was, not one it only passed (see `noteCard`). */
private const val REST_MS = 900L

/** The same while it goes towards the menu (Up; Left in Grid), step by step: longer. */
private const val REST_ON_WAY_MS = 3_000L

/** The automatic playlist refresh starts this long after the app opens or comes back. */
private const val REFRESH_DELAY_MS = 3 * 60_000L

/** (8.71) The guide is downloaded again in the background at this age (it counts as old at 8 h). */
private const val GUIDE_QUIET_REFRESH_MS = 7 * 3_600_000L

/** (8.67) Opening a playlist's saved copy slower than this sends its numbers (see reportSlowOpening). */
private const val SLOW_OPEN_MS = 15_000L

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    val state = repo.state

    /** The Add-ons page (GitHub version only, see Addons.enabled). */
    val addons: AddonsModel by lazy {
        AddonsModel(AddonClient(repo.http), viewModelScope).also { m ->
            // Subtitles that arrive after the film was started still reach the player's list (10.8).
            m.onSubs = { video, subs ->
                val had = repo.addonSubs?.takeIf { it.first == video }?.second
                if (had != null) {
                    repo.addonSubs = video to (had + subs).distinctBy { it.url }
                    // A language was chosen, and none was here in it as the film was started: this one, if it is still opening.
                    val want = m.subLang
                    if (want != null && had.none { Addons.langCode(it.lang) == want }) {
                        subs.firstOrNull { Addons.langCode(it.lang) == want }?.let { repo.addonSubPick = video to it }
                    }
                }
            }
        }
    }
    val epg = repo.epg
    /** What each guide source covered and added on the last download. */
    val guideStats = repo.guideStats

    /** The Settings page open (null: the list of them); kept while a page opened from it is on screen. */
    var settingsPage by mutableStateOf<SettingsPage?>(null)

    /** The Settings row last opened, so the remote's focus comes back to it. */
    var settingsFocus: String? = null

    /** (8.99) The setting a "Settings → …" hint opened: Settings finds it, puts the remote on it and lights it once. */
    var settingsFlash by mutableStateOf<String?>(null)

    /** (8.99) For screen tests: the setting a hint's button reached (the remote on it, or shown on a phone). */
    var settingsLinkReached by mutableStateOf<String?>(null)

    /** (8.99) Counts hints opened, so one opened while Settings already shows that page is still found and lit. */
    var settingsFlashTick by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /**
     * (8.99) A "Settings → …" hint's button: Settings opens on that page with that setting (the remote on it, lit for
     * a moment). Back from there goes where Back from Settings always goes (to the player when it was opened there).
     */
    fun openSettingsAt(t: SettingsTarget) {
        switcherOpen = false
        choosingPlaylist = false
        screen = Screen.SETTINGS
        settingsEntry = null
        // A page with no setting named: its first setting (a page opened from another), or its name in the list.
        val key = t.key ?: if (t.page.parent != null) "first" else t.page.name
        settingsPage = t.page
        settingsFocus = key
        settingsFlash = key
        settingsLinkReached = null
        settingsFlashTick++
    }

    /**
     * (10.9) The Settings page opened straight from another page (Recordings' "Recording settings"): Back from it goes
     * back there, not to the list of settings.
     */
    var settingsEntry: SettingsPage? = null

    fun openSettingsPage(page: SettingsPage) {
        screen = Screen.SETTINGS
        settingsFocus = null
        settingsPage = page
        settingsEntry = page
    }

    private val screenState = mutableStateOf(Screen.PLAYLISTS)

    /**
     * The page on show. (10.9) Setting it opens that page over the one on show, which Back then goes back to (see
     * Places.kt); the lists have nothing behind them. Leaving Settings starts it at its list next time.
     */
    var screen: Screen
        get() = screenState.value
        set(value) = goTo(value)

    // ---- the way back (10.9, Places.kt) ----

    private val trail = ArrayList<Place>()

    /** There is a page behind the one on show. */
    var hasBehind by mutableStateOf(false)
        private set

    /** The number of the page on show: what its state (scrolls, chips) is kept under. */
    // (11.4) The first page is Playlists, not the lists: with their number, a first playlist's lists came up while the
    // page that added it was still sliding away under the same number, and the app closed on every new install.
    var placeUid by mutableStateOf(1L)
        private set
    private var lastUid = System.currentTimeMillis()

    /** The page Back has just shown again (its number), until another opens. */
    var cameBackTo: Long? = null
        private set

    /** Counts the times Back showed the lists: the remote goes back to its card or row (TV). */
    var listsShownAgain by mutableIntStateOf(0)
        private set
    private var comingBack = false

    /** Pages closed for good: MainActivity drops what it kept for them. */
    private val closedPages = HashSet<Long>()
    fun takeClosedPages(): List<Long> = closedPages.toList().also { closedPages.clear() }

    private fun placeNow() = Place(
        screen = screenState.value, uid = placeUid, section = section, group = group, folder = liveFolder, sort = sort,
        list = savedList, page = settingsPage, focus = settingsFocus, entry = settingsEntry, film = details, film2 = vodInfo,
        series = series, series2 = seriesInfo, person = person, arrange = arrangeTarget,
    )

    private fun cutTrail(size: Int) {
        while (trail.size > size) closedPages += trail.removeAt(trail.lastIndex).uid
        hasBehind = trail.isNotEmpty()
    }

    private fun push(p: Place) {
        closedPages -= p.uid
        trail += p
        if (trail.size > MAX_TRAIL) closedPages += trail.removeAt(1).uid
        hasBehind = true
    }

    /** [value] over the page on show. [again]: even when a page of that kind is on show (another film). */
    private fun goTo(value: Screen, again: Boolean = false, set: () -> Unit = {}) {
        val from = screenState.value
        if (value == from && !again) {
            if (value == Screen.LIBRARY) cutTrail(0)
            set()
            return
        }
        if (value == Screen.LIBRARY || (value == Screen.PLAYLISTS && playlist == null)) {
            if (from != Screen.LIBRARY) closedPages += placeUid
            cutTrail(0)
        } else {
            val at = if (value in STACKED_SCREENS) -1 else trail.indexOfFirst { it.screen == value }
            if (at >= 0) {
                closedPages += placeUid
                cutTrail(at)
            } else {
                push(placeNow())
            }
        }
        set()
        showPage(value, if (value == Screen.LIBRARY) LISTS_UID else ++lastUid)
        cameBackTo = null
    }

    private fun showPage(value: Screen, uid: Long) {
        if (value !in SETTINGS_SCREENS) {
            settingsPage = null
            settingsFocus = null
            settingsFlash = null
            settingsEntry = null
        }
        closedPages -= uid
        placeUid = uid
        screenState.value = value
    }

    /**
     * A page opened from the menu, or from a tab: Back goes to the lists as they were, before the remote went along
     * the menu opening each section it rested on (TV).
     */
    fun openFromMenu(value: Screen) {
        if (value == screenState.value) return
        if (menuFrom == null) passedOver()
        val root = menuFrom ?: listsTrail()
        if (screenState.value != Screen.LIBRARY) closedPages += placeUid
        cutTrail(0)
        root.forEach { push(it) }
        showPage(value, ++lastUid)
        cameBackTo = null
    }

    /** The way back to the lists' page last on show, that page included. */
    private fun listsTrail(): List<Place> = if (screenState.value == Screen.LIBRARY) {
        trail + placeNow()
    } else {
        trail.subList(0, trail.indexOfLast { it.screen == Screen.LIBRARY } + 1).toList()
    }

    private var menuFrom: List<Place>? = null

    /** TV: the remote went up to the menu, or left it. */
    fun menuFocused(on: Boolean) {
        menuFrom = if (on) menuFrom ?: listsTrail() else null
        if (screen != Screen.LIBRARY) return
        if (on) passedOver() else listsPage?.let { resume.remove(it) }
    }

    /**
     * The lists are left through the menu: a card the remote only passed over on its way there (or fell on as Grid's
     * menu closed) isn't the place, the one it had stayed on before is.
     */
    private fun passedOver() {
        if (screen != Screen.LIBRARY) return
        resting?.cancel()
        val page = listsPage ?: return
        val card = cards[page] ?: return
        val stayed = rested[page] ?: return
        if (stayed.card !== card) resume[page] = stayed
    }

    /** Back: the page this one was opened from, as it was; the player when the page was opened from there. */
    fun back() {
        val detour = backToPlayer?.takeIf { trail.size <= detourDepth }
        if (screenState.value != Screen.LIBRARY) closedPages += placeUid
        val p = trail.removeLastOrNull()
        hasBehind = trail.isNotEmpty()
        when {
            playlist == null && (p == null || p.screen == Screen.LIBRARY) -> showPage(Screen.PLAYLISTS, ++lastUid)
            p == null -> {
                comingBack = true
                listsShownAgain++
                showPage(Screen.LIBRARY, LISTS_UID)
            }
            else -> show(p)
        }
        if (detour != null) {
            backToPlayer = null
            resumePlayerAt = detour
        }
    }

    private fun show(p: Place) {
        when (p.screen) {
            Screen.LIBRARY -> {
                section = p.section
                group = p.group?.takeIf { stillThere(p.section, it) }
                pageOf(section, group)?.let { resumeAt(it) }
                liveFolder = p.folder
                sort = p.sort
                savedList = p.list
                comingBack = true
                listsShownAgain++
            }
            Screen.DETAILS -> {
                details = p.film
                vodInfo = p.film2 ?: p.film?.let { heroInfo[it.id] }
                p.film?.let { loadDetails(it) }
            }
            Screen.SERIES -> p.series?.let { loadSeries(it, p.series2) }
            Screen.PERSON -> person = p.person
            Screen.ARRANGE -> arrangeTarget = p.arrange
            else -> Unit
        }
        settingsPage = p.page
        settingsFocus = p.focus
        settingsEntry = p.entry
        settingsFlash = null
        showPage(p.screen, p.uid)
        cameBackTo = p.uid
    }

    /** [g] can still be opened in [s]: a group since hidden, locked or gone can't. */
    private fun stillThere(s: Section, g: String): Boolean {
        if (isOwnGroup(g)) return true
        val kind = s.kind ?: return false
        return g in index.groupsOf(kind) && g !in currentExclusions()
    }

    /** Another playlist or profile: nothing of the last one's places stays. */
    private fun forgetPlaces() {
        cutTrail(0)
        menuFrom = null
        groupAt.clear()
        cards.clear()
        rested.clear()
        resume.clear()
        pages.clear()
        peekAt.clear()
        glassOn = null
        keptValues.clear()
        lastListed = null
        classicRest = null
        scrolls.clear()
        guideGroup = null
        guideFrom = null
        lastCard = null
        returnFocus = null
        openedFrom = null
        focusId = null
    }

    // The group last open in each section, for its menu item or tab.
    private val groupAt = HashMap<Section, String?>()

    /**
     * A section picked from the menu or the tabs: where it was left; picked again while it is open, its front page.
     * [remote]: the remote goes into it at once, to the card it was on (Grid; elsewhere it stays in the menu).
     */
    fun openSection(s: Section, remote: Boolean = false) {
        val same = screen == Screen.LIBRARY && section == s && query.isBlank()
        if (menuFrom == null && !same) passedOver()
        // (TV: OK on the section the remote's rest has just opened leaves it as it is.)
        val justOpened = same && menuFrom?.lastOrNull()?.let { it.section != s } == true
        screen = Screen.LIBRARY
        if (same) {
            if (justOpened) menuFrom = listsTrail() else toFront(s)
            return
        }
        focusId = null
        // (11.3) Nor to a card of the section left (its small picture closed just before: Home's rows ran up and down for it).
        returnFocus = null
        groupAt[section] = group
        section = s
        group = groupAt[s]?.takeIf { stillThere(s, it) }
        listsPage = null
        val page = pageOf(s, group) ?: return
        resumeAt(page)
        if (remote) focusId = cards[page]?.id
    }

    private fun toFront(s: Section) {
        groupAt.remove(s)
        group = null
        liveFolder = null
        scrolls.toTop(s.name + "|")
        scrolls.toTop("front|" + s.name)
        dropCards(s.name + "|")
    }

    /** (11.4) TV: the list ([listKey]) whose first title or channel the remote goes to as soon as it is there. */
    var firstOf by mutableStateOf<String?>(null)

    /** A group picked: its list from the top. [toFirst]: the remote goes to the first thing in it (TV). */
    fun openGroup(s: Section, g: String?, toFirst: Boolean = false) {
        firstOf = if (toFirst) listKey(s, g) else null
        if (g != group || s != section) fresh(s, g)
        if (s != section) groupAt[section] = group
        section = s
        group = g
    }

    private fun fresh(s: Section, g: String?) {
        val prefix = listKey(s, g)
        scrolls.toTop(prefix)
        dropCards(prefix)
        peekAt.keys.filter { it.startsWith(prefix) }.forEach { peekAt.remove(it) }
    }

    /** A row's "See all" on Home, or Favorites from More: that list, with the page it was opened from behind it. */
    fun openListOver(s: Section, g: String?, order: Sort = Sort.DEFAULT, list: String = savedList) {
        val from = placeNow()
        fresh(s, g)
        groupAt[section] = group
        push(from)
        section = s
        group = g
        sort = order
        savedList = list
        if (screenState.value != Screen.LIBRARY) showPage(Screen.LIBRARY, LISTS_UID)
        cameBackTo = null
    }

    // The lists' scrolls, one for each group, order and search.
    private val scrolls = ScrollPlaces()
    internal fun listKey(s: Section, g: String?): String = s.name + "|" + (g ?: "~") + "|"

    /** The lists' page on screen (its name, see LibraryScreen's placeKey); null as a section changes. */
    private var listsPage: String? = null

    /** The page each section and group last showed (Grid shows every title, or Continue watching, with no group open). */
    private val pages = HashMap<String, String>()
    fun listsShown(page: String) {
        listsPage = page
        pages[listKey(section, group)] = page
    }
    private fun pageOf(s: Section, g: String?): String? = pages[listKey(s, g)]
    fun listState(key: String): LazyListState = scrolls.list(key)
    fun gridState(key: String): LazyGridState = scrolls.grid(key)
    internal fun listToTop(key: String) = scrolls.toTop(key)

    /** The list last shown: there at once when the lists are come back to. */
    internal var lastListed: Listed? = null

    /** Phones: the channel in the picture above a list, by list. */
    val peekAt = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** (12.1, Glass) What Home starts with: the film or episode being watched, else the last channel. */
    var homeHero by mutableStateOf<Channel?>(null)

    /** (12.1, a phone's Glass look) The channel on Live TV's picture, whatever group is open under it. */
    var glassOn by mutableStateOf<String?>(null)

    // TV: the card or row the remote was on last, by page.
    private val cards = LinkedHashMap<String, ReturnFocus>()
    fun noteCard(page: String, row: String?, id: String) {
        // (A page going away can be given the remote for a moment, as the menu over it closes: that isn't a place.)
        val shown = when {
            page.startsWith("page|") -> page == "page|$placeUid"
            page == GUIDE_PLACE -> screen == Screen.GUIDE
            else -> screen == Screen.LIBRARY && page == listsPage
        }
        if (!shown) return
        cards.remove(page)
        val card = ReturnFocus(row, id)
        cards[page] = card
        landedAt = card.at
        cardLeft = null
        // Stayed on for a moment (and its list has stopped moving): see [rested].
        resting?.cancel()
        resting = viewModelScope.launch {
            val towards = if (state.value.settings.appLook == "grid") android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_UP
            delay(if (NavKeys.last == towards) REST_ON_WAY_MS else REST_MS)
            if (cards[page] === card) stayedOn(page, card)
        }
    }

    private fun stayedOn(page: String, card: ReturnFocus) {
        if (cardLeft != card.row to card.id) rested[page] = Rest(card, scrolls.where(page), frontOf(page)?.let { scrolls.where(it) })
    }

    /** (12.0) TV: What's new or the guide over the lists has closed: the remote where it was, [toMenu] or on its card. */
    fun remoteBack(toMenu: Boolean) {
        val card = listsPage?.let { cards[it] }
        if (toMenu || card == null) MenuFocus.bringUp() else returnFocus = card.copy(at = System.currentTimeMillis())
    }

    /** TV: Back or the Menu key, which bring the remote to the menu from where it is, passing nothing. */
    fun stayedHere() {
        if (screen != Screen.LIBRARY || menuFrom != null) return
        val page = listsPage ?: return
        cards[page]?.let { stayedOn(page, it) }
    }
    private var resting: Job? = null

    // The last time the remote was put on a card: whether it got to the one to go back to.
    private var landedAt = 0L
    internal fun remoteLanded(back: ReturnFocus): Boolean = landedAt >= back.at

    // (10.9) The way up to the menu goes over every card above: the last one the remote stayed on, by page, and those
    // to go back to when the page shows again (it was left through the menu).
    private class Rest(val card: ReturnFocus, val at: List<Pair<Int, Int>?>, val front: List<Pair<Int, Int>?>?)
    private val rested = HashMap<String, Rest>()
    private val resume = HashMap<String, Rest>()

    private fun frontOf(page: String): String? = Section.entries.firstOrNull { page.startsWith(listKey(it, null)) }?.let { "front|" + it.name }

    private fun resumeAt(page: String) {
        val r = resume.remove(page) ?: return
        cards.remove(page)
        cards[page] = r.card
        scrolls.putBack(page, r.at)
        frontOf(page)?.let { f -> r.front?.let { scrolls.putBack(f, it) } }
    }

    private fun dropCards(prefix: String) {
        for (m in listOf(cards, rested, resume)) m.keys.removeAll { it.startsWith(prefix) }
    }

    /** The card the remote was on last on [s]'s front page, whatever its order was. */
    fun frontCard(s: Section): ReturnFocus? {
        val key = cards.keys.lastOrNull { it.startsWith(listKey(s, null)) } ?: return null
        return cardAt(key)
    }
    fun cardAt(page: String): ReturnFocus? = cards[page]?.copy(at = System.currentTimeMillis())

    private val keptValues = HashMap<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    internal fun <T> kept(name: String, empty: T): T = if (name in keptValues) keptValues[name] as T else empty
    internal fun keep(name: String, value: Any?) {
        if (keptValues.size > 200) keptValues.clear()
        keptValues[name] = value
    }

    /** The TV guide's own group (null: every channel), and the lists' group it was last taken from. */
    var guideGroup by mutableStateOf<String?>(null)
    var guideFrom: String? = null

    // ---- the place kept while the app is in the background ----

    private var savedPlaces: SavedPlaces? = null

    /** This view model has been on screen: what Android saved is older than what it holds. */
    private var shownOnce = false

    fun savePlaces(): android.os.Bundle? {
        val p = playlist ?: return null
        if (choosingProfile || choosingPlaylist || index.all.isEmpty()) return savedPlaces?.toBundle()
        if (kidsActive) return null
        return SavedPlaces(
            System.currentTimeMillis(), p.id, state.value.activeProfile, (trail + placeNow()).map { SavedPlaces.pack(it) },
            scrolls.saveLists(), scrolls.saveGrids(),
            android.os.Bundle().apply { cards.entries.toList().takeLast(40).forEach { (k, c) -> putStringArray(k, arrayOf(c.row, c.id)) } },
        ).toBundle()
    }

    /** The app is starting: [b] is what [savePlaces] gave if Android closed it. True when it will open there. */
    fun offerPlaces(b: android.os.Bundle?): Boolean {
        val fresh = !shownOnce
        shownOnce = true
        val s = SavedPlaces.of(b)?.takeIf { fresh } ?: return false
        val now = System.currentTimeMillis()
        if (now - s.at !in 0..SavedPlaces.FRESH_MS || crashedLastTime || choosingProfile || choosingPlaylist) return false
        if (playlist?.id != s.playlistId || state.value.activeProfile != s.profile) return false
        savedPlaces = s
        // (The page it was on opens, not the last channel.)
        repo.autoPlayChecked = true
        if (index.all.isNotEmpty()) openSavedPlaces()
        return true
    }

    /** The playlist is ready: the page Android closed the app on. */
    private fun openSavedPlaces() {
        val s = savedPlaces ?: return
        savedPlaces = null
        if (playlist?.id != s.playlistId || screenState.value != Screen.LIBRARY || trail.isNotEmpty() || choosingProfile) return
        val places = ArrayList<Place>()
        val excluded = currentExclusions()
        for (b in s.places) places += SavedPlaces.unpack(b, index, excluded) ?: break
        val last = places.removeLastOrNull() ?: return
        scrolls.restore(s.lists, s.grids)
        lastUid = maxOf(lastUid, last.uid, places.maxOfOrNull { it.uid } ?: 0L)
        for (k in s.cards.keySet()) s.cards.getStringArray(k)?.takeIf { it.size == 2 }?.let { c -> cards[k] = ReturnFocus(c[0], c[1] ?: return@let) }
        places.forEach { push(it) }
        show(last)
    }

    var playlist by mutableStateOf<Playlist?>(null)
        private set
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    /** Pre-sorted views of [channels], built off the main thread. */
    var index by mutableStateOf(LibraryIndex.EMPTY)
        private set

    /** Wide backdrops for the Home feature carousel (Xtream movie details), by channel id. */
    val heroArt = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** The same films' details (plot, year, length), for the Films page's featured picture. */
    val heroInfo = androidx.compose.runtime.mutableStateMapOf<String, app.falak.player.data.VodInfo>()
    private var heroJob: Job? = null

    /** Films waiting for their details, in the order asked (Home, then Films, ...). */
    private val heroQueue = LinkedHashMap<String, Channel>()

    /** Details kept on the device for the open playlist, with when each was fetched (see DetailsCache). */
    private val savedDetails = HashMap<String, Pair<VodInfo, Long>>()
    private var savedDetailsFor: String? = null
    private var savedDetailsRead: kotlinx.coroutines.Deferred<Unit>? = null
    private val detailsDir get() = java.io.File(getApplication<Application>().filesDir, "details")

    /** Reads the details kept for [p] into the pictures and details maps (once per playlist). */
    private fun readSavedDetails(p: Playlist) {
        if (savedDetailsFor == p.id) return
        savedDetailsFor = p.id
        savedDetails.clear()
        savedDetailsRead = viewModelScope.async {
            val saved = withContext(Dispatchers.IO) { app.falak.player.data.DetailsCache.read(detailsDir, p.id) }
            if (playlist?.id == p.id) {
                savedDetails.putAll(saved)
                for ((id, v) in saved) {
                    if (id !in heroInfo) heroInfo[id] = v.first
                    if (id !in heroArt) heroArt[id] = v.first.backdrop
                }
            }
        }
    }

    /** Keeps fetched details on the device (written in the background). */
    private fun keepDetails(p: Playlist, fetched: Map<String, VodInfo>) {
        if (fetched.isEmpty() || savedDetailsFor != p.id) return
        val now = System.currentTimeMillis()
        for ((id, info) in fetched) savedDetails[id] = info to now
        val copy = HashMap(savedDetails)
        viewModelScope.launch(Dispatchers.IO) { runCatching { app.falak.player.data.DetailsCache.write(detailsDir, p.id, copy) } }
    }

    /**
     * Loads the details of these films (and, with [series], these series: a bigger request, so
     * only for the one on show) in the background, one at a time, in the order asked.
     */
    fun loadHeroArt(items: List<Channel>, series: Boolean = false) {
        val p = playlist ?: return
        for (ch in items) {
            val wanted = ch.id.startsWith("m") || (series && ch.isSeriesFolder)
            if (wanted && ch.id !in heroArt) heroQueue[ch.id] = ch
        }
        if (heroQueue.isEmpty() || heroJob?.isActive == true) return
        heroJob = viewModelScope.launch {
            // What's kept on the device first: no need to ask the provider for those.
            savedDetailsRead?.await()
            val fetched = HashMap<String, VodInfo>()
            while (heroQueue.isNotEmpty() && playlist?.id == p.id) {
                val ch = heroQueue.values.first()
                heroQueue.remove(ch.id)
                if (ch.id in heroArt) continue
                val info = try {
                    if (ch.isSeriesFolder) {
                        repo.loadSeries(p, ch.seriesId).let { s ->
                            app.falak.player.data.VodInfo(
                                plot = s.plot, poster = s.cover, backdrop = s.backdrop, genre = s.genre, cast = s.cast,
                                director = "", year = s.year, duration = "", rating = s.rating, trailer = "",
                            )
                        }
                    } else {
                        repo.loadVodInfo(p, ch.id.removePrefix("m"))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (info != null) {
                    heroInfo[ch.id] = info
                    fetched[ch.id] = info
                }
                heroArt[ch.id] = info?.backdrop.orEmpty()
                // Kept as it goes, so a long round isn't lost if the app closes midway.
                if (fetched.size >= 10) {
                    keepDetails(p, fetched)
                    fetched.clear()
                }
            }
            keepDetails(p, fetched)
        }
    }

    /** Which featured title Home, Films and Series show (it changes every few seconds). */
    val marqueeIndex = androidx.compose.runtime.mutableStateMapOf<Section, Int>()

    /** TV: the card the remote is on (Home, Films, Series): the top of the page shows it (see Spotlight.kt). */
    val spotlight = androidx.compose.runtime.mutableStateMapOf<Section, Channel>()

    /** (8.65) The row of the card in [spotlight], when it's a row of channels. */
    val spotlightRow = HashMap<Section, List<Channel>?>()

    /** The front pages' scroll places (Home, Live TV, Films, Series), kept while the app is open. */
    fun marqueeStateFor(s: Section): LazyListState = scrolls.list("front|" + s.name)

    var loading by mutableStateOf(false)
        private set

    /** How far the playlist being loaded has got (written from the download's thread). */
    val loadProgress = MutableStateFlow(LoadProgress())
    var error by mutableStateOf<String?>(null)
        private set
    var section by mutableStateOf(Section.HOME)

    /** Sidebar look: show this section as a grid (else a list). Remembered in Settings. */
    fun setGridView(s: Section, grid: Boolean) = repo.updateSettings { st ->
        st.copy(gridSections = if (grid) (st.gridSections + s.name).distinct() else st.gridSections - s.name)
    }
    var sort by mutableStateOf(Sort.DEFAULT)

    /** The actor's page open (Screen.PERSON). */
    var person by mutableStateOf<PersonOpen?>(null)

    fun openPerson(name: String, found: app.falak.player.data.People.Person? = null) {
        // (Kids mode has no actors' pages.)
        if (name.isBlank() || kidsActive) return
        goTo(Screen.PERSON, again = true) { person = PersonOpen(name.trim(), found) }
    }

    fun closePerson() = back()

    /** Back from a film's or series' page. */
    fun leaveTitle() = back()

    var details by mutableStateOf<Channel?>(null)
        private set
    var vodInfo by mutableStateOf<VodInfo?>(null)
        private set
    var detailsLoading by mutableStateOf(false)
        private set
    private var detailsJob: Job? = null

    /** Movie details page (Xtream fills in plot, cast, backdrop…). */
    fun openDetails(ch: Channel, /** Another copy of the film on show: in its place, not over it. */ instead: Boolean = false) {
        playlist ?: return
        if (screen == Screen.LIBRARY) openedFrom = ch.id
        goTo(Screen.DETAILS, again = !instead && details?.id != ch.id) {
            details = ch
            // Already fetched (this session, or kept on the device): shown at once, nothing to ask.
            vodInfo = heroInfo[ch.id]
        }
        loadDetails(ch)
    }

    /** The story, cast and picture of the film on show, unless they are here already. */
    private fun loadDetails(ch: Channel) {
        val p = playlist ?: return
        detailsJob?.cancel()
        detailsLoading = false
        if (!ch.id.startsWith("m") || vodInfo != null) return
        detailsLoading = true
        detailsJob = viewModelScope.launch {
            try {
                val info = repo.loadVodInfo(p, ch.id.removePrefix("m"))
                vodInfo = info
                if (info != null && details?.id == ch.id) {
                    heroInfo[ch.id] = info
                    heroArt[ch.id] = info.backdrop
                    keepDetails(p, mapOf(ch.id to info))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.falak.player.data.Caught.note("loading details", e)
                // details are optional; the page still works with the basics
            } finally {
                if (details?.id == ch.id) detailsLoading = false
            }
        }
    }

    /** A long press on an episode (8.31): marked watched, or not watched again. */
    fun setWatched(ep: Channel, seriesId: String, watched: Boolean) {
        val p = playlist ?: return
        val key = progressKey(state.value.mine(p.id), ep.id)
        if (watched) {
            val length = state.value.progress[key]?.dur?.takeIf { it > 0 } ?: 1L
            repo.saveProgress(key, length, length, ep, seriesId)
        } else {
            repo.saveProgress(key, 0, 0)
        }
        // (11.3) Either way it isn't waiting to be watched on: off the TV's Play next row.
        WatchNext.update(getApplication(), key, ep, 0, 0, allowed = false)
    }

    /**
     * (8.70; the owner: something opened by mistake should leave Continue watching "as if I saw it") A long press
     * on its card: kept as watched (Watch.done), so it leaves the row (and the TV's Play next row) and counts as seen.
     */
    fun removeFromContinue(ch: Channel) {
        val p = playlist ?: return
        val key = progressKey(state.value.mine(p.id), ch.id)
        val w = state.value.progress[key]
        val length = w?.dur?.takeIf { it > 0 } ?: 1L
        repo.saveProgress(key, length, length, ch, w?.seriesId.orEmpty())
        app.falak.player.data.WatchNext.update(getApplication(), key, ch, 0, length, allowed = false)
    }

    fun clearProgress(ch: Channel) {
        val p = playlist ?: return
        val key = progressKey(state.value.mine(p.id), ch.id)
        repo.saveProgress(key, 0, 0)
        WatchNext.update(getApplication(), key, ch, 0, 0, allowed = false)
    }

    /** The add-ons' portal starts a film or episode: the subtitles its add-ons have for it, for the player's list. */
    fun addonSubtitles(videoId: String, subs: List<app.falak.player.data.AddonSub>, pick: app.falak.player.data.AddonSub? = null) {
        repo.addonSubs = videoId to subs
        repo.addonSubPick = pick?.let { videoId to it }
    }

    /** Settings → Fix a problem & help → What changed in this version: its guide, once the lists are on screen. */
    var changesAgain by mutableStateOf(false)

    /** Settings: the channels hidden because they didn't work are all shown again. */
    fun forgetDeadChannels() = repo.forgetDead()

    var group by mutableStateOf<String?>(null)

    /** (10.9) TV, Classic's Live TV: the group's line the remote was on last. */
    var classicRest: String? = null

    /** (8.64, Classic's Live TV) the group opened last: back on the groups page it is on top, the remote on it. */
    var classicLiveGroup: String? = null

    /** Live TV's front page: the folder whose groups its rows show (null: every group). */
    var liveFolder by mutableStateOf<String?>(null)
    var query by mutableStateOf("")

    private val searchPrefs = app.getSharedPreferences("search", 0)

    /** Searches that led somewhere, newest first (up to 8). Kept on this device only. */
    var recentSearches by mutableStateOf(
        searchPrefs.getString("recent", null).orEmpty().split('\n').filter { it.isNotBlank() }.take(8),
    )
        private set

    /** The sidebar look's search bar has the focus (recent searches show under it). */
    var searchFocused by mutableStateOf(false)
    /** A playlist just added here (8.57): "What do you want to see?" once its lists are ready. */
    var offerGroupsFor by mutableStateOf<String?>(null)
    /** The groups page opened as that first-time offer (with Done and Skip for now). */
    var groupsFirstTime by mutableStateOf(false)

    /** "See all" was picked in the search results: Back goes back to them. */
    var searchFromHome by mutableStateOf(false)

    /** The section "See all" opened (8.70): changing to another section closes the search. */
    var seeAllSection: Section? = null

    /** The section open under the results when "See all" was picked: Back from it returns there. */
    var seeAllFrom: Section? = null

    /** Remembers [text] as a recent search (not in kids mode: those stay out of sight there). */
    fun rememberSearch(text: String) {
        val t = text.trim()
        if (t.length < 2 || kidsActive) return
        val key = SearchText.normalize(t)
        val list = (listOf(t) + recentSearches.filter { SearchText.normalize(it) != key }).take(8)
        if (list == recentSearches) return
        recentSearches = list
        searchPrefs.edit().putString("recent", list.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        recentSearches = emptyList()
        searchPrefs.edit().remove("recent").apply()
    }

    // ---- voice search ----

    /** What voice search heard: searched for on the lists, everything in this playlist from Home. */
    fun heardSearch(text: String) {
        if (playlist == null) return
        screen = Screen.LIBRARY
        group = null
        query = text
    }

    /** The search box's "ع / EN": voice search listens for the other language from now on. */
    fun switchVoiceLanguage() {
        val now = VoiceSearch.language(state.value.settings.voiceLang)
        updateSettings { it.copy(voiceLang = if (now == "ar") "en" else "ar") }
    }

    // ---- Subscription watch ----

    /** The open playlist's Xtream account as last read (null: not read yet, or no Xtream login). */
    var account by mutableStateOf<Account?>(null)
        private set

    /** The open playlist has an Xtream login, so its account can be read. */
    var accountReadable by mutableStateOf(false)
        private set

    /** The last read failed and there's nothing older to show. */
    var accountFailed by mutableStateOf(false)
        private set

    /** The subscription reminder was put away today. */
    var accountNoteHidden by mutableStateOf(false)
        private set
    private var accountJob: Job? = null
    private var accountForTest = false
    private val accountPrefs = app.getSharedPreferences("account_note", 0)

    /** Reads the account from the provider: at most every 6 hours, or every minute with [force]. */
    fun checkAccount(force: Boolean = false) {
        if (accountForTest) return
        val p = playlist ?: return
        val ctx = getApplication<Application>()
        val xtream = repo.xtreamFor(p)
        val portal = if (xtream == null) runCatching { repo.portalFor(p) }.getOrNull() else null
        val read: (() -> Account)? = xtream?.let { x -> { x.account() } } ?: portal?.let { m -> { m.account() } }
        accountReadable = read != null
        if (read == null) {
            account = null
            return
        }
        val who = Accounts.owner(p)
        val saved = AccountStore.get(ctx, p.id)?.takeIf { it.who == who }
        account = saved
        accountNoteHidden = accountPrefs.getString(p.id, null) == today()
        val age = System.currentTimeMillis() - (saved?.checkedAt ?: 0L)
        if (age < (if (force) 60_000L else 6 * 3_600_000L)) return
        if (accountJob?.isActive == true) return
        accountJob = viewModelScope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    read()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (playlist?.id != p.id) return@launch
            if (read == null) {
                accountFailed = account == null
                return@launch
            }
            val a = read.copy(who = who)
            AccountStore.put(ctx, p.id, a)
            app.falak.player.SubscriptionAlarm.plan(ctx, p.id, p.name, a)
            account = a
            accountFailed = false
        }
    }

    private fun forgetAccount() {
        accountJob?.cancel()
        account = null
        accountReadable = false
        accountFailed = false
        accountNoteHidden = false
    }

    /** "OK" on the subscription reminder: not again today. */
    fun hideAccountNote() {
        val p = playlist ?: return
        accountPrefs.edit().putString(p.id, today()).apply()
        accountNoteHidden = true
    }

    private fun today(): String = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    /** Screenshot tests: the start screen (logo) as the app opens. */
    @androidx.annotation.VisibleForTesting
    internal fun showStartForTest(on: Boolean) {
        startingUp = on
    }

    /** Screenshot tests: the line about the playlist's update. */
    @androidx.annotation.VisibleForTesting
    internal fun showUpdateForTest(updating: Boolean, note: UpdateNote?) {
        refreshing = updating
        noteJob?.cancel()
        updateNote = note
    }

    /** Screenshot tests: a made-up account, and nothing read. */
    @androidx.annotation.VisibleForTesting
    internal fun showAccountForTest(a: Account) {
        accountForTest = true
        accountReadable = true
        account = a
        accountNoteHidden = false
    }

    // ---- programme reminders and alert words ----

    /** What's coming up (reminders and alert-word finds) for the open playlist, soonest first. */
    var upcomingAlerts by mutableStateOf<List<ProgramAlert>>(emptyList())
        private set

    fun isReminded(ch: Channel, prog: Program): Boolean =
        state.value.reminders.any { it.isFor(playlist?.id, ch.id, prog.start) }

    /** "Remind me" in the guide (or cancels it). */
    fun toggleReminder(ch: Channel, prog: Program) {
        val p = playlist ?: return
        repo.update { s ->
            val there = s.reminders.any { it.isFor(p.id, ch.id, prog.start) }
            s.copy(
                reminders = if (there) {
                    s.reminders.filterNot { it.isFor(p.id, ch.id, prog.start) }
                } else {
                    (s.reminders + Reminder(p.id, ch.id, ch.name, prog.title.ifBlank { ch.name }, prog.start, prog.stop)).sortedBy { it.start }
                },
            )
        }
    }

    fun cancelReminder(channelId: String, start: Long, playlistId: String? = playlist?.id) = repo.update { s ->
        s.copy(reminders = s.reminders.filterNot { it.isFor(playlistId, channelId, start) })
    }

    fun hasAlertWord(word: String): Boolean {
        val key = SearchText.normalize(word)
        return key.isNotEmpty() && state.value.alertWords.any { SearchText.normalize(it) == key }
    }

    /** Alert me whenever a programme with [word] in its name is on (or stop it). */
    fun toggleAlertWord(word: String) {
        val w = word.trim().replace(Regex("\\s+"), " ").take(60)
        val key = SearchText.normalize(w)
        if (key.isEmpty()) return
        repo.update { s ->
            val there = s.alertWords.any { SearchText.normalize(it) == key }
            s.copy(alertWords = if (there) s.alertWords.filterNot { SearchText.normalize(it) == key } else (s.alertWords + w).takeLast(30))
        }
    }

    /** The channel a reminder is for, with its group to zap through. */
    fun channelForAlert(a: ProgramAlert): Pair<List<Channel>, Channel>? {
        if (playlist?.id != a.playlistId) return null
        val ch = index.byId[a.channelId] ?: return null
        if (ch.group in currentExclusions()) return null
        return (index.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)) to ch
    }

    /**
     * The Android TV home screen's row (8.35): this profile's favorite live channels, then the ones
     * watched lately, without hidden, locked or adult groups; emptied in kids mode.
     */
    fun writeTvRow() {
        val ctx = getApplication<Application>()
        if (!WatchNext.supported(ctx)) return
        val p = playlist ?: return
        if (index.all.isEmpty() || choosingProfile) return
        val st = state.value
        val me = st.mine(p.id)
        val chosen = if (st.settings.kidsMode && kidsActive) {
            emptyList()
        } else {
            TvHomeRow.pick(
                st.favorites[me].orEmpty().mapNotNull { index.byId[it] },
                st.recents[me].orEmpty().mapNotNull { index.byId[it] },
                // (11.3) Locked groups stay out after the PIN too: the row is there for everyone, and after the app closes.
                currentExclusions() + (if (st.settings.pin.isEmpty()) emptyList<String>() else st.settings.lockedGroups[p.id].orEmpty()),
            )
        }
        // (11.3) A film or episode left part-way in a group locked or hidden since: off the "Play next" row (its poster
        // and name stayed there for good). Checked here, so it also counts for a lock that came from a linked device.
        val shut = (st.settings.lockedGroups[p.id].orEmpty() + st.settings.hiddenGroups[p.id].orEmpty()).toHashSet()
        val idx = index
        WatchNext.takeOut(ctx, WatchNext.inGroups(st.progress, p.id, { idx.byId[it]?.group }) { it in shut || app.falak.player.data.ADULT_GROUP.containsMatchIn(it) })
        TvHomeRow.update(ctx, chosen.map { ch -> TvHomeRow.Item("${p.id}|${ch.id}", ch.name, ch.logo) })
    }

    /**
     * Hand-off (8.42): a linked device sent what it plays; it plays here from (a little before) the
     * same place. The channel is this playlist's own when it has it (episodes come as sent).
     */
    fun playHandedOff(playlistId: String, item: app.falak.player.data.HandItem) {
        repo.autoPlayChecked = true
        val p = state.value.playlists.firstOrNull { it.id == playlistId } ?: return
        val sent = item.channel
        viewModelScope.launch {
            if (playlist?.id != p.id) open(p)
            withTimeoutOrNull(30_000) {
                while (index.byId[sent.id] == null && (loading || index.all.isEmpty())) delay(200)
            }
            if (playlist?.id != p.id) return@launch
            val ch = index.byId[sent.id] ?: sent.copy(url = repo.watchUrl(p, sent.id, sent.url))
            if (ch.group.isNotEmpty() && ch.group in currentExclusions()) return@launch
            val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
            val start = app.falak.player.data.Handoff.startAt(item)
            if (!live && start > 0) {
                repo.saveProgress(progressKey(state.value.mine(p.id), ch.id), start, item.dur, ch, item.seriesId)
            }
            screen = Screen.LIBRARY
            autoPlay = (if (live) index.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch) else listOf(ch)) to ch
        }
    }

    /** A reminder's notification was tapped: open its playlist if needed and play the channel. */
    fun playFromAlert(playlistId: String, channelId: String) {
        repo.autoPlayChecked = true
        val p = state.value.playlists.firstOrNull { it.id == playlistId } ?: return
        viewModelScope.launch {
            if (playlist?.id != p.id) open(p)
            withTimeoutOrNull(30_000) {
                while (index.byId[channelId] == null && (loading || index.all.isEmpty())) delay(200)
            }
            val ch = index.byId[channelId] ?: return@launch
            if (ch.group in currentExclusions()) return@launch
            screen = Screen.LIBRARY
            autoPlay = (index.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)) to ch
        }
    }

    /** A reminder of the open playlist whose channel only the Kids profile leaves out: not hidden, nor PIN-locked. */
    private fun reminderAllowed(s: app.falak.player.data.AppState, r: Reminder, idx: LibraryIndex): Boolean {
        val group = idx.byId[r.channelId]?.group ?: return false
        if (group in s.settings.hiddenGroups[r.playlistId].orEmpty()) return false
        if (s.settings.pin.isEmpty()) return true
        return group !in s.settings.lockedGroups[r.playlistId].orEmpty() &&
            !(s.settings.lockAdult && app.falak.player.data.ADULT_GROUP.containsMatchIn(group))
    }

    /**
     * Keeps [upcomingAlerts] (and the reminder cards and notifications, see ProgramAlerts) up to
     * date as reminders, alert words, the guide, the playlist or what may be shown change, and
     * every 10 minutes as the day moves on. Finished reminders are tidied away.
     */
    private fun watchAlerts() {
        viewModelScope.launch {
            var last: Array<Any?>? = null
            var lastExcluded: Set<String>? = null
            var lastAt = 0L
            while (true) {
                val s = state.value
                val p = playlist
                val idx = index
                val guide = epg.value
                val excluded = currentExclusions()
                val refs = arrayOf<Any?>(p?.id, s.reminders, s.alertWords, idx, guide, s.favorites, s.activeProfile)
                val now = System.currentTimeMillis()
                // Only the playlist id is compared by value; the rest by identity. (Before 8.39 the
                // value test ran first for every part, so a new TV guide (often 100,000+ programmes)
                // was compared item by item on the main thread: the app froze for minutes.)
                val same = last?.let { old -> old.indices.all { old[it] === refs[it] || (it == 0 && old[it] == refs[it]) } } == true &&
                    excluded == lastExcluded
                if (!same || now - lastAt > 10 * 60_000L) {
                    last = refs
                    lastExcluded = excluded
                    lastAt = now
                    val list = if (p == null || (s.reminders.isEmpty() && s.alertWords.isEmpty())) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.Default) {
                            val live = if (excluded.isEmpty()) idx.live else idx.live.filter { it.group !in excluded }
                            val favs = s.favorites[s.mine(p.id)].orEmpty().toHashSet()
                            Alerts.upcoming(p.id, s.reminders, s.alertWords, live, guide, now, favs)
                        }
                    }
                    upcomingAlerts = list
                    // (11.3) Also the reminders that show no card here (another playlist's, a grown-up's in the Kids
                    // profile): their notifications are planned all the same. Null: the lists aren't here yet.
                    val later = Alerts.elsewhere(s.reminders, list, now) { r ->
                        if (r.playlistId != p?.id) s.playlists.any { it.id == r.playlistId } else kidsActive && reminderAllowed(s, r, idx)
                    }
                    app.falak.player.ProgramAlerts.update(
                        getApplication<Application>(),
                        list.takeIf { p != null && idx.all.isNotEmpty() },
                        later,
                        wordsKnown = s.alertWords.isEmpty() || guide.isNotEmpty(),
                        quiet = kidsActive,
                    )
                    if (s.reminders.any { it.stop < now - 3_600_000L }) {
                        repo.update { st -> st.copy(reminders = st.reminders.filter { it.stop >= now - 3_600_000L }) }
                    }
                }
                delay(3_000)
            }
        }
    }

    /**
     * The app stopped unexpectedly last time. Nothing is shown about it (a report goes to the
     * developer, see CrashReports); this once the last playlist and channel don't reopen by
     * themselves, so a crash can't repeat at every start.
     */
    private var crashedLastTime = false

    /** True once the parental PIN was entered in this session. */
    var unlocked by mutableStateOf(false)

    var series by mutableStateOf<Channel?>(null)
        private set
    var seriesInfo by mutableStateOf<SeriesInfo?>(null)
        private set
    var seriesError by mutableStateOf<String?>(null)
        private set

    // ---- one-tap updates (GitHub build only) ----
    var update by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateMessage by mutableStateOf<String?>(null)
    var updateChecking by mutableStateOf(false)
        private set

    /** (12.2) "Check for updates" was pressed: what it finds is shown at once. */
    var updateAsked by mutableStateOf(false)
        private set

    fun checkForUpdates(manual: Boolean) {
        updateAsked = manual
        if (!Updater.enabled || updateChecking) return
        val prefs = getApplication<Application>().getSharedPreferences("updates", 0)
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("lastCheck", 0) < 6 * 3_600_000L) return
        updateChecking = true
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { Updater.check(repo.http) }
                prefs.edit().putLong("lastCheck", now).apply()
                update = info
                if (manual && info == null) updateMessage = "You have the latest version."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.falak.player.data.Caught.note("checking for updates", e)
                if (manual) updateMessage = "Couldn't check for updates: ${e.message}"
            } finally {
                updateChecking = false
            }
        }
    }

    fun dismissUpdate() {
        update = null
    }

    /** The update downloading (0–1), null when not. */
    var updateProgress by mutableStateOf<Float?>(null)

    /** The download under way, and how far it has got (its window may be hidden). */
    private var updateJob: Job? = null
    @Volatile private var updatePart = 0f

    /** "Hide" on the download's window: it carries on, and Android's installer opens when it's done. */
    @Volatile private var updateHidden = false

    fun hideUpdateProgress() {
        updateHidden = true
        updateProgress = null
    }

    /**
     * The old one-tap update, back in 8.63 (the owner): the app downloads the APK and opens Android's installer.
     * Android 8+ asks once to allow The Player to install apps.
     */
    fun installUpdate() {
        val info = update ?: return
        val ctx = getApplication<Application>()
        // (11.3) Still downloading, its window hidden: the window again (two at once spoiled each other's file).
        if (updateJob?.isActive == true) {
            update = null
            updateHidden = false
            updateProgress = updatePart
            return
        }
        if (!Updater.canInstall(ctx)) {
            updateMessage = if (Updater.openInstallPermission(ctx)) {
                "Allow The Player to install apps, then come back and tap Update again."
            } else {
                "Allow installing apps from unknown sources for The Player in your TV's settings (Security / Apps), then tap Update again."
            }
            return
        }
        if (updateProgress != null) return
        update = null
        updateHidden = false
        updatePart = 0f
        updateProgress = 0f
        updateJob = viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    Updater.download(ctx, repo.http, info) { p ->
                        updatePart = p
                        if (!updateHidden) updateProgress = p
                    }
                }
                updateProgress = null
                Updater.install(ctx, apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                // 8.66: the file isn't signed with the app's own key, or (9.0) its key couldn't be read (Updater.keyOf); it was deleted.
                updateProgress = null
                updateMessage = "The update wasn't installed: ${e.message}. Get The Player only from ${Updater.page}"
            } catch (e: Exception) {
                updateProgress = null
                updateMessage = "The update didn't download: ${e.message}. Check the internet and try again " +
                    "(Settings → Fix a problem & help → Check for updates)."
            }
        }
    }

    private var loadJob: Job? = null
    private var seriesJob: Job? = null
    private var loadToken = Any()


    /**
     * The app is opening its saved playlist: the start screen (logo) shows until the lists are
     * ready. Only at start and only with a saved copy (a first download shows its progress instead).
     */
    var startingUp by mutableStateOf(false)
        private set

    /** This load reads the copy saved on the device (quick), not a download from the provider. */
    var fromSaved by mutableStateOf(false)
        private set

    /** What the last update of the open playlist did, for the line above the lists. */
    class UpdateNote(val ok: Boolean, val added: Int, val auto: Boolean)

    /** Shown above the lists: "Playlist updated" for a few seconds, or a failed automatic update until the next one works. */
    var updateNote by mutableStateOf<UpdateNote?>(null)
        private set
    private var noteJob: Job? = null

    private fun noteUpdate(n: UpdateNote) {
        noteJob?.cancel()
        updateNote = n
        if (n.ok) {
            noteJob = viewModelScope.launch {
                delay(5_000)
                if (updateNote === n) updateNote = null
            }
        }
    }

    fun open(p: Playlist, refresh: Boolean = false, atStart: Boolean = false) {
        // (10.9) Updating the open playlist from More, Settings or the menu leaves the page it was asked on.
        if (!refresh || playlist?.id != p.id || index.all.isEmpty()) screen = Screen.LIBRARY
        if (!refresh && playlist?.id == p.id && channels.isNotEmpty()) return
        loadJob?.cancel()
        refreshJob?.cancel()
        // Refresh with the lists on screen: they stay, with "Updating playlist…" above them.
        val updating = refresh && playlist?.id == p.id && index.all.isNotEmpty()
        noteJob?.cancel()
        updateNote = null
        if (playlist?.id != p.id) {
            channels = emptyList()
            index = LibraryIndex.EMPTY
            heroJob?.cancel()
            heroArt.clear()
            heroInfo.clear()
            heroQueue.clear()
            marqueeIndex.clear()
            spotlight.clear()
            rowStates.clear()
            forgetPlaces()
            group = null
            liveFolder = null
            query = ""
            // (Settings → Playlists → Open on. A playlist with no channels shows its first page instead.)
            section = if (state.value.settings.startOn == "live") Section.LIVE else Section.HOME
            sort = Sort.DEFAULT
            guideStatus = ""
            // (11.3) The last playlist's subscription isn't this one's.
            if (!accountForTest) forgetAccount()
            // The guide in memory stays when it is this playlist's (the app was only in the background).
            if (!repo.hasGuideFor(p.id)) repo.clearEpg()
        }
        playlist = p
        readSavedDetails(p)
        error = null
        loading = true
        loadProgress.value = LoadProgress()
        repo.setLast(p.id)
        val token = Any()
        loadToken = token
        fromSaved = !refresh && repo.hasSavedCopy(p)
        startingUp = atStart && fromSaved && repo.openLibrary?.playlistId != p.id
        loadJob = viewModelScope.launch {
            try {
                // Still in memory from before (the app only went to the background, or its screen
                // was rebuilt): show it at once, nothing to read.
                val kept = if (refresh) null else repo.openLibrary?.takeIf { it.playlistId == p.id }
                if (kept != null) {
                    index = kept.index
                    channels = kept.index.raw
                    retidyIfChanged()
                    providerEpg = kept.epgUrl
                    serverTz = kept.serverTz
                    loadedAt = kept.savedAt
                    if (loadToken === token) loading = false
                    // (11.3) Left before its Top 10 and "one of each film" were worked out: now.
                    finishCopies(index)
                    openSavedPlaces()
                    maybeStartLastChannel(p)
                    checkAccount()
                    scheduleFollowCheck(p, token)
                    loadGuide(force = false)
                    if (isStale(kept.savedAt)) {
                        refreshJob?.cancel()
                        refreshJob = viewModelScope.launch { backgroundRefresh(p, token) }
                    }
                    return@launch
                }
                // The saved copy shows at once; a fresh one is fetched only if it is missing or old.
                val t0 = android.os.SystemClock.elapsedRealtime()
                val cached = if (refresh) null else repo.cachedChannels(p)
                val data = cached ?: repo.loadChannels(p, refresh = true, keep = index.byId) { step ->
                    if (loadToken === token) loadProgress.value = step
                }
                val t1 = android.os.SystemClock.elapsedRealtime()
                val added = show(data, announce = refresh)
                val t2 = android.os.SystemClock.elapsedRealtime()
                // (8.49) How long opening took, in a freeze report's steps: reading vs making the lists.
                val ready = "playlist ready: ${if (cached != null) "saved copy read" else "downloaded"} in ${t1 - t0} ms, " +
                    "lists made in ${t2 - t1} ms, ${data.channels.size} items, " +
                    app.falak.player.data.MemoryNote.heap()
                app.falak.player.FreezeWatch.note(ready)
                // (8.57) Also in the system log: the device check times big playlists by it. Counts only.
                android.util.Log.i("FalakTiming", ready)
                // (The device check's bench build reports after 1 s, to see the report.)
                val slow = if (BuildConfig.BUILD_TYPE == "bench") 1_000L else SLOW_OPEN_MS
                if (cached != null && t2 - t0 > slow) reportSlowOpening(p, t2 - t0, ready)
                if (loadToken === token) loading = false
                if (updating) noteUpdate(UpdateNote(ok = true, added = added, auto = false))
                openSavedPlaces()
                maybeStartLastChannel(p)
                checkAccount()
                scheduleFollowCheck(p, token)
                loadGuide(force = refresh)
                if (cached != null && isStale(cached.savedAt)) {
                    refreshJob?.cancel()
                    refreshJob = viewModelScope.launch { backgroundRefresh(p, token) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = app.falak.player.data.hideAddresses(e.message ?: e.toString(), p.url, p.epgUrl)
                app.falak.player.data.PlaylistNotes.failed(getApplication(), p.id)
            } catch (e: OutOfMemoryError) {
                channels = emptyList()
                error = "This playlist is too large for this device's memory."
            } finally {
                if (loadToken === token) {
                    loading = false
                    startingUp = false
                }
            }
        }
    }

    /** Shows a loaded playlist. With [announce], what's new since the list on screen goes to What's new. */
    /** Returns how many items are new since the list on screen (with [announce]). */
    /** [quiet] (8.80): an automatic refresh while the person uses the app, made at background priority. */
    private suspend fun show(data: app.falak.player.data.PlaylistCache, announce: Boolean = false, quiet: Boolean = false): Int {
        val old = index
        val announceAgainst = old.takeIf { announce && it.all.isNotEmpty() }
        // Live channels' guide keys get worked out by the guide load that follows (off the main
        // thread), not here: the lists show as soon as the index is ready.
        val tidy = tidyWanted()
        val order = arrangementNow()
        val edits = editsNow()
        val steps = StringBuilder()
        var builtAt = 0L
        // (8.67) All in one go off the main thread: going back to it in between waited for it each time.
        val pid = playlist?.id
        val (list, added, built) = withContext(if (quiet) quietWork else Dispatchers.Default) {
            // (8.67) The channel names Tidy cleaned last time (cleaning them all took 25 s on the owner's box).
            // (10.0) And the keys merging works out (on by default since 9.3): kept in the same file.
            if ((tidy.first || tidy.second) && pid != null) {
                val tm = android.os.SystemClock.elapsedRealtime()
                app.falak.player.data.Tidy.loadMemo(repo.tidyNamesFile(pid), pid)
                steps.append("names kept read ${android.os.SystemClock.elapsedRealtime() - tm} ms, ")
            }
            val t0 = android.os.SystemClock.elapsedRealtime()
            val list = app.falak.player.data.ensureUniqueIds(data.channels)
            steps.append("unique ids ${android.os.SystemClock.elapsedRealtime() - t0} ms")
            val added = announceAgainst?.let { o -> list.filter { it.id !in o.byId } }.orEmpty()
            // (8.57, a big playlist took long to open) The lists first; the films and series listed more than
            // once, and the Top 10, a moment later (finishCopies), on a quiet thread so the screen stays smooth.
            val built = LibraryIndex.build(list, tidy.first, tidy.second, order, edits, took = { step, ms -> steps.append(", $step $ms ms") }, later = true)
            builtAt = android.os.SystemClock.elapsedRealtime()
            Triple(list, added, built)
        }
        // (8.67) How long the lists, once made, waited for the main thread (busy with something else meanwhile).
        steps.append(", back on the main thread ${android.os.SystemClock.elapsedRealtime() - builtAt} ms")
        index = built
        // (8.93) What it holds, for the Playlists page in Settings.
        if (pid != null && data.channels.isNotEmpty()) {
            app.falak.player.data.PlaylistNotes.counts(getApplication(), pid, built.live.size, built.movies.size, built.series.size)
        }
        // (8.57) Which step of making the lists takes the time, for timing a big playlist. Counts only.
        android.util.Log.i("FalakTiming", "lists: $steps")
        openSteps = steps.toString()
        // (8.67) Names cleaned now are kept for the next opening (on the quiet thread: the lists are up).
        if ((tidy.first || tidy.second) && pid != null && app.falak.player.data.Tidy.memoGrew()) {
            val live = list.filter { it.kind == Kind.LIVE }
            viewModelScope.launch(quietWork) {
                runCatching { app.falak.player.data.Tidy.saveMemo(repo.tidyNamesFile(pid), live) }
            }
        }
        // (11.6) Films still to be downloaded take the address they have in this list.
        if (pid != null) viewModelScope.launch(quietWork) {
            runCatching { app.falak.player.OfflineCenter.listLoaded(pid, { built.byId[it] }, built.movies) }
        }
        // The player keeps its own reference for its channel list: point it at the new copy so
        // the old one can be freed (it otherwise stayed in memory beside the new one).
        if (repo.currentIndex === old) repo.currentIndex = index
        channels = list
        providerEpg = data.epgUrl
        serverTz = data.serverTz
        loadedAt = data.savedAt
        playlist?.let { pl -> repo.openLibrary = app.falak.player.data.Repository.OpenLibrary(pl.id, index, data.epgUrl, data.serverTz, data.savedAt) }
        if (added.isNotEmpty()) playlist?.let { pl -> announceNew(pl, added, list.size) }
        finishCopies(built)
        return added.size
    }

    private var copiesJob: Job? = null

    /** How long each step of making the lists took, the last time a playlist was opened (8.67). */
    private var openSteps = ""

    /**
     * (8.67) The owner's playlist (297,000 items) took ~36 s to open from its saved copy on his TV box; the
     * emulators open the same size in 3–4 s. Opening that slowly sends its numbers (counts and settings
     * only, no names or addresses) so the slow step can be seen on the device itself.
     */
    private fun reportSlowOpening(p: Playlist, ms: Long, ready: String) {
        val s = state.value.settings
        val i = index
        val header = "The Player ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} " +
            "(SDK ${android.os.Build.VERSION.SDK_INT}) · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n\n"
        val text = buildString {
            append(header)
            append(app.falak.player.data.CrashText.SLOW_OPEN).append(": ").append(ms / 1000).append(" s from its saved copy\n")
            append(ready).append('\n')
            append("Making the lists: ").append(openSteps).append('\n')
            append("Playlist: ").append(if (p.isCombined) "combined" else if (p.isPortal) "MAC portal" else p.type.name)
            append(" · ").append(i.live.size).append(" channels, ").append(i.movies.size).append(" films, ")
            append(i.series.size).append(" series · groups ").append(i.groupsOf(Kind.LIVE).size).append('/')
            append(i.groupsOf(Kind.MOVIE).size).append('/').append(i.groupsOf(Kind.SERIES).size).append('\n')
            append("Tidy names ").append(s.cleanNames).append(", merge ").append(s.mergeDuplicates || p.isCombined)
            append(", own order ").append(arrangementNow() != app.falak.player.data.Arrangement.NONE)
            append(", own names ").append(editsNow().size).append('\n')
            append("Device: ").append(Runtime.getRuntime().availableProcessors()).append(" cores, ")
            append(android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?").append(", ")
            append(if (android.os.Process.is64Bit()) "64-bit" else "32-bit").append(" app\n")
        }
        app.falak.player.CrashReports.slowOpening(getApplication<Application>(), repo, text)
    }

    /** One thread at background priority: work that mustn't take the processor from the screen. */
    private val quietWork by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "quiet-work").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    /** The second half of opening (8.57): one of each title in the lists of everything, and the Top 10. */
    private fun finishCopies(built: LibraryIndex) {
        val p = playlist ?: return
        if (!built.waiting) return
        copiesJob?.cancel()
        copiesJob = viewModelScope.launch {
            val t0 = android.os.SystemClock.elapsedRealtime()
            var kept = false
            val keys = withContext(quietWork) {
                val print = built.copiesPrint()
                repo.savedCopies(p.id, print)?.also { kept = true } ?: built.findCopies().also { repo.saveCopies(p.id, print, it) }
            }
            // The same lists put in another order meanwhile (Arrange) are still waiting: they get them too.
            val base = index.takeIf { it === built || (it.waiting && it.raw === built.raw) } ?: return@launch
            val done = withContext(quietWork) { base.withCopies(keys) }
            if (index !== base) return@launch
            index = done
            if (repo.currentIndex === base) repo.currentIndex = done
            repo.openLibrary?.takeIf { it.index === base || it.index === built }?.let { o ->
                repo.openLibrary = app.falak.player.data.Repository.OpenLibrary(o.playlistId, done, o.epgUrl, o.serverTz, o.savedAt)
            }
            android.util.Log.i("FalakTiming", "copies and Top 10 ${if (kept) "(kept)" else "(worked out)"} in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
            // (8.69) The search list next, quietly: the first search on a big playlist waited for it.
            val ts = android.os.SystemClock.elapsedRealtime()
            withContext(quietWork) { runCatching { done.warmSearch() } }
            android.util.Log.i("FalakTiming", "search list ready in ${android.os.SystemClock.elapsedRealtime() - ts} ms")
        }
    }

    /** New channels, films and series found by a refresh: a What's new entry and a notification. */
    private fun announceNew(p: Playlist, added: List<Channel>, total: Int) {
        // A changed playlist link can make everything look new: that isn't news.
        if (added.size > maxOf(500, total / 4)) return
        // (11.3) Whoever is watching and even once the PIN was given: an entry stays for two days. Kids mode isn't
        // counted (What's new needs the PIN there), so the grown-ups hear of what came meanwhile.
        val s = state.value.settings
        val hidden = added.mapTo(HashSet()) { it.group }.filterTo(HashSet()) { keptFromNews(s, p.id, it) }
        val shown = if (hidden.isEmpty()) added else added.filter { it.group !in hidden }
        if (shown.isEmpty()) return
        val notice = repo.addNotice(p, shown)
        if (s.notifyNew && !kidsActive) app.falak.player.data.Notifier.newContent(getApplication<Application>(), notice)
    }

    /** When the open playlist was downloaded (epoch ms). */
    var loadedAt by androidx.compose.runtime.mutableLongStateOf(0L)
        private set
    /** A quiet refresh is running; the lists stay usable. */
    var refreshing by mutableStateOf(false)
        private set

    private fun isStale(savedAt: Long): Boolean {
        val hours = state.value.settings.autoRefreshHours
        return hours > 0 && System.currentTimeMillis() - savedAt > hours * 3_600_000L
    }

    private suspend fun backgroundRefresh(p: Playlist, token: Any) {
        // A few minutes after the app opens, once it has settled (and the guide is done): one
        // heavy job at a time keeps it smooth and avoids memory spikes right at start.
        delay(REFRESH_DELAY_MS)
        guideJob?.join()
        if (loadToken !== token || playlist?.id != p.id) return
        // Never while a film or channel plays (it would compete with the stream for memory and
        // bandwidth): wait until the player closes, then give the app a minute.
        if (repo.playerOpen || repo.previewOpen || repo.listening) {
            while (repo.playerOpen || repo.previewOpen || repo.listening) delay(10_000)
            delay(60_000)
            if (loadToken !== token || playlist?.id != p.id) return
        }
        lastRefreshTry = System.currentTimeMillis()
        // A refresh needs room to work beside the list on screen; with little left (a very big
        // playlist and a film buffering), wait for the next time the app comes to the front.
        if (heapUsed() > 0.6 && withContext(Dispatchers.Default) { Runtime.getRuntime().gc(); heapUsed() } > 0.6) return
        refreshing = true
        try {
            val fresh = repo.loadChannels(p, refresh = true, quietly = true, keep = index.byId)
            if (loadToken !== token || playlist?.id != p.id) return
            val added = show(fresh, announce = true, quiet = true)
            error = null // (11.3) (what an earlier update said)
            noteUpdate(UpdateNote(ok = true, added = added, auto = true))
            // New channels pick up the guide on its next load; don't restart one that's running.
            if (guideJob?.isActive != true) loadGuide(force = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.falak.player.data.Caught.note("updating a playlist", e)
            // Keep the saved copy; we'll try again next time. Said above the lists (it used to be silent).
            if (loadToken === token) noteUpdate(UpdateNote(ok = false, added = 0, auto = true))
            app.falak.player.data.PlaylistNotes.failed(getApplication(), p.id)
        } catch (e: OutOfMemoryError) {
            if (loadToken === token) noteUpdate(UpdateNote(ok = false, added = 0, auto = true))
        } finally {
            refreshing = false
        }
    }

    private var followJob: Job? = null

    /** A few minutes after a playlist opens (once the guide and any refresh are done): followed series. */
    private fun scheduleFollowCheck(p: Playlist, token: Any) {
        followJob?.cancel()
        followJob = viewModelScope.launch {
            delay(REFRESH_DELAY_MS + 60_000L)
            guideJob?.join()
            refreshJob?.join()
            if (loadToken !== token || playlist?.id != p.id) return@launch
            checkFollowedSeries(p)
        }
    }

    /** Share of the app's memory limit in use (0–1). */
    private fun heapUsed(): Double {
        val r = Runtime.getRuntime()
        return (r.totalMemory() - r.freeMemory()).toDouble() / r.maxMemory()
    }

    private var refreshJob: Job? = null
    /** When a quiet refresh last ran (even if it failed): a failing provider isn't retried at every turn. */
    private var lastRefreshTry = 0L

    /** Called when the app comes back to the front: refresh quietly if the playlist got old. */
    fun refreshIfStale() {
        val p = playlist ?: return
        if (loading || refreshing || loadedAt == 0L || !isStale(loadedAt)) return
        if (refreshJob?.isActive == true) return // one at a time (it waits a few minutes before starting)
        if (System.currentTimeMillis() - lastRefreshTry < 30 * 60_000L) return
        val token = loadToken
        refreshJob = viewModelScope.launch { backgroundRefresh(p, token) }
    }

    /** Returns an error message, or null on success. */
    suspend fun addPlaylist(
        type: SourceType, name: String, url: String, user: String, pass: String,
        epgUrl: String, userAgent: String, file: Uri?, portal: Boolean = false, mac: String = "",
    ): String? = if (type == SourceType.XTREAM && user.isBlank() && pass.isBlank() && XtreamApi.fromM3uLink(url.trim()) != null) {
        // (11.4) The provider's whole link pasted as the server (the window opens on a username and password): it has both in it.
        addPlaylist(SourceType.M3U_URL, name, url, "", "", epgUrl, userAgent, null)
    } else try {
        val id = UUID.randomUUID().toString()
        val epg = epgUrl.trim()
        val ua = userAgent.trim()
        val p = if (portal) {
            // A MAC portal: checked before it's added (the portal must take this MAC).
            require(url.isNotBlank()) { "Enter the portal's address" }
            require(mac.isNotBlank()) { "Enter the MAC address your provider activated" }
            val m = app.falak.player.data.Portal.normalizeMac(mac)
                ?: throw IllegalArgumentException("That MAC address isn't right: it has 12 letters and digits, like 00:1A:79:12:34:56")
            repo.portalLogin(url.trim(), m, ua)
            Playlist(id, name.trim().ifBlank { nextPlaylistName() }, SourceType.M3U_URL, url.trim(), epgUrl = epg, userAgent = ua.ifBlank { app.falak.player.data.Portal.MAG_UA }, mac = m)
        } else when (type) {
            SourceType.M3U_URL -> {
                require(url.isNotBlank()) { "Enter the playlist link" }
                Playlist(id, name.trim().ifBlank { nextPlaylistName() }, type, url.trim(), epgUrl = epg, userAgent = ua)
            }
            SourceType.M3U_FILE -> {
                requireNotNull(file) { "Choose a playlist file" }
                val path = repo.importFile(file, id)
                Playlist(id, name.trim().ifBlank { nextPlaylistName() }, type, path, epgUrl = epg, userAgent = ua)
            }
            SourceType.XTREAM -> {
                require(url.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) {
                    "Fill in server, username and password"
                }
                val server = XtreamApi.normalize(url)
                repo.xtreamLogin(server, user.trim(), pass.trim(), ua)
                Playlist(id, name.trim().ifBlank { nextPlaylistName() }, type, server, user.trim(), pass.trim(), epg, ua)
            }
        }
        repo.addPlaylist(p)
        // 8.57 (the owner): once it has opened, offer to hide what isn't wanted (Live, Films, Series, groups).
        offerGroupsFor = p.id
        open(p)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        app.falak.player.data.hideAddresses(e.message ?: "Something went wrong", url)
    }

    /** (11.4) Playlists sent from a phone to a TV's "Add your playlist" page: the one that came opens by itself, as one added here. */
    fun openArrived(came: List<Playlist>) {
        val p = came.firstOrNull { it.id == state.value.lastPlaylistId } ?: came.firstOrNull() ?: return
        // (A backup with several brings what was hidden with it.)
        if (came.size == 1) offerGroupsFor = p.id
        open(p)
    }

    /**
     * Everything of a playlist changed after adding it (8.59, the owner): name, kind, address (a provider's new
     * "DNS"), login, MAC, guide link, User-Agent, another file. The id stays, so favorites, history, hidden groups
     * and progress stay. A new login is checked first, as when adding. A new source downloads it again.
     */
    suspend fun editPlaylist(
        old: Playlist, type: SourceType, name: String, url: String, user: String, pass: String,
        epgUrl: String, userAgent: String, file: Uri?, portal: Boolean, mac: String,
    ): String? = try {
        val ua = userAgent.trim()
        val base = old.copy(name = name.trim().ifBlank { old.name }, epgUrl = epgUrl.trim())
        val p = if (portal) {
            require(url.isNotBlank()) { "Enter the portal's address" }
            require(mac.isNotBlank()) { "Enter the MAC address your provider activated" }
            val m = app.falak.player.data.Portal.normalizeMac(mac)
                ?: throw IllegalArgumentException("That MAC address isn't right: it has 12 letters and digits, like 00:1A:79:12:34:56")
            base.copy(
                type = SourceType.M3U_URL, url = url.trim(), username = "", password = "",
                userAgent = ua.ifBlank { app.falak.player.data.Portal.MAG_UA }, mac = m,
            )
        } else when (type) {
            SourceType.M3U_URL -> {
                require(url.isNotBlank()) { "Enter the playlist link" }
                base.copy(type = type, url = url.trim(), username = "", password = "", userAgent = ua, mac = "")
            }
            SourceType.M3U_FILE -> {
                val path = if (file != null) {
                    repo.importFile(file, old.id)
                } else {
                    old.url.takeIf { old.type == SourceType.M3U_FILE && !old.isCombined && it.isNotBlank() }
                        ?: throw IllegalArgumentException("Choose a playlist file")
                }
                base.copy(type = type, url = path, username = "", password = "", userAgent = ua, mac = "")
            }
            SourceType.XTREAM -> {
                require(url.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) { "Fill in server, username and password" }
                base.copy(
                    type = type, url = XtreamApi.normalize(url), username = user.trim(), password = pass.trim(),
                    userAgent = ua, mac = "",
                )
            }
        }
        val login = p.type != old.type || p.url != old.url || p.username != old.username ||
            p.password != old.password || p.mac != old.mac
        val source = login || p.userAgent != old.userAgent || file != null
        val guide = p.epgUrl != old.epgUrl
        if (login) {
            if (p.isPortal) {
                repo.portalLogin(p.url, p.mac, p.userAgent)
            } else if (p.type == SourceType.XTREAM) {
                repo.xtreamLogin(p.url, p.username, p.password, p.userAgent)
            }
        }
        if (p != old) {
            val current = playlist?.id == p.id
            // (Before it's kept: followOutsideChanges then sees nothing new in it.)
            if (current) playlist = p
            repo.updatePlaylist(p)
            if (source || guide) repo.forgetCopy(p.id, guide = guide || login)
            if (login) app.falak.player.OfflineCenter.loginChanged(p.id)
            if (current && source) {
                open(p, refresh = true)
            } else if (current) {
                if (guide) loadGuide(force = true, delayMs = 500)
            }
        }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        app.falak.player.data.hideAddresses(e.message ?: "Something went wrong", url)
    }

    // ---- TV guide ----
    private var providerEpg = ""
    /** Xtream server time zone, used for replay URLs. */
    var serverTz = ""
        private set
    var guideStatus by mutableStateOf("")
        private set
    var guideLoading by mutableStateOf(false)
        private set
    private var guideJob: Job? = null

    private var guideRun = 0
    private var guideKeeper: Job? = null

    /**
     * (8.71) While the lists are on screen the guide is downloaded again, quietly, once it is 7 hours old (it was
     * downloaded only when the app opened after 8 hours, so it could be waited for). The old guide stays shown
     * until the new one is read. Not while a film or channel plays full screen (MainActivity is stopped then).
     */
    fun keepGuideFresh(on: Boolean) {
        guideKeeper?.cancel()
        guideKeeper = null
        if (!on || android.os.Build.FINGERPRINT == "robolectric") return
        guideKeeper = viewModelScope.launch {
            delay(20_000)
            while (true) {
                val p = playlist
                val age = p?.let { repo.guideAgeMs(it.id) }
                if (p != null && age != null && (age > GUIDE_QUIET_REFRESH_MS || repo.guideWanted(p.id)) && guideJob?.isActive != true) loadGuide(force = true)
                delay(15 * 60_000L)
            }
        }
    }

    /**
     * (Re)loads the guide. [delayMs] lets several quick changes (adding sources one by one)
     * end up as a single download instead of one per tap.
     */
    fun loadGuide(force: Boolean, delayMs: Long = 0) {
        val p0 = playlist ?: return
        if (channels.isEmpty()) return
        guideJob?.cancel()
        guideLoading = true
        val run = ++guideRun
        guideJob = viewModelScope.launch {
            try {
                if (delayMs > 0) delay(delayMs)
                val p = playlist?.takeIf { it.id == p0.id } ?: return@launch
                guideStatus = repo.loadGuide(p, guideTargets(), p.epgUrl.ifBlank { providerEpg }, force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                guideStatus = "Guide failed to load: " + app.falak.player.data.hideAddresses(e.message.orEmpty(), p0.url, p0.epgUrl, providerEpg)
            } catch (e: OutOfMemoryError) {
                repo.clearEpg()
                guideStatus = "The guide is too large for this device. Remove some guide sources."
            } finally {
                if (run == guideRun) guideLoading = false
            }
        }
    }

    /** Saves playlist changes; new guide sources reload the guide, a time correction applies instantly. */
    fun updatePlaylist(p0: Playlist, reloadGuide: Boolean) {
        val p = p0.copy(extraEpg = p0.extraEpg.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
        val current = playlist?.id == p.id
        if (current) playlist = p
        repo.updatePlaylist(p)
        if (current) {
            if (reloadGuide) {
                loadGuide(force = true, delayMs = 1_500)
            } else {
                // Shifting thousands of programmes is real work: keep it off the main thread.
                viewModelScope.launch(Dispatchers.Default) { runCatching { repo.publishGuide(p.epgShiftMinutes) } }
            }
        }
    }

    /** The open playlist as it is kept now (11.3: a linked device may have changed it). */
    private fun playlistNow(): Playlist? = playlist?.let { p -> state.value.playlists.firstOrNull { it.id == p.id } ?: p }

    /** Uses the playlist as it is now (not as a screen last saw it), so quick taps never undo each other. */
    fun addGuideSources(urls: List<String>) {
        val p = playlistNow() ?: return
        val next = (p.extraEpg + urls).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (next != p.extraEpg) updatePlaylist(p.copy(extraEpg = next), true)
    }

    fun shiftGuide(minutes: Int) {
        val p = playlistNow() ?: return
        updatePlaylist(p.copy(epgShiftMinutes = (p.epgShiftMinutes + minutes).coerceIn(-720, 720)), false)
    }

    fun removeGuideSource(url: String) {
        val p = playlistNow() ?: return
        updatePlaylist(p.copy(extraEpg = p.extraEpg - url, epgSourceShift = p.epgSourceShift - url), true)
    }

    /** Moves one guide source's times by [minutes] (total), found by comparing it with the others. */
    fun setGuideSourceShift(url: String, minutes: Int) {
        val p = playlistNow() ?: return
        val next = if (minutes == 0) p.epgSourceShift - url else p.epgSourceShift + (url to minutes.coerceIn(-720, 720))
        updatePlaylist(p.copy(epgSourceShift = next), true)
    }

    fun replay(ch: Channel, prog: Program, now: Long): Channel? {
        val url = try {
            Catchup.url(ch, prog, serverTz, now)
        } catch (e: Exception) {
            null
        } ?: return null
        return Catchup.asItem(ch, prog, url)
    }

    /** (8.93) Settings → Playlists: one place up ([delta] −1) or down (+1). The order is this list's everywhere. */
    fun movePlaylist(p: Playlist, delta: Int) {
        repo.update { s ->
            val i = s.playlists.indexOfFirst { it.id == p.id }
            val j = i + delta
            if (i < 0 || j !in s.playlists.indices) s
            else s.copy(playlists = s.playlists.toMutableList().apply { add(j, removeAt(i)) })
        }
    }

    /** (8.93) Settings → Playlists → Edit: the Playlists page opens its edit window for this one. */
    var editAsked by mutableStateOf<String?>(null)

    fun askEdit(p: Playlist) {
        switcherOpen = false
        editAsked = p.id
        screen = Screen.PLAYLISTS
    }

    /** (8.93) The switcher's "Manage playlists": Settings → Playlists & channels → Your playlists. */
    fun managePlaylists() {
        switcherOpen = false
        settingsPage = SettingsPage.MY_PLAYLISTS
        screen = Screen.SETTINGS
    }

    fun remove(p: Playlist) {
        app.falak.player.data.PlaylistNotes.forget(getApplication(), p.id)
        // (First, so nothing under way for it writes its files again.)
        if (playlist?.id == p.id) closeRemoved()
        repo.removePlaylist(p.id)
        dropDetails(p.id)
        AccountStore.remove(getApplication(), p.id)
        app.falak.player.SubscriptionAlarm.cancel(getApplication(), p.id)
        app.falak.player.data.WatchNext.clear(getApplication(), p.id)
    }

    /** The open playlist was removed, here or on a linked device (11.3): its work stops and its lists leave the memory. */
    private fun closeRemoved() {
        for (job in listOf(loadJob, refreshJob, guideJob, followJob, copiesJob, heroJob)) job?.cancel()
        playlist = null
        channels = emptyList()
        index = LibraryIndex.EMPTY
        loading = false
        savedDetailsFor = null
        savedDetails.clear()
        forgetAccount()
        repo.clearEpg()
        if (!repo.playerOpen && !repo.listening) repo.currentIndex = LibraryIndex.EMPTY
        if (screen != Screen.SYNC && screen != Screen.SETTINGS) screen = Screen.PLAYLISTS
    }

    /** The film and series details kept for a playlist that was removed. */
    private fun dropDetails(id: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { app.falak.player.data.DetailsCache.delete(detailsDir, id) } }
    }

    fun toggleFavorite(ch: Channel) {
        playlist?.let { repo.toggleFavorite(it.id, ch.id) }
    }

    fun prepareQueue(list: List<Channel>, ch: Channel) {
        repo.playQueue = list
        repo.currentPlaylist = playlist
        repo.currentIndex = index
        repo.excludedGroups = currentExclusions()
        // (11.3: an episode's only. A reminder or the phone remote can play a channel or a film over a series' page.)
        val show = series.takeIf { screen == Screen.SERIES && ch.kind == Kind.SERIES }
        repo.currentSeries = show
        // For episodes, remember the series itself in "Recent".
        val recentId = show?.id ?: ch.id
        // (Catch-up and add-on links are one-offs: not in Recent.)
        if (!recentId.startsWith("cu:") && !recentId.startsWith("addon:")) playlist?.let { repo.addRecent(it.id, recentId) }
    }

    fun openSeries(ch: Channel, /** Another copy of the series on show: in its place, not over it. */ instead: Boolean = false) {
        playlist ?: return
        if (screen == Screen.LIBRARY) openedFrom = ch.id
        goTo(Screen.SERIES, again = !instead && series?.id != ch.id) { loadSeries(ch) }
    }

    /** [ch] is the series on show; its episodes are fetched unless [known]. */
    private fun loadSeries(ch: Channel, known: SeriesInfo? = null) {
        val p = playlist ?: return
        series = ch
        seriesInfo = known
        seriesError = null
        seriesJob?.cancel()
        if (known != null) return
        seriesJob = viewModelScope.launch {
            try {
                seriesInfo = repo.loadSeries(p, ch.seriesId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                seriesError = e.message ?: e.toString()
            }
        }
    }

    // ---- the order chosen (Arrange, "To top") ----

    /** What Arrange shows: the groups of a kind (group null) or the channels of one group. */
    data class ArrangeTarget(val kind: Kind, val group: String?)

    var arrangeTarget by mutableStateOf<ArrangeTarget?>(null)

    fun openArrange(kind: Kind, group: String?) {
        arrangeTarget = ArrangeTarget(kind, group)
        screen = Screen.ARRANGE
    }

    /** The groups of [kind] as they show (hidden ones left out), in their order now. */
    fun groupOrder(kind: Kind): List<String> {
        val hidden = playlist?.let { state.value.settings.hiddenGroups[it.id] }.orEmpty().toHashSet()
        return index.groupsOf(kind).keys.filter { it !in hidden }
    }

    /**
     * Group [g] of [kind] [delta] places up (−1) or down (1), or to the top. Returns its place
     * now (−1: it didn't move). The lists show the new order at once.
     */
    fun moveGroup(kind: Kind, g: String, delta: Int, toTop: Boolean = false): Int {
        val p = playlist ?: return -1
        val order = groupOrder(kind).toMutableList()
        if (!moveIn(order, g, delta, toTop)) return -1
        // The playlist's own order of the groups.
        val natural = HashMap<String, Int>()
        for (name in index.plainGroupNames(kind)) natural[name] = natural.size
        val keep = app.falak.player.data.Arrangement.trimmed(order, natural)
        rearrange(p) { a -> a.copy(groups = if (keep.isEmpty()) a.groups - kind.name else a.groups + (kind.name to keep)) }
        return order.indexOf(g)
    }

    /**
     * Channel (film, series) [ch] [delta] places up or down in its group, or to the top. Returns
     * its place now (−1: it didn't move). The lists show the new order at once.
     */
    fun moveChannel(ch: Channel, delta: Int, toTop: Boolean = false): Int {
        val p = playlist ?: return -1
        val list = index.groupsOf(ch.kind)[ch.group] ?: return -1
        val order = list.map { it.id }.toMutableList()
        if (!moveIn(order, ch.id, delta, toTop)) return -1
        // The group's own order in the playlist.
        val natural = HashMap<String, Int>(list.size * 2)
        index.plainGroup(ch.kind, ch.group).forEachIndexed { i, c -> natural[c.id] = i }
        val keep = app.falak.player.data.Arrangement.trimmed(order, natural)
        val key = app.falak.player.data.Arrangement.channelsKey(ch.kind, ch.group)
        rearrange(p) { a -> a.copy(channels = if (keep.isEmpty()) a.channels - key else a.channels + (key to keep)) }
        return order.indexOf(ch.id)
    }

    /** Back to the playlist's own order: the groups of [kind] (group null), or one group's channels. */
    fun resetOrder(kind: Kind, group: String?) {
        val p = playlist ?: return
        rearrange(p) { a ->
            if (group == null) a.copy(groups = a.groups - kind.name) else a.copy(channels = a.channels - app.falak.player.data.Arrangement.channelsKey(kind, group))
        }
    }

    /** Keeps the new order, and shows it at once: only the groups it touches are sorted again. */
    private fun rearrange(p: Playlist, change: (app.falak.player.data.Arrangement) -> app.falak.player.data.Arrangement) {
        repo.arrange(p.id, change)
        applyArrangement()
    }

    /** The lists in the order kept for the open playlist, without building them again. */
    private fun applyArrangement() {
        val order = arrangementNow()
        val old = index
        if (old.raw.isEmpty() || old.arrangement == order) return
        val next = old.rearranged(order)
        index = next
        if (repo.currentIndex === old) repo.currentIndex = next
        val p = playlist ?: return
        repo.openLibrary?.takeIf { it.playlistId == p.id }?.let { kept ->
            repo.openLibrary = app.falak.player.data.Repository.OpenLibrary(kept.playlistId, next, kept.epgUrl, kept.serverTz, kept.savedAt)
        }
    }

    /** Whether an order was chosen for the groups of [kind] (group null) or for one group's channels. */
    fun isArranged(kind: Kind, group: String?): Boolean {
        val a = arrangementNow()
        return if (group == null) !a.groups[kind.name].isNullOrEmpty() else !a.channels[app.falak.player.data.Arrangement.channelsKey(kind, group)].isNullOrEmpty()
    }

    private fun <T> moveIn(order: MutableList<T>, item: T, delta: Int, toTop: Boolean): Boolean {
        val at = order.indexOf(item)
        if (at < 0) return false
        val to = if (toTop) 0 else (at + delta).coerceIn(0, order.lastIndex)
        if (to == at) return false
        order.removeAt(at)
        order.add(to, item)
        return true
    }

    /** Screenshot tests: a series' page with its episodes, without asking a provider. */
    @androidx.annotation.VisibleForTesting
    fun showSeriesForTest(show: Channel, info: SeriesInfo) {
        seriesJob?.cancel()
        series = show
        seriesInfo = info
        seriesError = null
        screen = Screen.SERIES
    }

    fun updateSettings(transform: (Settings) -> Settings) = repo.updateSettings(transform)


    /** Follow or stop following a series (new episodes show in What's new). */
    fun toggleFollow(show: Channel, episodes: Int) {
        val p = playlist ?: return
        if (repo.isFollowed(p.id, show.seriesId)) repo.unfollow(p.id, show.seriesId) else repo.follow(p.id, show, episodes)
    }

    /** Followed series of [p]: any new episodes since last time ([app.falak.player.NewEpisodes])? Never while something plays. */
    private suspend fun checkFollowedSeries(p: Playlist) = app.falak.player.NewEpisodes.check(
        repo, p,
        showOf = { id -> index.series.firstOrNull { it.seriesId == id } },
        ready = {
            while (repo.playerOpen || repo.previewOpen || repo.listening) delay(30_000)
            playlist?.id == p.id
        },
    ) { notice ->
        if (state.value.settings.notifyNew) app.falak.player.data.Notifier.newContent(getApplication<Application>(), notice)
    }

    // ---- What's new, and pages asked for from elsewhere (the player, a notification) ----

    /** A channel to start playing as the app opens (MainActivity starts the player). */
    var autoPlay by mutableStateOf<Pair<List<Channel>, Channel>?>(null)

    /**
     * Fresh start (the app was fully closed): play again the live channel watched last, with its
     * group to zap through. Only once per start, never after a crash, and never a hidden or
     * locked channel.
     */
    private fun maybeStartLastChannel(p: Playlist) {
        // A long-press shortcut of the app's icon was waiting for the playlist (8.40).
        if (shortcutWaiting != null && !choosingProfile) {
            shortcutWaiting?.let { openShortcut(it) }
            return
        }
        if (repo.autoPlayChecked) return
        repo.autoPlayChecked = true
        // "Who's watching?" first: then that profile's last channel.
        if (choosingProfile) {
            lastChannelPending = true
            return
        }
        startLastChannel(p)
    }

    /** A fresh start waits for the profile to be picked before playing its last channel. */
    private var lastChannelPending = false

    private fun startLastChannel(p: Playlist) {
        val s = state.value
        if (!s.settings.startLastChannel || crashedLastTime) return
        val ch = s.lastLive[s.mine(p.id)]?.let { index.byId[it] } ?: return
        if (ch.kind != Kind.LIVE || ch.group in currentExclusions()) return
        // 8.65: in the list it was played from last time (Favorites, Recently watched, a group…).
        val from = PlayFrom.kept(getApplication<Application>(), p.id, ch.id)?.let { name ->
            val me = s.mine(p.id)
            PlayFrom.candidates(
                Kind.LIVE, index.byId, index.groupsOf(Kind.LIVE), s.favorites[me].orEmpty(), s.favLists[me].orEmpty(),
                s.recents[me].orEmpty(), currentExclusions(),
            )[name]?.takeIf { l -> l.any { it.id == ch.id } }
        }
        autoPlay = (from ?: index.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)) to ch
    }

    /** Set when Settings, the guide or What's new was opened from the player's Menu: Back returns to it. */
    var backToPlayer: Int? = null
        set(value) {
            field = value
            detourDepth = trail.size
        }

    /** How many pages were behind the one opened from the player. */
    private var detourDepth = 0

    /** The item to play again (index in the play queue); MainActivity starts the player. */
    var resumePlayerAt by mutableStateOf<Int?>(null)

    /** Back from a page opened from the lists, More or the player (Settings, Recordings, Downloads, the guide). */
    fun closePage() = back()

    fun markNoticesRead() = repo.markNoticesRead()

    fun clearNotices() = repo.clearNotices()

    /** Opens the group a What's new entry points at (switching playlist if needed). */
    fun showNoticeGroup(n: app.falak.player.data.Notice, g: app.falak.player.data.NoticeGroup) {
        val p = state.value.playlists.firstOrNull { it.id == n.playlistId } ?: return
        if (playlist?.id != p.id) open(p)
        screen = Screen.LIBRARY
        openGroup(sectionFor(g), g.group)
        query = ""
    }

    /** "HOME", "MOVIES", "SETTINGS", "NOTICES"…: opens that page. */
    fun navigate(where: String) {
        // (8.99) A hint in the player ("SETTINGS:SUBTITLE_STYLE:inTime"): that setting.
        if (where.startsWith("SETTINGS:")) {
            SettingsLinks.decode(where)?.let { openSettingsAt(it) } ?: run { screen = Screen.SETTINGS }
            return
        }
        // (12.0) The player's "Wrong TV guide?" → "Look for it by name".
        if (where.startsWith("FIXGUIDE:")) {
            guideFixFor = index.byId[where.substringAfter(':')]
            return
        }
        when (where) {
            "SETTINGS" -> screen = Screen.SETTINGS
            "NOTICES" -> screen = Screen.NOTICES
            "DOWNLOADS" -> screen = Screen.DOWNLOADS
            "RECORDINGS" -> screen = Screen.RECORDINGS
            "MORE" -> if (playlist != null) screen = Screen.MORE
            "GUIDE" -> if (playlist != null) screen = Screen.GUIDE
            "SPORTS" -> if (playlist != null && !kidsActive) screen = Screen.SPORTS
            // The player's Search (8.49): Home's search, its box ready.
            "SEARCH" -> openSearch()
            // The player's Home button: the add-ons' portal and any page left as they were, Home shown.
            "HOME" -> {
                if (playlist == null) {
                    screen = Screen.PLAYLISTS
                    return
                }
                screen = Screen.LIBRARY
                groupAt[section] = group
                section = Section.HOME
                group = null
                query = ""
                addons.closeItem()
            }
            else -> {
                val s = Section.entries.firstOrNull { it.name == where } ?: return
                if (playlist == null) return
                screen = Screen.LIBRARY
                groupAt[section] = group
                section = s
                group = null
                query = ""
            }
        }
    }

    // ---- hidden groups ----

    private fun pinKey(kind: Kind, group: String) = "${playlist?.id}|${kind.name}|$group"

    /** A group pinned to Home (8.34). */
    fun isPinned(kind: Kind, group: String): Boolean = pinKey(kind, group) in state.value.settings.homePins

    /** Pins a group to Home, or takes it off. */
    fun togglePin(kind: Kind, group: String) {
        if (playlist == null) return
        val key = pinKey(kind, group)
        updateSettings { s -> s.copy(homePins = if (key in s.homePins) s.homePins - key else s.homePins + key) }
    }

    /** This playlist's pinned groups, in the order pinned. */
    fun pinnedGroups(s: app.falak.player.data.Settings): List<Pair<Kind, String>> {
        val id = playlist?.id ?: return emptyList()
        return s.homePins.mapNotNull { k ->
            val parts = k.split('|', limit = 3)
            if (parts.size != 3 || parts[0] != id) return@mapNotNull null
            val kind = runCatching { Kind.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
            kind to parts[2]
        }
    }

    fun toggleHiddenGroup(group: String) {
        val p = playlist ?: return
        val hide = group !in state.value.settings.hiddenGroups[p.id].orEmpty()
        repo.setGroupsHidden(p.id, listOf(group), hide)
        if (hide && this.group == group) this.group = null
    }

    fun setGroupsHidden(groups: Collection<String>, hidden: Boolean) {
        val p = playlist ?: return
        repo.setGroupsHidden(p.id, groups, hidden)
    }

    /** Hidden groups of the open playlist. */
    private fun hiddenNow(): Set<String> =
        playlist?.let { state.value.settings.hiddenGroups[it.id] }.orEmpty().toHashSet()

    /** Kids mode: every group of the open playlist that wasn't chosen for kids. */
    fun kidsHidden(s: Settings = state.value.settings, idx: LibraryIndex = index): Set<String> {
        val p = playlist ?: return emptySet()
        if (!s.kidsMode || !kidsActive) return emptySet()
        val allowed = s.kidsGroups[p.id].orEmpty().toHashSet()
        val out = HashSet<String>()
        for (kind in Kind.entries) idx.groupsOf(kind).keys.filterTo(out) { it !in allowed }
        return out
    }

    /** Kids mode is on and the PIN was given for this visit to Settings (or another locked page). */
    var kidsUnlocked by mutableStateOf(false)

    /** The Kids profile is the one watching (only when kids mode is on in Settings). */
    var kidsActive by mutableStateOf(false)
        private set

    /** "Who's watching?" is on screen: each time the app opens while kids mode is on. */
    var choosingProfile by mutableStateOf(false)

    /** (8.92) The "Which playlist?" page (Settings → When the app opens → Ask every time). */
    var choosingPlaylist by mutableStateOf(false)

    /** (8.92) The quick playlist switcher (the TV menu's Playlists, the phone's profile picture). */
    var switcherOpen by mutableStateOf(false)

    /** (8.92) "Add a playlist" asked from the switcher or the start page: the Playlists page opens its window. */
    var addPlaylistAsked by mutableStateOf(false)

    /** Opens [p] from the switcher or the start page. */
    fun switchTo(p: Playlist) {
        switcherOpen = false
        val atStart = choosingPlaylist
        choosingPlaylist = false
        if (playlist?.id == p.id) {
            screen = Screen.LIBRARY
            return
        }
        open(p, atStart = atStart)
    }

    fun askAddPlaylist() {
        switcherOpen = false
        choosingPlaylist = false
        addPlaylistAsked = true
        screen = Screen.PLAYLISTS
    }

    /** (8.93) When [p]'s saved copy was written (0 = none). */
    fun savedCopyAt(p: Playlist): Long = repo.savedCopyAt(p)

    /** (12.5) When the open playlist's names were read from the provider, for the matches written in them (0 = not known). */
    fun listAt(): Long = listAtForTest ?: playlist?.let { runCatching { repo.savedCopyAt(it) }.getOrNull() } ?: 0L

    /** Screen tests: no copy is saved there. */
    internal var listAtForTest: Long? = null

    /** (8.93) Settings → Playlists: the playlist whose Remove was pressed (its window is up). */
    var removeAsked by mutableStateOf<String?>(null)

    /** Back on the first page: "Leave The Player?" */
    var confirmExit by mutableStateOf(false)

    /** "Who's watching?" when the app opens: with kids mode on, or with extra profiles. */
    fun profilesWanted(s: AppState = state.value): Boolean =
        s.settings.kidsMode || (s.settings.profilesOn && s.profiles.isNotEmpty())

    /** [id]: "" the main profile, [KIDS_PROFILE], or one of the extra profiles. */
    fun chooseProfile(id: String) {
        // A kids' "that's all for today" page belongs to the profile that saw it.
        app.falak.player.data.KidsClock.dismiss()
        // (11.3) Nor does what plays small, or a PIN given before.
        MiniPlayerState.close()
        guidePreview = null
        unlocked = false
        val kids = id == KIDS_PROFILE
        kidsActive = kids
        repo.kidsActive = kids
        repo.setActiveProfile(id)
        repo.excludedGroups = currentExclusions()
        choosingProfile = false
        kidsUnlocked = false
        forgetPlaces()
        group = null
        query = ""
        // (8.92) Each profile opens the playlist it watched last.
        if (!choosingPlaylist && playlist != null &&
            StartPlaylist.mode(state.value.settings) == StartPlaylist.LAST
        ) {
            StartPlaylist.lastFor(state.value, id)?.takeIf { it.id != playlist?.id }?.let { open(it) }
        }
        // (11.3: from any page. A grown-up's film page isn't for the Kids profile either.)
        if (kids && screen != Screen.LIBRARY) screen = if (playlist != null) Screen.LIBRARY else Screen.PLAYLISTS
        if (shortcutWaiting != null) {
            lastChannelPending = false
            shortcutWaiting?.let { openShortcut(it) }
        }
        if (lastChannelPending) {
            lastChannelPending = false
            playlist?.let { startLastChannel(it) }
        }
    }

    // ---- the app icon's shortcuts (8.40, phones: long-press the icon) ----

    /** A shortcut that came before the playlist (or "Who's watching?") was ready. */
    private var shortcutWaiting: String? = null

    /** Counts the times the search box was asked for (the search shortcut): the box takes it. */
    var searchAsked by androidx.compose.runtime.mutableIntStateOf(0)

    /**
     * Search from any page (8.48): Home's search, which looks through every channel, film and
     * series, with its box ready to type in (a TV's menu opens its search box; a phone's box takes
     * the cursor). Whatever page was open is left as it was.
     */
    fun openSearch() {
        if (playlist == null || index.all.isEmpty() || choosingProfile) return
        navigate("HOME")
        cinemaSearchOpen = true
        searchAsked++
    }

    /** [app.falak.player.AppShortcuts]: "LIVE" (Live TV), "LAST" (the last channel), "SEARCH". */
    fun openShortcut(what: String) {
        repo.autoPlayChecked = true // the shortcut decides what opens, not "open the last channel"
        autoPlay = null // (11.3) (nor one already waiting: the app was still in memory)
        val p = playlist
        if (p == null || index.all.isEmpty() || choosingProfile) {
            shortcutWaiting = what
            return
        }
        shortcutWaiting = null
        when (what) {
            "LIVE" -> navigate(Section.LIVE.name)
            "SEARCH" -> {
                navigate("HOME")
                searchAsked++
            }
            "LAST" -> {
                val s = state.value
                val ch = s.lastLive[s.mine(p.id)]?.let { index.byId[it] }
                if (ch == null || ch.kind != Kind.LIVE || ch.group in currentExclusions()) {
                    navigate(Section.LIVE.name)
                } else {
                    navigate("HOME")
                    autoPlay = (index.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)) to ch
                }
            }
        }
    }

    /** Profiles on or off (Settings): off goes back to the main profile. */
    fun setProfilesOn(on: Boolean) {
        updateSettings { it.copy(profilesOn = on) }
        if (!on && !kidsActive) repo.setActiveProfile("")
    }

    /** Locks or unlocks groups of the open playlist behind the PIN. */
    fun setLockedGroups(groups: Collection<String>, locked: Boolean) {
        val p = playlist ?: return
        updateSettings { s ->
            val cur = LinkedHashSet(s.lockedGroups[p.id].orEmpty())
            if (locked) cur += groups else cur -= groups.toSet()
            s.copy(lockedGroups = s.lockedGroups + (p.id to cur.toList()))
        }
    }

    /** The guide's preview channel, and its programme search (null = closed). */
    var guidePreview by mutableStateOf<Channel?>(null)
    var guideSearch by mutableStateOf<String?>(null)

    /** Kids mode on also empties the TV home screen's "Play next" row of grown-up things. */
    fun setKidsMode(on: Boolean) {
        updateSettings { it.copy(kidsMode = on) }
        if (on) {
            app.falak.player.data.WatchNext.clear(getApplication())
        } else {
            // No kids profile any more: back to the normal app (no question unless there are profiles).
            if (kidsActive) repo.setActiveProfile("")
            kidsActive = false
            repo.kidsActive = false
            choosingProfile = false
        }
    }

    /**
     * A film or episode picked in the TV home screen's "Play next" row ([key] = "playlistId|itemId"):
     * open its playlist if needed and play it from where it was left.
     */
    fun resumeFromHome(key: String) {
        repo.autoPlayChecked = true
        val s = state.value
        // "playlistId@profile|item" for a profile other than the main one.
        val scope = key.substringBefore('|')
        val pid = scope.substringBefore('@')
        val profile = scope.substringAfter('@', "")
        if (profile != s.activeProfile || choosingProfile) {
            // Grown-up profiles need the PIN while kids mode is on: ask who's watching instead.
            if (s.settings.kidsMode && s.settings.pin.isNotEmpty()) {
                choosingProfile = true
                return
            }
            chooseProfile(profile)
        }
        val id = key.substringAfter('|', "")
        val p = s.playlists.firstOrNull { it.id == pid } ?: return
        val saved = s.progress[key]
        viewModelScope.launch {
            if (playlist?.id != pid) open(p)
            withTimeoutOrNull(30_000) {
                while (index.byId[id] == null && (loading || index.all.isEmpty())) delay(200)
            }
            val ch = index.byId[id]
                ?: saved?.takeIf { it.url.isNotBlank() }?.let { w ->
                    Channel(id = id, name = w.title, group = "", url = repo.watchUrl(p, id, w.url), logo = w.image, kind = w.kind)
                }
                ?: return@launch
            if (ch.group.isNotEmpty() && ch.group in currentExclusions()) return@launch
            screen = Screen.LIBRARY
            autoPlay = listOf(ch) to ch
        }
    }

    /** Allow or block groups of the open playlist for kids. */
    fun setKidsGroups(groups: Collection<String>, allowed: Boolean) {
        val p = playlist ?: return
        updateSettings { s ->
            val cur = LinkedHashSet(s.kidsGroups[p.id].orEmpty())
            if (allowed) cur += groups else cur -= groups.toSet()
            s.copy(kidsGroups = s.kidsGroups + (p.id to cur.toList()))
        }
    }

    /** Groups whose names look made for children: a starting point the first time kids mode is set up. */
    fun kidsSuggestions(): List<String> =
        Kind.entries.flatMap { k -> index.groupsOf(k).keys.filter { looksForKids(it) } }

    /** Live channels outside hidden groups: the only ones the guide is matched and kept for. */
    private fun guideTargets(): List<Channel> {
        val hidden = hiddenNow()
        return if (hidden.isEmpty()) index.live else index.live.filter { it.group !in hidden }
    }

    /** Hidden groups plus PIN-locked ones (while locked). */
    fun currentExclusions(): Set<String> {
        val p = playlist ?: return emptySet()
        val s = state.value.settings
        val out = s.hiddenGroups[p.id].orEmpty().toHashSet()
        out.addAll(kidsHidden(s))
        if (s.pin.isNotEmpty() && !unlocked) {
            val explicit = s.lockedGroups[p.id].orEmpty()
            for (kind in Kind.entries) {
                index.groupsOf(kind).keys.filterTo(out) { g -> g in explicit || (s.lockAdult && app.falak.player.data.ADULT_GROUP.containsMatchIn(g)) }
            }
        }
        return out
    }

    // ---- the user's own lists ----

    /** The list shown in Saved: [DEFAULT_LIST] or a list id. */
    var savedList by mutableStateOf(DEFAULT_LIST)
    /** Item whose "save to lists" sheet is open. */
    var listSheetFor by mutableStateOf<Channel?>(null)

    fun setInList(listId: String, ch: Channel, inList: Boolean) {
        val p = playlist ?: return
        repo.setInList(p.id, listId, ch.id, inList)
    }

    fun moveInList(listId: String, ch: Channel, delta: Int, toTop: Boolean = false) {
        val p = playlist ?: return
        repo.moveInList(p.id, listId, ch.id, delta, toTop)
    }

    fun createList(name: String, first: Channel?): String? {
        val p = playlist ?: return null
        return repo.createList(p.id, name, first?.id)
    }

    fun renameList(listId: String, name: String) {
        playlist?.let { repo.renameList(it.id, listId, name) }
    }

    fun deleteList(listId: String) {
        val p = playlist ?: return
        repo.deleteList(p.id, listId)
        if (savedList == listId) savedList = DEFAULT_LIST
    }

    fun moveList(listId: String, delta: Int) {
        playlist?.let { repo.moveList(it.id, listId, delta) }
    }

    /** Star: one tap saves to Favourites; with lists of your own it opens the list sheet. */
    fun onStar(ch: Channel) {
        val p = playlist ?: return
        if (state.value.favLists[state.value.mine(p.id)].isNullOrEmpty()) repo.toggleFavorite(p.id, ch.id) else listSheetFor = ch
    }

    // ---- fixing a channel's guide ----

    /** Channel whose guide is being fixed by hand. */
    var guideFixFor by mutableStateOf<Channel?>(null)

    // ---- recording and renaming a channel (its long-press) ----

    /** Live channel being recorded from its long-press. */
    var recordFor by mutableStateOf<Channel?>(null)

    /** Channel being renamed or given another logo. */
    var editFor by mutableStateOf<Channel?>(null)

    /** The channel as the provider names it (before Tidy channel list and any name chosen by hand). */
    fun providerChannel(ch: Channel): Channel = index.raw.firstOrNull { it.id == ch.id } ?: ch

    /** A name and logo chosen by hand for [ch] ([name] or [logo] blank: the provider's). Null puts both back. */
    fun editChannel(ch: Channel, name: String?, logo: String?) {
        val p = playlist ?: return
        val edit = app.falak.player.data.ChannelEdit(name?.trim().orEmpty(), logo?.trim().orEmpty())
        repo.update { s ->
            val mine = s.channelEdits[p.id].orEmpty()
            val next = if (edit.isEmpty()) mine - ch.id else mine + (ch.id to edit)
            s.copy(channelEdits = if (next.isEmpty()) s.channelEdits - p.id else s.channelEdits + (p.id to next))
        }
    }

    fun channelEdit(ch: Channel): app.falak.player.data.ChannelEdit? = playlist?.let { state.value.channelEdits[it.id]?.get(ch.id) }

    fun guideChoices(): List<app.falak.player.data.GuideChannel> = repo.guideChannels

    /** guideId: a guide channel id, "" for no guide, null to go back to automatic. */
    fun setGuideFor(ch: Channel, guideId: String?) {
        val p = playlist ?: return
        repo.setGuideOverride(p.id, ch.epgKey, guideId)
        loadGuide(force = true, delayMs = 1_500)
    }

    fun guideOverrideFor(ch: Channel): String? = playlist?.let { state.value.settings.guideOverrides[it.id]?.get(ch.epgKey) }

    /** Free guide sources that fit the countries in this playlist, best first (worked out off the main thread). */
    var guideSuggestions by mutableStateOf<List<GuideSuggestion>>(emptyList())
        private set
    private var suggestionKey: Any? = null

    fun refreshGuideSuggestions() {
        val p = playlist ?: return
        // Suggest guides for the channels you keep, not for groups you hid.
        val key = Triple(index, p.extraEpg, hiddenNow())
        if (key == suggestionKey) return
        suggestionKey = key
        val live = guideTargets()
        val extra = p.extraEpg
        viewModelScope.launch {
            guideSuggestions = try {
                withContext(Dispatchers.Default) { suggestGuides(live, extra) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    // ---- coming back from the player ----

    /** The item to scroll to and focus after returning from the player. */
    var focusId by mutableStateOf<String?>(null)

    /** TV: the card to put the remote back on (Home, Films, Series), see [ReturnFocus]. */
    var returnFocus by mutableStateOf<ReturnFocus?>(null)

    /** The card last picked on Home, Films or Series (its row and id). */
    var lastCard: ReturnFocus? = null

    /** A film's details or a series' episodes were opened from this card. */
    private var openedFrom: String? = null

    /** Home's, Films' and Series' rows keep their sideways place while the page is away. */
    private val rowStates = HashMap<String, LazyListState>()
    fun rowState(section: Section, key: String): LazyListState = rowStates.getOrPut(section.name + "|" + key) { LazyListState() }

    /** Back on the lists from [id]: the remote goes back to it, in the row it was picked from. */
    private fun cameBack(id: String) {
        // (10.9) A match's or a film on now's card isn't known by its channel's id.
        val card = lastCard?.takeIf { it.id == id || matchOpened == it.id to id }
        returnFocus = ReturnFocus(card?.row, card?.id ?: id)
    }

    /** TV: the small picture is closed: the remote goes to its channel again. */
    fun onMiniClosed(id: String) {
        focusId = id
        cameBack(id)
    }

    /** The lists' page [key] is on screen: come back to, the remote goes where it was on it (TV). */
    fun onLibraryShown(key: String) {
        val from = openedFrom
        openedFrom = null
        val back = comingBack
        comingBack = false
        if (!back) return
        val card = cardAt(key)
        when {
            card != null -> {
                returnFocus = card
                focusId = card.id
            }
            from != null -> cameBack(from)
        }
    }

    fun onReturnFromPlayer() {
        val id = repo.lastPlayedId ?: return
        repo.lastPlayedId = null
        // (10.9) A film's or series' page is still open: the lists behind it stay where they were.
        if (screen != Screen.LIBRARY) return
        focusId = id
        cameBack(id)
        // (10.9) The picture above a phone's list shows the channel watched last, not the one tapped first.
        lastListed?.key?.let { if (index.byId[id]?.kind == Kind.LIVE) peekAt[it] = id }
        // If the user zapped into another group inside the player, follow them there.
        val ch = index.byId[id] ?: return
        // (Not from "All", Favorites, Replay or a collection (10.9): the list it was opened from stays.)
        val open = group ?: return
        if (section.kind != ch.kind || ch.kind == Kind.SERIES || isOwnGroup(open) || open == ch.group) return
        if (index.groupsOf(ch.kind)[open]?.any { it.id == id } != true && stillThere(section, ch.group)) openGroup(section, ch.group)
    }

    /** Returns true and unlocks for this session if [pin] is right. */
    fun tryUnlock(pin: String): Boolean {
        val ok = pin.isNotEmpty() && pin == state.value.settings.pin
        if (ok) unlocked = true
        return ok
    }

    private fun hostOf(url: String): String = try {
        java.net.URI(url.trim()).host ?: ""
    } catch (e: Exception) {
        ""
    }

    /** "Playlist 1", "Playlist 2"…: playlists are never named after their server's address. */
    private fun nextPlaylistName(): String {
        val taken = state.value.playlists.map { it.name }.toSet()
        var n = 1
        while ("Playlist $n" in taken) n++
        return "Playlist $n"
    }

    /** A new combined playlist made of [sourceIds] (in that order). Returns an error message, or null. */
    fun addCombined(name: String, sourceIds: List<String>): String? {
        val ids = sourceIds.distinct().filter { id -> state.value.playlists.any { it.id == id && !it.isCombined } }
        if (ids.size < 2) return "Choose at least two playlists"
        val p = Playlist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "All my playlists" },
            // A file playlist with no file: versions before 8.4 leave it alone (see Playlist.sources).
            type = SourceType.M3U_FILE,
            url = "",
            sources = ids,
        )
        repo.addPlaylist(p)
        open(p)
        return null
    }

    /** A combined playlist's name and playlists changed. */
    fun editCombined(p: Playlist, name: String, sourceIds: List<String>): String? {
        val ids = sourceIds.distinct().filter { id -> state.value.playlists.any { it.id == id && !it.isCombined } }
        if (ids.size < 2) return "Choose at least two playlists"
        val changed = p.copy(name = name.trim().ifBlank { p.name }, sources = ids)
        if (changed == p) return null
        if (playlist?.id == p.id) playlist = changed
        repo.updatePlaylist(changed)
        if (playlist?.id == p.id) {
            if (changed.sources != p.sources) {
                // Other playlists in it: the list is put together again.
                repo.openLibrary = null
                playlist = null
                open(changed)
            }
        }
        return null
    }

    /** Older versions named unnamed playlists after the server: rename those once. */
    private fun renameAddressNamedPlaylists() {
        val s = state.value
        if (s.playlists.none { it.name == hostOf(it.url) || app.falak.player.data.looksLikeAddress(it.name) }) return
        repo.update { st ->
            val taken = HashSet<String>()
            var n = 1
            st.copy(
                playlists = st.playlists.map { p ->
                    if (p.name == hostOf(p.url) || app.falak.player.data.looksLikeAddress(p.name)) {
                        while ("Playlist $n" in taken || st.playlists.any { it.name == "Playlist $n" }) n++
                        taken += "Playlist $n"
                        p.copy(name = "Playlist $n")
                    } else {
                        p
                    }
                },
            )
        }
    }

    /** Going on to the library, a series or a film ends a detour from the player. */
    private fun forgetDetourOnLeave() {
        viewModelScope.launch {
            androidx.compose.runtime.snapshotFlow { screen }.collect { s ->
                if (s == Screen.LIBRARY || s == Screen.PLAYLISTS || s == Screen.SERIES || s == Screen.DETAILS) backToPlayer = null
                // Kids mode: the PIN opens the locked pages for one visit only.
                // (11.3: any other page ends it, More and an actor's too; MainActivity ends it as the app is left.)
                if (s !in KIDS_LOCKED) kidsUnlocked = false
            }
        }
    }

    private var retidyJob: Job? = null

    /**
     * Tidy channel list as chosen: (clean names, merge duplicates). A combined playlist always
     * merges the same channel listed twice in a group (the other stays ready as a fall-back).
     */
    private fun tidyWanted(): Pair<Boolean, Boolean> {
        val s = state.value.settings
        return s.cleanNames to (s.mergeDuplicates || playlist?.isCombined == true)
    }

    /** Names and logos chosen by hand for the open playlist's channels. */
    private fun editsNow(): Map<String, app.falak.player.data.ChannelEdit> =
        playlist?.let { state.value.channelEdits[it.id] }.orEmpty()

    /** The order chosen for the open playlist (Arrange). */
    private fun arrangementNow(): app.falak.player.data.Arrangement =
        playlist?.let { state.value.arranged[it.id] } ?: app.falak.player.data.Arrangement.NONE

    /**
     * Tidy channel list switched on or off, or the order changed (Arrange): the lists are rebuilt
     * from the playlist as it came.
     */
    private fun retidyIfChanged() {
        val want = tidyWanted()
        val old = index
        if (old.raw.isEmpty()) return
        val edits = editsNow()
        // Only the order changed (here, or on a linked device): applied at once, nothing rebuilt.
        if (old.tidy == want && old.edits == edits) {
            applyArrangement()
            return
        }
        if (retidyJob?.isActive == true) return
        val p = playlist ?: return
        val order = arrangementNow()
        retidyJob = viewModelScope.launch {
            val built = withContext(Dispatchers.Default) { LibraryIndex.build(old.raw, want.first, want.second, order, edits) }
            if (playlist?.id != p.id) return@launch
            if (index !== old) {
                // The lists changed meanwhile (a new order, say): build again from them.
                retidyJob = null
                retidyIfChanged()
                return@launch
            }
            index = built
            if (repo.currentIndex === old) repo.currentIndex = built
            repo.openLibrary?.takeIf { it.playlistId == p.id }?.let { kept ->
                repo.openLibrary = app.falak.player.data.Repository.OpenLibrary(kept.playlistId, built, kept.epgUrl, kept.serverTz, kept.savedAt)
            }
            // Switched again while building: once more with the latest choice.
            retidyJob = null
            retidyIfChanged()
        }
    }

    /**
     * Playlists can change from another device or a browser (Your devices): follow a change of the open playlist
     * (its name; since 11.3 its address, login and guide too), and close it if it was removed.
     */
    private fun followOutsideChanges() {
        viewModelScope.launch {
            state.collect { s ->
                val order = playlist?.let { s.arranged[it.id] } ?: app.falak.player.data.Arrangement.NONE
                val tidy = s.settings.cleanNames to (s.settings.mergeDuplicates || playlist?.isCombined == true)
                val edits = playlist?.let { s.channelEdits[it.id] }.orEmpty()
                if (tidy != index.tidy || order != index.arrangement || edits != index.edits) retidyIfChanged()
            }
        }
        // Hiding or showing live groups (here or from the phone page) changes which channels get
        // a guide: reload it, from the saved copy when that already covers them.
        viewModelScope.launch {
            var last: Pair<String, Set<String>>? = null
            state.collect { s ->
                val p = playlist ?: return@collect
                val hidden = s.settings.hiddenGroups[p.id].orEmpty().toSet()
                val before = last
                last = p.id to hidden
                if (before == null || before.first != p.id || before.second == hidden || channels.isEmpty()) return@collect
                val changed = (before.second - hidden) + (hidden - before.second)
                val liveGroups = index.groupsOf(Kind.LIVE)
                if (changed.any { it in liveGroups }) loadGuide(force = false, delayMs = 2_500)
            }
        }
        viewModelScope.launch {
            state.collect { s ->
                val p = playlist ?: return@collect
                val now = s.playlists.firstOrNull { it.id == p.id }
                if (now == null) {
                    closeRemoved()
                    dropDetails(p.id)
                } else if (now != p) {
                    followChange(p, now)
                }
            }
        }
    }

    /**
     * (11.3) The open playlist was changed on a linked device, or by a backup: from [was] to [now]. A new address or
     * login downloads it again, as an edit here does; before, only its name was followed, so this device went on with
     * the old login and could send it back to the others.
     */
    private fun followChange(was: Playlist, now: Playlist) {
        playlist = now
        val change = PlaylistChange.of(was, now)
        if (change.source) {
            repo.forgetCopy(now.id, guide = change.login)
            if (change.login) app.falak.player.OfflineCenter.loginChanged(now.id)
            open(now, refresh = true)
        } else if (change.guide) {
            loadGuide(force = true, delayMs = 1_500)
        } else if (was.epgShiftMinutes != now.epgShiftMinutes) {
            viewModelScope.launch(Dispatchers.Default) { runCatching { repo.publishGuide(now.epgShiftMinutes) } }
        }
    }

    /** Series recordings plan the episodes in the guide each time it loads (and as the library changes). */
    private fun planSeriesRecordings() {
        viewModelScope.launch {
            var last: Pair<Any?, Any?>? = null
            epg.collect { guide ->
                val p = playlist ?: return@collect
                val key = guide to index
                if (last?.first === key.first && last?.second === key.second) return@collect
                last = key
                if (guide.isEmpty()) return@collect
                val byId = index.byId
                runCatching { app.falak.player.record.RecordCenter.planRules(p, { k -> guide[k] }, byId) }
            }
        }
    }

    // Runs last, after every property above exists (opening a playlist touches many of them).
    init {
        planSeriesRecordings()
        followOutsideChanges()
        watchAlerts()
        forgetDetourOnLeave()
        renameAddressNamedPlaylists()
        // The looks that are gone (Spotlight 8.60, Aura 9.7; the owner: "from its roots"): a device still on one
        // gets the look new installs get there, Classic on a TV, Cinema on a phone.
        if (state.value.settings.appLook !in setOf("cinema", "classic", "grid", "glass")) {
            val look = if (detectTv(getApplication())) "classic" else "cinema"
            updateSettings { it.copy(appLook = look) }
        }
        // (9.9) Grid is a TV look: a phone that picked it in 9.8 (where it showed Classic's pages) gets Classic.
        if (state.value.settings.appLook == "grid" && !detectTv(getApplication())) {
            updateSettings { it.copy(appLook = "classic") }
        }
        // (9.3, the owner OK'd it) A new install on a TV starts in Classic, the smoothest look on TV boxes (his
        // Formuler's checks); phones keep Cinema. Only before the welcome page is passed (`seenVersion` ""), so
        // nobody who uses the app already is moved.
        if (android.os.Build.FINGERPRINT != "robolectric" && state.value.settings.seenVersion.isEmpty() &&
            state.value.settings.appLook == "cinema" && detectTv(getApplication())
        ) {
            updateSettings { it.copy(appLook = "classic") }
        }
        // Read and cleared: nothing is shown; the report (personal details taken out) goes to
        // the developer's counter (see CrashReports), with anything that couldn't go before.
        val crash = repo.takeCrashReport()
        crashedLastTime = crash != null
        CrashReports.submit(getApplication<Application>(), repo, crash)
        val s = state.value
        // Kids mode or extra profiles: ask who's watching each time the app opens.
        choosingProfile = profilesWanted(s)
        repo.kidsActive = false
        if (!choosingProfile) repo.setActiveProfile("")
        // After a crash, don't reopen the same playlist automatically (avoids a crash loop).
        if (!crashedLastTime) {
            when (val start = StartPlaylist.choose(s, if (choosingProfile) s.activeProfile else "")) {
                is StartPlaylist.Open -> open(start.playlist, atStart = true)
                StartPlaylist.Ask -> choosingPlaylist = true
                else -> Unit
            }
        }
    }
}


/** What a change of a playlist asks for: its lists again (another login's, or the same one's), its guide again. */
internal class PlaylistChange(val login: Boolean, val source: Boolean, val guide: Boolean) {
    companion object {
        fun of(was: Playlist, now: Playlist): PlaylistChange {
            val login = now.type != was.type || now.url != was.url || now.username != was.username ||
                now.password != was.password || now.mac != was.mac || now.sources != was.sources
            return PlaylistChange(
                login = login,
                source = login || now.userAgent != was.userAgent,
                guide = now.epgUrl != was.epgUrl || now.extraEpg != was.extraEpg || now.epgSourceShift != was.epgSourceShift,
            )
        }
    }
}

/** This reminder is for that programme of that playlist (the same provider added twice gives the same channel ids). */
internal fun Reminder.isFor(playlist: String?, channel: String, at: Long): Boolean =
    channelId == channel && start == at && playlistId == playlist

/**
 * Groups What's new never tells of, whoever is watching and whether or not the PIN was given: hidden ones, and those
 * behind the PIN.
 */
internal fun keptFromNews(s: Settings, playlistId: String, group: String): Boolean =
    group in s.hiddenGroups[playlistId].orEmpty() || behindPin(s, playlistId, group)

/** [group] is one the PIN locks, whether or not it was given meanwhile. */
internal fun behindPin(s: Settings, playlistId: String, group: String): Boolean = s.pin.isNotEmpty() &&
    (group in s.lockedGroups[playlistId].orEmpty() || (s.lockAdult && app.falak.player.data.ADULT_GROUP.containsMatchIn(group)))

private val KIDS_WORDS = listOf(
    "kid", "child", "cartoon", "toon", "anime", "animation", "animated", "family", "disney", "pixar",
    "nick", "junior", "jr", "baby", "babies", "enfant", "infantil", "niños", "kinder", "cocuk", "çocuk",
    "spacetoon", "boomerang", "cbeebies", "pbs kids", "majid", "baraem", "jeem",
    "أطفال", "اطفال", "كرتون", "كارتون", "رسوم", "عائل",
)

/** True for a group name that reads like it's for children ("Kids", "Cartoons", "أطفال"…). */
internal fun looksForKids(name: String): Boolean {
    val n = name.lowercase()
    if ("adult" in n || "xxx" in n || "+18" in n || "18+" in n) return false
    return KIDS_WORDS.any { w ->
        if (w.length <= 2) Regex("(^|[^\\p{L}])${Regex.escape(w)}([^\\p{L}]|$)").containsMatchIn(n) else w in n
    }
}
