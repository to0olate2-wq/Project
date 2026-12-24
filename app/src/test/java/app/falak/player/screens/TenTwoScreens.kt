package app.falak.player.screens

import app.falak.player.ProgramAlerts
import androidx.compose.runtime.MutableState
import app.falak.player.data.Playlist
import app.falak.player.data.ProgramAlert
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (10.2) A reminder that started a moment ago: the card counts down to switching. */
private fun startedReminder() = ProgramAlert(
    playlistId = "sample", channelId = "none", channelName = "Pulse Sports 1 HD",
    title = "Alpine Tour: Final", start = System.currentTimeMillis() - 500, stop = System.currentTimeMillis() + 2 * 3_600_000L,
)

/** (10.2) A 320 dp phone: the top bar's buttons all fit (the playlist's name is cut first); "Automatic" fits. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSmallTopBarScreens : ScreenshotBase() {
    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun phoneSmallTopBar() = mainScreens("phone", watching = true) { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "cinema") }
        morePlaylists(vm)
        // A long playlist name, as in the audit's picture where the last buttons went off the screen.
        // (Its setter is private: the state behind it is set directly.)
        @Suppress("UNCHECKED_CAST")
        val open = LibraryViewModel::class.java.getDeclaredField("playlist\$delegate")
            .apply { isAccessible = true }.get(vm) as MutableState<Playlist?>
        open.value = open.value?.copy(name = "Audit Arabic Family")
        settle()
        shoot("small-1-home")
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.APPEARANCE
        settle()
        shoot("small-2-look")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneReminderSwitchScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneReminderSwitch() = mainScreens("phone", watching = true) { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "cinema") }
        ProgramAlerts.showForTest(startedReminder())
        settle()
        shoot("remind-1-phone-switching")
        ProgramAlerts.showForTest(null)
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.REMINDERS
        settle()
        shoot("remind-2-phone-setting")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvReminderSwitchScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun tvReminderSwitch() = mainScreens("tv", watching = true) { vm, shoot ->
        ProgramAlerts.showForTest(startedReminder())
        settle()
        shoot("remind-3-tv-switching")
        ProgramAlerts.showForTest(null)
        vm.screen = Screen.SETTINGS
        vm.settingsPage = SettingsPage.REMINDERS
        settle()
        shoot("remind-4-tv-setting")
    }
}
