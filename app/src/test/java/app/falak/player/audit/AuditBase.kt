package app.falak.player.audit

import android.graphics.Bitmap
import android.graphics.Rect as ARect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnitType
import app.falak.player.ProgramAlerts
import app.falak.player.data.Channel
import app.falak.player.data.mine
import app.falak.player.data.Kind
import app.falak.player.data.Season
import app.falak.player.data.SeriesInfo
import app.falak.player.data.progressKey
import app.falak.player.screens.ScreenshotBase
import app.falak.player.screens.morePlaylists
import app.falak.player.ui.ALL_FILTER
import app.falak.player.ui.GridPanel
import app.falak.player.ui.LibraryViewModel
import app.falak.player.ui.MiniPlayerState
import app.falak.player.ui.PlayerActivity
import app.falak.player.ui.Sans
import app.falak.player.ui.Screen
import app.falak.player.ui.ScreenReader
import app.falak.player.ui.Section
import app.falak.player.ui.SettingsPage
import app.falak.player.ui.classicFocusedForTest
import app.falak.player.ui.gridPanelForTest
import app.falak.player.ui.groupFinderOpen
import app.falak.player.ui.peekFocusedForTest
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * The audit of what is on every page: with names as providers send them (long, tagged, Arabic, mixed), each page is
 * drawn and every piece of text on it written down beside the picture: where it is, its size, whether it was cut.
 * tools/audit.py reads the lists: text over text, text cut off, too little contrast, buttons too small or on each other.
 */
abstract class AuditBase : ScreenshotBase() {
    override val liveGroups: Map<String, List<String>> get() = linkedMapOf(
        "UK | SPORTS PREMIUM 4K ᵁᴴᴰ (MULTI-AUDIO)" to listOf(
            "Pulse Sports 1", "UK: Pulse Sports Main Event FHD ᴴᴰ 3840P (Backup 2)", "Arena Live", "UK: Racing Line Extra International UHD HEVC",
        ),
        "News" to listOf("Atlas News", "UK: Northwind World Service 24 Hours FHD", "Harbor News"),
        "قنوات عربية | أخبار ورياضة ووثائقيات" to listOf(
            "القناة الوثائقية الجديدة HD", "AR | ARENA SPORTS 1 الإنجليزية 4K HDR", "ساحل الأخبار مباشر", "مرايا مصر",
        ),
        "AR: KIDS" to listOf("Little Comet", "نجوم الأطفال"),
        "Music" to listOf("Echo Hits", "Velvet Lounge"),
    )
    override val filmNames: List<String> get() = listOf(
        "EN - The Long Harbour: The Return of the Lighthouse Keeper (2023) EXTENDED 4K HDR DV", "الفيل والبحر الجزء الثاني: عودة الروح (2019)",
        "Up", "Glass Orchard (MULTI-SUB)", "AR - ليلة في القاهرة Midnight in Cairo 1080p", "Copper Valley", "Salt Road", "The Quiet Year",
    )
    override val seriesTitles: List<String> get() = listOf("Harbour Lights: The Complete Collection (2021-2024) MULTI", "حارة القمر: الموسم الأول", "Signal Point", "Winter Court")
    override val showNames: List<String> get() = listOf(
        "Morning Edition with the Weather and the Papers", "النشرة الجوية وأخبار المساء من القاهرة", "The Big Match: Harbour United v Northside Rovers, Second Leg",
        "Highlights", "مباراة القمة: الأهلي والزمالك", "Ocean Life", "Studio Session", "Evening Report", "Cartoon Club",
    )

    /** What is drawn on the page, in pixels of the picture. */
    override fun drawn(root: View, dialog: View?, dx: Float, dy: Float, bmp: Bitmap, out: File) {
        val lines = ArrayList<String>()
        fun walk(top: View, ox: Float, oy: Float, win: Int) {
            val at = IntArray(2)
            val base = IntArray(2)
            top.getLocationInWindow(base)
            fun view(v: View) {
                if (v.visibility != View.VISIBLE || v.alpha < 0.05f) return
                if (v is ViewRootForTest) {
                    v.getLocationInWindow(at)
                    compose(v, at[0] - base[0] + ox, at[1] - base[1] + oy, win, lines)
                }
                if (v is TextView && v.text.isNotBlank() && v.width > 0) {
                    v.getLocationInWindow(at)
                    val l = v.layout
                    val x = at[0] - base[0] + ox
                    val y = at[1] - base[1] + oy
                    val seen = ARect()
                    v.getGlobalVisibleRect(seen)
                    if (l != null) {
                        var left = Float.MAX_VALUE; var right = 0f
                        for (i in 0 until l.lineCount) { left = minOf(left, l.getLineLeft(i)); right = maxOf(right, l.getLineRight(i)) }
                        val tx = x + v.totalPaddingLeft - v.scrollX
                        val ty = y + v.totalPaddingTop - v.scrollY
                        val ell = (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }
                        val over = l.height > v.height - v.totalPaddingTop - v.totalPaddingBottom + 2 || right - left > v.width - v.totalPaddingLeft - v.totalPaddingRight + 2
                        lines += text(win, v.text.toString(), tx + left, ty + l.getLineBaseline(0) - v.textSize * 0.74f, tx + right, ty + l.getLineBaseline(l.lineCount - 1) + v.textSize * 0.2f,
                            Rect(seen.left + ox, seen.top + oy, seen.right + ox, seen.bottom + oy), v.textSize / v.resources.displayMetrics.scaledDensity, l.lineCount, ell, over, "view", v.typeface?.weightOrZero() ?: 0)
                    }
                }
                if (v.isClickable && v !is ViewRootForTest && v.width > 0) {
                    v.getLocationInWindow(at)
                    lines += """{"k":"b","w":$win,"t":${js(v.contentDescription?.toString() ?: (v as? TextView)?.text?.toString() ?: v.javaClass.simpleName)},"x":${at[0] - base[0] + ox},"y":${at[1] - base[1] + oy},"r":${at[0] - base[0] + ox + v.width},"b":${at[1] - base[1] + oy + v.height}}"""
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) view(v.getChildAt(i))
            }
            view(top)
        }
        walk(root, 0f, 0f, 0)
        if (dialog != null) walk(dialog, dx, dy, 1)
        val m = root.resources
        out.writeText("""{"width":${bmp.width},"height":${bmp.height},"density":${m.displayMetrics.density},"font":${m.configuration.fontScale},"items":[""" + "\n" + lines.joinToString(",\n") + "\n]}")
    }

    private fun android.graphics.Typeface.weightOrZero() = if (android.os.Build.VERSION.SDK_INT >= 28) weight else 0

    private fun compose(v: ViewRootForTest, ox: Float, oy: Float, win: Int, lines: ArrayList<String>) {
        val nodes = runCatching { (v as RootForTest).semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }.getOrDefault(emptyList())
        val density = v.density
        for (n in nodes) {
            val seen = n.boundsInRoot
            if (seen.width <= 0f || seen.height <= 0f) continue
            val get = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            if (get != null) {
                val res = ArrayList<TextLayoutResult>()
                get.action?.invoke(res)
                val l = res.firstOrNull()
                val s = l?.layoutInput?.text?.text.orEmpty()
                if (l != null && s.isNotBlank()) {
                    val p = n.positionInRoot
                    val size = l.layoutInput.style.fontSize.let { if (it.type == TextUnitType.Sp) it.value else 0f }
                    val px = with(density) { l.layoutInput.style.fontSize.toPx() }
                    var left = Float.MAX_VALUE; var right = 0f
                    for (i in 0 until l.lineCount) { left = minOf(left, l.getLineLeft(i)); right = maxOf(right, l.getLineRight(i)) }
                    val ell = (0 until l.lineCount).any { l.isLineEllipsized(it) }
                    lines += text(win, s, p.x + left + ox, p.y + l.firstBaseline - px * 0.74f + oy, p.x + right + ox, p.y + l.lastBaseline + px * 0.2f + oy,
                        Rect(seen.left + ox, seen.top + oy, seen.right + ox, seen.bottom + oy), size, l.lineCount, ell, l.hasVisualOverflow, face(l), l.layoutInput.style.fontWeight?.weight ?: 400)
                }
            }
            if (n.config.getOrNull(SemanticsActions.OnClick) != null) {
                lines += """{"k":"b","w":$win,"t":${js(name(n))},"x":${seen.left + ox},"y":${seen.top + oy},"r":${seen.right + ox},"b":${seen.bottom + oy}}"""
            }
        }
    }

    private fun face(l: TextLayoutResult): String {
        val f = l.layoutInput.style.fontFamily
        return if (f == null) "default" else if (f === Sans) "Inter" else "other"
    }

    private fun name(n: SemanticsNode): String {
        n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull()?.let { return it }
        n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.let { return it.text }
        for (c in n.children) name(c).takeIf { it.isNotBlank() }?.let { return it }
        return ""
    }

    private fun text(win: Int, s: String, x: Float, y: Float, r: Float, b: Float, seen: Rect, sp: Float, lines: Int, ell: Boolean, over: Boolean, face: String, weight: Int) =
        """{"k":"t","w":$win,"t":${js(s)},"x":$x,"y":$y,"r":$r,"b":$b,"sx":${seen.left},"sy":${seen.top},"sr":${seen.right},"sb":${seen.bottom},"sp":$sp,"lines":$lines,"ell":$ell,"over":$over,"face":"$face","weight":$weight}"""

    private fun js(s: String) = org.json.JSONObject.quote(s)

    /** Every part of a card is read, as for a screen reader (cards are one element otherwise). */
    private fun readAll() {
        @Suppress("UNCHECKED_CAST")
        (ScreenReader::class.java.getDeclaredField("on\$delegate").apply { isAccessible = true }.get(null) as MutableState<Boolean>).value = true
    }

    private fun openSeries(vm: LibraryViewModel) {
        val show = vm.index.series.first()
        fun episodes(season: Int) = (1..5).map { n ->
            Channel(
                id = "e$season$n", name = if (n == 2) "الحلقة الثانية: البحر والمدينة" else "Episode $n: The Tide Comes In and Everyone Leaves the Harbour", group = "Season $season",
                url = "http://example.invalid/series/u/p/$season$n.mp4", kind = Kind.SERIES, info = "S$season · E$n · 45 min",
            )
        }
        val first = episodes(1)
        app.repo.saveProgress(progressKey(app.repo.state.value.mine(vm.playlist!!.id), first[1].id), 20 * 60_000L, 45 * 60_000L, first[1])
        vm.showSeriesForTest(
            show,
            SeriesInfo(
                plot = "A harbour town and the families who keep its lights burning, through one long winter of storms, debts and a ship that should not have come back.",
                cover = show.logo, seasons = listOf(Season(1, first), Season(2, episodes(2)), Season(3, episodes(3))), genre = "Drama, Mystery, Thriller", cast = "Mara Lindqvist, Tom Adeyemi, عمرو عبد الجليل", year = "2023", rating = "8.1",
            ),
        )
    }

    /** The lists: every section, group list, film, series, guide, search and the windows over them. */
    protected fun lists(prefix: String, tv: Boolean, look: String, theme: String = "dark", font: Float = 1f) {
        RuntimeEnvironment.setFontScale(font)
        mainScreens(if (tv) "tv" else "phone", theme = theme, watching = true, habits = true) { vm, take ->
            try {
                readAll()
                val shoot: (String) -> Unit = { n -> take("$prefix-$n") }
                // (A picture asked for the first time isn't in the first frame drawn.)
                val twice: (String) -> Unit = { n -> settle(); take("$prefix-$n"); take("$prefix-$n") }
                app.repo.setLastLive(vm.playlist!!.id, vm.index.live.first().id)
                vm.updateSettings { it.copy(appLook = look) }
                morePlaylists(vm)
                if (look != "grid" || !tv) { vm.section = Section.HOME; twice("01-home") }
                vm.section = Section.LIVE
                twice("02-live")
                if (tv) classicFocusedForTest = vm.index.live.getOrNull(1)?.id
                vm.group = ALL_FILTER
                twice("03-live-all")
                if (tv && look == "cinema") { peekFocusedForTest = vm.index.live[1].id; twice("03b-live-peek"); peekFocusedForTest = null }
                vm.group = vm.index.groupsOf(Kind.LIVE).keys.last { it.contains("عربية") }
                twice("04-live-arabic")
                groupFinderOpen = true
                shoot("05-group-finder")
                groupFinderOpen = false
                if (tv && look == "grid") {
                    gridPanelForTest = GridPanel.GROUPS; shoot("06-grid-groups")
                    gridPanelForTest = GridPanel.MENU; shoot("07-grid-menu")
                    gridPanelForTest = GridPanel.NONE
                }
                vm.section = Section.MOVIES
                vm.group = null
                twice("08-films")
                vm.group = ALL_FILTER
                twice("09-films-all")
                vm.section = Section.SERIES
                vm.group = null
                shoot("10-series")
                vm.section = Section.FAVORITES
                shoot("11-favorites")
                vm.openDetails(vm.index.movies.first())
                twice("12-film-page")
                vm.openDetails(vm.index.movies[1])
                twice("13-film-page-arabic")
                openSeries(vm)
                twice("14-series-page")
                vm.guidePreview = null
                vm.screen = Screen.GUIDE
                twice("15-guide")
                vm.guidePreview = vm.index.live[1]
                shoot("16-guide-preview")
                vm.guidePreview = null
                vm.screen = Screen.LIBRARY
                vm.section = Section.HOME
                vm.query = "harb"
                twice("17-search")
                vm.query = "عودة"
                shoot("18-search-arabic")
                vm.query = ""
                vm.switcherOpen = true
                shoot("19-switcher")
                vm.switcherOpen = false
                vm.section = Section.LIVE
                val live = vm.index.live
                MiniPlayerState.show(live, 1, "", "sample")
                shoot("20-mini-player")
                MiniPlayerState.close()
            } finally {
                classicFocusedForTest = null
                peekFocusedForTest = null
                gridPanelForTest = GridPanel.NONE
                groupFinderOpen = false
                vm.switcherOpen = false
            }
        }
    }

    /** Settings and the other pages. */
    protected fun pages(prefix: String, tv: Boolean, look: String, theme: String = "dark", font: Float = 1f) {
        RuntimeEnvironment.setFontScale(font)
        mainScreens(if (tv) "tv" else "phone", theme = theme, watching = true, reminder = true) { vm, take ->
            readAll()
            val shoot: (String) -> Unit = { n -> take("$prefix-$n") }
            vm.updateSettings { it.copy(appLook = look) }
            morePlaylists(vm)
            ProgramAlerts.dismiss()
            vm.screen = Screen.SETTINGS
            shoot("30-settings")
            SettingsPage.entries.forEachIndexed { i, page ->
                vm.settingsPage = page
                shoot("31${'a' + i}-set-" + page.name.lowercase())
            }
            vm.settingsPage = null
            for (s in listOf(Screen.PLAYLISTS, Screen.GROUPS, Screen.NOTICES, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.PROFILES, Screen.SYNC, Screen.LOCKS, Screen.KIDS, Screen.PRAYER, Screen.REMOTE, Screen.MORE)) {
                if (tv && s == Screen.MORE) continue
                vm.screen = s
                shoot("40-" + s.name.lowercase())
            }
            vm.openArrange(Kind.LIVE, null)
            shoot("41-arrange")
        }
    }

    /** The player: its buttons, banner, channel list, panels and pages. */
    protected fun playing(prefix: String, tv: Boolean, live: Boolean, font: Float = 1f) {
        RuntimeEnvironment.setFontScale(font)
        playerSteps(tv = tv, live = live) { player: PlayerActivity, take ->
            readAll()
            val shoot: (String) -> Unit = { n -> settle(); take("$prefix-$n") }
            shoot("50-controls")
            player.previewHop()
            shoot("51-controls-more")
            player.previewPaused()
            shoot("52-paused")
            for (d in listOf("subs", "audio", "speed", "size", "sleep", "timing")) {
                player.previewDrawer(d)
                shoot("53-$d")
            }
            player.previewDrawer("none")
            if (live) {
                player.previewLiveBar(600_000, 240_000)
                shoot("54-live-bar")
                player.previewBanner()
                shoot("55-banner")
            }
            player.streamInfoForTest()
            shoot("56-stream-info")
        }
    }
}
