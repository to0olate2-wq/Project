package app.falak.player.ui

import android.view.View
import app.falak.player.FreezeWatch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.falak.player.player.SleepTimer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.mine
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.progressKey
import app.falak.player.repo
import app.falak.player.ui.PlayerActivity.Companion.COUNTDOWN_S
import app.falak.player.ui.PlayerActivity.Companion.EPISODE_MARK
import app.falak.player.ui.PlayerActivity.Companion.OUTRO_KEY
import app.falak.player.ui.PlayerActivity.Companion.UP_NEXT_MS


/**
 * A film or episode starts: where its intro, recap and credits are, if introdb.app knows. An
 * add-on's has its IMDb number in its id; a provider's is found by its name (8.27, see
 * TitleMatch), only when it surely is that title.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.loadSkips(ch: Channel) {
    if (skipsFor == ch.id) return
    skipsJob?.cancel()
    skips = emptyList()
    skipsFor = ch.id
    val lookup = repo.state.value.settings.skipLookup
    if (!lookup || ch.id.startsWith("cu:")) return
    val addon = ch.id.startsWith("addon:")
    if (!addon && ch.kind != Kind.MOVIE && ch.kind != Kind.SERIES) return
    val show = if (!addon && ch.kind == Kind.SERIES) (repo.currentSeries?.name ?: episodeShow(ch.name)) else null
    val label = if (!addon && ch.kind == Kind.SERIES) episodeLabel(ch) else ""
    skipsJob = lifecycleScope.launch {
        val video = if (addon) ch.id.removePrefix("addon:") else withContext(Dispatchers.IO) { providerVideoId(ch, show, label) }
        val url = video?.let { app.falak.player.data.SkipSegments.url(it) } ?: return@launch
        val found = try {
            withContext(Dispatchers.IO) {
                val request = okhttp3.Request.Builder().url(url).header("User-Agent", "ThePlayer/${app.falak.player.BuildConfig.VERSION_NAME}").build()
                repo.http.newCall(request).execute().use { r ->
                    if (r.isSuccessful) app.falak.player.data.SkipSegments.parse(r.body?.string().orEmpty()) else emptyList()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        if (skipsFor == ch.id) skips = found
    }
}

/** "tt0133093" for a provider's film, "tt0903747:1:2" for its episode; null when the title isn't surely known. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.providerVideoId(ch: Channel, show: String?, label: String): String? {
    // (The year in the name, else the one the provider gave on its page.)
    if (ch.kind == Kind.MOVIE) {
        val (name, year) = app.falak.player.data.TitleMatch.clean(ch.name)
        return repo.imdbFor("movie", name, year ?: repo.providerYears["m" + ch.id.removePrefix("m")])
    }
    val se = Regex("S(\\d+) E(\\d+)").find(label) ?: return null
    val (name, year) = app.falak.player.data.TitleMatch.clean(show ?: return null)
    val sid = repo.currentSeries?.seriesId.orEmpty()
    val imdb = repo.imdbFor("series", name, year ?: repo.providerYears["s$sid"]) ?: return null
    return "$imdb:${se.groupValues[1].toInt()}:${se.groupValues[2].toInt()}"
}

/** A film or episode with no Up next card: the looked-up part playing now, else its show's learned intro. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.addonSkipTick(p: Player, ch: Channel) {
    // (Not over the loading page, or a picture that has stopped to load more.)
    if (p.playbackState != Player.STATE_READY) {
        skipIntroShown = false
        return
    }
    val dur = p.duration.coerceAtLeast(0)
    val pos = p.currentPosition
    val known = if (skipsFor == ch.id) skips else emptyList()
    val part = app.falak.player.data.SkipSegments.offer(known, pos, dur)?.takeIf { "${ch.id}|${it.kind}" !in skipsDone }
    if (part != null) {
        skipLabel = part.kind.label
        skipTarget = app.falak.player.data.SkipSegments.target(part, dur)
        skipPart = "${ch.id}|${part.kind}"
        skipIntroShown = true
        return
    }
    // (The list has no intro for it: the one learned from your own skip, as for the playlist's series.)
    val intro = if (known.any { it.kind == app.falak.player.data.SkipSegments.Kind.INTRO }) null else showKey(ch)?.let { repo.state.value.intros[it] }
    val show = intro != null && introSkippedFor != ch.id && dur > 0 && pos >= intro.start - 2_000 && pos < intro.end - 6_000
    if (show) {
        skipLabel = "Skip intro"
        skipTarget = intro.end
        skipPart = null
    }
    skipIntroShown = show
}

/** "Show Name" from "Show Name S01E02", "Show Name - S1 E2 - Title", "Show 1x02"… */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.episodeShow(name: String): String =
    name.replace(EPISODE_MARK, "").trim().trimEnd('-', '–', '|', ':', '·').trim()

/** The episode after this one, if it's the same show (across seasons for Xtream series). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.nextEpisode(): Channel? {
    val ch = queue.getOrNull(index) ?: return null
    if (ch.kind != Kind.SERIES || ch.id.startsWith("cu:")) return null
    val n = queue.getOrNull(index + 1) ?: return null
    if (n.kind != Kind.SERIES) return null
    // An Xtream series' queue is its own episodes; in other lists, only the same show follows.
    if (seriesHere == null) {
        val a = episodeShow(ch.name)
        if (a.isEmpty() || !a.equals(episodeShow(n.name), ignoreCase = true)) return null
    }
    return n
}

/** "S1 E3", from the episode's details or its name. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.episodeLabel(ch: Channel): String {
    ch.info.split(" · ").take(2).joinToString(" ").takeIf { it.startsWith("S") }?.let { return it }
    val m = Regex("(?i)\\bS(\\d{1,2})\\s*[ .x-]?\\s*E(\\d{1,3})\\b").find(ch.name) ?: return ""
    return "S${m.groupValues[1].toInt()} E${m.groupValues[2].toInt()}"
}

/** The show an episode belongs to, for its learned intro: "playlistId|s:<series id>" or "|n:<name>". */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showKey(ch: Channel): String? {
    // An add-on's episode ("addon:tt…:1:2"): its series, whichever add-on's link plays.
    if (ch.id.startsWith("addon:")) {
        val parts = ch.id.removePrefix("addon:").split(':')
        return if (parts.size >= 3) "addon|${parts[0]}" else null
    }
    if (ch.kind != Kind.SERIES) return null
    val pl = playlistHere ?: repo.currentPlaylist ?: return null
    val sid = seriesHere?.seriesId?.takeIf { it.isNotEmpty() }
        ?: repo.state.value.progress[progressKey(repo.state.value.mine(pl.id), ch.id)]?.seriesId?.takeIf { it.isNotEmpty() }
    val show = sid?.let { "s:$it" } ?: episodeShow(ch.name).takeIf { it.isNotBlank() }?.let { "n:" + it.lowercase() } ?: return null
    return "${pl.id}|$show"
}

/** Once a second while an episode plays: the Skip intro button and the Up next card. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.seriesTick() {
    val p = player
    val ch = queue.getOrNull(index)
    if (p != null && ch != null && !inPip && (ch.id.startsWith("addon:") || (ch.kind == Kind.MOVIE && !ch.id.startsWith("cu:")))) {
        if (upNext != null) upNext = null
        addonSkipTick(p, ch)
        return
    }
    if (p == null || ch == null || ch.kind != Kind.SERIES || inPip) {
        if (upNext != null) upNext = null
        skipIntroShown = false
        return
    }
    val dur = p.duration
    val pos = p.currentPosition
    val next = nextEpisode()
    // Looked up (8.27): the intro and a recap get the button; the credits bring the Up next card
    // (or, after the last episode, "Skip credits").
    val listed = if (skipsFor == ch.id && p.playbackState == Player.STATE_READY) skips else emptyList()
    val part = app.falak.player.data.SkipSegments.offer(listed.filter { it.kind != app.falak.player.data.SkipSegments.Kind.OUTRO || next == null }, pos, dur.coerceAtLeast(0))
        ?.takeIf { "${ch.id}|${it.kind}" !in skipsDone }
    val intro = if (listed.any { it.kind == app.falak.player.data.SkipSegments.Kind.INTRO }) null else showKey(ch)?.let { repo.state.value.intros[it] }
    if (part != null) {
        skipLabel = part.kind.label
        skipTarget = app.falak.player.data.SkipSegments.target(part, dur.coerceAtLeast(0))
        skipPart = "${ch.id}|${part.kind}"
        skipIntroShown = true
    } else {
        skipIntroShown = intro != null && introSkippedFor != ch.id && dur > 0 &&
            pos >= intro.start - 2_000 && pos < intro.end - 6_000
        if (skipIntroShown && intro != null) {
            skipLabel = "Skip intro"
            skipTarget = intro.end
            skipPart = null
        }
    }
    val ended = p.playbackState == Player.STATE_ENDED
    // The credits: the last twenty seconds, or from where you went on to the next episode
    // yourself in this show before (learned, see learnOutro).
    val auto = repo.state.value.settings.autoNextEpisode
    val learnedOutro = showKey(ch)?.let { repo.state.value.intros[it + OUTRO_KEY] }?.start ?: 0L
    val listedOutro = listed.firstOrNull { it.kind == app.falak.player.data.SkipSegments.Kind.OUTRO && dur > 0 && it.start > dur / 2 }?.let { dur - it.start } ?: 0L
    val early = maxOf(learnedOutro, listedOutro)
    val lastStretch = ended || dur - pos <= UP_NEXT_MS
    val credits = dur > 5 * 60_000 && dur - pos <= maxOf(UP_NEXT_MS, early)
    if (next == null || upNextDismissed == ch.id || SleepTimer.stopsAfter(ch.id) || kidsFinishing != null || !(ended || credits)) {
        if (upNext != null) {
            upNext = null
            upNextSecs = null
        }
        return
    }
    if (upNext?.id != next.id) {
        upNext = next
        // (12.2) An episode that ended brings the player's buttons up by itself: the card is what it is about.
        if (ended) playerView.hideController()
        upNextLabel = episodeLabel(next)
        // (Shown early because you skipped the credits before: it only offers. The countdown is
        // for the last stretch, as it was: left alone, the credits play on.)
        upNextSecs = if (auto && lastStretch) COUNTDOWN_S else null
        return
    }
    if (upNextSecs == null && auto && lastStretch) {
        upNextSecs = COUNTDOWN_S
        return
    }
    val secs = upNextSecs ?: return
    // Counts down while playing (a pause holds it).
    if (p.isPlaying || ended) {
        if (secs <= 1) playUpNext() else upNextSecs = secs - 1
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.playUpNext() {
    upNext = null
    upNextSecs = null
    if (nextEpisode() == null) return
    FreezeWatch.note("up next")
    // (From the card: nothing new to learn about where the credits start.)
    outroOffered = true
    zap(1)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.dismissUpNext() {
    val ch = queue.getOrNull(index)
    // "Keep watching" on a card that came early: the credits of this show don't start there after all.
    val p = player
    if (ch != null && p != null && p.duration - p.currentPosition > UP_NEXT_MS + 2_000) {
        showKey(ch)?.let { key -> if (repo.state.value.intros[key + OUTRO_KEY] != null) repo.setIntro(key + OUTRO_KEY, 0, 0) }
    }
    upNextDismissed = ch?.id
    upNext = null
    upNextSecs = null
}

/**
 * Learning where a show's credits start (8.25), as its intro is learned: going on to the next
 * episode yourself late in an episode, before the Up next card is there, is kept (as the time
 * left) and the card comes at that point in the show's next episodes. Kept with the intros,
 * under the show's key + [OUTRO_KEY] (its "start" is the time left).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.learnOutro() {
    if (outroOffered) {
        outroOffered = false
        return
    }
    val ch = queue.getOrNull(index) ?: return
    val p = player ?: return
    if (ch.kind != Kind.SERIES || ch.id.startsWith("addon:") || upNext != null || nextEpisode() == null) return
    val dur = p.duration
    val pos = p.currentPosition
    val left = dur - pos
    if (dur > 5 * 60_000 && pos > dur * 6 / 10 && left in (UP_NEXT_MS + 5_000)..(10 * 60_000L)) {
        showKey(ch)?.let { repo.setIntro(it + OUTRO_KEY, left, 0) }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.skipIntro() {
    val ch = queue.getOrNull(index) ?: return
    if (skipTarget < 0) return
    // (A looked-up part isn't offered again; a learned intro, not again in this episode.)
    skipPart?.let { skipsDone += it } ?: run { introSkippedFor = ch.id }
    skipIntroShown = false
    skippingIntro = true
    player?.seekTo(skipTarget)
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.learnIntro(from: Long, to: Long) {
    val ch = queue.getOrNull(index) ?: return
    // (The playlist's series, and an add-on's series when the list has no intro for it.)
    if (ch.kind != Kind.SERIES && showKey(ch) == null) return
    if (skippingIntro) {
        skippingIntro = false // our own Skip intro: nothing new to learn
        return
    }
    val now = android.os.SystemClock.elapsedRealtime()
    if (introFrom >= 0 && now - introAt < 10_000) {
        // More presses, or a small step back after going too far: still the same skip.
        if (to > introFrom) introTo = to else introFrom = -1L
    } else {
        if (to <= from) return
        introFrom = from
        introTo = to
    }
    introAt = now
    handler.removeCallbacks(saveIntro)
    if (introFrom >= 0) handler.postDelayed(saveIntro, 4_000)
}

/** An episode resumed on its own (Continue watching): fetch the rest of its series for Up next. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.ensureSeriesQueue(ch: Channel) {
    if (ch.kind != Kind.SERIES || queue.size > 1) return
    val pl = repo.currentPlaylist ?: return
    val sid = repo.currentSeries?.seriesId?.takeIf { it.isNotEmpty() }
        ?: repo.state.value.progress[progressKey(repo.state.value.mine(pl.id), ch.id)]?.seriesId?.takeIf { it.isNotEmpty() }
        ?: return
    val show = repo.currentSeries?.takeIf { it.seriesId == sid } ?: repo.currentIndex.series.firstOrNull { it.seriesId == sid }
    lifecycleScope.launch {
        val info = try {
            repo.loadSeries(pl, sid)
        } catch (e: Exception) {
            return@launch
        }
        val all = info.seasons.flatMap { it.episodes }
        val at = all.indexOfFirst { it.id == ch.id }
        if (at < 0 || queue.size != 1 || queue[0].id != ch.id) return@launch
        queue = all
        index = at
        repo.playQueue = all
        if (show != null) {
            repo.currentSeries = show
            seriesHere = show
        }
        updateEpisodeButtons()
    }
}

/** A series' own buttons: its episodes, and the next one (11.3: also once the rest of the series is known). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.updateEpisodeButtons() {
    val series = queue.getOrNull(index)?.kind == Kind.SERIES
    episodesButton.visibility = if (series && queue.size > 1) View.VISIBLE else View.GONE
    nextButton.visibility = if (series && index < queue.size - 1) View.VISIBLE else View.GONE
}
