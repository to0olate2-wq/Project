package app.falak.player.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.ReadOnlyComposable

/**
 * (11.1) Every text of the app goes through here (it has the name and arguments of Material's own Text, which the
 * files of this folder used before). It is Material's Text, but for one thing: a long Arabic name that ends in "…".
 *
 * Cutting an Arabic word gives its last letter another shape, often a wider one, so the cut line can be a few pixels
 * wider than its place. The text is then drawn at the wrong place: under a film "الفيل والبحر الجزء الثاني…" showed as
 * "ان…" alone, or lost half of its first letter. Such a name is cut a little shorter, until it fits.
 */
@Composable
internal fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    // (11.4) Read from across the room: a TV's small writing is a little larger ([forTv]).
    val asked = if (fontSize.isSp) fontSize else style.fontSize
    val bigger = if (isTv() && asked.isSp) forTv(asked.value) else 0f
    // (12.2, the owner: "the writing doesn't fit its buttons") A size of its own and no line height: every such text, from
    // the 11 sp of a badge up, took the page's 24 sp lines. A small badge stood as tall as it was wide, the words of a
    // button floated in it, and two lines of small writing were a line apart. The line goes with the size now.
    val lineHeight = if (!lineHeight.isSp && fontSize.isSp) (fontSize.value * LINE).sp else lineHeight
    if (bigger > 0f) {
        val high = if (lineHeight.isSp) lineHeight else style.lineHeight
        Words(
            text, modifier, color, bigger.sp, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign,
            if (high.isSp) (high.value + bigger - asked.value).sp else lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style,
        )
    } else {
        Words(
            text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign,
            lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style,
        )
    }
}

/** A line's height for its letters' size, where the text doesn't say. */
internal const val LINE = 1.36f

/** What a size of 13 sp or less is on a TV (0: as it is). Half the words of a page were 12 sp or smaller there. */
private fun forTv(sp: Float): Float = when {
    sp < 10f -> 0f
    sp <= 13f -> sp + 1f
    else -> 0f
}

@Composable
private fun Words(
    text: String,
    modifier: Modifier,
    color: Color,
    fontSize: TextUnit,
    fontStyle: FontStyle?,
    fontWeight: FontWeight?,
    fontFamily: FontFamily?,
    letterSpacing: TextUnit,
    textDecoration: TextDecoration?,
    textAlign: TextAlign?,
    lineHeight: TextUnit,
    overflow: TextOverflow,
    softWrap: Boolean,
    maxLines: Int,
    minLines: Int,
    onTextLayout: ((TextLayoutResult) -> Unit)?,
    style: TextStyle,
) {
    val arabic = hasArabic(text)
    if (!arabic || overflow != TextOverflow.Ellipsis || !startsRightToLeft(text)) {
        androidx.compose.material3.Text(
            text, if (arabic && maxLines == 1) modifier.oneLineHigh(lineHeight, style) else modifier, color, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
            textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
            minLines = minLines, onTextLayout = onTextLayout, style = style,
        )
        return
    }
    val fit = remember(text) { FittedName(text) }
    var shown by fit.shown
    androidx.compose.material3.Text(
        shown, (if (maxLines == 1) modifier.oneLineHigh(lineHeight, style) else modifier).drawWithContent { if (!fit.wrong) drawContent() }, color, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
        fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
        softWrap = softWrap, maxLines = maxLines, minLines = minLines, style = style,
        onTextLayout = { result ->
            val laid = result.layoutInput.text.text
            val last = result.lineCount - 1
            // A cut line fills its place: one that starts before it, ends after it or is pushed away from its left is wrong.
            val from = result.getLineLeft(last)
            val wrong = result.isLineEllipsized(last) &&
                (from < 0f || from > result.size.width * 0.2f || result.getLineRight(last) > result.size.width + 0.5f)
            // (Wider again, as when the screen turns: the whole name is tried first.)
            val room = result.layoutInput.constraints.maxWidth
            // (12.2) Twice at most: where a page measures its texts in two widths at every frame, the whole name came back each
            // time, was cut again, and was never drawn (an Arabic group's name was missing in Arrange groups).
            val wider = room > fit.room && fit.room > 0 && fit.again < 2
            fit.room = room
            if (wider && laid != text) fit.again++
            val name = laid.trimEnd('\u200F', '…', ' ')
            val end = result.getLineEnd(last, visibleEnd = true)
            val kept = if (end < name.length) end - 1 else minOf(name.length - 1, name.length * 85 / 100)
            fit.wrong = when {
                wider && laid != text -> { shown = text; true }
                // Each time at least a letter shorter; with none left to take off, it is drawn as it is.
                wrong && kept > 0 -> { if (laid == shown) shown = name.substring(0, kept).trimEnd() + DOTS; true }
                else -> false
            }
            onTextLayout?.invoke(result)
        },
    )
}

/**
 * The Arabic letters come from a font of the device with taller lines than the app's own, whatever line height is asked
 * for: a card with an Arabic name was taller than the ones beside it, its rating lower than theirs, and in a block of a
 * fixed height the last line was cut. One line of it takes the height it was given, as a line in Latin letters does.
 */
private fun Modifier.oneLineHigh(lineHeight: TextUnit, style: TextStyle): Modifier {
    val asked = if (lineHeight.isSp) lineHeight else style.lineHeight
    if (!asked.isSp) return this
    return layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minHeight = 0))
        val h = minOf(p.height, asked.roundToPx())
        layout(p.width, h) { p.place(0, (h - p.height) / 2) }
    }
}

private fun hasArabic(text: String): Boolean = text.any { it in '\u0590'..'\u08FF' || it in '\uFB1D'..'\uFEFC' }

/** (11.1) Heights that hold writing grow with the device's text size (they cut the last line, or hid the buttons). */
@Composable
@ReadOnlyComposable
internal fun Dp.withText(most: Float = 1.3f): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, most)

/** (12.2) The height of what scrolls in a window: [most], less on a screen as low as a TV's, where windows ran from edge to edge. */
@Composable
@ReadOnlyComposable
internal fun windowRoom(most: Dp): Dp = minOf(most, (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp)

/** Writing with no room to grow: the device's text size counts only up to [scale]. */
@Composable
@ReadOnlyComposable
internal fun TextUnit.atMost(scale: Float): TextUnit = LocalDensity.current.fontScale.let { if (it > scale) this * (scale / it) else this }

/** The dots after a cut Arabic name, on its left: the mark after them (not drawn) keeps them with the Arabic. */
private const val DOTS = "…\u200F"

/** A long Arabic name on its way to the length that fits ([Text]). */
private class FittedName(text: String) {
    val shown = mutableStateOf(text)
    var room = 0
    var again = 0
    var wrong = false
}
