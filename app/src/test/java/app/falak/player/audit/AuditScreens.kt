package app.falak.player.audit

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// One class a set of pages (a JVM each, see ScreenshotBase).

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvglass", tv = true, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phoneglass", tv = false, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = lists("smallglass", tv = false, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvcinema", tv = true, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phonecinema", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = lists("smallcinema", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvclassic", tv = true, look = "classic")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phoneclassic", tv = false, look = "classic")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = lists("smallclassic", tv = false, look = "classic")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGridLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvgrid", tv = true, look = "grid")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvBigGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvbigglass", tv = true, look = "glass", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = lists("bigglass", tv = false, look = "glass", font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = lists("sideglass", tv = false, look = "glass")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LightGlassLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("lightglass", tv = false, look = "glass", theme = "light")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletLists : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun audit() = lists("tablet", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletUpLists : AuditBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi") fun audit() = lists("tabletup", tv = false, look = "cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h1900dp-port-xhdpi") fun audit() = pages("tvpages", tv = true, look = "glass", font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePages : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h2400dp-port-xhdpi") fun audit() = pages("phonepages", tv = false, look = "glass", font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallPages : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h2400dp-port-xhdpi") fun audit() = pages("smallpages", tv = false, look = "glass", font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigPages : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h2600dp-port-xhdpi") fun audit() = pages("bigpages", tv = false, look = "glass", font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletPages : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun audit() = pages("tabletpages", tv = false, look = "glass", font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidePages : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = pages("sidepages", tv = false, look = "glass", font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvWindows0 : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = windowsOfPages("tvw", tv = true, look = "glass", part = 0)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallWindows0 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = windowsOfPages("smallw", tv = false, look = "glass", part = 0)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigWindows0 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = windowsOfPages("bigw", tv = false, look = "glass", font = 1.5f, part = 0)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvWindows1 : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h1900dp-port-xhdpi") fun audit() = windowsOfPages("tvw", tv = true, look = "glass", part = 1)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallWindows1 : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h2400dp-port-xhdpi") fun audit() = windowsOfPages("smallw", tv = false, look = "glass", part = 1)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigWindows1 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h2600dp-port-xhdpi") fun audit() = windowsOfPages("bigw", tv = false, look = "glass", font = 1.5f, part = 1)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvWindows2 : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h1900dp-port-xhdpi") fun audit() = windowsOfPages("tvw", tv = true, look = "glass", part = 2)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallWindows2 : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h2400dp-port-xhdpi") fun audit() = windowsOfPages("smallw", tv = false, look = "glass", part = 2)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigWindows2 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h2600dp-port-xhdpi") fun audit() = windowsOfPages("bigw", tv = false, look = "glass", font = 1.5f, part = 2)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvWindows3 : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = windowsOfPages("tvw", tv = true, look = "glass", part = 3)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallWindows3 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = windowsOfPages("smallw", tv = false, look = "glass", part = 3)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigWindows3 : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = windowsOfPages("bigw", tv = false, look = "glass", font = 1.5f, part = 3)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvLive : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertv-live", tv = true, live = true, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvFilm : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertv-film", tv = true, live = false, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvBigLive : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertvbig-live", tv = true, live = true, font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvBigFilm : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertvbig-film", tv = true, live = false, font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSideLive : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = playing("playerside-live", tv = false, live = true, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSideFilm : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = playing("playerside-film", tv = false, live = false, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSmallSideLive : AuditBase() {
    @Test @Config(qualifiers = "w568dp-h320dp-land-xhdpi") fun audit() = playing("playersmallside-live", tv = false, live = true, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSmallSideFilm : AuditBase() {
    @Test @Config(qualifiers = "w568dp-h320dp-land-xhdpi") fun audit() = playing("playersmallside-film", tv = false, live = false, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpLive : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerup-live", tv = false, live = true, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpFilm : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerup-film", tv = false, live = false, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpBigLive : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerupbig-live", tv = false, live = true, font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpBigFilm : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerupbig-film", tv = false, live = false, font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTabletLive : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun audit() = playing("playertablet-live", tv = false, live = true, font = 1f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTabletFilm : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun audit() = playing("playertablet-film", tv = false, live = false, font = 1f)
}
