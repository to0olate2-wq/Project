package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** (8.95) The guide checked against the provider, the device's clock, "+1" channels and pairings found wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class GuideVerifyTest {
    private val now = 1_790_000_000_000L
    private val hour = 3_600_000L
    private val titles = listOf("Morning Briefing", "Coastal Kitchen", "World Cup Highlights", "Nature Hour", "Late Debate", "Night Movie")

    private fun list(names: List<String> = titles, shiftMin: Int = 0) = names.mapIndexed { i, t ->
        val start = now - hour + i * hour + shiftMin * 60_000L
        Program(start, start + hour, t, "")
    }

    @Test
    fun sameProgrammesAgree() {
        assertSame(GuideVerify.Agrees, GuideVerify.judge(list(), list(), now))
        // "Live: " in front and a few minutes apart is still the same.
        val provider = list().map { it.copy(title = "Live: " + it.title, start = it.start + 3 * 60_000L) }
        assertSame(GuideVerify.Agrees, GuideVerify.judge(list(), provider, now))
    }

    @Test
    fun aGuideAnHourEarlyIsMovedAnHour() {
        val v = GuideVerify.judge(list(shiftMin = -60), list(), now)
        assertTrue(v is GuideVerify.Off)
        assertEquals(60, (v as GuideVerify.Off).minutes)
    }

    @Test
    fun anotherChannelsGuideIsWrong() {
        val other = list(listOf("Cartoon Club", "Puppet Show", "Kids Quiz", "Animal Friends", "Bedtime Stories", "Toy Box"))
        assertSame(GuideVerify.Wrong, GuideVerify.judge(other, list(), now))
    }

    @Test
    fun twoAlphabetsOrTooLittleSayNothing() {
        val arabic = list(listOf("نشرة الأخبار", "مطبخ الساحل", "ملخص كأس العالم", "ساعة الطبيعة", "حوار المساء", "فيلم السهرة"))
        assertSame(GuideVerify.Unknown, GuideVerify.judge(list(), arabic, now))
        assertSame(GuideVerify.Unknown, GuideVerify.judge(list(), list().take(1), now))
        // The same generic name on every hour can't prove another channel's guide.
        val news = list(List(6) { "News" })
        assertSame(GuideVerify.Unknown, GuideVerify.judge(list(), news, now))
    }

    @Test
    fun theProvidersOffsetNeedsMostChannels() {
        val t = GuideVerify.SourceTally()
        repeat(3) { t.add(GuideVerify.Off(60)) }
        assertEquals(0, t.shift) // three channels are not enough
        t.add(GuideVerify.Off(60))
        assertEquals(60, t.shift)
        assertFalse(t.agreesMostly)
        repeat(4) { t.add(GuideVerify.Agrees) }
        assertEquals(0, t.shift) // as many line up as they are
        val ok = GuideVerify.SourceTally()
        repeat(5) { ok.add(GuideVerify.Agrees) }
        ok.add(GuideVerify.Off(60))
        assertTrue(ok.agreesMostly)
    }

    @Test
    fun oldFixesStillRead() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(GuideFixes.serializer(), """{"sourceShift":{"http://g":60},"fixedTimes":1,"nextFrom":30}""")
        assertEquals(mapOf("http://g" to 60), old.sourceShift)
        assertEquals(0, old.providerShift)
        assertEquals(30, old.nextFrom)
    }

    @Test
    fun plusOneChannelsTakeTheMainGuideLater() {
        assertEquals("bbcone" to 1, GuideMatcher.delayed("BBC One +1"))
        assertEquals("mbc2" to 2, GuideMatcher.delayed("AR: MBC 2 +2 HD"))
        assertNull(GuideMatcher.delayed("MBC 2"))
        assertNull(GuideMatcher.delayed("Fox+"))
        val main = Channel("1", "BBC One", "UK", "http://x/1")
        val plus = Channel("2", "BBC One +1", "UK", "http://x/2")
        val xml = """<tv><channel id="bbc1.uk"><display-name>BBC One</display-name></channel>
            <programme channel="bbc1.uk" start="20260722100000 +0000" stop="20260722110000 +0000"><title>Breakfast</title></programme>
            </tv>"""
        val at = Epg.parseTime("20260722093000 +0000")
        val parsed = Epg.parse(xml.byteInputStream(), GuideMatcher(listOf(main, plus)), at)
        assertEquals(Epg.parseTime("20260722100000 +0000"), parsed.programs.getValue(main.epgKey).single().start)
        assertEquals(Epg.parseTime("20260722110000 +0000"), parsed.programs.getValue(plus.epgKey).single().start)
        assertEquals("bbc1.uk", parsed.fedBy[main.epgKey])
    }

    @Test
    fun aPairingFoundWrongIsNeverMadeAgain() {
        val ch = Channel("1", "Sport One", "UK", "http://x/1")
        val xml = """<tv><channel id="sportone.uk"><display-name>Sport One</display-name></channel>
            <programme channel="sportone.uk" start="20260722100000 +0000" stop="20260722110000 +0000"><title>Golf</title></programme>
            </tv>"""
        val at = Epg.parseTime("20260722093000 +0000")
        assertTrue(Epg.parse(xml.byteInputStream(), GuideMatcher(listOf(ch)), at).programs.containsKey(ch.epgKey))
        val fixes = GuideFixes().ban(ch.epgKey, "SportOne.uk")
        val banned = GuideMatcher(listOf(ch), banned = fixes.bannedSets())
        assertTrue(Epg.parse(xml.byteInputStream(), banned, at).programs[ch.epgKey].isNullOrEmpty())
    }

    @Test
    fun theWatchedOnesAreCheckedFirst() {
        val all = (1..100).map { "k$it" }
        val picked = GuideVerify.sample(all, listOf("k50", "k77", "nope"), 10)
        assertEquals(listOf("k50", "k77"), picked.take(2))
        assertEquals(10, picked.size)
    }

    @Test
    fun theRestTakeTurns() {
        val all = (1..100).map { "k$it" }
        // The next check goes on where this one stopped, round to the start.
        assertEquals(listOf("k96", "k97", "k98", "k99", "k100", "k1", "k2"), GuideVerify.sample(all, emptyList(), 7, from = 95))
        assertEquals(listOf("k1", "k2", "k3"), GuideVerify.sample(all, emptyList(), 3))
    }

    @Test
    fun aWrongChannelKeepsTheProvidersProgrammes() {
        val now = 1_790_000_000_000L
        val full = mapOf("a" to list(), "b" to list())
        val short = HashMap(mapOf("a" to list(), "b" to list()))
        GuideWithShort.dropCovered(short, full, now, keep = setOf("b"))
        assertEquals(setOf("b"), short.keys)
    }
}
