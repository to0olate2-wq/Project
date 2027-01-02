package app.falak.player.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.VideoSize
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * VLC (libVLC) behind the standard Media3 [Player] interface, so the same on-screen controls,
 * zapping and progress saving work with either engine. VLC draws the picture and its own
 * subtitles (closed captions, teletext, DVB…) into a [VLCVideoLayout].
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class VlcPlayer(
    context: Context,
    cachingMs: Int,
    levelVolume: Boolean,
    /** Night sound (dialogue-friendly compression) for this session. */
    nightSound: Boolean = false,
    /** Preferred audio language (ISO 639, "" = the stream's choice). */
    audioLang: String = "",
    /** Subtitle language to switch on by itself ("" = no subtitles unless chosen). */
    subtitleLang: String = "",
    /** The subtitle look from Settings ([SubtitleStyle.vlcOptions]). */
    subtitleLook: List<String> = emptyList(),
    /**
     * Smooth interlaced channels (8.35): VLC's deinterlacer on what the stream says is interlaced
     * (yadif, at the field rate: 50 pictures a second for 1080i50). VLC's filters only see pictures
     * it draws itself, so the hardware decoder then hands them over instead of drawing directly.
     */
    private val deinterlace: Boolean = false,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val libVlc = createLibVlc(
        context,
        subtitleLook,
        arrayListOf(
            "--http-reconnect",
            // Never look up cover art or other metadata online (VLC's default, made explicit):
            // the app only talks to the servers in the user's own playlists.
            "--no-metadata-network-access",
            "--audio-time-stretch",
            "--network-caching=$cachingMs",
            "--live-caching=$cachingMs",
        ).apply {
            // VLC's own volume normaliser evens out loud and quiet channels; its compressor is the
            // night sound (loud moments down, quiet speech up).
            val filters = listOfNotNull(if (levelVolume) "normvol" else null, if (nightSound) "compressor" else null)
            if (filters.isNotEmpty()) add("--audio-filter=" + filters.joinToString(":"))
            if (levelVolume) addAll(listOf("--norm-buff-size=20", "--norm-max-level=2.0"))
            if (nightSound) {
                addAll(
                    listOf(
                        "--compressor-rms-peak=0.2", "--compressor-attack=8", "--compressor-release=250",
                        "--compressor-threshold=-24", "--compressor-ratio=3.5", "--compressor-knee=4",
                        "--compressor-makeup-gain=6",
                    ),
                )
            }
            // Same language choices as ExoPlayer (Settings → Playback).
            if (deinterlace) addAll(listOf("--deinterlace=-1", "--deinterlace-mode=yadif2x"))
            if (audioLang.isNotBlank()) add("--audio-language=$audioLang")
            if (subtitleLang.isNotBlank()) add("--sub-language=$subtitleLang")
        },
    )

    /** libVLC with the subtitle look; should this VLC refuse one of those options, without it. */
    private fun createLibVlc(context: Context, look: List<String>, base: ArrayList<String>): LibVLC {
        if (look.isNotEmpty()) {
            try {
                return LibVLC(context.applicationContext, ArrayList(base + look))
            } catch (e: Exception) {
                // falls back to VLC's own subtitle look below
            }
        }
        return LibVLC(context.applicationContext, base)
    }

    private val vlc = MediaPlayer(libVlc)
    private val main = Handler(Looper.getMainLooper())

    private var item: MediaItem? = null
    private var itemUid = 0
    private var playWhenReady = true
    private var state = Player.STATE_IDLE
    private var error: PlaybackException? = null
    private var lengthMs = 0L
    private var seekable = false
    private var videoSize = VideoSize.UNKNOWN
    private var released = false
    private var speed = 1f

    /** What [load] was given, to open the same stream again. */
    private class Stream(val url: String, val userAgent: String, val referrer: String, val hardware: Boolean)
    private var stream: Stream? = null

    /**
     * (11.3) Where a film or episode is, as VLC last said it: a VLC stopped, failed or still opening gives no time,
     * and 0 in its place lost the film's place. 0 on live channels.
     */
    private var lastMs = 0L

    /** (11.3) Where the stream last broke off before its end (-1: it didn't), see [StreamEnd]. */
    private var cutAt = -1L
    private var couldSeek = false

    /** (11.3) Calls, other apps' sound and headphones coming out, as ExoPlayer handles them by itself. */
    private val sound = SoundFocus(
        context,
        isPlaying = { heard() },
        pause = { byItself(play = false) },
        resume = { byItself(play = true) },
    )

    private fun heard(): Boolean =
        !released && !muted && playWhenReady && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)

    private fun byItself(play: Boolean) {
        if (released) return
        playWhenReady = play
        if (play) vlc.play() else vlc.pause()
        invalidateState()
    }

    private fun takeSound() {
        if (!muted && !released && item != null) sound.take()
    }

    /** (12.6) Opening or standing still: stopping it now can take seconds (it waits for the stream). */
    val stuck: Boolean get() = !released && item != null && state == Player.STATE_BUFFERING

    /** VLC's picture outputs: 0 while it draws nothing (8.52, the black-picture check). */
    var vouts = 0
        private set

    /** The title has a picture track (not radio). */
    fun hasVideo(): Boolean = runCatching { vlc.videoTracksCount > 0 }.getOrDefault(false)

    /** Called (on the main thread) when VLC finds or changes audio/subtitle tracks. */
    var onTracksChanged: (() -> Unit)? = null

    init {
        vlc.setEventListener { event -> if (Looper.myLooper() == Looper.getMainLooper()) onEvent(event) else main.post { onEvent(event) } }
    }

    fun attach(layout: VLCVideoLayout) {
        if (released) return
        vlc.attachViews(layout, null, true, false)
        picture = firstSurface(layout)
    }

    /** VLC's own picture view: given a size of its own once VLC draws straight on it. */
    private var picture: android.view.View? = null

    private fun firstSurface(v: android.view.View): android.view.View? = when (v) {
        is android.view.SurfaceView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { firstSurface(v.getChildAt(it)) }
        else -> null
    }

    /**
     * (12.6) [release] leaves the stopping to a thread of its own: it took 2 s on an emulator and the whole app stood still, at Back from
     * a channel VLC played. Not when another engine takes its place at once. What plays next waits for it ([VlcClosing]).
     */
    var closeQuietly = false

    fun detach() {
        picture = null
        if (!released) runCatching { vlc.detachViews() }
    }

    /** Plays [url] (also when the one before was paused); [startMs] > 0 resumes a film or episode. */
    fun load(url: String, title: String, userAgent: String, referrer: String, startMs: Long, hardware: Boolean) {
        if (released) return
        stream = Stream(url, userAgent, referrer, hardware)
        cutAt = -1L
        couldSeek = false
        item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        itemUid++
        error = null
        lengthMs = 0
        seekable = false
        videoSize = VideoSize.UNKNOWN
        state = Player.STATE_BUFFERING
        // (11.3) Picked while the one before was paused: it plays, as with ExoPlayer.
        playWhenReady = true
        takeSound()
        open(startMs.coerceAtLeast(0L))
        invalidateState()
    }

    /** Opens the stream (again) from [startMs]. */
    private fun open(startMs: Long) {
        val s = stream ?: return
        val media = Media(libVlc, Uri.parse(s.url))
        vouts = 0
        media.setHWDecoderEnabled(s.hardware, false)
        if (deinterlace && s.hardware) {
            media.addOption(":no-mediacodec-dr")
            media.addOption(":no-omxil-dr")
        }
        media.addOption(":http-user-agent=${s.userAgent}")
        if (s.referrer.isNotBlank()) media.addOption(":http-referrer=${s.referrer}")
        if (startMs > 0) media.addOption(":start-time=${startMs / 1000}")
        lastMs = startMs
        vlc.media = media
        media.release()
        vlc.play()
        if (speed != 1f) vlc.rate = speed
    }

    /** (11.3) After its end VLC does nothing with "play" or a new time until it is stopped: opened again from [startMs]. */
    private fun again(startMs: Long) {
        cutAt = -1L
        vlc.stop()
        state = Player.STATE_BUFFERING
        open(startMs)
    }

    /** The video's frame rate as VLC reads it from the stream (for auto frame rate), or 0 while unknown. */
    fun frameRate(): Float {
        if (released) return 0f
        val track = runCatching { vlc.currentVideoTrack }.getOrNull() ?: return 0f
        return if (track.frameRateDen > 0) track.frameRateNum.toFloat() / track.frameRateDen else 0f
    }

    /** Bytes read from the network so far for the current stream (for the data rate), or null. */
    fun readBytes(): Long? {
        if (released) return null
        val m = vlc.media ?: return null
        return try {
            m.stats?.readBytes?.toLong()?.let { if (it < 0) it + (1L shl 32) else it }
        } catch (e: Exception) {
            null
        } finally {
            m.release()
        }
    }

    // ---- tracks ----

    class Track(val id: Int, val name: String)

    fun audioTracks(): List<Track> = tracks(vlc.audioTracks)
    fun subtitleTracks(): List<Track> = tracks(vlc.spuTracks)
    val selectedAudio: Int get() = if (released) -1 else vlc.audioTrack
    val selectedSubtitle: Int get() = if (released) -1 else vlc.spuTrack
    fun selectAudio(id: Int) { if (!released) vlc.setAudioTrack(id) }
    /** -1 turns subtitles off. */
    fun selectSubtitle(id: Int) { if (!released) vlc.setSpuTrack(id) }

    private fun tracks(list: Array<MediaPlayer.TrackDescription>?): List<Track> =
        if (released) emptyList() else list.orEmpty().filter { it.id >= 0 }.map { Track(it.id, it.name.orEmpty()) }

    /** Adds a downloaded subtitle file and shows it. */
    fun addSubtitleFile(file: java.io.File) {
        if (!released) vlc.addSlave(org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle, Uri.fromFile(file), true)
    }

    private var muted = false

    /** The sleep timer's fade (1 = full); silent stays silent. */
    private var level = 100
    private var audioDelayUs = 0L

    /** Sound timing: + later, − earlier (VLC holds it per stream, so it's set again as each one plays). */
    fun setAudioDelay(ms: Int) {
        audioDelayUs = ms * 1000L
        if (!released) runCatching { vlc.setAudioDelay(audioDelayUs) }
    }

    private var spuDelayUs = 0L

    /** (8.72) Subtitle timing: + later, − earlier (set again as each stream plays, like the sound's). */
    fun setSubtitleDelay(ms: Int) {
        spuDelayUs = ms * 1000L
        if (!released) runCatching { vlc.setSpuDelay(spuDelayUs) }
    }

    /** Silent (two-screen mode, while the other picture is heard). Kept across channels. */
    fun setMuted(on: Boolean) {
        val was = muted
        muted = on
        // (11.3) The other picture is heard: this one leaves the sound to it.
        if (on && !was) sound.drop() else if (was && !on && playWhenReady) takeSound()
        if (!released) runCatching { vlc.volume = if (on) 0 else level }
    }

    /** The sleep timer's fade: [v] from 1 (full) down to 0. */
    fun setLevel(v: Float) {
        level = (v.coerceIn(0f, 1f) * 100).toInt()
        if (!released && !muted) runCatching { vlc.volume = level }
    }

    /** 0 = fit, 1 = fill (stretch), 2 = zoom (crop). */
    fun setScale(mode: Int) {
        shape = mode
        shapeAgain()
    }

    private var shape = 0

    /**
     * (11.3) Zoom is worked out from the picture's size, and on many live channels VLC doesn't know it: it divided by
     * zero and the picture stood small in the middle. There, and until the size is known, the whole picture is shown.
     */
    private fun shapeAgain() {
        if (released) return
        val want = when {
            shape == 1 -> MediaPlayer.ScaleType.SURFACE_FILL
            shape == 2 && sizeKnown() -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
        }
        if (vlc.videoScale != want) vlc.videoScale = want
        else if (want != MediaPlayer.ScaleType.SURFACE_BEST_FIT) runCatching { vlc.updateVideoSurfaces() }
    }

    /** The picture's size is known: from the stream, or as VLC draws straight on the view. */
    private fun sizeKnown(): Boolean = videoSize.width > 0 || (picture?.layoutParams?.width ?: 0) > 0

    // ---- libVLC events ----

    private fun onEvent(event: MediaPlayer.Event) {
        if (released) return
        when (event.type) {
            MediaPlayer.Event.Opening -> state = Player.STATE_BUFFERING
            MediaPlayer.Event.Buffering -> {
                val ready = event.buffering >= 100f
                if (state != Player.STATE_ENDED) state = if (ready) Player.STATE_READY else Player.STATE_BUFFERING
            }
            MediaPlayer.Event.Playing -> {
                state = Player.STATE_READY
                // VLC's sound output starts afresh with each stream.
                if (muted) runCatching { vlc.volume = 0 } else if (level != 100) runCatching { vlc.volume = level }
                if (audioDelayUs != 0L) runCatching { vlc.setAudioDelay(audioDelayUs) }
                if (spuDelayUs != 0L) runCatching { vlc.setSpuDelay(spuDelayUs) }
                // (11.3) Paused while it was still opening: VLC takes a pause only now.
                if (!playWhenReady) vlc.pause()
            }
            MediaPlayer.Event.Paused -> if (state == Player.STATE_BUFFERING) state = Player.STATE_READY
            MediaPlayer.Event.EndReached -> if (couldSeek && StreamEnd.cutShort(lastMs, lengthMs, cutAt)) {
                // (11.3) VLC says "end" for a connection lost in the middle too: an error, so it is tried again from there.
                cutAt = lastMs
                fail("The stream stopped before its end")
            } else {
                state = Player.STATE_ENDED
            }
            MediaPlayer.Event.EncounteredError -> fail("VLC couldn't play this stream")
            MediaPlayer.Event.LengthChanged -> lengthMs = event.lengthChanged
            MediaPlayer.Event.SeekableChanged -> {
                seekable = event.seekable
                if (seekable) couldSeek = true
            }
            MediaPlayer.Event.TimeChanged -> {
                // (The position itself is read live; this is for when VLC no longer has it.)
                if (lengthMs > 0 && event.timeChanged > 0) lastMs = event.timeChanged
                // (Zoom kept, and the picture's size known only now.)
                if (shape == 2 && vlc.videoScale == MediaPlayer.ScaleType.SURFACE_BEST_FIT && sizeKnown()) shapeAgain()
                return
            }
            MediaPlayer.Event.Vout -> {
                vouts = event.voutCount
                updateVideoSize()
                if (vouts > 0) shapeAgain()
            }
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> {
                updateVideoSize()
                onTracksChanged?.invoke()
            }
            else -> return // nothing to update
        }
        invalidateState()
    }

    private fun fail(what: String) {
        error = PlaybackException(what, null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        state = Player.STATE_IDLE
    }

    private fun positionMs(): Long = when {
        released -> 0L
        state == Player.STATE_IDLE || error != null -> lastMs
        else -> vlc.time.let { if (it > 0) it else lastMs }
    }

    private fun updateVideoSize() {
        val t = runCatching { vlc.currentVideoTrack }.getOrNull() ?: return
        if (t.width <= 0 || t.height <= 0) return
        val par = if (t.sarNum > 0 && t.sarDen > 0) t.sarNum.toFloat() / t.sarDen else 1f
        val now = VideoSize(t.width, t.height, par)
        if (now == videoSize) return
        videoSize = now
        shapeAgain()
    }

    // ---- SimpleBasePlayer ----

    override fun getState(): State {
        val commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_RELEASE,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_SET_SPEED_AND_PITCH,
        )
        // (Ended: back to any place of it, see [again].)
        val canSeek = (seekable || state == Player.STATE_ENDED) && lengthMs > 0
        if (canSeek) {
            commands.addAll(
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            )
        }
        val builder = State.Builder()
            .setAvailableCommands(commands.build())
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlayerError(error)
            .setVideoSize(videoSize)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setPlaybackParameters(PlaybackParameters(speed))
        val current = item
        if (current == null || released) return builder.setPlaybackState(Player.STATE_IDLE).build()
        val live = lengthMs <= 0
        val data = MediaItemData.Builder(itemUid)
            .setMediaItem(current)
            .setDurationUs(if (live) C.TIME_UNSET else lengthMs * 1000)
            .setIsSeekable(canSeek)
            .setIsDynamic(live)
            .setLiveConfiguration(if (live) MediaItem.LiveConfiguration.UNSET else null)
            .build()
        return builder
            .setPlaylist(listOf(data))
            .setPlaybackState(if (error != null) Player.STATE_IDLE else state)
            .setContentPositionMs(PositionSupplier { positionMs() })
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReady = playWhenReady
        if (!released) {
            if (playWhenReady) {
                takeSound()
                if (state == Player.STATE_ENDED) again(0L) else vlc.play()
            } else {
                sound.chosen()
                vlc.pause()
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (!released && item != null) {
            error = null
            state = Player.STATE_BUFFERING
            if (playWhenReady) takeSound()
            vlc.stop()
            // (11.3) From where it was, not from where it was first opened.
            open(lastMs)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        if (!released) vlc.stop()
        sound.drop()
        state = Player.STATE_IDLE
        return Futures.immediateVoidFuture()
    }

    /** Playback speed (films and episodes). */
    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters.speed
        if (!released) vlc.rate = speed
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (released) return Futures.immediateVoidFuture()
        when {
            // (Without a place, as the play button asks at the end: from the start.)
            state == Player.STATE_ENDED -> again(if (positionMs == C.TIME_UNSET) 0L else positionMs)
            positionMs != C.TIME_UNSET && seekable -> {
                if (lengthMs > 0) lastMs = positionMs
                vlc.setTime(positionMs, false)
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        if (!released) {
            released = true
            sound.drop()
            onTracksChanged = null
            if (closeQuietly) {
                runCatching {
                    vlc.setEventListener(null)
                    vlc.detachViews()
                }
                VlcClosing.count.incrementAndGet()
                val host = stream?.let { runCatching { Uri.parse(it.url).host }.getOrNull() }
                Thread({
                    runCatching {
                        vlc.stop()
                        vlc.release()
                        libVlc.release()
                    }
                    app.falak.player.data.StreamTurns.closed(host)
                    VlcClosing.count.decrementAndGet()
                }, "vlc-closing").start()
                return Futures.immediateVoidFuture()
            }
            runCatching {
                vlc.setEventListener(null)
                vlc.stop()
                vlc.detachViews()
                vlc.release()
                libVlc.release()
            }
        }
        return Futures.immediateVoidFuture()
    }
}

/** (12.6) VLC players still stopping, each with its provider's connection: the next channel, large or small, asks for its own after them. */
object VlcClosing {
    internal val count = java.util.concurrent.atomic.AtomicInteger()
    val busy: Boolean get() = count.get() > 0

    /** Never waited for longer than this. */
    const val MOST_MS = 4_000L
}
