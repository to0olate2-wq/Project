package app.falak.player

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MainActivity
import app.falak.player.ui.Screen
import app.falak.player.ui.Section
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * The device check's own hand on the remote (12.0; the owner: "the remote moves oddly in series and films, goes to odd
 * places, stays at the top and doesn't come down"): walks Films, Series, a group, a film's and a series' page with
 * real arrow keys and, after each, asks Compose where the remote is and what else could be reached. It says STUCK (a
 * press did nothing though there is something that way), LOST (the remote is on nothing), MOVED BY ITSELF (it changed
 * place with no key pressed) and SIDE JUMP (Left or Right left the row). Only in the bench build: tools/device/remote.sh.
 */
object BenchRemote : Application.ActivityLifecycleCallbacks {
    private const val TAG = "FalakRemote"
    private val main = Handler(Looper.getMainLooper())
    private val hand = Instrumentation()

    @Volatile
    private var shown: Activity? = null

    @Volatile
    private var lists: MainActivity? = null

    private class Spot(val name: String, val l: Float, val t: Float, val r: Float, val b: Float, /** How far the lists around it are scrolled (rows stop at the same place on the page). */ val scrolled: Float = 0f) {
        fun same(o: Spot?) = o != null && name == o.name && kotlin.math.abs(scrolled - o.scrolled) < 6 && kotlin.math.abs(l - o.l) < 6 && kotlin.math.abs(t - o.t) < 6
        val mid get() = (t + b) / 2
        override fun toString() = "“$name” (${l.toInt()},${t.toInt()} ${(r - l).toInt()}x${(b - t).toInt()})"
    }

    private class Look(val on: Spot?, val all: List<Spot>, /** The lists around it can still move up, down. */ val up: Boolean, val down: Boolean)

    private var news = false

    fun start(app: Application, look: String, news: Boolean) {
        this.news = news
        app.registerActivityLifecycleCallbacks(this)
        Thread({ runCatching { walk(look) }.onFailure { Log.e(TAG, "the walk stopped", it) }; Log.i(TAG, "DONE $look") }, "bench-remote").start()
    }

    private fun <T> onMain(work: () -> T): T {
        val done = CountDownLatch(1)
        var out: Result<T>? = null
        main.post { out = runCatching(work); done.countDown() }
        check(done.await(20, TimeUnit.SECONDS)) { "main thread busy" }
        return out!!.getOrThrow()
    }

    private fun roots(v: View, out: MutableList<RootForTest>) {
        if (v is RootForTest) out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) roots(v.getChildAt(i), out)
    }

    private fun nameOf(n: SemanticsNode): String {
        fun own(m: SemanticsNode): String? =
            m.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotBlank() }
                ?: m.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }
        fun inside(m: SemanticsNode): String? = own(m) ?: m.children.firstNotNullOfOrNull { inside(it) }
        return (inside(n) ?: "?").take(38).replace('\n', ' ')
    }

    private fun look(): Look = onMain {
        val a = shown ?: return@onMain Look(null, emptyList(), false, false)
        val found = mutableListOf<RootForTest>()
        roots(a.window.decorView, found)
        val all = mutableListOf<Spot>()
        var on: Spot? = null
        var up = false
        var down = false
        for (r in found) {
            val view = r as View
            // Where the remote is, as Compose itself says (a card that is one element for screen readers has no "focused").
            val box = android.graphics.Rect(-1, -1, -1, -1)
            view.getFocusedRect(box)
            val here = view.hasFocus() && box.left != -1 && !(box.width() >= view.width && box.height() >= view.height)
            val nodes = r.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true, skipDeactivatedNodes = true)
            var nearest: SemanticsNode? = null
            var best = Float.MAX_VALUE
            for (n in nodes) {
                val at = n.positionInRoot
                val w = n.size.width.toFloat()
                val h = n.size.height.toFloat()
                if (w <= 0 || h <= 0) continue
                val press = n.config.getOrNull(SemanticsActions.OnClick) != null || n.config.getOrNull(SemanticsActions.RequestFocus) != null
                // (Cards: a name and nothing else, see LightSemantics.)
                val card = !press && n.config.getOrNull(SemanticsProperties.ContentDescription) != null && n.children.isEmpty() && w > 150 && h > 60
                if (press || card) all += Spot(nameOf(n), at.x, at.y, at.x + w, at.y + h)
                if (here) {
                    val off = kotlin.math.abs(at.x + w / 2 - box.exactCenterX()) + kotlin.math.abs(at.y + h / 2 - box.exactCenterY()) +
                        kotlin.math.abs(w - box.width()) + kotlin.math.abs(h - box.height())
                    if (off < best && (press || card)) { best = off; nearest = n }
                }
            }
            if (!here) continue
            val name = nearest?.takeIf { best < 260 }?.let { nameOf(it) } ?: "?"
            var scrolled = 0f
            var p = nearest?.parent
            while (p != null) {
                p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let {
                    scrolled += it.value()
                    if (it.value() > 0.5f) up = true
                    if (it.value() < it.maxValue() - 0.5f) down = true
                }
                p = p.parent
            }
            on = Spot(name, box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), scrolled)
        }
        Look(on, all, up, down)
    }

    private val trail = ArrayDeque<String>()
    private var where = ""
    private var faults = 0
    private var shots = 0
    private var keys = 0

    private fun fault(kind: String, words: String) {
        faults++
        Log.w(TAG, "$kind in $where: $words | before: " + trail.toList().takeLast(9).joinToString(" "))
        if (shots < 24) {
            shots++
            Log.i(TAG, "SHOT ${where.replace(Regex("[^A-Za-z]+"), "-")}-$shots-${kind.replace(' ', '-')}")
            Thread.sleep(2_500)
        }
    }

    private fun send(code: Int) {
        keys++
        trail += KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("DPAD_").lowercase()
        if (trail.size > 40) trail.removeFirst()
        hand.sendKeyDownUpSync(code)
    }

    private val height get() = shown?.resources?.displayMetrics?.heightPixels ?: 1080

    /** One press, looked at. */
    private fun press(code: Int, say: Boolean = false): Look {
        val before = look()
        send(code)
        Thread.sleep(520)
        val after = look()
        Thread.sleep(350)
        val later = look()
        if (say) Log.i(TAG, "  ${trail.last()} → ${later.on}")
        val a = after.on
        val z = later.on
        if (z == null) {
            fault("LOST", "after ${trail.last()} from ${before.on}")
            return later
        }
        if (a != null && a.name != z.name) fault("MOVED BY ITSELF", "$a → $z")
        val f = before.on ?: return later
        if (z.same(f)) {
            val more = when (code) {
                KeyEvent.KEYCODE_DPAD_DOWN -> f.takeIf { before.down }?.let { "the list goes on" }
                    ?: before.all.firstOrNull { it.t >= f.b - 12 && it.t < height - 8 }?.let { "$it is below" }
                KeyEvent.KEYCODE_DPAD_UP -> f.takeIf { before.up }?.let { "the list goes on" }
                    ?: before.all.firstOrNull { it.b <= f.t + 12 && it.b > 8 }?.let { "$it is above" }
                else -> null
            }
            // (The last thing in a list, with only its padding under it, is its end.)
            val end = more == "the list goes on" && code == KeyEvent.KEYCODE_DPAD_DOWN && f.b > height * 0.8f
            if (more != null && !end) fault("STUCK", "${trail.last()} on $f does nothing, $more")
        } else if ((code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) && kotlin.math.abs(z.mid - f.mid) > maxOf(z.b - z.t, f.b - f.t) &&
            // (Classic: a title and its own buttons beside the list.)
            z.name !in OWN && f.name !in OWN) {
            fault("SIDE JUMP", "${trail.last()}: $f → $z")
        }
        // On the screen, and near where it was: Up and Down don't send it across the page.
        if (z.t >= height - 8 || z.b <= 8) fault("OFF SCREEN", "${trail.last()}: $f → $z")
        val upOrDown = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
        val between = maxOf(z.l - f.r, f.l - z.r)
        if (upOrDown && between > width * 0.25f && z.b > height * 0.17f && f.b > height * 0.17f) fault("FAR", "${trail.last()}: $f → $z")
        return later
    }

    private val width get() = shown?.resources?.displayMetrics?.widthPixels ?: 1920
    private val OWN = setOf("Play", "Resume", "Episodes", "More info", "My list")
    private const val U = KeyEvent.KEYCODE_DPAD_UP
    private const val D = KeyEvent.KEYCODE_DPAD_DOWN
    private const val L = KeyEvent.KEYCODE_DPAD_LEFT
    private const val R = KeyEvent.KEYCODE_DPAD_RIGHT

    private fun burst(code: Int, times: Int, gap: Long) {
        repeat(times) { send(code); Thread.sleep(gap) }
        Thread.sleep(1_200)
        val l = look()
        Log.i(TAG, "  $times quick ${trail.last()} → ${l.on}")
        if (l.on == null) fault("LOST", "after $times quick presses")
        l.on?.let { if (it.t >= height - 8 || it.b <= 8) fault("OFF SCREEN", "after $times quick ${trail.last()}: $it") }
    }

    /** Down to the end one press at a time, back up, quickly down and up, along the rows, then anywhere. */
    private fun page(name: String, random: Int, seed: Int) {
        where = name
        Log.i(TAG, "== $name")
        var last: Spot? = look().on
        var still = 0
        for (i in 0 until 24) {
            val now = press(D, say = true).on
            if (now != null && now.same(last)) still++ else still = 0
            last = now
            if (still >= 2) break
        }
        still = 0
        for (i in 0 until 26) {
            val now = press(U, say = true).on
            if (now != null && now.same(last)) still++ else still = 0
            last = now
            if (still >= 1 || now != null && now.b < height * 0.17f) break
        }
        repeat(3) { press(D, say = true) }
        burst(D, 9, 60)
        press(D, say = true)
        burst(U, 6, 60)
        press(D, say = true)
        repeat(4) { press(R, say = true) }
        press(D, say = true)
        press(U, say = true)
        repeat(3) { press(R, say = true) }
        press(U, say = true)
        press(U, say = true)
        press(D, say = true)
        burst(R, 8, 60)
        press(D, say = true)
        val dice = Random(seed)
        repeat(random) {
            // (Down and Right a little more often than back; the top of the page is left alone.)
            val high = (look().on?.b ?: 0f) < height * 0.17f
            val code = if (high) D else when (dice.nextInt(10)) { 0, 1, 2, 3 -> D; 4, 5, 6 -> U; 7, 8 -> R; else -> L }
            when (dice.nextInt(5)) {
                0 -> { repeat(dice.nextInt(2, 7)) { send(code); Thread.sleep(dice.nextLong(40, 260)) }; Thread.sleep(500) }
                else -> press(code)
            }
        }
        Log.i(TAG, "  ended on ${look().on}, $faults faults so far, $keys keys")
    }

    private fun vm(): LibraryViewModel = ViewModelProvider(lists!!)[LibraryViewModel::class.java]

    /** Up to the menu and along it to [name], as a person does; resting there opens it. */
    private fun toSection(name: String, s: Section, grid: Boolean): Boolean {
        if (grid) {
            onMain { vm().openSection(s, remote = true) }
            Thread.sleep(3_000)
            return true
        }
        repeat(30) {
            val on = look().on
            if (on == null || on.b >= height * 0.17f) { send(U); Thread.sleep(500) }
        }
        for (dir in listOf(R, L)) repeat(12) {
            if (look().on?.name == name) {
                Thread.sleep(3_000)
                return onMain { vm().section } == s
            }
            send(dir)
            Thread.sleep(400)
        }
        return false
    }

    private fun walk(look: String) {
        val grid = look == "grid"
        val end = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < end && (shown !is MainActivity || onMain { vm().index.all.isEmpty() || vm().index.waiting })) Thread.sleep(1_000)
        Thread.sleep(12_000)
        if (news) {
            // What's new after an update: the remote is on its button, stays there, and is on the page again after it.
            where = "$look what's new"
            val on = look().on
            Log.i(TAG, "== what's new: the remote is on $on")
            if (on?.name != "Next" && on?.name != "Done") fault("NOT ON IT", "the remote is on $on")
            for (i in 0 until 12) {
                val n = look().on?.name
                if (n != "Next" && n != "Done") break
                send(KeyEvent.KEYCODE_DPAD_CENTER)
                Thread.sleep(900)
            }
            Thread.sleep(1_500)
            val after = look().on
            Log.i(TAG, "  closed: the remote is on $after")
            if (after == null) fault("LOST", "after What's new")
        }
        for ((name, s) in listOf("Films" to Section.MOVIES, "Series" to Section.SERIES, "Home" to Section.HOME, "Live TV" to Section.LIVE)) {
            if (grid && s == Section.HOME) continue
            where = "$look $name"
            if (!toSection(name, s, grid)) {
                fault("NOT OPENED", "the menu has no way to $name, the remote is on ${look().on}")
                onMain { vm().openSection(s) }
                Thread.sleep(3_000)
            }
            page("$look $name", if (s.kind == null || s == Section.LIVE) 20 else 45, 7)
            if (s == Section.HOME || s == Section.LIVE) continue
            // A card, its page, and back: the same card.
            repeat(if (grid) 0 else 40) { if ((look().on?.b ?: 0f) >= height * 0.17f) { send(U); Thread.sleep(300) } }
            if (grid) { send(R); Thread.sleep(500) }
            repeat(if (grid) 2 else 5) { press(D) }
            repeat(3) { press(R) }
            repeat(2) { round ->
                where = "$look $name, opening"
                val card = look().on
                send(KeyEvent.KEYCODE_DPAD_CENTER)
                Thread.sleep(4_500)
                for (i in 0 until 4) if (shown !is MainActivity) { send(KeyEvent.KEYCODE_BACK); Thread.sleep(1_500) }
                val screen = onMain { vm().screen }
                Log.i(TAG, "  OK on $card → $screen, on ${look().on}")
                if (screen == Screen.DETAILS || screen == Screen.SERIES) {
                    if (round == 0) page("$look ${if (s == Section.MOVIES) "film" else "series"} page", 14, 3) else repeat(4) { press(D) }
                    // (A page opened from here, an actor or another film: all the way back.)
                    for (i in 0 until 8) {
                        if (onMain { vm().screen } == Screen.LIBRARY) break
                        send(KeyEvent.KEYCODE_BACK)
                        Thread.sleep(if (round == 0) 1_500 else 900)
                    }
                    where = "$look $name, back from the page"
                    val back = look().on
                    if (back == null || card == null || back.name != card.name) fault("NOT THE SAME CARD", "$card → $back") else Log.i(TAG, "  back on $back")
                    // At once on: the page mustn't pull the remote back.
                    burst(D, 2, 250)
                    val one = look().on
                    Thread.sleep(2_500)
                    val two = look().on
                    if (one?.name != two?.name) fault("MOVED BY ITSELF", "$one → $two")
                }
                press(D)
                press(R)
            }
            // One group's list.
            where = "$look $name, a group"
            val group = onMain { vm().index.groupsOf(s.kind!!).keys.elementAt(1) }
            onMain { vm().openGroup(s, group, true) }
            Thread.sleep(3_500)
            page("$look $name, group $group", 25, 11)
            onMain { vm().openGroup(s, null) }
            Thread.sleep(2_000)
        }
        Log.i(TAG, "RESULT $look: $faults faults in $keys keys")
    }

    override fun onActivityResumed(activity: Activity) { shown = activity; if (activity is MainActivity) lists = activity }
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
