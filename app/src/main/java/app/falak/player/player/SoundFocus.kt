package app.falak.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** (11.3) What to do when another app takes the sound and gives it back. No Android here (FocusRuleTest). */
class FocusRule {
    /** Paused by a short loss (a call, a voice message): it plays on when the sound comes back. */
    private var waiting = false

    /** Another app took the sound, [short] for a moment only, while this was [playing] or not. True: pause now. */
    fun lost(playing: Boolean, short: Boolean): Boolean {
        if (!playing) {
            if (!short) waiting = false
            return false
        }
        waiting = short
        return true
    }

    /** The sound came back. True: play on. */
    fun back(): Boolean = waiting.also { waiting = false }

    /** Play or Pause was pressed (or the headphones came out): nothing starts by itself after that. */
    fun chosen() {
        waiting = false
    }
}

/**
 * (11.3) VLC's side of what ExoPlayer does by itself: asks Android for the sound while it plays, pauses for a call
 * or another app's sound (playing on after a short one), and pauses when the headphones come out. Main thread only.
 */
internal class SoundFocus(
    context: Context,
    private val isPlaying: () -> Boolean,
    private val pause: () -> Unit,
    private val resume: () -> Unit,
) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val rule = FocusRule()
    private var held = false
    private var request: AudioFocusRequest? = null
    private var listening = false

    private val onChange = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                held = false
                if (rule.lost(isPlaying(), short = false)) pause()
            }
            // (Asked to be quieter only: Android lowers the sound itself.)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (rule.lost(isPlaying(), short = true)) pause()
            AudioManager.AUDIOFOCUS_GAIN -> {
                held = true
                if (rule.back()) resume()
            }
        }
    }

    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            rule.chosen()
            if (isPlaying()) pause()
        }
    }

    /** It starts playing, or plays on. */
    fun take() {
        rule.chosen()
        if (!listening) {
            listening = runCatching {
                ContextCompat.registerReceiver(
                    app, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }.isSuccess
        }
        if (held) return
        val a = audio ?: return
        // (Refused, or a box without this: it plays all the same.)
        held = runCatching { ask(a) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun ask(a: AudioManager): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return a.requestAudioFocus(onChange, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        val r = request ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setOnAudioFocusChangeListener(onChange, Handler(Looper.getMainLooper()))
            .build()
            .also { request = it }
        return a.requestAudioFocus(r)
    }

    /** Paused by hand: a call that ends doesn't start it again. */
    fun chosen() = rule.chosen()

    /** Stopped, silent or closed: the sound is free for other apps. */
    @Suppress("DEPRECATION")
    fun drop() {
        rule.chosen()
        if (listening) {
            listening = false
            runCatching { app.unregisterReceiver(unplugged) }
        }
        held = false
        val a = audio ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                request?.let { a.abandonAudioFocusRequest(it) }
            } else {
                a.abandonAudioFocus(onChange)
            }
        }
    }
}
