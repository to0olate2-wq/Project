package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.data.done
import app.falak.player.player.TrackMemory
import app.falak.player.player.SleepTimer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import app.falak.player.player.NoPicture
import app.falak.player.player.VlcClosing
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.falak.player.data.Settings
import app.falak.player.player.CaptionSniffer
import app.falak.player.player.Engine
import app.falak.player.player.EngineAdvisor
import app.falak.player.player.SniffingExtractorsFactory
import app.falak.player.player.SniffingHlsExtractorFactory
import app.falak.player.data.mine
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Repository
import app.falak.player.data.progressKey
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.castSent
import app.falak.player.ui.PlayerActivity.Companion.needsVlc
import app.falak.player.ui.PlayerActivity.Companion.sessionEngine

// Starting and stopping playback: which engine (ExoPlayer or VLC), the media session, playing the current item,
// the next and previous channel, and saving how far in. Moved out of PlayerActivity.kt unchanged (9.1); the
// engines themselves (createExo, createVlc) stay there beside ZapPlayer. Fields stay in PlayerActivity.

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.initPlayer() {
    if (player != null) return
    // (11.3) A film left paused (or stopped by the sleep timer) comes back paused.
    val stay = pausedAway
    pausedAway = false
    playCurrent(showInfo = true)
    if (stay && castingTo == null && queue.getOrNull(index)?.kind != Kind.LIVE) player?.pause()
}

/** Settings' choice, the in-player choice, or (Automatic) what suits this TV and this channel. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.desiredEngine(ch: Channel): Engine {
    sessionEngine?.let { if (it != Engine.EXTERNAL) return it }
    // A title that came up black here (NoPicture): VLC from the start, decoding the picture itself.
    if (NoPicture.has(ch.id)) return Engine.VLC
    // Smooth interlaced channels (8.35): VLC deinterlaces live channels; ExoPlayer can't.
    if (repo.state.value.settings.deinterlace && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) return Engine.VLC
    val setting = repo.state.value.settings.player
    val auto = Engine.of(setting) == null
    val base = EngineAdvisor.resolve(this, setting).let { if (it == Engine.EXTERNAL) EngineAdvisor.advise(this).engine else it }
    return if (auto && (ch.id in needsVlc || ch.id == vlcTry)) Engine.VLC else base
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startEngine(e: Engine, captions: Boolean = false) {
    // (12.6: VLC takes over from ExoPlayer with a picture of its own, so nothing waits for ExoPlayer's decoder.)
    releaseEngine(later = e == Engine.VLC && exo != null)
    engine = e
    if (e == Engine.VLC) createVlc() else createExo(software = e == Engine.EXO_SOFT, captions = captions)
    setPillLabel(engineButton, "Player  ·  " + e.short)
    applyDualVolume()
}

/**
 * Releases whichever engine is running (keeps the activity's views). [later]: nothing takes its place at once, so the main
 * thread needn't wait for its decoder ([LetGo]).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.releaseEngine(later: Boolean = false) {
    // The buffer goes with the player (Listen mode, the mini player and the next start play directly or anew).
    releaseShift()
    stopAutoCaptions()
    exoCaptions = false
    exoSynced = false
    releaseSession()
    if (later) exo?.let { LetGo.stop(it) }
    playerView.player = null
    exo?.let {
        it.removeListener(listener)
        if (isTvDevice) it.clearVideoFrameMetadataListener(frameMatch.frames)
        if (later) LetGo.release(it) else it.release()
    }
    exo = null
    vlc?.let {
        it.removeListener(listener)
        it.detach()
        it.closeQuietly = later
        it.release()
    }
    vlc = null
    vlcLayout?.let { root.removeView(it) }
    vlcLayout = null
    playerView.videoSurfaceView?.visibility = View.VISIBLE
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.releasePlayer() {
    val p = player ?: return
    // (Let go already: kept then, and a stopped player can't say any more that it had reached the end.)
    if (lettingGo) {
        releaseEngine(later = true)
        return
    }
    saveProgress()
    val ch = queue.getOrNull(index)
    if (castingTo == null) {
        val film = ch != null && ch.kind != Kind.LIVE
        resumePositionMs = if (film) p.currentPosition else C.TIME_UNSET
        pausedAway = film && (!p.playWhenReady || sleptByTimer)
    } else if (ch != null && ch.kind != Kind.LIVE && ch.id == currentChannelId) {
        // (11.3) Casting: the Chromecast's place comes before this player's own, which stands still.
        resumePositionMs = castPlaceOf(ch) ?: p.currentPosition
    }
    releaseEngine(later = true)
}

/** (12.6) Closing: the stream and the decoder are let go at once without waiting for them (see onPause). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.letGo() {
    if (lettingGo) return
    val p = exo
    if (p == null) {
        releasePlayer()
        return
    }
    saveProgress()
    lettingGo = true
    releaseShift()
    // (Its last words, "stopped", aren't a channel that failed.)
    p.removeListener(listener)
    // (Its last picture stays until the lists are in front.)
    playerView.setKeepContentOnPlayerReset(true)
    // (Only "stop": its surface is taken away in onStop, a second later, and by then there is nothing to wait for.)
    p.stop()
}

/** The media session for the engine now playing (Listen mode has its own, "listen"). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startSession() {
    releaseSession()
    val zp = playerView.player ?: return
    session = runCatching {
        androidx.media3.session.MediaSession.Builder(this, zp).setId("player").build()
    }.getOrNull()
    updatePipParams()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.releaseSession() {
    session?.let { runCatching { it.release() } }
    session = null
}

/** Switch player for this session, keeping the position of films and episodes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.switchEngine(e: Engine) {
    val ch = queue.getOrNull(index) ?: return
    if (e == Engine.EXTERNAL) {
        openExternally()
        return
    }
    player?.let { p -> if (ch.kind != Kind.LIVE) resumePositionMs = p.currentPosition }
    saveProgress()
    sessionEngine = e
    retried = false
    // (12.6: VLC is let go without the screen waiting for it, and the next player starts after it.)
    if (vlc != null) releaseEngine(later = true) else startEngine(e, captions = e != Engine.VLC && autoCaptionsChosen(ch))
    playCurrent(showInfo = false)
    toast("Playing with ${e.short}")
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showEngineDialog() {
    val choices = listOf(Engine.EXO, Engine.EXO_SOFT, Engine.VLC, Engine.EXTERNAL)
    val advice = EngineAdvisor.advise(this)
    // (8.71) In the panel on the right: the players (the best one for this TV said), then stream info and the
    // sound's timing.
    val rows = choices.map { e ->
        PlayerDrawer.Row(e.label, if (e == advice.engine) (if (isTvDevice) "Best for this TV" else "Best for this phone") else null, checked = e == engine) {
            if (e != engine || e == Engine.EXTERNAL) switchEngine(e)
        }
    } + listOf(
        PlayerDrawer.Row("") {},
        PlayerDrawer.Row("Stream info", more = true, keepOpen = true) { showStreamInfo() },
        PlayerDrawer.Row("Sound timing", more = true, keepOpen = true) { showSoundTiming(back = { showEngineDialog() }) },
    )
    openDrawer("Player", rows)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.playCurrent(showInfo: Boolean, overrideUrl: String? = null) {
    val ch = queue.getOrNull(index) ?: return
    // (11.3) Not on screen (a reminder's countdown or a typed number that ran out meanwhile): it plays on coming back.
    if (!onScreen) return
    if (ch.id != directNow) directNow = null
    if (ch.id != vlcTry) vlcTry = null
    handler.removeCallbacks(askAgain)
    if (ch.id != currentChannelId) askedAgain = 0
    // (12.6) VLC stops by waiting for its stream, 2 s and more on one that stands still, and the whole screen waited with it.
    // Going to ExoPlayer, or from a stream that isn't playing: it is let go quietly and the next one starts after it.
    if (castingTo == null && vlc?.let { it.mediaItemCount > 0 && (desiredEngine(ch) != Engine.VLC || it.stuck) } == true) {
        releaseEngine(later = true)
    }
    // (12.6) A VLC just left is still letting go of the provider's connection (many give one only): a moment later.
    if (player == null && VlcClosing.busy && vlcWaited < VlcClosing.MOST_MS) {
        if (vlcWaited == 0L || loadingName.text?.toString() != ch.name) showLoading(ch)
        vlcWaited += 50
        handler.postDelayed({ if (queue.getOrNull(index)?.id == ch.id && player == null) playCurrent(showInfo, overrideUrl) }, 50)
        return
    }
    vlcWaited = 0L
    // (11.3) A jump still waiting was for the title before.
    if (pendingSeek != null && ch.id != currentChannelId) dropSeek()
    // (11.3) Its progress is kept under these, whatever the app opens meanwhile.
    playlistHere = repo.currentPlaylist
    seriesHere = repo.currentSeries
    takeOwnAspect(ch)
    // (9.3) Opened from its small picture: that picture's player, still playing, carries on here (PreviewHandoff).
    // (11.3: asked for also with a player already here, so it is let go at once and never heard beside this one.)
    val handed = PreviewHandoff.claim(ch.id)
    val takeOver = handed?.takeIf { player == null && canTakeOver(it, ch, overrideUrl) }
    // (Not usable here: stopped at once, so the provider's one connection is free for this player.)
    if (handed != null && takeOver == null) {
        PreviewHandoff.letGo(handed)
        FreezeWatch.note("small picture not taken over")
    }
    internetWait.cancel()
    // Subtitle timing is the title's own (8.72): another one starts in step unless it was moved before.
    applySubtitleTiming(app.falak.player.player.SubtitleTiming.keptFor(ch.id))
    frameShown = false
    soundSinceMs = 0L
    vlcSoundSinceMs = 0L
    // Another item: the buffer of the one before goes (a recording of it carries on).
    releaseShift()
    // Downloaded ones watched to the end and left behind: deleted now (Delete when watched).
    deleteWatchedCopies(except = ch.id)
    droppedFrames = 0
    // Casting: the next channel or episode goes to the Chromecast, not here.
    if (castingTo != null && !castBypass && castNow()) return
    castBypass = false
    showLoading(ch)
    loadSkips(ch)
    serviceStarting(ch)
    val wanted = desiredEngine(ch)
    // Auto captions chosen for this channel: the player is built hearing its sound.
    val captions = wanted != Engine.VLC && dual == null && autoCaptionsChosen(ch)
    // "In time with the speech" changed since: the sound's head start is part of the player.
    val resync = captions && repo.state.value.settings.syncedCaptions != exoSynced
    if (takeOver != null) {
        adoptExo(takeOver)
        applySubtitleTiming(app.falak.player.player.SubtitleTiming.keptFor(ch.id)) // (11.3) on its own subtitles now
        FreezeWatch.note("small picture taken over")
    } else if (player == null || wanted != engine || captions != exoCaptions || resync) {
        startEngine(wanted, captions)
    }
    // A new stream: its data rate is measured afresh.
    rateSamples.clear()
    rateBps = 0
    // A new episode: no card or button yet; a resumed episode gets the rest of its series.
    if (ch.id != currentChannelId) {
        upNextDismissed = null
        introSkippedFor = null
    }
    upNext = null
    upNextSecs = null
    skipIntroShown = false
    ensureSeriesQueue(ch)
    // For the phone remote's "now playing" line.
    repo.nowPlaying = ch.name to if (ch.kind == Kind.LIVE) {
        val now = System.currentTimeMillis()
        repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title.orEmpty()
    } else {
        ch.info.ifBlank { ch.group }
    }
    currentChannelId = ch.id
    onLive = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    // Auto frame rate for this video (or the screen's own rate back).
    if (isTvDevice) {
        frameMatch.start(
            when (settingsFrameRate()) {
                "all" -> true
                "vod" -> ch.kind != Kind.LIVE
                else -> false
            },
        )
    }
    FreezeWatch.note("play ${ch.kind.name.lowercase()} with ${wanted.name.lowercase()}")
    updateFavButton()
    // Remembered so the list can put the selection back on this item after the player closes.
    if (!ch.id.startsWith("cu:") && !ch.id.startsWith("addon:")) repo.lastPlayedId = ch.id
    // And the live channel, to start with it when the app is opened fresh next time.
    if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) repo.currentPlaylist?.let { repo.setLastLive(it.id, ch.id) }
    setPillLabel(browseButton, when (ch.kind) {
        Kind.LIVE -> "Channels"
        Kind.MOVIE -> "Films"
        Kind.SERIES -> "Episodes"
    })
    // A replay on its own (such as "From the start"): there's no list to browse.
    browseButton.visibility = if (ch.kind != Kind.LIVE || ((ch.id.startsWith("cu:") || ch.id.startsWith("addon:")) && queue.size <= 1)) View.GONE else View.VISIBLE
    // (8.71) A film or episode: from the start; a series: its episodes and the next one.
    restartButton.visibility = if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) View.VISIBLE else View.GONE
    updateEpisodeButtons()
    val settings = repo.state.value.settings
    // A downloaded film or episode plays from its saved copy (no internet needed).
    val savedCopy = if (overrideUrl == null) app.falak.player.OfflineCenter.fileFor(ch, repo.currentPlaylist?.id) else null
    val url = overrideUrl
        ?: savedCopy?.let { android.net.Uri.fromFile(it).toString() }
        ?: if (settings.preferHls && ch.url.contains("/live/") && ch.url.endsWith(".ts")) {
            ch.url.removeSuffix(".ts") + ".m3u8"
        } else {
            ch.url
        }
    currentUrl = url
    // Streaming from the provider: downloads wait (many providers allow one connection at a time).
    app.falak.player.OfflineCenter.streaming(this, savedCopy == null)
    val ua = ch.userAgent
        .ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }
        .ifBlank { Repository.DEFAULT_UA }
    // (8.71) Nothing in the guide for this channel now: its provider is asked about it (once in 30 min).
    if (ch.kind == Kind.LIVE) lifecycleScope.launch {
        val before = repo.epg.value
        runCatching { repo.shortGuide(ch, ua) }
        if (repo.epg.value !== before && queue.getOrNull(index)?.id == ch.id) updateTopBar()
    }
    // Pause & rewind live TV: the channel plays from the buffer kept on this device (one
    // connection to the provider, shared with a recording of the same channel).
    // (9.3) A channel taken over from its small picture plays on directly: the buffer starts with the next channel.
    val playUrl = if (takeOver != null) url else openShift(ch, url, ua, savedCopy != null) ?: url
    updateRecordButton()
    hintRecording(ch, url)

    // Playing again after the sleep timer stopped it; "at the end of this episode" was for another one.
    if (sleptByTimer) {
        sleptByTimer = false
        playerView.keepScreenOn = true
    }
    if (SleepTimer.mode == SleepTimer.Mode.END_OF_ITEM && !SleepTimer.stopsAfter(ch.id)) SleepTimer.cancel()
    updateSleepButton()
    // A fresh caption watcher for every item.
    if (takeOver == null) sniffer = CaptionSniffer { onCaptionsChanged() }
    autoSubtitlesDone = false
    audioMemoryDone = false
    textMemoryDone = false
    foundSubOn = false
    wasReady = false
    ranOutAt = 0L
    backupJob?.cancel()
    stalls.clear()
    failedUrl = null
    twoButton.visibility = if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && dual == null) View.VISIBLE else View.GONE
    guideButton.visibility = if (canFixGuide(ch)) View.VISIBLE else View.GONE
    updateHopButton()
    updateHandoffButton()
    // A replay of our own "From the start" keeps the way back to live; anything else forgets it.
    if (!ch.id.startsWith("cu:")) liveBeforeStartOver = null
    updateShiftViews()
    offerStartOver(ch)
    if (captions) startAutoCaptions() else stopAutoCaptions()
    // Two minutes on a live channel count towards Home's "For this hour".
    handler.removeCallbacks(noteHabit)
    if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) handler.postDelayed(noteHabit, 120_000)
    // (11.8) Ten seconds on it and it is among the channels watched last, however it was reached.
    handler.removeCallbacks(noteRecent)
    if (onLive) handler.postDelayed(noteRecent, app.falak.player.data.LastChannels.WATCHED_MS)
    if (playerView.isControllerFullyVisible) updateLastStrip()
    if (dual != null) updateDualLabels()
    hideMessage()
    // Resume movies/episodes where they were left (this session first, then saved progress).
    val saved = savedPlace(ch)
    val resume = when {
        ch.kind == Kind.LIVE -> C.TIME_UNSET
        resumePositionMs > 0 -> resumePositionMs
        saved != null -> saved
        else -> C.TIME_UNSET
    }
    resumePositionMs = C.TIME_UNSET

    val v = vlc
    if (v != null) {
        currentItem = null
        currentDataSource = null
        // (A title that came up black here: VLC decodes the picture itself, 8.52.)
        v.load(playUrl, ch.name, ua, ch.referrer, if (overrideUrl == null && resume > 0) resume else 0L, hardware = !NoPicture.has(ch.id))
        updateTrackButtons()
        applySpeed()
        if (showInfo) showBanner(ch)
        return
    }
    val p = exo ?: return
    // Each item starts from Settings' choices; ones picked by hand come back from TrackMemory.
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
        .clearOverrides()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .build()
    val httpSource = OkHttpDataSource.Factory(repo.streams).setUserAgent(ua).setTransferListener(transferMeter)
    if (ch.referrer.isNotBlank()) httpSource.setDefaultRequestProperties(mapOf("Referer" to ch.referrer))
    // DefaultDataSource adds local files (downloaded subtitles) on top of the network source.
    val dataSource = DefaultDataSource.Factory(this, httpSource)
    // Media3 only exposes captions embedded in the video when the stream declares them, and
    // IPTV restreams almost never do: offer CC1–CC3 and CEA-708 and show the ones that carry text.
    val extractors = SniffingExtractorsFactory(sniffer)
    currentDataSource = dataSource
    currentExtractors = extractors

    val itemBuilder = MediaItem.Builder()
        .setUri(playUrl)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(ch.name).build())
    when {
        playUrl.contains("m3u8", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        playUrl.contains(".mpd", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
    }
    val item = itemBuilder.build()
    currentItem = item
    if (takeOver != null) {
        // Already playing: only what the player's own listeners would have heard is caught up on.
        currentItem = p.currentMediaItem ?: item
        if (p.videoSize.width > 0) frameShown = true
        updateTrackButtons()
        applySpeed()
        if (showInfo) showBanner(ch)
        handler.post { caughtUp(p) }
        return
    }
    // (11.3) Subtitles found for this title before (online, an add-on): on it again.
    val found = foundSub?.takeIf { it.id == ch.id && it.file.exists() }
    if (found != null) {
        foundSubOn = true
        if (found.on) {
            textMemoryDone = true
            autoSubtitlesDone = true
            preferSubtitle(p, found.lang)
        }
    }
    val policy = Refusal.Policy { ch.kind != Kind.LIVE || wasReady }
    val source = if (found != null) {
        DefaultMediaSourceFactory(dataSource, extractors).createMediaSource(withSubtitle(item, found))
    } else if (playUrl.contains("m3u8", ignoreCase = true)) {
        // Expose closed captions (CEA-608) carried inside HLS video even when the playlist doesn't declare them.
        @Suppress("DEPRECATION")
        HlsMediaSource.Factory(dataSource)
            .setExtractorFactory(SniffingHlsExtractorFactory(sniffer))
            // Subtitles (WebVTT and others) read as they arrive, as DefaultMediaSourceFactory
            // does: this factory is made by hand and otherwise leaves them in a form Media3 1.5
            // no longer shows.
            .experimentalParseSubtitlesDuringExtraction(true)
            .setLoadErrorHandlingPolicy(policy)
            .createMediaSource(item)
    } else {
        DefaultMediaSourceFactory(dataSource, extractors).setLoadErrorHandlingPolicy(policy).createMediaSource(item)
    }
    if (overrideUrl == null && resume > 0) p.setMediaSource(source, resume) else p.setMediaSource(source)
    p.prepare()
    p.playWhenReady = true
    updateTrackButtons()
    applySpeed()
    if (showInfo) showBanner(ch)
}

/**
 * (9.3) Whether the small picture's player can carry on here: a live channel, played by ExoPlayer as this player
 * would build it ([ExoBuild.Recipe]), the same link, nothing else asked of it (auto captions, several screens,
 * casting, another link). Otherwise the channel is opened again, as before.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.canTakeOver(h: PreviewHandoff.Handed, ch: Channel, overrideUrl: String?): Boolean {
    if (overrideUrl != null || ch.kind != Kind.LIVE || ch.id.startsWith("cu:") || ch.id.startsWith("addon:")) return false
    if (dual != null || castingTo != null) return false
    if (h.player.playerError != null || h.player.playbackState == Player.STATE_IDLE || h.player.playbackState == Player.STATE_ENDED) return false
    if (app.falak.player.OfflineCenter.fileFor(ch, repo.currentPlaylist?.id) != null) return false
    if (desiredEngine(ch) != Engine.EXO || autoCaptionsChosen(ch)) return false
    val settings = repo.state.value.settings
    val url = if (settings.preferHls && ch.url.contains("/live/") && ch.url.endsWith(".ts")) ch.url.removeSuffix(".ts") + ".m3u8" else ch.url
    if (url != h.url) return false
    return h.recipe == ExoBuild.recipe(settings, false, app.falak.player.player.DolbyVision.screenShowsIt(this))
}

/** (9.3) A player taken over as it plays: its listeners hear now what it already went through. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.caughtUp(p: ExoPlayer) {
    if (exo !== p) return
    listener.onTracksChanged(p.currentTracks)
    listener.onVideoSizeChanged(p.videoSize)
    listener.onPlaybackStateChanged(p.playbackState)
    listener.onEvents(
        p,
        Player.Events(
            androidx.media3.common.FlagSet.Builder()
                .addAll(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_TIMELINE_CHANGED)
                .build(),
        ),
    )
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.zap(delta: Int) {
    if (queue.size < 2) return
    if (delta == 1) learnOutro()
    saveProgress()
    rememberPrevious()
    index = (index + delta).mod(queue.size)
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = true)
}

/** Deletes the saved copies watched to the end, except the one still playing. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.deleteWatchedCopies(except: String? = null) {
    val gone = watchedCopies.keys.filter { it != except }
    if (gone.isEmpty()) return
    val copies = gone.mapNotNull { watchedCopies.remove(it) }
    val names = copies.map { it.name }
    app.falak.player.OfflineCenter.deleteMany(copies)
    val text = if (names.size == 1) "Watched: “${names[0]}” deleted from Downloads" else "Watched: ${names.size} deleted from Downloads"
    android.widget.Toast.makeText(applicationContext, text, android.widget.Toast.LENGTH_SHORT).show()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.saveProgress() {
    val ch = queue.getOrNull(index) ?: return
    // (11.3) Casting: how far the Chromecast got (the player here stands still, or still holds the title before).
    if (castingTo != null && (castPlays(ch) || castSent?.id == ch.id)) {
        saveCastProgress()
        return
    }
    val p = player ?: return
    if (castingTo != null && currentChannelId != ch.id) return
    keepPlace(ch, p.currentPosition, p.duration, p.playbackState == Player.STATE_ENDED)
}

/** Keeps [pos] of [dur] as the progress of [ch], the item playing. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.keepPlace(ch: Channel, pos: Long, dur: Long, ended: Boolean) {
    val finished = playedItem(ch).save(this, repo, pos, dur, ended) ?: return
    // Its saved copy goes once the player leaves it (Downloads → Delete when watched).
    val copy = app.falak.player.OfflineCenter.item(ch, (playlistHere ?: repo.currentPlaylist)?.id)?.takeIf { it.state == app.falak.player.data.OfflineState.DONE }
    if (finished && repo.state.value.settings.downloadDeleteWatched && copy != null) {
        watchedCopies[ch.id] = copy
    } else {
        watchedCopies.remove(ch.id)
    }
}

/** [ch], the item playing, with what its progress is saved under. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.playedItem(ch: Channel) =
    PlayedItem(ch, playlistHere ?: repo.currentPlaylist, seriesHere, nextEpisode(), if (queue.size > 1) queue.size else 0)

/** Where a film or episode was left (saved progress), or null. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.savedPlace(ch: Channel): Long? = if (ch.id.startsWith("addon:")) {
    val video = ch.id.removePrefix("addon:")
    repo.state.value.settings.addonWatch.firstOrNull { it.videoId == video }?.pos?.takeIf { it > 0 }
} else {
    repo.currentPlaylist?.let { pl -> repo.state.value.progress[progressKey(repo.state.value.mine(pl.id), ch.id)]?.takeUnless { it.done }?.pos }
}
