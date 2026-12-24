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
class ProtoPhoneForm : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = mainScreens("phone", theme = "light") { vm, take ->
        try {
            vm.screen = Screen.PLAYLISTS
            addPortalForTest = true
            take("p-phone-form")
        } finally { addPortalForTest = false }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtoTvGrid : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("p-tv-grid-dark", tv = true, look = "grid", theme = "dark")
}
