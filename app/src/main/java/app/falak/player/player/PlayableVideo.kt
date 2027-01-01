package app.falak.player.player

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import app.falak.player.record.Hls

/**
 * (11.0, the owner's box: a channel with several qualities was full of green lines through the live buffer, fine played
 * directly) which of a channel's qualities this device can really show. Played directly, ExoPlayer asks the device; the
 * buffer took the best one there was. Now it asks too.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
object PlayableVideo {
    /**
     * HiSilicon's video chips (Formuler Z11 and others): they say yes to more than they can do and don't take well to
     * one decoder being used for another picture size (see [FreshDecoder]).
     */
    val hisilicon: Boolean by lazy {
        // (The device check's bench build on the Android 11 TV emulator plays as such a box, so [FreshDecoder] is seen working.)
        if (app.falak.player.BuildConfig.BUILD_TYPE == "bench" && android.os.Build.VERSION.SDK_INT == 30) return@lazy true
        runCatching {
            MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_H264, false, false).any { it.name.contains("hisi", ignoreCase = true) }
        }.getOrDefault(false)
    }

    /**
     * (12.6) Boxes that get a new decoder for another picture size and for each 4K stream ([FreshDecoder]): HiSilicon's and
     * Realtek's. The owner's Formuler Z11 Pro MAX is the second (its 11.2 report names the decoder; 11.0 took it for the
     * first by a name in the system, so nothing of 11.0 ever ran on it and it went on crashing after a 4K channel).
     */
    val freshDecoder: Boolean by lazy {
        hisilicon || runCatching {
            (MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_H264, false, false) + MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_H265, false, false))
                .any { needsFresh(it.name) }
        }.getOrDefault(false)
    }

    /** By the decoder's own name ("OMX.realtek.video.decoder", "c2.rtk.avc.decoder", "OMX.hisi.video.decoder.avc"). */
    internal fun needsFresh(decoder: String): Boolean {
        val n = decoder.lowercase(java.util.Locale.ROOT)
        return "hisi" in n || "realtek" in n || ".rtk" in n || ".rtd" in n
    }

    /** The screen's longer side in pixels as it is set now (0: not known). */
    fun screenLong(context: Context): Int =
        runCatching { Util.getCurrentDisplayModeSize(context).let { maxOf(it.x, it.y) } }.getOrDefault(0)

    internal fun canPlay(context: Context, v: Hls.Variant): Boolean {
        if (hisilicon && tooMuchForHisilicon(v.codecs, v.width, v.height, v.fps)) return false
        val codec = videoCodec(v.codecs)
        if (codec == null && v.width <= 0) return true // nothing said: as before
        return runCatching {
            var mime = codec?.let { MimeTypes.getMediaMimeType(it) } ?: MimeTypes.VIDEO_H264
            var codecs = codec
            // Dolby Vision goes to the HEVC decoder where there is none of its own (DolbyVision, 8.53).
            if (mime == MimeTypes.VIDEO_DOLBY_VISION && MediaCodecUtil.getDecoderInfos(mime, false, false).isEmpty()) {
                mime = MimeTypes.VIDEO_H265
                codecs = null
            }
            val format = Format.Builder()
                .setSampleMimeType(mime)
                .setCodecs(codecs)
                .setWidth(v.width.takeIf { it > 0 } ?: Format.NO_VALUE)
                .setHeight(v.height.takeIf { it > 0 } ?: Format.NO_VALUE)
                .setFrameRate(v.fps.takeIf { it > 0f } ?: Format.NO_VALUE.toFloat())
                .build()
            MediaCodecUtil.getDecoderInfos(mime, false, false).any { it.isFormatSupported(context, format) }
        }.getOrDefault(true)
    }

    /** The video's part of an HLS CODECS value ("avc1.640028,mp4a.40.2"), or null. */
    fun videoCodec(codecs: String?): String? =
        codecs?.split(',')?.map { it.trim() }?.firstOrNull { MimeTypes.isVideo(MimeTypes.getMediaMimeType(it)) }

    /** H.264 bigger than 1080p at more than 30 pictures a second (its decoder does 4K at 60 only for H.265 and VP9). */
    fun tooMuchForHisilicon(codecs: String?, width: Int, height: Int, fps: Float): Boolean {
        if (maxOf(width, height) <= 1920 && minOf(width, height) <= 1088) return false
        if (maxOf(width, height) > 4096) return true
        val codec = videoCodec(codecs)
        if (codec != null && !codec.startsWith("avc")) return false
        val level = avcLevel(codec)
        return when {
            fps > 0f -> fps > 31f
            level > 0 -> level > 51 // 5.2 is for 4K at 60
            else -> true // nothing says it is slow enough; a smaller quality is in the list
        }
    }

    /** 40 for "avc1.640028", 0 when it isn't said. */
    fun avcLevel(codec: String?): Int =
        codec?.takeIf { it.startsWith("avc") }?.substringAfter('.', "")?.takeIf { it.length == 6 }?.takeLast(2)?.toIntOrNull(16) ?: 0
}
