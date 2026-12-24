package app.falak.player.audit

import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import app.falak.player.ui.addPortalForTest
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.protoPage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", watching = true) { vm, take ->
        try {
            for (t in listOf("dark", "light")) {
                vm.updateSettings { it.copy(themeMode = t) }
                protoPage = "addtv"; take("p-tv-add-$t"); take("p-tv-add-$t")
                protoPage = "welcome"; take("p-tv-welcome-$t")
            }
            protoPage = ""
            vm.updateSettings { it.copy(themeMode = "dark") }
            vm.screen = Screen.PLAYLISTS
            addPortalForTest = true
            take("p-tv-form")
        } finally { protoPage = ""; addPortalForTest = false }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoPhoneForm : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = mainScreens("phone") { vm, take ->
        try {
            vm.screen = Screen.PLAYLISTS
            addPortalForTest = true
            take("p-phone-form")
        } finally { addPortalForTest = false }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvCinema : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("p-tv-cinema-dark", tv = true, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvClassic : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("p-tv-classic-dark", tv = true, look = "classic", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvGrid : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("p-tv-grid-dark", tv = true, look = "grid", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoPhoneCinema : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = lists("p-phone-cinema-dark", tv = false, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvNew : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", watching = false) { vm, take ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.HOME
        take("p-tv-classic-new"); take("p-tv-classic-new")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoNames : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", messy = true) { vm, take ->
        try {
            vm.updateSettings { it.copy(appLook = "classic", cleanNames = false, mergeDuplicates = false) }
            Thread.sleep(1500)
            vm.section = Section.LIVE
            vm.group = ALL_FILTER
            take("p-names-off"); Thread.sleep(500); take("p-names-off")
            vm.updateSettings { it.copy(cleanNames = true, mergeDuplicates = true) }
            Thread.sleep(1500)
            take("p-names-on"); Thread.sleep(500); take("p-names-on")
        } finally { classicFocusedForTest = null }
    }
}
