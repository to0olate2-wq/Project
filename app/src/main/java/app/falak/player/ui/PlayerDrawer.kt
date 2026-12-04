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
 */
class PlayerDrawer(private val context: Context, private val tv: Boolean) {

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
        val action: () -> Unit,
    )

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
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 17f else 14f)
        typeface = sansBold
        letterSpacing = 0.12f
        isAllCaps = true
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private val rowsBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroller = ScrollView(context).apply {
        isVerticalScrollBarEnabled = true
        isFocusable = false
        addView(rowsBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true // taps inside don't close it
        background = GradientDrawable().apply {
            cornerRadius = dp(if (tv) 26 else 20).toFloat()
            setColor(0xB3282624.toInt())
            setStroke(dp(1), 0x2EF3EEE6)
        }
        val pad = dp(if (tv) 12 else 8)
        setPadding(pad, dp(if (tv) 18 else 12), pad, dp(if (tv) 12 else 8))
        addView(heading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(14), 0, dp(14), dp(10))
        })
        addView(line(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(dp(8), 0, dp(8), dp(6)) })
        addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    init {
        view.addView(panel, FrameLayout.LayoutParams(dp(if (tv) 430 else 320), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
    }

    private fun line() = View(context).apply { setBackgroundColor(0x24F3EEE6) }

    private var back: (() -> Unit)? = null
    private var rowViews: List<View> = emptyList()

    /** Called when the panel closes (the player gives the controls their usual timeout back). */
    var onClosed: (() -> Unit)? = null

    val isOpen: Boolean get() = view.visibility == View.VISIBLE

    /**
     * Shows [rows] under [title]; with [back], Back (and Left on a TV) returns there instead of closing.
     * [top] and [bottom] keep the panel clear of the clock and the buttons.
     */
    fun show(
        title: String,
        rows: List<Row>,
        back: (() -> Unit)? = null,
        top: Int = dp(if (tv) 112 else 64),
        bottom: Int = dp(if (tv) 150 else 96),
        /** The row the remote starts on (a list shown again after a step keeps it); else the one in use. */
        focusAt: Int = -1,
    ) {
        this.back = back
        heading.text = if (back != null) "‹  $title" else title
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
        (panel.layoutParams as FrameLayout.LayoutParams).apply {
            val side = dp(if (tv) 56 else 16)
            setMargins(side, top, side, bottom)
            panel.layoutParams = this
        }
        view.visibility = View.VISIBLE
        view.bringToFront()
        // The remote starts on the one in use (else the first).
        val start = if (focusAt >= 0) focusAt else rows.filter { it.label.isNotEmpty() }.indexOfFirst { it.checked }.coerceAtLeast(0)
        made.getOrNull(start)?.let { first -> view.post { first.requestFocus(); scroller.requestChildFocus(first, first) } }
    }

    fun close() {
        if (!isOpen) return
        view.visibility = View.GONE
        rowsBox.removeAllViews()
        rowViews = emptyList()
        back = null
        onClosed?.invoke()
    }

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
        val at = rowViews.indexOfFirst { it.isFocused }
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> rowViews.getOrNull((if (at < 0) 0 else at - 1).coerceAtLeast(0))?.requestFocus()
            KeyEvent.KEYCODE_DPAD_DOWN -> rowViews.getOrNull((at + 1).coerceAtMost(rowViews.size - 1))?.requestFocus()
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
            addState(intArrayOf(android.R.attr.state_focused), shape(0x40F3EEE6, 0x66F3EEE6))
            addState(intArrayOf(android.R.attr.state_pressed), shape(0x33F3EEE6, 0))
            addState(intArrayOf(), shape(if (r.checked) 0x1FF3EEE6 else Color.TRANSPARENT, 0))
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = r.label
                setTextColor(if (r.muted) 0xFFA59D92.toInt() else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 19f else 15f)
                typeface = if (r.checked) sansBold else sans
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            r.sub?.takeIf { it.isNotBlank() }?.let { s ->
                addView(TextView(context).apply {
                    text = s
                    setTextColor(0xFFA59D92.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tv) 15f else 12f)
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
                setTextColor(if (r.trailing != null) 0xFFA59D92.toInt() else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (r.trailing != null) (if (tv) 16f else 13f) else (if (tv) 22f else 18f))
                typeface = sans
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        }
        setOnClickListener {
            if (!r.keepOpen) close()
            r.action()
        }
    }
}
