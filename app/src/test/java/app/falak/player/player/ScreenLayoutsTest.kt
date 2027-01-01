package app.falak.player.player

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutsTest {
    private val L = ScreenLayouts
    private val screens = listOf(960 to 540, 1920 to 1080, 800 to 360, 915 to 412, 1280 to 800, 1000 to 400, 640 to 360)

    private fun inside(r: IntArray, w: Int, h: Int) = r[0] >= 0 && r[1] >= 0 && r[2] <= w && r[3] <= h && r[2] > r[0] && r[3] > r[1]
    private fun apart(a: IntArray, b: IntArray) = a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1]
    private fun wide(r: IntArray) = Math.abs((r[2] - r[0]) * 9.0 / 16 - (r[3] - r[1])) < 2

    @Test fun theSmallOneStaysInItsCorner() {
        for ((w, h) in screens) for (c in 0..3) {
            val r = L.small(w, h, c, 16, 16)
            assertTrue("$w x $h", inside(r, w, h) && wide(r) && r[2] - r[0] <= w / 3)
            assertEquals(c, L.nearest((r[0] + r[2]) / 2, (r[1] + r[3]) / 2, w, h))
            assertEquals(c, L.mirrored(L.mirrored(c)))
            assertEquals(L.atBottom(c), L.atBottom(L.mirrored(c)))
            assertTrue(L.atRight(c) != L.atRight(L.mirrored(c)))
        }
        assertArrayEquals(intArrayOf(614, 345, 912, 513), L.small(960, 540, L.BOTTOM_RIGHT, 48, 27))
    }

    @Test fun oneBigAndTheOthersBesideIt() {
        for ((w, h) in screens) for (n in 3..4) for (big in 0 until n) {
            val r = L.oneBig(n, big, w, h, 12)
            for (i in 0 until n) {
                assertTrue("$w x $h, $n, $big: ${r[i].toList()}", inside(r[i], w, h) && wide(r[i]))
                for (j in 0 until i) assertTrue(apart(r[i], r[j]))
                if (i != big) assertTrue((r[big][2] - r[big][0]) > 2 * (r[i][2] - r[i][0]))
            }
        }
    }

    @Test fun theArrowsWithOneBig() {
        // Four, the third one big: the others are 0, 1, 3 from the top.
        fun go(at: Int, k: String, last: Int = -1) = L.stepOneBig(at, 2, 4, k == "l", k == "r", k == "u", k == "d", last)
        assertEquals(0, go(2, "r")); assertEquals(3, go(2, "r", last = 3)); assertEquals(2, go(2, "l")); assertEquals(2, go(2, "u"))
        assertEquals(1, go(0, "d")); assertEquals(3, go(1, "d")); assertEquals(3, go(3, "d")); assertEquals(0, go(0, "u")); assertEquals(2, go(3, "l"))
        assertEquals(1, go(1, "r"))
    }
}
