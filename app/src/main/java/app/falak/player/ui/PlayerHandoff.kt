package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.R
import app.falak.player.data.mine
import app.falak.player.data.Kind
import app.falak.player.data.progressKey
import app.falak.player.repo
import app.falak.player.autoSync
import app.falak.player.ui.PlayerActivity.Hop
import app.falak.player.ui.PlayerActivity.Companion.HOP_LABEL

// The half-time hop to another channel and back, and handing what's playing to a linked device, moved out
// of PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateHopButton() {
    if (!hopButtonReady) return
    val ch = queue.getOrNull(index)
    val live = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    val h = hop
    val v = if (h != null || (live && dual == null && !inPip)) View.VISIBLE else View.GONE
    val changed = hopButton.visibility != v
    hopButton.visibility = v
    val label = if (h == null) {
        HOP_LABEL
    } else {
        val left = ((h.until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        "Back in " + if (left >= 60) "${(left + 59) / 60} min" else "$left s"
    }
    if (hopButton.tag != label) setPillLabel(hopButton, label)
    if (changed && sleepButtonReady) {
        if (tvLayout) fitTvPills() else fitPills()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hopClicked() {
    val h = hop
    if (h != null) {
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Back to ${h.name} at ${time(h.until)}")
            .setItems(arrayOf("Go back now", "Stay here (cancel)")) { d, which ->
                d.dismiss()
                if (which == 0) hopBack() else hop = null
                updateHopButton()
            }
            .setNegativeButton("Close", null)
            .show()
        return
    }
    val ch = queue.getOrNull(index) ?: return
    val wall = System.currentTimeMillis()
    val choices = ArrayList<Pair<String, Long>>()
    for (m in listOf(5, 10, 15, 20)) choices += "In $m minutes" to wall + m * 60_000L
    // The guide: when this channel's next programme starts (the match after the studio talk).
    val progs = repo.epg.value[ch.epgKey]
    val nextStart = progs?.firstOrNull { wall >= it.start && wall < it.stop }?.stop ?: progs?.firstOrNull { it.start > wall }?.start
    val next = progs?.firstOrNull { it.start == nextStart }
    if (nextStart != null && nextStart - wall in 60_000L..4 * 3_600_000L) {
        choices += (if (next != null) "When “${next.title}” starts (${time(nextStart)})" else "When the next programme starts (${time(nextStart)})") to nextStart
    }
    android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Watch something else, then back to ${ch.name}")
        .setItems(choices.map { it.first }.toTypedArray()) { d, which ->
            d.dismiss()
            val until = choices[which].second
            hop = Hop(queue, index, ch.id, ch.name, until)
            updateHopButton()
            Toast.makeText(this, "Back to ${ch.name} at ${time(until)}. Change channel as you like.", Toast.LENGTH_LONG).show()
            openBrowser()
        }
        .setNegativeButton("Close", null)
        .show()
}

/** Once a second: the time left on the button, and back when it's time. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hopTick() {
    val h = hop ?: return
    if (System.currentTimeMillis() >= h.until) hopBack() else updateHopButton()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hopBack() {
    val h = hop ?: return
    hop = null
    updateHopButton()
    // Already there, stopped by the sleep timer or "Still watching?": nothing to do.
    if (queue.getOrNull(index)?.id == h.id || sleptByTimer || h.at !in h.list.indices) return
    saveProgress()
    rememberPrevious()
    queue = h.list
    repo.playQueue = h.list
    index = h.at
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = true)
    Toast.makeText(this, "Back to ${h.name}", Toast.LENGTH_SHORT).show()
}

/** What plays here, as a linked device would play it (null for what only this device can open). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.handItem(): app.falak.player.data.HandItem? {
    val ch = queue.getOrNull(index) ?: return null
    val pl = repo.currentPlaylist ?: return null
    if (!app.falak.player.data.Handoff.canHand(ch, pl.isPortal)) return null
    val p = player
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    val state = repo.state.value
    val seriesId = repo.currentSeries?.seriesId?.takeIf { ch.kind == Kind.SERIES }
        ?: state.progress[progressKey(state.mine(pl.id), ch.id)]?.seriesId.orEmpty()
    return app.falak.player.data.HandItem(
        playlist = app.falak.player.data.SyncMerge.syncId(state, pl.id),
        channel = ch,
        pos = if (live) 0 else p?.currentPosition?.coerceAtLeast(0) ?: 0,
        dur = if (live) 0 else p?.duration?.takeIf { it > 0 } ?: 0,
        seriesId = seriesId,
    )
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateHandoffButton() {
    if (!handoffButtonReady) return
    val sync = autoSync
    val ch = queue.getOrNull(index)
    val show = ch != null && dual == null && castingTo == null && !inPip && sync.runningKey != null && sync.anyNearby &&
        app.falak.player.data.Handoff.canHand(ch, repo.currentPlaylist?.isPortal == true)
    val v = if (show) View.VISIBLE else View.GONE
    if (handoffButton.visibility != v) {
        handoffButton.visibility = v
        if (tvLayout) fitTvPills() else fitPills()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.handoffClicked() {
    val devices = autoSync.nearby()
    when (devices.size) {
        0 -> toast("No linked device found on this Wi-Fi. Open The Player on it and try again.")
        1 -> handTo(devices[0].first, devices[0].second)
        else -> android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Play this on")
            .setItems(devices.map { it.first }.toTypedArray()) { d, which ->
                d.dismiss()
                handTo(devices[which].first, devices[which].second)
            }
            .setNegativeButton("Close", null)
            .show()
    }
}

/** Sends what plays to [name]; once it plays there, it stops here. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.handTo(name: String, address: String) {
    val item = handItem() ?: return toast("This can't play on another device")
    saveProgress()
    Toast.makeText(this, "Sending to $name…", Toast.LENGTH_SHORT).show()
    val sync = autoSync
    Thread({
        val answer = sync.ask(address, app.falak.player.data.LinkAsk("play", System.currentTimeMillis(), item = item))
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (answer.ok) {
                Toast.makeText(this, "Playing on $name", Toast.LENGTH_SHORT).show()
                FreezeWatch.note("handed to another device")
                finish()
            } else {
                toast("$name: ${answer.message}")
            }
        }
    }, "handoff").start()
}

/** Once a second: what plays, for a linked phone's second screen; the hand-off button. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.linkTick() {
    updateHandoffButton()
    // The top bar's clock (8.45), when the minute turns while the controls are up.
    if (clockShownAt >= 0 && clockShownAt != System.currentTimeMillis() / 60_000 && playerView.isControllerFullyVisible) updateTopBar()
    val item = handItem()
    if (item == null) {
        repo.handNow = null
        return
    }
    val ch = item.channel
    val wall = System.currentTimeMillis()
    val progs = if (ch.kind == Kind.LIVE) repo.epg.value[ch.epgKey] else null
    val now = progs?.firstOrNull { wall >= it.start && wall < it.stop }
    val next = progs?.firstOrNull { it.start >= (now?.stop ?: wall) }
    repo.handNow = app.falak.player.data.NowState(
        item = item,
        playing = player?.playWhenReady == true && !sleptByTimer,
        now = now?.let { app.falak.player.data.HandProgram(it.start, it.stop, it.title, it.desc.take(600)) },
        next = next?.let { app.falak.player.data.HandProgram(it.start, it.stop, it.title, it.desc.take(300)) },
    )
}
