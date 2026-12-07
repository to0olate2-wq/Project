package app.falak.player.ui

import kotlinx.coroutines.asCoroutineDispatcher

/**
 * (8.69) One thread at background priority for work that must not take the processor from the screen or from
 * what the person is waiting for (a search's sounds worked out ahead, the search list made ready after opening).
 */
internal object QuietWork {
    val dispatcher by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "quiet-ui-work").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }
}

/**
 * (8.80, the owner: the TV stutters for a while after the app opens, smooth once it has run an hour) Two threads
 * at background priority for the passes over the whole playlist or guide that pages start by themselves (sports
 * and films on now, popular, "because you watched", collections, recently added): the screen and the remote come
 * first, so they finish a little later instead of taking the processor while the remote moves. [settle]: a short
 * wait first, so several changes close together (the lists swapped in after opening, guide answers) are worked
 * out once.
 */
internal object BackgroundPass {
    val dispatcher by lazy {
        java.util.concurrent.Executors.newFixedThreadPool(2) { r ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "background-pass").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    private val underTests = android.os.Build.FINGERPRINT == "robolectric"

    suspend fun settle(ms: Long = 700) {
        if (!underTests) kotlinx.coroutines.delay(ms)
    }
}
