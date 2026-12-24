package app.falak.player.audit

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvCinemaDark : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-cinema-dark", tv = true, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvClassicDark : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-classic-dark", tv = true, look = "classic", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvGridDark : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-grid-dark", tv = true, look = "grid", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPagesTvDark : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = pages("tv-pages-dark", tv = true, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPhoneCinemaDark : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = lists("phone-cinema-dark", tv = false, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPhoneClassicDark : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = lists("phone-classic-dark", tv = false, look = "classic", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPagesPhoneDark : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = pages("phone-pages-dark", tv = false, look = "cinema", theme = "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvCinemaLight : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-cinema-light", tv = true, look = "cinema", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvClassicLight : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-classic-light", tv = true, look = "classic", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookTvGridLight : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = lists("tv-grid-light", tv = true, look = "grid", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPagesTvLight : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = pages("tv-pages-light", tv = true, look = "cinema", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPhoneCinemaLight : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = lists("phone-cinema-light", tv = false, look = "cinema", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPhoneClassicLight : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = lists("phone-classic-light", tv = false, look = "classic", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPagesPhoneLight : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = pages("phone-pages-light", tv = false, look = "cinema", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayTvLive : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = playing("tv-play-live", tv = true, live = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayTvFilm : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = playing("tv-play-film", tv = true, live = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayPhoneLive : AuditBase() {
    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun look() = playing("phone-play-live", tv = false, live = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayPhoneFilm : AuditBase() {
    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun look() = playing("phone-play-film", tv = false, live = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayPhoneupLive : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = playing("phoneup-play-live", tv = false, live = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayPhoneupFilm : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = playing("phoneup-play-film", tv = false, live = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayTvLiveClassic : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = playing("tv-play-live-classic", tv = true, live = true, look = "classic")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookPlayTvLiveLight : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = playing("tv-play-live-light", tv = true, live = true, theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookFirstTv : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun look() = mainScreens("tv", watching = false) { vm, take ->
        try {
            vm.updateSettings { it.copy(appLook = "classic", cleanNames = true, mergeDuplicates = true) }
            vm.section = app.falak.player.ui.Section.HOME
            take("n-tv-classic-new"); take("n-tv-classic-new")
            vm.updateSettings { it.copy(appLook = "cinema") }
            vm.section = app.falak.player.ui.Section.LIVE
            vm.group = null
            vm.spotlight[app.falak.player.ui.Section.LIVE] = vm.index.live[2]
            take("n-tv-cinema-live"); take("n-tv-cinema-live")
            app.falak.player.ui.phoneAddressForTest = "192.168.1.20:8765"
            for (t in listOf("dark", "light")) {
                vm.updateSettings { it.copy(themeMode = t) }
                vm.askAddPlaylist()
                take("n-tv-add-$t"); take("n-tv-add-$t")
            }
            vm.updateSettings { it.copy(themeMode = "dark") }
            app.falak.player.ui.typePlaylistForTest = true
            take("n-tv-type")
            app.falak.player.ui.typePlaylistForTest = false
            app.falak.player.ui.Guide.auto = true
            app.repo.update(stamp = false) { it.copy(playlists = emptyList(), settings = it.settings.copy(seenVersion = "")) }
            take("n-tv-welcome"); take("n-tv-welcome")
        } finally {
            app.falak.player.ui.phoneAddressForTest = null
            app.falak.player.ui.typePlaylistForTest = false
            app.falak.player.ui.Guide.auto = false
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookFirstPhone : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun look() = mainScreens("phone", watching = false) { vm, take ->
        vm.updateSettings { it.copy(appLook = "classic") }
        vm.section = app.falak.player.ui.Section.HOME
        take("n-phone-classic-new"); take("n-phone-classic-new")
        vm.section = app.falak.player.ui.Section.MOVIES
        vm.group = vm.index.groupsOf(app.falak.player.data.Kind.MOVIE).keys.first()
        take("n-phone-category"); take("n-phone-category")
        vm.askAddPlaylist()
        take("n-phone-add")
    }
}
