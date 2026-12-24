package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.PrayerAlerts
import app.falak.player.player.SleepTimer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.R
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.STILL_ANSWER_S

// Kids time, "Still watching?", the sleep timer, prayer times and the ambient screen, moved out of
// PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

/** Once a second: paused long enough (and nothing else on screen)? */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.ambientTick() {
    val p = player
    val resting = p != null && !p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED &&
        !browserOpen && !menuOpen && !styleOpen && upNext == null && !inPip
    pausedSecs = if (resting) pausedSecs + 1 else 0
    // (11.3) Playing again some other way (a headset's button, back from Home): the pictures go.
    if (!resting && ambientOn) ambientOn = false
    if (!ambientOn && pausedSecs >= AMBIENT_PAUSED_S && repo.state.value.settings.ambient) {
        val idx = repo.currentIndex
        ambientSlides = ambientSlides(idx.movies, idx.series, emptyMap(), repo.excludedGroups)
        ambientOn = true
        FreezeWatch.note("ambient screen")
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hideAmbient() {
    ambientOn = false
    pausedSecs = 0
    playerView.showController()
}

/** A new reminder: pause what's playing, if that's what was chosen. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onPrayer(alert: app.falak.player.PrayerAlerts.Alert?) {
    if (alert == null) {
        prayerPaused = false
        return
    }
    if (alert.at == prayerSeen) return
    prayerSeen = alert.at
    if (repo.state.value.settings.prayerMode == "pause" && dual != null) endDual(keep = 0, replay = false)
    val p = player ?: return
    if (repo.state.value.settings.prayerMode == "pause" && p.isPlaying) {
        p.pause()
        prayerPaused = true
        FreezeWatch.note("paused for prayer")
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.endPrayerPause(resume: Boolean) {
    val wasPaused = prayerPaused
    prayerPaused = false
    app.falak.player.PrayerAlerts.dismiss()
    if (resume && wasPaused) {
        val p = player ?: return
        // Live TV picks up where the channel is now, not where it stopped.
        // (11.3: through the buffer that is its newest point, not where this player opened it.)
        if (queue.getOrNull(index)?.kind == Kind.LIVE) {
            if (shift != null) shiftToLive() else p.seekToDefaultPosition()
        }
        p.play()
    }
}

/** Once a second in the Kids profile: time watched, "10 minutes left", and time up or bedtime. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.kidsTick() {
    if (!repo.kidsActive) return
    val p = player
    if (p?.isPlaying == true) app.falak.player.data.KidsClock.watched(this, 1_000L)
    val st = app.falak.player.data.KidsClock.state(this, repo.state.value.settings)
    val left = st.minutesLeft
    if (left != null && left in 1..10 && !kidsWarned && st.block == null) {
        kidsWarned = true
        android.widget.Toast.makeText(this, if (left == 1) "1 minute of watching left today" else "$left minutes of watching left today", android.widget.Toast.LENGTH_LONG).show()
    }
    val block = st.block ?: return
    val waiting = kidsFinishing
    if (waiting != null) {
        // (11.3) Only what was on when the time ran out may finish, not what is picked after it.
        if (queue.getOrNull(index)?.id != kidsFinishFor) {
            kidsStop(waiting)
            return
        }
        if (kidsFinishAt > 0L && System.currentTimeMillis() >= kidsFinishAt) kidsStop(waiting)
        return
    }
    // What's on ends soon: it finishes first.
    val ch = queue.getOrNull(index)
    val wall = System.currentTimeMillis()
    if (ch != null && p != null) {
        if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) {
            val rest = p.duration - p.currentPosition
            if (p.duration > 0 && rest in 0L..app.falak.player.data.KidsTime.GRACE_MS) {
                kidsFinishing = block
                kidsFinishFor = ch.id
                kidsFinishAt = 0L
                android.widget.Toast.makeText(this, "That's all after this one", android.widget.Toast.LENGTH_LONG).show()
                return
            }
        } else {
            val prog = repo.epg.value[ch.epgKey]?.firstOrNull { wall >= it.start && wall < it.stop }
            if (prog != null && prog.stop - wall in 0L..app.falak.player.data.KidsTime.GRACE_MS) {
                kidsFinishing = block
                kidsFinishFor = ch.id
                kidsFinishAt = prog.stop
                android.widget.Toast.makeText(this, "That's all after “${prog.title}”", android.widget.Toast.LENGTH_LONG).show()
                return
            }
        }
    }
    kidsStop(block)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.kidsStop(block: app.falak.player.data.KidsTime.Block) {
    kidsFinishing = null
    FreezeWatch.note("kids screen time: stopped")
    app.falak.player.data.KidsClock.flush(this)
    saveProgress()
    stopCast()
    app.falak.player.data.KidsClock.stop(block)
    finish()
}

/** Once a second: hours without a key or touch → ask; a minute without an answer → stop. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stillTick() {
    val d = stillDialog
    if (d != null) {
        stillLeft--
        if (stillLeft <= 0) {
            stillDialog = null
            runCatching { d.dismiss() }
            stillStop()
        } else {
            d.setMessage(stillText())
        }
        return
    }
    val hours = repo.state.value.settings.stillWatchingHours
    val now = android.os.SystemClock.elapsedRealtime()
    // Paused, stopped or sent to a Chromecast: nothing is used up here; the count starts again.
    if (hours <= 0 || sleptByTimer || castingTo != null || inPip || player?.playWhenReady != true) {
        lastTouchMs = now
        return
    }
    if (now - lastTouchMs < hours * 3_600_000L) return
    showStillDialog()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showStillDialog() {
    stillLeft = STILL_ANSWER_S
    stillDialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Still watching?")
        .setMessage(stillText())
        .setPositiveButton("Keep watching") { _, _ ->
            stillDialog = null
            lastTouchMs = android.os.SystemClock.elapsedRealtime()
        }
        .setNegativeButton("Stop") { _, _ ->
            stillDialog = null
            stillStop()
        }
        .setOnCancelListener {
            // Back: as Keep watching (someone is there).
            stillDialog = null
            lastTouchMs = android.os.SystemClock.elapsedRealtime()
        }
        .show()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stillText() = "Nothing pressed for a while. It stops in $stillLeft s to save your data and your provider's connection."

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stillStop() {
    FreezeWatch.note("still watching: no answer, stopped")
    if (dual != null) endDual(keep = 0, replay = false)
    stopForNow("Stopped: nobody seemed to be watching\n${if (tvLayout) "OK" else "Play"} carries on")
    lastTouchMs = android.os.SystemClock.elapsedRealtime()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateSleepButton() {
    if (!sleepButtonReady) return
    val label = SleepTimer.buttonLabel(android.os.SystemClock.elapsedRealtime())
    if (sleepButton.tag != label) setPillLabel(sleepButton, label)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showSleepDialog() {
    val ch = queue.getOrNull(index) ?: return
    val now = android.os.SystemClock.elapsedRealtime()
    val choices = ArrayList<Pair<String, () -> Unit>>()
    if (SleepTimer.isOn) choices += "Off" to { SleepTimer.cancel() }
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    if (!live) {
        val what = when (ch.kind) {
            Kind.SERIES -> "episode"
            Kind.MOVIE -> "film"
            else -> "programme"
        }
        choices += "At the end of this $what" to { SleepTimer.endOf(ch.id, "End of this $what") }
    } else {
        // The programme on now, from the guide: stop when it ends.
        val wall = System.currentTimeMillis()
        val prog = repo.epg.value[ch.epgKey]?.firstOrNull { wall >= it.start && wall < it.stop }
        if (prog != null && prog.stop - wall in 2 * 60_000L..6 * 3_600_000L) {
            choices += "At the end of “${prog.title}” (${time(prog.stop)})" to {
                SleepTimer.at(android.os.SystemClock.elapsedRealtime() + (prog.stop - System.currentTimeMillis()), "End of the programme")
            }
        }
    }
    for (m in listOf(15, 30, 45, 60, 90, 120)) {
        val label = when (m) {
            60 -> "In 1 hour"
            90 -> "In 1½ hours"
            120 -> "In 2 hours"
            else -> "In $m minutes"
        }
        choices += label to { SleepTimer.after(m, android.os.SystemClock.elapsedRealtime()) }
    }
    val title = when (SleepTimer.mode) {
        SleepTimer.Mode.OFF -> "Sleep timer"
        SleepTimer.Mode.END_OF_ITEM -> "Sleep timer · ${SleepTimer.label}"
        SleepTimer.Mode.AT_TIME -> "Sleep timer · stops at ${time(System.currentTimeMillis() + (SleepTimer.remaining(now) ?: 0L))}"
    }
    // (8.71) In the panel on the right, like every list of the player.
    openDrawer(title, choices.map { (label, act) ->
        PlayerDrawer.Row(label, muted = label == "Off") {
            act()
            if (dual == null && !SleepTimer.isOn) setSleepVolume(1f)
            updateSleepButton()
        }
    })
}

/** Once a second: the button's time left, the fade over the last minute, and the stop. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.sleepTick() {
    updateSleepButton()
    val now = android.os.SystemClock.elapsedRealtime()
    if (!SleepTimer.isOn) {
        if (dual == null) setSleepVolume(1f)
        return
    }
    // Set every second while it runs: a new stream (or player) starts at full volume.
    if (dual == null) setSleepVolume(SleepTimer.volume(now), always = true)
    if (SleepTimer.due(now)) sleepStop()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setSleepVolume(v: Float, always: Boolean = false) {
    if (v == sleepVolume && !always) return
    sleepVolume = v
    exo?.volume = v
    vlc?.setLevel(v)
}

/** Time's up: what plays stops (a live channel lets go of its connection) and the screen may sleep. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.sleepStop() {
    SleepTimer.cancel()
    FreezeWatch.note("sleep timer stopped playback")
    // (11.3) Several screens: all of them stop, not only the main one.
    if (dual != null) endDual(keep = 0, replay = false)
    stopForNow("Stopped by the sleep timer\n${if (tvLayout) "OK" else "Play"} carries on")
}

/** What plays stops (a live channel lets go of its connection), [message] shows, and OK carries on. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stopForNow(message: String) {
    saveProgress()
    stopCast()
    val ch = queue.getOrNull(index)
    val p = player
    if (ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) {
        p?.stop()
        releaseShift()
    } else {
        p?.pause()
    }
    stopAutoCaptions()
    if (dual == null) setSleepVolume(1f)
    sleptByTimer = true
    playerView.keepScreenOn = false
    playerView.hideController()
    showMessage(message)
    updateSleepButton()
}

/** (11.3) Playing again after the sleep timer by any way (the paused page, the play button): its message goes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.carriedOn() {
    if (!sleptByTimer) return
    sleptByTimer = false
    playerView.keepScreenOn = true
    hideMessage()
    resumeAutoCaptions()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.wakeFromSleep() {
    sleptByTimer = false
    playerView.keepScreenOn = true
    hideMessage()
    val ch = queue.getOrNull(index) ?: return
    if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) {
        playCurrent(showInfo = true)
    } else {
        player?.play()
        resumeAutoCaptions()
    }
}
