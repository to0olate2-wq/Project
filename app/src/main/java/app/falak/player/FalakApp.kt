package app.falak.player

import kotlinx.coroutines.asCoroutineDispatcher
import android.app.Application
import android.content.Context
import android.os.Build
import android.app.ActivityManager
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import app.falak.player.data.Repository
import app.falak.player.sync.AutoSync
import app.falak.player.sync.RemoteBridge
import app.falak.player.sync.RemoteServer
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File

class FalakApp : Application(), ImageLoaderFactory {
    lateinit var repo: Repository
        private set

    /** Sync with linked devices; runs only while the app is on screen and sync is on. */
    val autoSync: AutoSync by lazy {
        AutoSync(this, repo).also { a -> a.onAsk = { ask -> app.falak.player.sync.LinkCommands.answer(this, repo, ask) } }
    }

    /** The phone remote's server: while the app is on screen and a phone is paired (or pairing). */
    val remote: RemoteServer by lazy { RemoteServer(this, repo) }

    /** Settings → Phone remote is open (pairing a phone). */
    var pairingRemote = false
        set(value) {
            field = value
            refreshRemote()
        }
    private var visible = 0
    private val main = Handler(Looper.getMainLooper())
    private val stopSync = Runnable {
        refreshSync()
        refreshRemote()
        PrayerAlerts.schedule(this, repo, visible = false)
    }

    override fun newImageLoader(): ImageLoader = imageLoaderFor(this)

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
        OfflineCenter.init(this)
        // Recordings: what's due starts, the next one gets its alarm; old pause buffers go.
        app.falak.player.record.Captures.clearLeftovers(this)
        app.falak.player.record.GallerySave.clearLeftovers(this)
        // Torrent links: whatever a film that was still arriving left behind.
        if (app.falak.player.torrent.Torrents.available) app.falak.player.torrent.Torrents.clearLeftovers(this)
        app.falak.player.record.RecordCenter.init(this)
        app.falak.player.record.RecordCenter.onAppStart()
        // "Open when the TV starts": also when it wakes from standby with the app left open.
        app.falak.player.record.StartWithTv.watchWake(this) { visible > 0 }
        watchForSync()
        FreezeWatch.start(filesDir)
        // (10.2, the audit's emulator check) Small settings files the first page reads: asking for them here starts
        // their reading on Android's own thread, so the page finds them ready instead of waiting on the main thread
        // (checkForUpdates, ExitReasons, AccountStore, PlaylistNotes did, 0.1-0.3 s on the phone emulator).
        for (name in EARLY_PREFS) getSharedPreferences(name, MODE_PRIVATE)
        // (11.0) The device's list of decoders is asked for here, off the main thread: the first player needs the answer.
        Thread({ app.falak.player.player.PlayableVideo.freshDecoder }, "decoders").apply { isDaemon = true }.start()
        // (8.69) The device check's build: where the main thread spends its time (BenchHot).
        if (BuildConfig.BUILD_TYPE == "bench") {
            BenchHot.start()
            val filter = android.content.IntentFilter("app.falak.player.BENCH_HOT")
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    BenchHot.dump(i.getStringExtra("label") ?: "?")
                }
            }
            androidx.core.content.ContextCompat.registerReceiver(this, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        }
        FreezeWatch.note("app started")
        app.falak.player.data.Avatars.photoDir = java.io.File(filesDir, "avatars")

        // Save any crash so the next launch can report it (personal details taken out, see CrashReports).
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val header = "The Player ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} " +
                    "(SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n\n"
                File(filesDir, Repository.CRASH_FILE).writeText(
                    // (11.3) Room for the last steps: a report is cut at 8,000 letters, and a long error took them all.
                    header + error.stackTraceToString().take(5_500) + "\n\nLast steps:\n" + FreezeWatch.recent(),
                )
            } catch (t: Throwable) {
                // nothing else we can do
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun watchForSync() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                visible++
                main.removeCallbacks(stopSync)
                refreshSync()
                refreshRemote()
                if (visible == 1) PrayerAlerts.schedule(this@FalakApp, repo, visible = true)
                if (visible == 1) Stats.start(this@FalakApp, repo)
                // (11.3) A recording Android didn't let start in the background: now it may.
                if (visible == 1) app.falak.player.record.RecordCenter.onAppShown()
                if (visible == 1) ProgramAlerts.setVisible(this@FalakApp, true)
            }

            override fun onActivityStopped(activity: Activity) {
                visible = (visible - 1).coerceAtLeast(0)
                if (visible == 0) Stats.stop()
                // Reminders from now on come as notifications.
                if (visible == 0) ProgramAlerts.setVisible(this@FalakApp, false)
                // Not straight away: going from the lists to the player stops one screen as the next starts.
                if (visible == 0) main.postDelayed(stopSync, 30_000)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {
                RemoteBridge.activity = java.lang.ref.WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (RemoteBridge.activity?.get() === activity) RemoteBridge.activity = null
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        // Switched on or off, linked or unlinked.
        MainScope().launch {
            repo.state.map { it.settings.syncOn to it.sync.key }.distinctUntilChanged().collect { refreshSync() }
        }
        MainScope().launch {
            repo.state.map { it.remotes.isNotEmpty() }.distinctUntilChanged().collect { refreshRemote() }
        }
        // Prayer reminders switched on or off, or another method or city chosen.
        MainScope().launch {
            repo.state.map { s -> s.settings.let { listOf(it.prayerMode, it.prayerMethod, it.prayerAsr, it.prayerCity) } }.distinctUntilChanged()
                .collect { PrayerAlerts.schedule(this@FalakApp, repo, visible > 0) }
        }
    }

    private fun refreshRemote() {
        if (visible > 0 && (pairingRemote || repo.state.value.remotes.isNotEmpty())) {
            remote.start()
        } else if (remote.running) {
            remote.stop()
        }
    }

    private fun refreshSync() {
        val s = repo.state.value
        if (visible > 0 && s.settings.syncOn && s.sync.key.isNotEmpty()) {
            autoSync.start(s.sync.key)
        } else if (autoSync.runningKey != null) {
            autoSync.stop()
        }
    }
}

/**
 * Pictures (logos, posters) are the app's biggest memory user. Keep the in-memory cache small and
 * fixed (TV boxes have little RAM shared with video decoding), keep a disk cache, and cache logos
 * even when the provider says not to, so lists don't re-download them on every scroll.
 */
/** (10.2) Settings files read as the first page opens; see FalakApp.onCreate. */
private val EARLY_PREFS = listOf("updates", "diagnostics", "accounts", "account_note", "playlist_notes", "play_from", "kids_time")

private val pictureWork by lazy {
    java.util.concurrent.Executors.newFixedThreadPool(2) { r ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE)
            r.run()
        }, "picture-work").apply { isDaemon = true }
    }.asCoroutineDispatcher()
}

private fun imageLoaderFor(app: Application): ImageLoader {
    val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val share = if (am.isLowRamDevice) 0.10 else 0.15
    val bytes = (am.memoryClass * 1024.0 * 1024.0 * share).toLong().coerceIn(16L shl 20, 64L shl 20).toInt()
    return ImageLoader.Builder(app)
        .memoryCache { MemoryCache.Builder(app).maxSizeBytes(bytes).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(app.cacheDir.resolve("images"))
                .maxSizeBytes(250L * 1024 * 1024)
                .build()
        }
        .allowRgb565(true)
        .respectCacheHeaders(false)
        // (8.81) Pictures are made ready two at a time, just under the screen's priority: a row moving in brings a
        // dozen at once, and on a four-core box they took the processor from the screen while it moved.
        .decoderDispatcher(pictureWork)
        .build()
}

val Context.repo: Repository
    get() = (applicationContext as FalakApp).repo

val Context.autoSync: AutoSync
    get() = (applicationContext as FalakApp).autoSync

val Context.falakApp: FalakApp
    get() = applicationContext as FalakApp
