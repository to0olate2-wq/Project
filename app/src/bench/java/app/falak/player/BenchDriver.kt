package app.falak.player

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.Window
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import app.falak.player.data.Kind
import app.falak.player.data.Tidy
import app.falak.player.data.mine
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MainActivity
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The device check's build only (perf.sh): what a person does with a remote or a finger, done by the app to itself at
 * the pace of a held key, with each step measured the same way every time. For each step, as FalakPerf lines:
 *  - the screen thread's own processor time (per key or per swipe): the app's share, whatever draws the pictures;
 *  - every frame's work on the screen thread (input, animation = Compose, layout, recording), not the drawing itself,
 *    which an emulator does with the processor;
 *  - how long a page took from the press to its last heavy frame.
 */
object BenchDriver : Application.ActivityLifecycleCallbacks {
    private const val TAG = "FalakPerf"
    @Volatile private var shown: Activity? = null
    private val metrics by lazy { HandlerThread("bench-frames").apply { start() }.let { Handler(it.looper) } }
    private val instr = Instrumentation()

    private class Frame(val at: Long, val ui: Long, val total: Long)

    private val frames = ArrayList<Frame>()

    private val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
        val ui = m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + m.getMetric(FrameMetrics.ANIMATION_DURATION) +
            m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) + m.getMetric(FrameMetrics.DRAW_DURATION)
        val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
        synchronized(frames) { frames += Frame(SystemClock.uptimeMillis(), ui, total) }
    }

    override fun onActivityCreated(a: Activity, s: Bundle?) {
        runCatching { a.window.addOnFrameMetricsAvailableListener(listener, metrics) }
    }
    override fun onActivityResumed(a: Activity) { shown = a }
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityPaused(a: Activity) = Unit
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
    override fun onActivityDestroyed(a: Activity) = Unit

    private fun log(s: String) { Log.i(TAG, s) }

    private val mainTid by lazy {
        var tid = 0
        onMain { tid = android.os.Process.myTid() }
        tid
    }

    /** Processor time the screen thread has used, in ns. */
    private fun mainCpu(): Long = runCatching {
        File("/proc/self/task/$mainTid/schedstat").readText().trim().substringBefore(' ').toLong()
    }.getOrDefault(0L)

    private fun onMain(block: () -> Unit) {
        val done = CountDownLatch(1)
        Handler(android.os.Looper.getMainLooper()).post { try { block() } finally { done.countDown() } }
        done.await(30, TimeUnit.SECONDS)
    }

    private fun pct(sorted: List<Long>, p: Int) = if (sorted.isEmpty()) 0L else sorted[(sorted.size - 1) * p / 100]

    private var t0 = 0L
    private var cpu0 = 0L

    private fun begin() {
        settle()
        synchronized(frames) { frames.clear() }
        BenchHot.dump("(between)")
        cpu0 = mainCpu()
        t0 = SystemClock.uptimeMillis()
    }

    /** Waits until no frame came for 400 ms (8 s at most: a playing picture keeps drawing). */
    private fun settle(limit: Long = 8_000) {
        val until = SystemClock.uptimeMillis() + limit
        while (SystemClock.uptimeMillis() < until) {
            onMain { }
            val last = synchronized(frames) { frames.lastOrNull()?.at ?: 0L }
            if (SystemClock.uptimeMillis() - last > 400) return
            SystemClock.sleep(50)
        }
    }

    /** [steps]: keys or swipes done; [took]: how long they took, ms ([ideal] when nothing waits). */
    private fun end(label: String, steps: Int, took: Long, ideal: Long, handled: List<Long> = emptyList(), hot: Boolean = true) {
        SystemClock.sleep(300)
        val cpu = (mainCpu() - cpu0) / 1_000_000.0
        val f = synchronized(frames) { frames.toList() }
        val ui = f.map { it.ui / 10_000 }.sorted() // 0.01 ms
        val late = f.count { it.ui > 16_700_000 }
        val very = f.count { it.ui > 50_000_000 }
        val h = handled.sorted()
        log(
            "STEP $label | n=$steps took=${took}ms ideal=${ideal}ms cpuMain=${"%.0f".format(cpu)}ms perStep=${"%.1f".format(cpu / steps.coerceAtLeast(1))}ms" +
                " | frames=${f.size} ui50=${pct(ui, 50) / 100.0} ui90=${pct(ui, 90) / 100.0} ui99=${pct(ui, 99) / 100.0} max=${(ui.lastOrNull() ?: 0) / 100.0}" +
                " late=$late very=$very" + (if (h.isEmpty()) "" else " | key50=${pct(h, 50)} key90=${pct(h, 90)} keyMax=${h.last()}"),
        )
        if (hot) BenchHot.dump(label)
    }

    /** A key held on the remote: [n] presses, one each [every] ms (Android repeats a held key every 50 ms). */
    private fun hold(label: String, key: Int, n: Int, every: Long = 60) {
        begin()
        val handled = ArrayList<Long>(n)
        val start = SystemClock.uptimeMillis()
        for (i in 0 until n) {
            val at = SystemClock.uptimeMillis()
            press(key)
            val took = SystemClock.uptimeMillis() - at
            handled += took
            if (took < every) SystemClock.sleep(every - took)
        }
        end(label, n, SystemClock.uptimeMillis() - start, n * every, handled)
    }

    private fun press(key: Int) {
        runCatching {
            val t = SystemClock.uptimeMillis()
            instr.sendKeySync(KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0, 0, -1, 0, 0, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD))
            instr.sendKeySync(KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0, 0, -1, 0, 0, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD))
        }.onFailure { log("!! key not sent: $it") }
    }

    private fun keys(key: Int, n: Int, gap: Long = 250) = repeat(n) { press(key); SystemClock.sleep(gap) }

    /** Fast flicks up the page, a finger's way. */
    private fun fling(label: String, n: Int, up: Boolean = true) {
        begin()
        val v = shown?.window?.decorView ?: return
        val x = v.width * 0.5f
        val (from, to) = if (up) v.height * 0.75f to v.height * 0.25f else v.height * 0.25f to v.height * 0.75f
        val start = SystemClock.uptimeMillis()
        repeat(n) {
            val down = SystemClock.uptimeMillis()
            fun send(a: Int, y: Float) = runCatching {
                val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), a, x, y, 0)
                e.source = InputDevice.SOURCE_TOUCHSCREEN
                instr.sendPointerSync(e)
            }
            send(MotionEvent.ACTION_DOWN, from)
            for (i in 1..8) { SystemClock.sleep(12); send(MotionEvent.ACTION_MOVE, from + (to - from) * i / 8) }
            send(MotionEvent.ACTION_UP, to)
            SystemClock.sleep(450)
        }
        end(label, n, SystemClock.uptimeMillis() - start, n * 550L)
    }

    /** A page opened: from the press to its first frame, and to the last heavy one (over 8 ms of work). */
    private fun page(label: String, wait: Long = 2_500, open: () -> Unit) {
        begin()
        val at = SystemClock.uptimeMillis()
        onMain(open)
        SystemClock.sleep(wait)
        val f = synchronized(frames) { frames.toList() }
        val first = f.firstOrNull()?.let { it.at - at } ?: -1
        val heavy = f.lastOrNull { it.ui > 8_000_000 }?.let { it.at - at } ?: first
        log("PAGE $label | first=${first}ms ready=${heavy}ms")
        end("open-$label", 1, heavy, 0)
    }

    private fun shot(name: String) {
        val a = shown ?: return
        if (Build.VERSION.SDK_INT < 26) return
        val v = a.window.decorView
        if (v.width == 0) return
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val done = CountDownLatch(1)
        runCatching { PixelCopy.request(a.window, b, { done.countDown() }, metrics) }.onFailure { done.countDown() }
        done.await(5, TimeUnit.SECONDS)
        val dir = File(a.getExternalFilesDir(null), "perf").apply { mkdirs() }
        runCatching { File(dir, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 70, it) } }
        b.recycle()
    }

    private fun mem(label: String) {
        val r = Runtime.getRuntime()
        log("MEM $label | java=${(r.totalMemory() - r.freeMemory()) shr 20}MB of ${r.maxMemory() shr 20}MB, native=${android.os.Debug.getNativeHeapAllocatedSize() shr 20}MB")
    }

    /** How quick this device is: names cleaned the way the app does (the Formuler Z11: about 0.33-0.44 ms each). */
    private fun calibrate() {
        val names = List(4_000) { "UK | Sky Sports Main Event ${it} FHD ᴴᴰ (Backup)" }
        repeat(2) { names.forEach { Tidy.cleanName(it) } }
        val t = System.nanoTime()
        names.forEach { Tidy.cleanName(it) }
        log("CALIBRATE one core: ${"%.3f".format((System.nanoTime() - t) / 1e6 / names.size)} ms a name; cores ${Runtime.getRuntime().availableProcessors()}")
    }

    private fun library(tv: Boolean, look: String) {
        // (The app came back to the channel that was playing when it was stopped.)
        (shown as? PlayerActivity)?.let { p -> onMain { p.finish() }; for (i in 1..40) { if (shown is MainActivity) break; SystemClock.sleep(500) }; SystemClock.sleep(3_000) }
        val a = shown as? MainActivity ?: return log("!! the lists aren't on screen: ${shown?.javaClass?.simpleName}")
        lateinit var vm: LibraryViewModel
        onMain { vm = ViewModelProvider(a)[LibraryViewModel::class.java] }
        val down = KeyEvent.KEYCODE_DPAD_DOWN
        val up = KeyEvent.KEYCODE_DPAD_UP
        val right = KeyEvent.KEYCODE_DPAD_RIGHT
        val grid = look == "grid"
        fun scroll(label: String, n: Int) = if (tv) hold("$label-hold-down", down, n) else fling("$label-fling", 6)

        // 150 favourite channels, as people with big lists have.
        val picked = vm.index.live.filter { !it.name.startsWith("#") }.drop(100).take(150)
        val favs = vm.state.value.let { s -> s.favorites[s.mine(vm.playlist?.id.orEmpty())].orEmpty().size }
        if (favs < 100) {
            picked.forEach { ch -> onMain { vm.toggleFavorite(ch) } }
            SystemClock.sleep(4_000)
        }
        mem("start")
        if (!grid) {
            page("home") { vm.openFromMenu(Screen.LIBRARY); vm.section = Section.HOME }
            if (tv) { keys(down, 2); hold("home-hold-right", right, 20); hold("home-hold-down", down, 12) } else fling("home-fling", 5)
            shot("home")
        }
        // Section to section, twice: the second time is what it costs once everything has been seen.
        for (round in 1..2) for (s in listOf(Section.LIVE, Section.MOVIES, Section.SERIES)) {
            page("${s.name.lowercase()}-$round") { vm.openSection(s) }
            if (round == 1) shot("section-${s.name.lowercase()}")
        }
        page("live-3") { vm.openSection(Section.LIVE) }
        if (tv) { keys(down, 1); hold("groups-hold-down", down, 40) } else fling("groups-fling", 6)
        shot("groups")
        page("all-channels") { vm.openGroup(Section.LIVE, ALL_FILTER) }
        if (tv) keys(down, 2)
        scroll("channels", 60)
        shot("channels")
        // One group after another.
        val groups = vm.index.groupsOf(Kind.LIVE).keys.filter { !it.startsWith("#") }.take(12)
        begin()
        val g0 = SystemClock.uptimeMillis()
        val each = groups.map { g -> val t = SystemClock.uptimeMillis(); onMain { vm.openGroup(Section.LIVE, g) }; SystemClock.sleep(350); onMain { }; SystemClock.uptimeMillis() - t - 350 }
        end("group-to-group", groups.size, SystemClock.uptimeMillis() - g0, groups.size * 350L, each)
        page("all-films") { vm.openGroup(Section.MOVIES, ALL_FILTER) }
        if (tv) keys(down, 2)
        scroll("films", 40)
        shot("films")
        page("films-front") { vm.openGroup(Section.MOVIES, null) }
        if (tv && !grid) { keys(down, 2); hold("films-row-hold-right", right, 30); hold("films-front-hold-down", down, 15) } else if (!tv) fling("films-front-fling", 6)
        shot("films-front")
        page("film-page") { vm.index.movies.getOrNull(7)?.let { vm.openDetails(it) } }
        page("film-back") { vm.back() }
        // The guide.
        page("guide", 4_000) { vm.screen = Screen.GUIDE }
        if (tv) { keys(down, 2); hold("guide-hold-down", down, 40); hold("guide-hold-right", right, 20) } else fling("guide-fling", 6)
        shot("guide")
        page("guide-back") { vm.back() }
        page("settings") { vm.screen = Screen.SETTINGS }
        page("settings-back") { vm.back() }
        // Search, a letter at a time.
        page("search-open") { vm.openSearch() }
        for (word in listOf("sport", "الجزيرة", "matrix")) {
            begin()
            val t = SystemClock.uptimeMillis()
            for (i in 1..word.length) { onMain { vm.query = word.take(i) }; SystemClock.sleep(250) }
            SystemClock.sleep(1_500)
            end("search-${if (word[0] > '\u0600') "arabic" else word}", word.length, SystemClock.uptimeMillis() - t, word.length * 250L + 1_500)
            shot("search-${word.length}")
            onMain { vm.query = "" }
            SystemClock.sleep(500)
        }
        onMain { vm.openSection(Section.LIVE) }
        mem("end")
    }

    /** In the player: channel after channel, from the key to the first picture. */
    private fun zap(n: Int) {
        if (shown !is PlayerActivity) {
            val from = shown as? MainActivity ?: return log("!! no page on screen: ${shown?.javaClass?.simpleName}")
            onMain {
                val vm = ViewModelProvider(from)[LibraryViewModel::class.java]
                val list = vm.index.live.filter { !it.name.startsWith("#") }.drop(300).take(60)
                vm.prepareQueue(list, list.first())
                from.startActivity(Intent(from, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, 0))
            }
            for (i in 1..60) { if (shown is PlayerActivity) break; SystemClock.sleep(500) }
            SystemClock.sleep(8_000)
        }
        val a = shown as? PlayerActivity ?: return log("!! the player isn't on screen: ${shown?.javaClass?.simpleName}")
        val firsts = ArrayList<Long>()
        val opened = ArrayList<Long>()
        repeat(n) { i ->
            val pressed = SystemClock.uptimeMillis()
            var first = 0L
            var watched: androidx.media3.exoplayer.ExoPlayer? = null
            val l = object : androidx.media3.common.Player.Listener {
                override fun onRenderedFirstFrame() { if (first == 0L) first = SystemClock.uptimeMillis() }
            }
            press(KeyEvent.KEYCODE_CHANNEL_UP)
            opened += SystemClock.uptimeMillis() - pressed
            val until = pressed + 12_000
            while (first == 0L && SystemClock.uptimeMillis() < until) {
                onMain { a.exo?.let { e -> if (e !== watched) { watched?.removeListener(l); e.addListener(l); watched = e } } }
                SystemClock.sleep(20)
            }
            onMain { watched?.removeListener(l) }
            firsts += if (first == 0L) 99_999 else first - pressed
            log("ZAP $i | key handled ${opened.last()} ms, first picture ${firsts.last()} ms")
            SystemClock.sleep(1_500)
        }
        val s = firsts.sorted()
        log("STEP zap | n=$n first50=${pct(s, 50)} first90=${pct(s, 90)} firstMax=${s.last()} | key50=${pct(opened.sorted(), 50)} keyMax=${opened.max()}")
        // Keys pressed quickly one after another: how many channels are really opened.
        begin()
        val t = SystemClock.uptimeMillis()
        val h = ArrayList<Long>()
        repeat(12) { val k = SystemClock.uptimeMillis(); press(KeyEvent.KEYCODE_CHANNEL_UP); h += SystemClock.uptimeMillis() - k; SystemClock.sleep(200) }
        end("zap-quick", 12, SystemClock.uptimeMillis() - t, 12 * 200L, h)
        SystemClock.sleep(3_000)
        shot("player")
        // The channel list over the picture.
        press(KeyEvent.KEYCODE_DPAD_CENTER); SystemClock.sleep(1_500)
        hold("player-list-hold-down", KeyEvent.KEYCODE_DPAD_DOWN, 40)
        shot("player-list")
        mem("player")
        onMain { a.finish() }
        SystemClock.sleep(4_000)
    }

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(this)
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val what = i.getStringExtra("do").orEmpty()
                val tv = i.getBooleanExtra("tv", true)
                val look = i.getStringExtra("look").orEmpty()
                thread(name = "bench-driver") {
                    runCatching {
                        when (what) {
                            "calibrate" -> calibrate()
                            "library" -> library(tv, look)
                            "zap" -> zap(i.getIntExtra("n", 8))
                        }
                    }.onFailure { log("!! $what stopped: $it at ${it.stackTrace.firstOrNull { s -> s.className.startsWith("app.falak") }}") }
                    log("DONE $what")
                }
            }
        }
        ContextCompat.registerReceiver(app, r, IntentFilter("app.falak.player.BENCH_RUN"), ContextCompat.RECEIVER_EXPORTED)
    }
}

/** Starts [BenchDriver] with the app (the bench build has no other way in). */
class BenchStart : ContentProvider() {
    override fun onCreate(): Boolean {
        (context?.applicationContext as? Application)?.let { BenchDriver.install(it) }
        return true
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?): Int = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = 0
}
