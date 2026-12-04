package app.falak.player.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import java.util.Locale
import kotlin.math.abs

/**
 * (8.72) Subtitle timing: subtitles shown earlier or later than the film says, for a file whose subtitles are out
 * of step. ExoPlayer: the subtitle renderer is told a moved position ([Delayed]), so it shows each line that much
 * later (+) or earlier (−); VLC has its own (`setSpuDelay`). Kept per title for as long as the app is open.
 */
object SubtitleTiming {

    /** What the subtitles are moved by, read on ExoPlayer's playback thread. + = later. */
    class Offset {
        @Volatile var us: Long = 0L
    }

    @OptIn(UnstableApi::class)
    class Delayed(renderer: Renderer, private val offset: Offset) : ForwardingRenderer(renderer) {
        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            super.render(positionUs - offset.us, elapsedRealtimeUs)
        }
    }

    const val LIMIT_MS = 60_000

    fun clamp(ms: Int) = ms.coerceIn(-LIMIT_MS, LIMIT_MS)

    /** "+0.5 s", "−1.2 s", "0.0 s". */
    fun label(ms: Int): String {
        val s = String.format(Locale.US, "%.1f s", abs(ms) / 1000.0)
        return when {
            ms > 0 -> "+$s"
            ms < 0 -> "−$s"
            else -> s
        }
    }

    /** Titles' timings this run (title id → ms): a film's subtitles stay moved when it's opened again. */
    private val kept = HashMap<String, Int>()

    fun keptFor(id: String): Int = synchronized(kept) { kept[id] ?: 0 }

    fun keep(id: String, ms: Int) {
        synchronized(kept) { if (ms == 0) kept.remove(id) else kept[id] = ms }
    }
}
