package app.falak.player.ui

import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.player.TrackMatch
import app.falak.player.player.TrackMemory
import app.falak.player.data.Channel
import app.falak.player.player.SpeechModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.falak.player.player.SubtitleStyle
import app.falak.player.player.CaptionLayout
import app.falak.player.data.Settings
import app.falak.player.data.subtitleMode
import app.falak.player.player.Captions
import app.falak.player.player.Engine
import app.falak.player.player.VlcPlayer
import app.falak.player.data.Kind
import app.falak.player.data.OpenSubtitles
import app.falak.player.data.SubtitleResult
import app.falak.player.data.Repository
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.TrackOption

// Audio and subtitle tracks, subtitles found online or from add-ons, subtitle timing and style, and the
// tracks remembered per channel, moved out of PlayerActivity.kt unchanged (9.1). Fields stay in PlayerActivity.

/** A caption track we added that turned out to carry text, or any track the stream declared. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.isReal(f: androidx.media3.common.Format): Boolean =
    !Captions.isProbe(f) || (sniffer.found and Captions.bitOf(f)) != 0

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.trackOptions(type: Int): List<TrackOption> {
    vlc?.let { return vlcTrackOptions(it, type) }
    val p = exo ?: return emptyList()
    val out = ArrayList<TrackOption>()
    if (type == C.TRACK_TYPE_TEXT) {
        val anyOn = p.currentTracks.groups.any { it.type == type && it.isSelected }
        out += TrackOption("Off", !anyOn && !autoCapsOn, "off") {
            stopAutoCaptions()
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(type)
                .setTrackTypeDisabled(type, true)
                .build()
        }
    }
    val seen = HashMap<String, Int>()
    for (g in p.currentTracks.groups) {
        if (g.type != type) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) {
                // Subtitles this player can't show: offered with VLC rather than left out.
                val f = g.getTrackFormat(i)
                if (type == C.TRACK_TYPE_TEXT && !Captions.isProbe(f)) {
                    out += TrackOption("${trackLabel(f)}  (plays with VLC)", false) {
                        wantVlcSubtitles = true
                        switchEngine(Engine.VLC)
                    }
                }
                continue
            }
            if (type == C.TRACK_TYPE_TEXT && !isReal(g.getTrackFormat(i))) continue
            val base = trackLabel(g.getTrackFormat(i))
            val n = (seen[base] ?: 0) + 1
            seen[base] = n
            val label = if (n > 1) "$base ($n)" else base
            val f = g.getTrackFormat(i)
            out += TrackOption(label, g.isTrackSelected(i), TrackMatch.valueFor(f.language, base), if (type == C.TRACK_TYPE_AUDIO) audioDetail(f) else null) {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                    .build()
                if (type == C.TRACK_TYPE_TEXT) watchCaptions()
            }
        }
    }
    // Teletext subtitles: Media3 can't draw them, VLC can.
    if (type == C.TRACK_TYPE_TEXT) {
        for (lang in sniffer.teletext) {
            out += TrackOption("Teletext subtitles · ${languageName(lang) ?: lang.uppercase()}  (plays with VLC)", false) {
                wantVlcSubtitles = true
                switchEngine(Engine.VLC)
            }
        }
        // Auto captions: only for live channels without captions of their own.
        if (autoCaptionsOffered() && countTracks(C.TRACK_TYPE_TEXT) == 0) {
            val ready = SpeechModel.isReady(this)
            out += TrackOption(
                "Auto captions (English · beta)" + if (ready) "" else "  · ${SpeechModel.SIZE_LABEL} download",
                autoCapsOn,
                if (ready) "auto" else null,
            ) { chooseAutoCaptions() }
        }
    }
    return out
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.vlcTrackOptions(v: VlcPlayer, type: Int): List<TrackOption> {
    val out = ArrayList<TrackOption>()
    if (type == C.TRACK_TYPE_TEXT) {
        out += TrackOption("Off", v.selectedSubtitle < 0, "off") { v.selectSubtitle(-1) }
        for (t in v.subtitleTracks()) {
            out += TrackOption(t.name.ifBlank { "Subtitles ${t.id}" }, t.id == v.selectedSubtitle, "name:${t.name}") { v.selectSubtitle(t.id) }
        }
    } else if (type == C.TRACK_TYPE_AUDIO) {
        for (t in v.audioTracks()) out += TrackOption(t.name.ifBlank { "Audio ${t.id}" }, t.id == v.selectedAudio, "name:${t.name}") { v.selectAudio(t.id) }
    }
    return out
}

/** VLC lists subtitles a moment after starting: turn them on when asked to (teletext) or by Settings. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickVlcSubtitle() {
    val v = vlc ?: return
    val mode = repo.state.value.settings.subtitleMode
    if (!wantVlcSubtitles && (mode == "off" || autoSubtitlesDone || pickRules(mode))) return
    val tracks = v.subtitleTracks()
    if (tracks.isEmpty()) return
    if (!wantVlcSubtitles && mode == "needed") {
        if (v.selectedSubtitle >= 0) return
        val sound = v.audioTracks().firstOrNull { it.id == v.selectedAudio }?.let { null to it.name }
        val at = TrackMatch.needed(tracks.map { null to it.name }, sound, ExoBuild.subtitleLanguage(repo.state.value.settings))
        if (at < 0) return
        v.selectSubtitle(tracks[at].id)
        autoSubtitlesDone = true
        return
    }
    if (v.selectedSubtitle >= 0) {
        wantVlcSubtitles = false
        autoSubtitlesDone = true
        return
    }
    // (11.3) VLC names its tracks in English ("Arabic - [ara]"), whatever this device's own language.
    val lang = ExoBuild.subtitleLanguage(repo.state.value.settings)
    val pick = tracks.getOrNull(TrackMatch.pick("lang:$lang", tracks.map { null to it.name }))
        ?: tracks.firstOrNull { it.name.contains("teletext", ignoreCase = true) && wantVlcSubtitles }
        ?: tracks.first()
    v.selectSubtitle(pick.id)
    wantVlcSubtitles = false
    autoSubtitlesDone = true
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.languageName(code: String): String? =
    code.takeIf { it.isNotBlank() && it != "und" }?.let { app.falak.player.data.languageNameOf(it).replaceFirstChar(Char::uppercase) }

/** Names that say what a track really is (CC vs DVB subtitles), with the language. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.trackLabel(f: androidx.media3.common.Format): String {
    val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }
        ?.let { app.falak.player.data.languageNameOf(it).replaceFirstChar(Char::uppercase) }
    return when (f.sampleMimeType) {
        MimeTypes.APPLICATION_CEA608 -> buildString {
            append("Closed captions")
            if (f.accessibilityChannel != androidx.media3.common.Format.NO_VALUE) append(" (CC").append(f.accessibilityChannel).append(")")
            if (lang != null) append(" · ").append(lang)
        }
        MimeTypes.APPLICATION_CEA708 -> "Closed captions (digital)" + (lang?.let { " · $it" } ?: "")
        MimeTypes.APPLICATION_DVBSUBS -> "Subtitles" + (lang?.let { " · $it" } ?: "") + " (DVB)"
        else -> trackNames.getTrackName(f)
    }
}

/** Many streams advertise captions but send none; tell the user instead of showing nothing. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.watchCaptions() {
    captionsSeen = false
    captionWatchFrom = exo?.currentPosition ?: 0L
    handler.removeCallbacks(captionWatch)
    handler.postDelayed(captionWatch, 25_000)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.countTracks(type: Int): Int {
    vlc?.let { v ->
        return if (type == C.TRACK_TYPE_AUDIO) v.audioTracks().size else v.subtitleTracks().size
    }
    val groups = exo?.currentTracks?.groups ?: return 0
    val real = groups.filter { it.type == type }.sumOf { g ->
        (0 until g.length).count { i ->
            g.isTrackSupported(i) && (type != C.TRACK_TYPE_TEXT || isReal(g.getTrackFormat(i)))
        }
    }
    return real + if (type == C.TRACK_TYPE_TEXT) sniffer.teletext.size else 0
}

/** The caption watcher found text (or teletext): refresh the CC button, maybe turn captions on. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onCaptionsChanged() {
    if (exo == null) return
    updateTrackButtons()
    applyRememberedTracks()
    maybeAutoSubtitles()
    if (bannerView.visibility == View.VISIBLE) bannerFor?.let { renderBanner(it) }
}

/** The remote's Audio or Subtitles key (and the button when only one of them has a choice). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showTrackDialog(type: Int) = showTracksDrawer(type)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applySubtitleTiming(ms: Int) {
    subtitleTiming.us = ms * 1000L
    vlc?.setSubtitleDelay(ms)
}

/**
 * Subtitles → Subtitle timing: the lines earlier or later in steps of 0.5 s or 0.1 s, seen at the next line,
 * kept for this title while the app is open (another file's subtitles are in step again).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showSubtitleTiming(focusAt: Int = 0) {
    val ch = queue.getOrNull(index) ?: return
    val ms = app.falak.player.player.SubtitleTiming.keptFor(ch.id)
    val steps = listOf(
        Triple("Later", 500, "The words come before the speech"),
        Triple("Earlier", -500, "The words come after the speech"),
        Triple("A little later", 100, null),
        Triple("A little earlier", -100, null),
    )
    val rows = ArrayList<PlayerDrawer.Row>()
    for ((i, t) in steps.withIndex()) {
        val (name, by, sub) = t
        rows += PlayerDrawer.Row(
            label = name,
            sub = sub,
            trailing = app.falak.player.player.SubtitleTiming.label(by),
            keepOpen = true,
        ) { setSubtitleTiming(ch.id, ms + by, i) }
    }
    rows += PlayerDrawer.Row("") {}
    rows += PlayerDrawer.Row("In step", checked = ms == 0, keepOpen = true) { setSubtitleTiming(ch.id, 0, 5) }
    openDrawer(
        "Subtitle timing · " + app.falak.player.player.SubtitleTiming.label(ms),
        rows,
        back = { showTracksDrawer(C.TRACK_TYPE_TEXT) },
        focusAt = focusAt,
    )
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setSubtitleTiming(id: String, ms: Int, at: Int) {
    val keep = app.falak.player.player.SubtitleTiming.clamp(ms)
    app.falak.player.player.SubtitleTiming.keep(id, keep)
    applySubtitleTiming(keep)
    // The list again with the new figure, the remote on the same row (the line isn't a row: "In step" is 4).
    showSubtitleTiming(if (at >= 5) 4 else at)
}

/** A choice's name without the mark in front and the dots after ("Aa  Caption style…" → "Caption style"). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.plainChoice(label: String): String =
    label.replace(Regex("^(▶|Aa)\\s+"), "").removeSuffix("…")

/**
 * (8.71) Subtitles or audio in the panel on the right: the tracks (the one in use ticked; subtitles found
 * online say so, audio tracks say how they sound), then what opens more (subtitles from the add-ons, found
 * online, VLC, the captions' style; the sound's timing).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showTracksDrawer(type: Int, focusAt: Int = -1) {
    val options = trackChoices(type)
    if (options == null) {
        val what = if (type == C.TRACK_TYPE_AUDIO) "Only one audio track" else "No subtitles"
        Toast.makeText(this, "$what in this stream", Toast.LENGTH_SHORT).show()
        return
    }
    val rows = ArrayList<PlayerDrawer.Row>()
    var lined = false
    for (o in options) {
        val action = o.memo == null && !o.selected && (o.label.endsWith("…") || o.label.startsWith("▶") || o.label.contains("(plays with VLC)"))
        if (action && !lined) {
            rows += PlayerDrawer.Row("") {}
            lined = true
        }
        rows += PlayerDrawer.Row(
            label = plainChoice(o.label).removePrefix("Online (").let { if (it != plainChoice(o.label)) it.removeSuffix(")") else it },
            sub = when {
                o.sub != null -> o.sub
                o.label.startsWith("Online (") -> "Found online"
                else -> null
            },
            checked = o.selected,
            more = action,
            muted = o.memo == "off" && !o.selected,
        ) {
            o.select()
            o.memo?.takeIf { it != "off" || type == C.TRACK_TYPE_TEXT }?.let { rememberTrack(type, it) }
        }
    }
    // (11.7, the owner: "always choose the subtitles and language I picked") One pick for every channel, or every film and series.
    queue.getOrNull(index)?.let { ch ->
        val on = sameTracks()
        rows += PlayerDrawer.Row("") {}
        val at = rows.count { it.label.isNotEmpty() }
        rows += PlayerDrawer.Row(
            label = if (isLiveTracks(ch)) "Same for all channels" else "Same for all films and series",
            sub = if (on) "What you pick here is used on all of them" else "Each one remembers what you pick",
            trailing = if (on) "On" else "Off",
            keepOpen = true,
        ) {
            setSameTracks(!on, type)
            showTracksDrawer(type, focusAt = at)
        }
    }
    if (type == C.TRACK_TYPE_AUDIO) {
        rows += PlayerDrawer.Row("") {}
        val ms = repo.state.value.settings.audioDelayMs
        rows += PlayerDrawer.Row("Sound timing", trailing = (if (ms > 0) "+" else "") + String.format(java.util.Locale.US, "%.2f s", ms / 1000.0), keepOpen = true) { showSoundTiming(back = { showTracksDrawer(C.TRACK_TYPE_AUDIO) }) }
    }
    if (type == C.TRACK_TYPE_TEXT && options.any { it.selected && it.memo != "off" }) {
        // (8.72) Subtitles out of step with the speech: moved here, for this title.
        rows += PlayerDrawer.Row("") {}
        val ms = queue.getOrNull(index)?.let { app.falak.player.player.SubtitleTiming.keptFor(it.id) } ?: 0
        rows += PlayerDrawer.Row("Subtitle timing", trailing = app.falak.player.player.SubtitleTiming.label(ms), keepOpen = true) { showSubtitleTiming() }
    }
    openDrawer(if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Subtitles", rows, focusAt = focusAt)
}

/** (8.71) How an audio track sounds: "Dolby Digital Plus · 5.1", "AAC · Stereo". */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.audioDetail(f: androidx.media3.common.Format): String? {
    val codec = when (f.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos"
        MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MP3"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        else -> null
    }
    val channels = when (val n = f.channelCount) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        androidx.media3.common.Format.NO_VALUE -> null
        else -> "$n channels"
    }
    return listOfNotNull(codec, channels).joinToString(" · ").ifEmpty { null }
}

/** What the Audio or Subtitles list offers, or null when there's nothing to choose. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.trackChoices(type: Int): List<TrackOption>? {
    val options = ArrayList(trackOptions(type))
    val real = if (type == C.TRACK_TYPE_TEXT) options.size - 1 else options.size
    // Movies and episodes can also fetch subtitles online.
    val vod = queue.getOrNull(index)?.kind?.let { it != Kind.LIVE } == true
    if (type == C.TRACK_TYPE_TEXT && vod) {
        // An add-on's film or episode: the subtitles the add-ons have for it (8.24).
        val fromAddons = addonSubtitles()
        if (fromAddons.isNotEmpty()) {
            options += TrackOption("Subtitles from your add-ons (${fromAddons.size})…", false) { pickAddonSubtitle(fromAddons) }
        }
        options += TrackOption("Find subtitles online…", false) { searchOnlineSubtitles() }
        // Some films carry subtitles only VLC can read: VLC takes over from here and turns them on.
        if (exo != null) {
            options += TrackOption("▶  Open with VLC (finds more subtitles)", false) {
                wantVlcSubtitles = true
                switchEngine(Engine.VLC)
            }
        }
    }
    // The captions' look (and auto captions' place and lines), changed as you watch.
    if (type == C.TRACK_TYPE_TEXT) {
        options += TrackOption("Aa  Caption style…", false) { showCaptionStyle() }
    }
    if ((real <= 0 && !(type == C.TRACK_TYPE_TEXT && vod)) || (type == C.TRACK_TYPE_AUDIO && real == 1)) return null
    return options
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateTrackButtons() {
    val audio = countTracks(C.TRACK_TYPE_AUDIO)
    val text = countTracks(C.TRACK_TYPE_TEXT)
    val vod = queue.getOrNull(index)?.kind?.let { it != Kind.LIVE } == true
    val audioChoice = audio > 1
    val textChoice = text > 0 || vod || autoCaptionsOffered()
    // (8.71) Two buttons now, each opening its own list in the panel on the right.
    subsButton.visibility = if (textChoice) View.VISIBLE else View.GONE
    audioButton.visibility = if (audioChoice) View.VISIBLE else View.GONE
    // The channel turned out to have captions of its own: never auto captions on top of them.
    if (autoCapsOn && text > 0) providerCaptionsTakeOver()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.searchOnlineSubtitles() {
    val s = repo.state.value.settings
    val ch = queue.getOrNull(index) ?: return
    if (s.osApiKey.isBlank()) {
        // (8.99) Straight to the setting (Settings → Watching → Sound & subtitles → Online subtitles, lit); Back comes back here.
        toast("Add your free OpenSubtitles API key, then press Back to come back to this")
        leaveTo(SettingsTarget(SettingsPage.SOUND, "online", "Online subtitles").encode())
        return
    }
    val show = repo.currentSeries
    val (title, year) = OpenSubtitles.cleanTitle(if (show != null && ch.kind == Kind.SERIES) show.name else ch.name)
    val se = Regex("S(\\d+) · E(\\d+)").find(ch.info)
    val season = se?.groupValues?.get(1)?.toIntOrNull()
    val episode = se?.groupValues?.get(2)?.toIntOrNull()
    val langs = listOf(ExoBuild.subtitleLanguage(s), "en").distinct()
    val client = OpenSubtitles(repo.http, s.osApiKey, s.osUser, s.osPass)
    toast("Searching subtitles for “$title”…")
    lifecycleScope.launch {
        val results = try {
            withContext(Dispatchers.IO) { client.search(title, year, season, episode, langs) }
        } catch (e: Exception) {
            toast(e.message ?: "Subtitle search failed")
            return@launch
        }
        if (results.isEmpty()) {
            toast("No subtitles found for “$title”")
            return@launch
        }
        if (queue.getOrNull(index)?.id != ch.id || isFinishing) return@launch // (11.3) another title plays by now
        val shown = results.take(40)
        openDrawer(
            "Subtitles found online",
            shown.map { r ->
                PlayerDrawer.Row(r.release, "${app.falak.player.data.Addons.langName(r.language)}  ·  ${app.falak.player.ui.countLabel(r.downloads)} downloads") {
                    downloadSubtitle(client, r, ch.id)
                }
            },
            back = { showTracksDrawer(C.TRACK_TYPE_TEXT) },
        )
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.downloadSubtitle(client: OpenSubtitles, result: SubtitleResult, forId: String) {
    lifecycleScope.launch {
        val file = try {
            withContext(Dispatchers.IO) { client.download(result, java.io.File(cacheDir, "subs")) }
        } catch (e: Exception) {
            toast(e.message ?: "Subtitle download failed")
            return@launch
        }
        attachSubtitle(forId, file, result.language)
    }
}

/** The subtitles the add-ons offer for what is playing, your language first. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.addonSubtitles(): List<app.falak.player.data.AddonSub> {
    val ch = queue.getOrNull(index) ?: return emptyList()
    if (!ch.id.startsWith("addon:")) return emptyList()
    val known = repo.addonSubs?.takeIf { it.first == ch.id.removePrefix("addon:") }?.second ?: return emptyList()
    return app.falak.player.data.Addons.sortSubs(known, ExoBuild.subtitleLanguage(repo.state.value.settings))
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickAddonSubtitle(subs: List<app.falak.player.data.AddonSub>) {
    val shown = subs.take(60)
    openDrawer(
        "Subtitles from your add-ons",
        shown.map { s -> PlayerDrawer.Row(app.falak.player.data.Addons.langName(s.lang), s.addonName) { downloadAddonSubtitle(s) } },
        back = { showTracksDrawer(C.TRACK_TYPE_TEXT) },
    )
}

/** The subtitles chosen on the title's page in Stremio (10.8): put on once, as the film or episode starts. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.takeChosenAddonSubtitle() {
    val (video, sub) = repo.addonSubPick ?: return
    if (queue.getOrNull(index)?.id != "addon:$video") return
    repo.addonSubPick = null
    downloadAddonSubtitle(sub)
}

/** Fetches the file, makes it UTF-8 (old Arabic, Russian… files aren't), and shows it. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.downloadAddonSubtitle(sub: app.falak.player.data.AddonSub) {
    val forId = queue.getOrNull(index)?.id ?: return
    toast("Getting the subtitles…")
    lifecycleScope.launch {
        val lang = app.falak.player.data.Addons.langCode(sub.lang).ifEmpty { "und" }
        val got = try {
            withContext(Dispatchers.IO) {
                val request = okhttp3.Request.Builder().url(sub.url).header("User-Agent", app.falak.player.data.Repository.DEFAULT_UA).build()
                val bytes = repo.http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("The add-on answered ${r.code}")
                    val body = r.body ?: throw java.io.IOException("Empty answer")
                    if (body.contentLength() > 4_000_000) throw java.io.IOException("Too big to be subtitles")
                    body.bytes()
                }
                val text = app.falak.player.data.Addons.subtitleText(bytes, sub.lang)
                val vtt = text.trimStart().startsWith("WEBVTT")
                val dir = java.io.File(cacheDir, "subs").apply { mkdirs() }
                val file = java.io.File(dir, "addon-${sub.url.hashCode().toUInt()}.${if (vtt) "vtt" else "srt"}")
                file.writeText(text, Charsets.UTF_8)
                file to vtt
            }
        } catch (e: Exception) {
            toast(e.message ?: "Couldn't get the subtitles")
            return@launch
        }
        attachSubtitle(forId, got.first, lang, if (got.second) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP, "Add-on (${lang.uppercase()})")
    }
}

/** (11.3) The subtitles of [f] beside the video of [item]. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.withSubtitle(item: MediaItem, f: PlayerActivity.FoundSub): MediaItem {
    val sub = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f.file))
        .setMimeType(f.mime)
        .setLanguage(f.lang)
        .setLabel(f.label)
        .setSelectionFlags(if (f.on) C.SELECTION_FLAG_DEFAULT else 0)
        .build()
    return item.buildUpon().setSubtitleConfigurations(listOf(sub)).build()
}

/** Subtitles on, in [lang]: the ones just found. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.preferSubtitle(p: ExoPlayer, lang: String) {
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .setPreferredTextLanguage(lang)
        .build()
}

/** (11.3) VLC playing (again) a title that subtitles were found for: on it again (ExoPlayer opens it with them). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.putFoundSubtitleBack() {
    val v = vlc ?: return
    val f = foundSub ?: return
    if (foundSubOn || !f.on || f.id != queue.getOrNull(index)?.id || !f.file.exists()) return
    foundSubOn = true
    textMemoryDone = true
    autoSubtitlesDone = true
    v.addSubtitleFile(f.file)
}

/**
 * Re-prepares the current video with the downloaded subtitle, keeping the position. [forId]: the title it was found
 * for (11.3: another one playing by now doesn't get it).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.attachSubtitle(forId: String, file: java.io.File, lang: String, mime: String = MimeTypes.APPLICATION_SUBRIP, label: String = "Online (${lang.uppercase()})") {
    if (queue.getOrNull(index)?.id != forId) return
    // (11.3) Kept for the title: the screen off and on, or another player, and they are still there.
    val found = PlayerActivity.FoundSub(forId, file, lang, mime, label)
    foundSub = found
    foundSubOn = player != null
    vlc?.let {
        it.addSubtitleFile(file)
        toast("Subtitles added")
        return
    }
    val p = exo ?: return
    val item = currentItem ?: return
    val dataSource = currentDataSource ?: return
    val source = DefaultMediaSourceFactory(dataSource, currentExtractors ?: return).createMediaSource(withSubtitle(item, found))
    val pos = p.currentPosition
    preferSubtitle(p, lang)
    p.setMediaSource(source, pos)
    p.prepare()
    toast("Subtitles added")
}

/** (11.7) What was picked for every title decides by itself ([applyRememberedTracks]): nothing else is put on instead of it. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickRules(mode: String): Boolean =
    mode == "needed" && wantedTracks()?.text.let { it != null && it != "auto" }

/** "Show subtitles automatically": the first matching subtitle track, always or when it is needed (11.7: [TrackMatch.needed]). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.maybeAutoSubtitles() {
    val p = exo ?: return
    val mode = repo.state.value.settings.subtitleMode
    if (autoSubtitlesDone || mode == "off" || autoCapsOn || pickRules(mode)) return
    // Only subtitles this player can show (and captions that really carry text).
    val cands = ArrayList<Pair<androidx.media3.common.Tracks.Group, Int>>()
    for (g in p.currentTracks.groups) {
        if (g.type != C.TRACK_TYPE_TEXT) continue
        for (i in 0 until g.length) if (g.isTrackSupported(i) && isReal(g.getTrackFormat(i))) cands += g to i
    }
    if (cands.isEmpty()) return
    val lang = ExoBuild.subtitleLanguage(repo.state.value.settings)
    if (mode == "needed") {
        if (cands.any { (g, i) -> g.isTrackSelected(i) }) return
        val sound = p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
            ?.let { it.language to trackLabel(it) }
        // Whole ones before "forced" ones (the odd foreign line only). None needed now: asked again when the sound is changed.
        val whole = cands.sortedBy { (g, i) -> g.getTrackFormat(i).selectionFlags and C.SELECTION_FLAG_FORCED != 0 }
        val at = TrackMatch.needed(whole.map { (g, i) -> g.getTrackFormat(i).let { it.language to trackLabel(it) } }, sound, lang)
        if (at < 0) return
        autoSubtitlesDone = true
        showSubtitleTrack(p, whole[at])
        return
    }
    autoSubtitlesDone = true
    if (cands.any { (g, i) -> g.isTrackSelected(i) }) return
    fun fmt(c: Pair<androidx.media3.common.Tracks.Group, Int>) = c.first.getTrackFormat(c.second)
    fun inLang(c: Pair<androidx.media3.common.Tracks.Group, Int>) = TrackMatch.sameLanguage(fmt(c).language, lang)
    // "Forced" subtitles only translate the odd foreign line: a full track comes first.
    fun full(c: Pair<androidx.media3.common.Tracks.Group, Int>) = fmt(c).selectionFlags and C.SELECTION_FLAG_FORCED == 0
    val pick = cands.firstOrNull { inLang(it) && full(it) }
        ?: cands.firstOrNull { inLang(it) }
        ?: cands.firstOrNull { full(it) }
        ?: cands.first()
    showSubtitleTrack(p, pick)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.showSubtitleTrack(p: ExoPlayer, pick: Pair<androidx.media3.common.Tracks.Group, Int>) {
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .setOverrideForType(TrackSelectionOverride(pick.first.mediaTrackGroup, pick.second))
        .build()
    watchCaptions()
}

/** e.g. "Audio: Arabic, English · Subtitles: 2" */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.trackSummary(): String {
    // The audio languages aren't listed (the Audio button has them); only whether there are subtitles.
    if (vlc == null && exo == null) return ""
    val subs = countTracks(C.TRACK_TYPE_TEXT)
    return if (subs > 0) "Subtitles: $subs" else ""
}

/** ExoPlayer's subtitles and auto captions in the look chosen (unchanged when nothing was chosen). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applySubtitleStyle() {
    val s = repo.state.value.settings
    playerView.subtitleView?.let { SubtitleStyle.applyTo(it, s.subSize, s.subColor, s.subEdge) }
    // Auto captions look like the stream's own.
    if (autoCapsViewReady) SubtitleStyle.applyTo(autoCapsView, s.subSize, s.subColor, s.subEdge)
    fitCaptions()
}

/**
 * Both kinds of captions fitted to the picture's box (see [CaptionLayout]): kept on the part
 * that's on screen and given one size, and auto captions' lines measured at that size.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fitCaptions() {
    if (!autoCapsViewReady) return
    val box = autoCapsView.parent as? View ?: return
    val outer = box.parent as? View ?: return
    if (box.width <= 0 || box.height <= 0 || outer.width <= 0 || outer.height <= 0) return
    val pad = CaptionLayout.padding(box.left, box.top, box.right, box.bottom, outer.width, outer.height)
    val w = box.width - pad[0] - pad[2]
    val h = box.height - pad[1] - pad[3]
    if (w <= 0 || h <= 0) return
    val s = repo.state.value.settings
    val asItComes = SubtitleStyle.isDefault(s.subSize, s.subColor, s.subEdge)
    // As it comes, the size and typeface are the ones set in the system's caption settings.
    val system = getSystemService(android.view.accessibility.CaptioningManager::class.java)?.takeIf { it.isEnabled }
    val scale = if (asItComes) system?.fontScale ?: 1f else SubtitleStyle.scale(s.subSize)
    val px = CaptionLayout.textPx(w, h, scale)
    for (v in listOfNotNull(playerView.subtitleView?.takeIf { it.parent === box }, autoCapsView)) {
        if (v.paddingLeft != pad[0] || v.paddingTop != pad[1] || v.paddingRight != pad[2] || v.paddingBottom != pad[3]) {
            v.setPadding(pad[0], pad[1], pad[2], pad[3])
        }
        v.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, px)
    }
    val typeface = if (asItComes) {
        system?.let { runCatching { androidx.media3.ui.CaptionStyleCompat.createFromCaptionStyle(it.userStyle).typeface }.getOrNull() }
    } else {
        Typeface.DEFAULT
    }
    capsPaint.typeface = typeface ?: Typeface.DEFAULT
    capsPaint.textSize = px
    capsLineWidth = CaptionLayout.lineWidth(w, px)
    renderAutoCaption()
}

/** Where this item's choices are kept: the series for an episode, else the channel or film. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.trackKey(): String? {
    val ch = queue.getOrNull(index) ?: return null
    if (ch.id.startsWith("cu:")) return null
    return showKey(ch) ?: ((repo.currentPlaylist?.id ?: "") + "|" + ch.id)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rememberTrack(type: Int, value: String, byHand: Boolean = true) {
    // (11.3) Another choice (or Off) after subtitles were found: that is what comes back next time.
    if (type == C.TRACK_TYPE_TEXT) foundSub?.takeIf { it.id == queue.getOrNull(index)?.id }?.let { it.on = value == TrackMatch.valueFor(it.lang, it.label) }
    // (11.7) The last pick of all, used everywhere with "Same for all…" on.
    if (byHand && value != "auto") rememberForAll(type, value)
    // Picked here (or turned off): nothing is put on by itself any more for this title.
    if (byHand && type == C.TRACK_TYPE_TEXT) autoSubtitlesDone = true
    val key = trackKey() ?: return
    if (type == C.TRACK_TYPE_AUDIO) trackMemory.setAudio(key, value) else if (type == C.TRACK_TYPE_TEXT) trackMemory.setText(key, value)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rememberForAll(type: Int, value: String) {
    val key = queue.getOrNull(index)?.let { if (isLiveTracks(it)) TrackMemory.ALL_LIVE else TrackMemory.ALL_VOD } ?: return
    val v = TrackMatch.valueForAll(value)
    if (type == C.TRACK_TYPE_AUDIO) trackMemory.setAudio(key, v) else if (type == C.TRACK_TYPE_TEXT) trackMemory.setText(key, v)
}

/** (11.7) [ch] counts as a channel (its replays and recordings too), not as a film or series. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.isLiveTracks(ch: Channel): Boolean = ch.kind == Kind.LIVE || ch.id.startsWith("cu:") || ch.id.startsWith("rec:")

/** (11.7) "Same for all channels" / "Same for all films and series" is on for what plays. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.sameTracks(): Boolean {
    val ch = queue.getOrNull(index) ?: return false
    val s = repo.state.value.settings
    return if (isLiveTracks(ch)) s.sameTracksLive else s.sameTracksVod
}

/** (11.7) The panel's "Same for all…": on with what is in use here now, or off (each title its own again). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setSameTracks(on: Boolean, type: Int) {
    val ch = queue.getOrNull(index) ?: return
    if (on) {
        // The other kind too, when it was picked by hand here (never one that merely plays: it would be forced on everything).
        val own = trackKey()?.let { trackMemory.get(it) }
        own?.audio?.let { rememberForAll(C.TRACK_TYPE_AUDIO, it) }
        own?.text?.takeIf { it != "auto" }?.let { rememberForAll(C.TRACK_TYPE_TEXT, it) }
        // ("Off" only when it was picked: a film without the language has none on either.)
        trackOptions(type).firstOrNull { it.selected }?.memo?.takeIf { it != "auto" && it != "off" }?.let { rememberForAll(type, it) }
    }
    val live = isLiveTracks(ch)
    repo.updateSettings { if (live) it.copy(sameTracksLive = on) else it.copy(sameTracksVod = on) }
}

/** What to look for in this title's tracks: what was picked here, or (11.7) what was picked last anywhere. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.wantedTracks(): TrackMemory.Choice? {
    val ch = queue.getOrNull(index) ?: return null
    val same = sameTracks()
    val all = if (same) trackMemory.get(if (isLiveTracks(ch)) TrackMemory.ALL_LIVE else TrackMemory.ALL_VOD) else null
    return TrackMemory.wanted(trackKey()?.let { trackMemory.get(it) }, all, same)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.wantedSubtitle(want: String, tracks: List<Pair<String?, String>>): Int =
    if (sameTracks()) TrackMatch.pickForAll(want, tracks, ExoBuild.subtitleLanguage(repo.state.value.settings)) else TrackMatch.pick(want, tracks)

/** ExoPlayer: the audio and subtitles picked last time for this item, once its tracks are known. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applyRememberedTracks() {
    val p = exo ?: return
    if (audioMemoryDone && textMemoryDone) return
    val saved = wantedTracks()
    if (saved == null) {
        audioMemoryDone = true
        textMemoryDone = true
        return
    }
    val groups = p.currentTracks.groups
    if (!audioMemoryDone) {
        val want = saved.audio
        if (want == null) {
            audioMemoryDone = true
        } else {
            val cands = ArrayList<Pair<androidx.media3.common.Tracks.Group, Int>>()
            for (g in groups) if (g.type == C.TRACK_TYPE_AUDIO) for (i in 0 until g.length) if (g.isTrackSupported(i)) cands += g to i
            if (cands.isNotEmpty()) {
                audioMemoryDone = true
                val at = TrackMatch.pick(want, cands.map { (g, i) -> g.getTrackFormat(i).let { it.language to trackLabel(it) } })
                if (at >= 0) {
                    val (g, i) = cands[at]
                    if (!g.isTrackSelected(i)) {
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                            .build()
                    }
                }
            }
        }
    }
    if (!textMemoryDone) {
        val want = saved.text
        when {
            want == null -> textMemoryDone = true
            want == "off" -> {
                textMemoryDone = true
                autoSubtitlesDone = true
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            else -> {
                val cands = ArrayList<Pair<androidx.media3.common.Tracks.Group, Int>>()
                for (g in groups) {
                    if (g.type != C.TRACK_TYPE_TEXT) continue
                    for (i in 0 until g.length) if (g.isTrackSupported(i) && isReal(g.getTrackFormat(i))) cands += g to i
                }
                if (cands.isNotEmpty()) {
                    val at = wantedSubtitle(want, cands.map { (g, i) -> g.getTrackFormat(i).let { it.language to trackLabel(it) } })
                    if (at >= 0) {
                        textMemoryDone = true
                        autoSubtitlesDone = true
                        val (g, i) = cands[at]
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                            .build()
                        watchCaptions()
                    }
                }
            }
        }
    }
}

/** VLC: the same, by track name (VLC lists names like "Arabic - [ara]"). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applyRememberedVlc(v: VlcPlayer) {
    if (audioMemoryDone && textMemoryDone) return
    val saved = wantedTracks()
    if (saved == null) {
        audioMemoryDone = true
        textMemoryDone = true
        return
    }
    if (!audioMemoryDone) {
        val want = saved.audio
        val tracks = v.audioTracks()
        if (want == null) {
            audioMemoryDone = true
        } else if (tracks.isNotEmpty()) {
            audioMemoryDone = true
            val at = TrackMatch.pick(want, tracks.map { null to it.name })
            if (at >= 0 && tracks[at].id != v.selectedAudio) v.selectAudio(tracks[at].id)
        }
    }
    if (!textMemoryDone) {
        val want = saved.text
        val tracks = v.subtitleTracks()
        when {
            want == null -> textMemoryDone = true
            want == "off" -> {
                textMemoryDone = true
                autoSubtitlesDone = true
                if (v.selectedSubtitle >= 0 && !wantVlcSubtitles) v.selectSubtitle(-1)
            }
            tracks.isNotEmpty() -> {
                val at = wantedSubtitle(want, tracks.map { null to it.name })
                if (at >= 0) {
                    textMemoryDone = true
                    autoSubtitlesDone = true
                    if (tracks[at].id != v.selectedSubtitle) v.selectSubtitle(tracks[at].id)
                }
            }
        }
    }
}
