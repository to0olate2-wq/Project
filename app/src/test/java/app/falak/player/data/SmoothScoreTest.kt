package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** (8.77) The smoothness check's verdicts (data/SmoothScore.kt). */
class SmoothScoreTest {
    private fun frames(n: Int, ms: Float) = List(n) { ms }

    @Test
    fun steadyFramesAreSmooth() {
        val p = SmoothScore.page("Home", frames(200, 12f) + frames(5, 30f), frames(10, 80f), 60f)
        assertEquals(SmoothScore.Verdict.SMOOTH, p.verdict)
        assertEquals(5, p.slow)
        assertEquals(80, p.openWorstMs)
        assertEquals(12, p.medianMs)
    }

    @Test
    fun oneJumpOrSomeStutterIsUneven() {
        assertEquals(SmoothScore.Verdict.UNEVEN, SmoothScore.page("Films", frames(199, 12f) + listOf(400f), emptyList(), 60f).verdict)
        assertEquals(SmoothScore.Verdict.UNEVEN, SmoothScore.page("Films", frames(90, 12f) + frames(10, 30f), emptyList(), 60f).verdict)
    }

    @Test
    fun muchStutterOrSeveralJumpsIsNotSmooth() {
        assertEquals(SmoothScore.Verdict.ROUGH, SmoothScore.page("Live TV", frames(70, 12f) + frames(30, 40f), emptyList(), 60f).verdict)
        assertEquals(SmoothScore.Verdict.ROUGH, SmoothScore.page("Live TV", frames(200, 12f) + listOf(300f, 500f), emptyList(), 60f).verdict)
    }

    @Test
    fun aFiftyHertzScreenGetsItsOwnFrameTime() {
        // 30 ms is slow at 60 Hz (25 ms) but not at 50 Hz (30 ms is under 1.5 × 20 = 30… equal: not slow).
        assertEquals(0, SmoothScore.page("Home", frames(100, 30f), emptyList(), 50f).slow)
        assertEquals(100, SmoothScore.page("Home", frames(100, 30f), emptyList(), 60f).slow)
    }

    @Test
    fun theWholeAppIsItsWorstPageAndTheReportSaysSo() {
        val good = SmoothScore.page("Home", frames(100, 10f), emptyList(), 60f)
        val bad = SmoothScore.page("Live TV", frames(50, 10f) + frames(50, 60f), emptyList(), 60f)
        val none = SmoothScore.page("Series", emptyList(), emptyList(), 60f)
        assertEquals(SmoothScore.Verdict.ROUGH, SmoothScore.overall(listOf(good, bad, none)))
        assertEquals(SmoothScore.Verdict.NONE, SmoothScore.overall(listOf(none)))
        val report = SmoothScore.report(listOf(good, bad), 60f, "classic", 1234)
        assertTrue(report.startsWith("Smoothness check: Not smooth"))
        assertTrue("Live TV: Not smooth · 50% slow frames" in report)
        assertEquals("smooth", CrashText.type(report))
        assertEquals("Smoothness check: Not smooth", CrashText.signature("smooth", report))
        // (8.79) The lines of where the app was busy survive the report's cleaning as they are.
        val busy = "    1240 ms in MessageQueue.nativePollOnce (line -2)  <-  LibraryScreenKt.LibraryScreen (line 255)"
        val withBusy = SmoothScore.report(listOf(good), 60f, "cinema", 10, listOf("Home: heap 210 of 384 MB", busy))
        assertTrue(busy in CrashText.scrub(withBusy))
    }
}
