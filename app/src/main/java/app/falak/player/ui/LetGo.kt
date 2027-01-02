package app.falak.player.ui

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.util.Collections
import java.util.WeakHashMap

/**
 * (12.6, the owner: "it hangs again and again") A picture stops without the screen waiting for its decoder.
 *
 * ExoPlayer stops on a thread of its own, but taking its surface away, or releasing it, makes the main thread wait until that
 * thread answers. Asked while the decoder is closing (0.3 to 0.7 s on a TV box) the whole app stood still that long: at every
 * Back from a channel, and each time a small picture went as the remote moved on. An emulator's decoder closes at once, so
 * it never showed there (tools/device/slowbox.py gives it a box's).
 *
 * So: the surface first, while the decoder still answers, then "stop"; and the player is taken apart once there is nothing
 * left to wait for. Main thread only.
 */
@OptIn(UnstableApi::class)
internal object LetGo {
    private val main = Handler(Looper.getMainLooper())
    private val off = Collections.newSetFromMap(WeakHashMap<Player, Boolean>())

    /** By then the decoder has long closed. */
    private const val LATER_MS = 2_500L

    fun stop(p: Player) {
        if (p is ExoPlayer && p !in off) {
            off += p
            p.clearVideoSurface()
        }
        p.stop()
    }

    /** [p] plays again in [view] (its surface was taken away by [stop]). */
    fun show(p: Player, view: PlayerView?) {
        if (!off.remove(p) || view == null) return
        view.player = null
        view.player = p
    }

    /** Stopped now, released a little later. Nothing may use it any more. */
    fun release(p: ExoPlayer) {
        stop(p)
        main.postDelayed({ runCatching { p.release() } }, LATER_MS)
    }
}
