package app.falak.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.AppState
import app.falak.player.data.Kind

/**
 * Kids mode keeps Settings, playlists and group pages behind the PIN. Cancelling returns to the
 * kids' library, so the only way past this page is the PIN.
 */
@Composable
fun KidsLock(vm: LibraryViewModel, state: AppState) {
    val leave: () -> Unit = {
        val p = vm.playlist ?: state.playlists.firstOrNull { it.id == state.lastPlaylistId }?.also { vm.open(it) }
        if (p != null) vm.screen = Screen.LIBRARY
    }
    BackHandler { leave() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Muted, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text("Kids mode is on", fontFamily = Serif, fontSize = 22.sp, color = Paper)
            Text("A grown-up's PIN opens this page.", fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, textAlign = TextAlign.Center)
        }
    }
    PinDialog(
        title = "Enter the PIN",
        onDismiss = leave,
        onSubmit = { pin ->
            // (11.3) Never an empty one (kids mode with no PIN left opened with nothing typed).
            val ok = pin.isNotEmpty() && pin == state.settings.pin
            if (ok) vm.kidsUnlocked = true
            ok
        },
    )
}

/** Choose the groups kids may see in the open playlist; everything else is hidden in the Kids profile. */
@Composable
fun KidsScreen(vm: LibraryViewModel, state: AppState) {
    val p = vm.playlist
    GroupPickerPage(
        vm = vm,
        title = "Groups for kids",
        note = "The Kids profile shows only the ticked groups. Settings and the other pages need the PIN.",
        chosen = p?.let { state.settings.kidsGroups[it.id] }.orEmpty().toSet(),
        countLabel = "for kids",
        suggest = ::looksForKids,
        onSet = { groups, on -> vm.setKidsGroups(groups, allowed = on) },
    )
}

/** Choose the groups that need the PIN in the open playlist. */
@Composable
fun LocksScreen(vm: LibraryViewModel, state: AppState) {
    val p = vm.playlist
    GroupPickerPage(
        vm = vm,
        title = "Locked groups",
        note = "Ticked groups need the PIN before they open." +
            if (state.settings.lockAdult) " Adult groups are locked anyway." else "",
        chosen = p?.let { state.settings.lockedGroups[it.id] }.orEmpty().toSet(),
        countLabel = "locked",
        suggest = { app.falak.player.data.ADULT_GROUP.containsMatchIn(it) },
        onSet = { groups, on -> vm.setLockedGroups(groups, locked = on) },
        top = {
            // The adult lock lives here with the groups, not on the Settings page.
            val on = state.settings.lockAdult
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .panel(shape)
                    .focusRing(shape)
                    .clip(shape)
                    .clickable { vm.updateSettings { it.copy(lockAdult = !it.lockAdult) } }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Lock adult groups automatically", fontFamily = Sans, fontSize = 15.sp, color = Paper)
                    Text("Groups named XXX, Adult or 18+, in every playlist", fontFamily = Sans, fontSize = 12.sp, lineHeight = 17.sp, color = Muted)
                }
                Spacer(Modifier.width(12.dp))
                androidx.compose.material3.Switch(
                    checked = on,
                    onCheckedChange = null,
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Signal,
                        checkedBorderColor = Signal,
                        uncheckedThumbColor = Muted,
                        uncheckedTrackColor = Ink3,
                        uncheckedBorderColor = Faint,
                    ),
                )
            }
        },
    )
}

/** A page of the playlist's groups with a tick each, a search box and "suggested" ones first. */
@Composable
private fun GroupPickerPage(
    vm: LibraryViewModel,
    title: String,
    note: String,
    chosen: Set<String>,
    countLabel: String,
    suggest: (String) -> Boolean,
    onSet: (Collection<String>, Boolean) -> Unit,
    top: (@Composable () -> Unit)? = null,
) {
    val p = vm.playlist
    val back: () -> Unit = { vm.back() }
    BackHandler { back() }
    if (p == null) {
        Centered { Text("Open a playlist first", color = Muted) }
        return
    }
    val index = vm.index
    val kinds = remember(index) { Kind.entries.filter { index.groupsOf(it).isNotEmpty() } }
    var kind by rememberSaveable { mutableStateOf(kinds.firstOrNull() ?: Kind.LIVE) }
    var query by rememberSaveable { mutableStateOf("") }
    val groups = index.groupsOf(kind)
    val names = remember(groups, query) {
        // Suggested groups come first.
        groups.keys
            .filter { query.isBlank() || it.contains(query.trim(), ignoreCase = true) }
            .sortedByDescending { suggest(it) }
    }
    val chosenHere = groups.keys.count { it in chosen }
    val suggested = remember(groups) { groups.keys.filter { suggest(it) } }

    Column(Modifier.fillMaxSize().padding(horizontal = pageMargin())) {
        PageHeader(title, onBack = back, subtitle = p.name, search = false)
        Spacer(Modifier.height(10.dp))
        Text(note, fontFamily = Sans, fontSize = 13.sp, color = Muted)
        top?.invoke()
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { k ->
                TagChip(
                    when (k) {
                        Kind.LIVE -> "Live"
                        Kind.MOVIE -> "Films"
                        Kind.SERIES -> "Series"
                    },
                    k == kind,
                ) { kind = k }
            }
        }
        Spacer(Modifier.height(12.dp))
        val box = rememberTypeBox()
        Row(
            Modifier.fillMaxWidth().typeBox(box, RoundedCornerShape(8.dp)).panel(RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Find a group", color = Faint, fontFamily = Sans, fontSize = 14.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Paper, fontFamily = Sans, fontSize = 14.sp),
                    cursorBrush = SolidColor(Signal),
                    modifier = Modifier.fillMaxWidth().typeField(box),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$chosenHere of ${groups.size} $countLabel",
                style = Tabular.copy(fontSize = 13.sp),
                color = Muted,
                modifier = Modifier.weight(1f),
            )
            if (query.isBlank() && suggested.isNotEmpty()) {
                GhostButton("Suggested") { onSet(suggested, true) }
                Spacer(Modifier.width(8.dp))
            }
            GhostButton(if (query.isBlank()) "None" else "Untick these") { onSet(names, false) }
            Spacer(Modifier.width(8.dp))
            GhostButton(if (query.isBlank()) "All" else "Tick these") { onSet(names, true) }
        }
        Spacer(Modifier.height(8.dp))
        Rule()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(names, key = { it }) { g ->
                val on = g in chosen
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .focusRing(shape)
                        .clip(shape)
                        .clickable { onSet(listOf(g), !on) }
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (on) Signal else Color.Transparent)
                            .border(1.5.dp, if (on) Signal else Faint, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        g,
                        fontFamily = Sans,
                        fontSize = 15.sp,
                        color = if (on) Paper else Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (suggest(g)) {
                        Text("Suggested", fontFamily = Sans, fontSize = 11.sp, color = Signal, modifier = Modifier.padding(end = 10.dp))
                    }
                    Text("${groups[g]?.size ?: 0}", style = Tabular.copy(fontSize = 12.sp), color = Faint)
                }
                Rule()
            }
        }
    }
}

/**
 * Kids screen time is up, or it's bedtime: a friendly page over the lists (playing stays off).
 * OK closes it; a grown-up's PIN adds time or lifts bedtime for tonight.
 */
@Composable
fun KidsTimePage(block: app.falak.player.data.KidsTime.Block, state: AppState, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val s = state.settings
    val fmt = rememberTimeFormat()
    var askPin by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val bedtime = block == app.falak.player.data.KidsTime.Block.BEDTIME
    val watchedMinutes = remember(block) {
        maxOf(s.kidsDailyMinutes, (app.falak.player.data.KidsClock.usedMs(context) / 60_000L).toInt())
    }
    val ok = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        repeat(8) {
            kotlinx.coroutines.delay(60)
            if (runCatching { ok.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    BackHandler { onClose() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp).widthIn(max = 520.dp)) {
            Box(Modifier.size(72.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x332F6FE4)), contentAlignment = Alignment.Center) {
                Icon(
                    androidx.compose.ui.res.painterResource(app.falak.player.R.drawable.ic_pl_sleep),
                    contentDescription = null,
                    tint = Color(0xFFF2C14E),
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (bedtime) "It's bedtime" else "That's all for today",
                fontFamily = Serif,
                fontSize = 30.sp,
                color = Paper,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (bedtime) {
                    "Sleep well! Watching starts again at ${app.falak.player.data.PrayerTimes.label(s.kidsWakeUp, fmt)}."
                } else {
                    "You've watched ${app.falak.player.data.KidsTime.duration(watchedMinutes)} today. See you tomorrow!"
                },
                fontFamily = Sans,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                color = Muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperButton("OK", modifier = Modifier.focusRequester(ok)) { onClose() }
                GhostButton(if (bedtime) "Grown-up: allow tonight" else "Grown-up: more time") { askPin = true }
            }
        }
    }
    if (askPin) {
        PinDialog(
            title = "Enter the PIN",
            onDismiss = { askPin = false },
            onSubmit = { pin ->
                val right = pin.isNotEmpty() && pin == s.pin
                if (right) {
                    askPin = false
                    if (bedtime) {
                        app.falak.player.data.KidsClock.liftBedtime(context, s)
                        onClose()
                    } else {
                        choosing = true
                    }
                }
                right
            },
        )
    }
    if (choosing) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("More time today") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(15 to "15 more minutes", 30 to "30 more minutes", 60 to "1 more hour").forEach { (m, label) ->
                        androidx.compose.material3.TextButton(onClick = {
                            choosing = false
                            app.falak.player.data.KidsClock.addTime(context, m)
                            onClose()
                        }) { Text(label) }
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        choosing = false
                        app.falak.player.data.KidsClock.unlimitedToday(context)
                        onClose()
                    }) { Text("No limit today") }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}
