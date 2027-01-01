package app.falak.player.record

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.StatFs
import app.falak.player.data.AppDates
import app.falak.player.data.Caught
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Playlist
import app.falak.player.data.Program
import app.falak.player.data.Repository
import app.falak.player.repo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Recordings: live programmes saved on this device while they're on (now, planned from the TV
 * guide, or every episode of a series), and replays saved from the provider's archive. They run
 * in the background ([RecordingService], shown as a notification) even with the app closed; an
 * alarm wakes the app for the next one. A recording of the channel being watched shares its
 * connection, and starts from the programme's beginning when the pause buffer still has it.
 */
object RecordCenter {
    private lateinit var app: Context
    private val lock = Any()
    @Volatile private var ready = false

    private val _book = MutableStateFlow(RecordBook())
    val book: StateFlow<RecordBook> = _book.asStateFlow()

    /** Recordings being made: their capture and file. */
    private class Running(val capture: Capture, val sink: Sink)

    private val running = HashMap<String, Running>()

    /** (11.3) A recording with nothing coming (or its drive out): since when, when it's tried again, and why. */
    private class Wait(val since: Long, val again: Long, val why: String)

    /** (Used on the recorder's thread only.) */
    private val waits = HashMap<String, Wait>()

    /** (11.3) Android refused to let the recorder run in the background: not asked again before this. */
    @Volatile private var blockedUntil = 0L

    /** One thread does the recording work (starting, stopping, copying from the buffer). */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "recorder").apply { isDaemon = true } }
    private var lastSave = 0L

    /** Stops this far before the storage is full. */
    private const val SPARE_BYTES = 300L shl 20
    /** (11.3) A channel that doesn't answer: tried on every check for the first minute, then this often. */
    private const val QUICK_TRIES_MS = 60_000L
    private const val SLOW_TRY_MS = 30_000L
    /** However the provider sends a replay, it can't take much longer than the programme itself. */
    private const val REPLAY_SPARE_MS = 20 * 60_000L
    /** (11.3) After Android refused the background recorder, the next try. */
    private const val BLOCKED_MS = 12 * 60_000L
    const val ALARM_ACTION = "app.falak.player.RECORD_ALARM"
    private const val MISSED = "Missed: the device was off or asleep"
    /** Under a recording whose drive isn't connected. */
    const val NO_DRIVE = "Drive not connected"

    fun init(context: Context) {
        synchronized(lock) {
            if (ready) return
            app = context.applicationContext
            ready = true
            val read = RecordBookStore.read(file())
            // A finished one whose file has gone is forgotten. (11.3) Not when its drive is out, or not ready yet as
            // the device starts: it stays in the list and plays once the drive is back.
            _book.value = read.copy(
                recordings = read.recordings.filter { it.state != RecState.DONE || it.file.isBlank() || File(it.file).exists() || driveMissing(it) },
            )
        }
    }

    private fun file() = File(app.filesDir, "recordings.json")

    /** Screenshot tests: recordings to show (nothing is recorded or written). */
    @androidx.annotation.VisibleForTesting
    fun showForTest(book: RecordBook) {
        _book.value = book
    }

    fun recording(id: String): Recording? = _book.value.recordings.firstOrNull { it.id == id }

    private fun change(persist: Boolean = true, f: (RecordBook) -> RecordBook) {
        synchronized(lock) {
            val next = f(_book.value)
            if (next === _book.value) return
            _book.value = next
            val now = System.currentTimeMillis()
            if (persist || now - lastSave > 10_000) {
                lastSave = now
                runCatching { RecordBookStore.write(file(), next) }
            }
        }
    }

    private fun update(id: String, persist: Boolean = true, f: (Recording) -> Recording) =
        change(persist) { b -> b.copy(recordings = b.recordings.map { if (it.id == id) f(it) else it }) }

    private fun newId(): String = java.lang.Long.toString(System.currentTimeMillis(), 36) + (1000..9999).random()

    // ---- where they're saved ----

    /** A place recordings can go: this device, or a USB drive or memory card. */
    class Place(val path: String, val label: String, val free: Long)

    fun places(): List<Place> {
        val dirs = runCatching { app.getExternalFilesDirs(Environment.DIRECTORY_MOVIES).toList() }.getOrDefault(emptyList())
        return dirs.filterNotNull().mapIndexedNotNull { i, d ->
            val ok = runCatching { Environment.getExternalStorageState(d) == Environment.MEDIA_MOUNTED }.getOrDefault(i == 0)
            if (!ok) return@mapIndexedNotNull null
            val free = runCatching { StatFs(d.path).availableBytes }.getOrDefault(0L)
            Place(d.path, if (i == 0) "This device" else "USB drive or memory card" + if (dirs.size > 2) " $i" else "", free)
        }
    }

    /** (11.3) The drive or card [r] is on isn't connected: its file isn't lost, only out of reach. */
    fun driveMissing(r: Recording): Boolean {
        if (r.file.isBlank()) return false
        val f = File(r.file)
        return !f.exists() && !storageThere(f)
    }

    private fun storageThere(f: File): Boolean =
        f.path.startsWith(app.filesDir.path + "/") || f.parentFile?.exists() == true || places().any { f.path.startsWith(it.path + "/") }

    /** The folder recordings go to now. */
    fun dir(): File {
        val chosen = app.repo.state.value.settings.recordDir
        val base = places().firstOrNull { it.path == chosen }?.path?.let(::File)
            ?: app.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(app.filesDir, "media")
        return File(base, "Recordings").apply { mkdirs() }
    }

    fun freeSpace(): Long = runCatching { StatFs(dir().path).availableBytes }.getOrDefault(0L)

    fun usedSpace(): Long = _book.value.recordings.filter { it.state == RecState.DONE || it.state == RecState.RECORDING }.sumOf { it.size }

    private fun fileFor(r: Recording): File {
        val day = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date(if (r.progStart > 0) r.progStart else r.start))
        val clean = "$day ${r.channelName} - ${r.title}".replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(120)
        val name = fitName(clean)
        var f = File(dir(), "$name.ts")
        var n = 2
        // (11.3) The .mp4 it may become at the end must be free too, or it would take an earlier recording's place.
        while (f.exists() || File(f.path.removeSuffix(".ts") + ".mp4").exists()) f = File(dir(), "$name ($n).ts").also { n++ }
        return f
    }

    // ---- what the pages ask for ----

    /** The address a channel is recorded from: as the player would play it. */
    fun streamUrl(ch: Channel): String {
        val s = app.repo.state.value.settings
        return if (s.preferHls && ch.url.contains("/live/") && ch.url.endsWith(".ts")) ch.url.removeSuffix(".ts") + ".m3u8" else ch.url
    }

    private fun agent(ch: Channel, p: Playlist?): String =
        ch.userAgent.ifBlank { p?.userAgent.orEmpty() }.ifBlank { Repository.DEFAULT_UA }

    private fun early(): Long = app.repo.state.value.settings.recordEarly.coerceIn(0, 30) * 60_000L
    private fun late(): Long = app.repo.state.value.settings.recordLate.coerceIn(0, 60) * 60_000L

    private fun recordingOf(p: Playlist, ch: Channel, prog: Program?, start: Long, stop: Long, from: Long = 0, ruleId: String = ""): Recording =
        Recording(
            id = newId(), playlistId = p.id, channelId = ch.id, channelName = ch.name, logo = ch.logo,
            title = prog?.title?.ifBlank { null } ?: ch.name, desc = prog?.desc.orEmpty(),
            start = start, stop = stop, progStart = prog?.start ?: 0, progStop = prog?.stop ?: 0, from = from,
            url = streamUrl(ch), userAgent = agent(ch, p), referrer = ch.referrer,
            ruleId = ruleId, addedAt = System.currentTimeMillis(), group = ch.group,
        )

    /**
     * Records [ch] now until [until]. With [prog] (the programme on now), from its start when the
     * pause buffer still has it.
     */
    fun recordNow(p: Playlist, ch: Channel, prog: Program?, until: Long): Recording? {
        if (ch.kind != Kind.LIVE || ch.url.isBlank()) return null
        val now = System.currentTimeMillis()
        busyNow(ch.id)?.let { return it }
        val from = prog?.start?.takeIf { it < now }?.let { it - early() } ?: 0L
        val r = recordingOf(p, ch, prog, now, until.coerceAtLeast(now + 60_000L), from = from)
        change { b -> b.copy(recordings = b.recordings + r) }
        kick()
        return r
    }

    /** Plans [prog] on [ch] (from the TV guide); if it's on now, it starts at once. */
    fun schedule(p: Playlist, ch: Channel, prog: Program, ruleId: String = ""): Recording? {
        if (ch.kind != Kind.LIVE || ch.url.isBlank()) return null
        val existing = planned(ch.id, prog)
        if (existing != null) return existing
        val now = System.currentTimeMillis()
        if (prog.stop <= now) return null
        val start = prog.start - early()
        val r = recordingOf(p, ch, prog, maxOf(start, now), prog.stop + late(), from = if (start < now) start else 0L, ruleId = ruleId)
        change { b -> b.copy(recordings = b.recordings + r) }
        if (r.start <= now) kick() else planAlarm()
        return r
    }

    /** Saves a past programme from the provider's archive ([url]: its replay). */
    fun saveReplay(p: Playlist, ch: Channel, prog: Program, url: String): Recording {
        val now = System.currentTimeMillis()
        planned(ch.id, prog)?.takeIf { it.replay }?.let { return it }
        // However the provider sends it, it can't take much longer than the programme itself.
        val r = recordingOf(p, ch, prog, now, now + (prog.stop - prog.start) + REPLAY_SPARE_MS).copy(url = url, replay = true)
        change { b -> b.copy(recordings = b.recordings + r) }
        kick()
        return r
    }

    /**
     * 9.0: true when the planned recordings go over what Android 15+ lets the app record in the background in a
     * day ([BackgroundLimit]). With [r], only the day around it counts. Always false on older Android.
     */
    fun overDailyLimit(r: Recording? = null): Boolean {
        if (android.os.Build.VERSION.SDK_INT < BackgroundLimit.SINCE_SDK) return false
        val now = System.currentTimeMillis()
        val planned = _book.value.recordings
            .filter { (it.state == RecState.SCHEDULED || it.state == RecState.RECORDING) && it.stop > now - BackgroundLimit.DAY_MS }
            .map { it.start to it.stop }
        return BackgroundLimit.over(planned, r?.let { it.start to it.stop })
    }

    /** "Record series": every programme called [prog]'s name on [ch], this one too. */
    fun addRule(p: Playlist, ch: Channel, prog: Program, programsOf: (String) -> List<Program>?): SeriesRule {
        val existing = _book.value.rules.firstOrNull { it.playlistId == p.id && it.channelId == ch.id && RecordRules.key(it.title) == RecordRules.key(prog.title) }
        val rule = existing ?: SeriesRule(newId(), p.id, ch.id, ch.name, prog.title, ch.logo, System.currentTimeMillis())
        if (existing == null) change { b -> b.copy(rules = b.rules + rule) }
        schedule(p, ch, prog, rule.id)
        planRules(p, programsOf, mapOf(ch.id to ch))
        return rule
    }

    fun removeRule(id: String) {
        change { b ->
            b.copy(
                rules = b.rules.filterNot { it.id == id },
                recordings = b.recordings.filterNot { it.ruleId == id && it.state == RecState.SCHEDULED },
            )
        }
        planAlarm()
    }

    /**
     * The guide was loaded: the series rules plan what's coming up in the next 3 days.
     * [channels]: the playlist's live channels by id (the rule's channel is looked up there).
     */
    fun planRules(p: Playlist, programsOf: (String) -> List<Program>?, channels: Map<String, Channel>) {
        if (!ready) return
        // (11.3) First what's already planned: its channel's address as it is now, and its time as the guide has it now.
        val programs = { id: String -> channels[id]?.let { programsOf(it.epgKey) } }
        val before = _book.value
        change { bk ->
            RecordRules.moveWithGuide(
                RecordRules.refreshed(bk, p.id, { id -> channels[id] }) { ch -> Triple(streamUrl(ch), agent(ch, p), ch.referrer) },
                p.id, programs,
            )
        }
        val b = _book.value
        if (b !== before) planAlarm()
        if (b.rules.none { it.playlistId == p.id }) return
        val now = System.currentTimeMillis()
        val added = RecordRules.plan(b, p.id, programs, now, 3 * 86_400_000L) { rule, prog ->
            val ch = channels[rule.channelId] ?: return@plan null
            val start = prog.start - early()
            recordingOf(p, ch, prog, maxOf(start, now), prog.stop + late(), from = if (start < now) start else 0L, ruleId = rule.id)
        }
        if (added.isEmpty()) return
        change { bk -> bk.copy(recordings = bk.recordings + added) }
        if (added.any { it.start <= now }) kick() else planAlarm()
    }

    /** (11.3) A playlist was removed: its planned recordings and series go too. */
    fun playlistRemoved(playlistId: String) {
        if (!ready) return
        change { RecordRules.withoutPlaylist(it, playlistId) }
        planAlarm()
    }

    /** A recording planned or under way for [prog] on [channelId]. */
    fun planned(channelId: String, prog: Program): Recording? = _book.value.recordings.firstOrNull {
        it.channelId == channelId && it.progStart == prog.start && (it.state == RecState.SCHEDULED || it.state == RecState.RECORDING)
    }

    /** The recording [channelId] is being recorded by now, if any. */
    fun busyNow(channelId: String): Recording? = _book.value.recordings.firstOrNull { it.channelId == channelId && it.state == RecState.RECORDING }

    /** Stops a recording now, keeping what it has (or cancels a planned one). */
    fun stop(id: String) {
        val r = recording(id) ?: return
        if (r.state == RecState.SCHEDULED) {
            cancel(id)
            return
        }
        worker.execute { end(id, note = null, stopTime = System.currentTimeMillis()) }
    }

    /** A planned recording is called off (a series rule won't plan it again). */
    fun cancel(id: String) {
        val r = recording(id) ?: return
        change { b ->
            b.copy(
                recordings = b.recordings.filterNot { it.id == id },
                skipped = if (r.ruleId.isNotEmpty()) (b.skipped + r.slot).takeLast(300) else b.skipped,
            )
        }
        planAlarm()
    }

    /** Removes a recording and its file (stopping it first if it's being made). */
    fun delete(id: String) {
        val r = recording(id) ?: return
        worker.execute {
            if (r.state == RecState.RECORDING) end(id, note = null, stopTime = System.currentTimeMillis())
            val done = recording(id) ?: r
            change { b -> b.copy(recordings = b.recordings.filterNot { it.id == id }, skipped = if (r.ruleId.isNotEmpty()) (b.skipped + r.slot).takeLast(300) else b.skipped) }
            runCatching { if (done.file.isNotBlank()) File(done.file).delete() }
            LocalStream.forgetFile(id)
        }
    }

    fun deleteMany(ids: Collection<String>) = ids.forEach { delete(it) }

    /** (12.5) Kept: not deleted by itself. */
    fun keep(id: String, on: Boolean) = update(id) { it.copy(keep = on) }

    /** (12.5) The saved ones that would go with [days] chosen. */
    fun olderThan(days: Int): List<Recording> = oldRecordings(_book.value.recordings, days, System.currentTimeMillis()).filterNot { driveMissing(it) }

    /**
     * (12.5) Settings → Recordings: the ones older than the days chosen go (nothing while it is off). Not one whose drive is out:
     * its file couldn't be deleted with it. Called as the app starts and as the Recordings page opens, when nothing plays them.
     */
    fun dropOld() {
        if (!ready) return
        val days = app.repo.state.value.settings.recordKeepDays
        if (days <= 0) return
        worker.execute {
            val old = olderThan(days)
            if (old.isNotEmpty()) deleteMany(old.map { it.id })
        }
    }

    /** A recording as something the player plays (the file; one still being made, as it grows). */
    fun playable(r: Recording): Channel? {
        val f = r.file.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.length() > 0 } ?: return null
        val url = if (r.state == RecState.RECORDING) {
            LocalStream.urlForFile(r.id, LocalStream.Growing(f) { recording(r.id)?.state == RecState.RECORDING })
        } else {
            android.net.Uri.fromFile(f).toString()
        }
        val day = SimpleDateFormat("EEE d MMM, HH:mm", AppDates.locale).format(Date(if (r.progStart > 0) r.progStart else r.startedAt.takeIf { it > 0 } ?: r.start))
        return Channel(
            id = "rec:" + r.id, name = r.title, group = "Recordings", url = url, logo = r.logo,
            kind = Kind.MOVIE, info = "${r.channelName} · $day",
        )
    }

    // ---- running them ----

    /** Something to start now: the background recorder runs (it stops itself when nothing's left). */
    fun kick() {
        if (!ready) return
        runCatching { androidx.core.content.ContextCompat.startForegroundService(app, Intent(app, RecordingService::class.java)) }
            .onFailure { planAlarm(soon = true) }
    }

    /**
     * Starts what's due, ends what's over, follows what's running. True while something records
     * or is about to start (the service keeps going).
     */
    internal fun tick(): Boolean {
        val now = System.currentTimeMillis()
        val list = _book.value.recordings
        for (r in list) {
            // (11.3) One that goes wrong never stops the others.
            runCatching {
                when (r.state) {
                    RecState.SCHEDULED -> when {
                        now >= r.stop -> update(r.id) { it.copy(state = RecState.FAILED, note = MISSED) }
                        now >= r.start -> begin(r)
                        else -> Unit
                    }
                    RecState.RECORDING -> follow(r, now)
                    else -> Unit
                }
            }.onFailure { Caught.note("recording", it) }
        }
        // Planned ones left over from a recording that was running when the app closed.
        synchronized(running) {
            val ids = _book.value.recordings.filter { it.state == RecState.RECORDING }.mapTo(HashSet()) { it.id }
            running.keys.filter { it !in ids }.forEach { id -> running.remove(id)?.let { Captures.recordingDone(app, it.capture, it.sink) } }
            waits.keys.retainAll(ids)
        }
        planAlarm()
        // (11.3) One waiting for its channel (or its drive) keeps the recorder going too.
        val soon = _book.value.recordings.any { (it.state == RecState.SCHEDULED && it.start - now < 90_000L) || it.state == RecState.RECORDING }
        return synchronized(running) { running.isNotEmpty() } || soon
    }

    /** Runs [tick] on the recorder's thread; [then] gets its answer. */
    internal fun tickAsync(then: (Boolean) -> Unit) {
        worker.execute {
            val busy = runCatching { tick() }.getOrDefault(false)
            then(busy)
        }
    }

    private fun begin(r: Recording) {
        if (freeSpace() < SPARE_BYTES) {
            update(r.id) { it.copy(state = RecState.FAILED, note = "Not enough space to record") }
            return
        }
        val f = r.file.takeIf { it.isNotBlank() }?.let(::File) ?: fileFor(r)
        val now = System.currentTimeMillis()
        // (11.3) The file before the connection: one that can't be made mustn't leave a connection open.
        // (11.3) A replay comes from its beginning again, so what a run that was closed had saved goes first.
        val again = r.replay && f.length() > 0L
        val sink = try {
            if (again) f.delete()
            Sink(f)
        } catch (e: Exception) {
            Caught.note("opening a recording's file", e)
            noFile(r, now)
            return
        }
        val capture = Captures.forRecording(app, r.url, r.userAgent.ifBlank { Repository.DEFAULT_UA }, r.referrer, r.replay)
        // From the programme's start when the buffer still has it (and only for a fresh file). (11.3) The minutes
        // before it are taken when they're there; without them it still begins at the programme's start.
        val from = if (!r.replay && r.from > 0 && f.length() == 0L) {
            capture.ring?.let { ring -> ring.oldestTime()?.takeIf { it <= maxOf(r.from, r.progStart) + 30_000L }?.let { ring.offsetAt(r.from) } }
        } else {
            null
        }
        runCatching { capture.addSink(sink, from) }
        synchronized(running) { running[r.id] = Running(capture, sink) }
        update(r.id) { it.copy(state = RecState.RECORDING, file = f.absolutePath, startedAt = if (it.startedAt > 0) it.startedAt else now, note = "") }
        // (And it gets its whole time again.)
        if (again) update(r.id) { it.copy(stop = maxOf(it.stop, now + (it.progStop - it.progStart).coerceAtLeast(0) + REPLAY_SPARE_MS)) }
    }

    /** (11.3) [r]'s file can't be made or opened: its drive may still come (the device just started), anything else is final. */
    private fun noFile(r: Recording, now: Long) {
        if (now < r.stop && driveMissing(r)) {
            waits[r.id] = Wait(since = waits[r.id]?.since ?: now, again = now + SLOW_TRY_MS, why = NO_DRIVE)
            update(r.id) { it.copy(state = RecState.RECORDING, note = NO_DRIVE) }
        } else {
            waits.remove(r.id)
            update(r.id) { finished(it, run = null, note = "Couldn't create the file") }
        }
    }

    private fun follow(r: Recording, now: Long) {
        val run = synchronized(running) { running[r.id] }
        if (run == null) {
            val wait = waits[r.id]
            when {
                // Recording when the app was closed suddenly: it carries on in the same file.
                now >= r.stop -> {
                    waits.remove(r.id)
                    update(r.id) { finished(it, run = null, note = wait?.why ?: "Cut short when the app closed") }
                }
                wait == null || now >= wait.again -> begin(r)
            }
            return
        }
        val c = run.capture
        if (c.received > 0L) waits.remove(r.id)
        when {
            // (11.3) (A replay still coming then isn't whole: said under it.)
            now >= r.stop -> end(r.id, note = if (r.replay && c.state != Capture.State.ENDED) "Cut short: it was coming too slowly" else null, stopTime = now)
            r.replay && c.state == Capture.State.ENDED -> end(r.id, note = null, stopTime = now)
            run.sink.error != null -> end(r.id, note = run.sink.error, stopTime = now)
            freeSpace() < SPARE_BYTES -> end(r.id, note = "Stopped early: the storage is full", stopTime = now)
            // (11.3) A replay that can't go on keeps what came (starting again would begin it from nothing).
            r.replay && c.state == Capture.State.FAILED && run.sink.bytes > 0L -> end(r.id, note = "Cut short: " + (c.problem ?: "the connection dropped"), stopTime = now)
            c.state == Capture.State.FAILED || (c.done && !r.replay) -> {
                // The channel dropped for good: a fresh connection into the same file.
                val why = c.problem
                Captures.recordingDone(app, c, run.sink)
                synchronized(running) { running.remove(r.id) }
                if ((r.replay || c.unsupported) && run.sink.bytes == 0L && now - r.startedAt > 30_000L) {
                    update(r.id) { finished(it, run = null, note = why ?: "The channel didn't play") }
                    return
                }
                // (11.3) A live one is tried until it's over (before, one that didn't answer in its first 30 seconds, as
                // the router restarted, was given up for good): on every check at first, then twice a minute.
                val since = waits[r.id]?.since ?: now
                if (!r.replay && c.received == 0L) waits[r.id] = Wait(since, now + SLOW_TRY_MS, why ?: "The channel didn't play")
                if (r.replay || now - since < QUICK_TRIES_MS) {
                    update(r.id, persist = false) { it.copy(note = "Reconnecting…") }
                    begin(r)
                } else {
                    update(r.id, persist = false) { it.copy(note = (why ?: "The channel isn't answering") + ". Trying again") }
                }
            }
            else -> update(r.id, persist = false) { it.copy(size = run.sink.bytes, note = "") }
        }
    }

    private fun end(id: String, note: String?, stopTime: Long) {
        val run = synchronized(running) { running.remove(id) }
        if (run != null) Captures.recordingDone(app, run.capture, run.sink)
        update(id) { r ->
            if (r.state != RecState.RECORDING) return@update r
            var done = finished(r, run, note)
            // fMP4 parts make an MP4 file, not a TS one.
            if (run?.capture?.mp4 == true && done.file.endsWith(".ts")) {
                val from = File(done.file)
                val to = File(done.file.removeSuffix(".ts") + ".mp4")
                if (!to.exists() && from.renameTo(to)) done = done.copy(file = to.absolutePath)
            }
            done.copy(endedAt = stopTime)
        }
        LocalStream.forgetFile(id)
        planAlarm()
    }

    private fun finished(r: Recording, run: Running?, note: String?): Recording {
        // (11.3) On a drive that's out: what it had when last seen.
        val size = run?.sink?.bytes ?: if (r.file.isBlank()) 0L else if (driveMissing(r)) r.size else File(r.file).length()
        return if (size <= 0) {
            r.copy(state = RecState.FAILED, size = 0, note = note ?: run?.capture?.problem ?: "Nothing was recorded")
        } else {
            r.copy(state = RecState.DONE, size = size, note = note.orEmpty())
        }
    }

    /** Android stopped the background recorder (its time limit): what's being recorded is kept as it is. */
    internal fun stopAll(note: String) {
        worker.execute {
            val ids = synchronized(running) { running.keys.toList() }
            ids.forEach { end(it, note, System.currentTimeMillis()) }
        }
    }

    // ---- waking up for the next one ----

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        app, 4471, Intent(app, RecordAlarmReceiver::class.java).setAction(ALARM_ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Before 8.9 the alarm went to [RecordReceiver]: one still set from then is cancelled (the new one replaces it). */
    private fun cancelOldAlarm(am: AlarmManager) {
        val old = PendingIntent.getBroadcast(
            app, 4471, Intent(app, RecordReceiver::class.java).setAction(ALARM_ACTION),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatching { am.cancel(old) }
        old.cancel()
    }

    /** Recordings start on time with the app closed only with exact alarms (Android 12+ asks for them). */
    fun canWakeOnTime(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return runCatching { app.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true }.getOrDefault(false)
    }

    /** An alarm for the next planned recording ([soon]: in a few seconds, to start one now). */
    fun planAlarm(soon: Boolean = false) {
        if (!ready) return
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        cancelOldAlarm(am)
        val pi = alarmIntent()
        val now = System.currentTimeMillis()
        val list = _book.value.recordings
        val next = when {
            // (11.3) Android refused the last start: what's due (one that was recording too) is tried again in a while,
            // not every few seconds.
            now < blockedUntil && list.any { due(it, now) } ->
                minOf(blockedUntil, list.filter { it.state == RecState.SCHEDULED && it.start > now }.minOfOrNull { it.start } ?: Long.MAX_VALUE)
            soon -> now + 3_000L
            else -> list.filter { it.state == RecState.SCHEDULED }.minOfOrNull { it.start }
        }
        if (next == null) {
            runCatching { am.cancel(pi) }
            return
        }
        val at = maxOf(now + 2_000L, next - 20_000L)
        val exact = runCatching {
            if (canWakeOnTime()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!exact) runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    /** [r] should be recording now. */
    private fun due(r: Recording, now: Long): Boolean =
        r.stop > now && ((r.state == RecState.SCHEDULED && r.start <= now) || r.state == RecState.RECORDING)

    /** (11.3) The background recorder runs: Android lets it. */
    internal fun allowed() {
        blockedUntil = 0L
    }

    /**
     * (11.3) Android won't let the recorder run in the background now (its 6 hours a day are used up, say): what's
     * over is marked, and what's due is tried again in a while.
     */
    internal fun notAllowed() {
        if (!ready) return
        val now = System.currentTimeMillis()
        blockedUntil = now + BLOCKED_MS
        val busy = synchronized(running) { running.keys.toSet() }
        change { b ->
            if (b.recordings.none { it.stop <= now && it.id !in busy && (it.state == RecState.SCHEDULED || it.state == RecState.RECORDING) }) return@change b
            b.copy(
                recordings = b.recordings.map { r ->
                    when {
                        r.stop > now || r.id in busy -> r
                        r.state == RecState.SCHEDULED -> r.copy(state = RecState.FAILED, note = "Missed: Android didn't let it start in the background")
                        r.state == RecState.RECORDING -> finished(r, run = null, note = "Cut short when the app closed")
                        else -> r
                    }
                },
            )
        }
        planAlarm()
    }

    /** (11.3) The app is on screen again after Android refused the recorder: now it may start. */
    fun onAppShown() {
        if (!ready || blockedUntil == 0L) return
        blockedUntil = 0L
        onAppStart()
    }

    /** The app opened (or the device started): what's due starts, the next alarm is set. */
    fun onAppStart() {
        if (!ready) return
        val now = System.currentTimeMillis()
        val due = _book.value.recordings.any {
            (it.state == RecState.SCHEDULED && it.start <= now && it.stop > now) || it.state == RecState.RECORDING
        }
        if (due) kick() else planAlarm()
        dropOld()
    }

    /** Settings → Recordings: the folder is changed. */
    fun setPlace(path: String) {
        app.repo.updateSettings { it.copy(recordDir = path) }
    }
}
