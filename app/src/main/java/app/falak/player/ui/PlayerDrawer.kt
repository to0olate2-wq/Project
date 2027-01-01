package app.falak.player.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import app.falak.player.R

/**
 * (8.71, the owner OK'd the pictures) Every list the player opens — subtitles, audio, speed, sleep, picture size,
 * the player itself — is one see-through panel on the right, the picture still playing beside it. A heading, a
 * line, the choices (the one in use ticked, the ones that open more with ›), and Back to return.
 *
 * On a TV the remote stays in the panel: [handleKey] moves along the rows itself (the player's buttons behind it
 * never take the focus), Left or Back go back one step, OK picks.
 *
 * (10.7, the owner: its place must be expected) always at the right, from the top of the screen to its bottom, one width
 * for every list (it floated under the clock, as tall as its rows). Under the heading, what plays and the choice in use;
 * at the foot, what the remote does (TV); ✕ on phones.
 *
 * (11.6) The questions and figures too (Record, "Back in…", Cast, Stream info, Sound timing, "Still watching?"…): they
 * were windows of Android's own, another look on every device. [show]'s note is words over the rows (or on their own).
 *
 * (12.3, the owner) The glass of every other window ([WindowGlass]; nothing of the controls is drawn behind it, see
 * `controlsBesidePanel`), and on phones and tablets as tall as its rows: three of them stood on a screen-high empty panel.
 * On a TV it keeps the screen's height, so its place stays the expected one (10.7).
 */
class PlayerDrawer(private val context: Context, private val tv: Boolean, private val accent: Int = 0xFFFF5A36.toInt(), private val clear: () -> Boolean = { false }) {

    class Row(
        val label: String,
        val sub: String? = null,
        val checked: Boolean = false,
        /** Opens more (a second list or a window): shown with ›. */
        val more: Boolean = false,
        val muted: Boolean = false,
        /** What the row says on its right instead of › or ✓ ("+0.0 s"). */
        val trailing: String? = null,
        /** Keeps the panel open after the row is picked (it shows another list itself). */
        val keepOpen: Boolean = false,
        /** (12.4) A line icon before the words (0: none). */
        val icon: Int = 0,
        val action: () -> Unit,
    )

    /** How wide it stands, its right margin with it (px). */
    val room: Int get() = dp(if (tv) 372 + 48 else 340 + 12)

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private val sans = ResourcesCompat.getFont(context, R.font.inter_medium)
    private val sansBold = ResourcesCompat.getFont(context, R.font.inter_semibold)

    /** The whole screen: a tap outside the panel closes it. */
    val view: FrameLayout = FrameLayout(context).apply {
        visibility = View.GONE
        isClickable = true
        setOnClickListener { close() }
    }

    private val heading = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 20f else 18f)
        typeface = sansBold
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    /** What plays, and the choice in use. */
    private val under = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 13f else 12f)
        typeface = sans
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    /** Phones: closes the panel. */
    private val closeButton = TextView(context).apply {
        text = "✕"
        contentDescription = "Close"
        setTextColor(0xFFD9D2C7.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        gravity = Gravity.CENTER
        visibility = if (tv) View.GONE else View.VISIBLE
        setOnClickListener { close() }
    }

    /** TV: what the remote does here. */
    private val hint = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = sans
        maxLines = 2
        visibility = if (tv) View.VISIBLE else View.GONE
    }

    private val rowsBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    /** (11.6) Words over the rows: what is asked, or the figures. */
    private val noteView = TextView(context).apply {
        setTextColor(0xFFE8E2D8.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 16f else 14f)
        setLineSpacing(0f, 1.3f)
        typeface = sans
        visibility = View.GONE
        val h = dp(if (tv) 16 else 12)
        setPadding(h, dp(8), h, dp(12))
    }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(noteView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(rowsBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private val scroller = ScrollView(context).apply {
        isVerticalScrollBarEnabled = true
        isFocusable = false
        addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private val glass = GradientDrawable().apply {
        cornerRadius = dp(WindowGlass.PANEL_CORNER_DP).toFloat()
        setColor(WindowGlass.pictureInk(clear()))
        setStroke(dp(1), WindowGlass.edgeInk)
    }

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true // taps inside don't close it
        background = glass
        val pad = dp(if (tv) 12 else 10)
        setPadding(pad, dp(if (tv) 18 else 12), pad, dp(if (tv) 26 else 8))
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(heading)
            addView(under, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(closeButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(if (tv) 14 else 12), 0, dp(if (tv) 14 else 0), dp(if (tv) 12 else 8))
        })
        addView(line(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(dp(8), 0, dp(8), dp(6)) })
        // The rows take the height between the heading and the hint, and scroll there.
        addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(14), dp(10), dp(14), 0)
        })
    }

    init {
        val lp = FrameLayout.LayoutParams(dp(if (tv) 372 else 340), if (tv) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        // (TV: the safe area, 27 dp and 48 dp.)
        // (11.1) Down past the buttons, which stood out under its edge; its writing stays inside the safe area.
        if (tv) lp.setMargins(0, dp(27), dp(48), dp(8)) else lp.setMargins(dp(12), dp(12), dp(12), dp(12))
        view.addView(panel, lp)
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (isOpen) onPlaced?.invoke() }
    }

    private fun line() = View(context).apply { setBackgroundColor(0x24F3EEE6) }

    private var back: (() -> Unit)? = null

    /** Told once when the list shown now is closed or gives way to another one. */
    private var gone: (() -> Unit)? = null
    private var rowViews: List<View> = emptyList()

    /** The quiet words' colour on the glass as it is now. */
    private var quiet = WindowGlass.quietInk(false)

    /** The row the remote is on, kept here too: a row that lost the focus to something behind the panel is not forgotten. */
    private var current = 0

    /** Puts the remote on [row] (also just after Android left the remote for touch, when a plain request does nothing). */
    private fun take(row: View) {
        rowViews.indexOf(row).takeIf { it >= 0 }?.let { current = it }
        if (!row.requestFocus() && tv) row.requestFocusFromTouch()
    }

    /** Told when the panel has its size (the controls it stands over go by it). */
    var onPlaced: (() -> Unit)? = null

    /** Where it ends, down the screen (px). */
    val foot: Int get() = panel.bottom

    /** Called when the panel closes (the player gives the controls their usual timeout back). */
    var onClosed: (() -> Unit)? = null

    val isOpen: Boolean get() = view.visibility == View.VISIBLE

    /**
     * Shows [rows] under [title]; with [back], Back (and Left on a TV) returns there instead of closing.
     * [about] is the line under the heading.
     */
    fun show(
        title: String,
        rows: List<Row>,
        back: (() -> Unit)? = null,
        about: String = "",
        /** The row the remote starts on (a list shown again after a step keeps it); else the one in use. */
        focusAt: Int = -1,
        /** Words over the rows; changed as it is open by [say]. */
        note: CharSequence? = null,
        /** Called once this list is closed, or another one takes its place (the same one shown again isn't another). */
        gone: (() -> Unit)? = null,
    ) {
        // (Picked in Settings meanwhile, or not: the glass as it is now.)
        quiet = WindowGlass.quietInk(clear())
        glass.setColor(WindowGlass.pictureInk(clear()))
        under.setTextColor(quiet)
        hint.setTextColor(quiet)
        val before = this.gone
        this.gone = gone
        if (before != null && before !== gone) before()
        this.back = back
        heading.text = if (back != null) "‹  $title" else title
        // (A phone: the heading goes a step back, as the arrow in front of it says.)
        heading.setOnClickListener(if (back != null && !tv) View.OnClickListener { goBack() } else null)
        heading.isClickable = back != null && !tv
        under.text = about
        under.visibility = if (about.isEmpty()) View.GONE else View.VISIBLE
        noteView.text = note ?: ""
        noteView.visibility = if (note.isNullOrEmpty()) View.GONE else View.VISIBLE
        val leave = "◀ or Back " + if (back != null) "one step back" else "close"
        hint.text = if (rows.any { it.label.isNotEmpty() }) "▲ ▼ move  ·  OK pick  ·  $leave" else leave
        rowsBox.removeAllViews()
        val made = ArrayList<View>()
        // A line only between rows: none first, last or twice (a list with no tracks of its own).
        val tidy = rows.filterIndexed { i, r ->
            r.label.isNotEmpty() || (i > 0 && rows[i - 1].label.isNotEmpty() && rows.drop(i + 1).any { it.label.isNotEmpty() })
        }
        for (r in tidy) {
            if (r.label.isEmpty()) {
                rowsBox.addView(line(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(dp(8), dp(6), dp(8), dp(6)) })
                continue
            }
            val v = rowView(r)
            made += v
            rowsBox.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        rowViews = made
        // (11.6) A narrow phone (320 dp): the panel no wider than the screen.
        val room = context.resources.configuration.screenWidthDp - if (tv) 96 else 24
        panel.layoutParams = panel.layoutParams.apply { width = dp((if (tv) 372 else 340).coerceAtMost(room.coerceAtLeast(240))) }
        scroller.scrollTo(0, 0)
        view.visibility = View.VISIBLE
        view.bringToFront()
        // The remote starts on the one in use (else the first).
        val start = if (focusAt >= 0) focusAt else rows.filter { it.label.isNotEmpty() }.indexOfFirst { it.checked }.coerceAtLeast(0)
        current = start
        // Only words: the panel itself has the remote (the button behind it stayed lit).
        panel.isFocusable = tv && made.isEmpty()
        if (android.os.Build.VERSION.SDK_INT >= 26) panel.defaultFocusHighlightEnabled = false
        if (panel.isFocusable) view.post { if (isOpen && rowViews === made) take(panel) }
        made.getOrNull(start)?.let { first ->
            // (10.7, seen on the TV emulator: the panel opened with no row lit) never `scroller.requestChildFocus(first, …)`:
            // the row isn't the scroller's own child, and Android then takes the focus away from it again.
            view.post { take(first) }
            view.postDelayed({
                if (isOpen && rowViews === made) {
                    if (tv && made.none { it.isFocused }) take(first)
                    // The one in use in view, further down a long list (a phone's rows take no focus by touch).
                    if (!tv || first.isFocused) first.requestRectangleOnScreen(android.graphics.Rect(0, 0, first.width, first.height), true)
                }
            }, 80)
        }
    }

    fun close() {
        if (!isOpen) return
        view.visibility = View.GONE
        rowsBox.removeAllViews()
        rowViews = emptyList()
        back = null
        val told = gone
        gone = null
        onClosed?.invoke()
        told?.invoke()
    }

    /** The words over the rows, changed while the list stays as it is (a count, figures that move). */
    fun say(note: CharSequence) {
        noteView.text = note
        noteView.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
    }

    /** The row the remote is on. */
    val focusedRow: Int get() = current

    /** Back (and Left): one list back, or closed. */
    fun goBack() {
        val b = back
        if (b != null) b() else close()
    }

    /** The remote while the panel is open: true when the key was for the panel. */
    fun handleKey(event: KeyEvent): Boolean {
        if (!isOpen) return false
        val code = event.keyCode
        val nav = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT ||
            code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
        if (!nav) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val at = rowViews.indexOfFirst { it.isFocused }.takeIf { it >= 0 } ?: current.coerceIn(0, (rowViews.size - 1).coerceAtLeast(0))
        when (code) {
            // Only words, longer than the screen: the remote moves them.
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (rowViews.isEmpty()) {
                scroller.smoothScrollBy(0, dp(if (code == KeyEvent.KEYCODE_DPAD_UP) -120 else 120))
            } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
                rowViews.getOrNull((at - 1).coerceAtLeast(0))?.let { take(it) }
                // Back at the first row: the words over it are in view again.
                if (at <= 1 && noteView.visibility == View.VISIBLE) scroller.smoothScrollTo(0, 0)
            } else {
                rowViews.getOrNull((at + 1).coerceAtMost(rowViews.size - 1))?.let { take(it) }
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (event.repeatCount == 0) goBack()
            KeyEvent.KEYCODE_DPAD_RIGHT -> {}
            else -> if (event.repeatCount == 0) (rowViews.getOrNull(at) ?: rowViews.firstOrNull())?.performClick()
        }
        return true
    }

    private fun rowView(r: Row): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        minimumHeight = dp(if (tv) 56 else 48)
        val padH = dp(if (tv) 16 else 12)
        setPadding(padH, dp(if (tv) 10 else 8), padH, dp(if (tv) 10 else 8))
        background = StateListDrawable().apply {
            fun shape(fill: Int, edge: Int) = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(fill)
                if (edge != 0) setStroke(dp(1), edge)
            }
            // (10.7, as in the picture the owner OK'd) TV: the row under the remote is light, its words dark.
            addState(intArrayOf(android.R.attr.state_focused), if (tv) shape(0xFFE8E2D8.toInt(), 0) else shape(0x40F3EEE6, 0x66F3EEE6))
            addState(intArrayOf(android.R.attr.state_pressed), shape(0x33F3EEE6, 0))
            addState(intArrayOf(), shape(if (r.checked) 0x1FF3EEE6 else Color.TRANSPARENT, 0))
        }
        if (r.icon != 0) {
            addView(android.widget.ImageView(context).apply {
                setImageResource(r.icon)
                imageTintList = words(if (r.muted) quiet else Color.WHITE, DARK)
                isDuplicateParentStateEnabled = true
            }, LinearLayout.LayoutParams(dp(if (tv) 22 else 20), dp(if (tv) 22 else 20)).apply { marginEnd = dp(13) })
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isDuplicateParentStateEnabled = true
            addView(TextView(context).apply {
                text = r.label
                isDuplicateParentStateEnabled = true
                setTextColor(words(if (r.muted) quiet else Color.WHITE, DARK))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 18f else 15f)
                typeface = if (r.checked) sansBold else sans
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            r.sub?.takeIf { it.isNotBlank() }?.let { s ->
                addView(TextView(context).apply {
                    text = s
                    isDuplicateParentStateEnabled = true
                    setTextColor(words(quiet, DARK_QUIET))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 13f else 12f)
                    typeface = sans
                    setSingleLine()
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            }
        }
        addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val end = r.trailing ?: when {
            r.checked -> "✓"
            r.more -> "›"
            else -> null
        }
        if (end != null) {
            addView(TextView(context).apply {
                text = end
                isDuplicateParentStateEnabled = true
                setTextColor(if (r.trailing == null && r.checked) words(accent, DARK) else words(quiet, DARK_QUIET))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (r.trailing != null) (if (tv) 16f else 13f) else (if (tv) 22f else 18f))
                typeface = sans
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        }
        setOnClickListener {
            if (!r.keepOpen) close()
            r.action()
        }
    }

    /** Words that turn dark on the light row under the remote (a TV; a phone's rows stay dark). */
    private fun words(rest: Int, focused: Int) = if (!tv) android.content.res.ColorStateList.valueOf(rest) else android.content.res.ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(focused, rest),
    )

    private companion object {
        val DARK = 0xFF171513.toInt()
        val DARK_QUIET = 0xFF5E574E.toInt()
    }
}
