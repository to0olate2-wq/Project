package app.falak.player.screens

import app.falak.player.data.Kind
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.shellMode
import app.falak.player.ui.ShellMode
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (12.0) An 11-inch tablet, known by itself: every page the owner saw in the pictures, in every look, on its side and upright. */
abstract class TabletShots : TitlePageShots() {
    protected fun pause(ms: Long = 500) {
        val until = System.currentTimeMillis() + ms
        waitFor { System.currentTimeMillis() > until }
    }

    protected fun pages(vm: LibraryViewModel, name: String, shoot: (String) -> Unit) {
        fun twice(n: String) { pause(); shoot("$name-$n"); shoot("$name-$n") }
        twice("1-home")
        vm.openSection(Section.LIVE)
        twice("2-live")
        vm.openGroup(Section.LIVE, "Sports")
        pause()
        val sports = vm.index.groupsOf(Kind.LIVE).getValue("Sports")
        vm.peekAt.keys.toList().forEach { vm.peekAt.remove(it) }
        twice("3-live-group")
        check(sports.isNotEmpty())
        // Back from Live TV isn't "All channels" again: the groups are on the page all the time.
        vm.openSection(Section.MOVIES)
        twice("4-films")
        vm.openGroup(Section.MOVIES, ALL_FILTER)
        twice("5-films-all")
        openSampleSeries(vm)
        twice("6-series")
        vm.back()
        vm.openFromMenu(Screen.GUIDE)
        pause()
        vm.guidePreview = sports.first()
        twice("7-guide")
        vm.openFromMenu(Screen.SETTINGS)
        twice("8-settings")
        vm.settingsPage = SettingsPage.SOUND
        twice("9-settings-sound")
        vm.openFromMenu(Screen.MORE)
        twice("10-more")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletCinemaScreens : TabletShots() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi")
    fun side() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot -> pages(vm, "tablet", shoot) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletClassicScreens : TabletShots() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi")
    fun side() = mainScreens("phone", look = "classic", watching = true) { vm, shoot -> pages(vm, "tablet-classic", shoot) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletUprightScreens : TabletShots() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi")
    fun upright() = mainScreens("phone", look = "cinema", watching = true) { vm, shoot -> pages(vm, "tablet-upright", shoot) }
}

class TabletMenuTest {
    /** The menu stays on a film's page and in the guide on a tablet; phones and TVs are as they were. */
    @Test
    fun whereTheMenuIs() {
        for (s in listOf(Screen.GUIDE, Screen.DETAILS, Screen.SERIES, Screen.PERSON)) {
            assertEquals(ShellMode.RAIL, shellMode(true, s, tv = false, width = 1280.dp, tablet = true))
            assertEquals(ShellMode.NONE, shellMode(true, s, tv = false, width = 860.dp))
            assertEquals(ShellMode.NONE, shellMode(true, s, tv = true, width = 960.dp))
        }
        assertEquals(ShellMode.RAIL, shellMode(true, Screen.LIBRARY, tv = false, width = 800.dp, tablet = true))
        assertEquals(ShellMode.BAR, shellMode(true, Screen.LIBRARY, tv = false, width = 411.dp))
        assertEquals(ShellMode.NONE, shellMode(false, Screen.LIBRARY, tv = false, width = 1280.dp, tablet = true))
    }
}
