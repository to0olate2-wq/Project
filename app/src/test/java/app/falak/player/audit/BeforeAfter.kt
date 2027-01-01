package app.falak.player.audit

import app.falak.player.PrayerAlerts
import app.falak.player.ProgramAlerts
import app.falak.player.data.Account
import app.falak.player.data.Kind
import app.falak.player.data.ProgramAlert
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.choicePanelForTest
import app.falak.player.ui.closeCaptionStyle
import app.falak.player.ui.dismissUpNext
import app.falak.player.ui.groupFinderOpen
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
import app.falak.player.screens.morePlaylists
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

    protected fun windowsOf(prefix: String, tv: Boolean, theme: String, glass: String, look: String = "cinema") = mainScreens(if (tv) "tv" else "phone", theme = theme, watching = true, habits = true) { vm, take ->
        art(vm)
        val shoot: (String) -> Unit = { n -> settle(); take("$prefix-$n"); settle(); take("$prefix-$n") }
        vm.updateSettings { it.copy(appLook = look, windowGlass = glass) }
        morePlaylists(vm)
        ProgramAlerts.dismiss()
        vm.section = Section.HOME; shoot("home")
        vm.confirmExit = true; shoot("exit"); vm.confirmExit = false
        vm.switcherOpen = true; shoot("switcher"); vm.switcherOpen = false
        vm.updateMessage = "You have the newest version."; shoot("message"); vm.updateMessage = null
        vm.section = Section.LIVE; vm.group = ALL_FILTER
        groupFinderOpen = true; shoot("finder"); groupFinderOpen = false
        vm.recordFor = vm.index.live[1]; shoot("record"); vm.recordFor = null
        vm.editFor = vm.index.live[1]; shoot("edit"); vm.editFor = null
        val now = System.currentTimeMillis()
        ProgramAlerts.showForTest(ProgramAlert(vm.playlist!!.id, vm.index.live[1].id, vm.index.live[1].name, showNames!![2], now, now + 5_400_000))
        PrayerAlerts.showForTest(PrayerAlerts.Alert("Maghrib", "18:02", now))
        shoot("cards")
        ProgramAlerts.dismiss(); PrayerAlerts.dismiss()
        choicePanelForTest = "Windows"
        vm.screen = Screen.SETTINGS; vm.settingsPage = SettingsPage.APPEARANCE; shoot("setting")
        choicePanelForTest = null
    }

    protected fun clearPlayer(prefix: String, tv: Boolean, glass: String) = playerSteps(tv = tv, settings = { it.copy(windowGlass = glass) }) { p, take ->
        val shoot: (String) -> Unit = { n -> settle(); take("$prefix-$n") }
        shoot("controls")
        p.previewDrawer("subs"); shoot("subs")
        p.previewDrawer("size"); shoot("size")
        p.previewDrawer("sleep"); shoot("sleep")
        p.drawer.close(); shoot("after")
        p.previewPrayer()
        val ch = app.repo.currentIndex.live[1]
        ProgramAlerts.showForTest(ProgramAlert("sample", ch.id, ch.name, showNames!![2], System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 5_400_000))
        p.previewUpNext(app.repo.currentIndex.movies.first())
        p.previewDrawer("size"); shoot("all")
        p.drawer.close(); shoot("notices")
        p.playerView.hideController(); settle()
        p.previewBanner(); shoot("banner")
        p.previewCaptionStyle(); shoot("style"); p.closeCaptionStyle()
        ProgramAlerts.dismiss(); PrayerAlerts.dismiss()
        p.dismissUpNext(); p.previewBanner(); shoot("banner-alone")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaTabUp : BaBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun ba() = pagesOf("tabup", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPTvcalm : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = clearPlayer("ptv-calm", tv = true, glass = "calm")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPTvclear : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = clearPlayer("ptv-clear", tv = true, glass = "clear")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPPhcalm : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = clearPlayer("pph-calm", tv = false, glass = "calm")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPPhclear : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = clearPlayer("pph-clear", tv = false, glass = "clear")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPTabcalm : BaBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun ba() = clearPlayer("ptab-calm", tv = false, glass = "calm")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPTabclear : BaBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun ba() = clearPlayer("ptab-clear", tv = false, glass = "clear")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaPSide : BaBase() {
    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun ba() = clearPlayer("pside-clear", tv = false, glass = "clear")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaWTv : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = windowsOf("wtv", true, "dark", "calm")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaWTvC : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = windowsOf("wtvc", true, "dark", "clear", "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaWPh : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = windowsOf("wph", false, "dark", "clear")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaWPhL : BaBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun ba() = windowsOf("wphl", false, "light", "calm")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BaListTv : BaBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ba() = listOf_("ltv", tv = true)
}
