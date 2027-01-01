package app.falak.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.falak.player.data.Account
import app.falak.player.data.AccountStore
import app.falak.player.data.Accounts
import app.falak.player.data.AppState
import app.falak.player.data.Playlist
import app.falak.player.data.PlaylistNotes
import app.falak.player.data.SourceType
import app.falak.player.data.StartPlaylist
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * (8.92) Several playlists, the owner's picks from the sketches: the "Which playlist?" page as the app opens
 * (Settings → Look & start → When the app opens → Ask every time) and a quick switcher (the TV menu's Playlists
 * icon; on a phone, a tap on the profile's picture) without going through the Playlists page.
 */

/** The kind of playlist in a word or two. */
internal fun playlistKind(p: Playlist): String = when {
    p.sources.isNotEmpty() -> "Combined"
    p.isPortal -> "MAC portal"
    p.type == SourceType.XTREAM -> "Xtream"
    p.type == SourceType.M3U_FILE -> "M3U file"
    else -> "M3U link"
}

/** The subscription's end as the provider last said it: [level] 0 = fine, 1 = ends within a week, 2 = ended. */
internal data class EndNote(val text: String, val level: Int)

internal fun endNote(a: Account?, now: Long, sayNoEnd: Boolean = false): EndNote? {
    if (a == null || a.checkedAt == 0L) return null
    if (!a.isActive) return EndNote(a.status, 2)
    val at = a.expires ?: return if (sayNoEnd) EndNote("No end date", 0) else null
    val days = Accounts.daysUntil(at, now)
    return when {
        days < 0 -> EndNote("Ended", 2)
        days == 0 -> EndNote("Ends today", 1)
        days <= 7 -> EndNote(if (days == 1) "Ends tomorrow" else "Ends in $days days", 1)
        else -> EndNote("Until " + SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date(at)), 0)
    }
}

/** What the provider said when this playlist was last open (kept on the device; nothing is asked here). */
@Composable
private fun rememberEndNote(p: Playlist, sayNoEnd: Boolean = false): EndNote? {
    val ctx = LocalContext.current
    return remember(p.id, p.url, p.username, p.mac) {
        AccountStore.get(ctx, p.id)?.takeIf { it.who == Accounts.owner(p) }?.let { endNote(it, System.currentTimeMillis(), sayNoEnd) }
    }
}

@Composable
private fun endColor(n: EndNote): Color = when (n.level) {
    // (11.3: by day the darker red, and green, of the app's own colours: the pale ones can't be read on a light page.)
    2 -> if (LocalPalette.current.dark) Color(0xFFE5484D) else Color(0xFFD01F35)
    1 -> Amber
    else -> Muted
}

/** The playlist's initials on a colour by its place in the list (neighbours never share one). */
@Composable
private fun PlaylistBadge(p: Playlist, size: Dp, place: Int) {
    val tint = ProfileTints[Math.floorMod(place, ProfileTints.size)]
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(tint), contentAlignment = Alignment.Center) {
        Text(
            initialsOf(p.name).ifEmpty { "•" },
            fontFamily = Sans,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.36f).sp,
            // (White on the light tints was hard to read.)
            color = Color(0xFF16130F),
            maxLines = 1,
        )
    }
}

/** The remote lands on [first] once the page or panel is up (it may take a frame or two). */
@Composable
private fun TakeFocus(first: FocusRequester) {
    LaunchedEffect(Unit) {
        repeat(8) {
            delay(50)
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
}

/** A playlist as one line: badge, name, kind · end date, a tag ("LAST WATCHED") and ✓ for the open one. */
@Composable
private fun PlaylistLine(p: Playlist, place: Int, tag: String?, current: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val end = rememberEndNote(p)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .background(Ink2)
            .then(if (current) Modifier.pickedLine(true, shape) else Modifier.border(1.dp, Hairline, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistBadge(p, 42.dp, place)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (tag != null) Kicker(tag)
            Text(p.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(playlistKind(p), fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1)
                if (end != null) {
                    Text("  ·  ", fontFamily = Sans, fontSize = 13.sp, color = Faint)
                    Text(end.text, fontFamily = Sans, fontSize = 13.sp, color = endColor(end), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (current) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Filled.Check, contentDescription = "Open now", tint = Signal, modifier = Modifier.size(22.dp))
        }
    }
}

/** There is something to change to: another playlist, or Stremio (10.8: with one playlist, a TV had no way to it but Settings). */
internal fun switchable(state: AppState): Boolean =
    state.playlists.size >= 2 || state.playlists.isNotEmpty() && app.falak.player.data.Addons.enabled && state.settings.addons.isNotEmpty()

/** Stremio as one line beside the playlists: the add-ons' picture, its name and which add-ons are in it. */
@Composable
private fun StremioLine(about: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .background(Ink2)
            .border(1.dp, Hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(StremioPalette.ink3), contentAlignment = Alignment.Center) {
            Icon(androidx.compose.ui.res.painterResource(app.falak.player.R.drawable.ic_nav_addons), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Stremio", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Paper, maxLines = 1)
            Text(about, fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Add a playlist", "Manage playlists"…: a plain line with an icon. */
@Composable
private fun ActionLine(label: String, icon: ImageVector, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Paper, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(label, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Paper)
    }
}

/** A TV card on the "Which playlist?" page. */
@Composable
private fun PlaylistCard(p: Playlist, place: Int, last: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val end = rememberEndNote(p)
    Column(
        modifier
            .width(196.dp)
            .height(210.dp)
            .focusRing(shape)
            .clip(shape)
            .background(Ink2)
            .border(1.dp, Hairline, shape)
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        PlaylistBadge(p, 52.dp, place)
        Spacer(Modifier.height(16.dp))
        if (last) Kicker("Last watched") else Spacer(Modifier.height(14.dp))
        Text(p.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Text(playlistKind(p), fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1)
        if (end != null) Text(end.text, fontFamily = Sans, fontSize = 13.sp, color = endColor(end), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The "Which playlist?" page (8.92): over everything as the app opens, like "Who's watching?". */
@Composable
fun PlaylistPicker(vm: LibraryViewModel, state: AppState, onBack: () -> Unit) {
    val tv = isTv()
    BackHandler { onBack() }
    val last = remember(state.playlists, state.activeProfile) { StartPlaylist.lastFor(state, state.activeProfile) }
    val first = remember { FocusRequester() }
    TakeFocus(first)
    val firstId = last?.id ?: state.playlists.firstOrNull()?.id
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 24.dp)) {
            BrandMark(if (tv) 44.dp else 38.dp)
            Spacer(Modifier.height(18.dp))
            Text("Which playlist?", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 34.sp else 28.sp, color = Paper)
            Spacer(Modifier.height(6.dp))
            // (8.99) The hint is a button: Settings opens on "When the app opens".
            HintText(
                "Change this in Settings → Look & start → When the app opens",
                onOpen = { vm.openSettingsAt(it) },
                fontSize = 13.sp,
                color = Faint,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(if (tv) 34.dp else 22.dp))
            if (tv) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    state.playlists.forEachIndexed { i, p ->
                        PlaylistCard(p, i, last = p.id == last?.id, modifier = if (p.id == firstId) Modifier.focusRequester(first) else Modifier) {
                            vm.switchTo(p)
                        }
                    }
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .width(150.dp)
                            .height(210.dp)
                            .focusRing(shape)
                            .clip(shape)
                            .border(1.dp, Hairline, shape)
                            .clickable { vm.askAddPlaylist() }
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = Paper, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Add a playlist", fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Paper)
                    }
                }
            } else {
                Column(
                    Modifier
                        .widthIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.playlists.forEachIndexed { i, p ->
                        PlaylistLine(
                            p,
                            i,
                            tag = if (p.id == last?.id) "Last watched" else null,
                            current = false,
                            modifier = if (p.id == firstId) Modifier.focusRequester(first) else Modifier,
                        ) { vm.switchTo(p) }
                    }
                    ActionLine("Add a playlist", Icons.Filled.Add) { vm.askAddPlaylist() }
                }
            }
        }
    }
}

/**
 * The quick switcher (8.92): a panel on the right on a TV, a sheet from the bottom on a phone. The playlists (✓ the
 * open one, its kind and end date), then Add a playlist, Manage playlists and, on a phone, Who's watching.
 */
@Composable
fun PlaylistSwitcher(vm: LibraryViewModel, state: AppState, onDismiss: () -> Unit) {
    val tv = isTv()
    val first = remember { FocusRequester() }
    TakeFocus(first)
    val currentId = vm.playlist?.id
    val firstId = currentId ?: state.playlists.firstOrNull()?.id
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = if (tv) Alignment.CenterEnd else Alignment.BottomCenter,
        ) {
            val panel = if (tv) {
                // (12.3) The same panel as the settings' lists and the player's: it stood at the very edge, square.
                Modifier.padding(top = 24.dp, bottom = 24.dp, end = TV_SAFE_SIDE - 12.dp).width(420.dp).fillMaxHeight()
                    .pageWindow(WindowGlass.PANEL).padding(horizontal = 20.dp, vertical = 24.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .pageWindow(RoundedCornerShape(topStart = WindowGlass.PANEL_CORNER_DP.dp, topEnd = WindowGlass.PANEL_CORNER_DP.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)
            }
            Column(panel.pointerInput(Unit) { detectTapGestures { } }) {
                if (!tv) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Faint))
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Text("Playlists", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 26.sp else 22.sp, color = Paper, modifier = Modifier.padding(horizontal = 4.dp))
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.playlists.forEachIndexed { i, p ->
                        PlaylistLine(
                            p,
                            i,
                            tag = null,
                            current = p.id == currentId,
                            modifier = if (p.id == firstId) Modifier.focusRequester(first) else Modifier,
                        ) { vm.switchTo(p) }
                    }
                    // (10.8) Stremio, with every add-on in it, beside the playlists.
                    if (app.falak.player.data.Addons.enabled && !vm.kidsActive && state.settings.addons.isNotEmpty()) {
                        LaunchedEffect(state.settings.addons) { vm.addons.readNames(state.settings.addons) }
                        StremioLine(stremioLine(state.settings, vm.addons)) {
                            vm.switcherOpen = false
                            vm.openStremio()
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Rule()
                Spacer(Modifier.height(6.dp))
                ActionLine("Add a playlist", Icons.Filled.Add) { vm.askAddPlaylist() }
                ActionLine("Manage playlists", Icons.Outlined.Edit) { vm.managePlaylists() }
                if (!tv && vm.profilesWanted(state)) {
                    ActionLine("Who's watching?", Icons.Outlined.Face) {
                        vm.switcherOpen = false
                        vm.choosingProfile = true
                    }
                }
            }
        }
    }
}


/** Screen tests: this playlist's line shows its buttons. */
internal var manageOpenForTest: String? = null

/** A small mark beside a name ("OPENS FIRST", "OPEN NOW"). */
@Composable
private fun NameTag(text: String, color: Color, first: Boolean = false) {
    Text(
        text.uppercase(),
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.sp,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .padding(start = if (first) 0.dp else 8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * (8.93) A playlist on Settings → Playlists (phase 2 of the owner's sketches): badge, name ("OPENS FIRST" on the one
 * the app opens with, "OPEN NOW"), kind · what it held when last open, the end date and when it was last updated.
 * Its buttons (Open, Update, Edit, Move up / down, Remove) show while the remote is in it (TV) or after a tap
 * (phones); on a TV, OK on the line opens it.
 */
@Composable
fun ManagePlaylistRow(
    vm: LibraryViewModel,
    p: Playlist,
    place: Int,
    count: Int,
    opensFirst: Boolean,
    current: Boolean,
    headModifier: Modifier = Modifier,
) {
    val tv = isTv()
    val ctx = LocalContext.current
    var within by remember { mutableStateOf(false) }
    var tapped by remember { mutableStateOf(false) }
    val shown = (if (tv) within else tapped) || p.id == manageOpenForTest
    val index = vm.index
    val note = remember(p.id, index) { PlaylistNotes.get(ctx, p.id) }
    val savedAt = remember(p.id, index) { vm.savedCopyAt(p) }
    val end = rememberEndNote(p, sayNoEnd = true)
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(if (shown) Paper.copy(alpha = 0.06f) else Color.Transparent)
            .border(1.dp, if (shown) Paper.copy(alpha = 0.3f) else Hairline, shape)
            .onFocusChanged { within = it.hasFocus }
            .padding(8.dp),
    ) {
        Row(
            headModifier
                .fillMaxWidth()
                .focusRing(RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .clickable { if (tv) vm.switchTo(p) else tapped = !tapped }
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistBadge(p, 44.dp, place)
            Spacer(Modifier.width(14.dp))
            val counts = PlaylistNotes.countsLine(note)
            val kindLine = if (counts.isEmpty()) playlistKind(p) else playlistKind(p) + " · " + counts
            val updated = PlaylistNotes.updatedLine(savedAt, failed = (note?.failedAt ?: 0L) > savedAt, now = System.currentTimeMillis())
            val endColour = end?.let { if (it.level != 0) endColor(it) else if (LocalPalette.current.dark) Color(0xFF4CC38A) else Color(0xFF168A4C) }
            Column(Modifier.weight(1f)) {
                if (tv) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (opensFirst) NameTag("Opens first", Signal)
                        if (current) NameTag("Open now", Muted)
                    }
                    Text(kindLine, fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    // Phones: the name has the line to itself; the marks, the end date and the update under it.
                    Text(p.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (opensFirst || current) {
                        Row(Modifier.padding(top = 3.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (opensFirst) NameTag("Opens first", Signal, first = true)
                            if (current) NameTag("Open now", Muted, first = !opensFirst)
                        }
                    }
                    Text(kindLine, fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (end != null && endColour != null) {
                            Text(end.text, fontFamily = Sans, fontSize = 13.sp, color = endColour, maxLines = 1)
                            Text("  ·  ", fontFamily = Sans, fontSize = 13.sp, color = Faint)
                        }
                        Text(updated, fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1)
                    }
                }
            }
            if (tv) {
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (end != null && endColour != null) Text(end.text, fontFamily = Sans, fontSize = 13.sp, color = endColour, maxLines = 1)
                    Text(updated, fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1)
                }
            }
        }
        if (shown) {
            val buttons = @Composable {
                GlassButton("Open", Icons.Filled.PlayArrow) { vm.switchTo(p) }
                GlassButton("Update", Icons.Filled.Refresh) { vm.open(p, refresh = true) }
                GlassButton("Edit", Icons.Outlined.Edit) { vm.askEdit(p) }
                // Both always there (a button that vanished would drop the remote); dimmed at the ends.
                GlassButton(null, Icons.Filled.KeyboardArrowUp, Modifier.alpha(if (place > 0) 1f else 0.35f), label = "Move up") {
                    vm.movePlaylist(p, -1)
                }
                GlassButton(null, Icons.Filled.KeyboardArrowDown, Modifier.alpha(if (place < count - 1) 1f else 0.35f), label = "Move down") {
                    vm.movePlaylist(p, 1)
                }
                GlassButton("Remove", Icons.Outlined.Delete) { vm.removeAsked = p.id }
            }
            // (9.5) TVs wrap them too: with the safe area's margins "Remove" went out of view at the end of a
            // sideways-scrolling row.
            ChipFlow(Modifier.padding(start = 6.dp, top = 6.dp, bottom = 4.dp, end = 6.dp)) { buttons() }
        }
    }
    if (vm.removeAsked == p.id) RemovePlaylistDialog(vm, p) { vm.removeAsked = null }
}

/** "Remove … ?" (the same words as the Playlists page's). */
@Composable
private fun RemovePlaylistDialog(vm: LibraryViewModel, p: Playlist, onClose: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val partOf = state.playlists.filter { it.isCombined && p.id in it.sources }.map { it.name }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Remove ${p.name}?") },
        text = {
            Text(
                "Its saved items and history will be deleted too." +
                    if (partOf.isEmpty()) "" else " ${partOf.joinToString(", ")} won't include it any more.",
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.remove(p); onClose() }) { Text("Remove") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
