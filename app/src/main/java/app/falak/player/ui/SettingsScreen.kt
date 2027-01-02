@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.falak.player.ui

import app.falak.player.data.subtitleMode
import app.falak.player.data.PlayerButtons
import app.falak.player.data.PlayerInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.falak.player.data.Addons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import app.falak.player.update.Updater
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.falak.player.BuildConfig
import app.falak.player.repo
import kotlinx.coroutines.launch
import app.falak.player.data.AppState
import app.falak.player.data.guideSourceName
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.key
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import app.falak.player.R
import kotlinx.coroutines.delay
import app.falak.player.player.FrameRateMatch
import app.falak.player.player.SubtitleStyle
import app.falak.player.player.CaptionLayout
import app.falak.player.player.CaptionText
import androidx.compose.foundation.layout.aspectRatio
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Public privacy policy (also linked from the Google Play listing). */
const val PRIVACY_URL = "https://github.com/to0olate2-wq/Project/blob/main/PRIVACY.md"

/** TV, Settings: whether the remote has been placed yet, and whether it should go into the page next. */
private class SettingsNav {
    var started = false
    var wantPanel = false
}

/** The rows of the list of pages (TV: coming back to one of these puts the remote on the list). */
private val HUB_KEYS: Set<String> = SettingsPage.entries.filter { it.parent == null }.map { it.name }.toSet()

/** The pages of Settings, each opened from the list on its first page. */
enum class SettingsPage(val title: String) {
    // (12.0, the owner: "make Settings simpler, it feels like a maze") Five pages on the first one; the others are opened
    // from them, and what few people need is under "More settings" at the end of a page.
    PLAYLISTS("Playlists & channels"),
    APPEARANCE("Look & start"),
    PLAYBACK("Watching"),
    DEVICES("Family & devices"),
    ABOUT("Fix a problem & help"),
    SOUND("Sound & subtitles"),
    RECORDINGS("Recordings & reminders"),
    FAMILY("Profiles & parental control"),
    MY_PLAYLISTS("Your playlists"),
    ADDONS("Add-ons"),
    SUBTITLE_STYLE("Subtitle style"),
    REMINDERS("Reminders & alerts"),
    // 8.98 (the owner): the connection's settings, which few people need.
    CONNECTION("Connection"),
    // 10.7 (the owner): which buttons the player has.
    PLAYER_BUTTONS("Player buttons"),
    ;

    /** A page opened from another page (Back goes there), not from the list. */
    val parent: SettingsPage?
        get() = when (this) {
            SOUND, RECORDINGS, PLAYER_BUTTONS -> PLAYBACK
            FAMILY -> DEVICES
            MY_PLAYLISTS, ADDONS -> PLAYLISTS
            SUBTITLE_STYLE -> SOUND
            REMINDERS -> RECORDINGS
            CONNECTION -> ABOUT
            else -> null
        }

    /** The first-page entry it is under. */
    val door: SettingsPage get() = parent?.door ?: this
}

@Composable
fun SettingsScreen(vm: LibraryViewModel, state: AppState) {
    val s = state.settings
    val p = vm.playlist
    val pinSet = s.pin.isNotEmpty()
    var editPin by remember { mutableStateOf(false) }
    // Kids mode asked for before a PIN existed: switch it on once the PIN is saved.
    var kidsAfterPin by remember { mutableStateOf(false) }
    var guideSources by remember { mutableStateOf(false) }
    var guideShift by remember { mutableStateOf(false) }
    var editSubs by remember { mutableStateOf(false) }
    var removeSpeech by remember { mutableStateOf(false) }
    var serviceReport by remember { mutableStateOf(false) }
    var connectionCheck by remember { mutableStateOf(false) }
    // Add-ons (GitHub version), with the playlists: adding one (the rest is on Stremio's own Add-ons page).
    var addingAddon by remember { mutableStateOf(false) }
    var addAlertWord by remember { mutableStateOf(false) }
    var homeRowsOpen by remember { mutableStateOf(false) }
    var remoteButtonsOpen by remember { mutableStateOf(false) }
    // Coming back from Android's settings (overlay, alarms): what they allow is read again.
    var resumed by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose { }
    }
    val alarmsOff = remember(resumed) { !app.falak.player.record.RecordCenter.canWakeOnTime() }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Changing parental settings needs the PIN once per session.
    val guarded: (() -> Unit) -> Unit = { action ->
        if (pinSet && !vm.unlocked) {
            pendingAction = action
        } else {
            action()
        }
    }
    // (10.5, the owner: "settings need to be easier on the TV") a TV no longer shows the list of pages and a page side
    // by side: it opens on the pages as tiles, OK opens one across the screen, Back returns to the tiles. The code for
    // the two panes stays behind `twoPane` (off).
    val tvLayout = isTv()
    // (11.3) Grid has no Home page, and only a phone has a tab bar (a tablet has the menu at its side): what sets those
    // isn't offered there.
    val gridHere = tvLayout && isGrid()
    val phoneHere = isPhone()
    val isTablet = isTablet()
    // (12.0) A tablet on its side has the room for both: the five pages at the left, the open one beside them.
    val twoPane = isTablet && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    // (TV: a page is always open on the right; the first until another is picked.)
    val page = vm.settingsPage ?: if (twoPane) {
        vm.settingsFocus?.let { k -> SettingsPage.entries.firstOrNull { it.name == k && it.parent == null } } ?: SettingsPage.PLAYLISTS
    } else {
        null
    }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // Checked each time a page opens and (11.3) on coming back to it: it may have been changed in Android's settings.
    val notificationsOff = remember(page, resumed) {
        !androidx.core.app.NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }
    // TV: where the remote is (the list or the page), and asking for it to go into the page.
    var panelFocused by remember { mutableStateOf(false) }
    var panelTick by remember { mutableIntStateOf(0) }
    val nav = remember { SettingsNav() }
    val hubFocus = remember { LinkedHashMap<String, FocusRequester>() }
    // Back: from a page to the list of pages; from the list, out of Settings.
    // (TV: from the page to its place in the list; from the list, out of Settings.)
    // (10.7) Phones: what is typed in the search of the settings; Back clears it first.
    var query by rememberSaveable { mutableStateOf(settingsQueryForTest.orEmpty()) }
    // (10.9) The page a result opened, what was searched for and the page it was searched on: Back shows the results.
    var foundPage by rememberSaveable { mutableStateOf<String?>(null) }
    var searchedFor by rememberSaveable { mutableStateOf("") }
    var searchedOn by rememberSaveable { mutableStateOf<String?>(null) }
    // (12.0) The line of "What's wrong?" that opened a setting: Back returns to it.
    var fixRow by rememberSaveable { mutableStateOf<String?>(null) }
    // (12.0) The page whose "More settings" are shown.
    var moreFor by rememberSaveable { mutableStateOf("") }
    // (10.9) Each page's scroll, while Settings is open: back from a page (or from Recordings, Profiles…) the row
    // pressed is where it was.
    val uid = LocalPlaceUid.current
    val listName = { p: SettingsPage? -> "settings|$uid|${p?.name}|" }
    val back: () -> Unit = {
        when {
            // (10.9) Opened by the search: its results again; from Recordings' own button: Recordings again.
            page != null && foundPage == page.name -> {
                vm.settingsPage = SettingsPage.entries.firstOrNull { it.name == searchedOn }
                query = searchedFor
                foundPage = null
                vm.settingsFocus = fixRow
            }
            page != null && page == vm.settingsEntry && vm.hasBehind -> vm.back()
            page != null && (!twoPane || page.parent != null) -> {
                vm.settingsFocus = page.name
                vm.settingsPage = page.parent
            }
            else -> vm.closePage()
        }
    }
    val openPage: (SettingsPage) -> Unit = {
        vm.settingsFocus = it.name
        vm.settingsPage = it
        vm.settingsEntry = null
        foundPage = null
        vm.listToTop(listName(it))
        if (twoPane) {
            nav.wantPanel = true
            panelTick++
        }
    }
    // (12.0) "What's wrong?": the setting that fixes it, lit on its page; Back returns to the question.
    val fix: (String, SettingsPage, String) -> Unit = { row, target, setting ->
        searchedFor = ""
        searchedOn = page?.name
        foundPage = target.name
        fixRow = row
        vm.settingsEntry = null
        vm.listToTop(listName(target))
        vm.openSettingsAt(SettingsTarget(target, FOUND + setting, setting))
    }
    // A setting a hint, the search or "What's wrong?" leads to may be under "More settings": they open.
    val moreOpen = moreFor == page?.name || vm.settingsFlash.let { it != null && it != "first" && it != page?.name } || choicePanelForTest != null
    // A page of its own (Profiles, Phone remote…): Back from there comes back to this row.
    val go: (String, () -> Unit) -> Unit = { key, action -> vm.settingsFocus = key; action() }
    val index = vm.index
    LaunchedEffect(index, p?.extraEpg) { vm.refreshGuideSuggestions() }
    val lockedHere = if (p != null) s.lockedGroups[p.id].orEmpty() else emptyList()

    BackHandler { if (query.isNotEmpty()) query = "" else back() }

    // The remote's focus: the row last opened when coming back to a page, otherwise its first row.
    val focus = remember(page) { LinkedHashMap<String, FocusRequester>() }
    // (8.99) The page's list, so a setting a hint opened can be found further down it.
    val pageList = vm.listState(listName(page) + if (query.isBlank()) "" else "?")
    // (8.99) The setting a hint opened: lit for a moment once it's on screen (glow 0..1).
    val flashKey = vm.settingsFlash
    val glow = remember { Animatable(0f) }
    val flashView = remember { BringIntoViewRequester() }
    val glowColor = Signal
    fun lit(key: String): Modifier = if (key != flashKey) {
        Modifier
    } else {
        Modifier.bringIntoViewRequester(flashView).settingGlow(glowColor) { glow.value }
    }
    fun focusAt(key: String): Modifier = lit(key).focusRequester(focus.getOrPut(key) { FocusRequester() })
    // (10.7) A setting found by the search: its row is known by its name (FOUND + the name is its key).
    val finder: (String) -> Modifier = remember(flashKey, focus, glowColor) {
        { title -> if (flashKey == FOUND + title) focusAt(FOUND + title) else Modifier }
    }
    // TV: the remote resting on a page in the list shows that page on the right (a moment later,
    // so running down the list doesn't redraw every page on the way).
    var hovered by remember { mutableStateOf<String?>(null) }
    fun hubAt(key: String): Modifier = if (!twoPane) {
        focusAt(key)
    } else {
        lit(key)
            .focusRequester(hubFocus.getOrPut(key) { FocusRequester() })
            .onFocusChanged { if (it.isFocused) hovered = key }
    }
    LaunchedEffect(hovered) {
        val target = SettingsPage.entries.firstOrNull { it.name == hovered && it.parent == null } ?: return@LaunchedEffect
        delay(160)
        // (8.99) The list taking the remote while a hint's setting is being found doesn't open another page.
        if (vm.settingsFlash != null) return@LaunchedEffect
        if (vm.settingsPage != target && vm.settingsPage?.parent != target) {
            vm.settingsFocus = null
            vm.settingsPage = target
        }
    }
    LaunchedEffect(page, panelTick, vm.settingsFlashTick) {
        val want = vm.settingsFocus
        // (8.99) Opened by a "Settings → …" hint: find that setting, put the remote on it, light it once.
        val flash = vm.settingsFlash
        if (flash != null) {
            if (flash != "first" && flash != page?.name) moreFor = page?.name.orEmpty()
            nav.started = true
            nav.wantPanel = false
            try {
                val reached = findSetting(flash, flash in HUB_KEYS, twoPane, focus, hubFocus, pageList, tvLayout)
                if (reached) {
                    vm.settingsLinkReached = flash
                    // Lit while it comes into view, not after: scrolling can take a moment.
                    launch { runCatching { flashView.bringIntoView() } }
                    // Each frame by the clock, not as an animation: with Android's animations turned off
                    // an animation ends at once, and the setting would never be lit.
                    val start = android.os.SystemClock.uptimeMillis()
                    while (true) {
                        androidx.compose.runtime.withFrameNanos { }
                        val ms = android.os.SystemClock.uptimeMillis() - start
                        if (ms >= GLOW_MS) break
                        glow.snapTo(glowAt(ms))
                    }
                    glow.snapTo(0f)
                }
            } finally {
                // Also when the remote moves on before the light ends: the next page opens as usual.
                if (vm.settingsFlash == flash) vm.settingsFlash = null
            }
            return@LaunchedEffect
        }
        if (twoPane) {
            // Coming in: the list, at the page last opened, unless coming back to a row of a page
            // (from a page of its own, e.g. Hidden groups). Later: only when asked to go in.
            val first = !nav.started
            val toPanel = if (first) want != null && want !in HUB_KEYS else nav.wantPanel
            nav.started = true
            nav.wantPanel = false
            if (!first && !toPanel) return@LaunchedEffect
            repeat(10) {
                delay(50)
                val order = if (toPanel) {
                    listOfNotNull(want?.let { focus[it] }) + focus.values
                } else {
                    listOfNotNull((want ?: page?.let { (it.parent ?: it).name })?.let { hubFocus[it] }) + hubFocus.values
                }
                if (order.any { runCatching { it.requestFocus() }.isSuccess }) return@LaunchedEffect
            }
            return@LaunchedEffect
        }
        repeat(10) {
            delay(50)
            val order = listOfNotNull(want?.let { focus[it] }) + focus.values
            if (order.any { runCatching { it.requestFocus() }.isSuccess }) return@LaunchedEffect
        }
    }

    // The list of pages: each with what's set now. (10.5) Made once as entries: a phone shows them as rows, a TV as
    // tiles (the owner picked tiles for the TV's first page of Settings, each page then fills the screen).
    val recs = app.falak.player.record.RecordCenter.book.collectAsStateWithLifecycle().value.recordings
    val engine = app.falak.player.player.Engine.of(s.player)?.short ?: "Automatic player"
    val picture = listOf("Fit", "Fill", "Zoom").getOrElse(s.aspect) { "Fit" }
    val soundWords = when (s.subtitleMode) {
        "always" -> "Subtitles always"
        "off" -> "Subtitles when you choose them"
        else -> "Subtitles when needed"
    } + " · Night sound " + when (s.nightSound) {
        "on" -> "always"
        "off" -> "off"
        else -> "automatic"
    }
    val saved = recs.count { it.state == app.falak.player.record.RecState.DONE }
    val planned = recs.count { it.state == app.falak.player.record.RecState.SCHEDULED || it.state == app.falak.player.record.RecState.RECORDING }
    val recordWords = listOfNotNull(
        if (s.liveBuffer == "on") "Pause & rewind on" else "Pause & rewind off",
        when (saved) {
            0 -> "No recordings"
            1 -> "1 recording"
            else -> "$saved recordings"
        },
        if (planned > 0) "$planned planned" else null,
        state.reminders.count { it.start > System.currentTimeMillis() }.let { n -> if (n > 0) "$n reminder" + (if (n > 1) "s" else "") else null },
    ).joinToString(" · ")
    val familyWords = listOf(
        if (s.profilesOn) "Profiles on" else "Profiles off",
        if (pinSet) "PIN on" else "No PIN",
        if (s.kidsMode) "Kids mode on" else "Kids mode off",
    ).joinToString(" · ")
    val hubEntries = listOf(
        HubEntry(
            SettingsPage.PLAYLISTS, "Playlists & channels",
            when (state.playlists.size) {
                0 -> "Add a playlist"
                1 -> state.playlists[0].name
                else -> "${state.playlists.size} playlists"
            } + " · Groups · TV guide" + if (Addons.enabled && !vm.kidsActive) " · Add-ons" else "",
        ) { HubIcon(painterResource(R.drawable.ic_nav_playlists)) },
        HubEntry(
            SettingsPage.APPEARANCE, "Look & start",
            when (if (tvLayout && s.appLook == "glass") "dark" else s.themeMode) {
                "light" -> "Light"
                "dark" -> "Dark"
                else -> "Automatic"
            } + " theme · ${when (s.appLook) { "classic" -> "Classic"; "grid" -> "Grid"; "glass" -> "Glass"; else -> "Cinema" }} look" +
                if (gridHere) "" else " · Opens on ${if (s.startOn == "live") "Live TV" else "Home"}",
        ) { ThemeGlyph(Paper) },
        HubEntry(
            SettingsPage.PLAYBACK, "Watching",
            "Sound, subtitles, recording · $engine · Picture: $picture",
        ) { HubIcon(painterResource(R.drawable.ic_pl_player)) },
        HubEntry(
            SettingsPage.DEVICES, "Family & devices",
            "$familyWords · " + (if (state.sync.key.isNotEmpty() && s.syncOn) "Sync on" else "Sync off"),
        ) { PhoneGlyph(Paper) },
        HubEntry(
            SettingsPage.ABOUT, "Fix a problem & help",
            "A channel stops · No sound · Guide wrong · The Player ${BuildConfig.VERSION_NAME}",
        ) { HubIcon(rememberVectorPainter(Icons.Outlined.Info)) },
    )
    val hubItems: LazyListScope.() -> Unit = {
        item { Spacer(Modifier.height(6.dp)) }
        hubEntries.forEach { e ->
            if (e.gapBefore) item { HubGap() }
            item(key = e.page.name) {
                HubRow(e.icon, e.title, e.summary, hubAt(e.page.name), selected = twoPane && page?.door == e.page) { query = ""; openPage(e.page) }
            }
        }
    }

    // One page of Settings.
    val pageItems: LazyListScope.(SettingsPage) -> Unit = { shown ->
        when (shown) {
        SettingsPage.APPEARANCE -> {
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            // Today's sunrise and sunset where this device is (from its time zone).
            val sun = remember(context) {
                val place = app.falak.player.data.SunTimes.place(context)
                place to app.falak.player.data.SunTimes.day(place)
            }
            val themeWords = when (s.themeMode) {
                "light" -> "Always light."
                "dark" -> "Always dark."
                else -> {
                    val (place, day) = sun
                    val rise = day.sunrise
                    val set = day.sunset
                    val where = if (place.guessed) "for your time zone (${place.city})" else "in ${place.city}"
                    if (rise != null && set != null) {
                        "Light from sunrise (${minuteLabel(context, rise)}) and dark from sunset (${minuteLabel(context, set)}) $where. " +
                            "Follows the sun every day."
                    } else {
                        "Light by day and dark at night $where. Follows the sun every day."
                    }
                }
            }
            val themeName = when (s.themeMode) { "light" -> "Light"; "dark" -> "Dark"; else -> "Automatic" }
            // (12.6) Glass on a TV is always dark: the choice did nothing there, and said nothing about it.
            if (tvLayout && s.appLook == "glass") {
                PictureChoice("Theme", "Dark", "Glass is always dark on a TV: its lists lie over the picture. Your choice for the other looks is kept.") {
                    Row(Modifier.fillMaxWidth().widthIn(max = 440.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ThemeOption("Dark", true, listOf(DarkPalette.withAccent(Accents.of(s.accent))), Modifier.weight(1f).then(focusAt("first"))) {}
                        Spacer(Modifier.weight(2f))
                    }
                }
                return@item
            }
            PictureChoice("Theme", themeName, themeWords, if (tvLayout) Modifier else focusAt("first")) {
                // (The previews' dot in the colour picked below.)
                val accentNow = Accents.of(s.accent)
                Row(Modifier.fillMaxWidth().widthIn(max = 440.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOption("Automatic", s.themeMode == "auto", listOf(LightPalette.withAccent(accentNow), DarkPalette.withAccent(accentNow)), Modifier.weight(1f).then(if (tvLayout) focusAt("first") else Modifier)) {
                        vm.updateSettings { it.copy(themeMode = "auto") }
                    }
                    ThemeOption("Light", s.themeMode == "light", listOf(LightPalette.withAccent(accentNow)), Modifier.weight(1f)) {
                        vm.updateSettings { it.copy(themeMode = "light") }
                    }
                    ThemeOption("Dark", s.themeMode == "dark", listOf(DarkPalette.withAccent(accentNow)), Modifier.weight(1f)) {
                        vm.updateSettings { it.copy(themeMode = "dark") }
                    }
                }
            }
        }

        // 8.45: the accent colour (what's live, progress, the selected item).
        item {
            val dark = LocalPalette.current.dark
            val picked = Accents.of(s.accent)
            PictureChoice("Colour", picked.name, (if (tvLayout) picked.name + " · for" else "For") + " what's live, what's new and the switches") {
                ChipFlow {
                    Accents.ALL.forEach { a ->
                        AccentDot(a, dark, a.key == picked.key) { vm.updateSettings { it.copy(accent = a.key) } }
                    }
                }
            }
        }

        item {
            PictureChoice(
                "Look",
                when (s.appLook) { "classic" -> "Classic"; "grid" -> "Grid"; "glass" -> "Glass"; else -> "Cinema" },
                "Changes the menu and the Live TV, Films and Series pages on this device.",
                focusAt("look"),
            ) {
                // (12.1, the owner OK'd the pictures and asked for it as a look he picks) Glass: not on a tablet, which has pages of
                // its own. (9.8, 9.9) Grid, TiviMate's way of working under our own name: TV only.
                val looks = listOfNotNull(
                    Triple("cinema", "Cinema", "A big picture, a big Up next row."),
                    Triple("classic", "Classic", "Channels and their programmes, plain lists."),
                    Triple("glass", "Glass", if (tvLayout) "The channel plays behind see-through lists. Always dark." else "The channel on top, everything in one page.")
                        .takeIf { tvLayout || phoneHere },
                    Triple("grid", "Grid", "Opens on the guide; Left for groups and the menu.").takeIf { tvLayout },
                )
                val now = s.appLook.takeIf { it in setOf("classic", "grid", "glass") } ?: "cinema"
                if (phoneHere) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((key, name, about) in looks) LookOption(name, about, now == key, key, Modifier.fillMaxWidth(), line = true) { vm.updateSettings { it.copy(appLook = key) } }
                    }
                } else {
                    // (8.76) The boxes are one size (the owner: they grew with their words): as tall as the tallest.
                    Row(Modifier.fillMaxWidth().widthIn(max = if (tvLayout) 860.dp else 440.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for ((key, name, about) in looks) LookOption(name, about, now == key, key, Modifier.weight(1f).fillMaxHeight()) { vm.updateSettings { it.copy(appLook = key) } }
                    }
                }
            }
        }
        // (12.3, the owner picked both, the calm one at first) One line beside the look: the glass of every window.
        item {
            ChoiceBlock(
                "Windows", "How see-through the app's windows are",
                "The player's lists, the questions and the notices. Calm is the easiest to read over a bright picture; Clear shows more of what plays.",
                focusAt("windowGlass"),
            ) {
                ChipFlow {
                    listOf(WindowGlass.CALM to "Calm", WindowGlass.CLEAR to "Clear").forEach { (key, name) ->
                        TagChip(name, WindowGlass.isClear(s.windowGlass) == (key == WindowGlass.CLEAR)) { vm.updateSettings { it.copy(windowGlass = key) } }
                    }
                }
            }
        }
        // (12.1) Glass on a TV: how much of the channel shows through its lists.
        if (tvLayout && s.appLook == "glass") {
            item {
                ChoiceBlock("See-through lists", "How much of the channel shows through Live TV's list", "Dark is the easiest to read over a bright picture.", focusAt("glassLevel")) {
                    ChipFlow {
                        listOf("light" to "Light", "medium" to "Medium", "dark" to "Dark").forEach { (key, name) ->
                            TagChip(name, s.glassLevel == key) { vm.updateSettings { it.copy(glassLevel = key) } }
                        }
                    }
                }
            }
        }
        // A phone's bar is yours to arrange, in every look (8.76; each look its own).
        if (phoneHere) {
            item {
                var arranging by remember { mutableStateOf(false) }
                ClickRow("Arrange tab bar", "Pick the tabs you actually use, and their order", focusAt("arrange"), arrow = true) { arranging = true }
                if (arranging) ArrangeBarDialog(vm, state) { arranging = false }
            }
        } else if (tvLayout) {
            // (8.77) A TV's menu along the top, the same idea: what shows and in which order, each look its own.
            item {
                var arranging by remember { mutableStateOf(false) }
                ClickRow("Arrange the menu", "Pick what shows in the menu at the top, and its order", focusAt("arrange"), arrow = true) { arranging = true }
                if (arranging) ArrangeMenuDialog(vm, state) { arranging = false }
            }
        }

        if (!gridHere) item {
            ClickRow(
                "Home rows",
                if (s.homeRows.isEmpty() && s.homeHidden.isEmpty()) "Choose which rows Home shows, and their order"
                else "${HomeRows.shown(s).size} of ${HomeRows.ALL.size} rows shown, in your order",
                focusAt("homeRows"),
            ) { homeRowsOpen = true }
        }
        item { SectionTitle("When the app opens") }
        item {
            // (8.92) Which playlist opens first: the one watched last (each profile its own), ask, or always one.
            val mode = app.falak.player.data.StartPlaylist.mode(s)
            val playlists = state.playlists
            ChoiceBlock("Playlist", when (mode) {
                        app.falak.player.data.StartPlaylist.ASK -> "\"Which playlist?\" each time the app opens"
                        app.falak.player.data.StartPlaylist.THIS -> "Always the playlist picked here"
                        else -> "The one watched last (each profile its own)"
                    }, null, modifier = focusAt("openLast"), oneAnswer = false,
                value = when (mode) {
                    app.falak.player.data.StartPlaylist.ASK -> "Ask every time"
                    app.falak.player.data.StartPlaylist.THIS -> playlists.firstOrNull { it.id == s.openWithId }?.name ?: "Always the same"
                    else -> "Last watched"
                }) {
                ChipFlow {
                    TagChip("Last watched", mode == app.falak.player.data.StartPlaylist.LAST) {
                        vm.updateSettings { it.copy(openWith = app.falak.player.data.StartPlaylist.LAST) }
                    }
                    TagChip("Ask every time", mode == app.falak.player.data.StartPlaylist.ASK) {
                        vm.updateSettings { it.copy(openWith = app.falak.player.data.StartPlaylist.ASK) }
                    }
                    if (playlists.size >= 2) {
                        TagChip("Always the same", mode == app.falak.player.data.StartPlaylist.THIS) {
                            val keep = s.openWithId.takeIf { id -> playlists.any { it.id == id } }
                                ?: vm.playlist?.id ?: playlists.first().id
                            vm.updateSettings { it.copy(openWith = app.falak.player.data.StartPlaylist.THIS, openWithId = keep) }
                        }
                    }
                }
                if (mode == app.falak.player.data.StartPlaylist.THIS && playlists.size >= 2) {
                    Spacer(Modifier.height(8.dp))
                    ChipFlow {
                        val picked = playlists.firstOrNull { it.id == s.openWithId }?.id ?: state.lastPlaylistId
                        playlists.forEach { p ->
                            TagChip(p.name, p.id == picked) { vm.updateSettings { it.copy(openWithId = p.id) } }
                        }
                    }
                }
            }
        }
        item {
            SwitchRow(
                "Start with the last channel",
                "Opens playing the channel you watched last",
                s.startLastChannel,
                more = "When the app was fully closed. Coming back to an app left open keeps the page you were on.",
            ) {
                vm.updateSettings { it.copy(startLastChannel = !it.startLastChannel) }
            }
        }
        item(key = "more") { MoreRow(moreOpen, "Page to open on · Screen · Ambient screen", focusAt("more")) { moreFor = if (moreOpen) "" else SettingsPage.APPEARANCE.name } }
        if (moreOpen) {
            if (!gridHere) item {
                ChoiceBlock("Open on", "The page a playlist opens on, on this device", null) {
                    ChipFlow {
                        TagChip("Home", s.startOn != "live") { vm.updateSettings { it.copy(startOn = "home") } }
                        TagChip("Live TV", s.startOn == "live") { vm.updateSettings { it.copy(startOn = "live") } }
                    }
                }
            }

            if (tvLayout) {
                item {
                    val allowed = remember(page, resumed) { app.falak.player.record.StartWithTv.allowed(appContext) }
                    val askOverlay = {
                        val opened = app.falak.player.record.StartWithTv.askIntent(appContext).any { intent ->
                            runCatching { appContext.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                        }
                        if (!opened) {
                            android.widget.Toast.makeText(
                                appContext,
                                "Allow it in the TV's Settings → Apps → Special app access → Display over other apps",
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    Column {
                        SwitchRow(
                            "Open when the TV starts",
                            when {
                                !s.startOnBoot -> "Off: The Player opens when you choose it"
                                !allowed -> "Needs “Display over other apps” allowed for The Player"
                                else -> "Opens by itself when the TV starts or wakes"
                            },
                            s.startOnBoot,
                            focusAt("boot"),
                        ) {
                            val on = !s.startOnBoot
                            vm.updateSettings { it.copy(startOnBoot = on) }
                            if (on && !allowed) askOverlay()
                        }
                        if (s.startOnBoot && !allowed) {
                            ClickRow("Allow “Display over other apps”", "Android lets an app open by itself only with this allowed") { askOverlay() }
                        }
                    }
                }
            }

            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                val detected = remember(context) { detectTv(context) }
                ChoiceBlock("Screen", "TV: made for the remote, big screen and slideshow. Phone & tablet: made for touch.", null) {
                    ChipFlow {
                        TagChip("Automatic (${if (detected) "TV" else "phone"})", s.layout == "auto") { vm.updateSettings { it.copy(layout = "auto") } }
                        TagChip("TV", s.layout == "tv") { vm.updateSettings { it.copy(layout = "tv") } }
                        TagChip("Phone & tablet", s.layout == "phone") { vm.updateSettings { it.copy(layout = "phone") } }
                    }
                }
            }
            item {
                SwitchRow(
                    "Ambient screen",
                    "A clock and slideshow when the app sits idle",
                    s.ambient,
                    more = "After 5 minutes with nothing pressed, or 90 seconds with a video paused.",
                ) { vm.updateSettings { it.copy(ambient = !it.ambient) } }
            }
        }
        }

        SettingsPage.PLAYBACK -> {
        item {
            ClickRow("Sound & subtitles", soundWords, focusAt(SettingsPage.SOUND.name), arrow = true) { openPage(SettingsPage.SOUND) }
        }
        item {
            ClickRow("Recordings & reminders", recordWords, focusAt(SettingsPage.RECORDINGS.name), arrow = true) { openPage(SettingsPage.RECORDINGS) }
        }
        item {
            ClickRow(
                "Player buttons",
                PlayerButtons.summary(s.playerButtonsOff, tvLayout, isTablet()) + " · which buttons the player has",
                focusAt(SettingsPage.PLAYER_BUTTONS.name),
                arrow = true,
            ) { openPage(SettingsPage.PLAYER_BUTTONS) }
        }
        item {
            ChoiceBlock("Picture size", "How the video fills the screen", "A size picked in the player stays with that channel, film or series. This one is for all the others.") {
                ChipFlow {
                    listOf("Fit", "Fill", "Zoom").forEachIndexed { i, label ->
                        TagChip(label, s.aspect == i) { vm.updateSettings { it.copy(aspect = i) } }
                    }
                }
            }
        }
        item {
            SwitchRow(
                "Play the next episode automatically",
                "Series: the next episode starts during the credits",
                s.autoNextEpisode,
                more = "10 seconds into the credits. OK plays it at once; Back keeps watching this one.",
            ) { vm.updateSettings { it.copy(autoNextEpisode = !it.autoNextEpisode) } }
        }
        item {
            SwitchRow(
                "Skip intro and credits buttons",
                "A Skip button while the intro, a recap or the credits play",
                s.skipLookup,
                focusAt("skips"),
                more = "Press it to skip, or leave it and the show plays on. The times come from introdb.app, a free list kept by " +
                    "its users, asked with the title's IMDb number, season and episode (for your provider's titles that number is " +
                    "found by name on Cinemeta, Stremio's free list). Nothing about you is sent. Not every title is in the list.",
            ) { vm.updateSettings { it.copy(skipLookup = !it.skipLookup) } }
        }
        item {
            SwitchRow(
                "Mini player",
                "Back from a live channel keeps it playing in a corner",
                s.miniPlayer,
                more = if (tvLayout) "OK on it goes back to full screen, Back closes it. Hold OK on it to move it." else "Tap it for full screen; × closes it. Drag it anywhere.",
            ) { vm.updateSettings { it.copy(miniPlayer = !it.miniPlayer) } }
        }
        // Phones and tablets: sound in the background (a TV keeps the picture on screen anyway).
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            if (!remember(context) { detectTv(context) }) {
                SwitchRow(
                    "Listen mode",
                    "The sound carries on with the screen off or the app left",
                    s.listenMode,
                    more = "For radio, Quran, news or a match: play and pause on the lock screen. Coming back brings the picture back.",
                ) { vm.updateSettings { it.copy(listenMode = !it.listenMode) } }
            }
        }
        item(key = "more") { MoreRow(moreOpen, "Video player · What the player shows · Still watching?", focusAt("more")) { moreFor = if (moreOpen) "" else SettingsPage.PLAYBACK.name } }
        if (moreOpen) {
            item { PlayerChoice(vm, s.player, focusAt("player")) }

            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                val view = androidx.compose.ui.platform.LocalView.current
                if (remember(context) { detectTv(context) }) {
                    val rates = remember(view) { FrameRateMatch.offeredRates(view.display) }
                    ChoiceBlock(
                        "Match frame rate",
                        if (rates.size > 1) {
                            "The TV takes the video's own rate, so motion is smooth"
                        } else {
                            "This screen runs at one rate only" + (rates.firstOrNull()?.let { " (${FrameRateMatch.label(it)} Hz)" } ?: "") + ": nothing to switch"
                        },
                        if (rates.size > 1) {
                            "24, 25, 50 or 60 Hz, with no judder. The screen goes dark for a moment when it switches. " +
                                "This TV offers ${rates.joinToString(", ") { FrameRateMatch.label(it) }} Hz." +
                                if (android.os.Build.VERSION.SDK_INT >= 31) " If it never switches, set the box's “Match content frame rate” to Always." else ""
                        } else {
                            null
                        },
                    ) {
                        // One rate only: nothing to choose.
                        if (rates.size > 1) {
                            ChipFlow {
                                listOf("off" to "Off", "vod" to "Films & series", "all" to "Always").forEach { (key, label) ->
                                    TagChip(label, s.frameRate == key) { vm.updateSettings { it.copy(frameRate = key) } }
                                }
                            }
                        }
                    }
                }
            }
            // 8.45: what the player's information shows.
            item {
                ChoiceBlock(
                    "What the player shows",
                    "When you change channel, and with the controls",
                    "The channel's or title's name always shows.",
                    oneAnswer = false,
                    value = "${PlayerInfo.CHOICES.count { it.first in s.playerInfo }} of ${PlayerInfo.CHOICES.size}",
                ) {
                    ChipFlow {
                        PlayerInfo.CHOICES.forEach { (key, label) ->
                            TagChip(label, key in s.playerInfo) {
                                vm.updateSettings { it.copy(playerInfo = PlayerInfo.toggled(it.playerInfo, key)) }
                            }
                        }
                    }
                }
            }
            item {
                ChoiceBlock(
                    "Ask “Still watching?”",
                    "After this long with nothing pressed",
                    "With no answer in a minute the player stops (a live channel lets go of your provider's connection). This device only.",
                    focusAt("stillWatching"),
                ) {
                    ChipFlow {
                        listOf(0, 2, 3, 4).forEach { h ->
                            TagChip(if (h == 0) "Never" else "$h hours", s.stillWatchingHours == h) {
                                vm.updateSettings { it.copy(stillWatchingHours = h) }
                            }
                        }
                    }
                }
            }
            if (tvLayout) {
                item {
                    SwitchRow(
                        "Live preview",
                        "In Live TV, the channel the remote rests on plays small beside the list",
                        s.livePreview,
                    ) { vm.updateSettings { it.copy(livePreview = !it.livePreview) } }
                }
            }
            if (app.falak.player.torrent.Torrents.available) {
                item {
                    SwitchRow(
                        "Ask before torrents use mobile data",
                        "A torrent film can use several gigabytes",
                        !s.torrentOnData,
                        more = "Off: it starts on mobile data without asking.",
                    ) { vm.updateSettings { it.copy(torrentOnData = !it.torrentOnData) } }
                }
            }
        }
        }

        SettingsPage.RECORDINGS -> {
        item { SectionTitle("Pause & rewind live TV", first = true) }
        item {
            SwitchRow(
                "Pause & rewind live TV",
                if (s.liveBuffer == "on") "Pause and rewind up to ${s.liveBufferMinutes} minutes" else "Off: live channels play straight from your provider",
                s.liveBuffer == "on",
                focusAt("first"),
                more = if (s.liveBuffer == "on") {
                    "Live channels play from a buffer on this device, so you can catch up again. It uses storage while you watch " +
                        "and is cleared when you change channel."
                } else {
                    "Pausing may jump back to live."
                },
            ) { vm.updateSettings { it.copy(liveBuffer = if (it.liveBuffer == "on") "off" else "on") } }
        }
        if (s.liveBuffer == "on") {
            item {
                ChoiceBlock("How far back", "Since you tuned in, at most. An hour of HD takes about 2 GB.", null) {
                    ChipFlow {
                        listOf(15, 30, 60, 120).forEach { m ->
                            TagChip(if (m < 60) "$m min" else "${m / 60} h", s.liveBufferMinutes == m) { vm.updateSettings { it.copy(liveBufferMinutes = m) } }
                        }
                    }
                }
            }
        }
        item { SectionTitle("Recordings") }
        item {
            val recs = app.falak.player.record.RecordCenter.book.collectAsStateWithLifecycle().value.recordings
            ClickRow(
                "Recordings",
                recs.size.let { n -> if (n == 0) "Record from the player (Record), a channel's long-press or the TV guide" else "What's recording, planned and saved" },
                focusAt("recordings"),
                arrow = true,
            ) { go("recordings") { vm.screen = Screen.RECORDINGS } }
        }
        item {
            val places = remember(page, resumed) { app.falak.player.record.RecordCenter.places() }
            ChoiceBlock("Save recordings to", "A USB drive or memory card shows here while plugged in", null) {
                ChipFlow {
                    val chosen = places.firstOrNull { it.path == s.recordDir }?.path ?: places.firstOrNull()?.path
                    places.forEach { pl ->
                        TagChip("${pl.label} · ${app.falak.player.OfflineCenter.sizeLabel(pl.free)} free", pl.path == chosen) {
                            app.falak.player.record.RecordCenter.setPlace(if (pl == places.first()) "" else pl.path)
                        }
                    }
                }
            }
        }
        item {
            // (12.5) Off until switched on; what would go at once is said first.
            var ask by remember { mutableStateOf<Int?>(null) }
            val set: (Int) -> Unit = { days ->
                vm.updateSettings { it.copy(recordKeepDays = days) }
                app.falak.player.record.RecordCenter.dropOld()
            }
            fun old(days: Int) = app.falak.player.record.RecordCenter.olderThan(days)
            ChoiceBlock(
                "Delete old recordings", "Saved ones go by themselves when they are this old", modifier = focusAt("recordKeepDays"),
                more = "Hold a recording (long-press on a phone) and choose Keep: that one is never deleted by itself. Planned ones aren't touched.",
            ) {
                ChipFlow {
                    listOf(0, 7, 14, 30, 60, 90).forEach { d ->
                        TagChip(if (d == 0) "Never" else "After $d days", s.recordKeepDays == d) { if (old(d).isEmpty()) set(d) else ask = d }
                    }
                }
            }
            ask?.let { days ->
                val gone = old(days)
                ConfirmDeleteMany(
                    title = "Delete recordings after $days days?",
                    text = "${gone.size} saved already (${app.falak.player.OfflineCenter.sizeLabel(gone.sumOf { it.size })}) " +
                        (if (gone.size == 1) "is" else "are") + " older than that and will be deleted now.",
                    confirm = "Delete them",
                    onConfirm = { set(days) },
                ) { ask = null }
            }
        }
        item {
            ChoiceBlock("Start early, end late", "For recordings from the guide: shows rarely run to the minute", null, oneAnswer = false, value = "${s.recordEarly} min · ${s.recordLate} min") {
                Kicker("Early", color = Muted)
                Spacer(Modifier.height(4.dp))
                ChipFlow {
                    listOf(0, 1, 2, 5, 10).forEach { m -> TagChip("$m min", s.recordEarly == m) { vm.updateSettings { it.copy(recordEarly = m) } } }
                }
                Spacer(Modifier.height(8.dp))
                Kicker("Late", color = Muted)
                Spacer(Modifier.height(4.dp))
                ChipFlow {
                    listOf(0, 2, 5, 10, 15, 30).forEach { m -> TagChip("$m min", s.recordLate == m) { vm.updateSettings { it.copy(recordLate = m) } } }
                }
            }
        }
        item {
            val onTime = remember(page, resumed) { app.falak.player.record.RecordCenter.canWakeOnTime() }
            if (!onTime) {
                ClickRow(
                    "Allow alarms & reminders",
                    "So planned recordings and reminders start on time while the app is closed",
                    focusAt("alarms"),
                ) { askForAlarms(appContext) }
            }
        }
        item { SectionTitle("Reminders") }
        item {
            val reminders = state.reminders.count { it.start > System.currentTimeMillis() }
            ClickRow(
                "Reminders & alerts",
                listOf(
                    when (reminders) {
                        0 -> "No reminders"
                        1 -> "1 reminder"
                        else -> "$reminders reminders"
                    },
                    if (state.alertWords.isEmpty()) "no alert words" else "alerts: " + state.alertWords.joinToString(", "),
                ).joinToString(" · "),
                focusAt(SettingsPage.REMINDERS.name),
                arrow = true,
            ) { openPage(SettingsPage.REMINDERS) }
        }
        item {
            ClickRow(
                "Prayer times",
                when (s.prayerMode) {
                    "remind" -> "On: a reminder at each prayer"
                    "pause" -> "On: a reminder, and the player pauses"
                    else -> "Off"
                },
                focusAt("PRAYER"),
                arrow = true,
            ) { go("PRAYER") { vm.screen = Screen.PRAYER } }
        }
        }

        SettingsPage.SOUND -> {

        item { SectionTitle("Subtitles", first = true) }
        item {
            // (11.7, the owner: on from the start, in the device's own language.)
            ChoiceBlock(
                "Show subtitles automatically",
                when (s.subtitleMode) {
                    "always" -> "Whenever there are subtitles or captions"
                    "off" -> "Turn them on with the player's Subtitles button"
                    else -> "In your language, when the sound isn't in it"
                },
                "What you pick in the player always comes first.",
            ) {
                ChipFlow {
                    listOf("needed" to "When needed", "always" to "Always", "off" to "Off").forEach { (key, label) ->
                        TagChip(label, s.subtitleMode == key) { vm.updateSettings { it.copy(subtitleShow = key) } }
                    }
                }
            }
        }
        if (s.subtitleMode != "off") {
            item {
                LanguageRow("Subtitle language", null, s.subtitleLang) { code ->
                    vm.updateSettings { it.copy(subtitleLang = code) }
                }
            }
        }
        item {
            ClickRow(
                "Subtitle style",
                listOf(
                    SubtitleStyle.SIZES[s.subSize.coerceIn(0, 3)],
                    if (s.subColor == "yellow") "Yellow" else "White",
                    if (s.subEdge == "outline") "Outline" else "Dark box",
                ).joinToString(" · "),
                focusAt(SettingsPage.SUBTITLE_STYLE.name),
                arrow = true,
            ) { openPage(SettingsPage.SUBTITLE_STYLE) }
        }
        item {
            ClickRow(
                title = "Online subtitles (OpenSubtitles.com)",
                subtitle = if (s.osApiKey.isBlank()) "Find subtitles for movies and episodes that have none · tap to set up"
                else "On" + if (s.osUser.isNotBlank()) " · signed in as ${s.osUser}" else " · not signed in (fewer downloads per day)",
                modifier = focusAt("online"),
            ) { editSubs = true }
        }
        item { SectionTitle("Sound") }
        item {
            LanguageRow("Preferred audio language", "When a channel or video has several audio tracks", s.audioLang) { code ->
                vm.updateSettings { it.copy(audioLang = code) }
            }
        }
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            val place = remember { app.falak.player.data.SunTimes.place(context) }
            val day = remember(place) { app.falak.player.data.SunTimes.day(place) }
            val fmt = rememberTimeFormat()
            fun at(min: Int?) = min?.let {
                val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, it / 60); set(java.util.Calendar.MINUTE, it % 60) }
                fmt.format(c.time)
            }
            ChoiceBlock("Night sound", "Clearer voices and softer bangs, for late viewing. " + when (s.nightSound) {
                        "on" -> "On all the time."
                        "off" -> "Off."
                        else -> {
                            val from = at(day.sunset)
                            val to = at(day.sunrise)
                            if (from != null && to != null) "Automatic: from sunset ($from) to sunrise ($to) in ${place.city}."
                            else "Automatic: after dark in ${place.city}."
                        }
                    }, null) {
                ChipFlow {
                    listOf("auto" to "Automatic", "on" to "Always", "off" to "Off").forEach { (key, label) ->
                        TagChip(label, s.nightSound == key) { vm.updateSettings { it.copy(nightSound = key) } }
                    }
                }
            }
        }
        item {
            SwitchRow(
                "Even out volume between channels",
                "Quiet channels up, loud ones down",
                s.levelVolume,
                focusAt("volume"),
                more = "Not for Dolby sound sent on to a receiver.",
            ) { vm.updateSettings { it.copy(levelVolume = !it.levelVolume) } }
        }
        item(key = "more") { MoreRow(moreOpen, "Sound timing · No sound · Same subtitles everywhere", focusAt("more")) { moreFor = if (moreOpen) "" else SettingsPage.SOUND.name } }
        if (moreOpen) {
            item {
                // Sound timing (8.29): also in the player (Player → Sound timing), where it can be heard.
                val inStep = app.falak.player.player.SoundTiming.label(s.audioDelayMs)
                ChoiceBlock(
                    "Sound timing",
                    inStep + " · for sound out of step with the picture",
                    "A soundbar often makes the sound late: move it earlier. Easiest to set while watching: in the player, " +
                        "Player → Sound timing. This device only.",
                    focusAt("soundTiming"),
                    oneAnswer = false,
                    value = if (s.audioDelayMs == 0) "In step" else inStep,
                ) {
                    ChipFlow {
                        TagChip("− 50 ms", false) { vm.updateSettings { it.copy(audioDelayMs = app.falak.player.player.SoundTiming.clamp(it.audioDelayMs - 50)) } }
                        TagChip("In step", s.audioDelayMs == 0) { vm.updateSettings { it.copy(audioDelayMs = 0) } }
                        TagChip("+ 50 ms", false) { vm.updateSettings { it.copy(audioDelayMs = app.falak.player.player.SoundTiming.clamp(it.audioDelayMs + 50)) } }
                    }
                }
            }
            item {
                SwitchRow(
                    "Software audio decoding",
                    "Turn on if some channels or films play without sound",
                    s.softwareAudio,
                    more = "Usually Dolby or DTS sound on TV boxes.",
                ) { vm.updateSettings { it.copy(softwareAudio = !it.softwareAudio) } }
            }
            // (11.7, the owner: "always choose the subtitles and language I picked".)
            item {
                val kept = rememberKeptTracks(app.falak.player.player.TrackMemory.ALL_LIVE)
                SwitchRow(
                    "Same subtitles and audio on all channels",
                    if (!s.sameTracksLive) "Off: each channel keeps its own"
                    else "On: " + (kept ?: "your last pick in the player"),
                    s.sameTracksLive,
                    more = "On, every channel uses the subtitles and the audio language you picked last on any channel, where it has them.",
                ) { vm.updateSettings { it.copy(sameTracksLive = !it.sameTracksLive) } }
            }
            item {
                val kept = rememberKeptTracks(app.falak.player.player.TrackMemory.ALL_VOD)
                SwitchRow(
                    "Same subtitles and audio on all films and series",
                    if (!s.sameTracksVod) "Off: each title keeps its own"
                    else "On: " + (kept ?: "your last pick in the player"),
                    s.sameTracksVod,
                    more = "On, every film and episode uses the subtitles and the audio language you picked last on any of them, where it has them.",
                ) { vm.updateSettings { it.copy(sameTracksVod = !it.sameTracksVod) } }
            }
            // Auto captions: the speech model's state; turned on per channel from the player's Subtitles button.
            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                LaunchedEffect(Unit) { app.falak.player.player.SpeechModel.refresh(context) }
                val speech by app.falak.player.player.SpeechModel.state.collectAsStateWithLifecycle()
                val model = app.falak.player.player.SpeechModel
                ClickRow(
                    "Auto captions (English · beta)",
                    when (val st = speech) {
                        is app.falak.player.player.SpeechModel.State.Ready ->
                            "Ready on this device (${model.SIZE_LABEL}) · select to remove"
                        is app.falak.player.player.SpeechModel.State.Downloading ->
                            "Downloading the speech model… ${(st.fraction * 100).toInt()}%"
                        is app.falak.player.player.SpeechModel.State.Failed ->
                            "Couldn't download the speech model: ${st.message}. Select to try again."
                        else ->
                            "For English channels with none · select to download (${model.SIZE_LABEL})"
                    },
                    more = when (speech) {
                        is app.falak.player.player.SpeechModel.State.Ready ->
                            "Turn them on for a live channel with its Subtitles button; channels with captions of their own keep " +
                                "those. ${model.CREDIT}"
                        is app.falak.player.player.SpeechModel.State.Downloading, is app.falak.player.player.SpeechModel.State.Failed -> null
                        else ->
                            "Made on this device: nothing is sent anywhere. Turn them on with the Subtitles button on a live channel."
                    },
                ) {
                    when (speech) {
                        is app.falak.player.player.SpeechModel.State.Ready -> removeSpeech = true
                        is app.falak.player.player.SpeechModel.State.Downloading -> Unit
                        else -> model.download(context, (context.applicationContext as app.falak.player.FalakApp).repo.http)
                    }
                }
            }
        }
        }

        SettingsPage.CONNECTION -> {
        item { SectionTitle("When channels stutter or don't open", first = true) }
        item {
            ClickRow(
                "Check the connection",
                "Your internet's speed and how your provider answers",
                focusAt("first"),
                more = "Checks the internet, your provider and the channel watched last, one after another, and says what's wrong.",
            ) { connectionCheck = true }
        }
        item {
            ChoiceBlock(
                "Blocked server names",
                when (s.secureDns) {
                    app.falak.player.data.SecureDns.ALWAYS -> "Every name looked up privately"
                    app.falak.player.data.SecureDns.OFF -> "Looked up by your internet provider only"
                    else -> "Connects even when your internet provider blocks your server"
                },
                when (s.secureDns) {
                    app.falak.player.data.SecureDns.ALWAYS ->
                        "Server names are looked up privately (Cloudflare, then Google), never by your internet provider. " +
                            "For providers that send you to a block page instead of your server."
                    app.falak.player.data.SecureDns.OFF -> null
                    else ->
                        "If your internet provider blocks your playlist's server name, the app looks it up privately " +
                            "(Cloudflare, then Google) and connects anyway. No VPN needed."
                },
            ) {
                ChipFlow {
                    listOf(
                        app.falak.player.data.SecureDns.AUTO to "Automatic",
                        app.falak.player.data.SecureDns.ALWAYS to "Always private",
                        app.falak.player.data.SecureDns.OFF to "Off",
                    ).forEach { (key, name) ->
                        TagChip(name, s.secureDns == key) { vm.updateSettings { it.copy(secureDns = key) } }
                    }
                }
            }
        }
        item {
            SwitchRow("Larger buffer", "Fewer pauses on slow connections; channels start a little slower", s.bigBuffer) {
                vm.updateSettings { it.copy(bigBuffer = !it.bigBuffer) }
            }
        }
        item {
            SwitchRow(
                "Smooth interlaced channels",
                "Removes the comb-like lines of some 1080i channels",
                s.deinterlace,
                more = "Often sports, in fast movement. Live channels then play with VLC, which uses more power: turn it off if channels stutter.",
            ) { vm.updateSettings { it.copy(deinterlace = !it.deinterlace) } }
        }
        item {
            SwitchRow("Prefer HLS for Xtream live TV", "Try this if channels freeze or keep stopping", s.preferHls) {
                vm.updateSettings { it.copy(preferHls = !it.preferHls) }
            }
        }
        }
        SettingsPage.PLAYER_BUTTONS -> playerButtonsPage(vm, s.playerButtonsOff, tvLayout, isTablet, focusAt("first"))
        SettingsPage.REMINDERS -> {
            remindersPage(vm, state, focusAt("first"), notificationsOff) { addAlertWord = true }
        }

        SettingsPage.PLAYLISTS -> {
        item {
            ClickRow(
                "Your playlists",
                when (state.playlists.size) {
                    0 -> "Add a playlist"
                    1 -> state.playlists[0].name + " · add, edit or remove"
                    else -> "${state.playlists.size} playlists · ${p?.name ?: state.playlists[0].name} open"
                },
                focusAt(SettingsPage.MY_PLAYLISTS.name),
                arrow = true,
            ) { openPage(SettingsPage.MY_PLAYLISTS) }
        }
        if (p != null) {
            item {
                ClickRow("Show & hide groups", "Hide groups you never watch, or bring them back", focusAt("groups"), arrow = true) {
                    go("groups") { vm.screen = Screen.GROUPS }
                }
            }
            // Subscription watch (Xtream logins): status, end date and connections, read from the provider.
            if (vm.accountReadable || vm.account != null) {
                item {
                    LaunchedEffect(p.id) { vm.checkAccount(force = true) }
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val format = remember(context) { app.falak.player.data.AppDates.date(context) }
                    val a = vm.account
                    val now = System.currentTimeMillis()
                    val line = when {
                        a != null -> {
                            val ago = (now - a.checkedAt) / 60_000L
                            app.falak.player.data.Accounts.summary(a, now, { format.format(java.util.Date(it)) }) + when {
                                a.checkedAt <= 0 || ago < 30 -> ""
                                ago < 120 -> " · checked $ago min ago"
                                else -> " · checked ${ago / 60} h ago"
                            }
                        }
                        vm.accountFailed -> "Couldn't reach your provider to check. Select to try again."
                        else -> "Checking with your provider…"
                    }
                    ClickRow("Subscription", line) { vm.checkAccount(force = true) }
                }
            }
        }
        // Add-ons (GitHub version, not in the Kids profile), on a page of their own.
        if (Addons.enabled && !vm.kidsActive) {
            item {
                ClickRow(
                    "Add-ons",
                    when (s.addons.size) {
                        0 -> "Films and series from Stremio-style add-ons"
                        1 -> "Stremio · 1 add-on"
                        else -> "Stremio · ${s.addons.size} add-ons"
                    },
                    focusAt(SettingsPage.ADDONS.name),
                    arrow = true,
                ) { openPage(SettingsPage.ADDONS) }
            }
        }
        item {
            ChoiceBlock("Refresh playlist automatically", "A fresh copy downloads in the background after this long" +
                        if (p != null && vm.loadedAt > 0) " · updated ${ageText(vm.loadedAt)}" else "", null) {
                ChipFlow {
                    listOf(1 to "1 h", 3 to "3 h", 6 to "6 h", 12 to "12 h", 24 to "Daily", 0 to "Never").forEach { (h, label) ->
                        TagChip(label, s.autoRefreshHours == h) { vm.updateSettings { it.copy(autoRefreshHours = h) } }
                    }
                }
            }
        }
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            val ask = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { }
            SwitchRow(
                "Tell me what's new",
                "A notification when new channels, films or series come",
                s.notifyNew,
                more = "New episodes of the series you follow too: a phone looks once a day with the app closed. What's new always lists them, with or without this.",
            ) {
                val on = !s.notifyNew
                vm.updateSettings { it.copy(notifyNew = on, askedNotify = true) }
                if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        item { SectionTitle("TV guide") }
        if (p == null) {
            item { Note("Open a playlist to choose where its TV guide comes from.") }
        } else {
            item {
                val extra = p.extraEpg.distinct().size
                ClickRow(
                    "Guide sources",
                    when {
                        vm.guideLoading -> "Loading the guide…"
                        vm.guideStatus.isNotEmpty() -> vm.guideStatus
                        else -> "Where the TV guide comes from"
                    } + when (extra) {
                        0 -> ""
                        1 -> " · 1 extra source"
                        else -> " · $extra extra sources"
                    },
                    focusAt("guideSources"),
                ) { guideSources = true }
            }
            item {
                // (8.95) Free guides for the channels the provider's guide leaves empty, without asking.
                SwitchRow(
                    "Add free guides by themselves",
                    "For channels your guide leaves empty",
                    s.autoGuides,
                    focusAt("autoGuides"),
                    more = "Free guides from epgshare01. Your guide is also checked against your provider: a channel showing " +
                        "another channel's programmes gets its own.",
                ) {
                    vm.updateSettings { it.copy(autoGuides = !it.autoGuides) }
                    vm.loadGuide(force = true, delayMs = 1_500)
                }
            }
        }
        item(key = "more") { MoreRow(moreOpen, "Clean names · Merge duplicates · Folders · Guide time", focusAt("more")) { moreFor = if (moreOpen) "" else SettingsPage.PLAYLISTS.name } }
        if (moreOpen) {
            item {
                SwitchRow(
                    "Clean channel names",
                    "“AR: MBC 1 FHD ᴴᴰ” shows as “MBC 1”",
                    s.cleanNames,
                    focusAt("cleanNames"),
                    more = "With a small FHD mark beside it. The guide, favorites and search work as before.",
                ) { vm.updateSettings { it.copy(cleanNames = !it.cleanNames) } }
            }
            item {
                SwitchRow(
                    "Merge duplicate channels",
                    "A channel listed in several qualities shows once",
                    s.mergeDuplicates,
                    more = "The best one plays, and a lighter one takes over by itself if it keeps stopping to load. " +
                        "Versions in other languages stay apart.",
                ) { vm.updateSettings { it.copy(mergeDuplicates = !it.mergeDuplicates) } }
            }
            item {
                SwitchRow(
                    "Group folders",
                    "“UK | Sports” and “UK | News” go in one “UK” folder",
                    s.groupFolders,
                    more = "Live TV: groups whose names start the same way share a folder. Turn off to see every group in one list.",
                ) { vm.updateSettings { it.copy(groupFolders = !it.groupFolders) } }
            }
            item {
                val hiddenNow = remember(state.dead) { state.dead.values.sumOf { app.falak.player.data.DeadChannels.hidden(it, System.currentTimeMillis()).size } }
                SwitchRow(
                    "Hide channels that don't work",
                    "Left out of Live TV for a week" + if (hiddenNow > 0) " · hidden now: $hiddenNow" else "",
                    s.hideDead,
                    more = "A channel that can't be opened leaves the rows and lists, then shows again to be tried. " +
                        "Favorites and the search still have it.",
                ) { vm.updateSettings { it.copy(hideDead = !it.hideDead) } }
                if (hiddenNow > 0) {
                    TextButton(onClick = { vm.forgetDeadChannels() }) { Text("Show them all again") }
                }
            }
            if (p != null) {
                // Provider report card: how the service has done on this device this week.
                item {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    // A small file (two weeks of hourly figures), read when the page opens.
                    val report = remember(p.id, serviceReport) {
                        runCatching {
                            app.falak.player.data.ServiceReport.summary(
                                app.falak.player.data.ServiceLogStore.read(context.filesDir, p.id),
                                System.currentTimeMillis(),
                            )
                        }.getOrNull()
                    }
                    ClickRow(
                        "Service report",
                        report?.let { app.falak.player.data.ServiceReport.line(it) } ?: "How your provider has done this week",
                        focusAt("service"),
                    ) { serviceReport = true }
                }
                item {
                    ClickRow(
                        "Guide time correction",
                        if (p.epgShiftMinutes == 0) "Off · for guides that show programmes too early or too late"
                        else "${formatShift(p.epgShiftMinutes)} · tap to change",
                        focusAt("guideTime"),
                    ) { guideShift = true }
                }
            }
        }
        }

        SettingsPage.FAMILY -> {
        item {
            ClickRow(
                "Profiles",
                if (!s.profilesOn) "Off. Give each person their own favorites and Continue watching"
                else "On · " + (listOf(s.mainProfileName.ifBlank { "Me" }) + state.profiles.map { it.name }).joinToString(", "),
                focusAt("profiles"),
                arrow = true,
            ) { guarded { go("profiles") { vm.screen = Screen.PROFILES } } }
        }

        item { SectionTitle("Parental control") }
        item {
            ClickRow(
                title = if (pinSet) "Change or remove PIN" else "Set a PIN",
                subtitle = if (pinSet) "PIN is on" else "Lock adult or chosen groups behind a PIN",
            ) { guarded { editPin = true } }
        }
        if (pinSet && p != null) {
            // One row: the adult lock and the groups are on their own page.
            item {
                val parts = listOfNotNull(
                    if (s.lockAdult) "Adult groups" else null,
                    when (lockedHere.size) {
                        0 -> null
                        1 -> "1 group"
                        else -> "${lockedHere.size} groups"
                    },
                )
                ClickRow(
                    "Locked groups",
                    if (parts.isEmpty()) "Nothing locked yet" else parts.joinToString(" and ") + " need the PIN",
                    focusAt("locks"),
                    arrow = true,
                ) { guarded { go("locks") { vm.screen = Screen.LOCKS } } }
            }
        }

        item { SectionTitle("Kids profile") }
        if (p == null) {
            item { Note("Open a playlist to set up kids mode.") }
        } else {
            val kidsHere = s.kidsGroups[p.id].orEmpty()
            item {
                SwitchRow(
                    "Kids mode",
                    if (s.kidsMode) {
                        "On: the app asks who's watching when it opens"
                    } else {
                        "Adds a Kids profile you can pick when the app opens"
                    },
                    s.kidsMode,
                    more = "The Kids profile shows only the groups you choose, with the time limits set below.",
                ) {
                    if (s.kidsMode) {
                        guarded { vm.setKidsMode(false) }
                    } else {
                        // First time: start from the groups that look made for children.
                        if (kidsHere.isEmpty()) vm.setKidsGroups(vm.kidsSuggestions(), allowed = true)
                        if (!pinSet) {
                            kidsAfterPin = true
                            editPin = true
                        } else {
                            guarded { vm.setKidsMode(true) }
                        }
                    }
                }
            }
            // Only while it's on: which groups the Kids profile shows (on its own page).
            if (s.kidsMode) {
                item {
                    ClickRow(
                        "Groups for kids",
                        when (kidsHere.size) {
                            0 -> "None chosen yet: the Kids profile shows nothing"
                            1 -> "1 group in ${p.name}"
                            else -> "${kidsHere.size} groups in ${p.name}"
                        },
                        focusAt("kids"),
                        arrow = true,
                    ) { guarded { go("kids") { vm.screen = Screen.KIDS } } }
                }
                // Screen time: a daily limit and a bedtime (changing them needs the PIN).
                item {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val used = remember(page) { (app.falak.player.data.KidsClock.usedMs(context) / 60_000L).toInt() }
                    ChoiceBlock("Watching time a day", "Today: ${app.falak.player.data.KidsTime.duration(used)} watched in the Kids profile" +
                                if (s.kidsDailyMinutes > 0) ". When it's used up, playing stops until tomorrow" else "", null) {
                        ChipFlow {
                            listOf(0 to "No limit", 30 to "30 min", 60 to "1 h", 90 to "1 h 30", 120 to "2 h", 180 to "3 h").forEach { (m, label) ->
                                TagChip(label, s.kidsDailyMinutes == m) { guarded { vm.updateSettings { it.copy(kidsDailyMinutes = m) } } }
                            }
                        }
                    }
                }
                item {
                    val fmt = rememberTimeFormat()
                    fun at(minute: Int) = app.falak.player.data.PrayerTimes.label(minute, fmt)
                    ChoiceBlock("Bedtime", if (s.kidsBedtime < 0) "The Kids profile can watch at any time of day"
                            else "Nothing plays in the Kids profile from ${at(s.kidsBedtime)} until ${at(s.kidsWakeUp)}", null, oneAnswer = false,
                            value = if (s.kidsBedtime < 0) "None" else "${at(s.kidsBedtime)} – ${at(s.kidsWakeUp)}") {
                        ChipFlow {
                            TagChip("None", s.kidsBedtime < 0) { guarded { vm.updateSettings { it.copy(kidsBedtime = -1) } } }
                            listOf(19, 20, 21, 22).forEach { h ->
                                TagChip(at(h * 60), s.kidsBedtime == h * 60) { guarded { vm.updateSettings { it.copy(kidsBedtime = h * 60) } } }
                            }
                        }
                        if (s.kidsBedtime >= 0) {
                            Spacer(Modifier.height(10.dp))
                            Text("Until", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            ChipFlow {
                                listOf(6, 7, 8).forEach { h ->
                                    TagChip(at(h * 60), s.kidsWakeUp == h * 60) { guarded { vm.updateSettings { it.copy(kidsWakeUp = h * 60) } } }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        SettingsPage.DEVICES -> {
        item {
            ClickRow("Profiles & parental control", familyWords, focusAt(SettingsPage.FAMILY.name), arrow = true) { openPage(SettingsPage.FAMILY) }
        }
        item {
            ClickRow(
                "Your devices",
                "Link your TVs and phones, or manage from a computer",
                focusAt("devices"),
                arrow = true,
            ) { go("devices") { vm.screen = Screen.SYNC } }
        }
        item {
            val linked = state.sync.key.isNotEmpty()
            val names = state.sync.peers.values.joinToString(", ") { it.name }
            SwitchRow(
                "Sync with my devices",
                when {
                    !linked -> "Off. Link a TV or phone on the same Wi-Fi in Your devices"
                    !s.syncOn -> "Off. Linked with ${names.ifBlank { "another device" }}"
                    else -> "Playlists, favorites, Continue watching, profiles and settings stay the same on " +
                        names.ifBlank { "your linked devices" }
                },
                s.syncOn && linked,
                focusAt("sync"),
            ) {
                if (!linked) go("sync") { vm.screen = Screen.SYNC } else vm.updateSettings { it.copy(syncOn = !it.syncOn) }
            }
        }
        item {
            ClickRow(
                "Phone remote",
                when (state.remotes.size) {
                    0 -> "Use your phone as a remote and keyboard for this device"
                    1 -> "1 phone paired"
                    else -> "${state.remotes.size} phones paired"
                },
                focusAt("remote"),
                arrow = true,
            ) { go("remote") { vm.screen = Screen.REMOTE } }
        }
        if (tvLayout) {
            item {
                ClickRow(
                    "Remote buttons",
                    if (s.keyActions.isEmpty()) "Give your remote's buttons (the colour ones, say) a job while watching"
                    else s.keyActions.entries.joinToString(" · ") { (k, v) -> "${KeyActions.keyName(k.toIntOrNull() ?: 0)}: ${KeyActions.label(v)}" },
                    focusAt("keys"),
                ) { remoteButtonsOpen = true }
            }
        }
        // A backup file (8.28): everything that syncs, kept wherever the person likes (Files, Drive…). 9.0: a
        // password can lock it (BackupUi.kt, shared with Your devices).
        item {
            var note by remember { mutableStateOf<String?>(null) }
            val backup = rememberBackup { note = it }
            Column {
                ClickRow(
                    "Save a backup file",
                    "Playlists, favorites and settings, in one file you keep",
                    focusAt("backup"),
                    more = "Playlists with their logins, favorites, lists, where you left films, add-ons and settings. You can lock it with a password.",
                ) { backup.save() }
                ClickRow("Restore from a backup file", "Brings back what the file has; what you changed here since stays", focusAt("restore")) {
                    backup.restore()
                }
                note?.let { Text(it, fontFamily = Sans, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) }
            }
        }
        }

        SettingsPage.SUBTITLE_STYLE -> {
        item { SubtitlePreview(s.subSize, s.subColor, s.subEdge) }
        item {
            ChoiceBlock("Size", null, null, modifier = focusAt("first")) {
                ChipFlow {
                    SubtitleStyle.SIZES.forEachIndexed { i, label ->
                        TagChip(label, s.subSize == i) {
                            vm.updateSettings { it.copy(subSize = i) }
                        }
                    }
                }
            }
        }
        item {
            ChoiceBlock("Text color", null, null) {
                ChipFlow {
                    listOf("white" to "White", "yellow" to "Yellow").forEach { (key, label) ->
                        TagChip(label, s.subColor == key) { vm.updateSettings { it.copy(subColor = key) } }
                    }
                }
            }
        }
        item {
            ChoiceBlock("Background", "A dark box reads best on bright scenes; an outline hides less of the picture", null) {
                ChipFlow {
                    listOf("box" to "Dark box", "outline" to "Outline").forEach { (key, label) ->
                        TagChip(label, s.subEdge == key) { vm.updateSettings { it.copy(subEdge = key) } }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Auto captions", style = MaterialTheme.typography.titleMedium, color = Paper)
                Text(
                    "Where captions made on this device sit, and how many lines show at once. They take the same space as a channel's own captions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
        item {
            val position = CaptionLayout.position(s.autoCapsPosition)
            val lines = CaptionLayout.lines(s.autoCapsLines)
            SubtitlePreview(
                s.subSize,
                s.subColor,
                s.subEdge,
                lines = CaptionText.rollUp(CaptionLayout.SAMPLE, CaptionLayout.MAX_LINE_CHARS, lines).orEmpty().split('\n'),
                position = position,
            )
        }
        item {
            ChoiceBlock("Position", "Raised keeps them clear of news tickers along the bottom", null) {
                ChipFlow {
                    val position = CaptionLayout.position(s.autoCapsPosition)
                    CaptionLayout.POSITIONS.forEach { (key, label) ->
                        TagChip(label, position == key) { vm.updateSettings { it.copy(autoCapsPosition = key) } }
                    }
                }
            }
        }
        item {
            ChoiceBlock("Lines", null, null) {
                ChipFlow {
                    val lines = CaptionLayout.lines(s.autoCapsLines)
                    CaptionLayout.LINES.forEach { n ->
                        TagChip("$n", lines == n) { vm.updateSettings { it.copy(autoCapsLines = n) } }
                    }
                }
            }
        }
        item {
            SwitchRow(
                "In time with the speech",
                "Each word shows as it's said, not a second later",
                s.syncedCaptions,
                focusAt("inTime"),
                more = "The captions hear the sound 2 seconds before you do. From the next channel you open.",
            ) { vm.updateSettings { it.copy(syncedCaptions = !it.syncedCaptions) } }
        }
        item {
            Note(
                "Used by both video players from the next video you open. While watching, Subtitles → Caption style " +
                    "changes it on the picture as you pick.",
            )
        }
        }

        SettingsPage.MY_PLAYLISTS -> {
        // (8.93) Every playlist with what it holds, its end date and its buttons (the owner's sketch, phase 2).
        item {
            GlassButton(
                "Add a playlist",
                Icons.Filled.Add,
                (if (state.playlists.isEmpty()) focusAt("first") else Modifier).padding(vertical = 6.dp),
            ) { vm.askAddPlaylist() }
        }
        val opensFirst = (app.falak.player.data.StartPlaylist.choose(state, state.activeProfile) as? app.falak.player.data.StartPlaylist.Open)?.playlist?.id
        state.playlists.forEachIndexed { i, pl ->
            item(key = "pl:${pl.id}") {
                ManagePlaylistRow(
                    vm,
                    pl,
                    place = i,
                    count = state.playlists.size,
                    opensFirst = state.playlists.size > 1 && pl.id == opensFirst,
                    current = pl.id == p?.id,
                    headModifier = if (i == 0) focusAt("first") else Modifier,
                )
            }
        }
        // (10.8) Stremio is with the playlists: one line for every add-on.
        if (Addons.enabled && !vm.kidsActive && s.addons.isNotEmpty()) {
            item(key = "stremio") {
                LaunchedEffect(s.addons) { vm.addons.readNames(s.addons) }
                ClickRow("Stremio", stremioLine(s, vm.addons), arrow = true) { vm.openStremio() }
            }
        }
        item {
            ClickRow(
                "Add-ons and combined playlists",
                "Add an add-on, or put two playlists together as one",
                arrow = true,
            ) { vm.screen = Screen.PLAYLISTS }
        }
        }
        SettingsPage.ADDONS -> {
        item {
            LaunchedEffect(s.addons) { vm.addons.readNames(s.addons) }
            ClickRow(
                "Open Stremio",
                stremioLine(s, vm.addons),
                focusAt("first"),
                arrow = true,
            ) { vm.openStremio() }
        }
        item {
            ClickRow(
                "Add an add-on",
                "Films, series, sources and subtitles from Stremio-style add-ons, all inside Stremio.",
                focusAt("addons"),
            ) { addingAddon = true }
        }
        item {
            ClickRow("Add, switch off or remove add-ons", "On Stremio's own Add-ons page", arrow = true) { vm.openStremio(manage = true) }
        }
        }
        SettingsPage.ABOUT -> {
        item { SectionTitle("What's wrong?", first = true) }
        item {
            ClickRow("A channel stops or won't open", "Check the connection · blocked server names · buffer", focusAt(SettingsPage.CONNECTION.name), arrow = true) { openPage(SettingsPage.CONNECTION) }
        }
        item {
            ClickRow("No sound", "Some channels or films play without sound", focusAt("fixSound"), arrow = true) { fix("fixSound", SettingsPage.SOUND, "Software audio decoding") }
        }
        item {
            ClickRow("Black picture or green lines", "Play with the other video player", focusAt("fixPicture"), arrow = true) { fix("fixPicture", SettingsPage.PLAYBACK, "Video player") }
        }
        item {
            ClickRow("The TV guide is wrong or empty", "Other guides, or the calendar button while you watch the channel", focusAt("fixGuide"), arrow = true) { fix("fixGuide", SettingsPage.PLAYLISTS, "Guide sources") }
        }
        item {
            ClickRow("Sound or subtitles out of step", "Move the sound a little earlier or later", focusAt("fixStep"), arrow = true) { fix("fixStep", SettingsPage.SOUND, "Sound timing") }
        }
        item { SectionTitle("Help") }
        if (Updater.enabled) {
            item {
                ClickRow(
                    title = if (vm.updateChecking) "Checking…" else "Check for updates",
                    subtitle = "Looks for a newer version of The Player",
                    modifier = focusAt("update"),
                ) { vm.checkForUpdates(manual = true) }
            }
        }
        item {
            ClickRow("What changed in this version", "Where the big changes are", focusAt("changes")) {
                vm.changesAgain = true
                vm.navigate("HOME")
            }
        }
        // The guide to the main buttons, and what changed in this version (8.27): shown over the lists.
        item {
            ClickRow("Show the guide again", "A short walk through the main buttons", focusAt("guide")) {
                vm.updateSettings { it.copy(tourDue = true) }
                vm.navigate("HOME")
            }
        }
        // (9.7) What's new left the TV menu's default: here too (new channels, films and series, alerts).
        if (!vm.kidsActive) {
            item {
                ClickRow("What's new", "New channels, films and series in your playlists", focusAt("news"), arrow = true) {
                    go("news") { vm.screen = Screen.NOTICES }
                }
            }
        }
        item {
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            ClickRow("Privacy policy", "What the app keeps, and what it never sends", focusAt("privacy")) {
                runCatching { uri.openUri(PRIVACY_URL) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Made by Ahmed", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = Paper)
                Text("The Player ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", fontSize = 13.sp, color = Muted)
                Text(
                    "Uses ExoPlayer (Apache 2.0), LibVLC and FFmpeg (LGPL). Auto captions use sherpa-onnx (Apache 2.0) " +
                        "and, once downloaded, the Kroko-ASR speech model by Banafo (CC BY-SA 4.0).",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Faint,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "The Player doesn't include any channels or content: it plays the playlists you add. " +
                        "Your playlists and settings stay on your devices.",
                    fontSize = 13.sp, lineHeight = 19.sp,
                    color = Muted,
                )
            }
        }
        }
        }
    }

    // What the search of the settings found.
    val searchItems: LazyListScope.() -> Unit = {
        // (11.3) Not one that isn't on its page now (it opened the page with nothing lit).
        val here = SettingsSearch.Here(
            playlist = p != null, account = vm.accountReadable || vm.account != null, alarmsOff = alarmsOff,
            phone = phoneHere, updates = Updater.enabled, kids = vm.kidsActive,
        )
        val found = SettingsSearch.find(query, tv = false) { e ->
            SettingsSearch.there(e, here) && when (e.page) {
                SettingsPage.ADDONS -> Addons.enabled && !vm.kidsActive
                else -> (e.title != "Add an add-on" || Addons.enabled) &&
                    (e.title != "Ask before torrents use mobile data" || app.falak.player.torrent.Torrents.available) &&
                    (e.title != "City" || app.falak.player.data.PrayerCities.of(java.util.TimeZone.getDefault().id).isNotEmpty())
            }
        }
        if (found.isEmpty()) item(key = "settings-none") { Note("No setting found for “${query.trim()}”.") }
        items(found, key = { "f|" + it.page.name + "|" + it.title + it.wholePage }) { e ->
            ClickRow(e.title, if (e.wholePage) "Page" else "in " + e.page.title, arrow = true) {
                searchedFor = query
                searchedOn = page?.name
                foundPage = e.page.name
                fixRow = null
                vm.settingsEntry = null
                query = ""
                vm.listToTop(listName(e.page))
                if (e.wholePage) {
                    vm.settingsFocus = null
                    vm.settingsPage = e.page
                } else {
                    // A setting that shows only once another is set: that one.
                    val missing = when (e.after) {
                        "Set a PIN" -> !pinSet
                        "Kids mode" -> !s.kidsMode
                        "Pause & rewind live TV" -> s.liveBuffer != "on"
                        "Show subtitles automatically" -> s.subtitleMode == "off"
                        else -> false
                    }
                    val name = when {
                        missing -> e.after!!
                        e.title == "Set a PIN" && pinSet -> "Change or remove PIN"
                        // (11.3) It is on the Prayer times page: that row.
                        e.title == "City" -> "Prayer times"
                        else -> e.title
                    }
                    val target = SettingsTarget(e.page, FOUND + name, name)
                    vm.openSettingsAt(target)
                }
            }
        }
    }

    val shell = LocalShell.current
    CompositionLocalProvider(LocalSettingFinder provides finder) {
    if (tvLayout) {
        // (10.5) TV: the pages as tiles; a page across the screen with its name and Back above it.
        Column(Modifier.fillMaxSize().padding(horizontal = if (shell == ShellMode.TOP) TV_SAFE_SIDE - 4.dp else if (shell == ShellMode.RAIL) 28.dp else pageMargin())) {
            if (page == null) {
                Text(
                    "Settings",
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    color = Paper,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 14.dp),
                )
                HubTiles(hubEntries, { key -> hubAt(key) }) { openPage(it) }
            } else {
                key(page) {
                    LazyColumn(
                        Modifier.fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth(),
                        state = pageList,
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        item {
                            Box(Modifier.padding(horizontal = 4.dp)) {
                                PageHeader(if (page.parent != null) page.title else "Settings  ›  ${page.title}", onBack = back)
                            }
                        }
                        pageItems(page)
                    }
                }
            }
        }
    } else if (twoPane) {
        // (12.0) A tablet on its side: the pages at the left with their search, the open one at the right.
        Row(Modifier.fillMaxSize().padding(horizontal = pageMargin())) {
            LazyColumn(Modifier.width(330.dp).fillMaxHeight(), contentPadding = PaddingValues(bottom = 32.dp)) {
                item(key = "settings-head") { Box(Modifier.padding(horizontal = 4.dp)) { PageHeader("Settings", onBack = { if (query.isNotEmpty()) query = "" else vm.closePage() }, search = false) } }
                item(key = "settings-search") { SettingsSearchBox(query) { query = it; vm.listToTop(listName(page) + "?") } }
                hubItems()
            }
            Spacer(Modifier.width(20.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
            Spacer(Modifier.width(24.dp))
            Box(Modifier.weight(1f).fillMaxHeight().onFocusChanged { panelFocused = it.hasFocus }) {
                key(page) {
                    val shown = page ?: SettingsPage.PLAYLISTS
                    LazyColumn(
                        Modifier.fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth(),
                        state = pageList,
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        item {
                            if (query.isBlank() && shown.parent != null) {
                                Box(Modifier.padding(horizontal = 4.dp)) { PageHeader(shown.title, onBack = back, search = false) }
                            } else {
                                Text(
                                    if (query.isBlank()) shown.title else "Search",
                                    fontFamily = Serif,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 24.sp,
                                    color = Paper,
                                    modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp),
                                )
                            }
                        }
                        if (query.isBlank()) pageItems(shown) else searchItems()
                    }
                }
            }
        }
    } else {
        key(page) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                state = pageList,
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                // (10.7) The search of the settings on every page of them, in the place of the search of everything.
                item(key = "settings-head") { Box(Modifier.padding(horizontal = 4.dp)) { PageHeader(page?.title ?: "Settings", onBack = { if (query.isNotEmpty()) query = "" else back() }, search = false) } }
                item(key = "settings-search") { SettingsSearchBox(query) { query = it; vm.listToTop(listName(page) + "?") } }
                if (query.isBlank()) {
                    if (page == null) hubItems() else pageItems(page)
                } else {
                    searchItems()
                }
            }
        }
    }

    }

    pendingAction?.let { action ->
        PinDialog(
            title = "Enter PIN",
            onDismiss = { pendingAction = null },
            onSubmit = { pin ->
                val ok = vm.tryUnlock(pin)
                if (ok) {
                    pendingAction = null
                    action()
                }
                ok
            },
        )
    }

    if (addAlertWord) {
        AlertWordDialog(onDismiss = { addAlertWord = false }) { w -> if (!vm.hasAlertWord(w)) vm.toggleAlertWord(w) }
    }
    if (connectionCheck) {
        ConnectionCheckDialog(vm, state, p) { connectionCheck = false }
    }
    if (serviceReport && p != null) {
        ServiceReportDialog(p) { serviceReport = false }
    }
    if (addingAddon) {
        AddAddonDialog(
            vm.addons,
            already = s.addons,
            onAdd = { a ->
                vm.addAddon(a)
                addingAddon = false
            },
            onDismiss = { addingAddon = false },
        )
    }
    if (removeSpeech) {
        val context = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { removeSpeech = false },
            title = { Text("Remove the speech model?") },
            text = { Text("Auto captions stop until it's downloaded again (${app.falak.player.player.SpeechModel.SIZE_LABEL}).") },
            confirmButton = {
                TextButton(onClick = {
                    removeSpeech = false
                    app.falak.player.player.SpeechModel.remove(context)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removeSpeech = false }) { Text("Cancel") } },
        )
    }
    if (editSubs) {
        var key by remember { mutableStateOf(s.osApiKey) }
        var user by remember { mutableStateOf(s.osUser) }
        var pass by remember { mutableStateOf(s.osPass) }
        AlertDialog(
            onDismissRequest = { editSubs = false },
            title = { Text("Online subtitles") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Create a free account at opensubtitles.com, then open your profile → API consumers → " +
                            "create a consumer to get an API key. The Player searches it when a movie or episode has no subtitles " +
                            "(player → CC → Find subtitles online).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(key, { key = it.trim() }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(user, { user = it.trim() }, label = { Text("Username (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        pass, { pass = it }, label = { Text("Password (optional)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateSettings { it.copy(osApiKey = key, osUser = user, osPass = pass) }
                    editSubs = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editSubs = false }) { Text("Cancel") } },
        )
    }

    if (guideSources && p != null) {
        GuideSourcesDialog(vm, p, s.guideOverrides[p.id].orEmpty().size) { guideSources = false }
    }


    if (guideShift && p != null) {
        AlertDialog(
            onDismissRequest = { guideShift = false },
            title = { Text("Guide time correction") },
            text = {
                Column {
                    Text(
                        "If every programme in the guide starts too early or too late, move the whole guide.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.shiftGuide(-30) }) { Text("− 30 min") }
                        Text(
                            formatShift(p.epgShiftMinutes),
                            style = MaterialTheme.typography.titleMedium,
                            color = Paper,
                            modifier = Modifier.widthIn(min = 72.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        TextButton(onClick = { vm.shiftGuide(30) }) { Text("+ 30 min") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { guideShift = false }) { Text("Done") } },
            dismissButton = if (p.epgShiftMinutes != 0) {
                { TextButton(onClick = { vm.shiftGuide(-p.epgShiftMinutes) }) { Text("Reset") } }
            } else {
                null
            },
        )
    }

    if (homeRowsOpen) HomeRowsDialog(vm, state) { homeRowsOpen = false }
    if (remoteButtonsOpen) RemoteButtonsDialog(vm, state) { remoteButtonsOpen = false }

    if (editPin) {
        EditPinDialog(
            hasPin = pinSet,
            onDismiss = { editPin = false; kidsAfterPin = false },
            onSave = { newPin ->
                vm.updateSettings { it.copy(pin = newPin) }
                vm.unlocked = newPin.isNotEmpty()
                editPin = false
                if (newPin.isEmpty()) {
                    // No PIN, no lock: kids mode can't stay on without one.
                    vm.setKidsMode(false)
                } else if (kidsAfterPin) {
                    vm.setKidsMode(true)
                }
                kidsAfterPin = false
            },
        )
    }
}

@Composable
internal fun SectionTitle(text: String, first: Boolean = false) {
    Box(Modifier.padding(start = 4.dp, top = if (first) 10.dp else 26.dp, bottom = 6.dp)) { Kicker(text) }
}

/** A short line in place of settings that need a playlist open. */
@Composable
internal fun Note(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 19.sp, color = Muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
}

/**
 * A still "video" with subtitles in the chosen look, sized as the player would: [lines] of them,
 * at [position] (auto captions' places; the stream's own subtitles are at the bottom).
 */
@Composable
private fun SubtitlePreview(
    step: Int,
    color: String,
    edge: String,
    lines: List<String> = listOf(CaptionLayout.STREAM_SAMPLE),
    position: String = "bottom",
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .padding(horizontal = 4.dp, vertical = 8.dp)
            // (10.5) The limit first: after fillMaxWidth it couldn't narrow it (a TV's page across the screen).
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        androidx.compose.ui.graphics.Color(0xFF1D3B5C),
                        androidx.compose.ui.graphics.Color(0xFF7C5A6E),
                        androidx.compose.ui.graphics.Color(0xFFE2A66B),
                    ),
                ),
            ),
    ) {
        // A low sun and a horizon, so the text is seen against light and dark.
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawCircle(androidx.compose.ui.graphics.Color(0xFFFFE3B0), radius = size.minDimension * 0.16f, center = androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.62f))
            drawRect(
                androidx.compose.ui.graphics.Color(0xFF241A22),
                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.7f),
                size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.3f),
            )
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // The players draw subtitles at about 1/19 of the picture height.
            val textSize = (maxHeight.value * 0.0533f * SubtitleStyle.scale(step)).coerceAtLeast(9f).sp
            val fg = androidx.compose.ui.graphics.Color(SubtitleStyle.textColor(color))
            val base = androidx.compose.ui.text.TextStyle(fontSize = textSize, lineHeight = textSize * 1.25f, fontWeight = FontWeight.Medium)
            val place = when (CaptionLayout.position(position)) {
                "top" -> Modifier.align(Alignment.TopCenter).padding(top = maxHeight * CaptionLayout.TOP_LINE)
                "raised" -> Modifier.align(Alignment.BottomCenter).padding(bottom = maxHeight * (1f - CaptionLayout.RAISED_LINE))
                else -> Modifier.align(Alignment.BottomCenter).padding(bottom = maxHeight * 0.08f)
            }
            Column(place, horizontalAlignment = Alignment.CenterHorizontally) {
                for (line in lines) {
                    Box {
                        if (edge == "outline") {
                            Text(
                                line,
                                style = base.copy(
                                    color = androidx.compose.ui.graphics.Color.Black,
                                    drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = textSize.value * 0.35f, join = androidx.compose.ui.graphics.StrokeJoin.Round),
                                ),
                            )
                            Text(line, style = base.copy(color = fg))
                        } else {
                            Text(
                                line,
                                style = base.copy(color = fg),
                                // As it comes, the player's own solid band; a chosen look, the 70 % band.
                                modifier = Modifier
                                    .background(if (SubtitleStyle.isDefault(step, color, edge)) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color(SubtitleStyle.BOX))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Space and a hairline between the groups of the Settings list. */
@Composable
private fun HubGap() {
    // (TV, 8.49: tighter, so the whole list fits the screen.)
    val gap = if (isTv()) 3.dp else 8.dp
    Column {
        Spacer(Modifier.height(gap))
        Rule(Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.height(gap))
    }
}

/** One page of Settings in its list: an icon, the name, what's set now, and an arrow. */
@Composable
private fun HubRow(
    icon: @Composable () -> Unit,
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    /** TV: the page shown beside the list. */
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    if (isTv()) {
        // TV (8.49, the owner: the list looked awkward): one line per page, all eight in view without
        // scrolling; the page shown is lit glass (11.4), nothing moves when it changes, and
        // there is no arrow (the page is already beside it). What's set shows on the page itself.
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier
                .fillMaxWidth()
                .height(40.dp)
                .focusRing(shape)
                .clip(shape)
                .pickedLine(selected, shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(12.dp))
            Text(
                title,
                fontFamily = Sans,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .pickedLine(selected, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = if (selected) 8.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ink3), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Faint)
    }
}

@Composable
private fun HubIcon(painter: Painter) {
    Icon(painter, contentDescription = null, tint = Paper, modifier = Modifier.size(21.dp))
}

/** Appearance: a circle half light, half dark. */
@Composable
private fun ThemeGlyph(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val stroke = 1.6.dp.toPx()
        val r = size.minDimension / 2 - stroke / 2
        drawCircle(color, r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawArc(
            color,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = androidx.compose.ui.geometry.Offset(center.x - r, center.y - r),
            size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
        )
    }
}

/** Devices: the outline of a phone. */
@Composable
private fun PhoneGlyph(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width * 0.58f
        val h = size.height * 0.94f
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        drawRoundRect(
            color,
            topLeft = androidx.compose.ui.geometry.Offset(left + stroke / 2, top + stroke / 2),
            size = androidx.compose.ui.geometry.Size(w - stroke, h - stroke),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        val y = top + h - 3.6.dp.toPx()
        drawLine(
            color,
            androidx.compose.ui.geometry.Offset(center.x - 2.dp.toPx(), y),
            androidx.compose.ui.geometry.Offset(center.x + 2.dp.toPx(), y),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** A theme to pick: a small preview (both halves for Automatic) and its name. */
/** One accent colour to pick: a round swatch, ticked when it's the one (its name is read out). */
@Composable
private fun AccentDot(a: Accent, dark: Boolean, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(
        Modifier
            .size(40.dp)
            .focusRing(shape)
            .clip(shape)
            .background(if (dark) a.dark else a.light)
            .border(if (selected) 3.dp else 0.dp, if (selected) Paper else Color.Transparent, shape)
            .clickable(onClickLabel = a.name, onClick = onClick)
            .semantics { contentDescription = a.name + if (selected) ", chosen" else "" },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Text("✓", fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, palettes: List<Palette>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .focusRing(shape)
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Paper else Hairline, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(8.dp))) {
            palettes.forEach { p ->
                Box(Modifier.weight(1f).fillMaxHeight().background(p.ink).padding(8.dp)) {
                    Text("Aa", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (palettes.size > 1) 15.sp.atMost(1.1f) else 18.sp.atMost(1.2f), color = p.paper, maxLines = 1, softWrap = false)
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(8.dp)
                            .background(p.signal, androidx.compose.foundation.shape.CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            fontFamily = Sans,
            // (10.2) A 320 dp phone cut "Automatic" to "Automati".
            fontSize = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) 11.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Paper else Muted,
            maxLines = 1,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/**
 * A guide time difference in words. [earlier] phrases a needed correction (+60 → "1 h earlier",
 * the source shows shows an hour early); otherwise an applied one (+60 → "1 h later").
 */
private fun shiftWords(minutes: Int, earlier: Boolean): String {
    val a = kotlin.math.abs(minutes)
    val amount = if (a % 60 == 0) "${a / 60} h" else if (a > 60) "${a / 60} h ${a % 60} min" else "$a min"
    return when {
        earlier -> amount + if (minutes > 0) " earlier" else " later"
        else -> amount + if (minutes > 0) " later" else " earlier"
    }
}

/** "17:46" or "5:46 PM" for minutes after midnight, following the device's clock setting. */
private fun minuteLabel(context: android.content.Context, minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (android.text.format.DateFormat.is24HourFormat(context)) String.format(java.util.Locale.US, "%02d:%02d", h, m)
    else String.format(java.util.Locale.US, "%d:%02d %s", (h + 11) % 12 + 1, m, if (h < 12) "AM" else "PM")
}


/** Which video player to use; Automatic shows what it picked for this TV and why. */
@Composable
private fun PlayerChoice(vm: LibraryViewModel, current: String, firstChip: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val advice by androidx.compose.runtime.produceState<app.falak.player.player.EngineAdvice?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            app.falak.player.player.EngineAdvisor.advise(context)
        }
    }
    val selected = app.falak.player.player.Engine.of(current)
    // (10.5) The remote's first stop is the setting's line, not its first chip.
    ChoiceBlock("Video player", modifier = firstChip, short = when {
                selected == null -> advice?.let { "Automatic: ${it.engine.label}. ${it.reason}" } ?: "Automatic: checking this TV…"
                selected == app.falak.player.player.Engine.EXTERNAL -> "Channels and films open in another player app you choose."
                selected == app.falak.player.player.Engine.VLC -> "VLC plays almost any stream and shows teletext subtitles."
                selected == app.falak.player.player.Engine.EXO_SOFT -> "Software decoding: use it if the picture freezes or shows green blocks."
                else -> "Hardware decoding: smooth and light on the TV."
            }) {
        ChipFlow {
            TagChip("Automatic", selected == null) { vm.updateSettings { it.copy(player = "auto") } }
            listOf(
                app.falak.player.player.Engine.EXO,
                app.falak.player.player.Engine.EXO_SOFT,
                app.falak.player.player.Engine.VLC,
                app.falak.player.player.Engine.EXTERNAL,
            ).forEach { e ->
                TagChip(e.short, selected == e) { vm.updateSettings { it.copy(player = e.key) } }
            }
        }
        // (10.5) Not on a TV setting's line (only what is picked shows there); in the panel, under the choices.
        if (LocalChoiceMode.current != ChoiceMode.SUMMARY) {
            advice?.let {
                Spacer(Modifier.height(6.dp))
                Text(it.device, fontSize = 11.sp, lineHeight = 15.sp, color = Faint, modifier = Modifier.padding(horizontal = 10.dp))
            }
            Text(
                "In the player, the ExoPlayer / VLC button switches player for the channel you're watching.",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = Faint,
                modifier = Modifier.padding(top = 6.dp, start = 10.dp, end = 10.dp),
            )
        }
    }
}

/** "3 h ago", "2 days ago". */
internal fun ageText(at: Long): String {
    val mins = (System.currentTimeMillis() - at) / 60_000
    return when {
        mins < 2 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 48 * 60 -> "${mins / 60} h ago"
        else -> "${mins / (24 * 60)} days ago"
    }
}

private fun formatShift(minutes: Int): String {
    if (minutes == 0) return "Off"
    val sign = if (minutes > 0) "+" else "−"
    val m = kotlin.math.abs(minutes)
    return if (m % 60 == 0) "$sign${m / 60}h" else "$sign${m / 60}h${m % 60}"
}

/**
 * Where the guide comes from, and what each source really adds: how many of your channels it
 * covers and how many of those no earlier source had. Sources that add nothing can go.
 */
@Composable
private fun GuideSourcesDialog(vm: LibraryViewModel, p: app.falak.player.data.Playlist, handPicked: Int, onDismiss: () -> Unit) {
    val stats by vm.guideStats.collectAsStateWithLifecycle()
    var custom by remember { mutableStateOf("") }
    val extras = p.extraEpg.distinct()
    val suggestions = vm.guideSuggestions.filter { it.source.url !in extras && stats.none { s -> s.auto && s.url == it.source.url } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guide sources") },
        text = {
            Column(Modifier.heightIn(max = windowRoom(460.dp)).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (vm.guideStatus.isNotEmpty()) {
                    Text(vm.guideStatus, style = MaterialTheme.typography.bodySmall, color = Muted)
                    Spacer(Modifier.height(10.dp))
                }
                // The provider's own guide first, then the extra ones in the order they are used.
                val rows = if (stats.isNotEmpty()) {
                    stats
                } else {
                    listOf(app.falak.player.data.GuideSourceStat("", "Your provider's guide", true, -1, -1, true)) +
                        extras.map { app.falak.player.data.GuideSourceStat(it, guideSourceName(it), false, -1, -1, true) }
                }
                rows.forEach { st ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(st.label, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val (detail, weak) = when {
                                !st.ok -> "Couldn't be downloaded last time" to true
                                st.matched < 0 -> "Not loaded yet" to false
                                st.provider -> "Covers ${st.matched} of your channels" to (st.matched == 0)
                                st.added == 0 -> "Covers ${st.matched}, adds nothing new" to true
                                else -> "Covers ${st.matched} · adds ${st.added} the others miss" to false
                            }
                            Text(detail, fontSize = 12.sp, color = if (weak) Signal else Faint)
                            if (st.auto) Text("Added by the app for channels without a guide", fontSize = 12.sp, color = Faint)
                            // Checked against the guide before it, channel by channel (see GuideCheck).
                            val against = st.against.ifBlank { "the other guides" }
                            when {
                                st.suggestShift != 0 -> Text(
                                    "Its times are ${shiftWords(st.suggestShift, earlier = true)} than $against on " +
                                        "${st.shiftVotes} of ${st.compared} shared channels.",
                                    fontSize = 12.sp, lineHeight = 17.sp,
                                    color = Signal,
                                )
                                st.compared > 0 -> Text(
                                    "Matches $against on ${st.agree} of ${st.compared} shared channels" +
                                        if (st.applied != 0) " (times moved ${shiftWords(st.applied, earlier = false)})" else "",
                                    fontSize = 12.sp, lineHeight = 17.sp,
                                    color = Faint,
                                )
                                st.applied != 0 -> Text("Times moved ${shiftWords(st.applied, earlier = false)}", fontSize = 12.sp, color = Faint)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (st.suggestShift != 0 && st.url.isNotEmpty()) {
                                TextButton(onClick = { vm.setGuideSourceShift(st.url, st.applied + st.suggestShift) }) { Text("Fix times") }
                            } else if (st.applied != 0 && st.url.isNotEmpty()) {
                                TextButton(onClick = { vm.setGuideSourceShift(st.url, 0) }) { Text("Undo") }
                            }
                            if (!st.provider && !st.auto && st.url.isNotEmpty()) {
                                TextButton(onClick = { vm.removeGuideSource(st.url) }) { Text("Remove") }
                            }
                        }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Free guides that match your channels", style = MaterialTheme.typography.bodySmall, color = Muted)
                    suggestions.forEach { sug ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sug.source.name, fontSize = 15.sp, color = Paper)
                                Text("about ${sug.channels} of your channels", fontSize = 12.sp, color = Faint)
                            }
                            TextButton(onClick = { vm.addGuideSources(listOf(sug.source.url)) }) { Text("Add") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    label = { Text("Or paste a guide link (XMLTV)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        TextButton(enabled = custom.trim().startsWith("http"), onClick = {
                            vm.addGuideSources(listOf(custom.trim()))
                            custom = ""
                        }) { Text("Add") }
                    },
                )
                if (handPicked > 0) {
                    TextButton(onClick = {
                        vm.updateSettings { it.copy(guideOverrides = it.guideOverrides - p.id) }
                        vm.loadGuide(force = true)
                    }) { Text("Undo $handPicked hand-picked guide" + if (handPicked == 1) "" else "s") }
                }
                Text(
                    "Wrong guide on one channel? Long-press it in the list and choose Fix TV guide.",
                    fontSize = 12.sp, lineHeight = 17.sp,
                    color = Faint,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !vm.guideLoading, onClick = { vm.loadGuide(force = true) }) {
                Text(if (vm.guideLoading) "Loading…" else "Reload guide")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private val LANGUAGES = listOf(
    "" to "This device's language", "ar" to "Arabic", "en" to "English", "fr" to "French", "hi" to "Hindi",
    "ur" to "Urdu", "es" to "Spanish", "tr" to "Turkish", "de" to "German", "it" to "Italian",
    "pt" to "Portuguese", "ru" to "Russian", "fa" to "Persian", "ml" to "Malayalam", "ta" to "Tamil",
)

/** A language setting: one row with the language chosen; OK or a tap opens the languages (10.7: as every other choice). */
@Composable
private fun LanguageRow(title: String, subtitle: String?, selected: String, onSelect: (String) -> Unit) {
    ChoiceBlock(title, subtitle, value = LANGUAGES.firstOrNull { it.first == selected }?.second ?: "Default") {
        ChipFlow {
            LANGUAGES.forEach { (code, label) -> TagChip(label, code == selected) { onSelect(code) } }
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    more: String? = null,
    /** (10.7) A picture before the name (Player buttons). */
    icon: Painter? = null,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        settingRow(title).then(modifier).fillMaxWidth().phoneLine().reachOut().onFocusChanged { focused = it.isFocused }.focusRing(shape).clip(shape).clickable(onClick = onToggle)
            .padding(vertical = 10.dp, horizontal = rowInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (checked) Paper else Faint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
            SettingWords(subtitle, more, focused)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                checkedTrackColor = Signal,
                checkedBorderColor = Signal,
                uncheckedThumbColor = Muted,
                uncheckedTrackColor = Ink3,
                uncheckedBorderColor = Faint,
            ),
        )
    }
}

/**
 * (8.98, the owner: shorter words under the settings) A setting's [short] line, and its details ([more]) only when
 * asked: on a TV once the remote rests on the setting ([focused], `MORE_REST_MS`), on a phone with "More" under it.
 */
@Composable
private fun SettingWords(short: String?, more: String?, focused: Boolean) {
    val tv = isTv()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var open by remember { mutableStateOf(false) }
    if (!tv && more != null) {
        // (10.7, the owner: a phone's Settings pages were six screens long) one line under the name, "More" at its end.
        val opens = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = !open }.padding(vertical = 3.dp)
        if (open) {
            Column(opens) {
                if (short != null) Text(short, style = MaterialTheme.typography.bodySmall, color = quiet)
                Text(more, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 4.dp))
                Text("Less", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Signal, modifier = Modifier.padding(top = 4.dp))
            }
        } else {
            Row(opens, verticalAlignment = Alignment.CenterVertically) {
                if (short != null) {
                    Text(
                        short,
                        style = MaterialTheme.typography.bodySmall,
                        color = quiet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    )
                }
                Text("More", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Signal, maxLines = 1, softWrap = false)
            }
        }
        return
    }
    if (short != null) Text(short, style = MaterialTheme.typography.bodySmall, color = quiet)
    if (more == null) return
    LaunchedEffect(focused) {
        if (!focused) {
            open = false
        } else {
            delay(MORE_REST_MS)
            open = true
        }
    }
    if (open) {
        Text(
            more,
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * (10.7) The setting a search result opened: what its row adds to be found, brought into view and lit ([find]: by the
 * row's name). Null outside Settings.
 */
private val LocalSettingFinder = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Modifier)?> { null }

@Composable
private fun settingRow(title: String): Modifier =
    // (10.9) TV: back from a page of its own (Recordings, Stremio, What's new…), the remote is on this row again.
    (LocalSettingFinder.current?.invoke(title) ?: Modifier).then(Modifier.comeBackHere(null, "set:$title"))

/**
 * (12.6) TV: the lit outline reaches past the words on both sides (they touched it), and the words stay in line with the
 * page's other words. With [rowInset] inside it.
 */
@Composable
private fun Modifier.reachOut(): Modifier = if (!isTv()) this else layout { measurable, c ->
    val by = REACH.roundToPx()
    val wide = c.maxWidth + by * 2
    val p = measurable.measure(c.copy(minWidth = wide, maxWidth = wide))
    layout(c.maxWidth, p.height) { p.place(-by, 0) }
}

@Composable
private fun rowInset(): androidx.compose.ui.unit.Dp = if (isTv()) REACH + 4.dp else 4.dp

private val REACH = 8.dp

/** (10.7) Phones: a hairline under each setting, so one-line rows read apart. */
@Composable
private fun Modifier.phoneLine(): Modifier {
    if (isTv()) return this
    val line = Hairline
    return drawBehind {
        val y = size.height - 0.5.dp.toPx()
        val side = 4.dp.toPx()
        drawLine(line, androidx.compose.ui.geometry.Offset(side, y), androidx.compose.ui.geometry.Offset(size.width - side, y), 1.dp.toPx())
    }
}

/** How long the remote rests on a setting before its details show (moving along the list shows none). */
private const val MORE_REST_MS = 350L

/**
 * (8.98) A setting with choices: one line, its name on the left and what is picked on the right; OK or a tap opens the
 * choices, in a panel on the right on a TV (10.5, the owner: Settings easier on the TV: no more moving sideways along
 * rows of chips), in a sheet from the bottom on a phone (10.7: its pages were six screens long). On a TV [short] shows
 * under the name and [more] once the remote rests on it; a phone shows both in the sheet.
 */
@Composable
internal fun ChoiceBlock(
    title: String,
    short: String?,
    more: String? = null,
    modifier: Modifier = Modifier,
    /** The choices close once something is picked (false: several can be picked, or steps). */
    oneAnswer: Boolean = true,
    /** What the line says at its right; null: the names of the chips picked. */
    value: String? = null,
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val tv = isTv()
    var open by remember { mutableStateOf(choicePanelForTest == title) }
    val shape = RoundedCornerShape(8.dp)
    Row(
        settingRow(title).then(modifier).fillMaxWidth().phoneLine().reachOut().onFocusChanged { focused = it.isFocused }.focusRing(shape).clip(shape).clickable { open = true }
            .padding(vertical = if (tv) 10.dp else 15.dp, horizontal = rowInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
            if (tv) SettingWords(short, more, focused)
        }
        Spacer(Modifier.width(16.dp))
        // (10.7: a row, so a second name beside the first ("Until", "Late") no longer sits on it.)
        Row(
            Modifier.widthIn(max = if (tv) 320.dp else 190.dp).clipToBounds(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (value != null) {
                Text(value, color = if (tv) Paper else Muted, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                CompositionLocalProvider(LocalChoiceMode provides ChoiceMode.SUMMARY) { content() }
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Faint, modifier = Modifier.padding(start = 6.dp))
    }
    if (!open) return
    if (tv) {
        ChoicePanel(title, short, oneAnswer, onClose = { open = false }, content = content)
    } else {
        ChoiceSheet(title, listOfNotNull(short, more).joinToString("\n"), oneAnswer, onClose = { open = false }, content = content)
    }
}

/**
 * A setting picked by its picture (Theme, Colour, Look): on a TV the pictures stand under its name; on a phone (10.7) it
 * is one line like the others, the pictures in its sheet.
 */
@Composable
private fun PictureChoice(title: String, value: String, words: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!isTv()) {
        ChoiceBlock(title, words, modifier = modifier, oneAnswer = false, value = value) {
            CompositionLocalProvider(LocalChoiceMode provides ChoiceMode.NORMAL) {
                Box(Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) { content() }
            }
        }
        return
    }
    Column(modifier.padding(start = 4.dp, end = 4.dp, top = 9.dp, bottom = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
        Text(words, style = MaterialTheme.typography.bodySmall, color = Muted)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** (10.7) Phones: a setting's choices in a sheet from the bottom; a tap beside it, Back or a pull down closes it. */
@Composable
internal fun ChoiceSheet(title: String, words: String, oneAnswer: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val up = remember { Animatable(0f) }
        LaunchedEffect(Unit) { up.animateTo(1f, androidx.compose.animation.core.tween(180)) }
        var pulled by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        val far = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
        val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.88f
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = tall)
                    .graphicsLayer { translationY = (1f - up.value) * size.height + pulled }
                    .pageWindow(shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { if (pulled > far) onClose() else pulled = 0f },
                            onDragCancel = { pulled = 0f },
                        ) { _, by -> pulled = (pulled + by).coerceAtLeast(0f) }
                    },
                ) {
                    Box(
                        Modifier.padding(top = 10.dp, bottom = 12.dp).align(Alignment.CenterHorizontally)
                            .size(width = 38.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(Faint),
                    )
                    Text(title, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Paper, modifier = Modifier.padding(horizontal = 10.dp))
                    if (words.isNotEmpty()) {
                        Text(words, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = Muted, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(
                        LocalChoiceMode provides ChoiceMode.PANEL,
                        LocalChoicePicked provides if (oneAnswer) onClose else null,
                    ) { content() }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** (12.0) The end of a page: what few people need, shown in place. [names]: a few of them. */
@Composable
private fun MoreRow(open: Boolean, names: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.fillMaxWidth().padding(top = 10.dp).reachOut().focusRing(shape).clip(shape).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = rowInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (open) "Fewer settings" else "More settings", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Paper)
            if (!open) Text(names, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = Faint)
    }
}

/** (10.7) Settings → Watching → Player buttons: a switch per button, how the row looks, and the default. */
private fun LazyListScope.playerButtonsPage(vm: LibraryViewModel, off: List<String>, tv: Boolean, tablet: Boolean, first: Modifier) {
    item(key = "look") {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
            Text(
                "Turn off the buttons you don't use. A button shows only where it works: Record on live channels, Episodes on a series.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Spacer(Modifier.height(10.dp))
            PlayerButtonsLook(off, tv, tablet)
        }
    }
    PlayerButtons.groups(tv, tablet).forEachIndexed { g, (heading, buttons) ->
        item(key = "h$g") { SectionTitle(heading, first = g == 0) }
        items(buttons.size, key = { "b$g|" + buttons[it].key }) { i ->
            val b = buttons[i]
            SwitchRow(
                b.name,
                b.where.ifEmpty { null },
                b.key !in off,
                if (g == 0 && i == 0) first else Modifier,
                icon = painterResource(playerButtonIcon(b.key, tv)),
            ) { vm.updateSettings { it.copy(playerButtonsOff = PlayerButtons.toggled(it.playerButtonsOff, b.key)) } }
        }
    }
    item(key = "default") {
        Spacer(Modifier.height(10.dp))
        ClickRow("Default buttons", if (off.isEmpty()) "Every button is shown" else "Shows them all again") {
            vm.updateSettings { it.copy(playerButtonsOff = emptyList()) }
        }
    }
}

/** The player's buttons as they will look: the ones left on, in their order (Pause always). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PlayerButtonsLook(off: List<String>, tv: Boolean, tablet: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xFF0B0A09)).border(1.dp, Hairline, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("HOW THE PLAYER LOOKS", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.sp, color = Color(0xFF8C857B))
        val groups = PlayerButtons.groups(tv, tablet).filter { g -> g.second.none { it.key == PlayerButtons.LAST } }
        // A phone's top row stands above the one under the seek bar.
        val rows = if (tv || tablet) listOf(groups.flatMap { it.second }) else groups.map { it.second }.reversed()
        rows.forEachIndexed { r, buttons ->
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if ((tv || tablet) && r == 0) ButtonLook(R.drawable.exo_styled_controls_pause)
                buttons.filter { it.key !in off }.forEach { ButtonLook(playerButtonIcon(it.key, tv)) }
            }
        }
    }
}

@Composable
private fun ButtonLook(icon: Int) {
    Box(
        Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x26F3EEE6)),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp)) }
}

private fun playerButtonIcon(key: String, tv: Boolean): Int = when (key) {
    PlayerButtons.CHANNELS -> R.drawable.ic_pl_channels
    PlayerButtons.SUBTITLES -> R.drawable.ic_pl_subtitles
    PlayerButtons.AUDIO -> R.drawable.ic_pl_audio
    PlayerButtons.RESTART -> R.drawable.ic_pl_restart
    PlayerButtons.EPISODES -> R.drawable.ic_pl_episodes
    PlayerButtons.NEXT -> R.drawable.exo_styled_controls_next
    PlayerButtons.RECORD -> R.drawable.ic_pl_record
    PlayerButtons.TWO -> R.drawable.ic_pl_two
    PlayerButtons.GUIDE -> R.drawable.ic_pl_guide_fix
    PlayerButtons.LAST -> R.drawable.ic_nav_recent
    PlayerButtons.HOP -> R.drawable.ic_pl_hop
    PlayerButtons.LIVE -> R.drawable.ic_pl_live
    PlayerButtons.FAVORITE -> R.drawable.ic_pl_star_outline
    PlayerButtons.SEARCH -> R.drawable.ic_nav_search
    PlayerButtons.HANDOFF -> if (tv) R.drawable.ic_pl_phone else R.drawable.ic_pl_tv
    PlayerButtons.SPEED -> R.drawable.ic_pl_speed
    PlayerButtons.SIZE -> R.drawable.ic_pl_fit
    PlayerButtons.SLEEP -> R.drawable.ic_pl_sleep
    PlayerButtons.HOME -> R.drawable.ic_pl_home
    PlayerButtons.CAST -> R.drawable.ic_pl_cast
    PlayerButtons.LOCK -> R.drawable.ic_pl_lock
    else -> R.drawable.ic_pl_player
}

/** (10.7) Phones: the box that searches the settings. */
@Composable
private fun SettingsSearchBox(query: String, onQuery: (String) -> Unit) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp).panel(RoundedCornerShape(50)).padding(start = 14.dp, end = 4.dp).height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_nav_search), contentDescription = null, tint = Faint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Search settings", color = Faint, fontFamily = Sans, fontSize = 14.sp, maxLines = 1)
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                textStyle = androidx.compose.ui.text.TextStyle(color = Paper, fontFamily = Sans, fontSize = 14.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Signal),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = Muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Screen tests: what is typed in a phone's search of the settings. */
internal var settingsQueryForTest: String? = null

/** The provider report card in full: the week's figures, the slow times, the channels that didn't play. */
@Composable
internal fun ServiceReportDialog(p: app.falak.player.data.Playlist, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    val s = remember(p.id, round) {
        app.falak.player.data.ServiceReport.summary(app.falak.player.data.ServiceLogStore.read(context.filesDir, p.id), System.currentTimeMillis())
    }
    val is24 = remember(context) { android.text.format.DateFormat.is24HourFormat(context) }
    val hour: (Int) -> String = { h ->
        if (is24) String.format(java.util.Locale.US, "%02d:00", h) else "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"
    }
    val r = app.falak.player.data.ServiceReport
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Service report") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${p.name} · live TV on this device over the last ${r.DAYS} days. Worked out here from what you watched; nothing is sent anywhere.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                s.verdict?.let { v ->
                    Text(
                        v.label,
                        fontFamily = Serif,
                        fontSize = 24.sp,
                        color = when (v) {
                            app.falak.player.data.ServiceReport.Verdict.GOOD -> Color(0xFF5FB97A)
                            app.falak.player.data.ServiceReport.Verdict.FAIR -> Amber
                            app.falak.player.data.ServiceReport.Verdict.POOR -> Signal
                        },
                    )
                }
                ReportLine("Watched", if (s.watchedMs > 0) r.duration(s.watchedMs) else "Nothing yet")
                ReportLine(
                    "Channels start in",
                    s.averageStartMs?.let { "${r.seconds(it)} on average (${s.starts} starts)" } ?: "Not enough channels started yet",
                )
                ReportLine(
                    "Buffering",
                    s.stallsPerHour?.let { "${r.rate(it)} stops an hour watched" } ?: "Not enough watched yet",
                )
                ReportLine(
                    "Slow times",
                    if (s.slowHours.isEmpty()) {
                        if (s.stallsPerHour == null) "Not enough watched yet" else "None stand out"
                    } else {
                        s.slowHours.joinToString(", ") { r.hoursLabel(it, hour) } +
                            (s.slowFactor?.let { f -> " (${r.rate(f)}× more buffering)" } ?: "")
                    },
                )
                ReportLine(
                    "Didn't play",
                    when (s.failedChannels.size) {
                        0 -> "Every channel played"
                        else -> s.failedChannels.take(5).joinToString(", ") { (name, n) -> if (n > 1) "$name ($n×)" else name } +
                            if (s.failedChannels.size > 5) " and ${s.failedChannels.size - 5} more" else ""
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = {
                app.falak.player.data.ServiceLogStore.clear(context.filesDir, p.id)
                round++
            }) { Text("Start afresh") }
        },
    )
}

@Composable
private fun ReportLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Paper)
    }
}

@Composable
private fun ClickRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    arrow: Boolean = false,
    more: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        settingRow(title).then(modifier).fillMaxWidth().phoneLine().reachOut().onFocusChanged { focused = it.isFocused }.focusRing(shape).clip(shape).clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = rowInset()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
            SettingWords(subtitle, more, focused)
        }
        // Opens a page of its own.
        if (arrow) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Faint)
        }
    }
}

/** Asks for the PIN; [onSubmit] returns false to show "Wrong PIN". */
@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onSubmit: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    // (8.74) After 5 wrong PINs in a row each try waits 30 s (PinGuard): the PIN can't be found by trying them all.
    val guard = app.falak.player.data.PinGuard.app
    var waitLeft by remember { mutableStateOf(guard.secondsLeft()) }
    androidx.compose.runtime.LaunchedEffect(waitLeft > 0) {
        while (waitLeft > 0) {
            kotlinx.coroutines.delay(1_000)
            waitLeft = guard.secondsLeft()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it.filter(Char::isDigit).take(8); wrong = false },
                label = { Text("PIN") },
                singleLine = true,
                isError = wrong || waitLeft > 0,
                supportingText = when {
                    waitLeft > 0 -> ({ Text("Too many wrong PINs · try again in $waitLeft s") })
                    wrong -> ({ Text("Wrong PIN") })
                    else -> null
                },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                waitLeft = guard.secondsLeft()
                if (waitLeft == 0) {
                    val right = onSubmit(pin)
                    guard.noted(right)
                    wrong = !right
                    waitLeft = guard.secondsLeft()
                    if (!right) pin = ""
                }
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditPinDialog(hasPin: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasPin) "Change PIN" else "Set a PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("New PIN (4–8 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("Repeat PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (hasPin) {
                    TextButton(onClick = { onSave("") }) { Text("Remove PIN (turn lock off)") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    pin.length < 4 -> "Use at least 4 digits"
                    pin != confirm -> "The two PINs don't match"
                    else -> null
                }
                if (error == null) onSave(pin)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * (8.99) Finds the setting a "Settings → …" hint named: [inList] its page's name in the TV's list of pages, else the
 * row with that focus key, moving the page's list on ([list]) until the row is drawn. True once it's reached (the
 * remote on it; on a phone, on screen).
 */
private suspend fun findSetting(
    key: String,
    inList: Boolean,
    twoPane: Boolean,
    focus: Map<String, FocusRequester>,
    hubFocus: Map<String, FocusRequester>,
    list: LazyListState,
    tv: Boolean,
): Boolean {
    // The page itself: nothing more to find. (11.3) On a TV its first row takes the remote (nothing did).
    if (inList && !twoPane) {
        for (i in 0 until 10) {
            if (!tv) break
            delay(50)
            val rows = listOfNotNull(focus["first"]) + focus.values
            if (rows.any { runCatching { it.requestFocus() }.isSuccess }) break
        }
        return true
    }
    var atEnd = 0
    repeat(100) {
        // A frame and a moment each step: the page is laid out a frame at a time.
        androidx.compose.runtime.withFrameNanos { }
        delay(40)
        val r = (if (inList) hubFocus else focus)[key]
        if (r != null) {
            // (On a phone a row doesn't take the remote's focus by touch: being drawn is enough.)
            runCatching { r.requestFocus() }
            return true
        }
        if (inList) return@repeat
        val info = list.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@repeat
        if (last >= info.totalItemsCount - 1) {
            if (++atEnd > 3) return false
        } else {
            // (10.5) Always onwards: an item taller than the page (a preview) left `last` where it was.
            list.scrollToItem(maxOf(last, (info.visibleItemsInfo.firstOrNull()?.index ?: 0) + 1))
        }
    }
    return false
}

/** (10.7) Before the name of a setting the search opened (its key while it is found and lit). */
private const val FOUND = "row:"

/** (8.99) How long a setting a hint opened stays lit. */
private const val GLOW_MS = 3300L

/** (8.99) How lit it is [ms] after it was reached: two pulses, a moment held softly, then out. */
private fun glowAt(ms: Long): Float {
    fun ease(from: Float, to: Float, t: Float) = from + (to - from) * (1f - (1f - t) * (1f - t))
    return when {
        ms < 1360 -> {
            val inPulse = ms % 680
            if (inPulse < 260) ease(if (ms < 680) 0f else 0.35f, 1f, inPulse / 260f) else ease(1f, 0.35f, (inPulse - 260) / 420f)
        }
        ms < 2600 -> 0.35f
        else -> ease(0.35f, 0f, ((ms - 2600) / 700f).coerceAtMost(1f))
    }
}

/** (8.99) A setting lit for a moment: a soft fill and an edge in the accent colour, at [level] (0..1). */
private fun Modifier.settingGlow(color: Color, level: () -> Float): Modifier = drawWithContent {
    drawContent()
    val a = level()
    if (a > 0f) {
        val corner = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx())
        drawRoundRect(color.copy(alpha = 0.16f * a), cornerRadius = corner)
        drawRoundRect(color.copy(alpha = a), cornerRadius = corner, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

/** (10.5) One page of Settings for its list (phones) or its tile (TV). */
private class HubEntry(
    val page: SettingsPage,
    val title: String,
    val summary: String,
    val gapBefore: Boolean = false,
    val icon: @Composable () -> Unit,
)

/** (10.5, the owner picked tiles) TV: the pages of Settings as tiles, four in a row, all in view. */
@Composable
private fun HubTiles(entries: List<HubEntry>, focusFor: (String) -> Modifier, onOpen: (SettingsPage) -> Unit) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        // (12.0) Five large tiles, three and two.
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(entries.size, key = { entries[it].page.name }) { i ->
            val e = entries[i]
            val shape = RoundedCornerShape(16.dp)
            Column(
                focusFor(e.page.name)
                    .fillMaxWidth()
                    .height(146.dp.withText(1.6f))
                    .focusRing(shape)
                    .clip(shape)
                    .background(Ink2)
                    .border(1.dp, Hairline, shape)
                    .clickable { onOpen(e.page) }
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.CenterStart) { e.icon() }
                Spacer(Modifier.height(10.dp))
                // (11.1) The whole name, on two lines when it needs them; what is set there takes the lines left.
                Text(e.title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 22.sp, color = Paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(e.summary, fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** Screen tests: the TV choices panel of the setting with this name opens with the page. */
internal var choicePanelForTest: String? = null

/** (10.5) TV: a setting's choices, one per line, in a panel on the right; Back or Left closes it. */
@Composable
internal fun ChoicePanel(title: String, short: String?, oneAnswer: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // (12.0: a tablet has these panels too: a tap beside one closes it.)
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } }, contentAlignment = Alignment.CenterEnd) {
            val shape = WindowGlass.PANEL
            Column(
                Modifier
                    .padding(top = 24.dp, bottom = 24.dp, end = TV_SAFE_SIDE - 12.dp)
                    .width(340.dp)
                    .fillMaxHeight()
                    .pageWindow(shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                            onClose()
                            true
                        } else {
                            false
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 18.dp),
            ) {
                Text(title, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Paper, modifier = Modifier.padding(horizontal = 10.dp))
                if (short != null) {
                    Text(short, fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Muted, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp))
                }
                Spacer(Modifier.height(12.dp))
                // (11.3) The picked line takes the remote as the panel opens only: one that becomes the picked one later
                // ("In step" on the way through 0) took it off the line being pressed.
                val opening = remember { ChoiceOpening() }
                LaunchedEffect(opening) {
                    delay(400)
                    opening.over = true
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(
                        LocalChoiceMode provides ChoiceMode.PANEL,
                        LocalChoiceOpening provides opening,
                        LocalChoicePicked provides if (oneAnswer) onClose else null,
                    ) { content() }
                }
            }
        }
    }
}

/** (11.7) What was picked last in the player, in words: "Arabic subtitles · English audio"; null when nothing was. */
@Composable
private fun rememberKeptTracks(key: String): String? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(key) {
        val kept = app.falak.player.player.TrackMemory(context).get(key)
        val match = app.falak.player.player.TrackMatch
        listOfNotNull(
            if (kept?.text == "off") "subtitles off" else match.shown(kept?.text)?.let { "$it subtitles" },
            match.shown(kept?.audio)?.let { "$it audio" },
        ).joinToString(" · ").ifEmpty { null }
    }
}
