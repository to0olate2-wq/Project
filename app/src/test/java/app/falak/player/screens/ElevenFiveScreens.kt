package app.falak.player.screens

import app.falak.player.data.Catchup
import app.falak.player.data.Program
import app.falak.player.repo
import app.falak.player.screens.ScreenshotBase.Companion.PHONE_LAND
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.aspectForAll
import app.falak.player.ui.setAspect
import app.falak.player.ui.sizeKey
import app.falak.player.ui.zap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val FIT = 0
private const val FILL = 1
private const val ZOOM = 2

/** The size in use, and the one the picture really has. */
private fun PlayerActivity.expectSize(size: Int, where: String) {
    assertEquals(where, size, aspect)
    assertEquals("$where: the picture", resizeModes[size], playerView.resizeMode)
}

/** 11.5: a picture size picked on a channel is that channel's: the next ones keep theirs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPictureSizePerChannelScreens : ScreenshotBase() {
    @Test @Config(qualifiers = TV)
    fun tvPictureSizePerChannel() = playerSteps(tv = true) { player, shoot ->
        val repo = player.repo
        val first = player.queue[player.index]
        player.expectSize(FIT, "at first")
        player.setAspect(ZOOM, byPinch = false)
        player.expectSize(ZOOM, "picked on the first channel")
        assertEquals("the setting is left alone", FIT, repo.state.value.settings.aspect)

        player.zap(1)
        settle()
        player.expectSize(FIT, "the next channel")
        player.setAspect(FILL, byPinch = false)
        player.zap(-1)
        settle()
        player.expectSize(ZOOM, "back on the first")
        player.zap(1)
        settle()
        player.expectSize(FILL, "and on the second")

        // A replay of the first channel has the first channel's size.
        val replay = Catchup.asItem(first, Program(1_000L, 2_000L, "News", ""), "http://x/replay")
        assertEquals(player.sizeKey(first), player.sizeKey(replay))

        player.zap(-1)
        settle()
        player.previewDrawer("size")
        settle()
        shoot("e5-1-tv-size")

        // The same size for everything: the setting, and no channel has its own any more.
        player.aspectForAll()
        assertEquals(ZOOM, repo.state.value.settings.aspect)
        assertTrue(player.pictureSizes.isEmpty)
        player.zap(1)
        settle()
        player.expectSize(ZOOM, "the second, after \"for everything\"")
        // Back to the whole picture on this one only.
        player.setAspect(FIT, byPinch = false)
        player.zap(1)
        settle()
        player.expectSize(ZOOM, "the third")
        player.zap(-1)
        settle()
        player.expectSize(FIT, "the second again")
    }
}

/** 11.5: the same on a film, with two fingers on a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhonePictureSizePerFilmScreens : ScreenshotBase() {
    @Test @Config(qualifiers = PHONE_LAND)
    fun phonePictureSizePerFilm() = playerSteps(tv = false, live = false) { player, shoot ->
        player.setAspect(ZOOM, byPinch = true)
        player.expectSize(ZOOM, "pinched on the first film")
        player.zap(1)
        settle()
        player.expectSize(FIT, "the next film")
        player.previewDrawer("size")
        settle()
        shoot("e5-2-phone-size")
        player.zap(-1)
        settle()
        player.expectSize(ZOOM, "the first film again")
    }
}
