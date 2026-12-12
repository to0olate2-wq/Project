@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.falak.player.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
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
    // Fewer, clearer groups (8.31; the owner: "arrange it in a proper smaller group").
    APPEARANCE("Look & start"),
    PLAYBACK("Player"),
    SOUND("Sound & subtitles"),
    PLAYLISTS("Channels & TV guide"),
    RECORDINGS("Recordings & reminders"),
    FAMILY("Profiles & parental control"),
    DEVICES("Devices & backup"),
    ABOUT("Help and about"),
    // 8.63 (the owner: the new rows "not following the other settings pattern"): pages of their own, shown as
    // the remote rests on them like the others.
    MY_PLAYLISTS("Playlists"),
    ADDONS("Add-ons"),
    SUBTITLE_STYLE("Subtitle style"),
    REMINDERS("Reminders & alerts"),
    // 8.98 (the owner): the Player page's connection settings, which few people need, on a page of their own
    // opened from Player (the TV's list of pages has no room for another without scrolling).
    CONNECTION("Connection"),
    ;

    /** A page opened from another page (Back goes there), not from the list. */
    val parent: SettingsPage?
        get() = when (this) {
            SUBTITLE_STYLE -> SOUND
            REMINDERS -> RECORDINGS
            CONNECTION -> PLAYBACK
            else -> null
        }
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
    // Add-ons (GitHub version), with the playlists: adding one, and the one being removed.
    var addingAddon by remember { mutableStateOf(false) }
    var addonToRemove by remember { mutableStateOf<String?>(null) }
    var addAlertWord by remember { mutableStateOf(false) }
    var homeRowsOpen by remember { mutableStateOf(false) }
    var remoteButtonsOpen by remember { mutableStateOf(false) }
    // Coming back from Android's settings (overlay, alarms): what they allow is read again.
    var resumed by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose { }
    }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Changing parental settings needs the PIN once per session.
    val guarded: (() -> Unit) -> Unit = { action ->
        if (pinSet && !vm.unlocked) {
            pendingAction = action
        } else {
            action()
        }
    }
    // TV: the list of pages on the left and the page picked on the right, both on screen.
    val tvLayout = isTv()
    val twoPane = tvLayout
    // (TV: a page is always open on the right; the first until another is picked.)
    val page = vm.settingsPage ?: if (twoPane) {
        vm.settingsFocus?.let { k -> SettingsPage.entries.firstOrNull { it.name == k && it.parent == null } } ?: SettingsPage.APPEARANCE
    } else {
        null
    }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // Checked each time a page opens (the user may have changed it in Android's settings).
    val notificationsOff = remember(page) {
        !androidx.core.app.NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }
    // TV: where the remote is (the list or the page), and asking for it to go into the page.
    var panelFocused by remember { mutableStateOf(false) }
    var panelTick by remember { mutableIntStateOf(0) }
    val nav = remember { SettingsNav() }
    val hubFocus = remember { LinkedHashMap<String, FocusRequester>() }
    // Back: from a page to the list of pages; from the list, out of Settings.
    // (TV: from the page to its place in the list; from the list, out of Settings.)
    val back: () -> Unit = {
        when {
            twoPane && panelFocused && page != null && page.parent != null -> {
                vm.settingsFocus = page.name
                vm.settingsPage = page.parent
                nav.wantPanel = true
            }
            twoPane && panelFocused && page != null -> runCatching { hubFocus[page.name]?.requestFocus() }
            twoPane -> vm.closePage()
            page != null -> {
                vm.settingsFocus = page.name
                vm.settingsPage = page.parent
            }
            else -> vm.closePage()
        }
    }
    val openPage: (SettingsPage) -> Unit = {
        vm.settingsFocus = it.name
        vm.settingsPage = it
        if (twoPane) {
            nav.wantPanel = true
            panelTick++
        }
    }
    // A page of its own (Profiles, Phone remote…): Back from there comes back to this row.
    val go: (String, () -> Unit) -> Unit = { key, action -> vm.settingsFocus = key; action() }
    val index = vm.index
    LaunchedEffect(index, p?.extraEpg) { vm.refreshGuideSuggestions() }
    val lockedHere = if (p != null) s.lockedGroups[p.id].orEmpty() else emptyList()

    BackHandler { back() }

    // The remote's focus: the row last opened when coming back to a page, otherwise its first row.
    val focus = remember(page) { LinkedHashMap<String, FocusRequester>() }
    // (8.99) The page's list, so a setting a hint opened can be found further down it.
    val pageList = remember(page) { LazyListState() }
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
            nav.started = true
            nav.wantPanel = false
            try {
                val reached = findSetting(flash, flash in HUB_KEYS, twoPane, focus, hubFocus, pageList)
                vm.settingsLinkTrace += "reached=$reached at ${android.os.SystemClock.uptimeMillis()} page=$page"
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
                    vm.settingsLinkTrace += "glow done"
                    glow.snapTo(0f)
                }
            } catch (e: Throwable) {
                vm.settingsLinkTrace += "ended: $e at ${android.os.SystemClock.uptimeMillis()}"
                throw e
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

    // The list of pages: each with what's set now.
    val hubItems: LazyListScope.() -> Unit = {
            item { Spacer(Modifier.height(6.dp)) }
            item {
                val theme = when (s.themeMode) {
                    "light" -> "Light"
                    "dark" -> "Dark"
                    else -> "Automatic"
                }
                HubRow(
                    { ThemeGlyph(Paper) },
                    "Look & start",
                    "$theme theme · ${when (s.appLook) { "classic" -> "Classic"; "aura" -> "Aura"; else -> "Cinema" }} look · Opens on ${if (s.startOn == "live") "Live TV" else "Home"}",
                    hubAt(SettingsPage.APPEARANCE.name),
                    selected = twoPane && (page == SettingsPage.APPEARANCE || page?.parent == SettingsPage.APPEARANCE),
                ) { openPage(SettingsPage.APPEARANCE) }
            }
            item {
                val engine = app.falak.player.player.Engine.of(s.player)?.short ?: "Automatic player"
                val picture = listOf("Fit", "Fill", "Zoom").getOrElse(s.aspect) { "Fit" }
                HubRow(
                    { HubIcon(painterResource(R.drawable.ic_pl_player)) },
                    "Player",
                    "$engine · Picture: $picture · ${if (s.autoNextEpisode) "Auto next episode" else "Next episode by hand"}",
                    hubAt(SettingsPage.PLAYBACK.name),
                    selected = twoPane && (page == SettingsPage.PLAYBACK || page?.parent == SettingsPage.PLAYBACK),
                ) { openPage(SettingsPage.PLAYBACK) }
            }
            item {
                val night = when (s.nightSound) {
                    "on" -> "always"
                    "off" -> "off"
                    else -> "automatic"
                }
                val audio = LANGUAGES.firstOrNull { it.first == s.audioLang }?.second ?: "Default"
                HubRow(
                    { HubIcon(painterResource(R.drawable.ic_pl_audio)) },
                    "Sound & subtitles",
                    "Night sound $night · Audio: $audio · " +
                        if (s.subtitlesOn) "Subtitles shown automatically" else "Subtitles when you choose them",
                    hubAt(SettingsPage.SOUND.name),
                    selected = twoPane && (page == SettingsPage.SOUND || page?.parent == SettingsPage.SOUND),
                ) { openPage(SettingsPage.SOUND) }
            }
            item {
                val refresh = when (s.autoRefreshHours) {
                    0 -> "never"
                    24 -> "daily"
                    else -> "every ${s.autoRefreshHours} h"
                }
                HubRow(
                    { HubIcon(painterResource(R.drawable.ic_nav_guide)) },
                    "Channels & TV guide",
                    "Refresh $refresh · What's new alerts ${if (s.notifyNew) "on" else "off"}" +
                        (if (p != null && p.epgShiftMinutes != 0) " · Guide ${formatShift(p.epgShiftMinutes)}" else "") +
                        when {
                            !Addons.enabled || vm.kidsActive || s.addons.isEmpty() -> ""
                            s.addons.size == 1 -> " · 1 add-on"
                            else -> " · ${s.addons.size} add-ons"
                        },
                    hubAt(SettingsPage.PLAYLISTS.name),
                    selected = twoPane && (page == SettingsPage.PLAYLISTS || page?.parent == SettingsPage.PLAYLISTS),
                ) { openPage(SettingsPage.PLAYLISTS) }
            }
            item {
                val recs = app.falak.player.record.RecordCenter.book.collectAsState().value.recordings
                val saved = recs.count { it.state == app.falak.player.record.RecState.DONE }
                val planned = recs.count { it.state == app.falak.player.record.RecState.SCHEDULED || it.state == app.falak.player.record.RecState.RECORDING }
                HubRow(
                    { HubIcon(painterResource(R.drawable.ic_pl_record)) },
                    "Recordings & reminders",
                    listOf(
                        if (s.liveBuffer == "on") "Pause & rewind on" else "Pause & rewind off",
                        when (saved) {
                            0 -> "No recordings"
                            1 -> "1 recording"
                            else -> "$saved recordings"
                        },
                        if (planned > 0) "$planned planned" else null,
                        state.reminders.count { it.start > System.currentTimeMillis() }.let { n -> if (n > 0) "$n reminder" + (if (n > 1) "s" else "") else null },
                    ).filterNotNull().joinToString(" · "),
                    hubAt(SettingsPage.RECORDINGS.name),
                    selected = twoPane && (page == SettingsPage.RECORDINGS || page?.parent == SettingsPage.RECORDINGS),
                ) { openPage(SettingsPage.RECORDINGS) }
            }
            item { HubGap() }
            item {
                HubRow(
                    { HubIcon(rememberVectorPainter(Icons.Outlined.Face)) },
                    "Profiles & parental control",
                    listOf(
                        if (s.profilesOn) "Profiles on" else "Profiles off",
                        if (pinSet) "PIN on" else "No PIN",
                        if (s.kidsMode) "Kids mode on" else "Kids mode off",
                    ).joinToString(" · "),
                    hubAt(SettingsPage.FAMILY.name),
                    selected = twoPane && (page == SettingsPage.FAMILY || page?.parent == SettingsPage.FAMILY),
                ) { openPage(SettingsPage.FAMILY) }
            }
            item {
                val linked = state.sync.key.isNotEmpty()
                HubRow(
                    { PhoneGlyph(Paper) },
                    "Devices & backup",
                    (if (linked && s.syncOn) "Sync on" else "Sync off") + " · " + when (state.remotes.size) {
                        0 -> "No phone paired"
                        1 -> "1 phone paired"
                        else -> "${state.remotes.size} phones paired"
                    },
                    hubAt(SettingsPage.DEVICES.name),
                    selected = twoPane && (page == SettingsPage.DEVICES || page?.parent == SettingsPage.DEVICES),
                ) { openPage(SettingsPage.DEVICES) }
            }
            // 8.61 (the owner: "Playlist and add-on should be inside the settings"); 8.62: with Profiles and
            // Devices & backup, above Help and about.
            item {
                val names = state.playlists.map { it.name }
                HubRow(
                    { HubIcon(painterResource(R.drawable.ic_nav_playlists)) },
                    "Playlists",
                    when (names.size) {
                        0 -> "Add a playlist"
                        1 -> names[0] + " · Add, edit or remove"
                        else -> "${names.size} playlists · ${p?.name ?: names[0]} open"
                    },
                    hubAt(SettingsPage.MY_PLAYLISTS.name),
                    selected = twoPane && page == SettingsPage.MY_PLAYLISTS,
                ) { openPage(SettingsPage.MY_PLAYLISTS) }
            }
            if (Addons.enabled && !vm.kidsActive) {
                item {
                    HubRow(
                        { HubIcon(painterResource(R.drawable.ic_nav_addons)) },
                        "Add-ons",
                        when (s.addons.size) {
                            0 -> "Films and series from Stremio-style add-ons"
                            1 -> "1 add-on · Browse"
                            else -> "${s.addons.size} add-ons · Browse"
                        },
                        hubAt(SettingsPage.ADDONS.name),
                        selected = twoPane && page == SettingsPage.ADDONS,
                    ) { openPage(SettingsPage.ADDONS) }
                }
            }
            item { HubGap() }
            item {
                HubRow(
                    { HubIcon(rememberVectorPainter(Icons.Outlined.Info)) },
                    "Help and about",
                    "The Player ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})" +
                        if (Updater.enabled) " · Check for updates" else "",
                    hubAt(SettingsPage.ABOUT.name),
                    selected = twoPane && page == SettingsPage.ABOUT,
                ) { openPage(SettingsPage.ABOUT) }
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
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Theme", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    when (s.themeMode) {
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
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(10.dp))
                // (The previews' dot in the colour picked below.)
                val accentNow = Accents.of(s.accent)
                Row(Modifier.fillMaxWidth().widthIn(max = 440.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOption("Automatic", s.themeMode == "auto", listOf(LightPalette.withAccent(accentNow), DarkPalette.withAccent(accentNow)), Modifier.weight(1f).then(focusAt("first"))) {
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
            Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
                Text("Colour", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "${picked.name} · for what's live, progress and what's selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(10.dp))
                ChipFlow {
                    Accents.ALL.forEach { a ->
                        AccentDot(a, dark, a.key == picked.key) { vm.updateSettings { it.copy(accent = a.key) } }
                    }
                }
            }
        }

        item {
            Column(focusAt("look").padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
                Text("Look", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "Changes the menu and the Live TV, Films and Series pages on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(10.dp))
                // (8.76) The three boxes are one size (the owner: they grew with their words): as tall as the tallest.
                Row(Modifier.fillMaxWidth().widthIn(max = 660.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LookOption(
                        "Cinema",
                        "A big picture, a big Up next row.",
                        s.appLook != "classic" && s.appLook != "aura", look = "cinema", Modifier.weight(1f).fillMaxHeight(),
                    ) { vm.updateSettings { it.copy(appLook = "cinema") } }
                    LookOption(
                        "Classic",
                        "Channels and their programmes, plain lists.",
                        s.appLook == "classic", look = "classic", Modifier.weight(1f).fillMaxHeight(),
                    ) { vm.updateSettings { it.copy(appLook = "classic") } }
                    // 8.73 (the owner's pictures): a glass capsule menu with words, the page's colour glowing behind.
                    LookOption(
                        "Aura",
                        "Dark glass, the colour of what you're on.",
                        s.appLook == "aura", look = "aura", Modifier.weight(1f).fillMaxHeight(),
                    ) { vm.updateSettings { it.copy(appLook = "aura") } }
                }
            }
        }
        // A phone's bar is yours to arrange, in every look (Aura 8.73, Cinema and Classic 8.76; each look its own).
        if (!tvLayout) {
            item {
                var arranging by remember { mutableStateOf(false) }
                ClickRow("Arrange tab bar", "Pick the tabs you actually use, and their order", focusAt("arrange"), arrow = true) { arranging = true }
                if (arranging) ArrangeBarDialog(vm, state) { arranging = false }
            }
        } else {
            // (8.77) A TV's menu along the top, the same idea: what shows and in which order, each look its own.
            item {
                var arranging by remember { mutableStateOf(false) }
                ClickRow("Arrange the menu", "Pick what shows in the menu at the top, and its order", focusAt("arrange"), arrow = true) { arranging = true }
                if (arranging) ArrangeMenuDialog(vm, state) { arranging = false }
            }
        }

        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            val detected = remember(context) { detectTv(context) }
            Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
                Text("Screen", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "TV: made for the remote, big screen and slideshow. Phone & tablet: made for touch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    TagChip("Automatic (${if (detected) "TV" else "phone"})", s.layout == "auto") { vm.updateSettings { it.copy(layout = "auto") } }
                    TagChip("TV", s.layout == "tv") { vm.updateSettings { it.copy(layout = "tv") } }
                    TagChip("Phone & tablet", s.layout == "phone") { vm.updateSettings { it.copy(layout = "phone") } }
                }
            }
        }

        item {
            ClickRow(
                "Home rows",
                if (s.homeRows.isEmpty() && s.homeHidden.isEmpty()) "Choose which rows Home shows, and their order"
                else "${HomeRows.shown(s).size} of ${HomeRows.ALL.size} rows shown, in your order",
                focusAt("homeRows"),
            ) { homeRowsOpen = true }
        }
        item {
            SwitchRow(
                "Ambient screen",
                "A clock and slideshow when the app sits idle",
                s.ambient,
                more = "After 5 minutes with nothing pressed, or 90 seconds with a video paused.",
            ) { vm.updateSettings { it.copy(ambient = !it.ambient) } }
        }
        if (!tvLayout) {
            item {
                SwitchRow(
                    "Turn with the phone",
                    if (s.turnWithPhone) "Pages turn even with rotation locked"
                    else "Pages follow the phone's rotation setting",
                    s.turnWithPhone,
                ) { vm.updateSettings { it.copy(turnWithPhone = !it.turnWithPhone) } }
            }
        }
        item { SectionTitle("When the app opens") }
        item {
            // (8.92) Which playlist opens first: the one watched last (each profile its own), ask, or always one.
            val mode = app.falak.player.data.StartPlaylist.mode(s)
            val playlists = state.playlists
            Column(focusAt("openLast").padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Playlist", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    when (mode) {
                        app.falak.player.data.StartPlaylist.ASK -> "\"Which playlist?\" each time the app opens"
                        app.falak.player.data.StartPlaylist.THIS -> "Always the playlist picked here"
                        else -> "The one watched last (each profile its own)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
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
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Open on", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "The page a playlist opens on, on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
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
        }

        SettingsPage.PLAYBACK -> {
        item { SectionTitle("Which player", first = true) }
        item { PlayerChoice(vm, s.player, focusAt("first")) }

        item { SectionTitle("Picture") }
        item {
            ChoiceBlock("Picture size", "How the video fills the screen", "The picture button in the player changes it while you watch.") {
                ChipFlow {
                    listOf("Fit", "Fill", "Zoom").forEachIndexed { i, label ->
                        TagChip(label, s.aspect == i) { vm.updateSettings { it.copy(aspect = i) } }
                    }
                }
            }
        }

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

        item { SectionTitle("Watching") }
        item {
            SwitchRow(
                "Play the next episode automatically",
                "Series: the next episode starts during the credits",
                s.autoNextEpisode,
                more = "10 seconds into the credits. OK plays it at once; Back keeps watching this one.",
            ) { vm.updateSettings { it.copy(autoNextEpisode = !it.autoNextEpisode) } }
        }
        // 8.45: what the player's information shows.
        item {
            ChoiceBlock(
                "What the player shows",
                "When you change channel, and with the controls",
                "The channel's or title's name always shows.",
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
        if (tvLayout) {
            item {
                SwitchRow(
                    "Live preview",
                    "In Live TV, the channel the remote rests on plays small beside the list",
                    s.livePreview,
                ) { vm.updateSettings { it.copy(livePreview = !it.livePreview) } }
            }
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
        item {
            ClickRow(
                "Connection & troubleshooting",
                "Check the connection · blocked server names · buffer",
                focusAt(SettingsPage.CONNECTION.name),
                arrow = true,
            ) { openPage(SettingsPage.CONNECTION) }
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
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text("How far back", style = MaterialTheme.typography.bodyLarge, color = Paper)
                    Text("Since you tuned in, at most. An hour of HD takes about 2 GB.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Spacer(Modifier.height(8.dp))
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
            val recs = app.falak.player.record.RecordCenter.book.collectAsState().value.recordings
            ClickRow(
                "Recordings",
                recs.size.let { n -> if (n == 0) "Record from the player (Record), a channel's long-press or the TV guide" else "What's recording, planned and saved" },
                focusAt("recordings"),
                arrow = true,
            ) { go("recordings") { vm.screen = Screen.RECORDINGS } }
        }
        item {
            val places = remember(page, resumed) { app.falak.player.record.RecordCenter.places() }
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Save recordings to", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "A USB drive or memory card shows here while plugged in",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(8.dp))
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
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Start early, end late", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text("For recordings from the guide: shows rarely run to the minute", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(8.dp))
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
        item { SectionTitle("Sound", first = true) }
        item {
            // Sound timing (8.29): also in the player (Player → Sound timing), where it can be heard.
            ChoiceBlock(
                "Sound timing",
                app.falak.player.player.SoundTiming.label(s.audioDelayMs) + " · for sound out of step with the picture",
                "A soundbar often makes the sound late: move it earlier. Easiest to set while watching: in the player, " +
                    "Player → Sound timing. This device only.",
                focusAt("soundTiming"),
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
                "Even out volume between channels",
                "Quiet channels up, loud ones down",
                s.levelVolume,
                focusAt("first"),
                more = "Not for Dolby sound sent on to a receiver.",
            ) { vm.updateSettings { it.copy(levelVolume = !it.levelVolume) } }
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
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Night sound", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "Clearer voices and softer bangs, for late viewing. " + when (s.nightSound) {
                        "on" -> "On all the time."
                        "off" -> "Off."
                        else -> {
                            val from = at(day.sunset)
                            val to = at(day.sunrise)
                            if (from != null && to != null) "Automatic: from sunset ($from) to sunrise ($to) in ${place.city}."
                            else "Automatic: after dark in ${place.city}."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    listOf("auto" to "Automatic", "on" to "Always", "off" to "Off").forEach { (key, label) ->
                        TagChip(label, s.nightSound == key) { vm.updateSettings { it.copy(nightSound = key) } }
                    }
                }
            }
        }
        item {
            LanguageRow("Preferred audio language", "When a channel or video has several audio tracks", s.audioLang) { code ->
                vm.updateSettings { it.copy(audioLang = code) }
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

        item { SectionTitle("Subtitles") }
        item {
            SwitchRow(
                "Show subtitles automatically",
                if (s.subtitlesOn) "On: whenever there are subtitles or captions"
                else "Off: turn them on with the player's Subtitles button",
                s.subtitlesOn,
            ) {
                vm.updateSettings { it.copy(subtitlesOn = !it.subtitlesOn) }
            }
        }
        if (s.subtitlesOn) {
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
        // Auto captions: the speech model's state; turned on per channel from the player's Subtitles button.
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            LaunchedEffect(Unit) { app.falak.player.player.SpeechModel.refresh(context) }
            val speech by app.falak.player.player.SpeechModel.state.collectAsState()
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
        SettingsPage.REMINDERS -> {
            remindersPage(vm, state, focusAt("first"), notificationsOff) { addAlertWord = true }
        }

        SettingsPage.PLAYLISTS -> {
        item { SectionTitle("Channel list", first = true) }
        item {
            SwitchRow(
                "Clean channel names",
                "“AR: MBC 1 FHD ᴴᴰ” shows as “MBC 1”",
                s.cleanNames,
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

        item { SectionTitle("Your playlists") }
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
                    val format = remember(context) { android.text.format.DateFormat.getMediumDateFormat(context) }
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
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Refresh playlist automatically", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text(
                    "A fresh copy downloads in the background after this long" +
                        if (p != null && vm.loadedAt > 0) " · updated ${ageText(vm.loadedAt)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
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
                more = "What's new always lists them, with or without this.",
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

        // Add-ons (GitHub version, not in the Kids profile): with the playlists, as on the Playlists page.
        if (Addons.enabled && !vm.kidsActive) {
            item {
                SectionTitle("Add-ons")
                LaunchedEffect(s.addons) { vm.addons.readNames(s.addons) }
            }
            items(s.addons, key = { "addon|$it" }) { link ->
                val a = vm.addons.known[link]
                ClickRow(a?.name ?: hostOf(link), addonLine(a, link) + " · Select to remove") { addonToRemove = link }
            }
            item {
                ClickRow(
                    "Add an add-on",
                    "Films and series from Stremio-style add-ons. Find them on the Add-ons page (More, or the side menu).",
                    focusAt("addons"),
                ) { addingAddon = true }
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
            item {
                ClickRow(
                    "Guide time correction",
                    if (p.epgShiftMinutes == 0) "Off · for guides that show programmes too early or too late"
                    else "${formatShift(p.epgShiftMinutes)} · tap to change",
                ) { guideShift = true }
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
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text("Watching time a day", style = MaterialTheme.typography.bodyLarge, color = Paper)
                        Text(
                            "Today: ${app.falak.player.data.KidsTime.duration(used)} watched in the Kids profile" +
                                if (s.kidsDailyMinutes > 0) ". When it's used up, playing stops until tomorrow" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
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
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text("Bedtime", style = MaterialTheme.typography.bodyLarge, color = Paper)
                        Text(
                            if (s.kidsBedtime < 0) "The Kids profile can watch at any time of day"
                            else "Nothing plays in the Kids profile from ${at(s.kidsBedtime)} until ${at(s.kidsWakeUp)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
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
        // A backup file (8.28): everything that syncs, kept wherever the person likes (Files, Drive…).
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var note by remember { mutableStateOf<String?>(null) }
            var asking by remember { mutableStateOf<String?>(null) }
            val save = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    note = try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val text = ctx.repo.backupText(app.falak.player.sync.deviceName(ctx), BuildConfig.VERSION_NAME)
                            ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw java.io.IOException("can't write there")
                        }
                        "Saved. Keep the file private: it holds your playlists' passwords."
                    } catch (e: Exception) {
                        "Couldn't save it (${e.message ?: "no answer"})."
                    }
                }
            }
            val open = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    asking = try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: throw java.io.IOException("can't read it")
                        }
                    } catch (e: Exception) {
                        note = "Couldn't read it (${e.message ?: "no answer"})."
                        null
                    }
                }
            }
            // (A TV often has no file picker: linking a phone is its way.)
            val noPicker = "This device can't open a file picker. On a TV, link your phone in Your devices instead."
            Column {
                ClickRow(
                    "Save a backup file",
                    "Everything, in one file you keep",
                    focusAt("backup"),
                    more = "Playlists with their logins, favorites, lists, where you left films, add-ons and settings.",
                ) {
                    try {
                        save.launch(app.falak.player.data.Backup.fileName(System.currentTimeMillis()))
                    } catch (e: android.content.ActivityNotFoundException) {
                        note = noPicker
                    }
                }
                ClickRow("Restore from a backup file", "Brings back what the file has; what you changed here since stays", focusAt("restore")) {
                    try {
                        open.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
                    } catch (e: android.content.ActivityNotFoundException) {
                        note = noPicker
                    }
                }
                note?.let { Text(it, fontFamily = Sans, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) }
            }
            asking?.let { text ->
                val what = remember(text) {
                    runCatching { app.falak.player.data.Backup.read(text) }.fold(
                        onSuccess = { b ->
                            val day = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(b.made))
                            "${app.falak.player.data.Backup.summary(b)}, saved on $day" + (if (b.device.isNotBlank()) " on ${b.device}" else "") + "."
                        },
                        onFailure = { null },
                    )
                }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { asking = null },
                    title = { Text(if (what != null) "Restore this backup?" else "Not a backup file") },
                    text = { Text(what ?: "This isn't a backup file of The Player.") },
                    confirmButton = {
                        if (what != null) {
                            TextButton(onClick = {
                                asking = null
                                note = try {
                                    "Restored: " + ctx.repo.restoreBackup(text) + "."
                                } catch (e: IllegalArgumentException) {
                                    e.message
                                }
                            }) { Text("Restore") }
                        }
                    },
                    dismissButton = { TextButton(onClick = { asking = null }) { Text(if (what != null) "Cancel" else "Close") } },
                )
            }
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
        }

        SettingsPage.SUBTITLE_STYLE -> {
        item { SubtitlePreview(s.subSize, s.subColor, s.subEdge) }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Size", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    SubtitleStyle.SIZES.forEachIndexed { i, label ->
                        TagChip(label, s.subSize == i, modifier = if (s.subSize == i) focusAt("first") else Modifier) {
                            vm.updateSettings { it.copy(subSize = i) }
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Text color", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    listOf("white" to "White", "yellow" to "Yellow").forEach { (key, label) ->
                        TagChip(label, s.subColor == key) { vm.updateSettings { it.copy(subColor = key) } }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Background", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text("A dark box reads best on bright scenes; an outline hides less of the picture", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(8.dp))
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
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Position", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Text("Raised keeps them clear of news tickers along the bottom", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    val position = CaptionLayout.position(s.autoCapsPosition)
                    CaptionLayout.POSITIONS.forEach { (key, label) ->
                        TagChip(label, position == key) { vm.updateSettings { it.copy(autoCapsPosition = key) } }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Lines", style = MaterialTheme.typography.bodyLarge, color = Paper)
                Spacer(Modifier.height(8.dp))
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
            ) { vm.askAddPlaylist(back = Screen.SETTINGS) }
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
        item {
            ClickRow(
                "Add-ons and combined playlists",
                "Add an add-on, or put two playlists together as one",
                arrow = true,
            ) {
                vm.playlistsBack = Screen.SETTINGS
                vm.screen = Screen.PLAYLISTS
            }
        }
        }
        SettingsPage.ADDONS -> {
        item {
            LaunchedEffect(s.addons) { vm.addons.readNames(s.addons) }
            ClickRow(
                "Browse your add-ons",
                when (s.addons.size) {
                    0 -> "None added yet"
                    1 -> "Films and series from 1 add-on"
                    else -> "Films and series from ${s.addons.size} add-ons"
                },
                focusAt("first"),
                arrow = true,
            ) {
                vm.addons.returnTo = Screen.SETTINGS
                vm.screen = Screen.ADDONS
            }
        }
        s.addons.forEach { link ->
            item(key = "addon:$link") {
                val known = vm.addons.known[link]
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                    Text(known?.name ?: link.substringAfter("://").substringBefore("/"), color = Paper, fontSize = 15.sp, maxLines = 1)
                    known?.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 2) }
                }
            }
        }
        item {
            ClickRow("Add or remove add-ons", "On the Playlists page, with your playlists", arrow = true) {
                vm.playlistsBack = Screen.SETTINGS
                vm.screen = Screen.PLAYLISTS
            }
        }
        }
        SettingsPage.ABOUT -> {
        // The guide to the main buttons, and what changed in this version (8.27): shown over the lists.
        item {
            ClickRow("Show the guide again", "A short walk through the main buttons", focusAt("guide")) {
                vm.updateSettings { it.copy(tourDue = true) }
                vm.navigate("HOME")
            }
        }
        item {
            ClickRow("What changed in this version", "Where the big changes are", focusAt("changes")) {
                vm.changesAgain = true
                vm.navigate("HOME")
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
        if (Updater.enabled) {
            item {
                ClickRow(
                    title = if (vm.updateChecking) "Checking…" else "Check for updates",
                    subtitle = "Looks for a newer version of The Player",
                    modifier = focusAt("first"),
                ) { vm.checkForUpdates(manual = true) }
            }
        }
        item {
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            ClickRow("Privacy policy", "What the app keeps, and what it never sends", focusAt("privacy")) {
                runCatching { uri.openUri(PRIVACY_URL) }
            }
        }
        }
        }
    }

    val shell = LocalShell.current
    if (twoPane) {
        // TV: the list on the left, the page on the right.
        Column(Modifier.fillMaxSize().padding(horizontal = if (shell == ShellMode.RAIL || shell == ShellMode.TOP) 28.dp else pageMargin())) {
            // (8.76, the owner: the sizes felt off on the TV) a slimmer heading, a narrower list with shorter
            // lines, so all ten pages show without scrolling on a 960 × 540 dp screen under the menu.
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Settings",
                    fontFamily = Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = Paper,
                    modifier = Modifier.weight(1f),
                )
                Clock()
            }
            Row(Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.width(264.dp).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) { hubItems() }
                Spacer(Modifier.width(16.dp))
                Box(Modifier.width(1.dp).fillMaxHeight().background(Hairline))
                Spacer(Modifier.width(24.dp))
                Box(Modifier.weight(1f).fillMaxHeight().onFocusChanged { panelFocused = it.hasFocus }) {
                    key(page) {
                        val shown = page ?: SettingsPage.APPEARANCE
                        LazyColumn(
                            Modifier.fillMaxHeight().widthIn(max = 760.dp).fillMaxWidth(),
                            state = pageList,
                            contentPadding = PaddingValues(bottom = 32.dp),
                        ) {
                            item {
                                if (shown.parent != null) {
                                    Box(Modifier.padding(horizontal = 4.dp)) { PageHeader(shown.title, onBack = back) }
                                } else {
                                    Text(
                                        shown.title,
                                        fontFamily = Serif,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 20.sp,
                                        color = Paper,
                                        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
                                    )
                                }
                            }
                            pageItems(shown)
                        }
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
                item { Box(Modifier.padding(horizontal = 4.dp)) { PageHeader(page?.title ?: "Settings", onBack = back) } }
                if (page == null) hubItems() else pageItems(page)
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
    addonToRemove?.let { link ->
        RemoveAddonDialog(vm.addons.known[link]?.name ?: hostOf(link), onRemove = { vm.removeAddon(link) }) { addonToRemove = null }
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
                    OutlinedTextField(key, { key = it.trim() }, label = { Text("API key") }, singleLine = true)
                    OutlinedTextField(user, { user = it.trim() }, label = { Text("Username (optional)") }, singleLine = true)
                    OutlinedTextField(
                        pass, { pass = it }, label = { Text("Password (optional)") }, singleLine = true,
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
            .fillMaxWidth()
            .widthIn(max = 560.dp)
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
        // scrolling; the page shown has a fill and an accent mark, nothing moves when it changes, and
        // there is no arrow (the page is already beside it). What's set shows on the page itself.
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier
                .fillMaxWidth()
                .height(40.dp)
                .focusRing(shape)
                .clip(shape)
                .background(if (selected) Ink3 else androidx.compose.ui.graphics.Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (selected) Signal else androidx.compose.ui.graphics.Color.Transparent),
            )
            Spacer(Modifier.width(12.dp))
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
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .background(if (selected) Ink3.copy(alpha = 0.7f) else androidx.compose.ui.graphics.Color.Transparent)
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
            .border(if (selected) 2.dp else 1.dp, if (selected) Signal else Hairline, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(8.dp))) {
            palettes.forEach { p ->
                Box(Modifier.weight(1f).fillMaxHeight().background(p.ink).padding(8.dp)) {
                    Text("Aa", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.paper)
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
            fontSize = 13.sp,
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
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text("Video player", style = MaterialTheme.typography.bodyLarge, color = Paper)
        Text(
            when {
                selected == null -> advice?.let { "Automatic: ${it.engine.label}. ${it.reason}" } ?: "Automatic: checking this TV…"
                selected == app.falak.player.player.Engine.EXTERNAL -> "Channels and films open in another player app you choose."
                selected == app.falak.player.player.Engine.VLC -> "VLC plays almost any stream and shows teletext subtitles."
                selected == app.falak.player.player.Engine.EXO_SOFT -> "Software decoding: use it if the picture freezes or shows green blocks."
                else -> "Hardware decoding: smooth and light on the TV."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        Spacer(Modifier.height(8.dp))
        ChipFlow {
            TagChip("Automatic", selected == null, modifier = firstChip) { vm.updateSettings { it.copy(player = "auto") } }
            listOf(
                app.falak.player.player.Engine.EXO,
                app.falak.player.player.Engine.EXO_SOFT,
                app.falak.player.player.Engine.VLC,
                app.falak.player.player.Engine.EXTERNAL,
            ).forEach { e ->
                TagChip(e.short, selected == e) { vm.updateSettings { it.copy(player = e.key) } }
            }
        }
        advice?.let {
            Spacer(Modifier.height(6.dp))
            Text(it.device, fontSize = 11.sp, lineHeight = 15.sp, color = Faint)
        }
        Text(
            "In the player, the ExoPlayer / VLC button switches player for the channel you're watching.",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = Faint,
            modifier = Modifier.padding(top = 6.dp),
        )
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
    val stats by vm.guideStats.collectAsState()
    var custom by remember { mutableStateOf("") }
    val extras = p.extraEpg.distinct()
    val suggestions = vm.guideSuggestions.filter { it.source.url !in extras && stats.none { s -> s.auto && s.url == it.source.url } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guide sources") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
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
    "" to "Default", "ar" to "Arabic", "en" to "English", "fr" to "French", "hi" to "Hindi",
    "ur" to "Urdu", "es" to "Spanish", "tr" to "Turkish", "de" to "German", "it" to "Italian",
    "pt" to "Portuguese", "ru" to "Russian", "fa" to "Persian", "ml" to "Malayalam", "ta" to "Tamil",
)

/** A language setting: one row with the language chosen; the list opens in a picker. */
@Composable
private fun LanguageRow(title: String, subtitle: String?, selected: String, onSelect: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val name = LANGUAGES.firstOrNull { it.first == selected }?.second ?: "Default"
    ClickRow(title, listOfNotNull(name, subtitle).joinToString(" · ")) { picking = true }
    if (picking) {
        val current = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(8) {
                delay(50)
                if (runCatching { current.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(title) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(LANGUAGES) { (code, label) ->
                        val chosen = code == selected
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .then(if (chosen) Modifier.focusRequester(current) else Modifier)
                                .focusRing(shape)
                                .clip(shape)
                                .clickable {
                                    onSelect(code)
                                    picking = false
                                }
                                .padding(horizontal = 10.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (chosen) Signal else Paper,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (chosen) Icon(Icons.Filled.Check, contentDescription = "Chosen", tint = Signal, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    more: String? = null,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.focusRing(shape).clip(shape).clickable(onClick = onToggle)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
    if (short != null) Text(short, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (more == null) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = remember(context) { detectTv(context) }
    var open by remember { mutableStateOf(false) }
    if (tv) {
        LaunchedEffect(focused) {
            if (!focused) {
                open = false
            } else {
                delay(MORE_REST_MS)
                open = true
            }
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
    if (!tv) {
        Text(
            if (open) "Less" else "More",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Signal,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { open = !open }
                .padding(vertical = 4.dp, horizontal = 2.dp),
        )
    }
}

/** How long the remote rests on a setting before its details show (moving along the list shows none). */
private const val MORE_REST_MS = 350L

/**
 * (8.98) A setting with chips under it: its name, [short] line and details ([more], see [SettingWords]), the
 * details shown on a TV while the remote is on one of its chips.
 */
@Composable
private fun ChoiceBlock(title: String, short: String?, more: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.onFocusChanged { focused = it.hasFocus }.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
        SettingWords(short, more, focused)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** The provider report card in full: the week's figures, the slow times, the channels that didn't play. */
@Composable
internal fun ServiceReportDialog(p: app.falak.player.data.Playlist, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var round by remember { mutableStateOf(0) }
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
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.focusRing(shape).clip(shape).clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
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
): Boolean {
    // A phone opens the page itself: nothing more to find.
    if (inList && !twoPane) return true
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
            list.scrollToItem(last)
        }
    }
    return false
}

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
