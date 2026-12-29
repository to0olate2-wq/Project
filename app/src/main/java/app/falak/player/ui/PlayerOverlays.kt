package app.falak.player.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.Settings
import app.falak.player.data.PlayerInfo
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.repo


@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showBanner(ch: Channel) {
    if (inPip || browserOpen || lastRow?.isOpen == true) return
    // The controls are up: their top already says what's playing.
    if (playerView.isControllerFullyVisible && topBarReady) {
        updateTopBar()
        return
    }
    renderBanner(ch)
    bannerView.visibility = View.VISIBLE
    handler.removeCallbacks(hideBanner)
    handler.postDelayed(hideBanner, 4500)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.renderBanner(ch: Channel) {
    bannerFor = ch
    val now = System.currentTimeMillis()
    val programs = repo.epg.value[ch.epgKey]
    val current = Epg.current(programs, now)
    val next = Epg.next(programs, now)

    // What shows is picked in Settings → Player (8.45; all of it but the clock unless changed).
    val info = repo.state.value.settings.playerInfo
    val text = SpannableStringBuilder()
    if (ch.kind == Kind.LIVE && PlayerInfo.NUMBER in info) {
        text.append("${index + 1}   ", ForegroundColorSpan(accentInt), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    text.append(ch.name, StyleSpan(Typeface.BOLD), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    if (PlayerInfo.CLOCK in info) appendClock(text, now)
    // The picture's real quality, from the video being played (not from the channel's name), and
    // how fast the stream is coming in.
    (if (PlayerInfo.QUALITY in info) listOfNotNull(qualityLabel(), rateLabel()).joinToString(" · ") else "").takeIf { it.isNotEmpty() }?.let { q ->
        text.append("   ")
        val start = text.length
        text.append(q)
        text.setSpan(ForegroundColorSpan(0xFFF2B33D.toInt()), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(StyleSpan(Typeface.BOLD), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(android.text.style.RelativeSizeSpan(0.85f), start, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    val showNow = PlayerInfo.NOW in info
    val showLeft = PlayerInfo.LEFT in info
    if (current != null && (showNow || showLeft)) {
        val left = ((current.stop - now) / 60_000).coerceAtLeast(0)
        val leftText = if (showLeft && left > 0) "$left min left" else ""
        text.append(
            if (showNow) "\nNow   ${time(current.start)}–${time(current.stop)}   ${current.title}" + (if (leftText.isNotEmpty()) "   ·   $leftText" else "")
            else if (leftText.isNotEmpty()) "\n$leftText" else "",
        )
    }
    if (next != null && PlayerInfo.NEXT in info) {
        text.append("\nNext  ${time(next.start)}   ${next.title}")
    }
    if (current == null && next == null && (showNow || PlayerInfo.NEXT in info)) text.append("\n${ch.group}")
    val tracks = if (PlayerInfo.TRACKS in info) trackSummary() else ""
    if (tracks.isNotEmpty()) text.append("\n$tracks")

    bannerView.text = text
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showHandoffFrame(frame: android.graphics.Bitmap?) {
    if (frame == null) {
        handoffFrame?.let { it.animate().cancel(); it.visibility = View.GONE; it.setImageDrawable(null) }
        return
    }
    val view = handoffFrame ?: android.widget.ImageView(this).apply {
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        setBackgroundColor(Color.BLACK)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // Under the loading dots and the controls, over the (still black) picture.
        (playerView.overlayFrameLayout ?: root).addView(
            this,
            0,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }.also { handoffFrame = it }
    view.animate().cancel()
    view.alpha = 1f
    view.setImageBitmap(frame)
    view.visibility = View.VISIBLE
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.buildLoadingView() {
    val name = TextView(this).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = ResourcesCompat.getFont(this@buildLoadingView, R.font.inter_semibold)
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(28), dp(16), dp(28), 0)
    }
    val logo = android.widget.ImageView(this).apply {
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
    }
    val dots = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }
    loadingDots = List(3) {
        View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentInt)
            }
            alpha = 0.28f
        }.also { dot -> dots.addView(dot, LinearLayout.LayoutParams(dp(7), dp(7)).apply { setMargins(dp(4), 0, dp(4), 0) }) }
    }
    val page = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(0xFF0D0C0C.toInt())
        visibility = View.GONE
        addView(logo, LinearLayout.LayoutParams(dp(148), dp(96)))
        addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        // The small window (picture in picture, the mini player) has room for the logo only.
        addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            val small = bottom - top < dp(190)
            val want = if (small && loadingLogo.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (name.visibility != want) v.post { name.visibility = want }
        }
    }
    loadingLogo = logo
    loadingName = name
    loadingView = page
    (playerView.overlayFrameLayout ?: root).addView(
        page,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
}

/** The device has a working internet connection (not known: taken as yes). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.online(): Boolean = try {
    val cm = getSystemService(android.net.ConnectivityManager::class.java)
    val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
    caps == null && cm == null || caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
} catch (e: Exception) {
    true
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showLoading(ch: Channel) {
    val page = loadingView ?: return
    // 8.61: opened from its small picture: that picture stays on screen until this one comes (no black wait).
    val frame = PreviewHandoff.take(ch.id)
    showHandoffFrame(frame)
    page.setBackgroundColor(if (frame != null) Color.TRANSPARENT else 0xFF0D0C0C.toInt())
    loadingName.text = ch.name
    fitLoadingToControls()
    page.contentDescription = "Loading ${ch.name}"
    if (loadingLogoFor != ch.id) {
        loadingLogoFor = ch.id
        loadingLogoJob?.dispose()
        loadingLogo.setImageDrawable(null)
        loadingLogo.visibility = View.GONE
        if (ch.logo.isNotBlank()) {
            // (No logo, or its link fails: the name alone.)
            loadingLogoJob = coil.Coil.imageLoader(this).enqueue(
                coil.request.ImageRequest.Builder(this)
                    .data(ch.logo)
                    .target(
                        onSuccess = { picture ->
                            loadingLogo.setImageDrawable(picture)
                            loadingLogo.visibility = View.VISIBLE
                        },
                    )
                    .build(),
            )
        }
    }
    page.animate().cancel()
    page.alpha = 1f
    page.visibility = View.VISIBLE
    handler.removeCallbacks(loadingTick)
    handler.post(loadingTick)
}

/**
 * (9.5) The loading page's logo and name show unless something covers them: the last frame of the small picture
 * (8.61), or, on a phone, the controls, whose middle buttons sat right over the name. The dots stay (they are under
 * the buttons). Called when loading starts and whenever the controls come or go.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fitLoadingToControls() {
    if (loadingView == null) return
    val covered = handoffFrame?.visibility == View.VISIBLE ||
        pausePage?.visibility == View.VISIBLE || // (11.1) paused before the picture came: its page wrote over the logo
        (!isTvDevice && playerView.isControllerFullyVisible)
    val a = if (covered) 0f else 1f
    loadingName.alpha = a
    loadingLogo.alpha = a
}

/** The picture is there (or nothing more is tried): the loading page fades away. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hideLoading() {
    val page = loadingView ?: return
    handoffFrame?.let { f -> if (f.visibility == View.VISIBLE) f.animate().alpha(0f).setDuration(180).withEndAction { f.visibility = View.GONE; f.setImageDrawable(null) }.start() }
    handler.removeCallbacks(loadingTick)
    if (page.visibility != View.VISIBLE) return
    page.animate().alpha(0f).setDuration(220).withEndAction { page.visibility = View.GONE }.start()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showMessage(text: String) {
    messageView.text = text
    messageView.visibility = View.VISIBLE
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.hideMessage() {
    if (messageViewReady) messageView.visibility = View.GONE
}
