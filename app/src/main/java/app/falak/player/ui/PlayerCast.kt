package app.falak.player.ui

import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.castSent
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.media.RemoteMediaClient

// Chromecast (phones, 8.28), moved out of PlayerActivity.kt unchanged (9.1).

/** What was last sent to the Chromecast (11.3): the item and the link it got (a portal's isn't the item's own). */
internal class CastSent(val id: String, val url: String)

/** (11.3) Where the Chromecast was last seen in the item [id]. */
internal class CastPlace(val id: String, val pos: Long, val dur: Long)

/** The Chromecast has [ch] on ([url]: the link it would be sent, when known). */
private fun hasOn(client: RemoteMediaClient, ch: Channel, url: String?): Boolean {
    val there = client.mediaInfo?.contentId ?: return false
    if (there.isEmpty() || client.playerState == MediaStatus.PLAYER_STATE_IDLE) return false
    val sent = castSent
    return there == url || (sent != null && sent.id == ch.id && sent.url == there)
}

/** (11.3) [ch] is playing on the Chromecast, not here. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castPlays(ch: Channel): Boolean {
    if (castingTo == null) return false
    val client = cast?.sessionManager?.currentCastSession?.remoteMediaClient ?: return false
    return hasOn(client, ch, app.falak.player.cast.CastLinks.castable(ch.url))
}

/** (11.3) Every 2 s while casting, and as it ends: how far the Chromecast is in the film or episode. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.noteCastPlace() {
    val ch = queue.getOrNull(index) ?: return
    if (ch.kind == Kind.LIVE || !castPlays(ch)) return
    val client = cast?.sessionManager?.currentCastSession?.remoteMediaClient ?: return
    val pos = client.approximateStreamPosition
    // (Some receivers don't say how long it is: this player knows, when it holds the same item.)
    val dur = client.streamDuration.takeIf { it > 0 } ?: player?.takeIf { currentChannelId == ch.id }?.duration ?: 0L
    if (pos > 0) castPlace = CastPlace(ch.id, pos, dur)
}

/** (11.3) Where the Chromecast got to in [ch], or null when it didn't play it. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castPlaceOf(ch: Channel): Long? = castPlace?.takeIf { it.id == ch.id }?.pos

/** (11.3) What the Chromecast got to, kept as the item's progress. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.saveCastProgress() {
    noteCastPlace()
    val ch = queue.getOrNull(index) ?: return
    val at = castPlace?.takeIf { it.id == ch.id } ?: return
    keepPlace(ch, at.pos, at.dur, ended = false)
}

/** (11.3) No Chromecast any more (it ended while the player was off the screen): this phone plays again. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castGone() {
    if (castingTo == null) return
    castingTo = null
    castSent = null
    castButton.setColorFilterTint(false)
    hideMessage()
    val ch = queue.getOrNull(index) ?: return
    if (ch.kind != Kind.LIVE) {
        castPlaceOf(ch)?.let { resumePositionMs = it }
        pausedAway = true // (it stands where the Chromecast was last seen; nothing starts by itself)
    }
    castPlace = null
}

/** (11.3) The sleep timer and kids' time stop the Chromecast too, not only this phone. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.stopCast() {
    val ch = queue.getOrNull(index) ?: return
    if (!castPlays(ch)) return
    val client = cast?.sessionManager?.currentCastSession?.remoteMediaClient ?: return
    runCatching { if (ch.kind == Kind.LIVE) client.stop() else client.pause() }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castClicked() {
    val c = cast ?: return
    val session = c.sessionManager.currentCastSession
    if (session != null && session.isConnected) {
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Playing on ${session.castDevice?.friendlyName ?: "a Chromecast"}")
            .setPositiveButton("Stop casting") { _, _ -> c.sessionManager.endCurrentSession(true) }
            .setNegativeButton("Close", null)
            .show()
        return
    }
    showCastPicker(c)
}

/** The Chromecasts on this Wi-Fi, found as the window is open; picking one starts casting (castListener). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showCastPicker(c: com.google.android.gms.cast.framework.CastContext) {
    val selector = c.mergedSelector ?: return
    val router = androidx.mediarouter.media.MediaRouter.getInstance(this)
    val themed = android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
    val names = android.widget.ArrayAdapter<String>(themed, android.R.layout.simple_list_item_1)
    var routes: List<androidx.mediarouter.media.MediaRouter.RouteInfo> = emptyList()
    val status = TextView(themed).apply {
        setPadding(dp(24), dp(8), dp(24), dp(8))
        text = "Looking for Chromecasts on your Wi-Fi…"
    }
    val list = android.widget.ListView(themed).apply { adapter = names }
    val box = LinearLayout(themed).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    fun refresh() {
        routes = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
        names.clear()
        names.addAll(routes.map { it.name })
        status.text = if (routes.isEmpty()) "Looking for Chromecasts on your Wi-Fi…" else "Cast to:"
    }
    val found = object : androidx.mediarouter.media.MediaRouter.Callback() {
        override fun onRouteAdded(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = refresh()
        override fun onRouteRemoved(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(r: androidx.mediarouter.media.MediaRouter, route: androidx.mediarouter.media.MediaRouter.RouteInfo) = refresh()
    }
    router.addCallback(selector, found, androidx.mediarouter.media.MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or androidx.mediarouter.media.MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
    refresh()
    val dialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Cast")
        .setView(box)
        .setNegativeButton("Close", null)
        .create()
    list.setOnItemClickListener { _, _, which, _ ->
        routes.getOrNull(which)?.let { router.selectRoute(it) }
        dialog.dismiss()
    }
    dialog.setOnDismissListener { router.removeCallback(found) }
    dialog.show()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.markCasting(session: CastSession) {
    castingTo = session.castDevice?.friendlyName ?: "a Chromecast"
    castButton.setColorFilterTint(true)
    player?.pause()
    showMessage("Playing on $castingTo")
}

/**
 * Sends what is playing to the Chromecast (its own link: the TV plays it from the provider).
 * False when it can't go (a torrent, a download, the app's own link): it plays here as before.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castNow(): Boolean {
    val session = cast?.sessionManager?.currentCastSession ?: return false
    val client = session.remoteMediaClient ?: return false
    val ch = queue.getOrNull(index) ?: return false
    // (11.3) Already on there (the phone was unlocked, the app came back): it plays on, not again from the start of
    // casting. One that ended there meanwhile isn't started again either.
    val url = app.falak.player.cast.CastLinks.castable(ch.url)
    if (hasOn(client, ch, url) || (castBack && castSent?.id == ch.id)) {
        hideLoading()
        updateTopBar()
        markCasting(session)
        return true
    }
    // A MAC portal's channel or title (8.35): the portal's own link is asked for first (the app's
    // 127.0.0.1 link can't be reached from the Chromecast), then that goes.
    val portal = app.falak.player.data.PortalLinks.fix(ch.url)
    if (app.falak.player.data.PortalLinks.ours(portal) && app.falak.player.OfflineCenter.fileFor(ch, repo.currentPlaylist?.id) == null) {
        val at = index
        showLoading(ch)
        Thread {
            val real = runCatching { app.falak.player.data.PortalLinks.real(portal) }
            runOnUiThread {
                if (isFinishing || isDestroyed || index != at) return@runOnUiThread
                val s = cast?.sessionManager?.currentCastSession
                val link = real.getOrNull()?.let { app.falak.player.cast.CastLinks.castable(it) }
                if (s == null || link == null) {
                    toast(real.exceptionOrNull()?.message?.let { "The Chromecast can't have it ($it): it plays here." }
                        ?: "This one can't go to a Chromecast: it plays here.")
                    castBypass = true
                    playCurrent(false)
                } else {
                    castLoad(s, ch, link)
                }
            }
        }.start()
        return true
    }
    if (url == null || app.falak.player.OfflineCenter.fileFor(ch, repo.currentPlaylist?.id) != null) {
        toast("This one can't go to a Chromecast: it plays here (torrent links and downloads stay on this phone).")
        return false
    }
    castLoad(session, ch, url)
    return true
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castLoad(session: CastSession, ch: Channel, url: String) {
    val client = session.remoteMediaClient ?: return
    val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
    val meta = com.google.android.gms.cast.MediaMetadata(
        if (live) com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_GENERIC else com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_MOVIE,
    ).apply {
        putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, ch.name)
        if (ch.logo.startsWith("http")) addImage(com.google.android.gms.common.images.WebImage(android.net.Uri.parse(ch.logo)))
    }
    val info = com.google.android.gms.cast.MediaInfo.Builder(url)
        .setStreamType(if (live) com.google.android.gms.cast.MediaInfo.STREAM_TYPE_LIVE else com.google.android.gms.cast.MediaInfo.STREAM_TYPE_BUFFERED)
        .setContentType(app.falak.player.cast.CastLinks.contentType(url))
        .setMetadata(meta)
        .build()
    // (11.3) This player's place only when it holds this item: the next episode doesn't start where the last one was.
    val here = player?.takeIf { currentChannelId == ch.id }
    val from = if (live) 0L else (here?.currentPosition ?: resumePositionMs.takeIf { it > 0 } ?: savedPlace(ch) ?: 0L).coerceAtLeast(0L)
    // (11.3) A live channel: this phone lets go of its own connection first (many providers allow one).
    if (live) {
        player?.stop()
        releaseShift()
    }
    castSent = CastSent(ch.id, url)
    castPlace = null
    client.load(
        com.google.android.gms.cast.MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).setCurrentTime(from).build(),
    ).setResultCallback { r ->
        if (!r.status.isSuccess) toast("The Chromecast couldn't play it (a provider may only allow its own app or player)")
    }
    hideLoading()
    updateTopBar()
    markCasting(session)
}

/** Casting stopped: the picture comes back here, where it was. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castEnded() {
    if (castingTo == null) return
    val ch = queue.getOrNull(index)
    // (11.3) How far the Chromecast got: kept, and carried on from here.
    val at = ch?.takeIf { it.kind != Kind.LIVE }?.let { c -> castPlace?.takeIf { it.id == c.id } }
    if (ch != null && at != null) keepPlace(ch, at.pos, at.dur, ended = false)
    castingTo = null
    castSent = null
    castPlace = null
    castButton.setColorFilterTint(false)
    hideMessage()
    val p = player
    // Moved on to another channel or episode while casting (or no player here any more): it starts here. A live
    // channel too, its stream was let go.
    if (p == null || ch == null || ch.kind == Kind.LIVE || currentChannelId != ch.id) {
        if (at != null) resumePositionMs = at.pos
        playCurrent(false)
    } else {
        if (at != null) p.seekTo(at.pos)
        p.play()
    }
}
