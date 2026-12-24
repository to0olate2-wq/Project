package app.falak.player.audit

import app.falak.player.ui.Section
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvNew : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", watching = false) { vm, take ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = Section.HOME
        take("tv-classic-new"); take("tv-classic-new")
    }
}
