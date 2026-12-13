package app.falak.player.ui

import android.net.Uri
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import app.falak.player.R
import app.falak.player.data.Channel
import app.falak.player.data.Kind

// Chromecast (phones, 8.28), moved out of PlayerActivity.kt unchanged (9.1).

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
internal fun PlayerActivity.markCasting(session: com.google.android.gms.cast.framework.CastSession) {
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
    if (session.remoteMediaClient == null) return false
    val ch = queue.getOrNull(index) ?: return false
    // A MAC portal's channel or title (8.35): the portal's own link is asked for first (the app's
    // 127.0.0.1 link can't be reached from the Chromecast), then that goes.
    val portal = app.falak.player.data.PortalLinks.fix(ch.url)
    if (app.falak.player.data.PortalLinks.ours(portal) && app.falak.player.OfflineCenter.fileFor(ch.id) == null) {
        val at = index
        showLoading(ch)
        Thread {
            val real = runCatching { app.falak.player.data.PortalLinks.real(portal) }
            runOnUiThread {
                if (isFinishing || isDestroyed || index != at) return@runOnUiThread
                val s = cast?.sessionManager?.currentCastSession
                val url = real.getOrNull()?.let { app.falak.player.cast.CastLinks.castable(it) }
                if (s == null || url == null) {
                    toast(real.exceptionOrNull()?.message?.let { "The Chromecast can't have it ($it): it plays here." }
                        ?: "This one can't go to a Chromecast: it plays here.")
                    castBypass = true
                    playCurrent(false)
                } else {
                    castLoad(s, ch, url)
                }
            }
        }.start()
        return true
    }
    val url = app.falak.player.cast.CastLinks.castable(ch.url)
    if (url == null || app.falak.player.OfflineCenter.fileFor(ch.id) != null) {
        toast("This one can't go to a Chromecast: it plays here (torrent links and downloads stay on this phone).")
        return false
    }
    castLoad(session, ch, url)
    return true
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.castLoad(session: com.google.android.gms.cast.framework.CastSession, ch: Channel, url: String) {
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
    val from = if (live) 0L else (player?.currentPosition ?: resumePositionMs.takeIf { it > 0 } ?: 0L)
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
    castingTo = null
    castButton.setColorFilterTint(false)
    hideMessage()
    // Moved on to another channel or episode while casting: that one starts here.
    if (playingHere != index) playCurrent(false) else player?.play()
}
