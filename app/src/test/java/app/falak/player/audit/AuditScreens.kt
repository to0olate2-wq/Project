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
class ProtoNames : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", messy = true) { vm, take ->
        try {
            vm.updateSettings { it.copy(appLook = "classic", cleanNames = false, mergeDuplicates = true) }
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
