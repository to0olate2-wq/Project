package app.falak.player.screens

import android.view.KeyEvent
import app.falak.player.data.Kind
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.PlayerActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 11.8: ▶ on a live channel (TV): the row of the channels watched last, by the remote's own keys. */
abstract class LastChannelsBase : ScreenshotBase() {
    protected fun PlayerActivity.key(code: Int, times: Int = 1) = repeat(times) {
        val t = android.os.SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        dispatchKeyEvent(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, code, 0))
        settle()
    }

    protected fun onNow(p: PlayerActivity) = p.queue[p.index]

    protected fun walk(look: String) = playerSteps(tv = true, settings = { it.copy(appLook = look) }) { player, shoot ->
        val live = app.repo.currentIndex.all.filter { it.kind == Kind.LIVE }
        val pl = app.repo.state.value.playlists.first().id
        val start = onNow(player)
        // Nothing watched before: Right brings up the controls, as it did.
        app.repo.update { it.copy(recents = emptyMap()) }
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(player.lastRow?.isOpen != true && player.playerView.isControllerFullyVisible) { "$look: no channels yet, and no controls" }
        player.playerView.hideController()

        val watched = (live - start).take(12)
        watched.reversed().forEach { app.repo.addRecent(pl, it.id) }
        app.repo.addRecent(pl, start.id)
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val row = checkNotNull(player.lastRow) { "$look: Right didn't open the row" }
        check(row.isOpen && !player.playerView.isControllerFullyVisible) { "$look: the row isn't alone over the picture" }
        check(row.names == watched.take(10).map { it.name }) { "$look: ${row.names}" }
        check(onNow(player).id == start.id) { "$look: opening the row changed the channel" }
        shoot("tv-last-channels-$look")
        // To the end, no further, and back a step.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT, 12)
        check(row.at == 9) { "$look: stopped at ${row.at}" }
        shoot("tv-last-channels-$look-end")
        // Up: the controls, the row gone.
        player.key(KeyEvent.KEYCODE_DPAD_UP)
        check(!row.isOpen && player.playerView.isControllerFullyVisible) { "$look: Up didn't open the controls" }
        check(onNow(player).id == start.id) { "$look: Up changed the channel" }
        player.key(KeyEvent.KEYCODE_BACK)
        // Back closes the row only.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(row.isOpen) { "$look: the row didn't open again" }
        player.key(KeyEvent.KEYCODE_BACK)
        check(!row.isOpen && !player.isFinishing) { "$look: Back left the player" }
        // Right, OK: the one before; twice more: here again.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(!row.isOpen && onNow(player).id == watched[0].id) { "$look: OK played ${onNow(player).name}" }
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(onNow(player).id == start.id) { "$look: Right, OK didn't come back" }
        // The channel key closes the row and does its own job.
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val at = player.index
        player.key(KeyEvent.KEYCODE_CHANNEL_UP)
        check(!row.isOpen && player.index == (at + 1) % player.queue.size) { "$look: CH+ with the row open" }
        // (11.9) The same remote in every look: OK the controls, Left the channel list.
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(player.playerView.isControllerFullyVisible && !player.browserOpen) { "$look: OK didn't open the controls" }
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_LEFT)
        check(player.browserOpen && !player.playerView.isControllerFullyVisible) { "$look: Left didn't open the channel list" }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLastChannelsCinemaScreens : LastChannelsBase() {
    @Test @Config(qualifiers = TV)
    fun cinema() = walk("cinema")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLastChannelsClassicScreens : LastChannelsBase() {
    @Test @Config(qualifiers = TV)
    fun classic() = walk("classic")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvLastChannelsGridScreens : LastChannelsBase() {
    @Test @Config(qualifiers = TV)
    fun grid() = walk("grid")
}
