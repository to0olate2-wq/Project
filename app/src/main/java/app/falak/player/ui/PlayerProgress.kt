package app.falak.player.ui

import android.content.Context
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Playlist
import app.falak.player.data.Repository
import app.falak.player.data.mine
import app.falak.player.data.progressKey

/**
 * (11.3) What plays, with all its progress is kept under, taken when it is needed: the playlist and the show it was
 * opened from (the app may open something else meanwhile), and the episode after it. Listen mode saves with it when
 * the player is gone, and casting with the Chromecast's own time.
 */
internal class PlayedItem(
    val channel: Channel,
    val playlist: Playlist?,
    val show: Channel?,
    val next: Channel?,
    /** Episodes known of the show (0: only this one). */
    val episodes: Int,
) {
    /** Episodes are saved with the show's name and artwork so "Continue watching" looks right. */
    private fun metaFor(ch: Channel): Channel {
        if (show == null || ch.kind != Kind.SERIES) return ch
        val episode = ch.info.split(" · ").take(2).joinToString(" ").ifBlank { ch.name }
        return ch.copy(name = "${show.name} · $episode", logo = show.logo.ifBlank { ch.logo })
    }

    /** Saves [pos] of [dur] ms ([ended]: played to its end). True when it counts as watched; null when nothing is kept of it. */
    fun save(context: Context, repo: Repository, pos: Long, dur: Long, ended: Boolean): Boolean? {
        val ch = channel
        // An add-on's film or episode (8.23): where it was left, for the portal's Continue watching.
        // (Not with the playlist's: its link can change, so carrying on starts from its page.)
        if (ch.id.startsWith("addon:")) {
            if (dur > 0) repo.noteAddonProgress(ch.id.removePrefix("addon:"), pos, dur, ended || pos > dur - 120_000)
            return null
        }
        if (ch.kind == Kind.LIVE || ch.id.startsWith("cu:") || dur <= 0) return null
        val pl = playlist ?: return null
        val finished = ended || pos > dur - 120_000
        val meta = metaFor(ch)
        val key = progressKey(repo.state.value.mine(pl.id), ch.id)
        // Finished: kept as watched (8.31, see Watch.done); barely started: forgotten.
        val kept = when {
            finished -> dur
            pos < 30_000 -> 0L
            else -> pos
        }
        repo.saveProgress(key, kept, dur, meta, show?.seriesId.orEmpty())
        // Android TV home screen row: never for hidden, locked or adult groups, nor in kids mode.
        val s = repo.state.value.settings
        val group = if (show != null && ch.kind == Kind.SERIES) show.group else ch.group
        val onHome = !repo.kidsActive && group !in repo.excludedGroups &&
            group !in s.lockedGroups[pl.id].orEmpty() && !app.falak.player.data.ADULT_GROUP.containsMatchIn(group)
        app.falak.player.data.WatchNext.update(context, key, meta, if (finished) 0 else kept, dur, onHome && !ch.id.startsWith("rec:"))
        if (finished && ch.kind == Kind.SERIES) {
            // Watched to the end: the next episode waits in Continue watching (and on the TV's
            // Play next row), and the show is followed for new episodes.
            next?.let { n ->
                val nextKey = progressKey(repo.state.value.mine(pl.id), n.id)
                if (repo.state.value.progress[nextKey] == null) {
                    val nm = metaFor(n)
                    repo.saveProgress(nextKey, 1, 0, nm, show?.seriesId.orEmpty())
                    app.falak.player.data.WatchNext.update(context, nextKey, nm, 1, 0, onHome, next = true)
                }
            }
            if (show != null && show.seriesId.isNotEmpty() && !repo.kidsActive) repo.follow(pl.id, show, episodes)
        }
        return finished
    }
}
