package app.falak.player.ui

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import app.falak.player.data.Settings
import app.falak.player.data.subtitleMode
import app.falak.player.player.CaptionSniffer
import app.falak.player.player.NightSound
import app.falak.player.player.SniffingExtractorsFactory
import app.falak.player.player.SniffingHlsExtractorFactory
import app.falak.player.player.SoundTiming
import app.falak.player.player.SubtitleTiming

/**
 * (9.3) The ExoPlayer the full player plays with, built in one place so that a small picture's player is the same
 * thing (the owner: Haven's "seamless Live TV": opening a channel full screen goes on playing what the small
 * picture shows, no new connection, no wait). [PlayerActivity.createExo] builds with it; [PreviewPlayers] too, and
 * [PlayerActivity.adoptExo] takes such a player over when its [Recipe] matches what the full player would build.
 * Moved here from createExo unchanged, except the language choices now set while building.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class])
internal object ExoBuild {

    /** The parts of the sound and subtitle chain the player's own controls move (kept with the player). */
    class Chain(
        val sound: SoundTiming.Offset = SoundTiming.Offset(),
        val subtitles: SubtitleTiming.Offset = SubtitleTiming.Offset(),
        val night: NightSound?,
    )

    /** What a player was built for: a small picture's player is taken over only when this is the same. */
    data class Recipe(
        val software: Boolean,
        val level: Boolean,
        val night: Boolean,
        val bigBuffer: Boolean,
        val dolby: Boolean,
        val audioLang: String,
        val subtitlesOn: Boolean,
        val subtitleLang: String,
    )

    fun recipe(s: Settings, software: Boolean, dolby: Boolean) = Recipe(
        software = s.softwareAudio || software,
        level = s.levelVolume,
        night = s.nightSound != "off",
        bigBuffer = s.bigBuffer,
        dolby = dolby,
        audioLang = s.audioLang,
        subtitlesOn = s.subtitleMode == "always",
        subtitleLang = s.subtitleLang,
    )

    /**
     * The full player's buffer, held to [SMALL_US] ahead while [small] (a small picture: little memory while the
     * remote moves along; taken over by the full player, it grows to the full player's own).
     */
    class Load(private val inner: LoadControl) : LoadControl by inner {
        @Volatile var small = false

        override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
            if (small && parameters.bufferedDurationUs >= SMALL_US) false else inner.shouldContinueLoading(parameters)

        // Kotlin's `by` doesn't pass on an interface's Java default methods: each one ExoPlayer calls is passed on
        // here by hand (the deprecated ones it no longer calls are left out).
        override fun onPrepared(playerId: PlayerId) = inner.onPrepared(playerId)

        override fun onTracksSelected(
            parameters: LoadControl.Parameters,
            trackGroups: TrackGroupArray,
            trackSelections: Array<ExoTrackSelection?>,
        ) = inner.onTracksSelected(parameters, trackGroups, trackSelections)

        override fun onStopped(playerId: PlayerId) = inner.onStopped(playerId)

        override fun onReleased(playerId: PlayerId) = inner.onReleased(playerId)

        override fun getAllocator(playerId: PlayerId): Allocator = inner.getAllocator(playerId)

        override fun getBackBufferDurationUs(playerId: PlayerId): Long = inner.getBackBufferDurationUs(playerId)

        override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = inner.retainBackBufferFromKeyframe(playerId)

        override fun shouldContinuePreloading(
            playerId: PlayerId,
            timeline: Timeline,
            mediaPeriodId: MediaSource.MediaPeriodId,
            bufferedDurationUs: Long,
        ): Boolean = inner.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

        override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean = inner.shouldStartPlayback(parameters)
    }

    private const val SMALL_US = 10_000_000L

    /** How much is got ahead at most, when there is that much to get (Media3's own). */
    const val AHEAD_MS = 50_000

    /**
     * (12.6, the owner: "it stops again and again") What has to be here before a picture starts, and before it goes on after
     * it ran out. Said by hand since then: the newer Media3 (8.99, December) had quietly gone from 2.5 s and 5 s to 1 s and
     * 2 s. A live channel never gets more ahead than what it started with, so every hiccup of the line or the provider
     * over a second stopped it, and 2 s later it went on with hardly more. Tried on a line that hiccups (stalls.py, a TV, 18 times
     * 2 minutes): 1.5 s and 3.5 s stop 20 times, 1 and 2 stop 26 to 28 times; each stop is longer (50 s in all against 33 to
     * 36). Look at these whenever Media3 is changed.
     */
    @Volatile var startMs = 1_500
    @Volatile var againMs = 3_500

    /** The device check's build: decoders as slow as a TV box's stand in for the emulator's (BenchSlowDecoder). */
    @Volatile var decoders: ((androidx.media3.exoplayer.mediacodec.MediaCodecAdapter.Factory) -> androidx.media3.exoplayer.mediacodec.MediaCodecAdapter.Factory)? = null

    /** The player and its buffer control (see [Load]). */
    class Built(val player: ExoPlayer, val load: Load)

    fun build(
        context: Context,
        s: Settings,
        chain: Chain,
        software: Boolean,
        screenDolby: Boolean,
        seekStepMs: Long,
        tap: AudioProcessor? = null,
        heard: ((AudioSink) -> AudioSink)? = null,
        headStartUs: Long = 0L,
        small: Boolean = false,
    ): Built {
        val level = s.levelVolume
        val night = chain.night
        val renderers = object : DefaultRenderersFactory(context) {
            // Subtitles that reach the player still in their file's own format (SRT, ASS, WebVTT,
            // PGS…) are read here too, instead of the subtitles failing.
            @Suppress("DEPRECATION")
            override fun buildTextRenderers(
                context: Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                val start = out.size
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (i in start until out.size) {
                    (out[i] as? androidx.media3.exoplayer.text.TextRenderer)?.experimentalSetLegacyDecodingEnabled(true)
                    // Subtitle timing (8.72): the subtitles see the position moved by the setting.
                    out[i] = SubtitleTiming.Delayed(out[i], chain.subtitles)
                }
            }

            override fun getCodecAdapterFactory(): androidx.media3.exoplayer.mediacodec.MediaCodecAdapter.Factory =
                super.getCodecAdapterFactory().let { own -> decoders?.invoke(own) ?: own }

            // (11.0) HiSilicon and Realtek boxes: a new decoder whenever the picture's size changes (FreshDecoder). Elsewhere as it was.
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                if (!app.falak.player.player.PlayableVideo.freshDecoder) {
                    super.buildVideoRenderers(
                        context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener,
                        allowedVideoJoiningTimeMs, out,
                    )
                    return
                }
                // As the factory builds its own (the app carries no other video decoders for it to add).
                out += app.falak.player.player.FreshDecoder(
                    androidx.media3.exoplayer.video.MediaCodecVideoRenderer.Builder(context)
                        .setCodecAdapterFactory(getCodecAdapterFactory())
                        .setMediaCodecSelector(mediaCodecSelector)
                        .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
                        .setEnableDecoderFallback(enableDecoderFallback)
                        .setEventHandler(eventHandler)
                        .setEventListener(eventListener)
                        .setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY),
                )
            }

            // Volume levelling and night sound run inside the audio output, for every decoder (hardware or FFmpeg).
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink? {
                val processors = listOfNotNull<AudioProcessor>(
                    tap,
                    if (level) app.falak.player.player.VolumeLeveler() else null,
                    night,
                )
                if (processors.isEmpty()) {
                    val plain = super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams) ?: return null
                    return SoundTiming.wrap(plain, chain.sound)
                }
                // With auto captions the sound is always decoded here, never passed on encoded to a
                // sound system (Dolby to a soundbar), so the captions can hear it.
                @Suppress("DEPRECATION")
                val sink = if (tap != null) {
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder()
                        .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                } else {
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                }
                if (headStartUs > 0) {
                    sink.setAudioTrackBufferSizeProvider(
                        androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                            .setMinPcmBufferDurationUs(headStartUs.toInt())
                            .setMaxPcmBufferDurationUs(headStartUs.toInt())
                            .build(),
                    )
                }
                val built = sink
                    .setEnableFloatOutput(false) // all of them work on 16-bit sound
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(processors.toTypedArray())
                    .build()
                // Auto captions also see when each piece of sound is heard.
                val watched = heard?.invoke(built) ?: built
                // Sound timing (8.29): the picture follows the sound's clock, moved by the setting.
                return SoundTiming.wrap(watched, chain.sound)
            }
        }
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (s.softwareAudio || software) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            )
        // Software decoding puts software decoders first: slower, but avoids broken hardware decoders
        // (green or frozen picture). Dolby Vision the screen can't show goes to the HEVC decoder (8.53).
        renderers.setMediaCodecSelector(app.falak.player.player.DolbyVision.selector(screenDolby, software))
        val builder = ExoPlayer.Builder(context, renderers)
            .setSeekBackIncrementMs(seekStepMs)
            .setSeekForwardIncrementMs(seekStepMs)
        // Buffered video sits in the app's own memory. ExoPlayer's default limit (~140 MB) fills up
        // with 4K films and, next to a big playlist, ran phones out of memory: size it to this device.
        val bufferBytes = (Runtime.getRuntime().maxMemory() / 6).coerceIn(24L shl 20, 96L shl 20).toInt()
        val load = Load(
            DefaultLoadControl.Builder()
                .apply {
                    if (s.bigBuffer) setBufferDurationsMs(30_000, 120_000, 4_000, 8_000)
                    else setBufferDurationsMs(AHEAD_MS, AHEAD_MS, startMs, againMs)
                }
                .setTargetBufferBytes(bufferBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        ).also { it.small = small }
        builder.setLoadControl(load)
        val p = builder.build()
        // Language preferences from Settings.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().apply {
            audioLanguage(s)?.let { setPreferredAudioLanguage(it) }
            if (s.subtitleMode == "always") {
                setPreferredTextLanguage(subtitleLanguage(s))
                setSelectUndeterminedTextLanguage(true)
            }
        }.build()
        return Built(p, load)
    }

    /** (9.3) The sound language to look for first: the one picked in Settings, else this device's own language. */
    fun audioLanguage(s: Settings): String? =
        s.audioLang.ifEmpty { java.util.Locale.getDefault().language }.takeIf { it.isNotBlank() }

    /** (11.3) The subtitles' language to look for: the one picked, else this device's own ("This device's language"). */
    fun subtitleLanguage(s: Settings): String =
        s.subtitleLang.ifBlank { java.util.Locale.getDefault().language }.ifBlank { "en" }

    /** The movie sound settings the full player plays with (it asks for the sound, unlike a small picture). */
    val movieAudio: AudioAttributes
        get() = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

    /**
     * The stream as the full player opens it: HLS with its captions and subtitles read as they come, anything else
     * through the extractors that find captions and teletext ([sniffer]).
     */
    fun source(data: DataSource.Factory, url: String, title: String, sniffer: CaptionSniffer, played: () -> Boolean = { true }): Pair<MediaItem, MediaSource> {
        val itemBuilder = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        when {
            url.contains("m3u8", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            url.contains(".mpd", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        val item = itemBuilder.build()
        val policy = Refusal.Policy(played)
        val source = if (url.contains("m3u8", ignoreCase = true)) {
            // Expose closed captions (CEA-608) carried inside HLS video even when the playlist doesn't declare them.
            @Suppress("DEPRECATION")
            HlsMediaSource.Factory(data)
                .setExtractorFactory(SniffingHlsExtractorFactory(sniffer))
                // Subtitles (WebVTT and others) read as they arrive, as DefaultMediaSourceFactory
                // does: this factory is made by hand and otherwise leaves them in a form Media3 1.5
                // no longer shows.
                .experimentalParseSubtitlesDuringExtraction(true)
                .setLoadErrorHandlingPolicy(policy)
                .createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(data, SniffingExtractorsFactory(sniffer)).setLoadErrorHandlingPolicy(policy).createMediaSource(item)
        }
        return item to source
    }
}
