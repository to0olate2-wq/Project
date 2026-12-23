package app.falak.player.audit

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// One class a set of pages (a JVM each, see ScreenshotBase).

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvclassic", tv = true, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvClassicPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = pages("tvclassic", tv = true, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLightClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvlightclassic", tv = true, look = "classic", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvBigClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvbigclassic", tv = true, look = "classic", theme = "dark", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvBigClassicPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = pages("tvbigclassic", tv = true, look = "classic", theme = "dark", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvcinema", tv = true, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = pages("tvcinema", tv = true, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLightCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvlightcinema", tv = true, look = "cinema", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLightCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = pages("tvlightcinema", tv = true, look = "cinema", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvBigCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvbigcinema", tv = true, look = "cinema", theme = "dark", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvGridLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvgrid", tv = true, look = "grid", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLightGridLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvlightgrid", tv = true, look = "grid", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvBigGridLists : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = lists("tvbiggrid", tv = true, look = "grid", theme = "dark", font = 1.3f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Tv1280ClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h720dp-land-hdpi") fun audit() = lists("tv1280classic", tv = true, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phonecinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = pages("phonecinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLightCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phonelightcinema", tv = false, look = "cinema", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = lists("smallcinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = pages("smallcinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = lists("bigcinema", tv = false, look = "cinema", theme = "dark", font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = pages("bigcinema", tv = false, look = "cinema", theme = "dark", font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = lists("sidecinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = pages("sidecinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi") fun audit() = lists("tabletcinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletCinemaPages : AuditBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi") fun audit() = pages("tabletcinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phoneclassic", tv = false, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLightClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = lists("phonelightclassic", tv = false, look = "classic", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLightClassicPages : AuditBase() {
    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi") fun audit() = pages("phonelightclassic", tv = false, look = "classic", theme = "light", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w320dp-h568dp-port-xhdpi") fun audit() = lists("smallclassic", tv = false, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BigClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = lists("bigclassic", tv = false, look = "classic", theme = "dark", font = 1.5f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = lists("sideclassic", tv = false, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletClassicLists : AuditBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi") fun audit() = lists("tabletclassic", tv = false, look = "classic", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletSideCinemaLists : AuditBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun audit() = lists("tabletsidecinema", tv = false, look = "cinema", theme = "dark", font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvLive : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertv-live", tv = true, live = true, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTvFilm : AuditBase() {
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun audit() = playing("playertv-film", tv = true, live = false, font = 1.0f)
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
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = playing("playerside-live", tv = false, live = true, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSideFilm : AuditBase() {
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun audit() = playing("playerside-film", tv = false, live = false, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSmallSideLive : AuditBase() {
    @Test @Config(qualifiers = "w568dp-h320dp-land-xhdpi") fun audit() = playing("playersmallside-live", tv = false, live = true, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSmallSideFilm : AuditBase() {
    @Test @Config(qualifiers = "w568dp-h320dp-land-xhdpi") fun audit() = playing("playersmallside-film", tv = false, live = false, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpLive : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerup-live", tv = false, live = true, font = 1.0f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerUpFilm : AuditBase() {
    @Test @Config(qualifiers = "w360dp-h740dp-port-xhdpi") fun audit() = playing("playerup-film", tv = false, live = false, font = 1.0f)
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
