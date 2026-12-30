package app.falak.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Channel lists that go round with the remote: down on the last channel comes back to the first
 * (and, where asked, up on the first goes to the last), instead of stopping.
 */
@Stable
class FocusLoop {
    /** The item the remote is on (its index), or -1. */
    var focused by mutableIntStateOf(-1)

    /** The item to give the remote to once it is on screen, or -1. */
    var target by mutableIntStateOf(-1)
}

@Composable
fun rememberFocusLoop(): FocusLoop = remember { FocusLoop() }

/** On a list: down on the last item goes to the first; with [up], up on the first goes to the last. */
@Composable
fun Modifier.focusLoop(loop: FocusLoop, state: LazyListState, count: Int, up: Boolean = false, /** Items of the list before the first one that counts (a header). */ offset: Int = 0): Modifier {
    val scope = rememberCoroutineScope()
    return onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || count < 2) return@onPreviewKeyEvent false
        val to = when {
            e.key == Key.DirectionDown && loop.focused == count - 1 -> 0
            up && e.key == Key.DirectionUp && loop.focused == 0 -> count - 1
            else -> return@onPreviewKeyEvent false
        }
        loop.target = to
        scope.launch { state.scrollToItem(to + offset) }
        true
    }
}

/**
 * (12.0, the owner: "the remote moves oddly in films and series, goes to odd places"; measured on the TV emulator) A grid under
 * a remote. A row that isn't on the screen yet doesn't exist for Compose: Down made only its first card, and the remote went
 * from any column to the first one, row after row. Here Down and Up keep their column: the next row is brought in first,
 * then its card in the same column gets the remote. Presses that come quicker than that are counted on, none is lost.
 * Nothing on phones.
 */
class GridRemote {
    /** The card the remote is on, and the one it is on its way to (-1: none). */
    internal var at = -1
    internal var to = -1
    internal var going: Job? = null
    internal var turn = 0

    /** One for each card on the screen, used again as cards come and go (never this many at once). */
    private val cards = Array(96) { FocusRequester() }

    internal fun card(index: Int) = cards[index % cards.size]
}

@Composable
fun rememberGridRemote(): GridRemote = remember { GridRemote() }

/** On the grid; [around]: down on the last row goes back to the first card. */
@Composable
fun Modifier.gridRemote(remote: GridRemote, state: LazyGridState, count: Int, around: Boolean = false): Modifier {
    if (!isTv()) return this
    val scope = rememberCoroutineScope()
    return onPreviewKeyEvent { e ->
        val down = e.key == Key.DirectionDown
        if (e.type != KeyEventType.KeyDown || !(down || e.key == Key.DirectionUp)) return@onPreviewKeyEvent false
        val shown = state.layoutInfo.visibleItemsInfo
        val from = if (remote.to >= 0) remote.to else remote.at
        // (Not from the cards on the screen: a short last row alone there has fewer.)
        val columns = state.layoutInfo.maxSpan
        if (shown.isEmpty() || from !in 0 until count) return@onPreviewKeyEvent false
        val to = GridSteps.next(from, down, columns, count, around)
        if (to < 0) return@onPreviewKeyEvent remote.to >= 0
        // Its row is there already: Compose finds the card under this one itself.
        if (remote.to < 0 && to != 0 && shown.any { it.index == to }) return@onPreviewKeyEvent false
        // (Which press it is: one that was cut off mustn't take back where the next one is going.)
        val turn = ++remote.turn
        remote.going?.cancel()
        remote.to = to
        remote.going = scope.launch {
            try {
                if (to == 0 && down) state.scrollToItem(0)
                var tries = 0
                while (tries++ < 10) {
                    val now = state.layoutInfo.visibleItemsInfo
                    if (now.isEmpty() || now.any { it.index == to }) break
                    val row = now.first().size.height + state.layoutInfo.mainAxisItemSpacing
                    val rows = if (to > now.last().index) to / columns - now.last().index / columns else to / columns - now.first().index / columns
                    // (As far as it takes for the row to be there; the card taking the remote does the rest.)
                    try {
                        state.animateScrollBy(row.toFloat() * rows, tween(140, easing = LinearEasing))
                    } catch (e: CancellationException) {
                        // (Another press: that one's turn. The grid bringing the last card into view: once more.)
                        coroutineContext.ensureActive()
                        withFrameNanos { }
                    }
                }
                repeat(6) {
                    withFrameNanos { }
                    if (runCatching { remote.card(to).requestFocus() }.getOrDefault(false)) return@launch
                }
            } finally {
                if (remote.turn == turn) remote.to = -1
            }
        }
        true
    }
}

/** On each card of the grid. */
@Composable
fun Modifier.gridCard(remote: GridRemote, index: Int): Modifier =
    if (!isTv()) this else onFocusChanged { if (it.hasFocus) remote.at = index }.focusRequester(remote.card(index))

internal object GridSteps {
    /** The card one row down or up from [from] in the same column (the last one where the last row is shorter); -1: none. */
    fun next(from: Int, down: Boolean, columns: Int, count: Int, around: Boolean): Int = when {
        columns < 1 || from !in 0 until count -> -1
        !down -> if (from >= columns) from - columns else -1
        from / columns < (count - 1) / columns -> minOf(from + columns, count - 1)
        else -> if (around && count > 1) 0 else -1
    }
}

/**
 * On each item (before its clickable): tells the loop when the remote is on it, and takes the
 * remote when the loop comes round to it. On a row with several stops it goes to the first.
 */
@Composable
fun Modifier.loopItem(loop: FocusLoop, index: Int): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(loop.target, index) {
        if (loop.target != index) return@LaunchedEffect
        // Just scrolled into view: it may take a frame or two to be ready for the remote.
        repeat(10) {
            delay(16)
            if (runCatching { focus.requestFocus() }.isSuccess) {
                loop.target = -1
                return@LaunchedEffect
            }
        }
        loop.target = -1
    }
    return this
        .onFocusChanged { if (it.hasFocus) loop.focused = index }
        .focusRequester(focus)
}
