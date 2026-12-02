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
