package app.falak.player.ui

import app.falak.player.FreezeWatch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.falak.player.player.NoPicture
import app.falak.player.player.Engine
import app.falak.player.player.VlcPlayer
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.NO_PICTURE_MS
import app.falak.player.ui.PlayerActivity.Companion.sessionEngine

// Keeping playback going: no internet, no picture, a frozen picture, stalls, the provider's account and the
// service log, moved out of PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

/**
 * (8.74) The internet is gone: no network at all, or the network lost the "works" mark (VALIDATED) Android
 * gives it after it had it here. Some places block Android's own check, so a network that never had the mark
 * is taken as working (as before: the old error path).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.internetGone(): Boolean = try {
    val cm = getSystemService(android.net.ConnectivityManager::class.java)
    val net = cm?.activeNetwork
    when {
        cm == null -> false
        net == null -> true
        else -> {
            val ok = cm.getNetworkCapabilities(net)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            if (ok) sawValidated = true
            sawValidated && !ok
        }
    }
} catch (e: Exception) {
    false
}

/**
 * (8.74) The internet went away while [ch] played: keep its place, stop, say so, and play it again by itself
 * once the connection is back ([internetTick], every 2 s). Before: one more try, then VLC (kept for that
 * title until the app closed), then "Can't play", and nothing when the connection came back.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.waitForInternet(ch: Channel) {
    val p = player
    if (p != null && (ch.kind != Kind.LIVE || ch.id.startsWith("cu:"))) {
        val at = p.currentPosition
        if (at > 0) resumePositionMs = at
    }
    saveProgress()
    runCatching { p?.stop() }
    if (internetWait.waitingFor != ch.id) FreezeWatch.note("no internet: waiting")
    internetWait.start(ch.id)
    hideLoading()
    showMessage("No internet connection\nIt goes on by itself when the connection is back")
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.internetTick() {
    val id = internetWait.tick() ?: return
    val ch = queue.getOrNull(index) ?: return
    if (ch.id != id) return
    FreezeWatch.note("internet back: playing again")
    retried = false
    playCurrent(showInfo = false)
}

/**
 * (8.70; the owner: films opened before the app closed "for any reason" weren't in Continue watching) The
 * progress was saved only when the player closed normally: a crash, Android closing the app or the power going
 * left nothing. Now a film or episode playing is saved once it is past 45 s (Continue watching keeps nothing
 * under 30 s), then every 2 minutes (one small write, off the main thread).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.keepProgress() {
    val ch = queue.getOrNull(index) ?: return
    val now = android.os.SystemClock.elapsedRealtime()
    // (11.3) Casting: the Chromecast's place, seen every time and kept every 2 minutes.
    if (castPlays(ch)) {
        noteCastPlace()
        if (now - keptAt >= 120_000) {
            keptAt = now
            saveProgress()
        }
        return
    }
    val p = player ?: return
    if (ch.kind == Kind.LIVE || ch.id.startsWith("cu:") || !p.isPlaying) return
    val due = if (keptFor != ch.id) p.currentPosition >= 45_000 else now - keptAt >= 120_000
    if (!due) return
    keptFor = ch.id
    keptAt = now
    saveProgress()
}

/**
 * Sound and subtitles but a black screen (8.51, the owner): ExoPlayer took the picture but never
 * drew a frame (a decoder that accepts it and shows nothing: some HEVC 10-bit, Dolby Vision, MPEG-2
 * or 4K on boxes that can't). After [NO_PICTURE_MS] of sound the item moves to VLC, at the same place.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.checkPicture() {
    // Only while the picture is on screen: in the background (Listen mode, screen off) there is none to draw.
    if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
        soundSinceMs = 0L
        vlcSoundSinceMs = 0L
        return
    }
    vlc?.let { checkVlcPicture(it) }
    val p = exo ?: return
    val ch = queue.getOrNull(index) ?: return
    if (engine == Engine.VLC || frameShown || castingTo != null || dual != null || NoPicture.has(ch.id)) return
    val hasVideo = p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
    if (!hasVideo || !p.isPlaying) {
        soundSinceMs = 0L
        return
    }
    val now = android.os.SystemClock.elapsedRealtime()
    if (soundSinceMs == 0L) {
        soundSinceMs = now
        return
    }
    if (now - soundSinceMs >= NO_PICTURE_MS) noPictureSwitch(ch, "no frame in ${(now - soundSinceMs) / 1000} s")
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.checkVlcPicture(v: VlcPlayer) {
    val ch = queue.getOrNull(index) ?: return
    if (NoPicture.has(ch.id) || castingTo != null || dual != null || !v.isPlaying || v.vouts > 0 || !v.hasVideo()) {
        vlcSoundSinceMs = 0L
        return
    }
    val now = android.os.SystemClock.elapsedRealtime()
    if (vlcSoundSinceMs == 0L) {
        vlcSoundSinceMs = now
        return
    }
    if (now - vlcSoundSinceMs < NO_PICTURE_MS) return
    vlcSoundSinceMs = 0L
    NoPicture.note(ch.id, null)
    FreezeWatch.note("no picture with VLC's hardware decoding: VLC decoding itself")
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) resumePositionMs = v.currentPosition
    saveProgress()
    showMessage("No picture · Trying again…")
    playCurrent(showInfo = false)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.noPictureSwitch(ch: Channel, why: String, picture: androidx.media3.common.Format? = null) {
    if (NoPicture.has(ch.id) || engine == Engine.VLC || queue.getOrNull(index)?.id != ch.id) return
    NoPicture.note(ch.id, picture ?: exo?.videoFormat)
    // (11.3) This player was picked by hand: it isn't changed, and opening it again would only be black again.
    if (sessionEngine != null && desiredEngine(ch) != Engine.VLC) {
        FreezeWatch.note("no picture with ${engine.short} ($why), picked by hand")
        hideLoading()
        showMessage("No picture with this player\nTry Player → VLC")
        return
    }
    FreezeWatch.note("no picture with ${engine.short} ($why): VLC")
    player?.let { p -> if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) resumePositionMs = p.currentPosition }
    saveProgress()
    retried = false
    showMessage("No picture with this player · Trying VLC…")
    playCurrent(showInfo = false)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.checkFrozen() {
    val p = player ?: return
    val ch = queue.getOrNull(index) ?: return
    val state = p.playbackState
    // A torrent waits for its pieces (its own window says how it's going): not a freeze.
    val torrent = ch.id.startsWith("addon:") && currentUrl.contains("127.0.0.1")
    val watching = p.playWhenReady && castingTo == null && dual == null && !torrent &&
        state != Player.STATE_IDLE && state != Player.STATE_ENDED
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && liveBeforeStartOver == null
    val action = freezeRule.step(
        now = android.os.SystemClock.elapsedRealtime(),
        itemId = ch.id,
        watching = watching,
        buffering = state == Player.STATE_BUFFERING,
        ready = state == Player.STATE_READY,
        playing = p.isPlaying,
        position = p.currentPosition,
        moves = exo != null,
        started = wasReady,
        live = live,
        buffered = p.bufferedPosition,
    )
    // (8.74) Stuck because the internet went away: wait for it instead of restarting or giving up.
    if (action != app.falak.player.player.FreezeRule.Action.NONE && internetWait.goneNow()) {
        waitForInternet(ch)
        return
    }
    when (action) {
        app.falak.player.player.FreezeRule.Action.RESTART -> {
            FreezeWatch.note("stuck: started again")
            showMessage("Reconnecting…")
            retried = false
            if (live) {
                handler.post { playCurrent(showInfo = false) }
            } else if (exo == null) {
                // (11.3) VLC: opened again where it was.
                p.currentPosition.takeIf { it > 0 }?.let { resumePositionMs = it }
                handler.post { playCurrent(showInfo = false) }
            } else {
                // A film or episode: opened again where it was.
                val at = p.currentPosition
                p.stop()
                p.prepare()
                p.seekTo(at)
                p.playWhenReady = true
            }
        }
        app.falak.player.player.FreezeRule.Action.GIVE_UP -> {
            FreezeWatch.note("stuck: gave up")
            showKeepsFreezing(ch)
        }
        app.falak.player.player.FreezeRule.Action.NONE -> {}
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.showKeepsFreezing(ch: Channel) {
    val what = if (ch.kind == Kind.LIVE) "channel" else "video"
    val hint = if (engine != Engine.VLC) "\nTry another channel, or Player → VLC" else "\nTry another channel"
    showMessage("This $what keeps freezing$hint")
}

/**
 * (11.3) The provider closed a live channel's stream (no error, just its end): the last picture stood still for good.
 * Opened again a second later, no more often than a frozen one ([app.falak.player.player.FreezeRule]).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.liveEnded(ch: Channel) {
    if (castingTo != null || sleptByTimer || player?.playWhenReady != true) return
    if (internetWait.goneNow()) {
        handler.post { if (queue.getOrNull(index)?.id == ch.id) waitForInternet(ch) }
        return
    }
    if (freezeRule.ended(android.os.SystemClock.elapsedRealtime(), ch.id) != app.falak.player.player.FreezeRule.Action.RESTART) {
        FreezeWatch.note("live stream ended again: gave up")
        hideLoading()
        showKeepsFreezing(ch)
        return
    }
    FreezeWatch.note("live stream ended: started again")
    showMessage("Reconnecting…")
    retried = false
    handler.postDelayed({
        if (queue.getOrNull(index)?.id == ch.id && player?.playbackState == Player.STATE_ENDED && !sleptByTimer) playCurrent(showInfo = false)
    }, 1_000)
}

private const val DOLBY_NOTE =
    "Dolby Vision version: this screen can't show its colours right. Another version of this film may look better."

/** (11.3) The Dolby Vision note, once the film [id] plays (starting clears the messages), for 8 seconds. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.tellDolby(id: String, tries: Int = 0) {
    if (queue.getOrNull(index)?.id != id) return
    if (player?.playbackState != Player.STATE_READY && tries < 30) {
        handler.postDelayed({ tellDolby(id, tries + 1) }, 1_000)
        return
    }
    showMessage(DOLBY_NOTE)
    handler.postDelayed({ if (messageView.text.toString() == DOLBY_NOTE) hideMessage() }, 8_000)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onStall() {
    val ch = queue.getOrNull(index) ?: return
    if (ch.kind != Kind.LIVE || dual != null) return
    val versions = repo.currentIndex.versions[ch.id] ?: return
    val now = android.os.SystemClock.elapsedRealtime()
    stalls.addLast(now)
    while (stalls.isNotEmpty() && now - stalls.first() > 60_000L) stalls.removeFirst()
    if (stalls.size < 3) return
    fun base(u: String) = u.removeSuffix(".m3u8").removeSuffix(".ts")
    val playing = versions.indexOfFirst { base(it.url) == base(currentUrl) }.coerceAtLeast(0)
    val rank = app.falak.player.data.qualityRank(versions[playing])
    val next = versions.drop(playing + 1).firstOrNull { app.falak.player.data.qualityRank(it) < rank } ?: return
    stalls.clear()
    wasReady = false
    FreezeWatch.note("lighter version after stalls")
    val label = next.tidyQuality ?: app.falak.player.data.Tidy.qualityLabel(next.name)
    showMessage("Switching to a lighter version" + (label?.let { " ($it)" } ?: "") + " for smoother playback…")
    retried = false
    handler.post { playCurrent(showInfo = false, overrideUrl = next.url) }
}

/** Live channels only: films and episodes start and stop to load differently (seeking, big files). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.countsForService(ch: Channel?): Boolean = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && dual == null

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceLog(change: (app.falak.player.data.ServiceLog) -> app.falak.player.data.ServiceLog) {
    val id = repo.currentPlaylist?.id ?: return
    app.falak.player.data.ServiceLogStore.update(filesDir, id, change)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceStarting(ch: Channel) {
    if (!countsForService(ch)) {
        serviceStartAt = 0L
        return
    }
    // Tried again in another format or from a backup copy: still the same start.
    if (ch.id != serviceStartFor || serviceStartAt == 0L) {
        serviceStartFor = ch.id
        serviceStartAt = android.os.SystemClock.elapsedRealtime()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceReady() {
    val at = serviceStartAt
    if (at == 0L) return
    serviceStartAt = 0L
    val took = android.os.SystemClock.elapsedRealtime() - at
    if (took in 0L..60_000L) serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), startMs = took) }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceStall() {
    if (!countsForService(queue.getOrNull(index))) return
    if (android.os.SystemClock.elapsedRealtime() - lastSeekAt < 3_000L) return
    serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), stalls = 1) }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceFailed(ch: Channel) {
    serviceStartAt = 0L
    if (!countsForService(ch)) return
    // (11.3) The report names it, for anyone who opens Settings: not a channel behind the PIN.
    val s = repo.state.value.settings
    if (behindPin(s, repo.currentPlaylist?.id.orEmpty(), ch.group)) return
    serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), failed = ch.name) }
}

/** Once a second: live TV watched, written down every minute (and to the file every 5). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.serviceTick() {
    if (player?.isPlaying == true && countsForService(queue.getOrNull(index))) serviceWatchedMs += 1_000L
    serviceTicks++
    if (serviceTicks % 60 == 0) flushWatched()
    if (serviceTicks % 300 == 0) {
        val dir = filesDir
        Thread { app.falak.player.data.ServiceLogStore.save(dir) }.start()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.flushWatched() {
    val ms = serviceWatchedMs
    if (ms <= 0L) return
    serviceWatchedMs = 0L
    serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), watchedMs = ms) }
}

/**
 * Xtream logins: asks the provider about the account, and when it explains the refusal (every
 * connection in use, the subscription ended or suspended) says so instead of a bare error.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.explainRefusal() {
    // A combined playlist: the account of the playlist this channel came from.
    val pl = repo.currentPlaylist?.let { cur -> queue.getOrNull(index)?.let { repo.sourceOf(cur, it.id) } ?: cur } ?: return
    val api = repo.xtreamFor(pl) ?: return
    val url = currentUrl
    failedUrl = url
    lifecycleScope.launch {
        val read = withContext(Dispatchers.IO) { runCatching { api.account() }.getOrNull() } ?: return@launch
        val a = read.copy(who = app.falak.player.data.Accounts.owner(pl))
        app.falak.player.data.AccountStore.put(applicationContext, pl.id, a)
        val format = app.falak.player.data.AppDates.date(this@explainRefusal)
        val why = app.falak.player.data.Accounts.refusal(a, System.currentTimeMillis()) { format.format(java.util.Date(it)) }
            ?: return@launch
        if (failedUrl == url && !isFinishing) showMessage(why)
    }
}
