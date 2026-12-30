package app.falak.player.screens

import android.view.KeyEvent
import app.falak.player.data.Kind
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** 12.0: in the TV guide, another group is always one press away, a channel playing small or not. */
abstract class GuideGroupsShots : ScreenshotBase() {
    protected fun pause(ms: Long = 500) {
        val until = System.currentTimeMillis() + ms
        waitFor { System.currentTimeMillis() > until }
    }

    /** The remote, not a finger (rows can't take the focus in touch mode). */
    protected fun remote() = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    protected fun open(vm: LibraryViewModel) {
        vm.guideGroup = "Sports"
        vm.guidePreview = vm.index.groupsOf(Kind.LIVE).getValue("Sports").first()
        vm.screen = Screen.GUIDE
        pause(900)
    }

    protected fun press(code: Int) {
        val d = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val e = KeyEvent(action, code)
            if (d != null) d.dispatchKeyEvent(e) else shownActivity!!.dispatchKeyEvent(e)
        }
        pause(250)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGuideGroupsScreens : GuideGroupsShots() {
    @Test @Config(qualifiers = TV)
    fun groups() { remote(); walk() }

    private fun walk() = mainScreens("tv") { vm, shoot ->
        open(vm)
        shoot("tv-12-guide-group")
        // Down into the rows, then Left: past the channel's name the groups open.
        shownActivity!!.window.decorView.requestFocus(android.view.View.FOCUS_DOWN)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        var tries = 0
        while (ShadowDialog.getLatestDialog()?.isShowing != true && tries++ < 10) press(KeyEvent.KEYCODE_DPAD_LEFT)
        check(ShadowDialog.getLatestDialog()?.isShowing == true) { "Left on a channel's name in the guide didn't open the groups" }
        shoot("tv-12-guide-groups-open")
        check(vm.guidePreview != null) { "The channel playing small was closed" }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneGuideGroupsScreens : GuideGroupsShots() {
    @Test @Config(qualifiers = PHONE_TALL)
    fun groups() = mainScreens("phone") { vm, shoot ->
        open(vm)
        shoot("phone-12-guide-group")
        vm.guidePreview = null
        vm.guideGroup = null
        pause()
        shoot("phone-12-guide-all")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletGuideGroupsScreens : GuideGroupsShots() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi")
    fun groups() = mainScreens("phone") { vm, shoot ->
        open(vm)
        shoot("tablet-12-guide-group")
    }
}
