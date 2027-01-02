package app.falak.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.OfflineCenter
import app.falak.player.data.AppState
import app.falak.player.data.Catchup
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.record.RecSort
import app.falak.player.record.RecState
import app.falak.player.record.RecordCenter
import app.falak.player.record.Recording
import app.falak.player.record.SeriesRule
import app.falak.player.record.recordedAt
import app.falak.player.record.recordingLocked
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/*
 * Recordings: Record in the player, on a channel's long-press and in the TV guide (a programme,
 * or every episode of a series); Save replay for past programmes; and the Recordings page with
 * what's recording, what's planned and what's saved.
 */

/** Every recording, kept up to date. */
@Composable
fun rememberRecordings(): List<Recording> {
    val book by RecordCenter.book.collectAsStateWithLifecycle()
    return book.recordings
}

@Composable
private fun rememberRules(): List<SeriesRule> {
    val book by RecordCenter.book.collectAsStateWithLifecycle()
    return book.rules
}

/** "21:00", "Tomorrow 21:00", "Fri 7 Nov, 21:00". */
@Composable
private fun whenLabel(at: Long): String {
    val context = LocalContext.current
    val time = app.falak.player.data.AppDates.time(context).format(Date(at))
    val day = Calendar.getInstance().apply { timeInMillis = at }
    val today = Calendar.getInstance()
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        same(day, today) -> time
        same(day, tomorrow) -> "Tomorrow $time"
        same(day, yesterday) -> "Yesterday $time"
        else -> SimpleDateFormat("EEE d MMM", app.falak.player.data.AppDates.locale).format(Date(at)) + ", " + time
    }
}

/** What a recording is doing, in a few words. */
@Composable
fun recordingStatus(r: Recording): String = when (r.state) {
    RecState.SCHEDULED -> "Planned · " + whenLabel(r.progStart.takeIf { it > 0 } ?: r.start) +
        (if (r.ruleId.isNotEmpty()) " · series" else "")
    RecState.RECORDING -> (if (r.replay) "Saving replay" else "Recording") + " · " + OfflineCenter.sizeLabel(r.size) +
        (if (!r.replay) " · until " + whenLabel(r.stop) else "") + (if (r.note.isNotBlank()) " · ${r.note}" else "")
    RecState.DONE -> whenLabel(r.progStart.takeIf { it > 0 } ?: r.startedAt.takeIf { it > 0 } ?: r.start) + " · " +
        OfflineCenter.sizeLabel(r.size) + (if (r.note.isNotBlank()) " · ${r.note}" else "")
    RecState.FAILED -> r.note.ifBlank { "Couldn't record" }
}

/** Home: recordings saved (and being made) on this device. */
@Composable
fun RecordingsShelf(vm: LibraryViewModel, items: List<Recording>, onPlay: (List<Channel>, Channel) -> Unit) {
    val shown = items.filter { it.state == RecState.DONE || it.state == RecState.RECORDING }.sortedByDescending { it.recordedAt }
    if (shown.isEmpty()) return
    Shelf("Recordings", onSeeAll = { vm.screen = Screen.RECORDINGS }) {
        items(shown, key = { "rec:" + it.id }) { r ->
            val card = Channel(id = "rec:" + r.id, name = r.title, group = "", url = "", logo = r.logo, kind = Kind.MOVIE)
            PosterCard(card, null, onClick = {
                // (11.3) Looked at as it's pressed: a recording just begun has a file by then.
                val ch = RecordCenter.playable(r)
                if (ch != null) onPlay(listOf(ch), ch) else vm.screen = Screen.RECORDINGS
            })
        }
    }
}

/** Opens Android's "Alarms & reminders" page for this app (recordings start on time with it on). */
internal fun askForAlarms(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < 31) return
    val pkg = android.net.Uri.parse("package:" + context.packageName)
    runCatching {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        runCatching {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** A planned recording and the app may not wake for it on time: say so, with the way to allow it. */
@Composable
private fun AlarmNote() {
    val context = LocalContext.current
    if (remember { RecordCenter.canWakeOnTime() }) return
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(
            "With the app closed, recordings start on time only with “Alarms & reminders” allowed for The Player.",
            fontFamily = Sans,
            fontSize = 13.sp,
            color = Amber,
        )
        Spacer(Modifier.height(6.dp))
        GhostButton("Allow alarms & reminders") { askForAlarms(context) }
    }
}

/** Screen tests: the recordings picked to delete together. */
internal var recordSelectForTest by mutableStateOf<Set<String>?>(null)

/** What's recording, planned and saved: play, stop, cancel, delete; the series being recorded. */
@Composable
fun RecordingsScreen(vm: LibraryViewModel, state: AppState, onPlay: (List<Channel>, Channel) -> Unit) {
    val everything = rememberRecordings()
    // (11.3) Those from a group behind the PIN aren't shown until it's entered here.
    val all = everything.filterNot { recordingLocked(it, state.settings, vm.unlocked) }
    val behindPin = everything.size - all.size
    var askPin by remember { mutableStateOf(false) }
    val rules = rememberRules()
    val back = { vm.closePage() }
    BackHandler { back() }
    val tv = isTv()
    val shell = LocalShell.current
    var confirm by remember { mutableStateOf<Recording?>(null) }
    // Phones (8.36): a long press on a saved one offers Save to gallery and Delete.
    var options by remember { mutableStateOf<Recording?>(null) }
    val gallery by app.falak.player.record.GallerySave.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var waitingFor by remember { mutableStateOf<Recording?>(null) }
    val askStorage = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val r = waitingFor
        waitingFor = null
        if (r != null) {
            if (granted) {
                app.falak.player.record.GallerySave.start(context, r)
            } else {
                android.widget.Toast.makeText(context, "Saving to the gallery needs the storage permission", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val saveToGallery: (Recording) -> Unit = { r ->
        val perm = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (app.falak.player.record.GallerySave.needsPermission &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            waitingFor = r
            askStorage.launch(perm)
        } else {
            app.falak.player.record.GallerySave.start(context, r)
        }
    }
    var confirmAll by remember { mutableStateOf(false) }
    var stopRule by remember { mutableStateOf<SeriesRule?>(null) }
    // Which kind the chips show: everything, or only what's recording, planned, saved, or the series.
    var picked by rememberSaveable { mutableStateOf(RecFilter.ALL) }
    val now = all.filter { it.state == RecState.RECORDING }
    val planned = all.filter { it.state == RecState.SCHEDULED }.sortedBy { it.start }
    val saved = all.filter { it.state == RecState.DONE || it.state == RecState.FAILED }
        .let { list -> RecSort.from(state.settings.recordSort).of(list) }
    // (12.5) Several picked at once, to delete them together.
    var selecting by rememberSaveable { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var sorting by remember { mutableStateOf(false) }
    val firstCard = remember { androidx.compose.ui.focus.FocusRequester() }
    val selectChip = remember { androidx.compose.ui.focus.FocusRequester() }
    if (saved.isEmpty() && selecting) selecting = false
    fun select(on: Boolean, with: String? = null) {
        selecting = on
        chosen = setOfNotNull(with)
    }
    // A TV: the chips change under the remote, so it goes on to the first recording, and back to where it was.
    var selected by remember { mutableStateOf(selecting) }
    LaunchedEffect(selecting) {
        if (selected == selecting) return@LaunchedEffect
        selected = selecting
        if (!tv) return@LaunchedEffect
        repeat(6) {
            kotlinx.coroutines.delay(60)
            if (runCatching { (if (selecting) firstCard else selectChip).requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // (12.6) A TV: a recording that ends (or is stopped) goes from the top to the saved ones, its card with the remote on it
    // is gone, and the remote ended up in the menu. It goes on to the saved ones instead.
    val heldNow = remember { HeldCard() }
    LaunchedEffect(now.map { it.id }) {
        val held = heldNow.id ?: return@LaunchedEffect
        if (!tv || now.any { it.id == held }) return@LaunchedEffect
        heldNow.id = null
        if (!heldNow.on && android.os.SystemClock.elapsedRealtime() - heldNow.leftAt > 500) return@LaunchedEffect
        repeat(6) {
            kotlinx.coroutines.delay(60)
            if (runCatching { firstCard.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    BackHandler(enabled = selecting) { select(false) }
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(recordSelectForTest) {
        val asked = recordSelectForTest
        if (asked == null && !testing) return@LaunchedEffect
        testing = asked != null
        selecting = testing
        chosen = asked.orEmpty()
    }
    LaunchedEffect(Unit) { RecordCenter.dropOld() }
    // (11.3) The last one of the kind picked was stopped or deleted: everything again, not an empty page.
    val filter = when (picked) {
        RecFilter.NOW -> picked.takeIf { now.isNotEmpty() }
        RecFilter.PLANNED -> picked.takeIf { planned.isNotEmpty() }
        RecFilter.SAVED -> picked.takeIf { saved.isNotEmpty() }
        RecFilter.SERIES -> picked.takeIf { rules.isNotEmpty() }
        RecFilter.ALL -> picked
    } ?: RecFilter.ALL
    fun shows(f: RecFilter) = if (selecting) f == RecFilter.SAVED else filter == RecFilter.ALL || filter == f
    // (11.3) Which saved ones are on a drive that isn't connected (looked at now and then, off the main thread).
    val away by androidx.compose.runtime.produceState(emptySet<String>(), saved) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                saved.filter { it.state == RecState.DONE && RecordCenter.driveMissing(it) }.mapTo(HashSet()) { it.id }
            }
            kotlinx.coroutines.delay(5_000)
        }
    }
    val play: (Recording) -> Unit = { r ->
        val ch = RecordCenter.playable(r)
        if (ch != null) {
            onPlay(listOf(ch), ch)
        } else {
            // (11.3) Said why (nothing happened before).
            val why = when {
                r.state == RecState.RECORDING -> "Nothing recorded yet: try again in a moment"
                RecordCenter.driveMissing(r) -> "The drive this recording is on isn't connected"
                else -> "This recording's file isn't there any more"
            }
            android.widget.Toast.makeText(context, why, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val place = remember(state.settings.recordDir) { RecordCenter.places().firstOrNull { it.path == state.settings.recordDir }?.label ?: "This device" }
    val storage = listOfNotNull(
        place + " · " + OfflineCenter.sizeLabel(RecordCenter.freeSpace()) + " free",
        if (saved.isNotEmpty()) "${saved.count { it.state == RecState.DONE }} saved use ${OfflineCenter.sizeLabel(RecordCenter.usedSpace())}" else null,
    ).joinToString("  ·  ")
    Column(Modifier.fillMaxSize().padding(horizontal = if (shell == ShellMode.RAIL && tv) 28.dp else pageMargin())) {
        if (tv) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Recordings", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Paper)
                    Text(storage, fontFamily = Sans, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // (10.3) With the menu along the top, the time is in the menu.
                if (shell != ShellMode.TOP) Clock()
            }
        } else {
            PageHeader("Recordings", onBack = back, subtitle = storage)
        }
        val savedChips: @Composable () -> Unit = {
            TagChip("Select", false, modifier = Modifier.focusRequester(selectChip)) { select(true) }
            if (saved.size > 1) TagChip(RecSort.from(state.settings.recordSort).label + " ▾", false) { sorting = true }
        }
        // TV: the chips wrap; phones: one row that scrolls sideways.
        val chipRow: @Composable (@Composable () -> Unit) -> Unit = { chips ->
            if (tv) {
                ChipFlow(Modifier.padding(top = 6.dp, bottom = 10.dp)) { chips() }
            } else {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { chips() }
            }
        }
        if (selecting) chipRow {
            val picks = saved.filter { it.id in chosen }
            TagChip("Done", false) { select(false) }
            if (picks.size < saved.size) TagChip("Select all", false) { chosen = saved.mapTo(HashSet()) { it.id } } else TagChip("Select none", false) { chosen = emptySet() }
            if (picks.isNotEmpty()) TagChip("Delete ${picks.size} · ${OfflineCenter.sizeLabel(picks.sumOf { it.size })}", false) { confirmAll = true }
        } else chipRow {
            TagChip("All", filter == RecFilter.ALL) { picked = RecFilter.ALL }
            if (now.isNotEmpty()) TagChip("Recording now  ${now.size}", filter == RecFilter.NOW) { picked = RecFilter.NOW }
            if (planned.isNotEmpty()) TagChip("Planned  ${planned.size}", filter == RecFilter.PLANNED) { picked = RecFilter.PLANNED }
            if (saved.isNotEmpty()) TagChip("Saved  ${saved.size}", filter == RecFilter.SAVED) { picked = RecFilter.SAVED }
            if (rules.isNotEmpty()) TagChip("Series  ${rules.size}", filter == RecFilter.SERIES) { picked = RecFilter.SERIES }
            // (With touch they stand over the recordings themselves: this row goes on past the edge there.)
            if (tv && saved.isNotEmpty() && shows(RecFilter.SAVED)) savedChips()
            if (behindPin > 0) TagChip("Locked  $behindPin", false) { askPin = true }
            TagChip("Recording settings", false) {
                vm.openSettingsPage(SettingsPage.RECORDINGS)
            }
        }
        if (!selecting && (planned.isNotEmpty() || rules.isNotEmpty())) AlarmNote()
        if (all.isEmpty() && rules.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (behindPin > 0) "Behind the PIN" else "Nothing recorded yet", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Paper)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (behindPin > 0) {
                        "These recordings are from locked groups. Choose Locked and enter the PIN to see them."
                    } else {
                        "While watching a live channel, choose Record. In the TV guide, pick a programme to record it, or every episode of a series. " +
                            "Past programmes with a replay can be saved too."
                    },
                    fontFamily = Sans,
                    fontSize = 14.sp,
                    color = Muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.widthIn(max = 520.dp),
                )
            }
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Saved recordings as cards: four across a TV, three on a tablet, two on a phone.
            val columns = when {
                maxWidth >= 840.dp -> 4
                maxWidth >= 560.dp -> 3
                else -> 2
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                gallery?.takeIf { !tv }?.let { job ->
                    item(key = "gallery") { GalleryLine(job) }
                }
                if (shows(RecFilter.NOW)) {
                    items(now, key = { "now:" + it.id }) { r ->
                        Box(
                            Modifier.onFocusChanged { f ->
                                if (f.hasFocus) {
                                    heldNow.id = r.id
                                    heldNow.on = true
                                } else if (heldNow.id == r.id && heldNow.on) {
                                    heldNow.on = false
                                    heldNow.leftAt = android.os.SystemClock.elapsedRealtime()
                                }
                            },
                        ) { RecordingNowCard(r, tv, onWatch = { play(r) }, onStop = { RecordCenter.stop(r.id) }) }
                    }
                }
                if (shows(RecFilter.SAVED) && saved.isNotEmpty()) {
                    item(key = "h-saved") {
                        val touch = !tv && !selecting
                        Column {
                            if (touch) Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Kicker("Saved", color = Muted)
                                Spacer(Modifier.weight(1f))
                                savedChips()
                            }
                            Row(Modifier.padding(top = if (touch) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!touch) {
                                    Kicker("Saved", color = Muted)
                                    Spacer(Modifier.width(12.dp))
                                }
                                Text(
                                    when {
                                        selecting -> if (tv) "OK picks one, Back ends" else "Tap the ones to delete"
                                        state.settings.recordKeepDays > 0 -> "Deleted after ${state.settings.recordKeepDays} days, except the ones you keep"
                                        tv -> "Hold OK on one for more"
                                        else -> "Long-press one for more"
                                    },
                                    fontFamily = Sans,
                                    fontSize = 12.sp,
                                    color = Faint,
                                )
                            }
                        }
                    }
                    val firstId = saved.first().id
                    items(saved.chunked(columns), key = { row -> "saved:" + row.first().id }) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEach { r ->
                                SavedCard(
                                    r,
                                    away = r.id in away,
                                    picked = if (selecting) r.id in chosen else null,
                                    onPlay = when {
                                        selecting -> ({ chosen = if (r.id in chosen) chosen - r.id else chosen + r.id })
                                        r.state == RecState.DONE -> ({ play(r) })
                                        else -> null
                                    },
                                    onDelete = { confirm = r },
                                    onHold = if (selecting) ({ chosen = if (r.id in chosen) chosen - r.id else chosen + r.id }) else ({ options = r }),
                                    modifier = Modifier.weight(1f).then(if (r.id == firstId) Modifier.focusRequester(firstCard) else Modifier),
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (shows(RecFilter.PLANNED) && planned.isNotEmpty()) {
                    item(key = "h-planned") { Box(Modifier.padding(top = 6.dp)) { Kicker("Planned", color = Muted) } }
                    items(planned, key = { it.id }) { r ->
                        RecordingRow(r, tv, onPlay = null, onStop = { RecordCenter.cancel(r.id) }, onDelete = null)
                    }
                }
                if (shows(RecFilter.SERIES) && rules.isNotEmpty()) {
                    item(key = "h-rules") { Box(Modifier.padding(top = 6.dp)) { Kicker("Series being recorded", color = Muted) } }
                    items(rules, key = { "rule:" + it.id }) { rule ->
                        RuleRow(rule, onStop = { stopRule = rule })
                    }
                }
            }
        }
    }
    if (askPin) {
        PinDialog(
            title = "Enter PIN to see locked recordings",
            onDismiss = { askPin = false },
            onSubmit = { pin -> vm.tryUnlock(pin).also { if (it) askPin = false } },
        )
    }
    confirm?.let { r ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Delete recording?") },
            text = {
                Text(
                    if (r.state == RecState.RECORDING) "“${r.title}” stops recording and what's saved so far is removed."
                    else if (r.id in away) "“${r.title}” is on a drive that isn't connected. It goes from this list; its file stays on the drive."
                    else "“${r.title}” (${OfflineCenter.sizeLabel(r.size)}) will be removed from this device.",
                )
            },
            confirmButton = { TextButton(onClick = { RecordCenter.delete(r.id); confirm = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Keep") } },
        )
    }
    options?.let { r ->
        AlertDialog(
            onDismissRequest = { options = null },
            title = { Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(
                        "${r.channelName} · ${OfflineCenter.sizeLabel(r.size)}",
                        fontFamily = Sans,
                        fontSize = 13.sp,
                        color = Muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (!tv && r.state == RecState.DONE) {
                        TagChip("Save to gallery", false) {
                            options = null
                            saveToGallery(r)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "A copy goes to Movies › The Player on this phone. It stays there if you delete it here or remove the app.",
                            fontFamily = Sans,
                            fontSize = 12.sp,
                            color = Faint,
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    ChipFlow {
                        TagChip("Delete", false) {
                            options = null
                            confirm = r
                        }
                        if (saved.size > 1) TagChip("Select several", false) {
                            options = null
                            select(true, with = r.id)
                        }
                        // (Only where something would delete it.)
                        if (r.state == RecState.DONE && (r.keep || state.settings.recordKeepDays > 0)) {
                            TagChip(if (r.keep) "Kept" else "Keep", r.keep) {
                                options = null
                                RecordCenter.keep(r.id, !r.keep)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { options = null }) { Text("Close") } },
        )
    }
    if (sorting) {
        ChoiceWindow("Order", "How the saved ones are listed.", onDismiss = { sorting = false }) { first ->
            val at = RecSort.from(state.settings.recordSort)
            RecSort.entries.forEach { by ->
                TagChip(by.label, by == at, modifier = if (by == at) first else Modifier) {
                    sorting = false
                    vm.updateSettings { it.copy(recordSort = if (by == RecSort.NEWEST) "" else by.name) }
                }
            }
        }
    }
    stopRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { stopRule = null },
            title = { Text("Stop recording “${rule.title}”?") },
            text = { Text("New episodes on ${rule.channelName} won't be recorded. The ones saved stay, and planned ones are called off.") },
            confirmButton = { TextButton(onClick = { RecordCenter.removeRule(rule.id); stopRule = null }) { Text("Stop series") } },
            dismissButton = { TextButton(onClick = { stopRule = null }) { Text("Keep") } },
        )
    }
    if (confirmAll) {
        val picks = saved.filter { it.id in chosen }
        val out = picks.count { it.id in away }
        ConfirmDeleteMany(
            title = if (picks.size == 1) "Delete 1 recording?" else "Delete ${picks.size} recordings?",
            text = OfflineCenter.sizeLabel(picks.filterNot { it.id in away }.sumOf { it.size }) + " will be removed from this device." +
                if (out > 0) " $out on a drive that isn't connected go from this list only: their files stay on it." else "",
            confirm = "Delete",
            onConfirm = {
                RecordCenter.deleteMany(picks.map { it.id })
                select(false)
            },
        ) { confirmAll = false }
    }
}

/** Phones (8.36): a save to the gallery under way, done, or failed, at the top of the page. */
@Composable
private fun GalleryLine(job: app.falak.player.record.GallerySave.Job) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().panel(shape).padding(12.dp)) {
        Text(
            when {
                job.error != null -> "Couldn't save “${job.title}”"
                job.done -> "“${job.title}” is in your gallery"
                else -> "Saving “${job.title}” to your gallery… ${job.percent}%"
            },
            fontFamily = Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (job.error != null) Amber else Paper,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (job.busy) {
            Spacer(Modifier.height(8.dp))
            ProgressLine(
                job.percent / 100f,
                modifier = Modifier.fillMaxWidth().height(4.dp),
                track = Ink3,
            )
            Spacer(Modifier.height(6.dp))
            Text("You can leave this page: it carries on.", fontFamily = Sans, fontSize = 12.sp, color = Faint)
        } else {
            val more = job.error ?: listOf("Movies › The Player", job.note).filter { it.isNotBlank() }.joinToString(". ")
            Text(more, fontFamily = Sans, fontSize = 12.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            TagChip("OK", false) { app.falak.player.record.GallerySave.dismiss() }
        }
    }
}

/** What the Recordings page's chips show. */
private enum class RecFilter { ALL, NOW, PLANNED, SAVED, SERIES }

/** "58 min", "1 h 05". */
private fun lengthLabel(ms: Long): String {
    val minutes = (ms / 60_000L).toInt().coerceAtLeast(0)
    return if (minutes < 60) "$minutes min" else String.format(Locale.US, "%d h %02d", minutes / 60, minutes % 60)
}

/** How long a saved recording runs (as recorded; the planned times if it didn't say). */
private fun recordedLength(r: Recording): Long =
    if (r.startedAt > 0 && r.endedAt > r.startedAt) r.endedAt - r.startedAt else (r.stop - r.start).coerceAtLeast(0)

/** The channel's logo on a dark 16:9 tile (recordings have no picture of their own). */
@Composable
private fun RecordingTile(
    r: Recording,
    modifier: Modifier,
    /** A small tile with a badge in its corner: the logo at the bottom, clear of it. */
    low: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ink3)) {
        // (11.3) No logo: the channel's initials, as everywhere else (it was an empty tile).
        val at = if (low) Alignment.BottomCenter else Alignment.Center
        LogoOr(r.logo, null, ContentScale.Fit, Modifier.align(at).padding(bottom = if (low) 5.dp else 0.dp).fillMaxWidth(0.5f).fillMaxHeight(0.5f)) {
            Initials(r.channelName, if (low) 18.sp else 20.sp, Modifier.align(at).padding(bottom = if (low) 6.dp else 0.dp))
        }
        content()
    }
}

/** A recording under way: big, with Watch from the start and Stop (phones: the buttons under it). */
@Composable
private fun RecordingNowCard(r: Recording, tv: Boolean, onWatch: () -> Unit, onStop: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val time = rememberTimeFormat()
    val buttons: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaperButton("Watch from the start", Icons.Filled.PlayArrow, onClick = onWatch)
            GhostButton("Stop", onClick = onStop)
        }
    }
    Column(Modifier.fillMaxWidth().panel(shape).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RecordingTile(r, Modifier.width(if (tv) 240.dp else 112.dp), low = !tv) {
                Text(
                    "● REC",
                    fontFamily = Sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = OnSignal,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (tv) 8.dp else 5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Signal)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.width(if (tv) 16.dp else 12.dp))
            Column(Modifier.weight(1f)) {
                Kicker(if (r.replay) "Saving replay" else "Recording now", color = Signal)
                Spacer(Modifier.height(4.dp))
                Text(r.title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 22.sp else 18.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        r.channelName,
                        r.startedAt.takeIf { it > 0 }?.let { "since " + time.format(Date(it)) },
                        if (!r.replay) "until " + time.format(Date(r.stop)) else null,
                        OfflineCenter.sizeLabel(r.size) + " so far",
                    ).joinToString(" · "),
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tv) {
                    Spacer(Modifier.height(12.dp))
                    buttons()
                }
            }
        }
        if (!tv) {
            Spacer(Modifier.height(12.dp))
            buttons()
        }
    }
}

/** A circle in the corner of what can be picked: empty, or with a tick. */
@Composable
private fun PickMark(on: Boolean, modifier: Modifier) {
    val round = androidx.compose.foundation.shape.CircleShape
    val white = androidx.compose.ui.graphics.Color.White
    Box(
        modifier
            .size(24.dp)
            .background(if (on) white else androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f), round)
            .border(1.5.dp, white, round),
        contentAlignment = Alignment.Center,
    ) {
        if (on) androidx.compose.material3.Icon(Icons.Filled.Check, contentDescription = "Picked", tint = androidx.compose.ui.graphics.Color.Black, modifier = Modifier.size(16.dp))
    }
}

/** A saved recording as a card: OK (a tap) plays it; holding it shows what can be done with it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SavedCard(
    r: Recording,
    onPlay: (() -> Unit)?,
    onDelete: () -> Unit,
    onHold: () -> Unit = onDelete,
    /** The drive it's on isn't connected. */
    away: Boolean = false,
    /** Several being picked (12.5): this one is or isn't; null = not now. */
    picked: Boolean? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val failed = r.state == RecState.FAILED
    Column(
        modifier
            .focusRing(shape)
            .clip(shape)
            .pickedLine(picked == true, shape)
            .combinedClickable(onClick = { onPlay?.invoke() ?: onDelete() }, onLongClick = onHold)
            .padding(4.dp),
    ) {
        RecordingTile(r, Modifier.fillMaxWidth()) {
            if (r.replay) {
                CardBadge("Replay", Paper, Modifier.align(Alignment.TopStart).padding(6.dp))
            }
            if (picked != null) PickMark(picked, Modifier.align(Alignment.TopEnd).padding(6.dp))
            else if (r.keep) CardBadge("Kept", Paper, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (!failed) {
                Text(
                    lengthLabel(recordedLength(r)),
                    style = Tabular.copy(fontSize = 11.sp),
                    color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(r.title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (failed) r.note.ifBlank { "Couldn't record" } else if (away) RecordCenter.NO_DRIVE else r.channelName + " · " + whenLabel(r.progStart.takeIf { it > 0 } ?: r.startedAt.takeIf { it > 0 } ?: r.start),
            fontFamily = Sans,
            fontSize = 12.sp,
            color = if (failed || away) Amber else if (picked == true) Muted else Faint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecordingRow(r: Recording, tv: Boolean, onPlay: (() -> Unit)?, onStop: (() -> Unit)?, onDelete: (() -> Unit)?) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .panel(shape)
            .then(if (!tv && onPlay != null) Modifier.clip(shape).clickable { onPlay() } else Modifier)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(72.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(r.logo, null, ContentScale.Fit, Modifier.fillMaxSize()) { Initials(r.channelName, 14.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.channelName + if (r.replay) " · replay" else "", fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                recordingStatus(r),
                fontFamily = Sans,
                fontSize = 12.sp,
                color = when (r.state) {
                    RecState.FAILED -> Amber
                    RecState.RECORDING -> Signal
                    else -> Muted
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        ChipFlow {
            if (onPlay != null) TagChip(if (r.state == RecState.RECORDING) "▶ Watch" else "▶ Play", false, onClick = onPlay)
            if (onStop != null) TagChip(if (r.state == RecState.SCHEDULED) "Cancel" else "Stop", false, onClick = onStop)
            if (onDelete != null) TagChip("Delete", false, onClick = onDelete)
        }
    }
}

@Composable
private fun RuleRow(rule: SeriesRule, onStop: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().panel(shape).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rule.title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Every episode on ${rule.channelName}", fontFamily = Sans, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TagChip("Stop series", false, onClick = onStop)
    }
}

/** A live channel's long-press: record it now (the programme on now, or for a while), or stop. */
@Composable
fun RecordChannelDialog(vm: LibraryViewModel, ch: Channel, epg: Map<String, List<Program>>, onDismiss: () -> Unit) {
    val p = vm.playlist ?: return onDismiss()
    val busy = rememberRecordings().firstOrNull { it.channelId == ch.id && it.state == RecState.RECORDING }
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val prog = remember(ch.id) { epg[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop } }
    val next = remember(ch.id) { epg[ch.epgKey]?.firstOrNull { it.start > now } }
    // (8.74, lint) Followed, not read once: the window shows the setting as it is now.
    val recordLate = vm.state.collectAsStateWithLifecycle().value.settings.recordLate
    val late = recordLate.coerceIn(0, 60) * 60_000L
    fun done(r: Recording?) {
        // 9.0: said when the planned recordings go over Android 15's 6 hours a day in the background.
        val over = r != null && RecordCenter.overDailyLimit(r)
        android.widget.Toast.makeText(
            context,
            (if (r == null) "This channel can't be recorded" else if (r.state == RecState.SCHEDULED) "Planned: it's in Recordings" else "Recording “${r.title}”: it's in Recordings") +
                (if (over) ". " + app.falak.player.record.BackgroundLimit.NOTE else ""),
            if (over) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT,
        ).show()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (busy != null) "Recording ${ch.name}" else "Record ${ch.name}", fontFamily = Serif, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if (busy != null) {
                    Text(recordingStatus(busy), fontFamily = Sans, fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.height(10.dp))
                    ChipFlow {
                        GhostButton("Stop recording") { RecordCenter.stop(busy.id); onDismiss() }
                        GhostButton("Recordings") { onDismiss(); vm.screen = Screen.RECORDINGS }
                    }
                } else {
                    ChipFlow {
                        if (prog != null) GhostButton("“${prog.title}” now") { done(RecordCenter.recordNow(p, ch, prog, prog.stop + late)) }
                        if (next != null) GhostButton("Next: “${next.title}”") { done(RecordCenter.schedule(p, ch, next)) }
                        for ((label, minutes) in listOf("30 min" to 30, "1 hour" to 60, "2 hours" to 120)) {
                            GhostButton("For $label") { done(RecordCenter.recordNow(p, ch, null, System.currentTimeMillis() + minutes * 60_000L)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/**
 * In the TV guide's programme box: Record (coming up or on now), Record series, Save replay
 * (a past programme the provider keeps). [replayUrl]: the replay's address, for past ones.
 */
@Composable
fun GuideRecordActions(vm: LibraryViewModel, ch: Channel, prog: Program, now: Long, replayUrl: () -> String?, onDone: () -> Unit) {
    if (ch.kind != Kind.LIVE || vm.kidsActive) return
    val p = vm.playlist ?: return
    val all = rememberRecordings()
    val rules = rememberRules()
    val context = LocalContext.current
    val planned = all.firstOrNull { it.channelId == ch.id && it.progStart == prog.start && !it.replay && (it.state == RecState.SCHEDULED || it.state == RecState.RECORDING) }
    // (11.3) The one that worked counts, not an earlier one that failed.
    val saving = all.filter { it.channelId == ch.id && it.progStart == prog.start && it.replay }
        .let { l -> l.firstOrNull { it.state == RecState.RECORDING } ?: l.firstOrNull { it.state == RecState.DONE } ?: l.firstOrNull() }
    val rule = rules.firstOrNull { it.channelId == ch.id && app.falak.player.record.RecordRules.matches(it, prog) }
    val epg = vm.epg.collectAsStateWithLifecycle().value
    fun say(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    // 9.0: Android 15+ stops background recording after about 6 hours a day; said as more is planned.
    fun sayWithLimit(text: String, r: Recording?) =
        if (RecordCenter.overDailyLimit(r)) {
            android.widget.Toast.makeText(context, text + ". " + app.falak.player.record.BackgroundLimit.NOTE, android.widget.Toast.LENGTH_LONG).show()
        } else {
            say(text)
        }
    Column(Modifier.padding(top = 10.dp)) {
        ChipFlow {
            if (prog.stop > now) {
                when {
                    planned != null && planned.state == RecState.RECORDING -> TagChip("● Recording · stop", true) { RecordCenter.stop(planned.id) }
                    planned != null -> TagChip("✓ Recording planned · cancel", true) { RecordCenter.cancel(planned.id) }
                    else -> TagChip("Record", false, icon = androidx.compose.ui.res.painterResource(app.falak.player.R.drawable.ic_pl_record)) {
                        val r = RecordCenter.schedule(p, ch, prog)
                        if (r == null) say("This programme can't be recorded")
                        else sayWithLimit(if (r.state == RecState.SCHEDULED) "Planned: it's in Recordings" else "Recording now: it's in Recordings", r)
                    }
                }
                if (rule != null) {
                    TagChip("✓ Series · stop", true) { RecordCenter.removeRule(rule.id) }
                } else if (prog.title.isNotBlank()) {
                    TagChip("Record series", false) {
                        RecordCenter.addRule(p, ch, prog) { key -> epg[key] }
                        sayWithLimit("Every “${prog.title}” on ${ch.name} will be recorded", null)
                    }
                }
            } else if (Catchup.canReplay(ch, prog, now)) {
                when (saving?.state) {
                    RecState.RECORDING -> TagChip("Saving replay…", true) { vm.screen = Screen.RECORDINGS; onDone() }
                    RecState.DONE -> TagChip("✓ Replay saved", true) { vm.screen = Screen.RECORDINGS; onDone() }
                    else -> TagChip("Save replay", false) {
                        val url = replayUrl()
                        if (url == null) {
                            say("This programme can't be saved")
                        } else {
                            val r = RecordCenter.saveReplay(p, ch, prog, url)
                            sayWithLimit("Saving the replay: it's in Recordings", r)
                        }
                    }
                }
            }
        }
        if (prog.start > now && (planned != null || rule != null)) AlarmNote()
    }
}

/** (12.6) The card being recorded that the remote is on, or was on a moment ago. */
private class HeldCard {
    var id: String? = null
    var on = false
    var leftAt = 0L
}
