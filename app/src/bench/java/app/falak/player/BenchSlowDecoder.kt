package app.falak.player

import android.os.SystemClock
import android.view.Surface
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter

/**
 * (12.6) The device check's build: a TV box's video decoder takes its time to open, close and change its surface; the
 * emulator's doesn't, so nothing that waits for it on the main thread ever showed there. With these waits added,
 * BenchHot says where the app stands still for the decoder (tools/device/slowbox.py).
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
object BenchSlowDecoder {
    private const val OPEN_MS = 400L
    private const val CLOSE_MS = 600L
    private const val SURFACE_MS = 150L

    fun start() {
        app.falak.player.ui.ExoBuild.decoders = { own ->
            object : MediaCodecAdapter.Factory {
                override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
                    if (configuration.format.sampleMimeType?.startsWith("video/") != true) return own.createAdapter(configuration)
                    SystemClock.sleep(OPEN_MS)
                    return Slow(own.createAdapter(configuration))
                }
            }
        }
    }

    private class Slow(private val own: MediaCodecAdapter) : MediaCodecAdapter by own {
        override fun release() {
            SystemClock.sleep(CLOSE_MS)
            own.release()
        }

        override fun setOutputSurface(surface: Surface) {
            SystemClock.sleep(SURFACE_MS)
            own.setOutputSurface(surface)
        }
    }
}
