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
import app.falak.player.data.Account
import app.falak.player.data.Channel
import app.falak.player.data.mine
import app.falak.player.data.Kind
import app.falak.player.data.Season
import app.falak.player.data.SeriesInfo
import app.falak.player.data.progressKey
import app.falak.player.screens.ScreenshotBase
import app.falak.player.PrayerAlerts
import app.falak.player.data.ProgramAlert
import app.falak.player.ui.arrangeBarForTest
import app.falak.player.ui.arrangeMenuForTest
import app.falak.player.ui.settingsMoreForTest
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
                    // (A text with its button's padding on itself: the words stand in the middle of the element.)
                    val p = n.positionInRoot + androidx.compose.ui.geometry.Offset((n.size.width - l.size.width) / 2f, (n.size.height - l.size.height) / 2f)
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
                if (tv && (look == "grid" || look == "glass")) {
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
                twice("18-search-arabic")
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
        mainScreens(if (tv) "tv" else "phone", theme = theme, watching = true) { vm, take ->
            readAll()
            val shoot: (String) -> Unit = { n -> take("$prefix-$n") }
            vm.updateSettings { it.copy(appLook = look) }
            morePlaylists(vm)
            ProgramAlerts.dismiss()
            settingsMoreForTest = true
            vm.screen = Screen.SETTINGS
            shoot("30-settings")
            SettingsPage.entries.forEachIndexed { i, page ->
                vm.settingsPage = page
                shoot("31${'a' + i}-set-" + page.name.lowercase())
            }
            vm.settingsPage = null
            for (s in listOf(Screen.PLAYLISTS, Screen.GROUPS, Screen.NOTICES, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.PROFILES, Screen.SYNC, Screen.LOCKS, Screen.KIDS, Screen.PRAYER, Screen.REMOTE, Screen.SPORTS, Screen.MORE)) {
                if (tv && s == Screen.MORE) continue
                vm.screen = s
                shoot("40-" + s.name.lowercase())
            }
            vm.openArrange(Kind.LIVE, null)
            shoot("41-arrange")
            settingsMoreForTest = false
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
            player.previewDrawer("none")
            player.previewUpNext(app.repo.currentIndex.movies.first())
            shoot("57-upnext")
            player.previewDrawer("subs")
            shoot("57-upnext-panel")
            player.previewPrayer()
            ProgramAlerts.showForTest(app.repo.currentIndex.live[2].let { ProgramAlert("sample", it.id, it.name, showNames!![2], System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 5_400_000) })
            shoot("58-cards-panel")
            player.previewDrawer("none")
            shoot("58-cards")
            ProgramAlerts.dismiss()
            PrayerAlerts.dismiss()
            player.streamInfoForTest()
            shoot("56-stream-info")
        }
    }

    // ---------- windows (12.2; the owner: "windows come up over each other in some cases") ----------

    private fun roots(v: View): List<ViewRootForTest> = when (v) {
        is ViewRootForTest -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { roots(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun window(): android.app.Dialog? = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }

    private fun said(line: String) {
        File(File(System.getProperty("screens.dir") ?: "build/screens").apply { mkdirs() }, "windows-${javaClass.simpleName}.txt").appendText(line + "\n")
    }

    /** The things on the page that can be pressed: their names and what pressing (or holding) them does. */
    private fun pressable(long: Boolean): List<Pair<String, () -> Unit>> {
        val top = shownActivity?.window?.decorView ?: return emptyList()
        return roots(top).flatMap { r ->
            (r as RootForTest).semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).mapNotNull { n ->
                if (n.boundsInRoot.width <= 0f || n.boundsInRoot.height <= 0f) return@mapNotNull null
                val a = n.config.getOrNull(if (long) SemanticsActions.OnLongClick else SemanticsActions.OnClick)?.action ?: return@mapNotNull null
                name(n) to { a(); Unit }
            }
        }
    }

    /** Presses everything on the page [open] brings, one after another, and draws each window that comes up. */
    protected fun windows(prefix: String, take: (String) -> Unit, long: Boolean = false, most: Int = 60, where: () -> Any? = { null }, open: () -> Unit) {
        fun page(): List<Pair<String, () -> Unit>> {
            repeat(4) {
                repeat(3) { window()?.dismiss() }
                open()
                repeat(6) { settle(); Thread.sleep(60); frame() }
                pressable(long).takeIf { l -> l.any { it.first !in MENU } }?.let { return it }
            }
            return emptyList()
        }
        val first = page()
        take("$prefix-page")
        val labels = first.map { it.first }.distinct().filter { it !in MENU }
        said("$prefix: ${first.size} to press: " + labels.joinToString(" | ") { it.take(24) })
        var here = where()
        for (label in labels.take(most)) {
            repeat(3) { window()?.dismiss() }
            if (where() != here) { page(); here = where() } else { settle(); frame() }
            val press = pressable(long).firstOrNull { it.first == label }?.second
            if (press == null) { said("$prefix: $label isn't there"); page(); here = where(); continue }
            runCatching { press() }.onFailure { said("$prefix: $label threw $it") }
            repeat(3) { settle(); Thread.sleep(40); frame() }
            if (window() != null) take("$prefix-win-" + label.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(34).trim('-').ifEmpty { "x" + label.hashCode() })
        }
    }

    /** Draws the page (and an open window) away from sight: a page that is only waited for isn't laid out here. */
    private fun frame() {
        val views = listOfNotNull(shownActivity?.window?.decorView, window()?.window?.decorView).filter { it.width > 0 && it.height > 0 }
        for (v in views) runCatching { v.draw(android.graphics.Canvas(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888))) }
    }

    private val MENU = setOf("Back", "Home", "Live", "Live TV", "Films", "Series", "More", "Playlists", "Search", "TV guide", "Settings", "Sports", "Favorites", "Me", "", "Search anywhere", "All groups")

    /** Every window over the lists, the pages and the settings. */
    protected fun windowsOfPages(prefix: String, tv: Boolean, look: String, theme: String = "dark", font: Float = 1f, part: Int) {
        RuntimeEnvironment.setFontScale(font)
        mainScreens(if (tv) "tv" else "phone", theme = theme, watching = true, reminder = true) { vm, take ->
            readAll()
            vm.updateSettings { it.copy(appLook = look) }
            morePlaylists(vm)
            ProgramAlerts.dismiss()
            settingsMoreForTest = true
            val shoot: (String) -> Unit = { n -> take("$prefix-$n") }
            val live = vm.index.live
            val clear = { vm.listSheetFor = null; vm.recordFor = null; vm.editFor = null; vm.guideFixFor = null; vm.confirmExit = false; vm.switcherOpen = false; vm.updateMessage = null; groupFinderOpen = false }
            when (part) {
                0 -> {
                    vm.section = Section.LIVE
                    vm.listSheetFor = live[1]; shoot("60-sheet-channel"); clear()
                    vm.listSheetFor = vm.index.movies.first(); shoot("60-sheet-film"); clear()
                    vm.recordFor = live[1]; shoot("60-record"); clear()
                    vm.editFor = live[1]; shoot("60-edit"); clear()
                    vm.guideFixFor = live[1]; shoot("60-guidefix"); clear()
                    vm.confirmExit = true; shoot("60-exit"); clear()
                    vm.updateMessage = "Couldn't check for updates. Try again later from Settings → Fix a problem & help → Check for updates."; shoot("60-update-message"); clear()
                    vm.updateProgress = 0.42f; shoot("60-update-progress"); vm.updateProgress = null
                    if (tv) { arrangeMenuForTest = true; vm.section = Section.HOME; shoot("60-arrange"); arrangeMenuForTest = false } else { arrangeBarForTest = true; shoot("60-arrange"); arrangeBarForTest = false }
                    repeat(3) { window()?.dismiss() }
                    val now = System.currentTimeMillis()
                    ProgramAlerts.showForTest(ProgramAlert(vm.playlist!!.id, live[1].id, live[1].name, showNames!![2], now, now + 5_400_000))
                    PrayerAlerts.showForTest(PrayerAlerts.Alert("Maghrib", "18:02", now))
                    vm.showAccountForTest(Account(expires = now + 3 * 86_400_000L))
                    shoot("61-cards-together")
                    MiniPlayerState.show(live, 1, "", vm.playlist!!.id)
                    shoot("61-cards-and-mini")
                    MiniPlayerState.close()
                    ProgramAlerts.dismiss()
                    PrayerAlerts.dismiss()
                    vm.section = Section.HOME
                    windows("$prefix-home", take, long = true, most = 14, where = { vm.screen to vm.section }) { clear(); vm.screen = Screen.LIBRARY; vm.section = Section.HOME }
                }
                1 -> SettingsPage.entries.take(5).forEach { page ->
                    windows("$prefix-${page.name.lowercase()}", take, where = { vm.screen to vm.settingsPage }) { clear(); vm.screen = Screen.LIBRARY; vm.screen = Screen.SETTINGS; vm.settingsPage = page }
                }
                2 -> SettingsPage.entries.drop(5).forEach { page ->
                    windows("$prefix-${page.name.lowercase()}", take, where = { vm.screen to vm.settingsPage }) { clear(); vm.screen = Screen.LIBRARY; vm.screen = Screen.SETTINGS; vm.settingsPage = page }
                }
                else -> for (s in listOf(Screen.PLAYLISTS, Screen.GROUPS, Screen.NOTICES, Screen.RECORDINGS, Screen.DOWNLOADS, Screen.PROFILES, Screen.SYNC, Screen.LOCKS, Screen.KIDS, Screen.PRAYER, Screen.REMOTE, Screen.SPORTS)) {
                    windows("$prefix-${s.name.lowercase()}", take, most = 30, where = { vm.screen }) { clear(); vm.screen = Screen.LIBRARY; vm.screen = s }
                }
            }
            settingsMoreForTest = false
        }
    }
}
