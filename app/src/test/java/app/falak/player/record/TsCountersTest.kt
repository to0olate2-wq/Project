package app.falak.player.record

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TsCountersTest {
    private fun packet(pid: Int, number: Int, data: Boolean = true) = ByteArray(188) { (it % 7).toByte() }.also {
        it[0] = 0x47
        it[1] = (0x40 or (pid shr 8)).toByte()
        it[2] = pid.toByte()
        it[3] = ((if (data) 0x10 else 0x20) or number).toByte()
    }

    private fun part(vararg p: ByteArray) = p.fold(ByteArray(0)) { a, b -> a + b }
    private fun numbers(b: ByteArray) = (0 until b.size / 188).map { b[it * 188 + 3].toInt() and 0x0F }

    @Test
    fun runsOnFromOnePartToTheNextPerTrack() {
        val c = TsCounters()
        val a = part(packet(256, 14), packet(257, 3), packet(256, 15), packet(256, 0))
        c.renumber(a)
        assertEquals(listOf(14, 3, 15, 0), numbers(a))
        // The next part starts afresh, repeats a number and skips one.
        val b = part(packet(256, 0), packet(257, 0), packet(256, 0), packet(256, 5))
        c.renumber(b)
        assertEquals(listOf(1, 4, 2, 3), numbers(b))
    }

    @Test
    fun packetsWithoutDataDontCountAndNothingElseChanges() {
        val c = TsCounters()
        val before = part(packet(256, 5), packet(256, 9, data = false), packet(256, 9), packet(0x1FFF, 7))
        val b = before.copyOf()
        c.renumber(b)
        assertEquals(listOf(5, 5, 6, 7), numbers(b))
        for (i in b.indices) if (i % 188 != 3) assertEquals(before[i], b[i])
        assertEquals(0x20, b[188 + 3].toInt() and 0xF0)
    }

    @Test
    fun otherFilesAreLeftAsTheyAre() {
        val mp4 = ByteArray(1000) { it.toByte() }
        val same = mp4.copyOf()
        TsCounters().renumber(same)
        assertArrayEquals(mp4, same)
    }
}
