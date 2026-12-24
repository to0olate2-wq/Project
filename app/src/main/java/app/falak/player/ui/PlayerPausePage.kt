package app.falak.player.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.R
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.repo


/** Paused (by you): the page comes after a little while; playing again: it goes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pauseChanged() {
    handler.removeCallbacks(pauseCheck)
    val p = player ?: return
    // (A live channel stopped by the timer is idle, still "to play": that is not carrying on.)
    if (p.playWhenReady && p.playbackState != Player.STATE_IDLE) carriedOn()
    if (p.playWhenReady || FREEZE_OFF) {
        hidePausePage()
        return
    }
    if (inPip || dual != null || castingTo != null) return
    handler.postDelayed(pauseCheck, 1_000)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hidePausePage() {
    val page = pausePage ?: return
    if (page.visibility != View.VISIBLE) return
    page.animate().cancel()
    page.visibility = View.GONE
    fitLoadingToControls()
    // Still paused: the page comes back after another quiet while.
    handler.removeCallbacks(pauseCheck)
    if (player?.playWhenReady == false) handler.postDelayed(pauseCheck, 1_000)
}

/**
 * A film or episode: its name, episode, year · length · rating, story and cast over the paused picture (no
 * buttons: OK carries on). A live channel: the programme's page, with Resume / From the start (when the
 * provider keeps it) / Back to live (when watching behind live).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showPausePage() {
    val ch = queue.getOrNull(index) ?: return
    val page = pausePage ?: FrameLayout(this).apply {
        background = android.graphics.drawable.LayerDrawable(arrayOf(
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xD9080706.toInt(), 0x66080706, 0x00080706)),
            GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xCC080706.toInt(), 0x00080706)),
        ))
        isClickable = true
        setOnClickListener { hidePausePage(); playerView.showController() }
        root.addView(this, root.indexOfChild(playerView) + 1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        pausePage = this
    }
    page.removeAllViews()
    playerView.hideController()
    val now = System.currentTimeMillis()
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun text(t: String, sp: Float, color: Int, font: Int = R.font.inter_medium, lines: Int = 1) = TextView(this).apply {
        text = t
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tvLayout) sp else sp * 0.62f)
        typeface = ResourcesCompat.getFont(this@showPausePage, font)
        maxLines = lines
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(dp(6).toFloat(), 0f, 0f, 0x99000000.toInt())
    }
    fun gap(d: Int) = android.widget.Space(this).also { col.addView(it, LinearLayout.LayoutParams(1, dp(if (tvLayout) d else d * 2 / 3))) }
    val buttons = ArrayList<TextView>()
    if (live) {
        val programs = repo.epg.value[ch.epgKey]
        val cur = Epg.current(programs, now)
        val next = Epg.next(programs, now)
        col.addView(text("❚❚  PAUSED  ·  ${index + 1}  ·  ${ch.name.uppercase()}", 18f, accentInt, R.font.inter_semibold))
        cur?.let { col.addView(text("${time(it.start)} – ${time(it.stop)}  ·  ${((it.stop - now) / 60_000).coerceAtLeast(0)} min left", 18f, 0xFFA59D92.toInt())) }
        gap(18)
        col.addView(text(cur?.shownTitle ?: ch.name, 52f, Color.WHITE, R.font.lora_bold, 2))
        cur?.desc?.takeIf { it.isNotBlank() }?.let {
            gap(12)
            col.addView(text(it, 20f, 0xFFB9B1A6.toInt(), lines = 3))
        }
        next?.let {
            gap(16)
            col.addView(text("Next  ·  ${time(it.start)}   ${it.title}", 19f, 0xFFC9C1B6.toInt()))
        }
        buttons += pauseButton("Resume", R.drawable.exo_styled_controls_play) { hidePausePage(); player?.play() }
        if (cur != null && app.falak.player.data.Catchup.canReplay(ch, cur, now)) {
            buttons += pauseButton("From the start", R.drawable.ic_pl_restart) {
                hidePausePage()
                startOverOffer = ch to cur
                startOver()
            }
        }
        if (shift != null) buttons += pauseButton("Back to live", R.drawable.ic_pl_live) { hidePausePage(); shiftToLive(); player?.play() }
    } else {
        col.addView(text(ch.name, 60f, Color.WHITE, R.font.lora_bold, 2))
        if (ch.kind == Kind.SERIES) episodeLabel(ch).takeIf { it.isNotBlank() }?.let {
            gap(24)
            col.addView(text(it, 24f, Color.WHITE, R.font.inter_semibold))
        }
        val d = pauseDetails?.takeIf { pauseDetailsFor == ch.id }
        val dur = (player ?: playerView.player)?.duration?.takeIf { it > 0 && it != C.TIME_UNSET }
        val meta = listOfNotNull(
            (d?.year ?: "").takeIf { it.isNotBlank() },
            dur?.let { lengthWords(it) },
            (d?.rating ?: ch.rating).takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" },
        ).joinToString("  ·  ")
        if (meta.isNotEmpty()) {
            gap(6)
            col.addView(text(meta, 19f, 0xFFA59D92.toInt()))
        }
        d?.plot?.takeIf { it.isNotBlank() }?.let {
            gap(14)
            col.addView(text(it, 20f, 0xFFB9B1A6.toInt(), lines = 3))
        }
        val cast = d?.cast.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(5)
        if (cast.isNotEmpty()) {
            gap(26)
            col.addView(text("Cast", 19f, Color.WHITE, R.font.inter_semibold))
            gap(10)
            col.addView(LinearLayout(this).apply {
                for (n in cast) addView(text(n, 18f, Color.WHITE).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(100).toFloat()
                        setColor(0x660D0C0B)
                        setStroke(dp(1), 0x33F3EEE6)
                    }
                    setPadding(dp(if (tvLayout) 16 else 10), dp(if (tvLayout) 7 else 4), dp(if (tvLayout) 16 else 10), dp(if (tvLayout) 7 else 4))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
            })
        }
        // A provider's film: its story and cast, asked once (the film's page asks the same).
        if (d == null && !FREEZE_OFF && ch.kind == Kind.MOVIE && ch.id.startsWith("m") && pauseDetailsFor != ch.id) {
            pauseDetailsFor = ch.id
            pauseDetails = null // (11.3) the film's before: never shown for this one
            val pl = repo.currentPlaylist
            if (pl != null) lifecycleScope.launch {
                val got = runCatching { repo.loadVodInfo(pl, ch.id.removePrefix("m")) }.getOrNull()
                if (pauseDetailsFor != ch.id) return@launch
                pauseDetails = got
                if (pausePage?.visibility == View.VISIBLE && queue.getOrNull(index)?.id == ch.id && pauseDetails != null) showPausePage()
            }
        }
    }
    if (buttons.isNotEmpty()) {
        gap(30)
        col.addView(LinearLayout(this).apply {
            for (b in buttons) addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(if (tvLayout) 48 else 40)).apply { marginEnd = dp(12) })
        })
    }
    pauseButtons = buttons
    pauseAt = 0
    markPauseButtons()
    page.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START).apply {
        val side = dp(if (tvLayout) 48 else 24)
        setMargins(side, dp(if (tvLayout) 80 else 40), (root.width * 0.42f).toInt().coerceAtLeast(side), dp(if (tvLayout) 60 else 30))
    })
    // The clock pill stays at the top right.
    val clock = TextView(this).apply {
        text = clockPill.text
        setTextColor(Color.WHITE)
        textSize = clockPill.textSize / resources.displayMetrics.scaledDensity
        typeface = clockPill.typeface
        background = clockPill.background?.constantState?.newDrawable()?.mutate()
        setPadding(clockPill.paddingLeft, clockPill.paddingTop, clockPill.paddingRight, clockPill.paddingBottom)
    }
    page.addView(clock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
        setMargins(0, dp(if (tvLayout) 28 else 12), dp(if (tvLayout) 48 else 16), 0)
    })
    if (page.visibility != View.VISIBLE) {
        page.alpha = 0f
        page.visibility = View.VISIBLE
        fitLoadingToControls()
        page.animate().alpha(1f).setDuration(220).start()
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pauseButton(label: String, icon: Int, action: () -> Unit) = TextView(this).apply {
    text = label
    tag = action
    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tvLayout) 17f else 14f)
    typeface = ResourcesCompat.getFont(this@pauseButton, R.font.inter_semibold)
    gravity = Gravity.CENTER
    setSingleLine()
    val size = dp(if (tvLayout) 20 else 16)
    ResourcesCompat.getDrawable(resources, icon, theme)?.mutate()?.let {
        it.setBounds(0, 0, size, size)
        setCompoundDrawablesRelative(it, null, null, null)
    }
    compoundDrawablePadding = dp(10)
    setPadding(dp(22), 0, dp(24), 0)
    isClickable = true
    setOnClickListener { action() }
}

/** The button the remote is on: white with dark writing; the others see-through. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.markPauseButtons() {
    for ((i, b) in pauseButtons.withIndex()) {
        val on = i == pauseAt
        b.background = GradientDrawable().apply {
            cornerRadius = dp(100).toFloat()
            setColor(if (on) 0xFFF3EEE6.toInt() else 0x33F3EEE6)
            setStroke(dp(1), if (on) 0xFFF3EEE6.toInt() else 0x40F3EEE6)
        }
        val c = if (on) 0xFF151312.toInt() else Color.WHITE
        b.setTextColor(c)
        b.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(c)
    }
}

/** The remote while the paused page is up: ◀ ▶ choose, OK does it; any other key brings the controls back. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pauseKeys(event: KeyEvent): Boolean {
    val page = pausePage ?: return false
    if (page.visibility != View.VISIBLE) return false
    val code = event.keyCode
    // (11.3) The volume keeps working, and the page stays.
    if (KeyActions.isVolume(code)) return false
    if (code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
        hidePausePage()
        return false
    }
    if (event.action != KeyEvent.ACTION_DOWN) return true
    when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT -> if (pauseButtons.isNotEmpty()) { pauseAt = (pauseAt - 1).coerceAtLeast(0); markPauseButtons() }
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (pauseButtons.isNotEmpty()) { pauseAt = (pauseAt + 1).coerceAtMost(pauseButtons.size - 1); markPauseButtons() }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
            @Suppress("UNCHECKED_CAST")
            val act = pauseButtons.getOrNull(pauseAt)?.tag as? () -> Unit
            if (act != null) act() else { hidePausePage(); player?.play() }
            swallowUpKey = code // (11.3) letting go of OK doesn't bring the controls up
        }
        else -> {
            hidePausePage()
            playerView.showController()
        }
    }
    lastTouchMs = android.os.SystemClock.elapsedRealtime()
    return true
}
