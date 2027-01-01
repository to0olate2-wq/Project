package app.falak.player.audit

import app.falak.player.PrayerAlerts
import app.falak.player.ProgramAlerts
import app.falak.player.data.Account
import app.falak.player.data.Kind
import app.falak.player.data.ProgramAlert
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures of the same pages in two versions, for the owner. */
abstract class BaBase : AuditBase() {
    private fun art(vm: LibraryViewModel) {
        val wide = listOf("lake", "canyon", "night", "valley", "pier", "beach", "city", "desert")
        fun file(n: String) = File(app.filesDir, "wide-$n.jpg").also { f ->
            if (!f.exists()) javaClass.classLoader!!.getResourceAsStream("readme/wide-$n.jpg")!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        }
        for ((i, ch) in (vm.index.movies + vm.index.series).withIndex()) vm.heroArt[ch.id] = "file://" + file(wide[i % wide.size]).path
    }

    protected fun pagesOf(prefix: String, tv: Boolean, look: String, font: Float = 1f) {
        RuntimeEnvironment.setFontScale(font)
        mainScreens(if (tv) "tv" else "phone", watching = true, habits = true) { vm, take ->
            art(vm)
            val shoot: (String) -> Unit = { n -> settle(); take("$prefix-$n"); Thread.sleep(300); settle(); take("$prefix-$n") }
            app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
            vm.updateSettings { it.copy(appLook = look) }
            ProgramAlerts.dismiss()
            vm.section = Section.HOME; shoot("home")
            vm.section = Section.MOVIES; vm.group = null; shoot("films")
            vm.openDetails(vm.index.movies.first()); shoot("film")
            vm.openDetails(vm.index.movies[1]); shoot("film2")
            vm.screen = Screen.LIBRARY
            vm.section = Section.LIVE; shoot("live")
            vm.group = ALL_FILTER; shoot("live-all")
            vm.screen = Screen.GUIDE; shoot("guide")
            vm.guidePreview = vm.index.live[1]; shoot("guide-small"); vm.guidePreview = null
            vm.screen = Screen.SETTINGS; vm.settingsPage = SettingsPage.APPEARANCE; shoot("look")
            vm.screen = Screen.GROUPS; shoot("groups")
            vm.screen = Screen.LIBRARY
            vm.section = Section.HOME
            vm.query = "harb"; shoot("search"); vm.query = ""
            val now = System.currentTimeMillis()
            val live = vm.index.live
            ProgramAlerts.showForTest(ProgramAlert(vm.playlist!!.id, live[1].id, live[1].name, showNames!![2], now, now + 5_400_000))
            PrayerAlerts.showForTest(PrayerAlerts.Alert("Maghrib", "18:02", now))
            vm.showAccountForTest(Account(expires = now + 3 * 86_400_000L))
            shoot("cards")
            ProgramAlerts.dismiss(); PrayerAlerts.dismiss()
        }
    }

    protected fun listOf_(prefix: String, tv: Boolean) = player(tv = tv, live = true, browser = true) { take -> settle(); take("$prefix-list") }
    protected fun upNext(prefix: String, tv: Boolean) = playerSteps(tv = tv, live = false) { p, take ->
        val shoot: (String) -> Unit = { n -> settle(); take("$prefix-$n") }
        shoot("controls")
        p.previewUpNext(app.repo.currentIndex.movies.first()); shoot("upnext")
        p.previewDrawer("subs"); shoot("upnext-panel")
        p.previewPrayer()
        val ch = app.repo.currentIndex.live[2]
        ProgramAlerts.showForTest(ProgramAlert("sample", ch.id, ch.name, showNames!![2], System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 5_400_000))
        shoot("cards-panel")
        p.previewDrawer("none"); shoot("cards")
        ProgramAlerts.dismiss(); PrayerAlerts.dismiss()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaTab : BaBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun ba() = pagesOf("tab", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaTabUp : BaBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun ba() = pagesOf("tabup", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPhone : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = pagesOf("ph", tv = false, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPhoneCinema : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = pagesOf("phc", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaBig : BaBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun ba() = pagesOf("big", tv = false, look = "cinema", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaTv : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = pagesOf("tv", tv = true, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaTvCinema : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = pagesOf("tvc", tv = true, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaListTab : BaBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun ba() = listOf_("ptab", tv = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaNextTab : BaBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun ba() = upNext("ptab", tv = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaListPh : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = listOf_("pph", tv = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaNextPh : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = upNext("pph", tv = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaListTv : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = listOf_("ptv", tv = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaNextTv : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = upNext("ptv", tv = true)
}
