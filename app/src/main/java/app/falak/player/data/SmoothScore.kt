package app.falak.player.data

import kotlin.math.roundToInt

/**
 * (8.77) The smoothness check's arithmetic (Settings → Help and about → Check smoothness; ui/SmoothCheck.kt runs it):
 * the time each frame took while the app moved through a page by itself, measured on the device it runs on. No
 * Android in here, so it is tested on its own (SmoothScoreTest).
 *
 * A frame is **slow** when it took longer than one and a half of the screen's frames (25 ms at 60 Hz: at least one
 * picture of the screen showed the old frame again, a visible stutter); a **stall** is one over 250 ms (a jump the eye
 * can't miss). A page is "Smooth" with at most 5% slow frames and no stall, "A little uneven" up to 15% and one
 * stall, else "Not smooth". The emulators in CI draw with the processor and can't say this: only a real device can.
 */
object SmoothScore {
    const val STALL_MS = 250f
    const val SMOOTH_SLOW = 0.05f
    const val UNEVEN_SLOW = 0.15f

    /** The first line of the report it sends (CrashText.type knows it by this). */
    const val TITLE = "Smoothness check"

    enum class Verdict(val words: String) { SMOOTH("Smooth"), UNEVEN("A little uneven"), ROUGH("Not smooth"), NONE("Nothing measured") }

    /** One page's numbers. [frames] = frames drawn while moving; [openWorstMs] = the slowest frame while it opened. */
    data class Page(
        val name: String,
        val frames: Int,
        val slow: Int,
        val stalls: Int,
        val worstMs: Int,
        val medianMs: Int,
        val openWorstMs: Int,
        val verdict: Verdict,
    ) {
        val slowShare: Float get() = if (frames == 0) 0f else slow.toFloat() / frames
        fun line(): String =
            if (frames == 0) "$name: ${verdict.words}"
            else "$name: ${verdict.words} · ${(slowShare * 100).roundToInt()}% slow frames · worst ${worstMs} ms · usual ${medianMs} ms" +
                (if (stalls > 0) " · $stalls jump${if (stalls == 1) "" else "s"}" else "") +
                " · opening worst ${openWorstMs} ms"
    }

    fun page(name: String, moving: List<Float>, opening: List<Float>, refreshHz: Float): Page {
        val budget = 1000f / refreshHz.coerceIn(20f, 240f)
        val slowAt = budget * 1.5f
        val slow = moving.count { it > slowAt }
        val stalls = moving.count { it > STALL_MS }
        val sorted = moving.sorted()
        val share = if (moving.isEmpty()) 0f else slow.toFloat() / moving.size
        val verdict = when {
            moving.isEmpty() -> Verdict.NONE
            share <= SMOOTH_SLOW && stalls == 0 -> Verdict.SMOOTH
            share <= UNEVEN_SLOW && stalls <= 1 -> Verdict.UNEVEN
            else -> Verdict.ROUGH
        }
        return Page(
            name = name,
            frames = moving.size,
            slow = slow,
            stalls = stalls,
            worstMs = (sorted.lastOrNull() ?: 0f).roundToInt(),
            medianMs = (if (sorted.isEmpty()) 0f else sorted[sorted.size / 2]).roundToInt(),
            openWorstMs = (opening.maxOrNull() ?: 0f).roundToInt(),
            verdict = verdict,
        )
    }

    /** The whole app: the worst of its pages (one rough page is what a person notices). */
    fun overall(pages: List<Page>): Verdict {
        val measured = pages.filter { it.verdict != Verdict.NONE }
        return when {
            measured.isEmpty() -> Verdict.NONE
            measured.any { it.verdict == Verdict.ROUGH } -> Verdict.ROUGH
            measured.any { it.verdict == Verdict.UNEVEN } -> Verdict.UNEVEN
            else -> Verdict.SMOOTH
        }
    }

    /** The report: what the check found, the screen's refresh rate and the look (no names, no links). */
    fun report(pages: List<Page>, refreshHz: Float, look: String, items: Int, extra: List<String> = emptyList()): String =
        buildString {
            appendLine("$TITLE: ${overall(pages).words}")
            appendLine("Screen ${refreshHz.roundToInt()} Hz, look $look, $items items in the playlist")
            pages.forEach { appendLine(it.line()) }
            extra.forEach { appendLine(it) }
        }.trimEnd()
}
