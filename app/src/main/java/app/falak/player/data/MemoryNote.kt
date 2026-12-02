package app.falak.player.data

/** (8.67) How full the app's memory is, for the steps of a freeze or crash report: "heap 210 of 512 MB". */
object MemoryNote {
    fun heap(): String {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        return "heap $used of ${rt.maxMemory() / (1024 * 1024)} MB"
    }

}
