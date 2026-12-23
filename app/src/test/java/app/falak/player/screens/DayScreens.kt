package app.falak.player.screens

import app.falak.player.data.Reminder
import app.falak.player.record.RecState
import app.falak.player.record.RecordBook
import app.falak.player.record.RecordCenter
import app.falak.player.record.Recording
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.COLLECTIONS_GROUP
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.discoverForTest
import app.falak.player.ui.peekFocusedForTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * (11.3; the owner: in the day theme the words of the small badges on the cards were dark on dark) Every small badge by
 * day, in every look: a match later today (its time, "Reminder on"), films on now ("40 min left"), a saved replay
 * ("Replay"), a collection ("3 films"). The pictures' names start with "day-".
 */
abstract class DayBase : ScreenshotBase() {
    protected fun day(layout: String, block: (LibraryViewModel, (String) -> Unit) -> Unit) {
        discoverSample = true
        // (Nothing asked of the internet: the rows are the same each time.)
        discoverForTest = mapOf("popular-MOVIE" to emptyList(), "popular-SERIES" to emptyList(), "because" to emptyList())
        try {
            mainScreens(layout, theme = "light", watching = true) { vm, shoot ->
                val pid = vm.playlist!!.id
                RecordCenter.showForTest(saved(pid, vm))
                // Home: the matches first, so the row is in the picture.
                vm.updateSettings { it.copy(homeRows = listOf("sports", "recordings", "newMovies"), homeHidden = listOf("favLive", "recentLive", "top")) }
                block(vm, shoot)
            }
        } finally {
            RecordCenter.showForTest(RecordBook())
            discoverSample = false
            discoverForTest = null
            peekFocusedForTest = null
            classicFocusedForTest = null
        }
    }

    /** The match later today gets a reminder ("Reminder on" beside its time). */
    protected fun remind(vm: LibraryViewModel) {
        val ch = vm.index.live.first { it.name == "Arena Live" }
        val match = vm.epg.value[ch.epgKey].orEmpty().first { it.title.contains(" v ") }
        app.repo.update(stamp = false) { it.copy(reminders = listOf(Reminder(vm.playlist!!.id, ch.id, ch.name, match.title, match.start, match.stop))) }
    }

    private fun saved(pid: String, vm: LibraryViewModel): RecordBook {
        val now = System.currentTimeMillis()
        val ch = vm.index.live.first { it.name == "Civic Report" }
        fun rec(id: String, title: String, replay: Boolean) = Recording(
            id = id, playlistId = pid, channelId = ch.id, channelName = ch.name, logo = ch.logo, title = title,
            start = now - 26 * 3_600_000L, stop = now - 25 * 3_600_000L, progStart = now - 26 * 3_600_000L, progStop = now - 25 * 3_600_000L,
            url = "http://127.0.0.1:1/live/x.ts", replay = replay, state = RecState.DONE, size = 900L * 1024 * 1024,
            startedAt = now - 26 * 3_600_000L, endedAt = now - 25 * 3_600_000L,
        )
        return RecordBook(recordings = listOf(rec("a", "Ocean Life", true), rec("b", "World Today", false)))
    }

    protected fun recordings(vm: LibraryViewModel, shoot: (String) -> Unit, name: String) {
        vm.screen = Screen.RECORDINGS
        shoot(name)
        vm.screen = Screen.LIBRARY
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTvCinemaScreens : DayBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun dayTvCinema() = day("tv") { vm, shoot ->
        vm.section = Section.HOME
        shoot("day-tv-cinema-1-home-match")
        // (The row comes in above the others, once it is worked out.)
        vm.marqueeStateFor(Section.HOME).requestScrollToItem(0)
        shoot("day-tv-cinema-1-home-match")
        remind(vm)
        shoot("day-tv-cinema-1b-home-reminder")
        vm.section = Section.LIVE
        shoot("day-tv-cinema-2-live-films-now")
        vm.marqueeStateFor(Section.LIVE).requestScrollToItem(3)
        shoot("day-tv-cinema-2-live-films-now")
        // The channels as a list: the row under the remote.
        peekFocusedForTest = vm.index.live.first { it.name == "Harbor News" }.id
        vm.group = ALL_FILTER
        shoot("day-tv-cinema-3-list")
        shoot("day-tv-cinema-3-list")
        vm.group = null
        vm.section = Section.MOVIES
        shoot("day-tv-cinema-4-collections")
        vm.marqueeStateFor(Section.MOVIES).requestScrollToItem(3)
        shoot("day-tv-cinema-4-collections")
        recordings(vm, shoot, "day-tv-cinema-5-recordings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayPhoneCinemaScreens : DayBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_TALL)
    fun dayPhoneCinema() = day("phone") { vm, shoot ->
        vm.section = Section.HOME
        remind(vm)
        shoot("day-phone-cinema-1-home")
        shoot("day-phone-cinema-1-home")
        vm.section = Section.LIVE
        shoot("day-phone-cinema-2-live")
        shoot("day-phone-cinema-2-live")
        vm.section = Section.MOVIES
        shoot("day-phone-cinema-3-films")
        shoot("day-phone-cinema-3-films")
        recordings(vm, shoot, "day-phone-cinema-4-recordings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTvClassicScreens : DayBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun dayTvClassic() = day("tv") { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.HOME
        shoot("day-tv-classic-1-home")
        shoot("day-tv-classic-1-home")
        remind(vm)
        // Under the first screen: the match's time and "Reminder on".
        vm.marqueeStateFor(Section.HOME).requestScrollToItem(1)
        shoot("day-tv-classic-1b-home-rows")
        shoot("day-tv-classic-1b-home-rows")
        vm.section = Section.LIVE
        shoot("day-tv-classic-2-groups")
        shoot("day-tv-classic-2-groups")
        vm.section = Section.MOVIES
        vm.group = null
        shoot("day-tv-classic-3-collections")
        vm.marqueeStateFor(Section.MOVIES).requestScrollToItem(3)
        shoot("day-tv-classic-3-collections")
        // The list of films: time left, NEW, how far.
        vm.group = ALL_FILTER
        shoot("day-tv-classic-4-films-list")
        shoot("day-tv-classic-4-films-list")
        recordings(vm, shoot, "day-tv-classic-5-recordings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayPhoneClassicScreens : DayBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE_TALL)
    fun dayPhoneClassic() = day("phone") { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.HOME
        remind(vm)
        shoot("day-phone-classic-1-home")
        shoot("day-phone-classic-1-home")
        vm.section = Section.LIVE
        shoot("day-phone-classic-2-groups")
        shoot("day-phone-classic-2-groups")
        vm.section = Section.MOVIES
        shoot("day-phone-classic-3-films")
        shoot("day-phone-classic-3-films")
        recordings(vm, shoot, "day-phone-classic-4-recordings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTvGridScreens : DayBase() {
    @Test @Config(qualifiers = ScreenshotBase.TV)
    fun dayTvGrid() = day("tv") { vm, shoot ->
        vm.updateSettings { it.copy(appLook = "grid") }
        classicFocusedForTest = vm.index.live.getOrNull(1)?.id
        vm.section = Section.LIVE
        shoot("day-tv-grid-1-live")
        shoot("day-tv-grid-1-live")
        vm.section = Section.MOVIES
        shoot("day-tv-grid-2-films")
        shoot("day-tv-grid-2-films")
        vm.group = COLLECTIONS_GROUP
        shoot("day-tv-grid-3-collections")
        shoot("day-tv-grid-3-collections")
        recordings(vm, shoot, "day-tv-grid-4-recordings")
    }
}
