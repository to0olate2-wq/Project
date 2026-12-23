package app.falak.player.record

/**
 * (11.0) An HLS channel saved in the buffer or a recording is many small files put one after the other. Each MPEG-TS
 * packet carries a small number that goes up by one (0 to 15, per track); a player reading the parts one by one doesn't
 * look at it (ExoPlayer's HLS mode), but in one long stream it does: a number that repeats is taken for a copy and
 * dropped, one that jumps throws away the frame being put together. Providers often start each part's numbers afresh,
 * or number them wrongly, so the picture broke only through the buffer. Here the numbers are written again so they run
 * on across the parts; nothing else in the packets changes.
 */
internal class TsCounters {
    /** The last number written per track (packet id), −1 = none yet. */
    private val last = IntArray(8192) { -1 }

    /** Renumbers the packets of one whole part, in place. Anything that isn't MPEG-TS is left as it is. */
    fun renumber(b: ByteArray, len: Int = b.size) {
        if (len < PACKET || b[0] != SYNC || (len >= 2 * PACKET && b[PACKET] != SYNC)) return
        var i = 0
        while (i + PACKET <= len) {
            if (b[i] != SYNC) return
            val pid = ((b[i + 1].toInt() and 0x1F) shl 8) or (b[i + 2].toInt() and 0xFF)
            if (pid != EMPTY) {
                val flags = b[i + 3].toInt() and 0xFF
                val old = last[pid]
                // Only a packet that carries data counts up.
                val number = when {
                    flags and 0x10 == 0 -> if (old < 0) flags and 0x0F else old
                    old < 0 -> flags and 0x0F
                    else -> (old + 1) and 0x0F
                }
                if (flags and 0x10 != 0) last[pid] = number
                b[i + 3] = ((flags and 0xF0) or number).toByte()
            }
            i += PACKET
        }
    }

    private companion object {
        const val PACKET = 188
        const val SYNC = 0x47.toByte()

        /** Padding packets have no numbers. */
        const val EMPTY = 0x1FFF
    }
}
