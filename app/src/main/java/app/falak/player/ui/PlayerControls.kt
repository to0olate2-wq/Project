package app.falak.player.ui

import app.falak.player.FreezeWatch
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import app.falak.player.data.Settings
import app.falak.player.data.PlayerButtons
import app.falak.player.data.PlayerInfo
import app.falak.player.R
import app.falak.player.data.mine
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.player.PictureSizes
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.ASPECT_ZOOM
import app.falak.player.ui.PlayerActivity.Companion.GLASS_LIT
import app.falak.player.ui.PlayerActivity.Companion.GLASS_LIT_EDGE
import app.falak.player.ui.PlayerActivity.Companion.GLASS_REST
import app.falak.player.ui.PlayerActivity.Companion.GLASS_REST_EDGE
import app.falak.player.ui.PlayerActivity.Companion.LEVEL_BRIGHTNESS


/** Films, episodes and replays that know their length can be sought; live TV can't. */
/**
 * (8.88, the owner) TV, films and episodes: OK on the time bar pauses, OK again plays on (the controls open with
 * the remote on the bar, so OK, OK pauses), unless the bar was just moved with ◀ ▶: then OK finishes that jump.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.barPlayPause() {
    val p = player ?: return
    if (p.playWhenReady) p.pause() else {
        hidePausePage()
        p.play()
    }
    lastTouchMs = android.os.SystemClock.elapsedRealtime()
    playerView.showController()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.canSeek(): Boolean {
    // Live channels never jump back or forward, even when the stream keeps a time window.
    if (queue.getOrNull(index)?.kind == Kind.LIVE) return false
    val p = playerView.player ?: return false
    return p.duration > 0 && p.isCurrentMediaItemSeekable && !inPip
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.seekBy(deltaMs: Long) {
    val p = player ?: return
    val from = if (pendingSeek == null) p.currentPosition else seekFrom
    showSeekTarget(from, (pendingSeek ?: p.currentPosition) + deltaMs, commitDelayMs = 650)
}

/** Shows where a jump will land; it is made [commitDelayMs] after the last change (−1: on release). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showSeekTarget(from: Long, wanted: Long, commitDelayMs: Long) {
    val p = player ?: return
    val duration = p.duration.takeIf { it > 0 } ?: return
    seekFrom = from
    val target = wanted.coerceIn(0L, (duration - 1_000).coerceAtLeast(0L))
    pendingSeek = target
    val diff = (target - from) / 1000
    val sign = if (diff >= 0) "+" else "−"
    val arrow = if (diff >= 0) "⏩" else "⏪"
    seekView.text = "$arrow  $sign${clock(kotlin.math.abs(diff) * 1000, short = true)}   ·   ${clock(target)} / ${clock(duration)}"
    seekView.visibility = View.VISIBLE
    handler.removeCallbacks(hideSeek)
    handler.removeCallbacks(commitSeek)
    if (commitDelayMs >= 0) handler.postDelayed(commitSeek, commitDelayMs)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.toggleControls() {
    if (inPip) return
    if (playerView.isControllerFullyVisible) playerView.hideController() else playerView.showController()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.cycleAspect() = setAspect((aspect + 1) % resizeModes.size, byPinch = false)

/** The picture's shape: Fit, Fill (stretched) or Zoom (edges cut). Kept for this channel, film or series (11.5). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setAspect(to: Int, byPinch: Boolean) {
    val changed = to != aspect
    aspect = to
    playerView.resizeMode = resizeModes[aspect]
    vlc?.setScale(aspect)
    setPillLabel(aspectButton, "Picture size  ·  " + aspectNames[aspect])
    if (byPinch) {
        showLevel(if (aspect == ASPECT_ZOOM) "Zoom · fills the screen" else "Fit · the whole picture", null)
    } else {
        Toast.makeText(this, "Picture: ${aspectNames[aspect]}" + (queue.getOrNull(index)?.let { " for this ${sizeWord(it)}" } ?: ""), Toast.LENGTH_SHORT).show()
    }
    // (11.5) It was one size for everything: a zoom on one channel changed every other.
    if (changed || !byPinch) queue.getOrNull(index)?.let { sizeKey(it) }?.let { pictureSizes.set(it, aspect.takeIf { a -> a != usualAspect() }) }
}

/** The size for whatever has none of its own (Settings → Watching → Picture size). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.usualAspect(): Int = repo.state.value.settings.aspect.coerceIn(0, 2)

/** What [ch]'s picture size is kept under: a series for all its episodes, a channel for its replays too. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.sizeKey(ch: Channel): String =
    showKey(ch) ?: ((playlistHere ?: repo.currentPlaylist)?.id.orEmpty() + "|" + PictureSizes.channelOf(ch.id))

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.sizeWord(ch: Channel): String = when {
    ch.id.startsWith("rec:") -> "recording"
    ch.kind == Kind.LIVE || ch.id.startsWith("cu:") -> "channel"
    ch.kind == Kind.SERIES || showKey(ch) != null -> "series"
    else -> "film"
}

/** (11.5) [ch] is about to play: in its own size, or the usual one. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.takeOwnAspect(ch: Channel) {
    val own = pictureSizes.get(sizeKey(ch)) ?: usualAspect()
    if (own == aspect) return
    aspect = own
    setPillLabel(aspectButton, "Picture size  ·  " + aspectNames[aspect])
    applyVideoArea() // (several screens and the list beside the picture keep it whole)
}

/** (11.5) The size in use for every channel, film and series: the usual one, and none has its own any more. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.aspectForAll() {
    val size = aspect
    pictureSizes.clear()
    repo.updateSettings { it.copy(aspect = size) }
    Toast.makeText(this, "Picture: ${aspectNames[size]} for everything", Toast.LENGTH_SHORT).show()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.canLevelSwipe(e: android.view.MotionEvent): Boolean =
    !isTvDevice && !inPip && dual == null && !browserOpen &&
        // Not where Android's own swipes start (the notification shade, the home bar).
        e.y > dp(48) && e.y < playerView.height - dp(48)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.beginLevel(kind: Int) {
    levelSwipe = kind
    levelValue = if (kind == LEVEL_BRIGHTNESS) {
        window.attributes.screenBrightness.takeIf { it >= 0f } ?: runCatching {
            android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f)
    } else {
        val am = getSystemService(android.media.AudioManager::class.java)
        if (am == null) 0f else am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() /
            am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }.coerceIn(0f, 1f)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.changeLevel(delta: Float) {
    levelValue = (levelValue + delta).coerceIn(0f, 1f)
    if (levelSwipe == LEVEL_BRIGHTNESS) {
        // This screen only: the phone's own brightness comes back when the player closes.
        window.attributes = window.attributes.apply { screenBrightness = levelValue.coerceAtLeast(0.01f) }
        showLevel("Brightness", levelValue)
    } else {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return
        val stream = android.media.AudioManager.STREAM_MUSIC
        val v = kotlin.math.round(levelValue * am.getStreamMaxVolume(stream)).toInt()
        if (v != am.getStreamVolume(stream)) runCatching { am.setStreamVolume(stream, v, 0) }
        showLevel(if (v == 0) "Muted" else "Volume", levelValue)
    }
}

/** The level in the middle of the picture for a moment ([fraction] null: just the words). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showLevel(text: String, fraction: Float?) {
    levelLabel.text = if (fraction == null) text else "$text  ${(fraction * 100).toInt()}%"
    levelBar.visibility = if (fraction == null) View.GONE else View.VISIBLE
    if (fraction != null) levelBar.progress = (fraction * 100).toInt()
    seekView.visibility = View.GONE
    levelView.visibility = View.VISIBLE
    handler.removeCallbacks(hideLevel)
    handler.postDelayed(hideLevel, 1_000)
}

/** (8.71) Opens [PlayerDrawer] with these rows; the controls stay up behind it until it closes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openDrawer(
    title: String, rows: List<PlayerDrawer.Row>, back: (() -> Unit)? = null, focusAt: Int = -1,
    /** (11.6) Words over the rows. */
    note: CharSequence? = null,
    /** (11.6) Told once the list is closed or another takes its place. */
    gone: (() -> Unit)? = null,
    /** The line under the heading; null: what plays, and the choice in use. */
    about: String? = null,
) {
    if (inPip || !drawerReady) return
    if (big) {
        playerView.controllerShowTimeoutMs = 0
        if (playerView.useController) playerView.showController()
    } else {
        // A phone has little height: the controls step aside.
        playerView.hideController()
    }
    // (10.7) Under the heading: what plays, and the choice in use.
    val under = about ?: listOfNotNull(
        queue.getOrNull(index)?.name?.takeIf { it.isNotBlank() },
        rows.firstOrNull { it.checked }?.label,
    ).joinToString("  ·  ")
    // (12.2) One at a time: the channel list, the caption styles and the paused page give way to it.
    if (browserOpen) closeBrowser()
    hidePausePage()
    drawer.show(title, rows, back, under, focusAt, note, gone)
    drawerShown = true
    controlsBesidePanel(true)
    // (12.4) Several screens: the small one goes to the other side of the panel.
    if (dual != null) applyVideoArea()
}

/** (12.2) What stands under the panel is not drawn while it is open: its ends showed round the panel's edge. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.controlsBesidePanel(open: Boolean) {
    if (big) clockPill.alpha = if (open) 0f else 1f
    // (12.3) On a tablet it is only as tall as its rows: what it doesn't reach stays.
    fun under(v: View?) = open && v != null && (tvLayout || topOf(v) < drawer.foot)
    rightTools?.let { it.alpha = if (under(it)) 0f else 1f }
    if (!big) {
        // (12.3) A phone: the controls stepped aside, and stay away if something brings them up meanwhile (a pause does).
        for (v in listOfNotNull(playerView.findViewById<View>(androidx.media3.ui.R.id.exo_controller), toolbar, topBar)) v.alpha = if (open) 0f else 1f
        return
    }
    // (12.3) See-through now: what runs on under the panel (the time bar, a long row, the last channels) ends at its edge.
    val edge = if (open) root.width - drawer.room - dp(8) else 0
    val at = IntArray(2)
    for (v in listOfNotNull(
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_progress), if (liveBarReady) liveBar else null,
        timesBox, toolbar, infoBlock, lastStrip?.view,
    )) {
        if (!under(v)) {
            v.clipBounds = null
            continue
        }
        v.getLocationInWindow(at)
        // (Taller than the view: the lit edge of a button and the bar's knob stand out of it.)
        v.clipBounds = android.graphics.Rect(-dp(40), -dp(40), (edge - at[0]).coerceAtLeast(-dp(40)), v.height + dp(40))
    }
}

private fun topOf(v: View): Int = IntArray(2).also { v.getLocationInWindow(it) }[1]

/** (8.71) Picture size in the panel: Fit, Fill, Zoom; (11.5) for what plays, or for everything. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showAspectDrawer() {
    val words = listOf("Fit" to "The whole picture", "Fill" to "Stretched to the screen", "Zoom" to "Cropped to fill the screen")
    val rows = words.mapIndexed { i, (name, sub) ->
        PlayerDrawer.Row(name, sub, checked = i == aspect) { setAspect(i, byPinch = false) }
    }
    val all = PlayerDrawer.Row("Use ${aspectNames[aspect]} for everything", "Every channel, film and series") { aspectForAll() }
    openDrawer("Picture size", if (aspect != usualAspect() || !pictureSizes.isEmpty) rows + all else rows)
}

/**
 * TV (8.55, the owner picked "C"): see-through glass. [rest] = how it looks without the remote on it: a
 * light tint and hairline (a button on its own over the picture), or nothing (inside the glass bar). Under
 * the remote the tint grows and the edge brightens; the icon stays white.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.glassBackground(oval: Boolean, rest: Boolean): android.graphics.drawable.StateListDrawable {
    fun shape(fill: Int, stroke: Int, width: Float) = GradientDrawable().apply {
        if (oval) shape = GradientDrawable.OVAL else cornerRadius = dp(100).toFloat()
        setColor(fill)
        if (stroke != 0) setStroke((width * resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
    }
    return android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(GLASS_LIT, GLASS_LIT_EDGE, 1.5f))
        addState(intArrayOf(android.R.attr.state_pressed), shape(GLASS_LIT, 0, 0f))
        addState(intArrayOf(), if (rest) shape(GLASS_REST, GLASS_REST_EDGE, 1f) else shape(Color.TRANSPARENT, 0, 0f))
    }
}

/** Text and icon colours: dark on the white highlight, white otherwise (TV, glass since 8.55: always white). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.contentColors(): android.content.res.ColorStateList = android.content.res.ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
    // (Glass since 8.55 on a TV, 8.56 on phones: the icon stays white under the remote or the finger.)
    intArrayOf(Color.WHITE, Color.WHITE),
)

/** A button of the bottom row: icon and label; turns white and grows a little under the remote's focus. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pill(label: String, icon: Int, onClick: () -> Unit): TextView = TextView(this).apply {
    tag = label
    contentDescription = label
    // Icons only (8.42); a TV shows the name under the remote (applyIconLabels).
    text = ""
    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 15f else 13f)
    typeface = ResourcesCompat.getFont(this@pill, R.font.inter_medium)
    setTextColor(contentColors())
    setSingleLine()
    includeFontPadding = false
    gravity = Gravity.CENTER
    val size = dp(if (big) 20 else 17)
    ResourcesCompat.getDrawable(resources, icon, theme)?.mutate()?.let {
        it.setBounds(0, 0, size, size)
        setCompoundDrawablesRelative(it, null, null, null)
    }
    // An icon-only button (Settings) is a neat circle-ish pill with even sides.
    compoundDrawablePadding = 0
    compoundDrawableTintList = contentColors()
    // Glass ("C": TV 8.55, phones 8.56).
    background = glassBackground(oval = false, rest = true)
    // As wide as it is tall (44 dp on TV, 40 on phones).
    val side = dp(if (big) 12 else 11)
    setPadding(side, 0, side, 0)
    isFocusable = true
    isClickable = true
    setOnClickListener { onClick() }
    setOnFocusChangeListener { v, focused ->
        val s = if (focused) 1.08f else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        // TV: the button the remote is on shows its name.
        if (tvLayout) applyIconLabels()
    }
}

/** The buttons used while watching, with their names (each shows only when it applies). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pills(): List<TextView> = leftGroup() + listOf(speedButton, handoffButton)

/** (8.71) The row's buttons on the left (after a TV's Pause): what to do with what's playing. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.leftGroup(): List<TextView> =
    listOf(browseButton, subsButton, audioButton, restartButton, episodesButton, nextButton, recordButton, twoButton, hopButton, liveButton)

/** (8.71) The row's buttons on the right: a TV has the star, Search and the tools here; phones keep theirs at the top. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rightGroup(): List<TextView> =
    when {
        tvLayout -> listOf(guideButton, favButton, searchButton, handoffButton, speedButton) + settingIcons()
        // (12.0) A tablet: the phone's own tools (Cast, the lock) in the same row, none at the top.
        tablet -> listOf(guideButton, favButton, searchButton, castButton, handoffButton, speedButton, lockButton) + settingIcons()
        else -> listOf(guideButton, handoffButton, speedButton)
    }

/** The ones set once: icons (phones at the top right, TV at the end of the row). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.settingIcons(): List<TextView> = listOf(aspectButton, sleepButton, engineButton)

/** (10.7) A button's name in `Settings.playerButtonsOff`; null: it always shows (Pause). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.buttonKey(b: TextView): String? = when (b) {
    browseButton -> PlayerButtons.CHANNELS
    subsButton -> PlayerButtons.SUBTITLES
    audioButton -> PlayerButtons.AUDIO
    restartButton -> PlayerButtons.RESTART
    episodesButton -> PlayerButtons.EPISODES
    nextButton -> PlayerButtons.NEXT
    recordButton -> PlayerButtons.RECORD
    twoButton -> PlayerButtons.TWO
    guideButton -> PlayerButtons.GUIDE
    hopButton -> PlayerButtons.HOP
    liveButton -> PlayerButtons.LIVE
    favButton -> PlayerButtons.FAVORITE
    searchButton -> PlayerButtons.SEARCH
    handoffButton -> PlayerButtons.HANDOFF
    speedButton -> PlayerButtons.SPEED
    aspectButton -> PlayerButtons.SIZE
    sleepButton -> PlayerButtons.SLEEP
    engineButton -> PlayerButtons.PLAYER
    homeButton -> PlayerButtons.HOME
    castButton -> PlayerButtons.CAST
    lockButton -> PlayerButtons.LOCK
    else -> null
}

/**
 * (10.7) Puts a button in its row inside a holder of its own: the button shows and hides itself as before (Record only
 * on a live channel…), the holder is gone when the person turned that button off ([applyButtonChoice]).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.addChosen(row: LinearLayout, b: TextView, params: LinearLayout.LayoutParams) {
    val key = buttonKey(b)
    if (key == null) {
        row.addView(b, params)
        return
    }
    val holder = FrameLayout(this).apply {
        clipToPadding = false
        clipChildren = false
        // (The margins are the button's: a hidden button leaves no gap.)
        addView(b, FrameLayout.LayoutParams(params.width, params.height).apply { setMargins(params.leftMargin, 0, params.rightMargin, 0) })
    }
    buttonHolders[key] = holder
    row.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, params.height))
}

/** (10.7) Settings → Watching → Player buttons: what was turned off there goes, the rest shows where it works. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applyButtonChoice() {
    val off = repo.state.value.settings.playerButtonsOff
    for ((key, holder) in buttonHolders) holder.visibility = if (key in off) View.GONE else View.VISIBLE
    // A phone's group at the top right with nothing left in it.
    topGroup?.visibility = if (topGroup?.let { g -> (0 until g.childCount).any { g.getChildAt(it).visibility == View.VISIBLE } } == false) View.GONE else View.VISIBLE
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pillParams() =
    // Phones (8.42): 40 dp tall, tighter, so the row reads as one bar (still a finger's size across).
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(if (big) 44 else 40))
        .apply { dp(if (tvLayout) 6 else if (tablet) 3 else 4).let { setMargins(it, 0, it, 0) } }

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setPillLabel(b: TextView, label: String) {
    b.tag = label
    b.contentDescription = label
    applyIconLabels()
}

/**
 * 8.42 / 8.49 (the owner): every button is its icon only, also under the remote on a TV; Sleep and
 * "Back in…" show their time left while they run ("20 min"). Names are read out.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applyIconLabels() {
    if (!sleepButtonReady || !engineButtonReady || !handoffButtonReady) return
    for (b in pills() + settingIcons()) {
        val full = b.tag as? String ?: ""
        // (8.49, the owner: no names when the remote is on a button, only the icons.)
        val text = when {
            // "Sleep 20 min" → "20 min", "Sleep · end" → "end", "Sleep" → "".
            b === sleepButton -> full.removePrefix("Sleep").trim().removePrefix("·").trim()
            // "Back in 12 min" → "12 min" (nothing while no hop runs).
            b === hopButton && hop != null -> full.removePrefix("Back in").trim()
            else -> ""
        }
        if (b.text?.toString() == text) continue
        b.text = text
        b.compoundDrawablePadding = if (text.isEmpty()) 0 else dp(if (big) 8 else 6)
        // Icon only: as wide as it is tall (44 dp on TV, 40 on phones).
        val side = if (text.isEmpty()) dp(if (big) 12 else 11) else dp(if (big) 16 else 12)
        b.setPadding(side, 0, if (text.isEmpty()) side else dp(if (big) 18 else 14), 0)
    }
}

/** (Every button is an icon since 8.42: nothing to fit; kept for the places that ask.) */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fitPills() = applyIconLabels()

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fitTvPills() = applyIconLabels()

/**
 * The top of the controls: the star (Favorites), then what's playing and, on a live channel,
 * what's on now. Phones also have the setting icons on the right (TV has them in the row).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.buildTopBar(): LinearLayout = LinearLayout(this).apply {
    // (8.71) The top keeps only the clock pill ("21:41 | ends at 23:08") on the right; the name and what's on
    // went to the bottom left ([buildInfoBlock]). Phones keep Home and Search on the left and their tools
    // (star, Cast, picture size, sleep, lock, player) in one group on the right, the clock under them.
    orientation = LinearLayout.VERTICAL
    clipToPadding = false
    clipChildren = false
    clockPill = TextView(this@buildTopBar).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 17f else 13f)
        typeface = ResourcesCompat.getFont(this@buildTopBar, R.font.inter_medium)
        fontFeatureSettings = "tnum"
        setSingleLine()
        background = GradientDrawable().apply {
            cornerRadius = dp(100).toFloat()
            setColor(0x730D0C0B)
            setStroke(dp(1), 0x2EF3EEE6)
        }
        setPadding(dp(if (big) 16 else 12), dp(if (big) 7 else 5), dp(if (big) 16 else 12), dp(if (big) 7 else 5))
    }
    if (tvLayout) {
        addView(clockPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
    } else if (tablet) {
        // (12.0) A tablet: the TV's top, and the way out at the left (it has no remote with a Back key).
        val row = LinearLayout(this@buildTopBar).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addChosen(row, homeButton, pillParams().apply { marginStart = 0 })
        row.addView(android.widget.Space(this@buildTopBar), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(clockPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    } else {
        val row = LinearLayout(this@buildTopBar).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipToPadding = false
            clipChildren = false
        }
        addChosen(row, homeButton, pillParams())
        addChosen(row, searchButton, pillParams())
        row.addView(android.widget.Space(this@buildTopBar), LinearLayout.LayoutParams(0, 1, 1f))
        val group = LinearLayout(this@buildTopBar).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(100).toFloat()
                setColor(GLASS_REST)
                setStroke(dp(1), GLASS_REST_EDGE)
            }
            setPadding(dp(3), 0, dp(3), 0)
            for (b in listOf(favButton, castButton) + settingIcons().take(2) + listOf(lockButton) + settingIcons().drop(2)) {
                b.background = glassBackground(oval = true, rest = false)
                addChosen(this, b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)))
            }
        }
        row.addView(group, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(8) })
        topGroup = group
        addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(clockPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = dp(8)
        })
    }
}

/**
 * (8.71) Bottom left, over the seek bar: LIVE · number (live), the name in the app's serif, a line about it
 * (what's on, time left and next; an episode's number) and small badges (4K, HDR, 5.1, Replay).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.buildInfoBlock() {
    val sans = ResourcesCompat.getFont(this, R.font.inter_medium)
    kickerView = TextView(this).apply {
        setTextColor(accentInt)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 15f else 12f)
        typeface = ResourcesCompat.getFont(this@buildInfoBlock, R.font.inter_semibold)
        letterSpacing = 0.12f
        setSingleLine()
        visibility = View.GONE
    }
    titleView = TextView(this).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 34f else 22f)
        typeface = ResourcesCompat.getFont(this@buildInfoBlock, R.font.lora_bold)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(dp(6).toFloat(), 0f, 0f, 0x99000000.toInt())
    }
    subLineView = TextView(this).apply {
        setTextColor(0xFFD9D2C7.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 17f else 13f)
        typeface = sans
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(dp(4).toFloat(), 0f, 0f, 0x99000000.toInt())
    }
    badgesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    infoBlock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(kickerView)
        addView(titleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(subLineView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        addView(badgesRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (big) 10 else 6) })
    }
}

/** Small outlined chips: "4K", "HDR10", "5.1", "Replay". */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setBadges(labels: List<String>) {
    if (badgesRow.tag == labels) return
    badgesRow.tag = labels
    badgesRow.removeAllViews()
    for (l in labels) {
        badgesRow.addView(
            TextView(this).apply {
                text = l
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 13f else 11f)
                typeface = ResourcesCompat.getFont(this@setBadges, R.font.inter_medium)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(0x660D0C0B)
                    setStroke(dp(1), 0x33F3EEE6)
                }
                setPadding(dp(8), dp(2), dp(8), dp(3))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) },
        )
    }
    badgesRow.visibility = if (labels.isEmpty()) View.GONE else View.VISIBLE
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateTopBar() {
    if (!titleViewReady || !clockPillReady) return
    val ch = queue.getOrNull(index) ?: return
    val info = repo.state.value.settings.playerInfo
    val nowMs = System.currentTimeMillis()
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    // (8.71) LIVE · number over a live channel's name; nothing over a film's.
    kickerView.text = when {
        live -> "●  LIVE" + if (PlayerInfo.NUMBER in info) "  ·  ${index + 1}" else ""
        ch.id.startsWith("cu:") -> "⟲  REPLAY"
        else -> ""
    }
    kickerView.visibility = if (kickerView.text.isEmpty()) View.GONE else View.VISIBLE
    titleView.text = ch.name
    var endsAt: Long? = null
    val line = if (live) {
        val programs = repo.epg.value[ch.epgKey]
        val now = Epg.current(programs, nowMs)
        val next = Epg.next(programs, nowMs)
        endsAt = now?.stop
        val left = now?.let { ((it.stop - nowMs) / 60_000).coerceAtLeast(0) }
        listOfNotNull(
            now?.shownTitle?.takeIf { PlayerInfo.NOW in info },
            left?.takeIf { PlayerInfo.LEFT in info && it > 0 }?.let { "$it min left" },
            next?.takeIf { PlayerInfo.NEXT in info }?.let { "Next: ${it.title}" },
        ).joinToString("  ·  ").ifEmpty { app.falak.player.data.GroupFolders.plain(ch.group) }
    } else {
        val p = player ?: playerView.player
        val dur = p?.duration?.takeIf { it > 0 && it != C.TIME_UNSET }
        // Paused too: when it would end if it carried on now (NuvioTV's pause page shows it).
        if (dur != null) endsAt = nowMs + ((dur - p.currentPosition).coerceAtLeast(0) / speed).toLong()
        listOfNotNull(
            episodeLabel(ch).takeIf { it.isNotBlank() && ch.kind == Kind.SERIES },
            ch.info.takeIf { it.isNotBlank() && ch.kind != Kind.SERIES },
            dur?.let { lengthWords(it) },
        ).joinToString("  ·  ")
    }
    subLineView.text = line
    subLineView.visibility = if (line.isEmpty()) View.GONE else View.VISIBLE
    val badges = ArrayList<String>()
    if (PlayerInfo.QUALITY in info) {
        qualityLabel()?.let { badges += it }
        exo?.videoFormat?.let { f ->
            when {
                f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> badges += "Dolby Vision"
                f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> badges += "HDR10"
                f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> badges += "HLG"
            }
        }
    }
    if (PlayerInfo.TRACKS in info) {
        exo?.audioFormat?.channelCount?.let { n ->
            when {
                n >= 8 -> badges += "7.1"
                n >= 6 -> badges += "5.1"
                n == 2 -> badges += "Stereo"
            }
        }
    }
    if (live && ch.hasCatchup) badges += "⟲ Replay"
    setBadges(badges)
    // The clock pill: the time, and when what's on (or this film, at this speed) ends.
    val pill = SpannableStringBuilder(time(nowMs))
    if (endsAt != null) {
        val start = pill.length
        pill.append("   |   ends at ").append(time(endsAt))
        pill.setSpan(ForegroundColorSpan(0xFFA59D92.toInt()), start, pill.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    clockPill.text = pill
    clockShownAt = nowMs / 60_000
}

/** (8.71) The panel on the right is open. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.drawerOpen() = drawerReady && drawer.isOpen

/** (8.71) TV: the Pause button says what it does ("Pause" while playing, "Play" when paused). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updatePausePill() {
    if (!pausePillReady || !big) return
    val p = player ?: playerView.player
    val playing = p != null && p.playWhenReady && p.playbackState != Player.STATE_ENDED
    val word = if (playing) "Pause" else "Play"
    // (A tablet held upright: its icon only, or the row is wider than the screen.)
    val said = if (tablet && root.width in 1 until root.height) "" else word
    if (pausePill.text?.toString() == said && pausePill.contentDescription == word) return
    pausePill.text = said
    pausePill.contentDescription = word
    setPillIcon(pausePill, if (playing) R.drawable.exo_styled_controls_pause else R.drawable.exo_styled_controls_play)
    pausePill.compoundDrawablePadding = if (said.isEmpty()) 0 else dp(10)
    pausePill.setPadding(dp(if (said.isEmpty()) 12 else 18), 0, dp(if (said.isEmpty()) 12 else 22), 0)
}

/** "1 h 32 min", "54 min". */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.lengthWords(ms: Long): String {
    val m = (ms / 60_000).toInt()
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

/** "   21:42", quieter than the name it follows. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.appendClock(text: SpannableStringBuilder, now: Long) {
    text.append("   ")
    val start = text.length
    text.append(time(now))
    text.setSpan(ForegroundColorSpan(0xB3FFFFFF.toInt()), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    text.setSpan(android.text.style.RelativeSizeSpan(0.85f), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
}

/** Controls shown: the top says what's playing, so the zap banner (same place) goes. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.onControlsShown() {
    bannerView.visibility = View.GONE
    hidePausePage()
    updateTopBar()
    updatePausePill()
    val toStrip = stripWanted
    stripWanted = false
    updateLastStrip(now = toStrip)
    // (8.71) TV: a film's controls come up with the remote on the time bar (◀ ▶ = 10 s, held = faster,
    // ▼ = the buttons); a live channel's on the Pause button (▲ ▼ still change the channel).
    if (tvLayout && !drawerOpen()) {
        playerView.post {
            // (12.0) ▶: the channels watched last, under the buttons.
            if (toStrip) {
                focusLastStrip(tries = 12)
                return@post
            }
            val bar = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_progress)
            if (canSeek() && bar != null && bar.visibility == View.VISIBLE) bar.requestFocus() else pausePill.requestFocus()
        }
    }
    // Clear of a phone's camera cut-out (the picture goes under it).
    val cut = androidx.core.view.ViewCompat.getRootWindowInsets(root)
        ?.getInsets(WindowInsetsCompat.Type.displayCutout())
    val side = dp(if (big) 48 else 12)
    topBar.setPadding(side + (cut?.left ?: 0), dp(if (big) 28 else 10) + (cut?.top ?: 0), side + (cut?.right ?: 0), 0)
}

/**
 * Puts the button row on the bottom line of the player controls; the seek bar, the time and
 * the play buttons move up to make room. Inside the controls, the row appears, hides and stays
 * on screen while the remote is used exactly like the rest of them.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.attachToolbar() {
    val rowHeight = dp(if (big) 68 else 60)
    val controls = playerView.findViewById<FrameLayout>(androidx.media3.ui.R.id.exo_controller)
    if (controls != null) {
        // No slide-away animation: the row and the bars above it disappear together.
        playerView.setControllerAnimationEnabled(false)
        tidyMediaControls(controls)
        // Media3 keeps the seek bar (48 dp tall) 52 dp above the bottom of the controls: with this
        // padding it sits just above the row.
        val pad = (rowHeight - dp(48)).coerceAtLeast(0)
        controls.clipToPadding = false
        controls.setPadding(0, 0, 0, pad)
        controlsBox = controls
        controlsPad = pad
        // A phone turned while the buttons are up: the strip shows only upright.
        playerView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if ((r - l != or - ol || b - t != ob - ot) && lastStrip != null && playerView.isControllerFullyVisible) handler.post { updateLastStrip() }
        }
        controls.addView(
            toolbar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight, Gravity.BOTTOM)
                .apply { bottomMargin = -pad },
        )
        controls.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        // (Phones: the lock is in the top group since 8.42; it was alone at the left edge.)
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                controlsUp = visibility == View.VISIBLE
                fitLoadingToControls()
                if (visibility == View.VISIBLE) onControlsShown()
            },
        )
    } else {
        // Fallback: a separate row at the bottom of the screen (and the top bar) that follow the controls.
        toolbar.visibility = View.GONE
        topBar.visibility = View.GONE
        root.addView(toolbar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight, Gravity.BOTTOM))
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                toolbar.visibility = if (inPip) View.GONE else visibility
                topBar.visibility = if (inPip) View.GONE else visibility
                controlsUp = visibility == View.VISIBLE
                fitLoadingToControls()
                if (visibility == View.VISIBLE) onControlsShown()
            },
        )
    }
}

/** Media3's own buttons (play, previous/next, ±10 s): the same white highlight. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.styleControls(v: View) {
    when (v) {
        is android.widget.ImageButton -> {
            // TV (8.55): glass circles over the picture.
            v.background = glassBackground(oval = true, rest = true)
            v.imageTintList = contentColors()
        }
        // The "10" rewind/forward buttons: the icon is the button's background, in a frame that
        // takes on the button's focus.
        is android.widget.Button -> {
            v.backgroundTintList = contentColors()
            v.setTextColor(contentColors())
            // (TV, 8.55: glass at rest only on a frame of its own; when the parent is the whole middle row, seen
            // on the TV emulator, a tinted oval lay behind every button.)
            val frame = v.parent as? ViewGroup
            frame?.background = glassBackground(oval = true, rest = frame?.childCount == 1)
        }
        is ViewGroup -> for (i in 0 until v.childCount) styleControls(v.getChildAt(i))
    }
}

/** "5.2 Mbps", "850 kbps"; null until there's something to show. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rateLabel(): String? {
    if (rateSamples.size < 2 || rateBps <= 0) return null
    return if (rateBps >= 1_000_000) String.format(java.util.Locale.US, "%.1f Mbps", rateBps / 1_000_000.0) else "${rateBps / 1_000} kbps"
}

/** "4K", "1080p", "720p"… from the size of the video being played; null until it is known. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.qualityLabel(): String? {
    val vs = player?.videoSize ?: return null
    val w = vs.width
    val h = vs.height
    if (w <= 0 || h <= 0) return null
    val lines = minOf(w, h) // a portrait video is measured across
    val long = maxOf(w, h)
    return when {
        lines >= 2000 || long >= 3600 -> "4K"
        lines >= 1400 || long >= 2500 -> "1440p"
        lines >= 1000 || long >= 1800 -> "1080p"
        lines >= 700 || long >= 1200 -> "720p"
        lines >= 560 -> "576p"
        lines >= 470 -> "480p"
        else -> "${lines}p"
    }
}

/** The places the Menu offers, for this playlist. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.menuPlaces(): List<MenuPlace> {
    val idx = repo.currentIndex
    return buildList {
        add(MenuPlace("HOME", "Home", Section.HOME))
        if (idx.live.isNotEmpty()) add(MenuPlace("LIVE", "Live TV", Section.LIVE))
        if (idx.movies.isNotEmpty()) add(MenuPlace("MOVIES", "Films", Section.MOVIES))
        if (idx.series.isNotEmpty()) add(MenuPlace("SERIES", "Series", Section.SERIES))
        add(MenuPlace("FAVORITES", "Favorites", Section.FAVORITES))
        if (idx.live.isNotEmpty()) add(MenuPlace("GUIDE", "TV guide"))
        // Kids mode: no way out to grown-up pages from the player.
        if (!repo.kidsActive) {
            if (app.falak.player.record.RecordCenter.book.value.recordings.isNotEmpty()) add(MenuPlace("RECORDINGS", "Recordings"))
            add(MenuPlace("NOTICES", "What's new"))
            add(MenuPlace("SETTINGS", "Settings"))
        }
    }
}

/** Films, Series, the guide, Settings… from inside the player, in the app's own side menu. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showAppMenu() {
    if (inPip || menuOpen) return
    if (browserOpen) closeBrowser()
    handler.removeCallbacks(hideBrowserView)
    playerView.hideController()
    playerView.useController = false
    bannerView.visibility = View.GONE
    browserView.visibility = View.VISIBLE
    menuOpen = true
    browserView.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.closeMenu() {
    if (!menuOpen) return
    menuOpen = false
    handler.postDelayed(hideBrowserView, 300)
    playerView.useController = !inPip
    playerView.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.leaveTo(where: String) {
    FreezeWatch.note("player → $where")
    repo.pendingNav = where
    // ("SETTINGS:PAGE:key", 8.99: a hint's button, a setting of Settings.)
    val page = where.substringBefore(':')
    // Settings, the guide and What's new are a detour: Back there brings this back.
    repo.pendingReturnIndex = if (page in setOf("SETTINGS", "GUIDE", "NOTICES")) index else null
    // Settings, Recordings, What's new: a live channel carries on in the mini player meanwhile
    // (the guide has its own preview).
    if (page in setOf("SETTINGS", "NOTICES", "RECORDINGS", "DOWNLOADS")) offerMini(takeFocus = false)
    finish()
}

/** Channels, films and series of the open playlist can be favorites (not replays or single episodes). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.canFavorite(ch: Channel): Boolean =
    repo.currentPlaylist != null && !ch.id.startsWith("cu:") && repo.currentIndex.byId.containsKey(ch.id)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.isFavorite(ch: Channel): Boolean {
    val pl = repo.currentPlaylist ?: return false
    return ch.id in repo.state.value.favorites[repo.state.value.mine(pl.id)].orEmpty()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.toggleFavorite(ch: Channel) {
    val pl = repo.currentPlaylist ?: return
    if (!canFavorite(ch)) return
    val adding = !isFavorite(ch)
    repo.toggleFavorite(pl.id, ch.id)
    Toast.makeText(this, if (adding) "Added to Favorites" else "Removed from Favorites", Toast.LENGTH_SHORT).show()
    updateFavButton()
    // The browser's "★ Favorites" group follows at once.
    if (browserOpen) queue.getOrNull(index)?.let { cur -> browserGroups = browserGroupsFor(cur) }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateFavButton() {
    if (!favButtonReady) return
    updateTopBar()
    val ch = queue.getOrNull(index)
    if (ch == null || !canFavorite(ch)) {
        favButton.visibility = View.GONE
        return
    }
    val fav = isFavorite(ch)
    favButton.visibility = View.VISIBLE
    // Just the star (filled when it's a favorite); read out as what it does.
    favButton.contentDescription = if (fav) "Remove from Favorites" else "Add to Favorites"
    setPillIcon(favButton, if (fav) R.drawable.ic_pl_star else R.drawable.ic_pl_star_outline)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setPillIcon(b: TextView, icon: Int) {
    val size = dp(if (big) 20 else 18)
    ResourcesCompat.getDrawable(resources, icon, theme)?.mutate()?.let {
        it.setBounds(0, 0, size, size)
        b.setCompoundDrawablesRelative(it, null, null, null)
    }
}

/** Live channels have no real position or length: hide "00:13 · 00:00" and the empty seek bar. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateTimeViews() {
    if (!playerViewReady) return
    val seekable = canSeek()
    val state = if (seekable) View.VISIBLE else View.INVISIBLE
    for (id in intArrayOf(androidx.media3.ui.R.id.exo_position, androidx.media3.ui.R.id.exo_duration, androidx.media3.ui.R.id.exo_progress)) {
        playerView.findViewById<View>(id)?.visibility = state
    }
    timesBox?.visibility = state
    if (speedButtonReady) speedButton.visibility = if (seekable) View.VISIBLE else View.GONE
    // Live channels: no ±10 s buttons (nothing moves a channel back or forward).
    val live = queue.getOrNull(index)?.kind == Kind.LIVE
    playerView.setShowRewindButton(!live)
    playerView.setShowFastForwardButton(!live)
}

/**
 * Media3's bottom bar goes: its settings gear only held speed and audio, which are buttons in our
 * row now, and its time readout moves to either end of the seek bar. One line for the seek bar,
 * one for the buttons.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.tidyMediaControls(controls: FrameLayout) {
    val position = controls.findViewById<TextView>(androidx.media3.ui.R.id.exo_position)
    val duration = controls.findViewById<TextView>(androidx.media3.ui.R.id.exo_duration)
    controls.findViewById<View>(androidx.media3.ui.R.id.exo_bottom_bar)?.let { (it.parent as? ViewGroup)?.removeView(it) }
    // (8.71) The bar from the left edge, "23:16 / 54:10" at its right end.
    val side = dp(if (big) 36 else 8)
    // (Wider with large text: "1:32:00" broke into two lines.)
    val timeWidth = (dp(if (big) 200 else 124) * resources.configuration.fontScale.coerceIn(1f, 1.5f)).toInt()
    controls.findViewById<View>(androidx.media3.ui.R.id.exo_progress)?.let { bar ->
        (bar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.leftMargin = side
            lp.rightMargin = timeWidth
            bar.layoutParams = lp
        }
    }
    // TV: the Pause button in the row does what Media3's middle buttons did (phones keep them in the middle).
    if (tvLayout) controls.findViewById<View>(androidx.media3.ui.R.id.exo_center_controls)?.let { (it.parent as? ViewGroup)?.removeView(it) }
    // Live from the buffer: how far back it goes, where the picture is, and LIVE.
    liveBar = LiveTimeline(this, onSeek = { behind -> shiftToBehind(behind) }, onLive = { shiftToLive() }).apply {
        accent = accentInt
        visibility = View.GONE
        // (12.2) Level with the name and the buttons, and inside the panel's edge.
        val pad = dp(if (big) 48 else 20)
        setPadding(pad, 0, pad, 0)
    }
    controls.addView(liveBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), Gravity.BOTTOM).apply { bottomMargin = dp(52) })
    val times = LinearLayout(this).apply {
        timesBox = this
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
    }
    for ((i, label) in listOf(position, duration).withIndex()) {
        if (label == null) continue
        (label.parent as? ViewGroup)?.removeView(label)
        label.setTextColor(if (i == 0) 0xF2FFFFFF.toInt() else 0xFFA59D92.toInt())
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 16f else 12f)
        label.typeface = ResourcesCompat.getFont(this, R.font.inter_medium)
        label.fontFeatureSettings = "tnum"
        label.setPadding(0, 0, 0, 0)
        label.setSingleLine()
        if (i == 1) {
            times.addView(TextView(this).apply {
                text = " / "
                setTextColor(0xFFA59D92.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 16f else 12f)
            })
        }
        times.addView(label)
    }
    // Same height and distance from the bottom as the seek bar, so the numbers sit level with it.
    controls.addView(times, FrameLayout.LayoutParams(timeWidth, dp(48), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = dp(52) })
    // The name and what's on, over the bar on the left.
    (infoBlock.parent as? ViewGroup)?.removeView(infoBlock)
    controls.addView(infoBlock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
        bottomMargin = dp(52 + 44)
        leftMargin = dp(if (big) 48 else 18)
        rightMargin = dp(if (big) 48 else 20)
    })
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.speedLabel(s: Float): String = if (s == 1f) "Speed" else formatSpeed(s)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.formatSpeed(s: Float): String =
    (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString().trimEnd('0')) + "×"

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showSpeedDialog() {
    openDrawer("Speed", speeds.map { sp ->
        PlayerDrawer.Row(if (sp == 1f) "Normal" else formatSpeed(sp), if (sp == 1f) "1×" else null, checked = sp == speed) {
            speed = sp
            setPillLabel(speedButton, speedLabel(speed))
            applySpeed()
        }
    })
}

/** The chosen speed for films and episodes; live channels always play at normal speed. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.applySpeed() {
    val p = playerView.player ?: return
    if (!p.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) return
    val live = queue.getOrNull(index)?.kind == Kind.LIVE
    p.setPlaybackSpeed(if (live) 1f else speed)
}

/** Does what [job] says; false when it doesn't apply here (the button does what it usually does). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.runKeyAction(job: String): Boolean {
    val ch = queue.getOrNull(index)
    val live = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    when (job) {
        KeyActions.CHANNELS -> openBrowser()
        KeyActions.GUIDE -> leaveTo("GUIDE")
        KeyActions.FAVORITE -> if (ch != null && canFavorite(ch)) toggleFavorite(ch) else return false
        KeyActions.RECORD -> if (live && !repo.kidsActive) showRecordDialog() else return false
        KeyActions.RECORDINGS -> leaveTo("RECORDINGS")
        KeyActions.AUDIO -> showTrackDialog(C.TRACK_TYPE_AUDIO)
        KeyActions.SUBTITLES -> showTrackDialog(C.TRACK_TYPE_TEXT)
        KeyActions.PICTURE -> cycleAspect()
        KeyActions.LAST -> recallPrevious()
        KeyActions.TWO -> if (live && dual == null) openTwoScreens() else return false
        KeyActions.SLEEP -> showSleepDialog()
        KeyActions.REWIND -> when {
            canSeek() -> seekBy(-30_000L)
            live && shift != null -> shiftBy(-30_000L)
            else -> return false
        }
        KeyActions.FORWARD -> when {
            canSeek() -> seekBy(30_000L)
            live && shift != null -> shiftBy(30_000L)
            else -> return false
        }
        KeyActions.LIVE -> when {
            liveBeforeStartOver != null -> backToLive()
            shift != null -> shiftToLive()
            else -> return false
        }
        KeyActions.PLAY_PAUSE -> {
            val p = player ?: return false
            if (p.isPlaying) p.pause() else p.play()
        }
        KeyActions.INFO -> if (ch != null) showBanner(ch) else return false
        KeyActions.MENU -> showAppMenu()
        KeyActions.PLAYER -> showEngineDialog()
        else -> return false
    }
    return true
}
