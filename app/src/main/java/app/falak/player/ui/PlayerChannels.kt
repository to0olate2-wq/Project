package app.falak.player.ui

import app.falak.player.data.PlayFrom
import app.falak.player.FreezeWatch
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.mine
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/** Groups for the browser: favourites first, then the playlist's visible groups of the same kind. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.browserGroupsFor(ch: Channel): Map<String, List<Channel>> {
    val idx = repo.currentIndex
    if (ch.kind == Kind.SERIES || ch.id.startsWith("cu:") || idx.all.isEmpty()) {
        browserStart = null
        return linkedMapOf((if (ch.kind == Kind.SERIES) "Episodes" else PlayFrom.NOW) to queue)
    }
    val out = browserCandidates(ch.kind)
    // 8.65 (the owner): the list the player steps through is the one it was opened from (Favorites,
    // Recently watched, a group…); the channel list opens on it, under that name, with exactly the
    // channels Up/Down go through. Played from a list that's none of these (a search, a match): "Now
    // playing", first.
    val fromHere = ch.id == queue.getOrNull(index)?.id
    val name = if (fromHere) PlayFrom.name(queue, out) else null
    browserStart = name ?: if (fromHere) PlayFrom.NOW else null
    // (Recently watched is a choice here only when it was played from: it changes as you watch.)
    if (name != PlayFrom.RECENT) out.remove(PlayFrom.RECENT)
    if (fromHere) {
        if (name != null) {
            out[name] = queue
        } else if (out.values.none { l -> l.any { it.id == ch.id } } || queue.size > 1) {
            val withQueue = LinkedHashMap<String, List<Channel>>()
            withQueue[PlayFrom.NOW] = queue
            withQueue.putAll(out)
            return withQueue
        }
    }
    return out
}

/** Favorites, your lists, Recently watched and the groups, by the names the channel list shows. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.browserCandidates(kind: Kind): LinkedHashMap<String, List<Channel>> {
    val idx = repo.currentIndex
    val st = repo.state.value
    val pl = repo.currentPlaylist
    val me = pl?.let { st.mine(it.id) }
    return PlayFrom.candidates(
        kind, idx.byId, idx.groupsOf(kind),
        favorites = me?.let { st.favorites[it] }.orEmpty(),
        favLists = me?.let { st.favLists[it] }.orEmpty(),
        recents = me?.let { st.recents[it] }.orEmpty(),
        excluded = repo.excludedGroups,
    )
}

/**
 * (8.65) The name of the list a live channel was played from, kept for "Open the last channel when the
 * app opens", which starts in that list again (this device's).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rememberPlayedFrom() {
    val ch = queue.getOrNull(index) ?: return
    val pl = repo.currentPlaylist ?: return
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:") || repo.currentIndex.all.isEmpty()) return
    val name = runCatching { PlayFrom.name(queue, browserCandidates(ch.kind)) }.getOrNull()
    PlayFrom.keep(this, pl.id, ch.id, name)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.openBrowser(forChannel: Channel? = null) {
    if (inPip) return
    val ch = forChannel ?: queue.getOrNull(index) ?: return
    browserFocusId = forChannel?.id
    val groups = browserGroupsFor(ch)
    if (groups.isEmpty()) return
    browserGroups = groups
    // (12.2) One at a time: the panel on the right gives way to it.
    if (drawerOpen()) drawer.close()
    FreezeWatch.note("channel list opened (${groups.size} groups, ${groups.values.sumOf { it.size }} items)")
    handler.removeCallbacks(hideBrowserView)
    // The controls stay away while browsing (they would also pull the remote's focus to themselves).
    playerView.hideController()
    playerView.useController = false
    bannerView.visibility = View.GONE
    browserView.visibility = View.VISIBLE
    browserShowGroups = false
    browserOpen = true
    applyVideoArea()
    browserView.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.closeBrowser() {
    if (!browserOpen) return
    FreezeWatch.note("channel list closed")
    browserOpen = false
    browserShowGroups = false
    pickingSecond = false
    browserFocusId = null
    handler.postDelayed(hideBrowserView, 320)
    playerView.useController = !inPip && dual == null
    applyVideoArea()
    if (dual != null) updateDualLabels()
    playerView.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.setBrowserGroups(show: Boolean) {
    if (!browserOpen || browserShowGroups == show) return
    browserShowGroups = show
    applyVideoArea()
}

/**
 * Live channels: the picked channel plays in the picture beside the list and the list stays
 * open; picking the one already playing goes back to full screen. Films and episodes open
 * full screen straight away.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.pickFromBrowser(list: List<Channel>, ch: Channel) {
    if (pickingSecond || dual != null) {
        pickForDual(list, ch)
        return
    }
    val current = queue.getOrNull(index)
    if (ch.id == current?.id) {
        closeBrowser()
        showBanner(ch)
        return
    }
    val at = list.indexOfFirst { it.id == ch.id }
    if (at < 0) return
    if (ch.kind != Kind.LIVE) closeBrowser()
    saveProgress()
    rememberPrevious()
    // Zapping now follows the group the channel was picked from.
    queue = list
    repo.playQueue = list
    index = at
    retried = false
    resumePositionMs = C.TIME_UNSET
    if (ch.kind != Kind.SERIES) repo.currentPlaylist?.let { repo.addRecent(it.id, ch.id) }
    playCurrent(showInfo = !browserOpen)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.typeDigit(d: Int) {
    if (typed.length >= 4) typed.setLength(0)
    typed.append(d)
    handler.removeCallbacks(commitTyped)
    val n = typed.toString().toInt()
    val target = queue.getOrNull(n - 1)?.takeIf { n > 0 }
    val text = SpannableStringBuilder()
    text.append(typed.toString(), StyleSpan(Typeface.BOLD), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    text.setSpan(android.text.style.RelativeSizeSpan(1.8f), 0, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    when {
        typed.toString() == "0" -> text.append("\nLast channel")
        target != null -> text.append("\n${target.name}")
        else -> text.append("\nNo channel $n here")
    }
    numberView.text = text
    numberView.visibility = View.VISIBLE
    // Like a TV: the number is used once you stop typing (or press OK).
    handler.postDelayed(commitTyped, if (typed.length >= 4) 300 else 1_600)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.useTypedNumber() {
    val s = typed.toString()
    typed.setLength(0)
    numberView.visibility = View.GONE
    if (s.isEmpty()) return
    // A lone 0 flips back to the channel watched before, as on most remotes.
    if (s == "0") {
        recallPrevious()
        return
    }
    val i = s.toInt() - 1
    if (i !in queue.indices || i == index) return
    saveProgress()
    rememberPrevious()
    index = i
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = true)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.rememberPrevious() {
    if (queue.getOrNull(index)?.kind == Kind.LIVE) previous = queue to index
}

/** Back to the channel watched before this one (the remote's "last channel"). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.recallPrevious() {
    val (list, at) = previous ?: return
    if (at !in list.indices) return
    saveProgress()
    val here = queue to index
    queue = list
    repo.playQueue = list
    index = at
    previous = here
    retried = false
    resumePositionMs = C.TIME_UNSET
    playCurrent(showInfo = true)
}

/**
 * A live channel that won't play: try the same channel listed elsewhere in the playlist (another
 * group or quality): same quality first, then lower, then higher ([app.falak.player.data.OtherCopies]). Returns false when
 * there is nothing left to try; [none] is called instead when that only turns out after looking (off the main thread).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.tryBackup(ch: Channel, none: () -> Unit): Boolean {
    if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) return false
    if (backupOf != ch.id) {
        backupOf = ch.id
        backupTried.clear()
        backupFound = null
    }
    if (backupTried.size >= 4) return false
    // Tidy channel list merged other versions of it: those first.
    repo.currentIndex.versions[ch.id]?.firstOrNull { it.url != ch.url && it.url != currentUrl && it.url !in backupTried }?.let { v ->
        backupTried += v.url
        FreezeWatch.note("backup stream for a channel that failed")
        showMessage("${ch.name} isn't playing\nTrying another version of it…")
        retried = false
        handler.post { playCurrent(showInfo = false, overrideUrl = v.url) }
        return true
    }
    val found = backupFound
    if (found == null) {
        showMessage("${ch.name} isn't playing\nLooking for it elsewhere in your playlist…")
        val live = repo.currentIndex.live
        val excluded = repo.excludedGroups
        backupJob?.cancel()
        backupJob = lifecycleScope.launch {
            val copies = withContext(Dispatchers.Default) { app.falak.player.data.OtherCopies.find(ch, live, excluded) { !isActive } }
            if (queue.getOrNull(index)?.id != ch.id || !onScreen) return@launch
            backupFound = copies
            if (!tryBackup(ch, none)) none()
        }
        return true
    }
    val alt = found.firstOrNull { it.url != currentUrl && it.url !in backupTried } ?: return false
    backupTried += alt.url
    FreezeWatch.note("backup stream for a channel that failed")
    showMessage("${ch.name} isn't playing\nTrying it from ${alt.group}…")
    retried = false
    handler.post { playCurrent(showInfo = false, overrideUrl = alt.url) }
    return true
}
