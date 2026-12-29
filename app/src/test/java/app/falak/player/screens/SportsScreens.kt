package app.falak.player.screens

import app.falak.player.data.Channel
import app.falak.player.data.Program
import app.falak.player.repo
import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.dayStart
import app.falak.player.ui.openSports
import app.falak.player.ui.sportsParts
import app.falak.player.ui.sportsWindowForTest
import app.falak.player.ui.startsIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** (11.7) A guide with matches of every kind, long names and Arabic ones among them. */
private fun matches(live: List<Channel>): Map<String, List<Program>> {
    val now = System.currentTimeMillis()
    val h = 3_600_000L
    fun p(from: Double, to: Double, title: String, desc: String = "") = Program(now + (from * h).toLong(), now + (to * h).toLong(), title, desc)
    val by = mapOf(
        "Pulse Sports 1" to listOf(
            p(-0.75, 1.25, "LIVE: Premier Cup: Harbour FC v City Rovers", "Both sides need the points on the last day of the season."),
            p(2.0, 4.0, "Premier Cup: Riverton v Old Castle"), p(24.0, 26.0, "Football: Westbrook v Highland"),
        ),
        "Pulse Sports 2" to listOf(p(-0.75, 1.25, "Harbour FC vs. City Rovers"), p(5.0, 7.0, "الدوري المصري: نسور الوادي ضد صقور الساحل الشمالي")),
        "Arena Live" to listOf(
            p(-1.0, 1.0, "Harbour FC v City Rovers"), p(1.2, 3.0, "Moreno v Dussault", "ATP quarter-final."),
            p(25.0, 27.0, "Northside Athletic Football Club v Valley United Wanderers of the West"),
        ),
        "Fairway Golf" to listOf(p(-0.5, 1.5, "NBA: Eastbay Bears v Lakeside Kings")),
        "Racing Line" to listOf(p(3.0, 4.5, "Coastal Grand Prix: Qualifying"), p(-3.0, -1.0, "Riverton v Old Castle")),
    )
    return live.associate { it.epgKey to by[it.name].orEmpty().sortedBy { p -> p.start } }
}

abstract class SportsBase : ScreenshotBase() {
    protected fun open(vm: LibraryViewModel) {
        app.repo.showGuideForTest(matches(vm.index.live))
        vm.toggleAlertWord("Riverton")
        vm.openSports()
        assertEquals(Screen.SPORTS, vm.screen)
        settle()
    }

    protected fun window(which: String, block: () -> Unit) {
        sportsWindowForTest = which
        settle()
        try {
            block()
        } finally {
            sportsWindowForTest = ""
            settle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSportsScreens : SportsBase() {
    @Test @Config(qualifiers = TV)
    fun tvSports() = mainScreens("tv", look = "cinema") { vm, shoot ->
        vm.section = Section.LIVE
        open(vm)
        shoot("sp-1-tv")
        window("add") { shoot("sp-2-tv-add") }
        window("channels") { shoot("sp-3-tv-channels") }
        // Back: the lists as they were.
        vm.closePage()
        settle()
        assertEquals(Screen.LIBRARY to Section.LIVE, vm.screen to vm.section)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSportsLightScreens : SportsBase() {
    @Test @Config(qualifiers = TV)
    fun tvSportsLight() = mainScreens("tv", theme = "light", look = "classic", watching = true) { vm, shoot ->
        open(vm)
        shoot("sp-4-tv-classic-light")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSportsGridScreens : SportsBase() {
    @Test @Config(qualifiers = TV)
    fun tvSportsGrid() = mainScreens("tv", look = "grid") { vm, shoot ->
        // No matches: said, with the way to the guide's settings.
        app.repo.showGuideForTest(vm.index.live.associate { it.epgKey to listOf(Program(System.currentTimeMillis() - 1000, System.currentTimeMillis() + 3_600_000, "World Today", "")) })
        vm.screen = Screen.SPORTS
        settle()
        shoot("sp-5-tv-grid-none")
        open(vm)
        shoot("sp-6-tv-grid")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSportsScreens : SportsBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneSports() = mainScreens("phone", look = "cinema") { vm, shoot ->
        open(vm)
        shoot("sp-7-phone")
        window("channels") { shoot("sp-8-phone-channels") }
        swipeUp()
        shoot("sp-9-phone-down")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSportsLightScreens : SportsBase() {
    @Test @Config(qualifiers = "w320dp-h533dp-port-xhdpi")
    fun phoneSmallSports() = mainScreens("phone", theme = "light", look = "classic") { vm, shoot ->
        open(vm)
        shoot("sp-10-phone-small")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSportsSideScreens : SportsBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phoneSideSports() = mainScreens("phone", look = "cinema") { vm, shoot ->
        open(vm)
        shoot("sp-11-phone-side")
    }
}

/** The page's parts and the words for "when". */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SportsPartsTest {
    @Test
    fun byDay() {
        val noon = dayStart(System.currentTimeMillis(), 0) + 12 * 3_600_000L
        val h = 3_600_000L
        fun m(title: String, from: Long, to: Long) = app.falak.player.data.Sports.Match(title, noon + from, noon + to, emptyList(), Program(noon + from, noon + to, title, ""))
        val parts = sportsParts(listOf(m("a", -h, h), m("b", 2 * h, 4 * h), m("c", 13 * h, 15 * h)), noon)
        assertEquals(listOf("Live now", "Later today", "Tomorrow"), parts.map { it.first })
        assertEquals(listOf("a", "b", "c"), parts.flatMap { it.second }.map { it.title })
        assertTrue(sportsParts(emptyList(), noon).isEmpty())
        assertEquals("Starts in 45 min", startsIn(45 * 60_000L))
        assertEquals("Starts in 2 h", startsIn(2 * h))
        assertEquals("Starts in 3 h 10 min", startsIn(3 * h + 10 * 60_000L))
    }
}
