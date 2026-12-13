package app.falak.player.ui

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.player.TrackMatch
import app.falak.player.player.LiveCaptions
import app.falak.player.player.SpeechModel
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.falak.player.player.CaptionLayout
import app.falak.player.player.CaptionText
import app.falak.player.player.Word
import app.falak.player.data.Settings
import app.falak.player.R
import app.falak.player.player.Captions
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo

// Auto captions from the sound (speech model on the device) and their style window, moved out of
// PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

/** Auto captions can be offered for what's playing: a live channel, in ExoPlayer, one picture. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.autoCaptionsOffered(): Boolean {
    val ch = queue.getOrNull(index) ?: return false
    return ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && exo != null && dual == null
}

/** Auto captions were chosen for [ch] (and the speech model is here). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.autoCaptionsChosen(ch: Channel): Boolean {
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) return false
    val key = trackKey() ?: return false
    return trackMemory.get(key)?.text == "auto" && SpeechModel.isReady(this)
}

/** The speech engine, made when first needed. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.captionsEngine(): LiveCaptions =
    liveCaptions ?: LiveCaptions(SpeechModel.dir(this), { showAutoCaption(it) }, { onAutoCaptionsProblem(it) })
        .also { liveCaptions = it }

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startAutoCaptions() {
    if (dual != null || inPip || !exoCaptions) return
    // Captions of the channel's own already found: those, never auto captions.
    if (countTracks(C.TRACK_TYPE_TEXT) > 0) {
        providerCaptionsTakeOver()
        return
    }
    captionsEngine().start()
    autoCapsOn = true
    autoCapsLateMs = null
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stopAutoCaptions() {
    autoCapsOn = false
    liveCaptions?.stop()
    handler.removeCallbacks(clearAutoCaps)
    autoCapsWords = null
    renderAutoCaption()
}

/** Back from the little window: captions again, if this channel has them on. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.resumeAutoCaptions() {
    val ch = queue.getOrNull(index) ?: return
    if (!autoCapsOn && exoCaptions && autoCaptionsChosen(ch)) startAutoCaptions()
}

/** Subtitles → Auto captions: on for this channel (after the one-time download). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.chooseAutoCaptions() {
    val key = trackKey() ?: return
    if (!SpeechModel.isReady(this)) {
        askForSpeechModel(key)
        return
    }
    trackMemory.setText(key, "auto")
    // English only: say so when the stream says its sound is in another language.
    val lang = exo?.currentTracks?.groups
        ?.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
        ?.lowercase()
    if (lang != null && lang != "und" && !lang.startsWith("en")) {
        toast("Auto captions understand English only")
    }
    retried = false
    playCurrent(showInfo = false)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.askForSpeechModel(key: String) {
    android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Auto captions (English)")
        .setMessage(
            "Captions for what's said on English channels, made on this device as the channel plays " +
                "(about a second behind the speech). Nothing you watch or hear is sent anywhere.\n\n" +
                "The first time, the speech model needs a one-time download (${SpeechModel.SIZE_LABEL}). " +
                "Channels with captions of their own keep those.",
        )
        .setPositiveButton("Download") { _, _ ->
            autoCapsPending = key
            SpeechModel.download(this, repo.http)
            toast("Downloading the speech model. Keep watching: captions start when it's ready")
        }
        .setNegativeButton("Not now", null)
        .show()
}

/** The speech model arrived (or couldn't): start the captions that were waiting for it. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onSpeechModel(state: SpeechModel.State) {
    val key = autoCapsPending ?: return
    when (state) {
        is SpeechModel.State.Ready -> {
            autoCapsPending = null
            trackMemory.setText(key, "auto")
            if (key == trackKey() && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !isFinishing) {
                retried = false
                playCurrent(showInfo = false)
                toast("Auto captions are on for this channel")
            }
        }
        is SpeechModel.State.Failed -> {
            autoCapsPending = null
            toast("Couldn't download the speech model: ${state.message}")
        }
        else -> Unit
    }
}

/** The channel has captions of its own: those are shown, and auto captions stop. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.providerCaptionsTakeOver() {
    stopAutoCaptions()
    val p = exo
    val group = p?.currentTracks?.groups?.firstOrNull { g ->
        g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { g.isTrackSupported(it) && isReal(g.getTrackFormat(it)) }
    }
    if (p != null && group != null) {
        val i = (0 until group.length).first { group.isTrackSupported(it) && isReal(group.getTrackFormat(it)) }
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
            .build()
        val f = group.getTrackFormat(i)
        rememberTrack(C.TRACK_TYPE_TEXT, TrackMatch.valueFor(f.language, trackLabel(f)))
        watchCaptions()
        toast("This channel has its own captions, so those are shown instead of auto captions")
    } else {
        // Teletext only (VLC draws it): no auto captions here from now on either.
        rememberTrack(C.TRACK_TYPE_TEXT, "off")
        toast("This channel has its own subtitles: pick them with the Subtitles button")
    }
}

/**
 * Words from the speech engine (null: clear), each with when it's heard. They fade 6 seconds
 * after the last one shows.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showAutoCaption(words: List<Word>?) {
    if (!autoCapsViewReady) return
    handler.removeCallbacks(clearAutoCaps)
    val before = autoCapsWords
    autoCapsWords = words?.takeIf { autoCapsOn && it.isNotEmpty() }
    val nowUs = liveCaptions?.heardNowUs(exo?.isPlaying == true)
    // How late the newest word came out of the engine, against when it's heard (smoothed;
    // early counts as on time). The caption style panel shows it.
    val newest = autoCapsWords?.lastOrNull { it.atUs != Word.NOW }?.atUs
    if (nowUs != null && newest != null && newest != before?.lastOrNull { it.atUs != Word.NOW }?.atUs) {
        val lateMs = ((nowUs - newest) / 1000.0).coerceAtLeast(0.0)
        autoCapsLateMs = autoCapsLateMs?.let { it * 0.8 + lateMs * 0.2 } ?: lateMs
    }
    renderAutoCaption()
    val shown = autoCapsWords ?: return
    // In time with the speech, the last word may still be on its way to being heard.
    val lastUs = shown.last().atUs
    val waitMs = if (exoSynced && nowUs != null && lastUs != Word.NOW) ((lastUs - nowUs) / 1000).coerceIn(0L, 3_000L) else 0L
    handler.postDelayed(clearAutoCaps, 6_000 + waitMs)
}

/**
 * Auto captions on screen as chosen: in time with the speech, the words heard by now (the next
 * one shows when it's heard); as many lines as fit the picture's width (never more than the
 * lines chosen), in their place. While the caption style panel is open and nothing is being
 * said, its sample shows instead.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.renderAutoCaption() {
    if (!autoCapsViewReady) return
    handler.removeCallbacks(nextAutoCaption)
    if (styleOpen) {
        styleAuto = autoCaptionsInPanel()
        styleNote = captionNote()
    }
    val s = repo.state.value.settings
    val words = autoCapsWords?.takeIf { autoCapsOn }
    val nowUs = if (words != null && exoSynced) liveCaptions?.heardNowUs(exo?.isPlaying == true) else null
    val (heard, nextUs) = if (words != null) CaptionText.showing(words, nowUs) else (null to null)
    if (nextUs != null && nowUs != null) handler.postDelayed(nextAutoCaption, ((nextUs - nowUs) / 1000).coerceIn(15L, 500L))
    val live = heard?.takeIf { it.isNotEmpty() }?.let { CaptionText.join(it) }
    val sample = if (live == null && styleOpen) captionSample() else null
    val text = live ?: sample?.first
    val auto = live != null || sample?.second == true
    val width = capsLineWidth * 0.97f
    val shown = text?.let {
        CaptionText.rollUp(it, if (auto) CaptionLayout.lines(s.autoCapsLines) else 1) { line ->
            line.length <= CaptionLayout.MAX_LINE_CHARS && (width <= 0f || capsPaint.measureText(line) <= width)
        }
    }
    if (shown == null) {
        autoCapsView.setCues(emptyList())
        return
    }
    val cue = androidx.media3.common.text.Cue.Builder().setText(shown)
    if (auto) {
        CaptionLayout.line(CaptionLayout.position(s.autoCapsPosition))?.let { (line, anchor) ->
            cue.setLine(line, androidx.media3.common.text.Cue.LINE_TYPE_FRACTION).setLineAnchor(anchor)
        }
    }
    autoCapsView.setCues(listOf(cue.build()))
}

/** The caption style panel shows auto captions' place and lines: they're on, or could be for this channel. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.autoCaptionsInPanel(): Boolean =
    autoCapsOn || (autoCaptionsOffered() && countTracks(C.TRACK_TYPE_TEXT) == 0)

/** The line under the caption style panel's title: VLC's look waits; how auto captions keep time. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.captionNote(): String? {
    if (vlc != null) return "This stream plays in VLC: its subtitles take the new look from the next video."
    if (!autoCapsOn) return null
    val late = autoCapsLateMs ?: return null
    if (late < 150) return "Auto captions: in time with the speech"
    val behind = String.format(java.util.Locale.US, "%.1f", late / 1000)
    return "Auto captions: about $behind s behind the speech" +
        if (exoSynced) "" else " (Settings → Sound & subtitles → Subtitle style → In time with the speech)"
}

/** The panel's sample while nothing is said: its words, and whether it's auto captions'; null: none. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.captionSample(): Pair<String, Boolean>? = when {
    autoCaptionsInPanel() -> CaptionLayout.SAMPLE to true
    // VLC draws the stream's captions itself, and the stream's own words are the best sample.
    vlc != null || streamCuesShowing -> null
    else -> CaptionLayout.STREAM_SAMPLE to false
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showCaptionStyle() {
    if (inPip || styleOpen || menuOpen || browserOpen) return
    handler.removeCallbacks(hideBrowserView)
    playerView.hideController()
    playerView.useController = false
    bannerView.visibility = View.GONE
    styleAuto = autoCaptionsInPanel()
    styleNote = captionNote()
    browserView.visibility = View.VISIBLE
    styleOpen = true
    browserView.requestFocus()
    renderAutoCaption()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.closeCaptionStyle() {
    if (!styleOpen) return
    styleOpen = false
    handler.postDelayed(hideBrowserView, 300)
    playerView.useController = !inPip
    playerView.requestFocus()
    renderAutoCaption()
}

/** A change in the panel: saved, and on screen at once. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.changeCaptionStyle(change: (Settings) -> Settings) {
    repo.updateSettings(change)
    applySubtitleStyle()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onAutoCaptionsProblem(problem: LiveCaptions.Problem) {
    stopAutoCaptions()
    toast(
        when (problem) {
            LiveCaptions.Problem.UNAVAILABLE -> "Auto captions can't run on this device"
            LiveCaptions.Problem.TOO_SLOW -> "This device can't keep up with auto captions on this channel, so they're off for now"
        },
    )
}
