package app.falak.player.screens

import app.falak.player.ui.BarTabs
import app.falak.player.ui.Section
import app.falak.player.ui.arrangeBarForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (10.4) The phone bar across the width; seven tabs on a 411 dp phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneBarScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun phoneBar() = mainScreens("phone", look = "cinema", watching = true, ramadan = true) { vm, shoot ->
        settle()
        shoot("bar-1-five")
        vm.updateSettings {
            BarTabs.save(it, "cinema", listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.SERIES, BarTabs.FAVORITES, BarTabs.MORE))
        }
        settle()
        shoot("bar-2-seven")
        arrangeBarForTest = true
        settle()
        shoot("bar-3-arrange")
        arrangeBarForTest = false
        settle()
        // (10.4) Arabic names under posters stand at the right.
        vm.section = Section.SERIES
        vm.group = "مسلسلات رمضان 2027"
        settle()
        shoot("bar-5-arabic")
        shoot("bar-5-arabic")
    }
}

/** (10.4) A 320 dp phone holds five; the top bar's circles apart. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSmallBarScreens : ScreenshotBase() {
    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun phoneSmallBar() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot ->
        vm.updateSettings {
            BarTabs.save(it, "cinema", listOf(BarTabs.HOME, BarTabs.LIVE, BarTabs.GUIDE, BarTabs.MOVIES, BarTabs.SERIES, BarTabs.FAVORITES, BarTabs.MORE))
        }
        settle()
        shoot("bar-4-small")
    }
}
