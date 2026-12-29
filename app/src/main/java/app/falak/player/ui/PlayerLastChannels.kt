package app.falak.player.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import app.falak.player.FreezeWatch
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.LastChannels
import app.falak.player.data.Program
import app.falak.player.data.mine
import app.falak.player.repo

/**
 * (11.8, the owner: "the last few channels at the bottom, press one and it opens", shape A of the pictures) TV: ▶ on a
 * live channel brings up a row of the channels watched last, over the picture, which stays clear. It starts on the one
 * before this (▶ then OK goes back to it); OK plays, ▲ the controls, Back or ▼ closes, and it goes by itself.
 *
 * Nothing of it exists until it is asked for: made at the first ▶, emptied when it closes, no pictures playing, no
 * questions to the provider (what's on comes from the guide already here). It never takes Android's focus, so the
 * controls and lists behind it are as they were: [handleKey] moves the light card itself.
 */
class LastChannelsRow(private val context: Context) {
    class Card(val ch: Channel, val now: Program?)

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private val sans = ResourcesCompat.getFont(context, R.font.inter_medium)
    private val sansBold = ResourcesCompat.getFont(context, R.font.inter_semibold)

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(SIDE), 0, dp(SIDE), 0)
    }
    private val scroller = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6080706.toInt(), 0x99080706.toInt(), 0x00080706))
        setPadding(0, dp(56), 0, dp(27))
        val top = LinearLayout(context).apply {
            gravity = Gravity.BOTTOM
            setPadding(dp(SIDE), 0, dp(SIDE), dp(12))
            addView(words("Last channels", 16f, Color.WHITE, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(words("OK play  ·  ▲ controls  ·  Back close", 13f, 0xFFD9D2C7.toInt()))
        }
        addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun words(t: String, size: Float, colour: Int, bold: Boolean = false) = TextView(context).apply {
        text = t
        setTextColor(colour)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        typeface = if (bold) sansBold else sans
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }

    private class Drawn(val card: Card, val box: View, val name: TextView, val on: TextView?, val line: AlongLine?, val initials: TextView)

    private var drawn: List<Drawn> = emptyList()
    private val logos = ArrayList<coil.request.Disposable>()

    /** The card under the remote. */
    var at = 0
        private set

    val isOpen: Boolean get() = view.visibility == View.VISIBLE
    val names: List<String> get() = drawn.map { it.card.ch.name }

    var onPick: (Channel) -> Unit = {}
    var onControls: () -> Unit = {}
    var onClose: () -> Unit = {}

    fun show(cards: List<Card>, nowMs: Long) {
        empty()
        drawn = cards.map { c ->
            make(c, nowMs).also { row.addView(it.box, LinearLayout.LayoutParams(dp(CARD), dp(84)).apply { marginEnd = dp(GAP) }) }
        }
        at = 0
        scroller.scrollTo(0, 0)
        drawn.forEachIndexed { i, d -> light(d, i == 0) }
        view.visibility = View.VISIBLE
        view.bringToFront()
    }

    fun hide() {
        if (!isOpen) return
        view.visibility = View.GONE
        empty()
    }

    private fun empty() {
        logos.forEach { it.dispose() }
        logos.clear()
        row.removeAllViews()
        drawn = emptyList()
    }

    /** The remote while the row is open: true when the key was for it. Any other key closes it and does its own job. */
    fun handleKey(event: KeyEvent): Boolean {
        if (!isOpen) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) move(1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (down && event.repeatCount == 0) drawn.getOrNull(at)?.let { onPick(it.card.ch) }
            KeyEvent.KEYCODE_DPAD_UP -> if (down && event.repeatCount == 0) onControls()
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (down && event.repeatCount == 0) onClose()
            else -> return false
        }
        return true
    }

    private fun move(by: Int) {
        val to = (at + by).coerceIn(0, (drawn.size - 1).coerceAtLeast(0))
        if (to == at) return
        light(drawn[at], false)
        at = to
        light(drawn[to], true)
        // Three cards stay in view before it, as far as there are any.
        scroller.smoothScrollTo(((to - 3).coerceAtLeast(0)) * dp(CARD + GAP), 0)
    }

    private fun light(d: Drawn, on: Boolean) {
        d.box.isSelected = on
        (d.box.background as GradientDrawable).apply {
            setColor(if (on) LIT else 0xD91B1917.toInt())
            setStroke(dp(1), if (on) LIT else 0x2EFFFFFF)
        }
        d.name.setTextColor(if (on) INK else Color.WHITE)
        d.on?.setTextColor(if (on) 0xFF4B453D.toInt() else 0xFFCFC8BD.toInt())
        d.initials.setTextColor(if (on) INK else Color.WHITE)
        d.line?.lit(on)
    }

    private fun make(c: Card, nowMs: Long): Drawn {
        val name = words(c.ch.name, 14f, Color.WHITE, bold = true).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }
        val on = c.now?.let { p -> words(p.title, 13f, Color.WHITE).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START } }
        val line = c.now?.let { p ->
            AlongLine(context, ((nowMs - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f))
        }
        val initials = words(initialsOf(c.ch.name), 16f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER }
        val logo = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val url = c.ch.shownLogo
        if (url.isNotBlank()) {
            logos += coil.Coil.imageLoader(context).enqueue(
                coil.request.ImageRequest.Builder(context).data(url).size(dp(46))
                    .target(onSuccess = { logo.setImageDrawable(it); initials.visibility = View.GONE }).build(),
            )
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat() }
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = listOfNotNull(c.ch.name, c.now?.title).joinToString(", ")
            addView(
                FrameLayout(context).apply {
                    addView(initials, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    addView(logo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                },
                LinearLayout.LayoutParams(dp(46), dp(46)),
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    if (on != null) addView(on, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
                    if (line != null) addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)).apply { topMargin = dp(7) })
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) },
            )
        }
        return Drawn(c, box, name, on, line, initials)
    }

    /** How far the programme on now is. */
    private class AlongLine(context: Context, private val done: Float) : View(context) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private var on = false
        fun lit(on: Boolean) {
            this.on = on
            invalidate()
        }
        override fun onDraw(canvas: android.graphics.Canvas) {
            val r = height / 2f
            paint.color = if (on) 0x26000000 else 0x38FFFFFF
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
            paint.color = if (on) INK else Color.WHITE
            if (done > 0f) canvas.drawRoundRect(0f, 0f, (width * done).coerceAtLeast(r * 2), height.toFloat(), r, r, paint)
        }
    }

    private companion object {
        const val SIDE = 48
        const val CARD = 207
        const val GAP = 12
        val LIT = 0xFFF3EEE6.toInt()
        val INK = 0xFF12100E.toInt()
    }
}

/** ▶ on a live channel (TV): the row, or false when there is no other channel to show. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openLastChannels(): Boolean {
    if (!tvLayout || inPip || dual != null || !onLive) return false
    val pl = playlistHere ?: return false
    val st = repo.state.value
    val found = LastChannels.pick(st.recents[st.mine(pl.id)].orEmpty(), repo.currentIndex.byId, queue.getOrNull(index), repo.excludedGroups)
    if (found.isEmpty()) return false
    val r = lastRow ?: LastChannelsRow(this).also { made ->
        made.onPick = { pickLastChannel(it) }
        made.onControls = {
            closeLastChannels()
            playerView.showController()
        }
        made.onClose = { closeLastChannels() }
        root.addView(made.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        lastRow = made
    }
    val now = System.currentTimeMillis()
    val guide = repo.epg.value
    bannerView.visibility = View.GONE
    r.show(found.map { LastChannelsRow.Card(it, Epg.current(guide[it.epgKey], now)) }, now)
    keepLastChannels()
    FreezeWatch.note("last channels opened (${found.size})")
    return true
}

/** It goes by itself a while after the last key. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.keepLastChannels() {
    handler.removeCallbacks(hideLastRow)
    handler.postDelayed(hideLastRow, 8_000)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.closeLastChannels() {
    val r = lastRow ?: return
    handler.removeCallbacks(hideLastRow)
    r.hide()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickLastChannel(ch: Channel) {
    closeLastChannels()
    if (ch.id == queue.getOrNull(index)?.id) return
    val group = repo.currentIndex.groupsOf(Kind.LIVE)[ch.group]?.takeIf { ch.group !in repo.excludedGroups }
    val (list, at) = LastChannels.listFor(ch, queue, previous?.first, group)
    saveProgress()
    rememberPrevious()
    queue = list
    repo.playQueue = list
    index = at
    retried = false
    resumePositionMs = C.TIME_UNSET
    playlistHere?.let { repo.addRecent(it.id, ch.id) }
    playCurrent(showInfo = true)
}
