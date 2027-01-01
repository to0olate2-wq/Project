package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Repository
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.MAX_SCREENS

// Two to four pictures at once (8.33), moved out of PlayerActivity.kt unchanged (9.1).
// Fields stay in PlayerActivity; these are its own functions, written as extensions.

/** The frame, names, hint and (touch) buttons of two-screen mode, hidden until it's on. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.createDualViews() {
    dualFrame = View(this).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(dp(3), Color.WHITE)
        }
        visibility = View.GONE
        isFocusable = false
    }
    root.addView(dualFrame, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    fun label() = TextView(this).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tvLayout) 15f else 13f)
        typeface = ResourcesCompat.getFont(this@createDualViews, R.font.inter_medium)
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(0xCC111010.toInt())
        }
        setPadding(dp(12), dp(7), dp(12), dp(7))
        visibility = View.GONE
    }
    repeat(MAX_SCREENS) {
        val v = label()
        dualLabels += v
        root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
    }
    dualHint = TextView(this).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tvLayout) 16f else 13f)
        typeface = ResourcesCompat.getFont(this@createDualViews, R.font.inter_medium)
        gravity = Gravity.CENTER
        text = dualHintText()
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(0xE6111010.toInt())
            setStroke(dp(1), 0x26FFFFFF)
        }
        setPadding(dp(22), dp(11), dp(22), dp(11))
        visibility = View.GONE
    }
    root.addView(
        dualHint,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply {
                bottomMargin = dp(if (tvLayout) 28 else 76)
                leftMargin = dp(16)
                rightMargin = dp(16)
            },
    )
    // Touch: which picture is heard, and double-tap for full screen.
    val taps = android.view.GestureDetector(
        this,
        object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                val at = pictureAt(e)
                if (at >= 0 && at != heard) {
                    heard = at
                    dualChanged()
                }
                showDualHint()
                return true
            }

            override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                val at = pictureAt(e)
                if (at >= 0) endDual(keep = at)
                return true
            }
        },
    )
    touchLayer = View(this).apply {
        visibility = View.GONE
        isFocusable = false
        setOnTouchListener { _, e -> taps.onTouchEvent(e) }
    }
    root.addView(touchLayer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    // Phones and tablets: a channel list for the picture being heard, and a clear way out.
    dualBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        val channels = pill("Channels", R.drawable.ic_pl_channels) { openBrowserForDual() }
        addScreenButton = pill("Add", R.drawable.ic_pl_two) { startPickingSecond() }
        val exit = pill("One screen", R.drawable.ic_pl_close) { endDual() }
        for (b in listOf(channels, addScreenButton, exit)) {
            addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply { setMargins(dp(6), 0, dp(6), 0) })
        }
    }
    root.addView(
        dualBar,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = dp(20) },
    )
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.inRect(r: IntArray, e: android.view.MotionEvent): Boolean =
    e.x >= r[0] && e.x < r[2] && e.y >= r[1] && e.y < r[3]

/** "Two screens" (and, once on, "Add a screen"): the channel list opens to pick the next picture's channel. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.startPickingSecond() {
    val ch = queue.getOrNull(index) ?: return
    if (ch.kind != Kind.LIVE || inPip || panes.size >= MAX_SCREENS - 1) return
    playerView.hideController()
    openBrowser()
    if (!browserOpen) return
    pickingSecond = true
    Toast.makeText(
        this,
        if (dual == null) "Pick a channel to watch beside “${ch.name}”" else "Pick a channel for the new screen",
        Toast.LENGTH_LONG,
    ).show()
}

/** (11.7) "Add a match" on the Sports page: the second match opens beside the first as the player comes up. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.takeBeside() {
    val list = repo.playBeside ?: return
    repo.playBeside = null
    if (list.isEmpty()) return
    handler.post {
        val main = queue.getOrNull(index) ?: return@post
        if (isFinishing || isDestroyed || inPip || panes.isNotEmpty() || main.kind != Kind.LIVE || castingTo != null) return@post
        addScreen(list, 0)
    }
}

/** The channels on screen now, main first. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.channelsOnScreen(): List<Channel?> = listOf(queue.getOrNull(index)) + panes.map { it.channel }

/** A channel picked in the list: a new picture (when adding one), or the one being steered. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickForDual(list: List<Channel>, ch: Channel) {
    val at = list.indexOfFirst { it.id == ch.id }
    if (at < 0) return
    val adding = pickingSecond || dual == null
    if (adding) {
        if (channelsOnScreen().any { it?.id == ch.id }) {
            Toast.makeText(this, "That one is already on screen: pick another channel", Toast.LENGTH_SHORT).show()
            return
        }
        closeBrowser()
        addScreen(list, at)
        return
    }
    closeBrowser()
    val steered = heardPane
    if (steered != null) {
        steered.play(list, at)
    } else {
        saveProgress()
        queue = list
        repo.playQueue = list
        index = at
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = false)
    }
    updateDualLabels()
    showDualHint()
}

/** One more picture (two to four screens). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.addScreen(list: List<Channel>, at: Int) {
    if (panes.size >= MAX_SCREENS - 1) return
    val first = panes.isEmpty()
    // One picture's captions over several pictures would only confuse: off with more than one.
    if (first) stopAutoCaptions()
    val d = DualPane(
        this,
        repo.http,
        headersFor = { c -> headersFor(c) },
        preferHls = repo.state.value.settings.preferHls,
        onChange = { updateDualLabels() },
    )
    root.addView(
        d.container,
        root.indexOfChild(playerView) + 1 + panes.size,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
    panes += d
    if (first) {
        heard = 0
        playerView.hideController()
        playerView.useController = false
        bannerView.visibility = View.GONE
        twoButton.visibility = View.GONE
        guideButton.visibility = View.GONE
        updateHopButton()
        updateHandoffButton()
    }
    d.play(list, at)
    dualChanged()
    showDualHint()
    FreezeWatch.note("screens: ${panes.size + 1}")
}

/**
 * Back to one screen. [keep]: the picture that goes full screen (0 = the main one); [replay] =
 * false only tidies up (the player is closing).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.endDual(keep: Int = heard, replay: Boolean = true) {
    if (panes.isEmpty()) return
    val kept = if (keep > 0) panes.getOrNull(keep - 1) else null
    val list = kept?.list
    val at = kept?.index ?: 0
    val keptChannel = kept?.channel
    for (d in panes) {
        d.release()
        root.removeView(d.container)
    }
    panes.clear()
    updatePipParams()
    heard = 0
    handler.removeCallbacks(hideDualHint)
    for (v in listOf(dualFrame, dualHint, touchLayer, dualBar) + dualLabels) v.visibility = View.GONE
    playerView.useController = !inPip
    applyDualVolume()
    applyVideoArea()
    FreezeWatch.note("screens: 1")
    if (!replay) {
        // (11.3) One picture again: its own buttons come back (they waited for the next channel).
        queue.getOrNull(index)?.let {
            twoButton.visibility = if (it.kind == Kind.LIVE && !it.id.startsWith("cu:")) View.VISIBLE else View.GONE
            guideButton.visibility = if (canFixGuide(it)) View.VISIBLE else View.GONE
        }
        updateHopButton()
        updateHandoffButton()
        return
    }
    if (keptChannel != null && list != null) {
        saveProgress()
        rememberPrevious()
        queue = list
        repo.playQueue = list
        index = at
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = true)
    } else {
        queue.getOrNull(index)?.let {
            twoButton.visibility = if (it.kind == Kind.LIVE && !it.id.startsWith("cu:")) View.VISIBLE else View.GONE
            guideButton.visibility = if (canFixGuide(it)) View.VISIBLE else View.GONE
            updateHopButton()
            updateHandoffButton()
            showBanner(it)
        }
    }
    playerView.requestFocus()
}

/** The picture being heard changed (or a screen came or went). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dualChanged() {
    if (heard > panes.size) heard = 0
    applyDualVolume()
    applyVideoArea()
    updateDualLabels()
    updatePipParams()
    if (dualHintReady) dualHint.text = dualHintText()
    addScreenButton?.visibility = if (panes.size < MAX_SCREENS - 1) View.VISIBLE else View.GONE
}

/** Only the picture being heard makes a sound. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applyDualVolume() {
    val mainHeard = heard == 0
    exo?.volume = if (mainHeard) 1f else 0f
    vlc?.setMuted(!mainHeard)
    panes.forEachIndexed { i, d -> d.setHeard(i + 1 == heard) }
}

/** How to use several screens (TV: the remote's keys). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dualHintText(): String {
    val more = panes.size < MAX_SCREENS - 1
    return if (tvLayout) {
        if (panes.size <= 1) {
            "◀ ▶  choose the sound     ▲ ▼  change channel     OK  channel list" + (if (more) "     hold OK  add a screen" else "") + "     BACK  one screen"
        } else {
            "◀ ▶ ▲ ▼  choose the sound     CH+ CH−  change channel     OK  channel list" + (if (more) "     hold OK  add a screen" else "") + "     BACK  one screen"
        }
    } else {
        "Tap a picture for its sound · double-tap for full screen"
    }
}

/** Which picture a touch is on (0 = main), or −1. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pictureAt(e: android.view.MotionEvent): Int {
    for (i in 0..panes.size) if (inRect(rects[i], e)) return i
    return -1
}

/**
 * Two pictures side by side (one above the other on an upright phone); three or four in a
 * 2×2 grid. The heard one is framed.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.layoutDual(w: Int, h: Int) {
    if (w == 0 || h == 0) return
    val gap = dp(if (tvLayout) 16 else 6)
    val none = intArrayOf(0, 0, 0, 0)
    val n = panes.size + 1
    val r = Array(n) { none }
    if (browserOpen) {
        // The list beside (or below) the picture being steered; the others wait out of sight.
        r[heard.coerceIn(0, n - 1)] = if (h > w) {
            intArrayOf(0, 0, w, w * 9 / 16)
        } else {
            val panel = dp(BrowserLayout.panelWidthDp(tvLayout || tablet, browserShowGroups))
            // (10.5) the list is on the left now: the picture on the right of it.
            val l = (panel + dp(if (tvLayout) 24 else 12) + gap).coerceAtMost(w - dp(120))
            fit16x9(l, gap, w - gap, h - gap)
        }
    } else if (n == 2 && h > w) {
        val ph = w * 9 / 16
        val top = ((h - 2 * ph - gap) / 2).coerceAtLeast(0)
        r[0] = intArrayOf(0, top, w, top + ph)
        r[1] = intArrayOf(0, top + ph + gap, w, top + 2 * ph + gap)
    } else if (n == 2) {
        val pw = (w - 3 * gap) / 2
        val ph = pw * 9 / 16
        val top = ((h - ph) / 2).coerceAtLeast(0)
        r[0] = intArrayOf(gap, top, gap + pw, top + ph)
        r[1] = intArrayOf(2 * gap + pw, top, 2 * gap + 2 * pw, top + ph)
    } else if (h > w && n == 3) {
        // An upright phone, three pictures: one above the other, each the full width.
        val ph = w * 9 / 16
        val top = ((h - 3 * ph - 2 * gap) / 2).coerceAtLeast(0)
        for (i in 0 until n) r[i] = intArrayOf(0, top + i * (ph + gap), w, top + i * (ph + gap) + ph)
    } else {
        // A 2×2 grid: main top left, then top right, bottom left, bottom right (kept together
        // in the middle of an upright phone).
        val cw = (w - 3 * gap) / 2
        val ch = if (h > w) cw * 9 / 16 else (h - 3 * gap) / 2
        val top = if (h > w) ((h - 2 * ch - gap) / 2).coerceAtLeast(0) else gap
        for (i in 0 until n) {
            val l = gap + (i % 2) * (cw + gap)
            val t = top + (i / 2) * (ch + gap)
            r[i] = fit16x9(l, t, l + cw, t + ch)
        }
    }
    for (i in 0 until MAX_SCREENS) rects[i] = r.getOrNull(i) ?: none
    for (v in listOfNotNull<View>(playerView, vlcLayout, messageView)) placeIn(v, r[0], w, h)
    panes.forEachIndexed { i, d -> placeIn(d.container, r[i + 1], w, h) }
    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
    vlc?.setScale(0)
    val heardRect = r[heard.coerceIn(0, n - 1)]
    val showing = !browserOpen
    // The frame sits just outside the heard picture.
    val pad = dp(4)
    placeIn(dualFrame, intArrayOf(heardRect[0] - pad, heardRect[1] - pad, heardRect[2] + pad, heardRect[3] + pad), w, h)
    dualFrame.visibility = if (showing) View.VISIBLE else View.GONE
    dualLabels.forEachIndexed { i, label ->
        val rect = r.getOrNull(i) ?: none
        val lp = label.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = rect[0] + dp(10)
        // A picture reaching the bottom of the screen (three or four screens) has its name at its top:
        // the keys' hint (TV) and the buttons (phone) sit along the bottom and covered it.
        if (h - rect[3] < dp(120) && rect[1] > dp(40)) {
            lp.gravity = Gravity.TOP or Gravity.START
            lp.topMargin = rect[1] + dp(10)
            lp.bottomMargin = 0
        } else {
            lp.gravity = Gravity.BOTTOM or Gravity.START
            lp.topMargin = 0
            lp.bottomMargin = (h - rect[3]) + dp(10)
        }
        label.layoutParams = lp
        label.maxWidth = (rect[2] - rect[0] - dp(20)).coerceAtLeast(dp(80))
        label.visibility = if (showing && rect[2] > rect[0]) View.VISIBLE else View.GONE
    }
    touchLayer.visibility = if (showing && !tvLayout) View.VISIBLE else View.GONE
    dualBar.visibility = if (showing && !tvLayout) View.VISIBLE else View.GONE
}

/** A view filling [r] (left, top, right, bottom) of a [w]×[h] screen; an empty [r] hides it. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.placeIn(v: View, r: IntArray, w: Int, h: Int) {
    val lp = v.layoutParams as? FrameLayout.LayoutParams ?: return
    val m = if (r[2] <= r[0] || r[3] <= r[1]) intArrayOf(w, h, 0, 0) else intArrayOf(r[0], r[1], w - r[2], h - r[3])
    if (lp.leftMargin != m[0] || lp.topMargin != m[1] || lp.rightMargin != m[2] || lp.bottomMargin != m[3]) {
        lp.setMargins(m[0], m[1], m[2], m[3])
        v.layoutParams = lp
    }
}

/** The largest 16:9 area centred in the given box. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fit16x9(l: Int, t: Int, r: Int, b: Int): IntArray {
    val bw = (r - l).coerceAtLeast(1)
    val bh = (b - t).coerceAtLeast(1)
    return if (bw * 9 <= bh * 16) {
        val hh = bw * 9 / 16
        intArrayOf(l, t + (bh - hh) / 2, r, t + (bh - hh) / 2 + hh)
    } else {
        val ww = bh * 16 / 9
        intArrayOf(l + (bw - ww) / 2, t, l + (bw - ww) / 2 + ww, b)
    }
}

/** The next or previous channel in the picture being steered. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dualZap(delta: Int) {
    if (dual == null) return
    val steered = heardPane
    if (steered != null) {
        steered.zap(delta)
    } else {
        if (queue.size < 2) return
        saveProgress()
        rememberPrevious()
        index = (index + delta).mod(queue.size)
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = false)
    }
    updateDualLabels()
    showDualHint()
}

/** The channel list, for the picture being steered. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openBrowserForDual() {
    if (dual == null) return
    openBrowser(heardPane?.channel)
}

/** Each picture's channel and what's on, the heard one marked. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateDualLabels() {
    if (dual == null || dualLabels.isEmpty()) return
    val now = System.currentTimeMillis()
    val epg = repo.epg.value
    fun line(ch: Channel?, isHeard: Boolean): String {
        if (ch == null) return ""
        val on = epg[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title
        return (if (isHeard) "🔊  " else "") + ch.name + (on?.let { "  ·  $it" } ?: "")
    }
    val shown = channelsOnScreen()
    dualLabels.forEachIndexed { i, label ->
        label.text = line(shown.getOrNull(i), i == heard)
        label.alpha = if (i == heard) 1f else 0.75f
    }
}

/** How to use several screens, for a few seconds. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showDualHint() {
    if (dual == null || browserOpen) return
    dualHint.visibility = View.VISIBLE
    handler.removeCallbacks(hideDualHint)
    handler.postDelayed(hideDualHint, 5_000)
}

/** User agent and referrer for a channel (its own, the playlist's, or the app's). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.headersFor(c: Channel): Pair<String, String> =
    c.userAgent.ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }.ifBlank { Repository.DEFAULT_UA } to c.referrer
