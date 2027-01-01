@file:OptIn(ExperimentalMaterial3Api::class)

package app.falak.player.ui

import app.falak.player.BuildConfig
import app.falak.player.FreezeWatch
import app.falak.player.sync.deviceName
import app.falak.player.sync.SyncServer
import app.falak.player.repo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.falak.player.data.Addons
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Playlist
import app.falak.player.data.SourceType
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch theme only showed the logo while the app started (Android 7–11).
        setTheme(app.falak.player.R.style.Theme_Falak)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && stepAside()) return
        enableEdgeToEdge()
        // Back on the first page leaves the app but keeps it as it is (Android 12+ does this for
        // phones already): opening it again shows the playlist at once instead of reloading it.
        // Registered first, so every page's own Back handling comes before it.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // (10.5) TV: from inside the page, Back first brings the remote up to the menu.
                if (MenuFocus.bringUp()) return
                vm.confirmExit = true
            }
        })
        // (10.9) Closed by Android in the background less than half an hour ago: the page it was on opens again (what
        // the app was first opened for is over).
        // (11.3) Nor is it asked for again when Android makes this screen anew, or from Recents: the intent is still the
        // one the app was first opened with (a reminder's channel played again hours later).
        val asked = savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (!vm.offerPlaces(savedInstanceState?.getBundle(SavedPlaces.KEY)) && asked) handleOpen(intent)
        app.falak.player.sync.RemoteBridge.handler = remoteHandler
        repo.tvRow = { vm.writeTvRow() }
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            val s = state.settings
            val dark = rememberDarkTheme(s.themeMode)
            FalakTheme(dark, s.layout, accent = s.accent, classic = s.appLook == "classic", grid = s.appLook == "grid", glass = s.appLook == "glass", clearWindows = WindowGlass.isClear(s.windowGlass), overPicture = false) {
                // (10.8) Stremio's pages are dark in every theme, to the screen's edges.
                val stremio = vm.screen == Screen.ADDONS
                val dark = dark || stremio
                // Status-bar icons follow the theme (dark icons on the light theme).
                LaunchedEffect(dark) {
                    val transparent = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        statusBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                        navigationBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                    )
                }
                if (stremio) StremioTheme { Backdrop() } else Backdrop()
                // A first reminder or alert word on a phone: may notifications come when the app is closed?
                val wantsAlerts = state.reminders.isNotEmpty() || state.alertWords.isNotEmpty()
                LaunchedEffect(wantsAlerts) { if (wantsAlerts) askForNotificationsOnce() }
                // (11.6) A first followed series too: "Tell me what's new" is on by itself, but nothing asked Android, so
                // no notification ever came. And the daily look for new episodes with the app closed (phones and tablets).
                val follows = state.settings.notifyNew && state.followed.values.any { it.isNotEmpty() }
                LaunchedEffect(follows) {
                    if (follows) askForNotificationsOnce()
                    app.falak.player.NewEpisodes.daily(applicationContext, follows && !detectTv(this@MainActivity))
                }
                val tvNow = isTv()
                // (10.7, the owner: the app must follow the phone's own setting) phones and tablets turn with the device
                // unless rotation is locked in the phone, as the player does; a TV stays as it is.
                LaunchedEffect(tvNow) {
                    requestedOrientation = if (tvNow) {
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    } else {
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                    }
                }
                // Where the user is, for problem reports ("Last steps").
                LaunchedEffect(vm.screen, vm.section, vm.group != null, tvNow) {
                    FreezeWatch.note(
                        "screen ${vm.screen.name.lowercase()} · ${vm.section.name.lowercase()}" +
                            (if (vm.group != null) " · one group" else "") + " · " + if (tvNow) "TV" else "phone",
                    )
                }
                // Search from any page (8.48), once a playlist is open.
                val openSearch = remember { { vm.openSearch() } }
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalVoiceSearch provides voiceSearch,
                    LocalOpenSearch provides openSearch.takeIf { vm.playlist != null && vm.index.all.isNotEmpty() },
                ) {
                Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent) {
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                        // Pages slide and fade: forward from the right, back from the left.
                        val tv = isTv()
                        val picking = vm.choosingProfile && vm.profilesWanted(state)
                        // (11.3) A channel playing small doesn't stay over "Who's watching?".
                        LaunchedEffect(picking) { if (picking) MiniPlayerState.close() }
                        // Sidebar look: the menu stays beside the lists and the pages opened from them
                        // (a rail on the left, or a bar along the bottom of a phone held upright).
                        val shell = if (picking) ShellMode.NONE else shellMode(vm.playlist != null, vm.screen, tv, maxWidth, grid = isGrid(), tablet = isTablet())
                        // Kids mode on: who's watching, each time the app opens (nothing else on screen meanwhile).
                        if (picking) {
                            ProfilePicker(vm, state, onBack = { vm.confirmExit = true })
                        } else if (vm.choosingPlaylist && state.playlists.isNotEmpty()) {
                            // (8.92) "Which playlist?" as the app opens (Settings: Ask every time).
                            PlaylistPicker(vm, state, onBack = { vm.confirmExit = true })
                        } else if (vm.startingUp) {
                            // The app opening with a saved playlist: the logo (where Android's launch
                            // screen had it) until the lists are ready.
                            StartScreen("Opening ${vm.playlist?.name.orEmpty()}…")
                        } else if (Guide.auto && state.settings.seenVersion.isEmpty() && state.playlists.isEmpty()) {
                            // A new install (8.27): what the app is, then adding a playlist; the guide
                            // to the buttons comes once its pages are open.
                            WelcomeScreen {
                                vm.updateSettings { it.copy(seenVersion = BuildConfig.VERSION_NAME, tourDue = true) }
                            }
                        } else AppShell(vm, state, shell) {
                        // (10.9) Each page keeps its own state (scrolls, chips) while another is open over it: Places.kt.
                        val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                        LaunchedEffect(vm.placeUid) { vm.takeClosedPages().forEach { pages.removeState(it) } }
                        AnimatedContent(
                            targetState = vm.screen,
                            transitionSpec = {
                                if (tv) {
                                    // TV boxes: no sliding (two full pages at once stutters there); the new page
                                    // fades in growing from 98% (8.48): one layer, drawn by the GPU, ~0.2 s.
                                    (
                                        fadeIn(tween(180)) +
                                            androidx.compose.animation.scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.98f)
                                        ).togetherWith(ExitTransition.None)
                                } else {
                                    val forward = depth(targetState) >= depth(initialState)
                                    val dir = if (forward) 1 else -1
                                    (
                                        fadeIn(tween(280, delayMillis = 40)) +
                                            slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { dir * it / 10 }
                                        ).togetherWith(
                                        fadeOut(tween(180)) +
                                            slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { -dir * it / 14 },
                                    )
                                }
                            },
                            label = "screens",
                        ) { screen ->
                            // The page's number, kept by the one sliding away.
                            val held = remember { longArrayOf(vm.placeUid) }
                            if (screen == vm.screen) held[0] = vm.placeUid
                            val uid = held[0]
                            // Kids mode: Settings, playlists, groups and What's new need the PIN.
                            if (vm.kidsActive && screen in KIDS_LOCKED && !vm.kidsUnlocked) {
                                KidsLock(vm, state)
                                return@AnimatedContent
                            }
                            pages.SaveableStateProvider(uid) { PageMemory(vm, uid) { when (screen) {
                                Screen.PLAYLISTS -> PlaylistsScreen(vm, state)
                                Screen.LIBRARY -> LibraryScreen(vm, state, onPlay = ::play)
                                Screen.SERIES -> SeriesScreen(vm, state, onPlay = ::play)
                                Screen.DETAILS -> DetailsScreen(vm, state, onPlay = ::play)
                                Screen.GUIDE -> GuideScreen(vm, state, onPlay = ::play)
                                Screen.SETTINGS -> SettingsScreen(vm, state)
                                Screen.GROUPS -> GroupsScreen(vm, state)
                                Screen.SYNC -> SyncScreen(vm, state)
                                Screen.NOTICES -> NoticesScreen(vm, state, onPlay = ::play)
                                Screen.KIDS -> KidsScreen(vm, state)
                                Screen.LOCKS -> LocksScreen(vm, state)
                                Screen.PROFILES -> ProfilesScreen(vm, state)
                                Screen.REMOTE -> RemoteScreen(vm, state)
                                Screen.PRAYER -> PrayerScreen(vm, state)
                                Screen.DOWNLOADS -> DownloadsScreen(vm, state, onPlay = ::play)
                                Screen.ARRANGE -> ArrangeScreen(vm)
                                Screen.RECORDINGS -> RecordingsScreen(vm, state, onPlay = ::play)
                                Screen.MORE -> MoreScreen(vm, state)
                                Screen.ADDONS -> AddonsScreen(vm, state, onPlay = ::play)
                                Screen.PERSON -> PersonScreen(vm, state)
                                Screen.SPORTS -> SportsScreen(vm, state, onPlay = ::play)
                            } } }
                        } }
                        // Cards and the mini player stay above the bottom bar.
                        Box(Modifier.fillMaxSize().padding(bottom = if (shell == ShellMode.BAR) BAR_HEIGHT else 0.dp)) {
                        // Prayer time reminder (Settings → Prayer times), over whatever is on screen.
                        val prayer by app.falak.player.PrayerAlerts.current.collectAsStateWithLifecycle()
                        // (12.2) One under the other, and only when nothing else has the screen: not over the guide's cards, the
                        // playlist panel, or a page that asks who is watching. They wait, and come once it is closed.
                        // (A window of the page's own is open: the page has lost the focus, and the card behind it would be two at once.)
                        val inFocus = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused || android.os.Build.FINGERPRINT == "robolectric"
                        val free = inFocus && !picking && !vm.choosingPlaylist && !vm.startingUp && Guide.steps == null && !vm.switcherOpen
                        NoticeStack {
                        PrayerBanner(prayer.takeIf { free }, paused = false) { app.falak.player.PrayerAlerts.dismiss() }
                        // A programme reminder or alert word: "Watch now" plays the channel.
                        val alert by app.falak.player.ProgramAlerts.current.collectAsStateWithLifecycle()
                        // (11.3: not over "Who's watching?": it could open a channel before anyone is chosen.)
                        ProgramAlertCard(
                            alert.takeIf { free },
                            keysHint = false,
                            onWatch = { a ->
                                app.falak.player.ProgramAlerts.dismiss()
                                vm.channelForAlert(a)?.let { (list, ch) -> play(list, ch) }
                            },
                            onDismiss = { app.falak.player.ProgramAlerts.dismiss() },
                            autoSwitch = state.settings.reminderSwitch && !vm.kidsActive,
                        )
                        // Subscription watch: ending within a week, once a day on the lists (a reminder comes first).
                        val subscriptionNote = vm.account
                            ?.takeIf { free && vm.screen == Screen.LIBRARY && !vm.accountNoteHidden && alert == null && !vm.kidsActive && !vm.choosingProfile }
                            ?.let { a ->
                                val format = app.falak.player.data.AppDates.date(this@MainActivity)
                                app.falak.player.data.Accounts.warning(a, System.currentTimeMillis(), { format.format(java.util.Date(it)) })
                                    ?.let { w -> if (state.playlists.size > 1) "${vm.playlist?.name.orEmpty()}: $w" else w }
                            }
                        SubscriptionCard(subscriptionNote) { vm.hideAccountNote() }
                        }
                        // Back from a live channel: it carries on small in a corner (Settings → Mini player).
                        val mini by MiniPlayerState.request.collectAsStateWithLifecycle()
                        // (12.1) Glass: on its Live TV page the channel goes on in the page's own picture (rememberStagePicture).
                        val onStage = isGlass() && s.livePreview && vm.screen == Screen.LIBRARY && vm.section == Section.LIVE && vm.query.isBlank() && !cinemaSearchOpen
                        mini?.takeIf { !picking && !onStage }?.let { m ->
                            if (m.playlistId != vm.playlist?.id) {
                                // Another playlist opened meanwhile: its channel isn't this one's.
                                LaunchedEffect(m) { MiniPlayerState.close() }
                            } else {
                                androidx.compose.runtime.key(m) {
                                    MiniPlayer(
                                        m,
                                        onOpen = { openMini(m) },
                                        // TVs: the remote goes back to the channel in the list.
                                        onClose = {
                                            MiniPlayerState.close()
                                            if (tv) vm.onMiniClosed(m.channel.id)
                                        },
                                    )
                                }
                            }
                        }
                        }
                        // One small picture at a time: the guide's preview takes over from the mini player.
                        LaunchedEffect(vm.guidePreview) { if (vm.guidePreview != null) MiniPlayerState.close() }
                        // Kids screen time up, or bedtime: its page, over everything (nothing plays meanwhile).
                        val kidsBlock by app.falak.player.data.KidsClock.blocked.collectAsStateWithLifecycle()
                        kidsBlock?.takeIf { vm.kidsActive }?.let { b ->
                            LaunchedEffect(b) {
                                MiniPlayerState.close()
                                vm.guidePreview = null
                            }
                            KidsTimePage(b, state) { app.falak.player.data.KidsClock.dismiss() }
                        }
                        // (8.92) The quick playlist switcher.
                        if (vm.switcherOpen) PlaylistSwitcher(vm, state, onDismiss = { vm.switcherOpen = false })
                        // The guide, over everything (when one is running).
                        GuideOverlay { vm.openSettingsAt(it) }
                    }
                    // The guide to the main buttons (after the welcome page, or asked for in Settings), and
                    // after an update, where its big changes are (AppChanges): once the lists are on screen.
                    // A playlist just added (8.57): "What do you want to see?" first, once its lists are ready.
                    LaunchedEffect(vm.offerGroupsFor, vm.playlist?.id, vm.index, vm.loading, vm.screen) {
                        val id = vm.offerGroupsFor ?: return@LaunchedEffect
                        if (vm.playlist?.id != id || vm.loading || vm.startingUp || vm.screen != Screen.LIBRARY) return@LaunchedEffect
                        if (app.falak.player.data.Kind.entries.none { vm.index.groupsOf(it).isNotEmpty() }) return@LaunchedEffect
                        vm.offerGroupsFor = null
                        vm.groupsFirstTime = true
                        vm.settingsPage = null
                        vm.screen = Screen.GROUPS
                    }
                    val listsShown = vm.screen == Screen.LIBRARY && vm.playlist != null && !vm.startingUp && !vm.kidsActive &&
                        !(vm.choosingProfile && vm.profilesWanted(state)) && vm.offerGroupsFor == null && !vm.groupsFirstTime
                    val onTv = isTv()
                    // (12.0, the owner: on the TV the remote wasn't on it, and where is it when the app opens on the last
                    // channel?) Only with the lists really in front: not under the player that is about to open or is open.
                    val inFront by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
                    val listsInFront = listsShown && vm.autoPlay == null && inFront == androidx.lifecycle.Lifecycle.State.RESUMED
                    LaunchedEffect(listsInFront, state.settings.tourDue, state.settings.seenVersion, vm.changesAgain) {
                        if (!Guide.auto || !listsInFront || Guide.steps != null) return@LaunchedEffect
                        val current = BuildConfig.VERSION_NAME
                        val s = vm.state.value.settings
                        if (!s.tourDue && s.seenVersion == current && !vm.changesAgain) return@LaunchedEffect
                        // The pages settle and the buttons say where they are.
                        kotlinx.coroutines.delay(1_200)
                        // (The player on its way, or a window over the page: after them. Leaving the lists ends this wait.)
                        if (android.os.Build.FINGERPRINT != "robolectric") while (fromPlayer || !hasWindowFocus()) kotlinx.coroutines.delay(300)
                        val now = vm.state.value.settings
                        // Where the remote was, for when it closes: a card, or the menu.
                        val inMenu = MenuFocus.inMenu
                        val remoteBack = { if (onTv) vm.remoteBack(inMenu) }
                        when {
                            now.tourDue -> Guide.start(Guide.tour(onTv)) {
                                vm.updateSettings { it.copy(tourDue = false, seenVersion = current) }
                                remoteBack()
                            }
                            vm.changesAgain || now.seenVersion != current -> {
                                val again = vm.changesAgain
                                vm.changesAgain = false
                                val notes = if (again) {
                                    val latest = app.falak.player.data.AppChanges.BIG.lastOrNull()?.version
                                    app.falak.player.data.AppChanges.BIG.filter { it.version == latest }
                                } else {
                                    app.falak.player.data.AppChanges.since(now.seenVersion.ifEmpty { app.falak.player.data.AppChanges.FIRST_NOTED }, current)
                                }
                                val seen = { vm.updateSettings { it.copy(seenVersion = current) } }
                                if (notes.isEmpty()) {
                                    seen()
                                } else {
                                    val version = notes.last().version
                                    Guide.start(
                                        listOf(GuideStep(emptyList(), "What's new in $version", "A few things work differently now. Here's where.")) +
                                            notes.map { GuideStep(it.keys, it.title, it.text) },
                                    ) {
                                        seen()
                                        remoteBack()
                                    }
                                }
                            }
                        }
                    }
                    // Left alone for a while on the lists: the ambient screen.
                    LaunchedEffect(Unit) {
                        while (true) {
                            kotlinx.coroutines.delay(15_000)
                            val idle = android.os.SystemClock.elapsedRealtime() - lastInput
                            val calm = vm.screen in AMBIENT_SCREENS && !vm.choosingProfile && vm.guidePreview == null &&
                                vm.listSheetFor == null && !vm.confirmExit && MiniPlayerState.request.value == null &&
                                // 8.44: not over a channel playing small on the page (Live TV's list on a TV):
                                // that is someone watching, and it went on playing under the pictures.
                                !repo.previewOpen &&
                                // 8.57 (the owner: it came up while he was searching): typing on the keyboard,
                                // and touches in a window over the page, never reach onUserInteraction. So not
                                // while searching, while the keyboard is up, or while a window has the focus.
                                vm.query.isBlank() && !cinemaSearchOpen && !vm.searchFocused && hasWindowFocus() && !keyboardUp()
                            if (!ambient && vm.state.value.settings.ambient && idle >= AMBIENT_IDLE_MS && calm &&
                                lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                            ) {
                                ambient = true
                            }
                        }
                    }
                    if (ambient) {
                        val slides = remember {
                            ambientSlides(vm.index.movies, vm.index.series, vm.heroArt, vm.currentExclusions())
                        }
                        AmbientScreen(slides, paused = null) { leaveAmbient() }
                    }
                    vm.listSheetFor?.let { ch ->
                        val inSaved = vm.screen == Screen.LIBRARY && vm.section == Section.FAVORITES && vm.query.isBlank()
                        ItemSheet(vm, state, ch, orderInList = if (inSaved) vm.savedList else null) { vm.listSheetFor = null }
                    }
                    vm.guideFixFor?.let { ch -> GuideFixDialog(vm, ch) { vm.guideFixFor = null } }
                    vm.recordFor?.let { ch -> RecordChannelDialog(vm, ch, vm.epg.value) { vm.recordFor = null } }
                    vm.editFor?.let { ch -> ChannelEditDialog(vm, ch) { vm.editFor = null } }
                    // A fresh start: the channel watched last plays again.
                    // (Once the profile is chosen; the Kids profile only gets its own groups.)
                    vm.autoPlay?.takeIf { !(vm.choosingProfile && vm.profilesWanted(state)) }?.let { (list, ch) ->
                        LaunchedEffect(ch.id) {
                            vm.autoPlay = null
                            if (ch.group.isEmpty() || ch.group !in vm.currentExclusions()) play(list, ch)
                        }
                    }
                    if (vm.confirmExit) {
                        ExitDialog(
                            onStay = { vm.confirmExit = false },
                            onExit = {
                                vm.confirmExit = false
                                // Closed on purpose: next time it opens like a fresh start (last channel, profiles).
                                repo.autoPlayChecked = false
                                // (11.7) All of it, whatever is under this screen.
                                finishAffinity()
                            },
                        )
                    }
                    // Back from a page opened in the player's Menu: play again what was playing.
                    vm.resumePlayerAt?.let { i ->
                        LaunchedEffect(i) {
                            vm.resumePlayerAt = null
                            if (repo.playQueue.isNotEmpty()) {
                                MiniPlayerState.close()
                                fromPlayer = true
                                startActivity(
                                    Intent(this@MainActivity, PlayerActivity::class.java)
                                        .putExtra(PlayerActivity.EXTRA_INDEX, i.coerceIn(0, repo.playQueue.lastIndex)),
                                )
                            }
                        }
                    }
                    // (12.2) An update found by the app itself waits for a quiet moment on the lists: its window came up over
                    // whatever was open (another window, the keyboard, "Who's watching?", What's new).
                    var offerUpdate by remember { mutableStateOf(false) }
                    LaunchedEffect(vm.update, vm.updateAsked) {
                        offerUpdate = false
                        if (vm.update == null) return@LaunchedEffect
                        if (!vm.updateAsked && android.os.Build.FINGERPRINT != "robolectric") {
                            while (!quietOnLists()) kotlinx.coroutines.delay(700)
                        }
                        offerUpdate = true
                    }
                    UpdateDialogs(vm, offerUpdate)
                    LaunchedEffect(Unit) { vm.checkForUpdates(manual = false) }
                }
                }
            }
        }
    }

    /** Nothing in front of the lists: no window, card, guide or keyboard, and nobody typing (for windows that come by themselves). */
    private fun quietOnLists(): Boolean {
        val s = vm.state.value.settings
        return hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && !fromPlayer &&
            vm.screen == Screen.LIBRARY && vm.playlist != null && !vm.startingUp && !vm.loading && !vm.kidsActive &&
            !(vm.choosingProfile && vm.profilesWanted(vm.state.value)) && !vm.choosingPlaylist && vm.offerGroupsFor == null &&
            Guide.steps == null && !s.tourDue && s.seenVersion == BuildConfig.VERSION_NAME && !vm.switcherOpen && !ambient &&
            app.falak.player.ProgramAlerts.current.value == null && app.falak.player.PrayerAlerts.current.value == null &&
            vm.query.isBlank() && !cinemaSearchOpen && !vm.searchFocused && !keyboardUp()
    }

    /** Set when we open the player, so coming back from it isn't taken for a return to the app. */
    private var fromPlayer = false

    /** Opens What's new when started from a "New in …" notification, or resumes a film picked on the TV home screen. */
    private fun handleOpen(intent: Intent?) {
        intent?.getStringExtra(app.falak.player.data.TvHomeRow.EXTRA_PLAY)?.let { key ->
            intent.removeExtra(app.falak.player.data.TvHomeRow.EXTRA_PLAY)
            vm.playFromAlert(key.substringBefore('|'), key.substringAfter('|'))
            return
        }
        intent?.getStringExtra(app.falak.player.data.WatchNext.EXTRA_RESUME)?.let { key ->
            intent.removeExtra(app.falak.player.data.WatchNext.EXTRA_RESUME)
            vm.resumeFromHome(key)
            return
        }
        // A reminder's notification: play its channel.
        val alertChannel = intent?.getStringExtra(app.falak.player.AlertAlarm.EXTRA_CHANNEL)
        val alertPlaylist = intent?.getStringExtra(app.falak.player.AlertAlarm.EXTRA_PLAYLIST)
        if (intent != null && alertChannel != null && alertPlaylist != null) {
            intent.removeExtra(app.falak.player.AlertAlarm.EXTRA_CHANNEL)
            intent.removeExtra(app.falak.player.AlertAlarm.EXTRA_PLAYLIST)
            app.falak.player.ProgramAlerts.dismiss()
            vm.playFromAlert(alertPlaylist, alertChannel)
            return
        }
        intent?.getStringExtra(app.falak.player.AppShortcuts.EXTRA)?.let { what ->
            intent.removeExtra(app.falak.player.AppShortcuts.EXTRA)
            vm.openShortcut(what)
            return
        }
        intent?.getStringExtra(app.falak.player.data.Notifier.EXTRA_OPEN)?.let { where ->
            repo.autoPlayChecked = true // opened for What's new: don't start a channel over it
            vm.autoPlay = null
            intent.removeExtra(app.falak.player.data.Notifier.EXTRA_OPEN)
            vm.navigate(where)
        }
    }

    /**
     * (11.7, the owner: he came back to the app, something else was open, and Back led to what he had left) The app is
     * open once. Android can put a second copy of this screen over the first and its player: opened by the TV's home
     * screen, by a notification, or by an icon when the app had been started another way. That copy goes: what was
     * asked for is passed on to the first one (which closes a player over it); nothing asked for, what was open shows.
     */
    private fun stepAside(): Boolean {
        if (isTaskRoot) return false
        val me = android.content.ComponentName(this, MainActivity::class.java)
        val tasks = runCatching { getSystemService(android.app.ActivityManager::class.java).appTasks }.getOrNull().orEmpty()

        @Suppress("DEPRECATION")
        val under = tasks.firstOrNull { runCatching { it.taskInfo.id == taskId }.getOrDefault(false) }?.taskInfo?.baseActivity
        // (The screen underneath is another app's: then this is the only one.)
        if (under == null || under.packageName != packageName) return false
        val asked = ASKED_FOR.any { intent.hasExtra(it) }
        app.falak.player.FreezeWatch.note("opened again" + if (asked) ": something asked for" else "")
        val ask = Intent(intent).setClass(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        finish()
        when {
            under == me -> if (asked) startActivity(ask)
            // A phone, a channel in the small window (picture-in-picture): the player stands alone there, and Android put
            // this screen into that window. The lists come to the front beside it, as by the app's icon.
            else -> {
                val lists = tasks.firstOrNull { t -> runCatching { t.taskInfo.baseActivity == me }.getOrDefault(false) }
                when {
                    lists == null -> startActivity(ask.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
                    asked -> lists.startActivity(this, ask, null)
                    else -> lists.moveToFront()
                }
            }
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpen(intent)
    }

    // ---- voice search ----

    private val voiceLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (!heard.isNullOrEmpty()) vm.heardSearch(heard)
    }

    /** Starts voice search, or null on devices without a speech recognizer (some TV boxes). */
    private val voiceSearch: (() -> Unit)? by lazy {
        val probe = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        val there = forceVoiceForTest || packageManager.queryIntentActivities(probe, 0).isNotEmpty()
        if (there) ::startVoiceSearch else null
    }

    private fun startVoiceSearch() {
        if (vm.playlist == null) return
        val lang = VoiceSearch.language(vm.state.value.settings.voiceLang)
        try {
            voiceLauncher.launch(VoiceSearch.intent(lang))
        } catch (e: android.content.ActivityNotFoundException) {
            // The recognizer went away (disabled since): nothing to do.
        }
    }

    /**
     * Android 13+: may notifications be shown? Asked once, with the first reminder, alert word or followed series (11.4; until then the
     * question came over the welcome page, before there was anything to be told about). Settings' "Tell me what's new" asks too.
     */
    private val notifyPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    private fun askForNotificationsOnce() {
        val s = vm.state.value.settings
        if (android.os.Build.VERSION.SDK_INT < 33 || s.askedNotify) return
        // On a TV the reminder shows in the app; its notifications aren't seen there.
        if (detectTv(this)) return
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        vm.updateSettings { it.copy(askedNotify = true) }
        if (!granted) notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onResume() {
        super.onResume()
        askingOutside = false
        ScreenReader.check(this)
        // (10.5) What's new: entries older than 48 h leave.
        repo.dropOldNotices()
        // Downloads left waiting (the app was closed) carry on.
        app.falak.player.OfflineCenter.resumeWaiting()
        // A page asked for from inside the player (Menu: Films, Series, Settings…).
        repo.pendingNav?.let { where ->
            repo.pendingNav = null
            val back = repo.pendingReturnIndex
            repo.pendingReturnIndex = null
            vm.navigate(where)
            // Settings, the guide or What's new from the player: Back there returns to the player.
            vm.backToPlayer = back
        }
        FreezeWatch.note(if (fromPlayer) "back from the player" else "app in front")
        // Ramadan's Suhoor reminder (phones): planned again whenever the app is opened.
        app.falak.player.SuhoorAlarm.plan(this, repo)
        vm.onReturnFromPlayer()
        // Leaving a film or channel must not start a playlist reload: only a return to the app
        // from elsewhere (it may have sat in the background for hours) checks for a stale playlist.
        if (fromPlayer) fromPlayer = false else vm.refreshIfStale()
        vm.keepGuideFresh(true)
    }

    /** How deep a page sits, so transitions know which way to slide. */
    private fun depth(s: Screen): Int = when (s) {
        Screen.PLAYLISTS -> 0
        Screen.LIBRARY -> 1
        Screen.SERIES, Screen.DETAILS, Screen.GUIDE, Screen.NOTICES, Screen.DOWNLOADS, Screen.RECORDINGS, Screen.MORE, Screen.ADDONS, Screen.SPORTS -> 2
        Screen.SETTINGS -> 3
        Screen.GROUPS, Screen.SYNC, Screen.KIDS, Screen.LOCKS, Screen.PROFILES, Screen.REMOTE, Screen.PRAYER -> 4
        Screen.ARRANGE, Screen.PERSON -> 5
    }

    // ---- ambient screen ----

    private var ambient by mutableStateOf(false)
    private var lastInput = android.os.SystemClock.elapsedRealtime()

    /** The on-screen keyboard is up (someone is typing). */
    private fun keyboardUp(): Boolean =
        androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true

    private fun leaveAmbient() {
        ambient = false
        lastInput = android.os.SystemClock.elapsedRealtime()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInput = android.os.SystemClock.elapsedRealtime()
    }

    /** While the ambient screen shows, the first key only brings the lists back. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (ambient) {
            if (event.action == android.view.KeyEvent.ACTION_UP) leaveAmbient()
            return true
        }
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            NavKeys.last = event.keyCode
            NavKeys.lastAt = event.eventTime
            if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK || event.keyCode == android.view.KeyEvent.KEYCODE_MENU) vm.stayedHere()
        }
        // The remote's search (microphone) key, when Android passes it to the app: voice search.
        // Without a speech recognizer (some TV boxes) the key opens the search box instead (8.48).
        val speak = voiceSearch
        if (event.keyCode == android.view.KeyEvent.KEYCODE_SEARCH && vm.playlist != null) {
            if (event.action == android.view.KeyEvent.ACTION_UP) speak?.invoke() ?: vm.openSearch()
            return true
        }
        // (10.5) The remote's Menu key: up to the menu along the top (TV); Grid's own menu on its lists (11.3).
        if (event.keyCode == android.view.KeyEvent.KEYCODE_MENU && event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            MenuFocus.menuKey()
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        vm.savePlaces()?.let { outState.putBundle(SavedPlaces.KEY, it) }
    }

    override fun onStop() {
        vm.keepGuideFresh(false)
        super.onStop()
        vm.writeTvRow()
        // (11.3) Kids mode: whoever comes back finds Settings behind the PIN again.
        if (!fromPlayer && !askingOutside && !isChangingConfigurations) vm.kidsUnlocked = false
    }

    /** A page of Android's was opened for an answer (choosing a file or a photo): that isn't leaving the app. */
    private var askingOutside = false

    @Deprecated("Android's own; every page opened for an answer goes through it")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode >= 0) askingOutside = true
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onDestroy() {
        if (app.falak.player.sync.RemoteBridge.handler === remoteHandler) app.falak.player.sync.RemoteBridge.handler = null
        super.onDestroy()
    }

    /** The phone remote's requests (on the main thread). */
    private val remoteHandler = object : app.falak.player.sync.RemoteHandler {
        override fun library(): Pair<app.falak.player.data.LibraryIndex, Set<String>>? {
            if (vm.playlist == null || vm.choosingProfile || vm.index.all.isEmpty()) return null
            return vm.index to vm.currentExclusions()
        }

        override fun play(list: List<Channel>, ch: Channel) = this@MainActivity.play(list, ch)

        override fun openSeries(ch: Channel) {
            toFront()
            vm.openSeries(ch)
        }

        override fun search(text: String) {
            toFront()
            vm.screen = Screen.LIBRARY
            vm.group = null
            vm.query = text
        }

        override fun handOff(playlistId: String, item: app.falak.player.data.HandItem) {
            toFront()
            vm.playHandedOff(playlistId, item)
        }

        override fun home() {
            toFront()
            vm.screen = Screen.LIBRARY
            vm.section = Section.HOME
            vm.group = null
            vm.query = ""
        }
    }

    /** Closes the player if it's on top, so this screen shows. */
    private fun toFront() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    /** The mini player back to full screen, with the list it was zapping through. */
    private fun openMini(m: MiniPlayerState.Request) {
        vm.backToPlayer = null
        repo.playQueue = m.list
        fromPlayer = true
        // 8.61: it grows from its corner, its picture shown until the full player's comes.
        PreviewHandoff.grab(m.channel.id) { from ->
            MiniPlayerState.close()
            val intent = Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, m.index)
            if (from != null && from.width() > 0 && from.height() > 0) {
                startActivity(intent, android.app.ActivityOptions.makeScaleUpAnimation(window.decorView, from.left, from.top, from.width(), from.height()).toBundle())
            } else {
                startActivity(intent)
            }
        }
    }

    private fun play(list: List<Channel>, channel: Channel) {
        // Kids screen time used up, or bedtime: its page instead of the player.
        if (vm.kidsActive) {
            app.falak.player.data.KidsClock.state(this, vm.state.value.settings).block?.let {
                app.falak.player.data.KidsClock.stop(it)
                return
            }
        }
        MiniPlayerState.close()
        vm.backToPlayer = null // something new is playing: no detour to go back to
        vm.prepareQueue(list, channel)
        val index = list.indexOf(channel).coerceAtLeast(0)
        if (vm.state.value.settings.player == app.falak.player.player.Engine.EXTERNAL.key) {
            // "Another app" chosen in Settings: hand the stream straight to it (a downloaded copy
            // as the file itself, with permission to read it).
            val saved = app.falak.player.OfflineCenter.fileFor(channel, vm.playlist?.id)
            val uri = saved?.let { androidx.core.content.FileProvider.getUriForFile(this, "$packageName.offline", it) }
                ?: android.net.Uri.parse(channel.url)
            val intent = app.falak.player.player.ExternalPlayer.intent(
                uri, channel.name, channel.userAgent.ifBlank { vm.playlist?.userAgent.orEmpty() }, channel.referrer,
            )
            try {
                startActivity(intent)
                return
            } catch (e: Exception) {
                android.widget.Toast.makeText(this, "No other video player is installed; using the built-in one.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        fromPlayer = true
        // 8.61: a channel already playing small grows to full screen from there, its picture shown at once.
        PreviewHandoff.grab(channel.id) { from ->
            val intent = Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, index)
            if (from != null && from.width() > 0 && from.height() > 0) {
                val zoom = android.app.ActivityOptions.makeScaleUpAnimation(window.decorView, from.left, from.top, from.width(), from.height())
                startActivity(intent, zoom.toBundle())
            } else {
                startActivity(intent)
            }
        }
    }
}

/** What another app or a notification can open the app for (see [MainActivity.handleOpen]). */
private val ASKED_FOR = listOf(
    app.falak.player.data.TvHomeRow.EXTRA_PLAY,
    app.falak.player.data.WatchNext.EXTRA_RESUME,
    app.falak.player.AlertAlarm.EXTRA_CHANNEL,
    app.falak.player.AppShortcuts.EXTRA,
    app.falak.player.data.Notifier.EXTRA_OPEN,
)

@Composable
private fun UpdateDialogs(vm: LibraryViewModel, offer: Boolean) {
    vm.update?.takeIf { offer }?.let { info ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("Update available") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(info.title, style = MaterialTheme.typography.titleMedium)
                    if (info.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(info.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "It downloads here and installs in one tap. Your settings, playlists and favorites stay.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.installUpdate() }) { Text("Update") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissUpdate() }) { Text("Later") }
            },
        )
    }
    vm.updateProgress?.let { part ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading the update") },
            text = {
                Column {
                    if (part >= 0f) {
                        ProgressLine(part, Modifier.fillMaxWidth().height(4.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("${(part * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Starting…", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("You can carry on watching: Android's installer opens when it's done.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = { TextButton(onClick = { vm.hideUpdateProgress() }) { Text("Hide") } },
        )
    }
    vm.updateMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.updateMessage = null },
            // (8.99) "Settings → Fix a problem & help → Check for updates" in it is a button.
            text = {
                HintText(
                    msg,
                    onOpen = { t ->
                        vm.updateMessage = null
                        vm.openSettingsAt(t)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = { TextButton(onClick = { vm.updateMessage = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun PlaylistsScreen(vm: LibraryViewModel, state: AppState) {
    val addonLinks = if (Addons.enabled) state.settings.addons else emptyList()
    var adding by remember { mutableStateOf(state.playlists.isEmpty() && addonLinks.isEmpty()) }
    // (11.4) A TV adds from the phone (AddFromPhonePage); this window is what its "Type it with the remote" opens.
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(addAddonForTest, addPortalForTest, typePlaylistForTest) {
        if (addAddonForTest || addPortalForTest || typePlaylistForTest) {
            adding = true
            typing = true
        }
    }
    LaunchedEffect(vm.addPlaylistAsked) {
        if (vm.addPlaylistAsked) {
            vm.addPlaylistAsked = false
            adding = true
        }
    }
    LaunchedEffect(addonLinks) { vm.addons.readNames(addonLinks) }
    var toDelete by remember { mutableStateOf<Playlist?>(null) }
    var toRename by remember { mutableStateOf<Playlist?>(null) }
    // Combining playlists: a new combined one (true), or one being edited.
    var combiningNew by remember { mutableStateOf(false) }
    var combineEdit by remember { mutableStateOf<Playlist?>(null) }
    val tv = isTv()

    BackHandler(enabled = vm.playlist != null || vm.hasBehind) { vm.back() }

    if (adding && tv) {
        AddFromPhonePage(vm, state, watching = !typing, onType = { typing = true }) { adding = false }
    } else Column(Modifier.fillMaxSize().padding(horizontal = if (tv) 56.dp else 22.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(if (tv) 44.dp else 38.dp)
            Spacer(Modifier.weight(1f))
            Row(Modifier.offset(x = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tv) Clock(Modifier.padding(horizontal = 8.dp))
                IconButton(onClick = { vm.screen = Screen.SETTINGS }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = Paper)
                }
            }
        }
        Spacer(Modifier.height(if (tv) 40.dp else 28.dp))
        Wordmark(if (tv) 46 else 38)
        Spacer(Modifier.height(8.dp))
        Text(
            "Live TV, films and series from your own playlists.",
            fontFamily = Serif,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = Muted,
        )
        Spacer(Modifier.height(30.dp))
        if (tv) {
            Row(verticalAlignment = Alignment.Bottom) {
                Kicker("Your playlists", color = Muted)
                Spacer(Modifier.weight(1f))
                GhostButton("Devices", Icons.Filled.Share) { vm.screen = Screen.SYNC }
                Spacer(Modifier.width(10.dp))
                PaperButton("Add playlist", Icons.Filled.Add) { adding = true }
            }
        } else {
            // Phone: the two buttons share a row of their own, equal width, above the list's title.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaperButton("Add playlist", Icons.Filled.Add, Modifier.weight(1f)) { adding = true }
                GhostButton("Devices", Icons.Filled.Share, Modifier.weight(1f)) { vm.screen = Screen.SYNC }
            }
            Spacer(Modifier.height(24.dp))
            Kicker("Your playlists", color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        Rule()
        if (state.playlists.isEmpty() && addonLinks.isEmpty()) {
            Text(
                "Add what your provider gave you (a username and password, or a link) to begin. The Player doesn't come with any channels.",
                fontFamily = Sans,
                fontSize = 14.sp, lineHeight = 20.sp,
                color = Muted,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        }
        LazyColumn {
            items(state.playlists, key = { it.id }) { p ->
                val current = p.id == vm.playlist?.id
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .focusRing(shape)
                        .clip(shape)
                        .clickable { vm.open(p) }
                        .padding(vertical = 16.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (p.isCombined) {
                            "COMBINED"
                        } else if (p.isPortal) {
                            "PORTAL"
                        } else {
                            when (p.type) {
                                SourceType.M3U_URL -> "M3U"
                                SourceType.M3U_FILE -> "FILE"
                                SourceType.XTREAM -> "XTREAM"
                            }
                        },
                        style = Tabular.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        color = Faint,
                        maxLines = 1,
                        modifier = Modifier.width(84.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper, maxLines = 1)
                        if (p.isCombined) {
                            // What it puts together.
                            val names = p.sources.mapNotNull { id -> state.playlists.firstOrNull { it.id == id }?.name }
                            Text(
                                if (names.isEmpty()) "Its playlists were removed" else names.joinToString(" + "),
                                fontFamily = Sans,
                                fontSize = 12.sp,
                                color = Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (current) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                LiveDot(6.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Open now", fontFamily = Sans, fontSize = 12.sp, color = Muted)
                            }
                        }
                    }
                    IconButton(onClick = { if (p.isCombined) combineEdit = p else toRename = p }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit", tint = Faint)
                    }
                    IconButton(onClick = { toDelete = p }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Remove", tint = Faint)
                    }
                }
                Rule()
            }
            // Stremio (10.8, the owner: every add-on inside one entry): one line for all the add-ons, whatever each does.
            if (addonLinks.isNotEmpty()) {
                item(key = "__stremio") {
                    val shape = RoundedCornerShape(8.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .focusRing(shape)
                            .clip(shape)
                            .clickable { vm.openStremio() }
                            .padding(vertical = 16.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "ADD-ONS",
                            style = Tabular.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                            color = Faint,
                            maxLines = 1,
                            modifier = Modifier.width(84.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text("Stremio", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper, maxLines = 1)
                            Text(
                                stremioLine(state.settings, vm.addons),
                                fontFamily = Sans,
                                fontSize = 12.sp,
                                color = Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        // Adding, switching off and removing add-ons is inside it.
                        IconButton(onClick = { vm.openStremio(manage = true) }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Add-ons in Stremio", tint = Faint)
                        }
                    }
                    Rule()
                }
            }
            item(key = "__credit") {
                Text(
                    "Made by Ahmed",
                    fontFamily = Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = Faint,
                    modifier = Modifier.padding(top = 28.dp, bottom = 12.dp),
                )
            }
        }
    }

    // Combining needs two playlists of your own (not combined ones).
    val canCombine = state.playlists.count { !it.isCombined } >= 2
    if (adding && (!tv || typing)) {
        AddPlaylistDialog(
            vm,
            addonLinks,
            onCombine = if (canCombine) ({ adding = false; typing = false; combiningNew = true }) else null,
            startWithAddon = addAddonForTest,
            startWithPortal = addPortalForTest,
        ) { added ->
            // (A TV that typed nothing goes back to the page with the code.)
            typing = false
            if (added || !tv) adding = false
        }
    }
    if (combiningNew) CombineDialog(vm, state, null) { combiningNew = false }
    combineEdit?.let { p -> CombineDialog(vm, state, p) { combineEdit = null } }

    LaunchedEffect(editPlaylistForTest) {
        if (editPlaylistForTest) toRename = state.playlists.firstOrNull { !it.isCombined }
    }
    toRename?.let { p -> AddPlaylistDialog(vm, addonLinks, existing = p) { toRename = null } }
    // (8.93) Settings → Playlists → Edit opens the same window here.
    LaunchedEffect(vm.editAsked) {
        val p = vm.editAsked?.let { id -> state.playlists.firstOrNull { it.id == id } } ?: return@LaunchedEffect
        vm.editAsked = null
        if (p.isCombined) combineEdit = p else toRename = p
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Remove ${p.name}?") },
            text = {
                // Combined playlists it is part of carry on without it.
                val partOf = state.playlists.filter { it.isCombined && p.id in it.sources }.map { it.name }
                Text(
                    "Its saved items and history will be deleted too." +
                        if (partOf.isEmpty()) "" else " ${partOf.joinToString(", ")} won't include it any more.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.remove(p); toDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

/** A combined playlist: new ([existing] null) or one being changed. */
@Composable
private fun CombineDialog(vm: LibraryViewModel, state: AppState, existing: Playlist?, onClose: () -> Unit) {
    val choices = state.playlists.filter { !it.isCombined }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    val picked = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(existing?.sources.orEmpty()) } }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (existing == null) "Combine playlists" else "Edit ${existing.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "One list with the channels, films and series of the playlists you tick. Groups with the same name " +
                        "show as one; the same channel, film or series twice shows once.",
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = Muted,
                )
                Spacer(Modifier.height(4.dp))
                Field(name, { name = it }, if (existing == null) "Name (optional)" else "Name")
                Spacer(Modifier.height(4.dp))
                choices.forEach { p ->
                    CheckLine(p.name, p.id in picked) { on ->
                        if (on) picked.add(p.id) else picked.remove(p.id)
                        error = null
                    }
                }
                if (picked.size >= 2) {
                    Text(
                        "In this order: " + picked.mapNotNull { id -> choices.firstOrNull { it.id == id }?.name }.joinToString(" → ") +
                            ". When two have the same film, the first one's shows.",
                        fontFamily = Sans,
                        fontSize = 12.sp,
                        color = Faint,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val err = if (existing == null) vm.addCombined(name, picked.toList()) else vm.editCombined(existing, name, picked.toList())
                if (err == null) onClose() else error = err
            }) { Text(if (existing == null) "Combine" else "Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun AddPlaylistDialog(
    vm: LibraryViewModel,
    addonLinks: List<String>,
    onCombine: (() -> Unit)? = null,
    startWithAddon: Boolean = false,
    startWithPortal: Boolean = false,
    /** 8.59: a playlist to change (everything, not only its name); the window says "Edit" and "Save". */
    existing: Playlist? = null,
    /** true: added, or saved. */
    onClose: (Boolean) -> Unit,
) {
    // (11.4) In the words a provider's message uses; what most send, a username and password, is there first.
    var type by remember { mutableStateOf(existing?.type ?: SourceType.XTREAM) }
    // The MAC portal choice (8.33): stored as an M3U link playlist with a MAC address.
    var portal by remember { mutableStateOf(existing?.isPortal ?: startWithPortal) }
    var mac by remember { mutableStateOf(existing?.mac.orEmpty()) }
    // The fourth choice (GitHub version): an add-on, added with just its link.
    var addon by remember { mutableStateOf(existing == null && startWithAddon && Addons.enabled) }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    // A file playlist's url is the copy in the app's folder: nothing to show or type.
    var url by remember { mutableStateOf(existing?.url?.takeIf { existing.type != SourceType.M3U_FILE }.orEmpty()) }
    var user by remember { mutableStateOf(existing?.username.orEmpty()) }
    var pass by remember { mutableStateOf(existing?.password.orEmpty()) }
    var epg by remember { mutableStateOf(existing?.epgUrl.orEmpty()) }
    var ua by remember {
        mutableStateOf(existing?.userAgent?.takeUnless { existing.isPortal && it == app.falak.player.data.Portal.MAG_UA }.orEmpty())
    }
    var file by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) file = picked
    }

    if (addon) {
        AddAddonDialog(
            vm.addons,
            already = addonLinks,
            onAdd = { a ->
                vm.addAddon(a)
                onClose(true)
            },
            onDismiss = { onClose(false) },
            kinds = {
                SourceKinds(null, portal = false) { t, isPortal ->
                    if (t != null) {
                        type = t
                        portal = isPortal
                        addon = false
                    }
                }
            },
        )
        return
    }
    // Name, guide link and User-Agent: most people need none of them.
    var more by remember { mutableStateOf(existing != null && (existing.epgUrl.isNotBlank() || ua.isNotBlank())) }
    val submit: () -> Unit = {
        if (!busy) {
            busy = true
            error = null
            scope.launch {
                val err = if (existing == null) {
                    vm.addPlaylist(type, name, url, user, pass, epg, ua, file, portal = portal, mac = mac)
                } else {
                    vm.editPlaylist(existing, type, name, url, user, pass, epg, ua, file, portal = portal, mac = mac)
                }
                busy = false
                if (err == null) onClose(true) else error = err
            }
        }
    }
    // The keyboard's own key goes to the next line, and adds from the last one (a TV's keyboard covers the lines below).
    val last = if (more) null else submit
    val wide = isTv()
    AlertDialog(
        onDismissRequest = { if (!busy) onClose(false) },
        // (11.4) A TV's own width for a window (440 dp) put the choices in two rows and the window from edge to edge.
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = !wide),
        modifier = if (wide) Modifier.width(560.dp).padding(vertical = 16.dp) else Modifier,
        title = { Text(if (existing == null) "Add playlist" else "Edit ${existing.name}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (existing != null) {
                    Text(
                        "Change anything: a new server address from your provider, the login, the kind. " +
                            "Favorites, history and hidden groups stay.",
                        fontSize = 12.sp,
                        color = Muted,
                    )
                }
                SourceKinds(type, portal, addon = existing == null) { t, isPortal ->
                    if (t == null) {
                        addon = true
                    } else {
                        type = t
                        portal = isPortal
                    }
                    error = null
                }
                // Two or more playlists already: put them together in one list.
                if (onCombine != null && existing == null) {
                    TagChip("Combine my playlists…", selected = false, onClick = onCombine)
                }
                if (existing != null) Field(name, { name = it }, "Name")
                if (portal) {
                    Field(url, { url = it }, "Portal address (http://…/c/)", KeyboardType.Uri)
                    Field(mac, { mac = it }, "MAC address (00:1A:79:…)", onDone = last)
                    Text(
                        "The MAC address your provider activated for you. Live TV, films and series come from the portal.",
                        fontSize = 12.sp,
                        color = Muted,
                    )
                } else when (type) {
                    SourceType.M3U_URL ->
                        Field(url, { url = it }, "Playlist link (http://…)", KeyboardType.Uri, onDone = last)
                    SourceType.M3U_FILE ->
                        OutlinedButton(
                            onClick = {
                                try {
                                    picker.launch(arrayOf("*/*"))
                                } catch (e: ActivityNotFoundException) {
                                    error = "This device has no file picker. Use a link instead."
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                file?.lastPathSegment?.substringAfterLast('/')
                                    ?: if (existing?.type == SourceType.M3U_FILE) "Keep this file, or choose another" else "Choose the .m3u file",
                            )
                        }
                    SourceType.XTREAM -> {
                        Field(url, { url = it }, "Server address (http://…)", KeyboardType.Uri)
                        Field(user, { user = it }, "Username")
                        Field(pass, { pass = it }, "Password", KeyboardType.Password, password = true, onDone = last)
                    }
                }
                if (more) {
                    if (existing == null) Field(name, { name = it }, "Name (optional)")
                    Field(epg, { epg = it }, "TV guide (EPG) link (optional)", KeyboardType.Uri)
                    Field(ua, { ua = it }, "User-Agent (optional)", onDone = submit)
                } else {
                    MoreOptions { more = true }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = submit) { Text(if (busy) "Checking…" else if (existing == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onClose(false) }) { Text("Cancel") } },
    )
}

/** The Add window's lines few need, kept away until asked for. */
@Composable
private fun MoreOptions(onOpen: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.focusRing(shape).clip(shape).clickable(onClick = onOpen).tall(40.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("More options", fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Muted)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
    }
}

/**
 * The Add window's choices, in plain words (11.4): a username and password (Xtream), a link (M3U), a file (M3U), a MAC
 * address (a portal: an M3U link playlist with a MAC,
 * `onPick(M3U_URL, true)`) and (GitHub version) Add-on, which is null.
 */
@Composable
private fun SourceKinds(selected: SourceType?, portal: Boolean, addon: Boolean = true, onPick: (SourceType?, Boolean) -> Unit) {
    Text("What did your provider give you?", fontFamily = Sans, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
    ChipFlow {
        listOf(
            SourceType.XTREAM to "Username & password",
            SourceType.M3U_URL to "A link",
            SourceType.M3U_FILE to "A file",
        ).forEach { (t, label) ->
            TagChip(label, selected == t && !portal) { onPick(t, false) }
        }
        TagChip("A MAC address", selected == SourceType.M3U_URL && portal) { onPick(SourceType.M3U_URL, true) }
        if (Addons.enabled && addon) {
            TagChip("An add-on", selected == null) { onPick(null, false) }
        }
    }
}

/** Removing an add-on (from Stremio's Add-ons page). */
@Composable
internal fun RemoveAddonDialog(name: String, onRemove: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Remove $name?") },
        text = { Text("What it brings to Stremio goes, on your linked devices too. You can add it again with its link, or only switch it off.") },
        confirmButton = {
            TextButton(onClick = {
                onRemove()
                onClose()
            }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Screen tests: the Playlists page opens the Add window on its Add-on choice. */
@androidx.annotation.VisibleForTesting
internal var addAddonForTest by mutableStateOf(false)

/** Screen tests: a TV's Playlists page opens the Add window itself (its "Type it with the remote"). */
@androidx.annotation.VisibleForTesting
internal var typePlaylistForTest by mutableStateOf(false)

/** Screen tests: the Playlists page opens the Edit window of its first playlist. */
@androidx.annotation.VisibleForTesting
internal var editPlaylistForTest by mutableStateOf(false)

/** Screen tests: the Playlists page opens the Add window on its MAC portal choice. */
@androidx.annotation.VisibleForTesting
internal var addPortalForTest by mutableStateOf(false)

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboard: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    /** The last line: what a phone keyboard's Done does (null: it goes to the next line). */
    onDone: (() -> Unit)? = null,
) {
    // A TV's keyboard stays as it was: it stops listening to the remote when Next changes the line under it (tried on
    // an emulator, also with the keyboard hidden in between), so there the remote itself goes from line to line.
    val tv = isTv()
    val board = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val action = if (tv) ImeAction.Default else if (onDone != null) ImeAction.Done else ImeAction.Next
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = action),
        keyboardActions = if (onDone != null && !tv) KeyboardActions(onDone = { board?.hide(); onDone() }) else KeyboardActions.Default,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Pages the ambient screen may come up over (not Settings, the guide's preview or pages being typed in). */
private val AMBIENT_SCREENS = setOf(Screen.LIBRARY, Screen.SERIES, Screen.DETAILS, Screen.NOTICES, Screen.PLAYLISTS)

/** Screenshot tests: show voice search as if the device had a speech recognizer. */
@androidx.annotation.VisibleForTesting
internal var forceVoiceForTest = false
