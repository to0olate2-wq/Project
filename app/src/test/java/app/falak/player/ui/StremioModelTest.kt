package app.falak.player.ui

import app.falak.player.data.AddonClient
import app.falak.player.data.AddonItem
import app.falak.player.data.AddonSub
import app.falak.player.data.Addons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/** Stremio with several add-ons in it (10.8): made-up add-ons answer in place of the network. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class StremioModelTest {
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val answers = mapOf(
        "https://lists.example/manifest.json" to """{"id":"l","name":"Lists","types":["movie"],"resources":["catalog","meta"],"catalogs":[{"type":"movie","id":"top","name":"Popular"}]}""",
        "https://lists.example/catalog/movie/top.json" to """{"metas":[{"id":"tt1","type":"movie","name":"One","background":"https://b/1.jpg"},{"id":"tt2","type":"movie","name":"Two"}]}""",
        "https://lists.example/meta/movie/tt1.json" to """{"meta":{"id":"tt1","type":"movie","name":"One","description":"A story."}}""",
        "https://links.example/manifest.json" to """{"id":"k","name":"Links","types":["movie"],"resources":["stream"],"catalogs":[]}""",
        "https://links.example/stream/movie/tt1.json" to """{"streams":[{"url":"https://v.example/a.mp4","name":"1080p"}]}""",
        "https://more.example/manifest.json" to """{"id":"m","name":"More links","types":["movie"],"resources":["stream"],"catalogs":[]}""",
        "https://more.example/stream/movie/tt1.json" to """{"streams":[{"url":"https://v.example/b.mp4","name":"720p"}]}""",
        "https://subs.example/manifest.json" to """{"id":"s","name":"Subs","types":["movie","series"],"resources":["subtitles"],"idPrefixes":["tt"],"catalogs":[]}""",
        "https://subs.example/subtitles/movie/tt1.json" to """{"subtitles":[{"id":"1","url":"https://s.example/1.srt","lang":"eng"},{"id":"2","url":"https://s.example/2.srt","lang":"ara"}]}""",
        "https://theme.example/manifest.json" to """{"id":"t","name":"Theme","types":[],"resources":[],"catalogs":[]}""",
    )
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        val text = answers[url]
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (text == null) 404 else 200).message("")
            .body((text ?: "").toResponseBody("application/json".toMediaType())).build()
    }.build()
    private val m = AddonsModel(AddonClient(http), CoroutineScope(Dispatchers.Unconfined))

    private fun until(what: String, ready: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!ready() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue("Didn't happen: $what (asked: $asked)", ready())
    }

    /** 11.3: the first title's add-on answers after it was left and another opened: the other's page stays whole. */
    @Test
    fun aLateAnswerStaysOffTheNextPage() {
        val slow = java.util.concurrent.CountDownLatch(1)
        val late = OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.toString().contains("/meta/movie/tt2")) slow.await(10, java.util.concurrent.TimeUnit.SECONDS)
            chain.proceed(chain.request())
        }.addInterceptor(http.interceptors.first()).build()
        val model = AddonsModel(AddonClient(late), CoroutineScope(Dispatchers.Unconfined))
        model.load(listOf("https://lists.example"))
        until("the rows") { model.rows.isNotEmpty() && !model.loading }
        val (one, two) = model.rows.values.first()
        model.openItem(two)
        model.closeItem()
        model.openItem(one)
        until("the story") { model.meta != null }
        slow.countDown()
        Thread.sleep(500)
        assertEquals("A story.", model.meta?.description)
        assertEquals("tt1", model.open?.id)
    }

    /** 11.3: an extra left half way is what the big button carries on with. */
    @Test
    fun anExtraLeftHalfWay() {
        fun video(id: String, season: Int, episode: Int) = app.falak.player.data.AddonVideo(id, "", season, episode, "", "")
        val meta = Addons.parseMeta("""{"meta":{"id":"tt9","type":"series","name":"Show"}}""")!!
            .copy(videos = listOf(video("tt9:1:1", 1, 1), video("tt9:1:2", 1, 2), video("tt9:0:3", 0, 3)))
        m.showForTest(emptyList(), emptyMap(), open = AddonItem("https://lists.example", "tt9", "series", "Show"), meta = meta)
        fun left(id: String, done: Boolean) = app.falak.player.data.AddonWatch("series", "tt9", "Show", videoId = id, pos = 60_000, dur = 600_000, done = done)
        assertEquals("Resume" to "tt9:0:3", m.upNext(left("tt9:0:3", false))?.let { it.first to it.second.id })
        assertEquals("Play" to "tt9:1:1", m.upNext(left("tt9:0:3", true))?.let { it.first to it.second.id })
        assertEquals("Next episode" to "tt9:1:2", m.upNext(left("tt9:1:1", true))?.let { it.first to it.second.id })
    }

    /** The owner's report: a subtitle add-on was refused for having "no movies or series to add". */
    @Test
    fun aSubtitleAddonCanBeAdded() = runBlocking {
        val r = m.check("https://subs.example/manifest.json")
        assertEquals("Subs", r.getOrThrow().name)
        // One the app has no use for is still refused, and says so.
        assertTrue(m.check("https://theme.example/manifest.json").exceptionOrNull()!!.message!!.contains("nothing the app can use"))
    }

    @Test
    fun everyAddonWorksOnOneFilm() {
        val links = listOf("https://lists.example", "https://links.example", "https://more.example", "https://subs.example")
        m.load(links)
        until("the rows") { m.rows.isNotEmpty() && !m.loading }
        // One list, from the add-on that has one; the large title is the one with a wide picture.
        assertEquals(listOf("Popular · Films"), m.rowsToShow().map { it.title })
        assertEquals(listOf("tt1"), m.featured(AddonsModel.Tab.HOME).map { it.id })
        val late = ArrayList<Pair<String, List<AddonSub>>>()
        m.onSubs = { id, subs -> late += id to subs }
        m.openItem(m.featured(AddonsModel.Tab.HOME).first())
        until("the sources") { m.streamsDone }
        until("the subtitles") { m.subs.isNotEmpty() && late.isNotEmpty() }
        // Sources from both add-ons, in the order they were added; subtitles from the third.
        assertEquals(listOf("Links", "More links"), m.links().map { it.addonName })
        assertEquals(listOf("eng", "ara"), m.subs.map { it.lang })
        assertEquals("tt1", late.single().first)
        // The language chosen on the page is the file put on as it starts.
        assertNull(m.chosenSub(m.links().first()))
        m.subLang = "ar"
        assertEquals("https://s.example/2.srt", m.chosenSub(m.links().first())!!.url)
        // A link's own subtitles in that language come first.
        val own = m.links().first().copy(subs = listOf(AddonSub("Links", "Arabic", "https://s.example/own.srt")))
        assertEquals("https://s.example/own.srt", m.chosenSub(own)!!.url)
    }

    @Test
    fun oneSwitchedOffIsAskedForNothing() {
        val all = listOf("https://lists.example", "https://links.example", "https://more.example")
        m.load(all)
        until("the rows") { m.rows.isNotEmpty() && !m.loading }
        m.load(all - "https://more.example")
        until("the add-ons again") { m.addons.size == 2 && !m.loading }
        // The other add-ons' rows stay on the page meanwhile.
        assertTrue(m.rows.isNotEmpty())
        asked.clear()
        m.openItem(AddonItem("https://lists.example", "tt1", "movie", "One"))
        until("the sources") { m.streamsDone }
        assertEquals(listOf("Links"), m.links().map { it.addonName })
        assertTrue(asked.none { it.contains("more.example") })
        // The one with the lists off: its rows go.
        m.load(listOf("https://links.example"))
        until("no rows") { !m.loading && m.rows.isEmpty() }
        assertTrue(Addons.hasLinks(m.addons.single()))
    }

    @Test
    fun aTitleWithOnlyANameIsLookedUp() {
        m.load(listOf("https://lists.example"))
        until("the rows") { m.rows.isNotEmpty() && !m.loading }
        val bare = AddonItem("", "tt1", "movie", "One")
        assertEquals("", m.whole(bare).about)
        m.readAbout(bare)
        until("its story") { m.whole(bare).about.isNotEmpty() }
        assertEquals("A story.", m.whole(bare).about)
    }
}
