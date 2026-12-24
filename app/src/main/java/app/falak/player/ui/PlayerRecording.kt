package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo

// Pause live, start over, back to live and the Record button (8.7 on), moved out of PlayerActivity.kt
// unchanged (9.1). Fields stay in PlayerActivity; these are its own functions, written as extensions.

/** Live, with replay, and the show started 3+ minutes ago: offer it from the start for 12 seconds. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.offerStartOver(ch: Channel) {
    handler.removeCallbacks(hideStartOver)
    startOverOffer = null
    if (ch.kind != Kind.LIVE || !ch.hasCatchup || ch.id.startsWith("cu:") || inPip) return
    val now = System.currentTimeMillis()
    val prog = repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop } ?: return
    if (now - prog.start < 3 * 60_000L || !app.falak.player.data.Catchup.canReplay(ch, prog, now)) return
    startOverOffer = ch to prog
    handler.postDelayed(hideStartOver, 12_000)
}

/** The show on now, from its start (a replay); Back or "Back to live" returns to the channel. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startOver() {
    val (ch, prog) = startOverOffer ?: return
    startOverOffer = null
    handler.removeCallbacks(hideStartOver)
    val now = System.currentTimeMillis()
    val url = try {
        app.falak.player.data.Catchup.url(ch, prog, repo.openLibrary?.serverTz.orEmpty(), now)
    } catch (e: Exception) {
        null
    }
    if (url == null) {
        toast("This programme can't be replayed")
        return
    }
    val item = app.falak.player.data.Catchup.asItem(ch, prog, url)
    saveProgress()
    liveBeforeStartOver = queue to index
    queue = listOf(item)
    repo.playQueue = queue
    index = 0
    retried = false
    resumePositionMs = C.TIME_UNSET
    FreezeWatch.note("start over")
    playCurrent(showInfo = true)
}

/** From a show watched from its start, back to the live channel and its list. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.backToLive() {
    val (list, at) = liveBeforeStartOver ?: return
    liveBeforeStartOver = null
    queue = list
    repo.playQueue = list
    index = at.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = true)
}

/** Plays [ch] from the buffer when it can: the address to play, or null to play [url] directly. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openShift(ch: Channel, url: String, ua: String, saved: Boolean): String? {
    val s = repo.state.value.settings
    if (s.liveBuffer != "on" || ch.kind != Kind.LIVE || ch.id.startsWith("cu:") || ch.id.startsWith("rec:") || saved) return null
    if (dual != null || ch.id in noShift || url.contains(".mpd", ignoreCase = true) || !url.startsWith("http")) return null
    return try {
        val t = app.falak.player.record.Timeshift.open(this, url, ua, ch.referrer, s.liveBufferMinutes)
        shift = t
        handler.removeCallbacks(shiftTick)
        handler.postDelayed(shiftTick, 300)
        FreezeWatch.note("live from the buffer")
        t.live()
    } catch (e: Exception) {
        shift = null
        null
    }
}

/** The buffer goes (a recording of the same channel keeps its connection). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.releaseShift() {
    val t = shift ?: return
    shift = null
    handler.removeCallbacks(shiftTick)
    runCatching { t.release() }
    updateShiftViews()
}

/** Back or forward [deltaMs] in the buffer; catching up with live goes to live. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.shiftBy(deltaMs: Long) {
    val t = shift ?: return
    val p = player ?: return
    val now = System.currentTimeMillis()
    val target = t.showingAt(p.currentPosition) + deltaMs
    if (target >= now - 5_000) {
        shiftToLive()
        return
    }
    val oldest = t.oldest()
    val at = if (oldest != null) maxOf(target, oldest) else target
    reopenShift(t.at(at))
    val edge = if (oldest != null && target < oldest) "  ·  as far back as it goes" else ""
    showShiftNote((if (deltaMs < 0) "⏪  " else "⏩  ") + clock((now - at).coerceAtLeast(0)) + " behind live" + edge)
}

/** To [behind] ms behind live (the live bar tapped or dragged on a phone). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.shiftToBehind(behind: Long) {
    val t = shift ?: return
    val p = player ?: return
    val now = System.currentTimeMillis()
    shiftBy((now - behind) - t.showingAt(p.currentPosition))
}

/** From a paused or rewound live channel to what's on now. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.shiftToLive() {
    val t = shift ?: return
    reopenShift(t.live())
    showShiftNote("Live")
}

/** Opens the buffer at another point (the rest of the player stays as it is). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.reopenShift(url: String) {
    val ch = queue.getOrNull(index) ?: return
    val v = vlc
    if (v != null) {
        v.load(url, ch.name, headersFor(ch).first, ch.referrer, 0L, hardware = true)
        updateShiftViews()
        return
    }
    val p = exo ?: return
    val ds = currentDataSource ?: return
    val ex = currentExtractors ?: return
    val item = MediaItem.Builder()
        .setUri(url)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(ch.name).build())
        .build()
    currentItem = item
    p.setMediaSource(DefaultMediaSourceFactory(ds, ex).createMediaSource(item))
    p.prepare()
    p.playWhenReady = true
    updateShiftViews()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showShiftNote(text: String) {
    if (!seekViewReady || pendingSeek != null) return
    seekView.text = text
    seekView.visibility = View.VISIBLE
    handler.removeCallbacks(hideSeek)
    handler.postDelayed(hideSeek, 1_800)
}

/** "Live · −1:20" on the button while paused or rewound; "Back to live" after From the start. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateShiftViews() {
    if (!liveButtonReady) return
    val t = shift
    val p = player
    val behind = if (t != null && p != null) t.behind(p.currentPosition) else 0L
    val label = when {
        liveBeforeStartOver != null -> "Back to live"
        t != null && behind > 10_000 -> "Live  ·  −" + clock(behind)
        else -> null
    }
    liveButton.visibility = if (label != null) View.VISIBLE else View.GONE
    if (label != null && liveButton.tag != label) setPillLabel(liveButton, label)
    // The live bar: playing from the buffer, on a live channel (not a show from its start).
    if (liveBarReady) {
        val bar = t != null && p != null && liveBeforeStartOver == null && queue.getOrNull(index)?.kind == Kind.LIVE && !inPip
        liveBar.visibility = if (bar) View.VISIBLE else View.GONE
        if (bar) {
            val now = System.currentTimeMillis()
            val window = repo.state.value.settings.liveBufferMinutes.coerceAtLeast(1) * 60_000L
            val held = t.oldest()?.let { now - it } ?: 0L
            liveBar.set(window, held, behind)
        }
    }
}

/** Live TV: the Record button, and "Recording" while this channel is being recorded. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateRecordButton() {
    if (!recordButtonReady) return
    val ch = queue.getOrNull(index)
    val show = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && dual == null &&
        repo.currentPlaylist != null && !repo.kidsActive && !inPip
    recordButton.visibility = if (show) View.VISIBLE else View.GONE
    if (ch == null || !show) return
    val label = if (app.falak.player.record.RecordCenter.busyNow(ch.id) != null) "● Recording" else "Record"
    if (recordButton.tag != label) setPillLabel(recordButton, label)
}

/** Record this channel: the programme on now (from its start when the buffer has it), or for a while; or stop. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showRecordDialog() {
    if (repo.kidsActive) return // (11.3) as the button, which isn't there in Kids
    val ch = queue.getOrNull(index) ?: return
    val pl = repo.currentPlaylist ?: return
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) return
    val rc = app.falak.player.record.RecordCenter
    val busy = rc.busyNow(ch.id)
    if (busy != null) {
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Recording “${busy.title}”")
            .setMessage(
                "Since ${time(busy.startedAt.takeIf { it > 0 } ?: busy.start)}, until ${time(busy.stop)}  ·  " +
                    app.falak.player.OfflineCenter.sizeLabel(busy.size),
            )
            .setPositiveButton("Stop recording") { _, _ ->
                rc.stop(busy.id)
                toast("Saved in Recordings")
            }
            .setNegativeButton("Keep recording", null)
            .setNeutralButton("Recordings") { _, _ -> leaveTo("RECORDINGS") }
            .show()
        return
    }
    val now = System.currentTimeMillis()
    val late = repo.state.value.settings.recordLate.coerceIn(0, 60) * 60_000L
    val prog = repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }
    val choices = ArrayList<Pair<String, () -> Unit>>()
    if (prog != null && prog.stop > now + 60_000L) {
        // From its start when the buffer still has it.
        val fromStart = shift?.oldest()?.let { it <= prog.start } == true
        choices += "“${prog.title}” until ${time(prog.stop + late)}" + (if (fromStart) " (from its start)" else "") to {
            startRecording(pl, ch, prog, prog.stop + late)
        }
    }
    for ((label, minutes) in listOf("30 minutes" to 30, "1 hour" to 60, "2 hours" to 120, "3 hours" to 180)) {
        choices += "For $label" to { startRecording(pl, ch, null, System.currentTimeMillis() + minutes * 60_000L) }
    }
    android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Record ${ch.name}")
        .setItems(choices.map { it.first }.toTypedArray()) { d, which ->
            d.dismiss()
            choices[which].second()
        }
        .setNegativeButton("Close", null)
        .show()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startRecording(pl: app.falak.player.data.Playlist, ch: Channel, prog: app.falak.player.data.Program?, until: Long) {
    val r = app.falak.player.record.RecordCenter.recordNow(pl, ch, prog, until)
    if (r == null) {
        toast("This channel can't be recorded")
        return
    }
    FreezeWatch.note("record now")
    // 9.1: like the Recordings page, says when the planned recordings go over Android 15's 6 hours a day.
    val over = app.falak.player.record.RecordCenter.overDailyLimit(r)
    toast(app.falak.player.record.BackgroundLimit.withNote("Recording “${r.title}” until ${time(r.stop)}. It's saved in Recordings.", over))
    updateRecordButton()
}

/** A recording of another channel uses a connection: said once (many providers allow only one). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hintRecording(ch: Channel, url: String) {
    if (recordHintShown || ch.kind != Kind.LIVE) return
    val rec = app.falak.player.record.RecordCenter.book.value.recordings.firstOrNull {
        it.state == app.falak.player.record.RecState.RECORDING && it.channelId != ch.id && it.url != url
    } ?: return
    recordHintShown = true
    toast("Recording “${rec.title}” on ${rec.channelName}. If your subscription allows one connection, this channel may not play until it ends.")
}
