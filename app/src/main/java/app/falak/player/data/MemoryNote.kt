package app.falak.player.data

/** (8.67) How full the app's memory is, for the steps of a freeze or crash report: "heap 210 of 512 MB". */
object MemoryNote {
    fun heap(): String {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        return "heap $used of ${rt.maxMemory() / (1024 * 1024)} MB"
    }

    /** Garbage collection since the app started: "GC 24 times, 9989 ms, 2 blocking" (empty if unknown). */
    fun gc(): String = try {
        val count = android.os.Debug.getRuntimeStat("art.gc.gc-count")
        val ms = android.os.Debug.getRuntimeStat("art.gc.gc-time")
        val blocking = android.os.Debug.getRuntimeStat("art.gc.blocking-gc-count")
        if (count.isNullOrEmpty()) "" else "GC $count times, $ms ms, ${blocking ?: "?"} blocking"
    } catch (e: Throwable) {
        ""
    }
}
