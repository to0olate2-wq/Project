package app.falak.player.screens

import app.falak.player.record.RecState
import app.falak.player.record.RecordCenter
import app.falak.player.repo
import app.falak.player.screens.ScreenshotBase.Companion.PHONE
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.recordSelectForTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 12.5: matches written in the names of channels on the Sports page; the saved recordings picked together, in order, and deleted when old. */
abstract class TwelveFiveBase : SportsBase() {
    init {
        fun at(hours: Double) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(System.currentTimeMillis() + (hours * 3_600_000).toLong()))
        eventNames = listOf(
            "PPV 01 | Harbour FC vs City Rovers",
            "PPV 02 | Stonebridge Town vs Marlow United @ ${at(-0.6)} GMT",
            "PPV 03 | Northgate vs Ferry Rovers @ ${at(4.0)} GMT",
            "PPV 04 | UFN 88: Moreno vs Dussault | 22:00",
            "PPV 05 | NBA: Delta Hawks @ Summit Wolves 19:30",
            "PPV 06 | نجوم الميناء ضد اتحاد الوادي",
            "PPV 07 | No event",
        )
    }

    protected fun sports(vm: LibraryViewModel) {
        vm.listAtForTest = System.currentTimeMillis()
        assertEquals("the event channels", 7, vm.index.live.count { it.group == "Match events" })
        open(vm)
    }

    /** More saved ones than the sample has, one of them kept. */
    protected fun recordings() {
        val book = sampleRecordings()
        val one = book.recordings.first()
        val more = listOf("Cup Final" to "Pulse Sports 1", "Harbour Lights" to "Civic Report", "Quiet Coast" to "Wild Earth", "Morning Show" to "Atlas News")
            .mapIndexed { i, (title, channel) ->
                one.copy(id = "m$i", title = title, channelName = channel, size = (i + 1) * 900L * 1024 * 1024, startedAt = one.startedAt - (i + 6) * 86_400_000L, endedAt = one.endedAt - (i + 6) * 86_400_000L - i * 7 * 60_000L, progStart = one.progStart - (i + 6) * 86_400_000L, keep = i == 0)
            }
        RecordCenter.showForTest(book.copy(recordings = book.recordings + more))
    }

    protected fun picking(block: () -> Unit) {
        recordSelectForTest = setOf("a", "m1", "m2")
        settle()
        try {
            block()
        } finally {
            recordSelectForTest = null
            settle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvTwelveFiveScreens : TwelveFiveBase() {
    @Test @Config(qualifiers = TV)
    fun tvTwelveFive() = mainScreens("tv", look = "cinema") { vm, shoot ->
        sports(vm)
        shoot("tf-1-tv-sports")
        recordings()
        vm.screen = Screen.RECORDINGS
        settle()
        shoot("tf-2-tv-recordings")
        picking { shoot("tf-3-tv-select") }
        vm.updateSettings { it.copy(recordSort = "LARGEST", recordKeepDays = 30) }
        settle()
        // (Nothing here is that old: all still there.)
        assertEquals(8, RecordCenter.book.value.recordings.count { it.state == RecState.DONE || it.state == RecState.FAILED })
        shoot("tf-4-tv-largest")
        vm.openSettingsPage(SettingsPage.RECORDINGS)
        settle()
        shoot("tf-5-tv-settings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneTwelveFiveScreens : TwelveFiveBase() {
    @Test @Config(qualifiers = PHONE)
    fun phoneTwelveFive() = mainScreens("phone", look = "glass") { vm, shoot ->
        sports(vm)
        shoot("tf-6-phone-sports")
        swipeUp()
        swipeUp()
        shoot("tf-7-phone-sports-down")
        recordings()
        vm.screen = Screen.RECORDINGS
        settle()
        shoot("tf-8-phone-recordings")
        picking { shoot("tf-9-phone-select") }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletTwelveFiveScreens : TwelveFiveBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletTwelveFive() = mainScreens("phone", theme = "light", look = "cinema") { vm, shoot ->
        sports(vm)
        shoot("tf-10-tablet-sports")
        recordings()
        vm.screen = Screen.RECORDINGS
        settle()
        picking { shoot("tf-11-tablet-select") }
        assertTrue(app.repo.state.value.settings.recordKeepDays == 0)
    }
}
