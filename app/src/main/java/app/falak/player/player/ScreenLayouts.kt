package app.falak.player.player

/**
 * Where each picture stands with several screens on (12.4; before, all had one size). Two: [SIDE] by side, or one on
 * the whole screen with the other small in its [CORNER]. Three or four: a [GRID], or one [BIG] with the others in a
 * column beside it. Only numbers here (left, top, right, bottom in px), so it is tested without a screen.
 */
object ScreenLayouts {
    const val SIDE = "side"
    const val CORNER = "corner"
    const val GRID = "grid"
    const val BIG = "big"

    const val BOTTOM_RIGHT = 0
    const val BOTTOM_LEFT = 1
    const val TOP_RIGHT = 2
    const val TOP_LEFT = 3

    fun atBottom(corner: Int) = corner == BOTTOM_RIGHT || corner == BOTTOM_LEFT
    fun atRight(corner: Int) = corner == BOTTOM_RIGHT || corner == TOP_RIGHT

    /** The same height, on the other side (the panel on the right covers that one). */
    fun mirrored(corner: Int): Int = when (corner) {
        BOTTOM_RIGHT -> BOTTOM_LEFT
        BOTTOM_LEFT -> BOTTOM_RIGHT
        TOP_RIGHT -> TOP_LEFT
        else -> TOP_RIGHT
    }

    /** The corner nearest to where a small picture was let go ([x], [y]: its middle). */
    fun nearest(x: Int, y: Int, w: Int, h: Int): Int = when {
        y >= h / 2 -> if (x >= w / 2) BOTTOM_RIGHT else BOTTOM_LEFT
        else -> if (x >= w / 2) TOP_RIGHT else TOP_LEFT
    }

    /**
     * The small picture in its [corner] of a [w]x[h] screen held on its side: under a third of it, [side] and [edge] px
     * from the edges. Above and below it keeps to the big picture (a tablet's has black over and under it).
     */
    fun small(w: Int, h: Int, corner: Int, side: Int, edge: Int): IntArray {
        val sh = minOf(w * 5 / 16 * 9 / 16, h * 37 / 100)
        val sw = sh * 16 / 9
        val black = ((h - w * 9 / 16) / 2).coerceAtLeast(0)
        val l = if (atRight(corner)) w - side - sw else side
        val t = if (atBottom(corner)) h - black - edge - sh else black + edge
        return intArrayOf(l, t, l + sw, t + sh)
    }

    /** One big picture ([bigAt] of [n]) on the left, the others one under the other on its right, all in their order. */
    fun oneBig(n: Int, bigAt: Int, w: Int, h: Int, gap: Int): Array<IntArray> {
        // Three small ones with their gaps are as tall as the big one.
        fun smallHeight(big: Int) = (big * 9 / 16 - 2 * gap) / 3
        var bw = ((w - 3 * gap + 32 * gap / 27) * 3 / 4).coerceAtMost((h - 2 * gap) * 16 / 9)
        while (bw > 0 && bw + smallHeight(bw) * 16 / 9 + 3 * gap > w) bw--
        val bh = bw * 9 / 16
        val sh = smallHeight(bw)
        val sw = sh * 16 / 9
        val left = (w - bw - gap - sw) / 2
        val top = (h - bh) / 2
        val small = (n - 1) * sh + (n - 2) * gap
        var t = (h - small) / 2
        return Array(n) { i ->
            if (i == bigAt) {
                intArrayOf(left, top, left + bw, top + bh)
            } else {
                intArrayOf(left + bw + gap, t, left + bw + gap + sw, t + sh).also { t += sh + gap }
            }
        }
    }

    /** [oneBig] with a remote: the picture an arrow goes to from [at] ([last]: the small one it was on before the big one). */
    fun stepOneBig(at: Int, bigAt: Int, n: Int, left: Boolean = false, right: Boolean = false, up: Boolean = false, down: Boolean = false, last: Int = -1): Int {
        val small = (0 until n).filter { it != bigAt }
        if (at == bigAt) return if (right) last.takeIf { it in small } ?: small.first() else at
        val row = small.indexOf(at)
        return when {
            left -> bigAt
            up -> small[(row - 1).coerceAtLeast(0)]
            down -> small[(row + 1).coerceAtMost(small.size - 1)]
            else -> at
        }
    }
}
