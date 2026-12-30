package app.falak.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import kotlinx.coroutines.delay

/**
 * (12.0) A box to type in that a TV's remote passes over like any button: OK puts the cursor in it and brings the keyboard.
 * "Choose a group" opened with the keyboard over its groups and the remote inside it, and Down through "Edit groups" stopped
 * at the keyboard too (the emulator; the search box on top has worked this way since 8.63). On touch: a box like any other.
 */
class TypeBox(internal val tv: Boolean) {
    internal var typing by mutableStateOf(false)
    internal val field = FocusRequester()
    internal var had = false
}

@Composable
fun rememberTypeBox(): TypeBox {
    val tv = isTv()
    val box = remember(tv) { TypeBox(tv) }
    LaunchedEffect(box, box.typing) {
        if (box.tv && box.typing) {
            delay(40)
            runCatching { box.field.requestFocus() }
        }
    }
    return box
}

/** The box around the words. */
@Composable
fun Modifier.typeBox(box: TypeBox, shape: Shape): Modifier =
    if (!box.tv || box.typing) this else focusRing(shape).clip(shape).clickable { box.typing = true }

/** The text field in it. */
fun Modifier.typeField(box: TypeBox): Modifier = this
    .focusRequester(box.field)
    .focusProperties { canFocus = !box.tv || box.typing }
    .onFocusChanged {
        if (it.isFocused) {
            box.had = true
        } else if (box.had) {
            box.had = false
            box.typing = false
        }
    }
