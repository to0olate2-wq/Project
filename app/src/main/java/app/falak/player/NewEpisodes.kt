package app.falak.player

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.falak.player.data.Caught
import app.falak.player.data.Channel
import app.falak.player.data.FollowedSeries
import app.falak.player.data.Kind
import app.falak.player.data.Notice
import app.falak.player.data.Notifier
import app.falak.player.data.Playlist
import app.falak.player.data.Repository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Followed series: any new episodes since last time? Asked while the app is open (a few minutes after a playlist opens)
 * and, since 11.6 (the owner: it only looked with the app open), once a day with it closed. It only looks and tells:
 * nothing is downloaded.
 */
object NewEpisodes {
    private const val WORK = "new-episodes"

    /** A series isn't asked about again sooner than this. */
    const val CHECK_MS = 6 * 3_600_000L

    /** At most this many a playlist at one go: each is a question to the provider. */
    private const val AT_ONCE = 25

    /** The provider didn't answer this many times in a row: it is left alone until the next look. */
    private const val GIVE_UP = 3

    /** The followed series to ask about now, the ones asked longest ago first. */
    fun due(all: List<FollowedSeries>, now: Long): List<FollowedSeries> =
        all.filter { now - it.checkedAt > CHECK_MS }.sortedBy { it.checkedAt }.take(AT_ONCE)

    /**
     * Looks at the followed series of [p], one at a time. Each find goes to What's new and to [onNew]. [ready] waits
     * while something plays and says false to stop. [showOf] finds the series in the open playlist, if it is there.
     */
    suspend fun check(repo: Repository, p: Playlist, showOf: (String) -> Channel?, ready: suspend () -> Boolean, onNew: (Notice) -> Unit) {
        if (repo.xtreamFor(p) == null && !p.isCombined && !p.isPortal) return
        var failed = 0
        for (f in due(repo.state.value.followed[p.id].orEmpty(), System.currentTimeMillis())) {
            if (!ready()) return
            val count = try {
                repo.loadSeries(p, f.seriesId).seasons.sumOf { it.episodes.size }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Caught.note("checking for new episodes", e)
                if (++failed >= GIVE_UP) return
                continue // the server didn't answer: try again next time
            }
            failed = 0
            repo.setFollowedCount(p.id, f.seriesId, count)
            if (f.episodes > 0 && count > f.episodes) {
                val show = showOf(f.seriesId)
                    ?: Channel(id = "series:${f.seriesId}", name = f.name, group = "", url = "", logo = f.logo, kind = Kind.SERIES, seriesId = f.seriesId)
                onNew(repo.addEpisodeNotice(p, show, count - f.episodes))
            }
            delay(1_500)
        }
    }

    /** The daily look: on while a series is followed and its news is wanted ([on]). It keeps its time once it is set. */
    fun daily(context: Context, on: Boolean) {
        runCatching {
            val work = WorkManager.getInstance(context)
            if (!on) {
                work.cancelUniqueWork(WORK)
                return
            }
            work.enqueueUniquePeriodicWork(
                WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<NewEpisodesWorker>(24, TimeUnit.HOURS)
                    // (The app itself has just looked, or is about to.)
                    .setInitialDelay(20, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }
    }
}

/** The daily look at the followed series, with the app closed (see [NewEpisodes]). */
class NewEpisodesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as? FalakApp)?.repo ?: return Result.success()
        fun busy() = repo.playerOpen || repo.previewOpen || repo.listening
        val s = repo.state.value
        for (p in s.playlists) {
            // Something plays: the provider may allow one connection. The app looks by itself later.
            if (busy() || isStopped) break
            if (s.followed[p.id].orEmpty().isEmpty()) continue
            NewEpisodes.check(repo, p, showOf = { null }, ready = { !busy() && !isStopped }) { notice ->
                val now = repo.state.value.settings
                if (now.notifyNew && !now.kidsMode && !repo.kidsActive) Notifier.newContent(applicationContext, notice)
            }
        }
        // What was found is written to the disk a moment later, on a thread of its own.
        delay(2_000)
        return Result.success()
    }
}
