package app.falak.player.screens

import android.view.KeyEvent
import app.falak.player.data.Kind
import app.falak.player.screens.ScreenshotBase.Companion.TV
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.showGuideFix
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 12.0 (11.8 had a row of its own): the channels watched last, under the buttons on a live channel, by the remote's own keys. */
abstract class LastChannelsBase : ScreenshotBase() {
    protected fun PlayerActivity.key(code: Int, times: Int = 1) = repeat(times) {
        val t = android.os.SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        dispatchKeyEvent(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, code, 0))
        settle()
    }

    private fun cardsOf(s: app.falak.player.ui.LastChannelsStrip): List<android.view.View> =
        (s.view.getChildAt(0) as android.view.ViewGroup).let { r -> (0 until r.childCount).map { r.getChildAt(it) } }

    protected fun onNow(p: PlayerActivity) = p.queue[p.index]

    protected fun walk(look: String) {
        // (A remote's keys: before the player opens, or its window counts as touched and no button takes the focus.)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        steps(look)
    }

    private fun steps(look: String) = playerSteps(tv = true, settings = { it.copy(appLook = look) }) { player, shoot ->
        val live = app.repo.currentIndex.all.filter { it.kind == Kind.LIVE }
        val pl = app.repo.state.value.playlists.first().id
        val start = onNow(player)
        // Nothing watched before: Right brings up the controls, as it did.
        app.repo.update { it.copy(recents = emptyMap()) }
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(player.lastStrip?.view?.isShown != true && player.playerView.isControllerFullyVisible) { "$look: no channels yet, and no controls" }
        player.playerView.hideController()

        val watched = (live - start).take(12)
        watched.reversed().forEach { app.repo.addRecent(pl, it.id) }
        app.repo.addRecent(pl, start.id)
        // Right: the buttons, with the remote on the channel before this one.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val strip = checkNotNull(player.lastStrip) { "$look: no strip" }
        check(strip.view.isShown && player.playerView.isControllerFullyVisible) { "$look: Right didn't bring the strip with the controls" }
        check(strip.names == watched.take(10).map { it.name }) { "$look: ${strip.names}" }
        check(strip.at == 0) { "$look: the remote is on ${strip.at}" }
        check(onNow(player).id == start.id) { "$look: opening it changed the channel" }
        shoot("tv-last-channels-$look")
        // To the end and no further.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT, 12)
        check(strip.at == 9) { "$look: stopped at ${strip.at}" }
        // Up: the buttons above it (Android itself moves the remote there); Down and past the ends: nowhere.
        val card = checkNotNull(player.window.decorView.findFocus()) { "$look: the remote is on nothing" }
        val above = card.focusSearch(android.view.View.FOCUS_UP)
        check(above != null && above !== card && above.isShown && above.top >= 0 && above !in cardsOf(strip)) { "$look: Up goes to $above" }
        check(card.focusSearch(android.view.View.FOCUS_DOWN).let { it == null || it === card }) { "$look: Down leaves the line" }
        // And down from the buttons, onto the line.
        check(player.pausePill.focusSearch(android.view.View.FOCUS_DOWN) in cardsOf(strip)) { "$look: Down from Pause goes to ${player.pausePill.focusSearch(android.view.View.FOCUS_DOWN)}" }
        shoot("tv-last-channels-$look-end")
        player.pausePill.requestFocus()
        check(onNow(player).id == start.id) { "$look: the channel changed" }
        // Back hides the controls and the strip with them; the player stays.
        player.key(KeyEvent.KEYCODE_BACK)
        check(!player.playerView.isControllerFullyVisible && !player.isFinishing) { "$look: Back" }
        // OK: the controls, the strip under them, the remote not on it.
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(strip.view.isShown && strip.at == -1) { "$look: OK put the remote on ${strip.at}" }
        player.playerView.hideController()
        // Right, OK: the one before; twice more: here again.
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(onNow(player).id == watched[0].id) { "$look: OK played ${onNow(player).name}" }
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        player.key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(onNow(player).id == start.id) { "$look: Right, OK didn't come back" }
        // The channel key does its own job from there.
        player.playerView.hideController()
        player.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val at = player.index
        player.key(KeyEvent.KEYCODE_CHANNEL_UP)
        check(player.index == (at + 1) % player.queue.size) { "$look: CH+ from the strip" }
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

/** 12.0: a tablet's player looks like a TV's: one row of large buttons, the last channels under it; a finger uses them. */
abstract class TabletPlayerBase : ScreenshotBase() {
    protected fun look(name: String) = playerSteps(tv = false) { player, shoot ->
        val live = app.repo.currentIndex.all.filter { it.kind == Kind.LIVE }
        val pl = app.repo.state.value.playlists.first().id
        live.take(12).reversed().forEach { app.repo.addRecent(pl, it.id) }
        player.playerView.hideController()
        player.playerView.showController()
        settle()
        val strip = checkNotNull(player.lastStrip) { "no strip" }
        check(strip.view.isShown && strip.names.size >= 9) { "strip: ${strip.names}" }
        shoot("$name-player")
        // Every button of the row is on the screen, whole, over the strip.
        val at = IntArray(2)
        val w = player.root.width
        for (b in listOf(player.guideButton, player.favButton, player.searchButton, player.pausePill)) {
            b.getLocationInWindow(at)
            check(b.isShown && b.width > 0 && at[0] >= 0 && at[0] + b.width <= w) { "${b.contentDescription}: ${at[0]} + ${b.width} of $w" }
        }
        // A tap on the second channel of the line plays it.
        val second = strip.names[1]
        val row = strip.view.getChildAt(0) as android.view.ViewGroup
        row.getChildAt(1).performClick()
        settle()
        check(player.queue[player.index].name == second) { "tapped $second, plays ${player.queue[player.index].name}" }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletPlayerScreens : TabletPlayerBase() {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi")
    fun side() = look("tablet")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletPlayerUprightScreens : TabletPlayerBase() {
    @Test @Config(qualifiers = "w800dp-h1280dp-port-hdpi")
    fun upright() = look("tablet-upright")
}

/** 12.0: a phone upright has the line too; on its side there is no height for it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLastChannelsScreens : ScreenshotBase() {
    @Test @Config(qualifiers = ScreenshotBase.PHONE)
    fun upright() = playerSteps(tv = false) { player, shoot ->
        val pl = app.repo.state.value.playlists.first().id
        app.repo.currentIndex.all.filter { it.kind == Kind.LIVE }.take(8).reversed().forEach { app.repo.addRecent(pl, it.id) }
        player.playerView.hideController()
        player.playerView.showController()
        settle()
        check(player.lastStrip?.view?.isShown == true) { "no strip on a phone upright" }
        shoot("phone-player-last-channels")
        player.showGuideFix()
        settle()
        shoot("phone-player-guide-fix")
    }
}
