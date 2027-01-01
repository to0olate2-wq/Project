package app.falak.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * (12.3, the owner: windows "not in tune"; he saw two levels of glass on pictures and asked for both, his to pick, the calm one
 * at first) Every window of the app is one material: one colour, one edge, two corners. They were six: solid, 94 %, 90 %, 85 %,
 * 80 % and 70 %, in four blacks.
 *
 * Settings → Look & start → Windows (`Settings.windowGlass`): "calm" or "clear". A window over the playing picture lets more of
 * it through than one over the app's own pages, whose words would show between its own.
 *
 * It is a tint only: Android can't blur a playing picture behind a window on these devices.
 */
object WindowGlass {
    const val CALM = "calm"
    const val CLEAR = "clear"

    fun isClear(setting: String) = setting == CLEAR

    /** The one dark of every window that is always dark (over a picture; the notices). */
    val INK = Color(0xFF181614)

    /** The hairline round it. */
    val EDGE = Color(0x2EF3EEE6)

    /** A card, a notice, a question. */
    val CARD = RoundedCornerShape(16.dp)

    /** A list as tall as the screen, at a side. */
    const val PANEL_CORNER_DP = 24
    val PANEL = RoundedCornerShape(PANEL_CORNER_DP.dp)

    /** How solid it is over a playing picture (white behind "clear" still leaves its words over 4.5:1). */
    fun overPicture(clear: Boolean) = if (clear) 0.66f else 0.84f

    /** How solid it is over the app's pages. */
    fun overPage(clear: Boolean) = if (clear) 0.9f else 0.97f

    /** The same over the picture, for the player's own (non-Compose) views. */
    fun pictureInk(clear: Boolean): Int = INK.copy(alpha = overPicture(clear)).toArgb()

    val edgeInk: Int = EDGE.toArgb()

    /** Quiet words on it: a step brighter when more of the picture comes through. */
    fun quietInk(clear: Boolean): Int = if (clear) 0xFFD6CFC4.toInt() else 0xFFB4ABA0.toInt()
}

/** "clear" is picked. */
internal val LocalClearWindows = staticCompositionLocalOf { false }

/** What stands behind the windows here is the playing picture (the player), not the app's pages. */
internal val LocalOverPicture = staticCompositionLocalOf { false }

/** Under the windows here stand words and buttons (a phone's controls are up): hardly anything comes through. */
internal val LocalOverControls = staticCompositionLocalOf { false }

/** A window that is always dark: notices, and everything over the playing picture. */
@Composable
internal fun Modifier.windowGlass(shape: Shape = WindowGlass.CARD, edge: Color = WindowGlass.EDGE): Modifier {
    val clear = LocalClearWindows.current
    val alpha = when {
        LocalOverControls.current -> WindowGlass.overPage(false)
        LocalOverPicture.current -> WindowGlass.overPicture(clear)
        else -> WindowGlass.overPage(clear)
    }
    return this.clip(shape).background(WindowGlass.INK.copy(alpha = alpha), shape).border(1.dp, edge, shape)
}

/** A window over the app's pages, in the page's own colours (light by day). */
@Composable
internal fun Modifier.pageWindow(shape: Shape = WindowGlass.CARD): Modifier =
    this.clip(shape).background(pageWindowColor(), shape).border(1.dp, Hairline, shape)

@Composable
internal fun pageWindowColor(): Color = Ink2.copy(alpha = WindowGlass.overPage(LocalClearWindows.current))

/**
 * The app's own question window (the same name and arguments as Material's, which `ui` files don't import): the glass, edge and
 * corners of every other window.
 */
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(BorderStroke(1.dp, Hairline), WindowGlass.CARD),
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = WindowGlass.CARD,
        containerColor = pageWindowColor(),
        properties = properties,
    )
}
