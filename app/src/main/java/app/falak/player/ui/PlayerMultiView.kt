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
import app.falak.player.data.mine
import app.falak.player.player.ScreenLayouts
import app.falak.player.player.ScreenSet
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
        background = glassBox(8)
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
        background = glassBox(22)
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

            // (12.4) The small picture follows the finger, and stays in the corner it is let go nearest to.
            override fun onScroll(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                val from = e1 ?: return false
                if (!smallOn || e2.pointerCount > 1) return false
                val home = ScreenLayouts.small(root.width, root.height, smallCorner, smallSide(), smallEdge())
                if (smallDragged == null && !inRect(home, from)) return false
                val w = home[2] - home[0]
                val h = home[3] - home[1]
                val l = (home[0] + e2.x - from.x).toInt().coerceIn(0, (root.width - w).coerceAtLeast(0))
                val t = (home[1] + e2.y - from.y).toInt().coerceIn(0, (root.height - h).coerceAtLeast(0))
                smallDragged = intArrayOf(l, t, l + w, t + h)
                applyVideoArea()
                return true
            }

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
                // (12.4) The small one comes to the front; the full one goes back to one screen.
                if (at >= 0 && (smallOn || oneBigOn) && at != bigAt) makeBig(at) else if (at >= 0) endDual(keep = at)
                return true
            }
        },
    )
    touchLayer = View(this).apply {
        visibility = View.GONE
        isFocusable = false
        setOnTouchListener { _, e ->
            val up = e.actionMasked == android.view.MotionEvent.ACTION_UP || e.actionMasked == android.view.MotionEvent.ACTION_CANCEL
            taps.onTouchEvent(e).also { if (up) dropSmall() }
        }
    }
    root.addView(touchLayer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    // Phones and tablets: a channel list for the picture being heard, and a clear way out.
    dualBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        val channels = pill("Channels", R.drawable.ic_pl_channels) { openBrowserForDual() }
        addScreenButton = pill("Add", R.drawable.ic_pl_two) { startPickingSecond() }
        val layout = pill("Layout", R.drawable.ic_pl_corner) { showScreenLayouts(fromScreens = false) }
        val exit = pill("One screen", R.drawable.ic_pl_close) { endDual() }
        for (b in listOf(channels, layout, addScreenButton, exit)) {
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
        repo.streams,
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
        bigAt = 0
        if (!layoutsTaken) takeScreenLayouts()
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
    FreezeWatch.note("screens: ${panes.size + 1} ${if (panes.size == 1) twoLayout else moreLayout}")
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
    bigAt = 0
    lastSmall = -1
    smallDragged = null
    dualTold = false
    layoutsTaken = false
    stackPictures()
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
        updateRecordButton()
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
            updateRecordButton() // (12.4: it stayed away until the next channel)
            showBanner(it)
        }
    }
    playerView.requestFocus()
}

/** The picture being heard changed (or a screen came or went). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dualChanged() {
    if (heard > panes.size) heard = 0
    if (bigAt > panes.size) bigAt = 0
    if (heard != bigAt) lastSmall = heard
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
            "◀ ▶  choose the sound     ▲ ▼  change channel     OK  screens     BACK  one screen"
        } else {
            "◀ ▶ ▲ ▼  choose the sound     CH+ CH−  change channel     OK  screens" + (if (more) "     hold OK  add a screen" else "") + "     BACK  one screen"
        }
    } else if (smallOn) {
        "Drag the small picture to any corner · double-tap it to make it the big one"
    } else {
        "Tap a picture for its sound · double-tap for full screen"
    }
}

/** Which picture a touch is on (0 = main), or −1. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pictureAt(e: android.view.MotionEvent): Int {
    // (The small one lies over the big one.)
    if (smallOn && inRect(rects[1 - bigAt], e)) return 1 - bigAt
    for (i in 0..panes.size) if (inRect(rects[i], e)) return i
    return -1
}

/**
 * Two pictures side by side (one above the other on an upright phone) or, since 12.4, one full with the other small in
 * its corner; three or four in a 2×2 grid, or one big with the others beside it ([ScreenLayouts]). The heard one is framed.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.layoutDual(w: Int, h: Int) {
    if (w == 0 || h == 0) return
    // VLC's picture can't be put over another one: with it the main one is the big one.
    if (vlc != null && smallOn) bigAt = 0
    stackPictures()
    val over = smallOn
    // The panel on the right covers that side: the small one waits on the other.
    val corner = if (drawerShown && ScreenLayouts.atRight(smallCorner)) ScreenLayouts.mirrored(smallCorner) else smallCorner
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
    } else if (over) {
        r[bigAt] = intArrayOf(0, 0, w, h)
        r[1 - bigAt] = smallDragged ?: ScreenLayouts.small(w, h, corner, smallSide(), smallEdge())
    } else if (oneBigOn) {
        ScreenLayouts.oneBig(n, bigAt, w, h, gap).copyInto(r)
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
    // (The full one in the size picked for the channel, as on its own.)
    val own = over && bigAt == 0
    playerView.resizeMode = if (own) resizeModes[aspect] else AspectRatioFrameLayout.RESIZE_MODE_FIT
    vlc?.setScale(if (own) aspect else 0)
    val heardRect = r[heard.coerceIn(0, n - 1)]
    val showing = !browserOpen
    // The frame sits just outside the heard picture.
    // (One full: the small one always has its edge, a bright one when it is heard; a frame round the screen says nothing.)
    val smallHeard = over && heard != bigAt
    val framed = if (over) r[1 - bigAt] else heardRect
    val pad = dp(if (over && !smallHeard) 1 else 4)
    (dualFrame.background as? GradientDrawable)?.setStroke(dp(if (over && !smallHeard) 1 else 3), if (over && !smallHeard) 0x66FFFFFF else Color.WHITE)
    placeIn(dualFrame, intArrayOf(framed[0] - pad, framed[1] - pad, framed[2] + pad, framed[3] + pad), w, h)
    // (Nor through the panel's glass.)
    dualFrame.visibility = if (showing && !(drawerShown && framed[2] > w - drawer.room)) View.VISIBLE else View.GONE
    dualLabels.forEachIndexed { i, label ->
        val rect = r.getOrNull(i) ?: none
        val lp = label.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = rect[0] + dp(10)
        // A picture reaching the bottom of the screen (three or four screens) has its name at its top:
        // the keys' hint (TV) and the buttons (phone) sit along the bottom and covered it.
        if (h - rect[3] < dp(120) && rect[1] > dp(40) && !(oneBigOn && i != bigAt)) {
            lp.gravity = Gravity.TOP or Gravity.START
            lp.topMargin = rect[1] + dp(10)
            lp.bottomMargin = 0
        } else {
            lp.gravity = Gravity.BOTTOM or Gravity.START
            lp.topMargin = 0
            lp.bottomMargin = (h - rect[3]) + dp(10)
        }
        if (over && i == bigAt) {
            // The full one's name: on the small one's edge of the screen, at the other side (the buttons or keys are opposite).
            val bottom = ScreenLayouts.atBottom(corner)
            val margin = dp(if (tvLayout) 27 else 16) + (h - w * 9 / 16).coerceAtLeast(0) / 2
            lp.gravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or (if (ScreenLayouts.atRight(corner)) Gravity.START else Gravity.END)
            lp.leftMargin = smallSide()
            lp.rightMargin = smallSide()
            lp.topMargin = margin
            lp.bottomMargin = margin
        } else {
            lp.rightMargin = 0
        }
        label.layoutParams = lp
        label.maxWidth = (if (over && i == bigAt) w - (framed[2] - framed[0]) - 3 * smallSide() else rect[2] - rect[0] - dp(20)).coerceAtLeast(dp(80))
        // Nothing written shows through the panel; over a full picture the names go after a few seconds.
        val covered = drawerShown && ((over && i == bigAt) || rect[2] > w - drawer.room)
        label.visibility = if (showing && rect[2] > rect[0] && !covered && (!over || dualTold || drawerShown)) View.VISIBLE else View.GONE
    }
    touchLayer.visibility = if (showing && !tvLayout) View.VISIBLE else View.GONE
    if (drawerShown) dualHint.visibility = View.GONE
    dualBar.visibility = if (showing && !tvLayout && !drawerShown && (!over || dualTold)) View.VISIBLE else View.GONE
    // The keys and buttons at the edge the small one isn't on.
    val top = over && ScreenLayouts.atBottom(corner)
    for ((v, margin) in listOf(dualHint to dp(if (tvLayout) 28 else 76), dualBar to dp(20))) {
        val lp = v.layoutParams as FrameLayout.LayoutParams
        val gravity = (if (top) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
        if (lp.gravity == gravity) continue
        lp.gravity = gravity
        lp.topMargin = if (top) margin else 0
        lp.bottomMargin = if (top) 0 else margin
        v.layoutParams = lp
    }
}

/** Two screens, one of them full with the other small in its corner. (A phone upright has them one above the other.) */
internal val PlayerActivity.smallOn: Boolean
    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    get() = panes.size == 1 && twoLayout == ScreenLayouts.CORNER && !browserOpen && root.width > root.height

/** Three or four, one of them big. */
internal val PlayerActivity.oneBigOn: Boolean
    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    get() = panes.size >= 2 && moreLayout == ScreenLayouts.BIG && !browserOpen && root.width > root.height

/** How far the small picture is from the screen's side, and from the big picture's top or bottom (TV: the safe area). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.smallSide(): Int = dp(if (tvLayout) 48 else if (tablet) 24 else 16)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.smallEdge(): Int = dp(if (tvLayout) 27 else if (tablet) 24 else 16)

/** The layouts kept on this device. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.takeScreenLayouts() {
    twoLayout = screenSets.two
    moreLayout = screenSets.more
    smallCorner = screenSets.corner
    layoutsTaken = true
}

/**
 * The small picture's own layer over the big one's, and the big one's window first (what is drawn later clears what is
 * under it). Only when it changes: a picture's surface is made again for it.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stackPictures() {
    val over = smallOn
    val mainSmall = over && bigAt != 0
    panes.forEachIndexed { i, d -> d.setOver(over && bigAt != i + 1) }
    if (mainSmall == mainOver) return
    mainOver = mainSmall
    restackedAt = android.os.SystemClock.elapsedRealtime()
    (playerView.videoSurfaceView as? android.view.SurfaceView)?.let { DualPane.putOver(it, mainSmall) }
    panes.firstOrNull()?.container?.let { c ->
        val lp = c.layoutParams
        root.removeView(c)
        root.addView(c, root.indexOfChild(playerView) + if (mainSmall) 0 else 1, lp)
    }
}

/** The picture [at] becomes the big one, and the one heard. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.makeBig(at: Int) {
    if (at == bigAt || at !in 0..panes.size) return
    FreezeWatch.note("screens: picture $at made big")
    if (vlc != null && smallOn) {
        // VLC's picture stays where it is: the two change channels instead.
        val d = panes.first()
        val other = d.list
        val otherAt = d.index
        if (other.isEmpty()) return
        d.play(queue, index)
        playOnMain(other, otherAt)
        heard = 0
    } else {
        bigAt = at
        heard = at
    }
    dualChanged()
    showDualHint()
}

/** [list]'s channel [at] in the main picture. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.playOnMain(list: List<Channel>, at: Int) {
    saveProgress()
    rememberPrevious()
    queue = list
    repo.playQueue = list
    index = at
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = false)
}

/** A finger let the small picture go: it stays in the nearest corner. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.dropSmall() {
    val at = smallDragged ?: return
    smallDragged = null
    smallCorner = ScreenLayouts.nearest((at[0] + at[2]) / 2, (at[1] + at[3]) / 2, root.width, root.height)
    screenSets.corner = smallCorner
    applyVideoArea()
    showDualHint()
}

/** The names and keys have been up long enough. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.endDualHint() {
    dualHint.visibility = View.GONE
    dualTold = false
    if (smallOn) applyVideoArea()
}

// ---- the panel about the screens (12.4) ----

/** What plays in them, for the line under a heading. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.screensLine(): String = channelsOnScreen().mapNotNull { it?.name }.joinToString(" + ")

/** OK with several screens on: everything that can be done with them. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showScreens(focusAt: Int = 0) {
    if (dual == null) return
    val layout = when {
        panes.size >= 2 -> if (moreLayout == ScreenLayouts.BIG) "One big" else "Same size"
        else -> if (twoLayout == ScreenLayouts.CORNER) "Corner" else "Side by side"
    }
    val rows = ArrayList<PlayerDrawer.Row>()
    if (smallOn) rows += PlayerDrawer.Row("Swap the two pictures", icon = R.drawable.ic_pl_swap) { makeBig(1 - bigAt) }
    if (oneBigOn && heard != bigAt) rows += PlayerDrawer.Row("Make this one the big one", icon = R.drawable.ic_pl_swap) { makeBig(heard) }
    rows += PlayerDrawer.Row("Change the channel", icon = R.drawable.ic_pl_channels, more = true) { openBrowserForDual() }
    val layoutAt = rows.size
    rows += PlayerDrawer.Row("Layout", trailing = "$layout  ›", icon = R.drawable.ic_pl_corner, keepOpen = true) { showScreenLayouts(back = layoutAt) }
    rows += PlayerDrawer.Row("") {}
    if (panes.size < MAX_SCREENS - 1) rows += PlayerDrawer.Row("Add a screen", icon = R.drawable.ic_pl_two, more = true) { startPickingSecond() }
    if (setScope() != null) {
        val saveAt = rows.count { it.label.isNotEmpty() }
        rows += PlayerDrawer.Row("Save these screens", icon = R.drawable.ic_pl_save, more = true, keepOpen = true) { showSaveScreens(saveAt) }
    }
    rows += PlayerDrawer.Row("One screen", icon = R.drawable.ic_pl_close) { endDual() }
    openDrawer("Screens", rows, focusAt = focusAt, about = screensLine())
}

/** How they stand: kept for the next time too. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showScreenLayouts(fromScreens: Boolean = true, back: Int = 0, focusAt: Int = -1) {
    if (dual == null) return
    val rows = ArrayList<PlayerDrawer.Row>()
    fun again(at: Int) {
        applyVideoArea()
        showScreenLayouts(fromScreens, back, at)
    }
    if (panes.size >= 2) {
        fun pick(layout: String, at: Int) {
            moreLayout = layout
            screenSets.more = layout
            bigAt = if (layout == ScreenLayouts.BIG) heard else 0
            again(at)
        }
        rows += PlayerDrawer.Row("Same size", checked = moreLayout != ScreenLayouts.BIG, icon = R.drawable.ic_pl_four, keepOpen = true) { pick(ScreenLayouts.GRID, 0) }
        rows += PlayerDrawer.Row(
            "One big", if (root.width > root.height) null else "Turn the screen on its side",
            checked = moreLayout == ScreenLayouts.BIG, icon = R.drawable.ic_pl_one_big, keepOpen = true,
        ) { pick(ScreenLayouts.BIG, 1) }
    } else {
        fun pick(layout: String, at: Int) {
            twoLayout = layout
            screenSets.two = layout
            bigAt = if (layout == ScreenLayouts.CORNER) heard else 0
            again(at)
        }
        rows += PlayerDrawer.Row("Side by side", checked = twoLayout != ScreenLayouts.CORNER, icon = R.drawable.ic_pl_two, keepOpen = true) { pick(ScreenLayouts.SIDE, 0) }
        rows += PlayerDrawer.Row(
            "Corner", if (root.width > root.height) null else "Turn the screen on its side",
            checked = twoLayout == ScreenLayouts.CORNER, icon = R.drawable.ic_pl_corner, keepOpen = true,
        ) { pick(ScreenLayouts.CORNER, 1) }
        if (twoLayout == ScreenLayouts.CORNER) {
            rows += PlayerDrawer.Row("") {}
            listOf("Bottom right", "Bottom left", "Top right", "Top left").forEachIndexed { i, name ->
                rows += PlayerDrawer.Row(name, checked = smallCorner == i, keepOpen = true) {
                    smallCorner = i
                    screenSets.corner = i
                    again(2 + i)
                }
            }
        }
    }
    openDrawer("Layout", rows, back = if (fromScreens) ({ showScreens(back) }) else null, focusAt = focusAt, about = screensLine())
}

/** Whose sets these are: the playlist's, for the profile watching. Null: nothing to save them under. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.setScope(): String? = (playlistHere ?: repo.currentPlaylist)?.let { repo.state.value.mine(it.id) }

/** A name for the set, picked rather than typed (a remote is no keyboard). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.showSaveScreens(back: Int) {
    val scope = setScope() ?: return
    val order = listOf(bigAt) + (0..panes.size).filter { it != bigAt }
    val channels = channelsOnScreen().let { on -> order.mapNotNull { on.getOrNull(it) } }
    if (channels.size < 2) return
    val items = channels.map { ScreenSet.Item(it.id, it.name) }
    val names = listOf(channels.joinToString(" + ") { it.name }) + listOf("Matches", "News", "Films", "Kids", "Morning", "Evening").map { screenSets.freeName(scope, it) }
    val rows = names.map { name ->
        PlayerDrawer.Row(name) {
            val layout = if (channels.size == 2) twoLayout else moreLayout
            screenSets.save(ScreenSet(name, scope, items, layout, smallCorner))
            FreezeWatch.note("screens saved (${items.size})")
            Toast.makeText(this, "Saved: open them from Two screens in the player", Toast.LENGTH_LONG).show()
        }
    }
    openDrawer("Save as", rows, back = { showScreens(back) }, about = "${channels.size} channels")
}

/** A set's channels that are here and may be shown now (a locked or hidden group's aren't). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.channelsOf(set: ScreenSet): List<Channel> {
    val idx = repo.currentIndex
    val shut = repo.excludedGroups
    return set.channels.mapNotNull { item ->
        val ch = idx.byId[item.id]?.takeIf { it.name == item.name } ?: idx.live.firstOrNull { it.name == item.name } ?: idx.byId[item.id]
        ch?.takeIf { it.kind == Kind.LIVE && it.group !in shut }
    }.distinctBy { it.id }
}

/** "Two screens" in the player: the saved sets when there are any, else the channel list straight away as always. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openTwoScreens(focusAt: Int = 1) {
    val sets = setScope()?.let { screenSets.of(it) }.orEmpty().map { it to channelsOf(it) }.filter { it.second.size > 1 }
    if (sets.isEmpty() || dual != null) {
        startPickingSecond()
        return
    }
    val rows = ArrayList<PlayerDrawer.Row>()
    rows += PlayerDrawer.Row("Add a channel", icon = R.drawable.ic_pl_two, more = true) { startPickingSecond() }
    rows += PlayerDrawer.Row("") {}
    for ((set, channels) in sets) {
        rows += PlayerDrawer.Row(
            set.name, channels.joinToString(" + ") { it.name }.takeIf { it != set.name },
            trailing = "${channels.size}", icon = setIcon(set),
        ) { openSet(set, channels) }
    }
    rows += PlayerDrawer.Row("") {}
    val removeAt = rows.count { it.label.isNotEmpty() }
    rows += PlayerDrawer.Row("Remove saved screens", muted = true, more = true, keepOpen = true, icon = R.drawable.ic_pl_remove) { showRemoveSets(sets.map { it.first }, removeAt) }
    openDrawer("Two screens", rows, focusAt = focusAt)
}

private fun setIcon(set: ScreenSet): Int = when (set.layout) {
    ScreenLayouts.CORNER -> R.drawable.ic_pl_corner
    ScreenLayouts.BIG -> R.drawable.ic_pl_one_big
    ScreenLayouts.GRID -> R.drawable.ic_pl_four
    else -> R.drawable.ic_pl_two
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.showRemoveSets(sets: List<ScreenSet>, back: Int) {
    val rows = sets.map { set ->
        PlayerDrawer.Row(set.name, "${set.channels.size} channels", icon = setIcon(set), keepOpen = true) {
            screenSets.remove(set)
            val left = sets - set
            if (left.isEmpty()) drawer.close() else showRemoveSets(left, back - 1)
        }
    }
    openDrawer("Remove which?", rows, back = { openTwoScreens(back) }, about = "The channels themselves stay")
}

/** The set's channels, as they stood when they were saved. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.openSet(set: ScreenSet, channels: List<Channel>) {
    if (dual != null || inPip || channels.size < 2) return
    if (castingTo != null) {
        Toast.makeText(this, "Several screens play on this device only: stop casting first", Toast.LENGTH_LONG).show()
        return
    }
    FreezeWatch.note("saved screens opened (${channels.size})")
    takeScreenLayouts()
    when (set.layout) {
        ScreenLayouts.SIDE, ScreenLayouts.CORNER -> twoLayout = set.layout
        ScreenLayouts.GRID, ScreenLayouts.BIG -> moreLayout = set.layout
    }
    smallCorner = set.corner.coerceIn(0, 3)
    // Each keeps its group's list, so the channel keys go on from it.
    fun inGroup(ch: Channel): Pair<List<Channel>, Int> {
        val group = repo.currentIndex.groupsOf(Kind.LIVE)[ch.group].orEmpty()
        val at = group.indexOfFirst { it.id == ch.id }
        return if (at >= 0) group to at else listOf(ch) to 0
    }
    if (queue.getOrNull(index)?.id != channels[0].id) inGroup(channels[0]).let { (list, at) -> playOnMain(list, at) }
    for (ch in channels.drop(1).take(MAX_SCREENS - 1)) inGroup(ch).let { (list, at) -> addScreen(list, at) }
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

/** From [at] in [list], the next channel that way that isn't in one of the other pictures (12.4: two of them showed the same one). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.nextFree(list: List<Channel>, at: Int, delta: Int): Int {
    val others = channelsOnScreen().filterIndexed { i, _ -> i != heard }.mapNotNullTo(HashSet()) { it?.id }
    var i = at
    repeat(MAX_SCREENS) {
        i = (i + delta).mod(list.size)
        if (list[i].id !in others) return i
    }
    return (at + delta).mod(list.size)
}

/** The next or previous channel in the picture being steered. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dualZap(delta: Int) {
    if (dual == null) return
    val steered = heardPane
    if (steered != null) {
        if (steered.list.size > 1) steered.play(steered.list, nextFree(steered.list, steered.index, delta))
    } else {
        if (queue.size < 2) return
        saveProgress()
        rememberPrevious()
        index = nextFree(queue, index, delta)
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
    fun line(ch: Channel?): String {
        if (ch == null) return ""
        val on = epg[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title
        return ch.name + (on?.let { "  ·  $it" } ?: "")
    }
    val shown = channelsOnScreen()
    dualLabels.forEachIndexed { i, label ->
        label.text = line(shown.getOrNull(i))
        // (12.4) A line icon, as everywhere else.
        val sound = if (i == heard) ResourcesCompat.getDrawable(resources, R.drawable.ic_pl_sound, theme)?.mutate() else null
        sound?.setTint(Color.WHITE)
        sound?.setBounds(0, 0, dp(if (tvLayout) 18 else 16), dp(if (tvLayout) 18 else 16))
        label.setCompoundDrawablesRelative(sound, null, null, null)
        label.compoundDrawablePadding = dp(7)
        label.alpha = if (i == heard) 1f else 0.75f
    }
}

/** How to use several screens, for a few seconds. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showDualHint() {
    if (dual == null || browserOpen || drawerShown) return
    dualHint.text = dualHintText()
    dualHint.visibility = View.VISIBLE
    dualTold = true
    if (smallOn) applyVideoArea()
    handler.removeCallbacks(hideDualHint)
    handler.postDelayed(hideDualHint, 5_000)
}

/** User agent and referrer for a channel (its own, the playlist's, or the app's). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.headersFor(c: Channel): Pair<String, String> =
    c.userAgent.ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }.ifBlank { Repository.DEFAULT_UA } to c.referrer
