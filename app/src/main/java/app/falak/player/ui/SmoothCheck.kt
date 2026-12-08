package app.falak.player.ui

import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import app.falak.player.BuildConfig
import app.falak.player.data.Kind
import app.falak.player.data.SmoothScore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager

/**
 * (8.77, the owner: "a way to know whether the app is smooth on the TV before people try it") Settings → Help and
 * about → Check smoothness (TV). For about a minute the app moves through its own pages by itself, as fast as a
 * person with a remote (Home, Live TV with its small picture, Films, Series, the TV guide, Settings), and notes the time
 * between one screen frame and the next (Choreographer, the clock Compose itself draws by): a gap longer than a frame
 * is a stutter. Then it says per page whether that was smooth (SmoothScore) and can send the numbers to the
 * developer like a crash report.
 *
 * (8.78) It moves the focus the way the arrows would (Compose's FocusManager), without making key presses, and uses
 * nothing Android-wide that 8.76 didn't already use: 8.77's frame-metrics listener and made-up key presses were the
 * only new things in its file when Play Protect blocked it. Never OK, so nothing plays full screen and nothing is
 * changed. A key pressed by the person (Back…) stops it. The emulators in CI can't judge this (they draw with the processor): run it on the box.
 */
object SmoothCheck {
    var running by mutableStateOf(false)
        private set
    var stepName by mutableStateOf("")
        private set
    var stepAt by mutableStateOf(0)
        private set
    var stepCount by mutableStateOf(0)
        private set
    var result by mutableStateOf<Result?>(null)

    class Result(val pages: List<SmoothScore.Page>, val report: String) {
        val verdict: SmoothScore.Verdict get() = SmoothScore.overall(pages)
    }

    /** The main window's focus (set by [SmoothCheckNote], which is always on the page). */
    internal var focus: FocusManager? = null

    /** The test build's device walk asks for it (BenchSeedActivity, `--ez smoothcheck true`). */
    var benchAsked by mutableStateOf(false)

    private var job: Job? = null

    fun cancel() {
        job?.cancel()
    }

    /**
     * (8.79, the owner's Formuler sent jumps of 2–3.4 s on every list page) Where the main thread is while it is busy
     * for more than [BUSY_MS] during the check: every [EVERY_MS] a second thread asks the main thread for a sign of
     * life; while none comes, it reads the main thread's stack (as FreezeWatch and BenchHot already do) and counts
     * the frame at the top with the app's own frame nearest it. Only while the check runs.
     */
    private class Sampler {
        @Volatile var active = true
        @Volatile private var lastPong = android.os.SystemClock.uptimeMillis()
        private val counts = HashMap<String, Int>()
        private var busyMs = 0L
        private var drawMs = 0L

        /** Handing the frame to the drawing thread, which waits while the screen's chip is still drawing the last one. */
        private fun drawing(e: StackTraceElement) =
            "HardwareRenderer" in e.className || "ThreadedRenderer" in e.className || "RenderNode" in e.className

        fun start() {
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            val mainThread = android.os.Looper.getMainLooper().thread
            val pong = Runnable { lastPong = android.os.SystemClock.uptimeMillis() }
            Thread({
                var asked = 0L
                while (active) {
                    try {
                        Thread.sleep(EVERY_MS)
                    } catch (e: InterruptedException) {
                        return@Thread
                    }
                    val now = android.os.SystemClock.uptimeMillis()
                    if (lastPong >= asked) {
                        asked = now
                        main.post(pong)
                        continue
                    }
                    if (now - asked < BUSY_MS) continue
                    val stack = mainThread.stackTrace
                    if (stack.isEmpty()) continue
                    // (8.82) The app's own frame nearest the top that isn't a lambda R8 merged with others (those
                    // carried a made-up name, "AuraKt$$ExternalSyntheticLambda36", on pages that aren't Aura's).
                    val mine = stack.firstOrNull { it.className.startsWith("app.falak.player") && "SmoothCheck" !in it.className && "\$\$" !in it.className }
                    // (8.84) Below a frame of Java or Android itself, the first one of a library (Compose, Coil…), which
                    // says what part of the screen's work it was ("Reference.getReferent" alone said nothing).
                    val lib = if (system(stack[0].className)) stack.firstOrNull { !system(it.className) && !it.className.startsWith("app.falak.player") } else null
                    val key = short(stack[0]) + (lib?.let { "  <-  " + short(it) } ?: "") + "  <-  " + (mine?.let { short(it) } ?: "(not the app's code)")
                    synchronized(counts) {
                        counts[key] = (counts[key] ?: 0) + 1
                        busyMs += EVERY_MS
                        if (drawing(stack[0])) drawMs += EVERY_MS
                    }
                }
            }, "smooth-check-busy").apply {
                isDaemon = true
                start()
            }
        }

        /** The five places it was busy most since the last call, then starts counting again. */
        fun take(): List<String> = synchronized(counts) {
            val top = counts.entries.sortedByDescending { it.value }.take(5).map { "    ${it.value * EVERY_MS} ms in ${it.key}" }
            val total = busyMs
            val draw = drawMs
            counts.clear()
            busyMs = 0
            drawMs = 0
            if (total == 0L) emptyList() else listOf("  busy ${total} ms in all, ${draw} ms of it waiting for the drawing:") + top
        }

        private fun system(c: String) =
            c.startsWith("java.") || c.startsWith("android.") || c.startsWith("dalvik.") || c.startsWith("libcore.") ||
                c.startsWith("kotlin.") || c.startsWith("sun.") || c.startsWith("com.android.")

        // "LibraryScreenKt.LibraryScreen (line 255)": not "File:255", which the report's cleaning reads as a server name.
        private fun short(e: StackTraceElement) = e.className.substringAfterLast('.') + "." + e.methodName + " (line " + e.lineNumber + ")"

        companion object {
            const val EVERY_MS = 20L
            // (8.82) 45 ms (was 120); (8.83) 30 ms: a frame late by one screen frame is seen too.
            const val BUSY_MS = 30L
        }
    }

    /**
     * (8.83) How late the late frames were while moving: by one screen frame (shown twice) or by more. Frames a
     * little late are the drawing of each moment taking just over a screen frame; longer ones are hold-ups.
     */
    private fun lateness(gaps: List<Float>, hz: Float): String {
        val frame = 1000f / hz.coerceAtLeast(1f)
        val one = gaps.count { it > frame * 1.5f && it <= frame * 2.5f }
        val more = gaps.count { it > frame * 2.5f }
        return "${gaps.size} frames, $one late by one screen frame, $more by more"
    }

    /**
     * (8.83) Whether Android has compiled the app ahead of time from the profile it carries (`ProfileVerifier` of
     * ProfileInstaller, which Compose already brings). Until it has, the app's code starts out interpreted after
     * every update and gets quicker as it is used: the first minutes are the slow ones.
     */
    private suspend fun compiled(context: android.content.Context): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val st = androidx.profileinstaller.ProfileVerifier.writeProfileVerification(context)
            when {
                st.isCompiledWithProfile -> "Compiled ahead of time: yes"
                st.hasProfileEnqueuedForCompilation() -> "Compiled ahead of time: not yet (Android does it when the box is idle)"
                // ProfileInstaller can't tell on Android 11 (and below 9): its answer is 4 << 16 there.
                st.profileInstallResultCode == 4 shl 16 -> "Compiled ahead of time: can't tell on this Android version"
                else -> "Compiled ahead of time: no (code ${st.profileInstallResultCode})"
            }
        } catch (e: Throwable) {
            "Compiled ahead of time: unknown"
        }
    }

    /**
     * (8.84) While Android's accessibility is on (a service that reads the screen, which some boxes and remote apps
     * turn on), Compose works out where everything on the screen is after each change: work the report showed on
     * the owner's box (Region, SemanticsNode). Only whether it is on, never which service.
     */
    private fun accessibility(context: android.content.Context): String {
        val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
        return when {
            am == null -> "Accessibility: unknown"
            !am.isEnabled -> "Accessibility: off"
            am.isTouchExplorationEnabled -> "Accessibility: on (with a screen reader)"
            else -> "Accessibility: on (a service that reads the screen)"
        }
    }

    private class Step(val name: String, val open: LibraryViewModel.() -> Unit, val moves: List<Triple<FocusDirection, Int, Long>>)

    private fun steps(vm: LibraryViewModel): List<Step> {
        val index = vm.index
        val hasLive = index.ofKind(Kind.LIVE).isNotEmpty()
        val rows = listOf(
            Triple(FocusDirection.Down, 5, 380L),
            Triple(FocusDirection.Right, 10, 260L),
            Triple(FocusDirection.Left, 10, 160L),
            Triple(FocusDirection.Down, 3, 380L),
            Triple(FocusDirection.Up, 8, 200L),
        )
        return buildList {
            add(Step("Home", { openSection(Section.HOME) }, rows))
            if (hasLive) {
                add(
                    Step(
                        "Live TV",
                        { openSection(Section.LIVE) },
                        listOf(
                            Triple(FocusDirection.Down, 6, 380L),
                            // Resting so the small picture starts, then moving on (its start and stop are measured too).
                            Triple(FocusDirection.Down, 1, 2_500L),
                            Triple(FocusDirection.Down, 12, 150L),
                            Triple(FocusDirection.Right, 1, 2_500L),
                            Triple(FocusDirection.Down, 10, 200L),
                            Triple(FocusDirection.Up, 20, 150L),
                        ),
                    ),
                )
            }
            if (index.ofKind(Kind.MOVIE).isNotEmpty()) add(Step("Films", { openSection(Section.MOVIES) }, rows))
            if (index.ofKind(Kind.SERIES).isNotEmpty()) add(Step("Series", { openSection(Section.SERIES) }, rows))
            if (hasLive) {
                add(
                    Step(
                        "TV guide",
                        { screen = Screen.GUIDE },
                        listOf(
                            Triple(FocusDirection.Down, 12, 220L),
                            Triple(FocusDirection.Right, 8, 260L),
                            Triple(FocusDirection.Left, 8, 200L),
                            Triple(FocusDirection.Up, 12, 180L),
                        ),
                    ),
                )
            }
            add(
                Step(
                    "Settings",
                    { screen = Screen.SETTINGS },
                    listOf(Triple(FocusDirection.Down, 9, 300L), Triple(FocusDirection.Up, 9, 220L)),
                ),
            )
        }
    }

    fun start(activity: ComponentActivity, vm: LibraryViewModel, appLook: String) {
        if (running || vm.playlist == null) return
        @Suppress("DEPRECATION")
        val hz = runCatching { activity.windowManager.defaultDisplay.refreshRate }.getOrDefault(60f).takeIf { it in 20f..240f } ?: 60f
        val plan = steps(vm)
        // The gaps between screen frames while a step runs (the main thread only: no locks needed).
        var bucket: MutableList<Float>? = null
        var last = 0L
        val choreographer = Choreographer.getInstance()
        val tick = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val b = bucket ?: return
                if (last != 0L) b += (frameTimeNanos - last) / 1_000_000f
                last = frameTimeNanos
                choreographer.postFrameCallback(this)
            }
        }
        fun collect(into: MutableList<Float>) {
            val was = bucket
            bucket = into
            last = 0L
            if (was == null) choreographer.postFrameCallback(tick)
        }
        running = true
        result = null
        stepCount = plan.size
        val sampler = Sampler().also { it.start() }
        job = activity.lifecycleScope.launch {
            val pages = mutableListOf<SmoothScore.Page>()
            val extra = mutableListOf<String>()
            try {
                cinemaSearchOpen = false
                vm.query = ""
                for ((i, step) in plan.withIndex()) {
                    stepAt = i + 1
                    stepName = step.name
                    val opening = mutableListOf<Float>()
                    collect(opening)
                    step.open(vm)
                    delay(2_800)
                    val moving = mutableListOf<Float>()
                    collect(moving)
                    for ((direction, times, gap) in step.moves) {
                        repeat(times) {
                            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                throw kotlinx.coroutines.CancellationException("left the app")
                            }
                            runCatching { focus?.moveFocus(direction) }
                            delay(gap)
                        }
                    }
                    delay(700)
                    pages += SmoothScore.page(step.name, moving.toList(), opening.toList(), hz)
                    // Where the time went on this page, and how full the memory was after it.
                    extra += "${step.name}: ${app.falak.player.data.MemoryNote.heap()}, ${lateness(moving, hz)}"
                    extra += sampler.take()
                }
                bucket = null
                extra.add(0, "Version " + app.falak.player.BuildConfig.VERSION_NAME)
                extra.add(1, compiled(activity))
                extra.add(2, accessibility(activity))
                val look = AuraTabs.lookOf(appLook)
                val report = SmoothScore.report(pages, hz, look, vm.index.all.size, extra)
                if (BuildConfig.BUILD_TYPE == "bench") report.lineSequence().forEach { android.util.Log.i("FalakSmooth", it) }
                vm.openSection(Section.HOME)
                result = Result(pages, report)
            } finally {
                sampler.active = false
                bucket = null
                choreographer.removeFrameCallback(tick)
                running = false
                stepName = ""
            }
        }
    }
}

/** While it runs: a small note at the top (no buttons; it doesn't take the remote). */
@Composable
fun SmoothCheckNote() {
    // (8.87) Kept only while this screen is up: a closed screen's focus manager held its whole page in memory.
    val fm = LocalFocusManager.current
    androidx.compose.runtime.DisposableEffect(fm) {
        SmoothCheck.focus = fm
        onDispose { if (SmoothCheck.focus === fm) SmoothCheck.focus = null }
    }
    if (!SmoothCheck.running) return
    Box(Modifier.fillMaxSize().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            "Checking smoothness · ${SmoothCheck.stepName} (${SmoothCheck.stepAt} of ${SmoothCheck.stepCount}) · Back stops it",
            fontFamily = Sans,
            fontSize = 14.sp,
            color = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

/** The answer: one word for the whole app, a line per page, and the numbers can go to the developer. */
@Composable
fun SmoothCheckResult(vm: LibraryViewModel) {
    val r = SmoothCheck.result ?: return
    var sent by remember(r) { mutableStateOf<Boolean?>(null) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { SmoothCheck.result = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .width(600.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Ink2)
                .border(1.dp, Hairline, RoundedCornerShape(18.dp))
                .padding(22.dp),
        ) {
            Text("Smoothness check", fontFamily = Sans, fontSize = 14.sp, color = Muted)
            Text(r.verdict.words, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = verdictColor(r.verdict))
            Spacer(Modifier.height(4.dp))
            Text(
                "Slow frames are ones the screen showed twice (a small stutter); a jump is one over a quarter of a second.",
                fontFamily = Sans, fontSize = 13.sp, color = Muted,
            )
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                r.pages.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, modifier = Modifier.width(96.dp))
                        Text(p.verdict.words, fontFamily = Sans, fontSize = 15.sp, color = verdictColor(p.verdict), modifier = Modifier.width(140.dp))
                        Text(
                            if (p.frames == 0) "" else "${(p.slowShare * 100).toInt()}% slow · worst ${p.worstMs} ms" + (if (p.stalls > 0) " · ${p.stalls} jumps" else ""),
                            fontFamily = Sans, fontSize = 13.sp, color = Muted,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SmoothButton(
                    when (sent) {
                        true -> "Sent"
                        false -> "Try again"
                        null -> "Send to the developer"
                    },
                    solid = true,
                    modifier = Modifier.focusRequester(focus),
                ) { if (sent != true) sent = vm.sendSmoothReport(r.report) }
                SmoothButton("Close") { SmoothCheck.result = null }
            }
            if (sent == false) {
                Spacer(Modifier.height(6.dp))
                Text("An earlier report was waiting and went first. Press again in a moment.", fontFamily = Sans, fontSize = 13.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun verdictColor(v: SmoothScore.Verdict): Color = when (v) {
    SmoothScore.Verdict.SMOOTH -> Color(0xFF4CC38A)
    SmoothScore.Verdict.UNEVEN -> Color(0xFFE8B04A)
    SmoothScore.Verdict.ROUGH -> Color(0xFFE5534B)
    SmoothScore.Verdict.NONE -> Muted
}

@Composable
private fun SmoothButton(text: String, solid: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(42.dp)
            .focusRing(shape)
            .clip(shape)
            .background(if (solid) Paper else Paper.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (solid) Ink else Paper)
    }
}
