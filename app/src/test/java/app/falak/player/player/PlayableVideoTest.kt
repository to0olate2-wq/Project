package app.falak.player.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayableVideoTest {
    private fun tooMuch(codecs: String?, w: Int, h: Int, fps: Float) = PlayableVideo.tooMuchForHisilicon(codecs, w, h, fps)

    @Test
    fun whatHisiliconCantDo() {
        assertFalse(tooMuch("avc1.64002a,mp4a.40.2", 1920, 1080, 50f))
        assertFalse(tooMuch(null, 1920, 1088, 0f))
        // 4K H.264: at 25 or 30 pictures a second only.
        assertFalse(tooMuch("avc1.640033", 3840, 2160, 25f))
        assertFalse(tooMuch("avc1.640033", 3840, 2160, 29.97f))
        assertTrue(tooMuch("avc1.640033", 3840, 2160, 50f))
        assertFalse(tooMuch("avc1.640033", 3840, 2160, 0f))
        assertTrue(tooMuch("avc1.640034", 3840, 2160, 0f))
        // 4K H.265 at 50 is what it is made for.
        assertFalse(tooMuch("hvc1.2.4.L153.B0", 3840, 2160, 50f))
        assertTrue(tooMuch("hvc1.2.4.L180.B0", 7680, 4320, 50f))
    }

    private fun f(w: Int, h: Int, data: Byte = 1) = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264)
        .setWidth(w).setHeight(h).setInitializationData(listOf(byteArrayOf(data))).build()

    @Test
    fun aNewDecoderForAnotherSizeOrAnother4K() {
        assertTrue(FreshDecoder.needsNew(f(3840, 2160), f(1920, 1080)))
        assertTrue(FreshDecoder.needsNew(f(1920, 1080), f(3840, 2160)))
        assertTrue(FreshDecoder.needsNew(f(3840, 2160, 1), f(3840, 2160, 2)))
        assertFalse(FreshDecoder.needsNew(f(3840, 2160), f(3840, 2160)))
        // Channels of the same ordinary size go on as before.
        assertFalse(FreshDecoder.needsNew(f(1920, 1080, 1), f(1920, 1080, 2)))
        assertEquals(250L, FreshDecoder.REST_MS)
    }

    /** (12.6) The owner's box is a Realtek one: 11.0's new decoder for each size never ran there. */
    @Test
    fun boxesThatGetANewDecoderForEachSize() {
        for (n in listOf("OMX.realtek.video.decoder", "OMX.realtek.video.dec", "c2.rtk.avc.decoder", "OMX.hisi.video.decoder.avc")) assertTrue(n, PlayableVideo.needsFresh(n))
        for (n in listOf("OMX.google.h264.decoder", "c2.android.avc.decoder", "OMX.qcom.video.decoder.avc", "OMX.amlogic.avc.decoder.awesome", "OMX.MTK.VIDEO.DECODER.AVC", "OMX.Exynos.avc.dec")) assertFalse(n, PlayableVideo.needsFresh(n))
    }
}
