package app.falak.player.screens

import android.view.KeyEvent
import android.view.MotionEvent
import app.falak.player.player.ScreenLayouts
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.openTwoScreens
import app.falak.player.ui.showDualHint
import app.falak.player.ui.showScreenLayouts
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 12.4: one channel full with the other in its corner, one big with the others beside it, and sets saved to open in one go. */
abstract class CornerBase : ScreenshotBase() {
    protected fun PlayerActivity.key(code: Int, times: Int = 1) = repeat(times) {
        val t = android.os.SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        dispatchKeyEvent(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, code, 0))
        settle()
    }

    protected fun PlayerActivity.screens(n: Int, heardAt: Int = 0) {
        val live = app.repo.playQueue
        previewScreens(StandIn(true, queue[index].name), listOf(6, 9, 4).take(n - 1).map { StandIn(true, live[it].name) to live[it] }, heardAt)
        settle()
    }

    protected fun remote() = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    protected fun width(r: IntArray) = r[2] - r[0]
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvCornerScreens : CornerBase() {
    @Test @Config(qualifiers = TV)
    fun tvCorner() {
        remote()
        playerSteps(tv = true) { p, shoot ->
            p.screens(2)
            val w = p.root.width
            check(width(p.rects[0]) == w && width(p.rects[1]) in w / 5..w / 3) { "the corner isn't how a TV starts: ${p.rects.map { it.toList() }}" }
            shoot("tv-corner")
            p.key(KeyEvent.KEYCODE_DPAD_RIGHT)
            check(p.heard == 1) { "Right: the sound stayed" }
            shoot("tv-corner-small-heard")
            p.key(KeyEvent.KEYCODE_DPAD_RIGHT)
            check(p.heard == 0) { "Right again: the sound stayed" }
            // OK: the panel; the small one keeps clear of it. OK: the two change places, and nothing opens as the key comes up.
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            check(p.drawer.isOpen && p.rects[1][0] < w / 2) { "the small one is under the panel: ${p.rects[1].toList()}" }
            shoot("tv-screens-panel")
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            check(!p.drawer.isOpen && p.bigAt == 1 && p.heard == 1 && width(p.rects[1]) == w && p.mainOver) { "swap: ${p.bigAt} ${p.heard}" }
            check(p.root.indexOfChild(p.panes[0].container) < p.root.indexOfChild(p.playerView)) { "the big one's window is over the small one's" }
            shoot("tv-corner-swapped")
            p.key(KeyEvent.KEYCODE_DPAD_CENTER, 2)
            check(p.bigAt == 0 && !p.mainOver) { "swapped back" }
            // Layout: the corner picked at once, kept for the next time.
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            p.key(KeyEvent.KEYCODE_DPAD_DOWN, 2)
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            p.key(KeyEvent.KEYCODE_DPAD_DOWN, 4)
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            check(p.smallCorner == ScreenLayouts.TOP_LEFT && p.screenSets.corner == ScreenLayouts.TOP_LEFT) { "corner ${p.smallCorner}" }
            shoot("tv-layout-panel")
            // Saved under a name picked from the list.
            p.key(KeyEvent.KEYCODE_BACK)
            p.key(KeyEvent.KEYCODE_DPAD_DOWN, 2)
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            shoot("tv-save-panel")
            p.key(KeyEvent.KEYCODE_DPAD_DOWN)
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            val set = p.screenSets.of("sample").single()
            check(set.name == "Matches" && set.channels.size == 2 && set.layout == ScreenLayouts.CORNER) { "$set" }
            // Back: one screen, and "Two screens" has the set.
            p.key(KeyEvent.KEYCODE_BACK)
            check(p.panes.isEmpty() && !p.mainOver && !p.isFinishing) { "Back: ${p.panes.size}" }
            p.openTwoScreens()
            settle()
            shoot("tv-two-screens-sets")
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            check(p.panes.size == 1 && p.panes[0].channel?.id == set.channels[1].id && p.queue[p.index].id == set.channels[0].id) { "the set didn't open" }
            check(p.smallCorner == ScreenLayouts.TOP_LEFT && !p.drawer.isOpen && !p.browserOpen) { "the set's layout" }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvOneBigScreens : CornerBase() {
    @Test @Config(qualifiers = TV)
    fun tvOneBig() {
        remote()
        playerSteps(tv = true) { p, shoot ->
            p.screenSets.more = ScreenLayouts.BIG
            p.screens(4)
            check(width(p.rects[0]) > 2 * width(p.rects[2])) { "none is big" }
            shoot("tv-one-big")
            p.key(KeyEvent.KEYCODE_DPAD_RIGHT)
            p.key(KeyEvent.KEYCODE_DPAD_DOWN)
            check(p.heard == 2) { "the remote is on ${p.heard}" }
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            shoot("tv-one-big-panel")
            p.key(KeyEvent.KEYCODE_DPAD_CENTER)
            check(p.bigAt == 2 && p.heard == 2) { "big: ${p.bigAt}" }
            shoot("tv-one-big-other")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneCornerScreens : CornerBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phoneCorner() = playerSteps(tv = false) { p, shoot ->
        p.screens(2)
        check(width(p.rects[0]) == width(p.rects[1])) { "a phone starts side by side" }
        p.showScreenLayouts(fromScreens = false)
        settle()
        shoot("phone-layout-panel")
        p.drawer.close()
        p.twoLayout = ScreenLayouts.CORNER
        p.applyVideoArea()
        p.showDualHint()
        settle()
        shoot("phone-corner")
        // Dragged down to the left.
        val r = p.rects[1].clone()
        val from = Pair((r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f)
        val t0 = android.os.SystemClock.uptimeMillis()
        fun touch(a: Int, f: Float, dt: Long) =
            p.touchLayer.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + dt, a, from.first + (200f - from.first) * f, from.second + (p.root.height - 150f - from.second) * f, 0))
        touch(MotionEvent.ACTION_DOWN, 0f, 0)
        for (i in 1..8) touch(MotionEvent.ACTION_MOVE, i / 8f, i * 20L)
        check(p.smallDragged != null) { "the small one doesn't follow the finger" }
        touch(MotionEvent.ACTION_UP, 1f, 200)
        settle()
        check(p.smallDragged == null && p.smallCorner == ScreenLayouts.BOTTOM_LEFT && p.screenSets.corner == ScreenLayouts.BOTTOM_LEFT) { "corner ${p.smallCorner}" }
        shoot("phone-corner-dragged")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletCornerScreens : CornerBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi")
    fun tabletCorner() = playerSteps(tv = false) { p, shoot ->
        p.screenSets.two = ScreenLayouts.CORNER
        p.screens(2)
        shoot("tablet-corner")
        p.showScreenLayouts(fromScreens = false)
        settle()
        shoot("tablet-corner-layout-panel")
    }
}
