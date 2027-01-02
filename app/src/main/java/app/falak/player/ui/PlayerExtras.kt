package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.ProgramAlerts
import app.falak.player.data.ProgramAlert
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.Settings
import app.falak.player.R
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.PIP_ACTION
import app.falak.player.ui.PlayerActivity.Companion.PIP_DO
import app.falak.player.ui.PlayerActivity.Companion.PIP_NEXT
import app.falak.player.ui.PlayerActivity.Companion.PIP_PREVIOUS
import app.falak.player.ui.PlayerActivity.Companion.PIP_TOGGLE

// Picture in picture, the screen lock, sound timing, stream info, the Home button, Listen mode and
// programme alerts, moved out of PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

/**
 * Android 12+: the small window opens as the Home gesture starts (smooth), when it would open
 * anyway: something playing, one screen, and Listen mode not taking over the sound. Otherwise
 * onUserLeaveHint decides, as before.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pipAuto(): Boolean {
    if (isTvDevice) return false
    val p = player ?: return false
    if (!p.isPlaying || dual != null || listening || handingOff || isFinishing) return false
    val listenWanted = repo.state.value.settings.listenMode && !isTvDevice && !repo.kidsActive
    return !listenWanted
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updatePipParams() {
    if (Build.VERSION.SDK_INT < 31 || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
    // (12.6) Only when something of it changed: it asks the system, and the screen waits for the answer.
    if (isTvDevice) return
    val p = player
    val now = listOf(p?.videoSize, p?.isPlaying, queue.size > 1, pipAuto())
    if (now == pipSaid) return
    pipSaid = now
    runCatching { setPictureInPictureParams(pipParams()) }
}

@RequiresApi(Build.VERSION_CODES.O)
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pipParams(): PictureInPictureParams {
    val vs = player?.videoSize
    var ratio = if (vs != null && vs.width > 0 && vs.height > 0) {
        vs.width * vs.pixelWidthHeightRatio / vs.height
    } else {
        16f / 9f
    }
    ratio = ratio.coerceIn(0.42f, 2.38f)
    return PictureInPictureParams.Builder()
        .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        .setActions(pipActions())
        .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(pipAuto()) }
        .build()
}

/**
 * The small window's buttons (8.50; it had none, so nothing could be paused or changed there):
 * previous, play / pause, next — channels for live TV, episodes or the list's next item otherwise.
 */
@RequiresApi(Build.VERSION_CODES.O)
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pipActions(): List<android.app.RemoteAction> {
    fun action(code: Int, icon: Int, title: String): android.app.RemoteAction {
        val intent = Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_DO, code)
        val pending = android.app.PendingIntent.getBroadcast(
            this, code, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), title, title, pending)
    }
    val out = ArrayList<android.app.RemoteAction>()
    val several = queue.size > 1
    if (several) out += action(PIP_PREVIOUS, R.drawable.exo_styled_controls_previous, "Previous")
    out += if (player?.isPlaying == true) {
        action(PIP_TOGGLE, R.drawable.exo_styled_controls_pause, "Pause")
    } else {
        action(PIP_TOGGLE, R.drawable.exo_styled_controls_play, "Play")
    }
    if (several) out += action(PIP_NEXT, R.drawable.exo_styled_controls_next, "Next")
    return out
}

/** The window's play / pause button follows the player (any Android with picture-in-picture). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updatePipButtons() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !inPip) return
    runCatching { setPictureInPictureParams(pipParams()) }
}

/** Hands the stream to VLC or another player (for teletext subtitles, rare codecs, …). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openExternally() {
    val ch = queue.getOrNull(index) ?: return
    val url = currentUrl.ifBlank { ch.url }
    val intent = app.falak.player.player.ExternalPlayer.intent(
        Uri.parse(url), ch.name, ch.userAgent.ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }, ch.referrer,
    )
    try {
        handingOff = true
        // No small window on the way to the other player.
        updatePipParams()
        startActivity(intent)
    } catch (e: Exception) {
        handingOff = false
        toast("No other video player is installed. VLC for Android is free.")
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.screenOn(): Boolean =
    getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: true

/**
 * Phones with Listen mode on, leaving the player (Home, another app) or turning the screen off
 * while something plays: the sound carries on in ListenService, and this player lets go of the
 * stream. Coming back (onStart) takes it back. False when it doesn't apply.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startListening(): Boolean {
    if (listening) return true
    if (isFinishing) return false
    val ch = queue.getOrNull(index) ?: return false
    val p = player ?: return false
    if (!repo.state.value.settings.listenMode || isTvDevice || inPip || dual != null || handingOff || repo.kidsActive) return false
    if (p.playerError != null || !p.playWhenReady || currentUrl.isBlank()) return false
    val live = ch.kind == Kind.LIVE
    val now = System.currentTimeMillis()
    val onNow = if (live) repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title.orEmpty() else ""
    val language = exo?.currentTracks?.groups
        ?.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
    val (ua, referrer) = headersFor(ch)
    val item = app.falak.player.ListenService.Item(
        url = currentUrl,
        title = ch.name,
        subtitle = onNow,
        userAgent = ua,
        referrer = referrer,
        position = if (live) C.TIME_UNSET else p.currentPosition,
        live = live,
        audioLanguage = language,
        index = index,
        // (11.3) A film's place is kept as it goes on there, also when this player is gone.
        save = if (live) null else playedItem(ch).let { played ->
            val app = applicationContext
            val books = repo
            val keep: (Long, Long, Boolean) -> Unit = { pos, dur, ended -> played.save(app, books, pos, dur, ended) }
            keep
        },
    )
    if (!app.falak.player.ListenService.start(this, item)) return false
    listening = true
    FreezeWatch.note("listen mode")
    // The service connects once this player has let go (one connection at a time).
    releasePlayer()
    return true
}

/** Touches do nothing until the lock is pressed again (Back too); the picture and sound go on. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.lockScreen() {
    if (locked) return
    locked = true
    playerView.hideController()
    playerView.useController = false
    val shield = FrameLayout(this).apply {
        isClickable = true
        setOnClickListener { showUnlockPill() }
    }
    val pill = pill("Tap to unlock", R.drawable.ic_pl_lock_open) { unlockScreen() }
    shield.addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(18) })
    root.addView(shield, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    lockShield = shield
    unlockPill = pill
    showUnlockPill()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showUnlockPill() {
    val pill = unlockPill ?: return
    pill.visibility = View.VISIBLE
    handler.removeCallbacks(hideUnlockPill)
    handler.postDelayed(hideUnlockPill, 3_000)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.unlockScreen() {
    handler.removeCallbacks(hideUnlockPill)
    lockShield?.let { root.removeView(it) }
    lockShield = null
    unlockPill = null
    locked = false
    playerView.useController = true
    playerView.showController()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applySoundTiming(ms: Int) {
    soundTiming.us = ms * 1000L
    vlc?.setAudioDelay(ms)
}

/**
 * Player → Sound timing: the sound earlier or later in steps of 50 ms, heard at once, kept for this device. (11.6) In the
 * panel, as subtitle timing.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showSoundTiming(focusAt: Int = 0, back: (() -> Unit)? = null) {
    val ms = repo.state.value.settings.audioDelayMs
    fun set(to: Int, at: Int) {
        val keep = app.falak.player.player.SoundTiming.clamp(to)
        applySoundTiming(keep)
        repo.updateSettings { it.copy(audioDelayMs = keep) }
        // The list again with the new figure, the remote on the same row.
        showSoundTiming(at, back)
    }
    openDrawer(
        "Sound timing",
        listOf(
            PlayerDrawer.Row("Later", "The words come before the lips move", trailing = "+50 ms", keepOpen = true) { set(ms + 50, 0) },
            PlayerDrawer.Row("Earlier", "The words come after the lips move", trailing = "−50 ms", keepOpen = true) { set(ms - 50, 1) },
            PlayerDrawer.Row("") {},
            PlayerDrawer.Row("In step", checked = ms == 0, keepOpen = true) { set(0, 2) },
        ),
        back = back,
        focusAt = focusAt,
        note = app.falak.player.player.SoundTiming.label(ms),
    )
}

/** Player → Stream info: what is playing, in figures, kept up to date each second. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showStreamInfo() {
    // (11.0) Pictures shown since the last look, for channels that don't say their rate.
    var shownBefore = -1
    var lookedAt = 0L
    var perSecond = 0f
    val tick = object : Runnable {
        override fun run() {
            val now = android.os.SystemClock.elapsedRealtime()
            val shown = exo?.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount } ?: -1
            if (shown >= 0 && shownBefore in 0..shown && now > lookedAt) {
                val rate = (shown - shownBefore) * 1000f / (now - lookedAt)
                perSecond = if (perSecond <= 0f) rate else perSecond * 0.6f + rate * 0.4f
            }
            shownBefore = shown
            lookedAt = now
            drawer.say(streamInfoText(perSecond))
            handler.postDelayed(this, 1_000)
        }
    }
    openDrawer("Stream info", emptyList(), back = { showEngineDialog() }, note = streamInfoText(), gone = { handler.removeCallbacks(tick) })
    if (drawerOpen()) handler.post(tick)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.streamInfoText(shownFps: Float = 0f): CharSequence {
    val ch = queue.getOrNull(index)
    val p = player
    val v = exo?.videoFormat
    val a = exo?.audioFormat
    val size = p?.videoSize
    val lines = app.falak.player.player.StreamInfo.lines(
        engine = engine.short,
        width = v?.width?.takeIf { it > 0 } ?: size?.width ?: 0,
        height = v?.height?.takeIf { it > 0 } ?: size?.height ?: 0,
        fps = v?.frameRate?.takeIf { it > 0f } ?: vlc?.frameRate() ?: -1f,
        videoMime = v?.sampleMimeType,
        declaredBps = listOfNotNull(v?.peakBitrate, v?.averageBitrate, v?.bitrate).firstOrNull { it > 0 }?.toLong() ?: 0L,
        audioMime = a?.sampleMimeType,
        channels = a?.channelCount ?: 0,
        sampleRate = a?.sampleRate ?: 0,
        audioLang = a?.language,
        incomingBps = if (rateSamples.size >= 2) rateBps else 0L,
        bufferedMs = p?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0) } ?: 0L,
        dropped = droppedFrames,
        link = app.falak.player.player.StreamInfo.linkKind(currentUrl.ifEmpty { ch?.url.orEmpty() }) +
            if (shift != null) ", through the live buffer" else "",
        videoCodecs = v?.codecs,
        shownFps = shownFps,
        decoder = if (exo != null) videoDecoder else null,
    )
    val out = SpannableStringBuilder()
    for ((label, value) in lines) {
        val start = out.length
        out.append(label).append("   ")
        out.setSpan(ForegroundColorSpan(0x99FFFFFF.toInt()), start, out.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.append(value).append("\n")
    }
    return out.trimEnd()
}

/**
 * The Home button: out of the player onto the app's Home, whichever page it was opened from
 * (a film's page, the add-ons' portal, the guide). A live channel carries on in the mini
 * player, as with Back (Settings → Mini player).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.goHome(where: String = "HOME") {
    saveProgress()
    offerMini()
    startActivity(
        Intent(this, MainActivity::class.java)
            .putExtra(app.falak.player.data.Notifier.EXTRA_OPEN, where)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
    finish()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.offerMini(takeFocus: Boolean = true) {
    val ch = queue.getOrNull(index) ?: return
    val p = player ?: return
    if (!repo.state.value.settings.miniPlayer || inPip || dual != null) return
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:") || p.playerError != null || !p.playWhenReady) return
    val list = queue
    val at = index
    val ua = headersFor(ch).first
    // (12.6: let go, not taken apart: Back stood still until the decoder had closed. The player closes now.)
    letGo()
    MiniPlayerState.show(list, at, ua, repo.currentPlaylist?.id, takeFocus)
}

/** "Watch now" on a reminder: its channel, with its group to zap through. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.watchAlert(a: ProgramAlert) {
    ProgramAlerts.dismiss()
    val idx = repo.currentIndex
    val ch = idx.byId[a.channelId]
    if (ch == null || repo.currentPlaylist?.id != a.playlistId || ch.group in repo.excludedGroups) {
        Toast.makeText(this, "“${a.channelName}” isn't in this playlist", Toast.LENGTH_SHORT).show()
        return
    }
    if (dual != null) endDual(keep = 0, replay = false)
    if (browserOpen) closeBrowser()
    val list = idx.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)
    saveProgress()
    rememberPrevious()
    queue = list
    repo.playQueue = list
    index = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
    retried = false
    resumePositionMs = C.TIME_UNSET
    repo.currentPlaylist?.let { repo.addRecent(it.id, ch.id) }
    playCurrent(showInfo = true)
}
