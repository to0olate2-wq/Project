package app.falak.player.screens

import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.PlayerActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** (11.6) The questions and figures of the player in its own panel, where Android's windows were. */
abstract class WindowScreens : ScreenshotBase() {
    protected fun windows(player: PlayerActivity, shoot: (String) -> Unit, name: String) {
        for (what in listOf("record", "hop", "sound", "info", "speech", "still")) {
            player.previewDrawer(what)
            settle()
            check(player.drawerReady && player.drawer.isOpen) { "\"$what\" didn't open in the panel" }
            check(ShadowDialog.getLatestDialog()?.isShowing != true) { "\"$what\" still opens a window of Android's" }
            shoot("$name-$what")
        }
        // Back at "Still watching?" means someone is there: nothing stops, and it isn't asked again at once.
        check(player.stillAsking) { "\"Still watching?\" isn't asking" }
        player.drawer.goBack()
        check(!player.stillAsking && !player.drawer.isOpen) { "Back didn't answer \"Still watching?\"" }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvWindowScreens : WindowScreens() {
    @Test @Config(qualifiers = TV)
    fun tvPanels() {
        playerSteps(tv = true) { player, shoot -> windows(player, shoot, "e6-tv") }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneWindowScreens : WindowScreens() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phonePanels() {
        playerSteps(tv = false) { player, shoot -> windows(player, shoot, "e6-phone") }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneUprightWindowScreens : WindowScreens() {
    @Test @Config(qualifiers = PHONE)
    fun phoneUprightPanels() {
        playerSteps(tv = false) { player, shoot -> windows(player, shoot, "e6-upright") }
    }
}
