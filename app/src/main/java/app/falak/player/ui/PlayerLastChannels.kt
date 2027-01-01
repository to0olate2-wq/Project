package app.falak.player.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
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
import app.falak.player.data.mine
import app.falak.player.repo

/**
 * The channels watched last, one low line under the player's buttons on a live channel (12.0, the owner: "under the
 * control buttons, small, and it mustn't lag"; in 11.8 it was a row of its own over the picture, on ▶). It comes and goes
 * with the buttons, and ▶ on a TV opens them with the remote on it, on the channel before this one: ▶ OK goes back to it.
 *
 * Nothing of it exists until the buttons first come up on a live channel; the cards are made again only when the channels
 * have changed, after the buttons are on the screen. No pictures play in it and the provider is asked nothing (what's on
 * comes from the guide already here).
 */
class LastChannelsStrip(private val context: Context, private val big: Boolean, private val clear: Boolean = false) {
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private val sans = ResourcesCompat.getFont(context, R.font.inter_medium)
    private val sansBold = ResourcesCompat.getFont(context, R.font.inter_semibold)

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipToPadding = false
        clipChildren = false
    }

    val view = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        val side = dp(if (big) 46 else 12)
        setPadding(side, 0, side, 0)
        contentDescription = "Last channels"
        addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setOnScrollChangeListener { _, _, _, _, _ -> onMoved() }
    }

    /** [LastChannelsStrip.HEIGHT] dp and the room around it. */
    val room: Int get() = dp(HEIGHT + UNDER)
    val height: Int get() = dp(HEIGHT)
    val under: Int get() = dp(UNDER)

    private class Card(val ch: Channel, val box: View, val on: TextView)

    private var cards: List<Card> = emptyList()
    private val logos = ArrayList<coil.request.Disposable>()

    val names: List<String> get() = cards.map { it.ch.name }

    /** The card under the remote (-1: none). */
    val at: Int get() = cards.indexOfFirst { it.box.isFocused }

    var onPick: (Channel) -> Unit = {}
    var onMoved: () -> Unit = {}

    /** The cards for [list]; made again only when these are other channels, else only what's on now changes. */
    fun set(list: List<Channel>, onNow: (Channel) -> String) {
        if (list.size == cards.size && list.indices.all { list[it] === cards[it].ch || list[it] == cards[it].ch }) {
            for (c in cards) say(c.on, onNow(c.ch))
            return
        }
        clear()
        cards = list.map { ch -> make(ch, onNow(ch)) }
        for (c in cards) row.addView(c.box, LinearLayout.LayoutParams(dp(if (big) 176 else 158), dp(HEIGHT)).apply { marginEnd = dp(8) })
        // (The remote stays on the line at its ends: Right on the last one isn't a button of the row above.)
        for ((i, c) in cards.withIndex()) {
            c.box.id = View.generateViewId()
            c.box.nextFocusDownId = c.box.id
            // (The whole card, clear of the screen's edge.)
            c.box.setOnFocusChangeListener { box, on -> if (on) view.post { bring(box) } }
            if (i == 0) c.box.nextFocusLeftId = c.box.id
            if (i == cards.size - 1) c.box.nextFocusRightId = c.box.id
        }
        view.scrollTo(0, 0)
    }

    private fun bring(box: View) {
        val side = view.paddingLeft
        val from = side + box.left - view.scrollX
        val to = side + box.right - view.scrollX
        if (from < side) view.smoothScrollBy(from - side, 0) else if (to > view.width - side) view.smoothScrollBy(to - (view.width - side), 0)
    }

    fun clear() {
        logos.forEach { it.dispose() }
        logos.clear()
        row.removeAllViews()
        cards = emptyList()
    }

    /** The remote on the first card: the channel before this one. */
    fun takeFocus(): Boolean {
        view.scrollTo(0, 0)
        return cards.firstOrNull()?.box?.requestFocus() == true
    }

    private fun say(v: TextView, words: String) {
        if (v.text?.toString() == words) return
        v.text = words
        v.visibility = if (words.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun colours(rest: Int, lit: Int) = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(lit, rest))

    private fun words(t: String, size: Float, colours: ColorStateList, bold: Boolean = false) = TextView(context).apply {
        text = t
        isDuplicateParentStateEnabled = true
        setTextColor(colours)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        typeface = if (bold) sansBold else sans
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun make(ch: Channel, now: String): Card {
        val name = words(ch.name, if (big) 14f else 13f, colours(Color.WHITE, INK), bold = true)
        val on = words("", if (big) 12f else 11f, colours(0xFFCFC8BD.toInt(), 0xFF4B453D.toInt()))
        say(on, now)
        on.visibility = if (now.isEmpty()) View.GONE else View.VISIBLE
        val initials = words(initialsOf(ch.name), 12f, colours(Color.WHITE, INK), bold = true).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }
        val logo = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val url = ch.shownLogo
        if (url.isNotBlank()) {
            logos += coil.Coil.imageLoader(context).enqueue(
                coil.request.ImageRequest.Builder(context).data(url).size(dp(30))
                    .target(onSuccess = { logo.setImageDrawable(it); initials.visibility = View.GONE }).build(),
            )
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isClickable = true
            background = StateListDrawable().apply {
                fun shape(fill: Int, edge: Int) = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(fill)
                    setStroke(dp(1), edge)
                }
                addState(intArrayOf(android.R.attr.state_focused), shape(LIT, LIT))
                addState(intArrayOf(android.R.attr.state_pressed), shape(0x66F3EEE6, 0x66F3EEE6))
                addState(intArrayOf(), shape(WindowGlass.pictureInk(clear), WindowGlass.edgeInk))
            }
            setPadding(dp(8), 0, dp(10), 0)
            contentDescription = ch.name
            addView(
                FrameLayout(context).apply {
                    isDuplicateParentStateEnabled = true
                    addView(initials, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    addView(logo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                },
                LinearLayout.LayoutParams(dp(30), dp(30)),
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    isDuplicateParentStateEnabled = true
                    addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    addView(on, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) },
            )
            setOnClickListener { onPick(ch) }
        }
        return Card(ch, box, on)
    }

    private companion object {
        const val HEIGHT = 46
        const val UNDER = 14
        val LIT = 0xFFF3EEE6.toInt()
        val INK = 0xFF12100E.toInt()
    }
}

/** The channels to show under the buttons now; empty: none, or no place for them. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.lastChannels(): List<Channel> {
    if (inPip || dual != null || !onLive || controlsBox == null) return emptyList()
    // A phone on its side has no height for it: the buttons, the bar and the name fill it.
    if (!big && root.width > root.height) return emptyList()
    if (app.falak.player.data.PlayerButtons.LAST in repo.state.value.settings.playerButtonsOff) return emptyList()
    val pl = playlistHere ?: return emptyList()
    val st = repo.state.value
    return LastChannels.pick(st.recents[st.mine(pl.id)].orEmpty(), repo.currentIndex.byId, queue.getOrNull(index), repo.excludedGroups)
}

/** The strip as it should be, with the buttons on the screen: its room under them at once, its cards right after ([now]: at once). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateLastStrip(now: Boolean = false) {
    val box = controlsBox ?: return
    val list = lastChannels()
    handler.removeCallbacks(fillLastStrip)
    if (list.isEmpty()) {
        lastStrip?.view?.visibility = View.GONE
        placeControls(0)
        return
    }
    val s = lastStrip ?: LastChannelsStrip(this, big, clearWindows).also { made ->
        made.onPick = { pickLastChannel(it) }
        // (A finger moving along it keeps the buttons on the screen.)
        made.onMoved = { if (!tvLayout && playerView.isControllerFullyVisible) playerView.showController() }
        box.addView(made.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, made.height, Gravity.BOTTOM))
        lastStrip = made
    }
    placeControls(s.room)
    (s.view.layoutParams as FrameLayout.LayoutParams).let {
        it.bottomMargin = s.under - box.paddingBottom
        s.view.layoutParams = it
    }
    s.view.visibility = View.VISIBLE
    if (now) fillLastStrip.run() else handler.post(fillLastStrip)
}

/** The buttons, the bar and the name stand [room] px higher (the strip under them). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.placeControls(room: Int) {
    val box = controlsBox ?: return
    val pad = controlsPad + room
    if (box.paddingBottom == pad) return
    box.setPadding(box.paddingLeft, box.paddingTop, box.paddingRight, pad)
    // (The dark behind the buttons goes on under the strip.)
    box.findViewById<View>(androidx.media3.ui.R.id.exo_controls_background)?.let { v ->
        (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.bottomMargin = -pad
            v.layoutParams = it
        }
    }
}

/** ▶ on a live channel (TV): the buttons with the remote on the strip; false when there is no other channel to show. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openLastChannels(): Boolean {
    if (!tvLayout || lastChannels().isEmpty()) return false
    stripWanted = true
    playerView.showController()
    FreezeWatch.note("last channels opened")
    return true
}

/** The remote on the strip's first card, as soon as it has its place on the screen (Android refuses it before). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.focusLastStrip(tries: Int) {
    if (lastStrip?.takeFocus() == true) return
    if (tries <= 0) pausePill.requestFocus() else handler.postDelayed({ focusLastStrip(tries - 1) }, 16)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.fillStrip() {
    val s = lastStrip ?: return
    val list = lastChannels()
    val now = System.currentTimeMillis()
    val guide = repo.epg.value
    s.set(list) { ch -> Epg.current(guide[ch.epgKey], now)?.title.orEmpty() }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickLastChannel(ch: Channel) {
    playerView.hideController()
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
