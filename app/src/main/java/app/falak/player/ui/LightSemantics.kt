package app.falak.player.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription

/**
 * (8.85) While any accessibility service is on (the owner's Formuler has one that reads the screen; some boxes and
 * remote apps turn one on), Compose works out, after every change, the place and words of every element on the
 * screen: on a row of posters or the TV guide that was a large part of each frame on that box (the smoothness
 * report: Region, SemanticsNode, localBoundingBoxOf). So each card and each guide box is one element named by its
 * title, not the five or six it is made of. With a screen reader (TalkBack: touch exploration on) everything stays
 * as it was, so the screen reader can still read and press every part.
 */
object ScreenReader {
    var on by mutableStateOf(false)
        private set

    /** Asked when the app comes to the front (MainActivity.onResume): a screen reader can be turned on meanwhile. */
    fun check(context: Context) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        on = am != null && am.isEnabled && am.isTouchExplorationEnabled
    }
}

/** One element for accessibility, named [label] (see [ScreenReader]); put it after the card's own click. */
fun Modifier.oneNode(label: String): Modifier =
    if (ScreenReader.on) this else this.clearAndSetSemantics { contentDescription = label }
