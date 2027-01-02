package app.falak.player.player

import android.media.MediaCrypto
import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer

/**
 * (11.0) ExoPlayer's picture, with a new decoder whenever the picture's size changes, and for every new 4K stream.
 *
 * The owner's Formuler (a Realtek chip; taken for HiSilicon's until 12.6) crashed 6 to 8 seconds after going from a 4K channel to a 1080p one: the app's
 * memory had been written over, in a different place each time, once with 0xEB, white in a video picture. ExoPlayer
 * keeps the decoder from one channel to the next when the kind of video is the same; other devices are known to break
 * up the picture then too (ExoPlayer issue 5483). Only used where [PlayableVideo.freshDecoder]; between two ordinary
 * channels of the same size nothing changes. After a 4K decoder closes, the next one waits [REST_MS] for the chip to
 * let go of its pictures.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class FreshDecoder(builder: Builder) : MediaCodecVideoRenderer(builder) {
    private var big = false

    override fun canReuseCodec(
        codecInfo: MediaCodecInfo,
        oldFormat: Format,
        newFormat: Format,
        isAdaptiveFormatChange: Boolean,
    ): DecoderReuseEvaluation {
        val usual = super.canReuseCodec(codecInfo, oldFormat, newFormat, isAdaptiveFormatChange)
        if (usual.result == DecoderReuseEvaluation.REUSE_RESULT_NO || !needsNew(oldFormat, newFormat)) return usual
        return DecoderReuseEvaluation(
            codecInfo.name,
            oldFormat,
            newFormat,
            DecoderReuseEvaluation.REUSE_RESULT_NO,
            DecoderReuseEvaluation.DISCARD_REASON_WORKAROUND,
        )
    }

    override fun getMediaCodecConfiguration(
        codecInfo: MediaCodecInfo,
        format: Format,
        crypto: MediaCrypto?,
        codecOperatingRate: Float,
    ): MediaCodecAdapter.Configuration {
        // (On the player's own thread, just before the decoder is made: nothing on screen waits.)
        val left = bigClosedAt + REST_MS - SystemClock.elapsedRealtime()
        if (left in 1..REST_MS) SystemClock.sleep(left)
        // (12.6) Another picture's decoder is still closing (the screen no longer waits for it): this one comes after it.
        val until = SystemClock.elapsedRealtime() + CLOSING_MS
        while (closing.get() > 0 && SystemClock.elapsedRealtime() < until) SystemClock.sleep(10)
        big = isBig(format)
        return super.getMediaCodecConfiguration(codecInfo, format, crypto, codecOperatingRate)
    }

    override fun releaseCodec() {
        if (getCodec() == null) return super.releaseCodec()
        closing.incrementAndGet()
        try {
            super.releaseCodec()
        } finally {
            closing.decrementAndGet()
        }
    }

    override fun onCodecReleased(name: String) {
        if (big) bigClosedAt = SystemClock.elapsedRealtime()
        big = false
        super.onCodecReleased(name)
    }

    companion object {
        const val REST_MS = 250L

        /** How long a decoder waits for another to close, at most. */
        private const val CLOSING_MS = 1_000L

        /** Decoders closing now, in any player of the app. */
        private val closing = java.util.concurrent.atomic.AtomicInteger()

        /** When a 4K decoder last closed, in any player of the app (the small pictures' too). */
        @Volatile private var bigClosedAt = -REST_MS

        fun isBig(f: Format): Boolean = maxOf(f.width, f.height) > 1920 || minOf(f.width, f.height) > 1088

        /** Another size, or another 4K stream (the same stream going on keeps its decoder). */
        fun needsNew(old: Format, new: Format): Boolean =
            old.width != new.width || old.height != new.height || (isBig(new) && !old.initializationDataEquals(new))
    }
}
