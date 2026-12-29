package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 11.8: which channels the row at the foot of the picture shows, and the list ▲ ▼ go on in. */
class LastChannelsTest {
    private fun ch(id: String, group: String, kind: Kind = Kind.LIVE) = Channel(id = id, name = id, group = group, url = "http://x/$id", kind = kind)

    private val sports = (1..30).map { ch("s$it", "Sports") }
    private val news = (1..5).map { ch("n$it", "News") }
    private val film = ch("f1", "Drama", Kind.MOVIE)
    private val adult = ch("x1", "XXX Adults")
    private val byId = (sports + news + film + adult).associateBy { it.id }

    private fun ids(recents: List<String>, on: String?, excluded: Set<String> = emptySet()) =
        LastChannels.pick(recents, byId, on?.let { byId.getValue(it) }, excluded).map { it.id }

    @Test
    fun theOneBeforeThisComesFirst() {
        assertEquals(listOf("n2", "s1"), ids(listOf("s3", "n2", "s1"), on = "s3"))
        // Just reached with the channel keys, not among them yet: the one left is first.
        assertEquals(listOf("s3", "n2"), ids(listOf("s3", "n2"), on = "s4"))
    }

    @Test
    fun onlyLiveChannelsStillInThePlaylist() {
        assertEquals(listOf("n1"), ids(listOf("f1", "gone", "n1"), on = "s1"))
    }

    @Test
    fun hiddenAndLockedGroupsStayOut() {
        assertEquals(listOf("s1"), ids(listOf("n1", "s1", "n2"), on = "s2", excluded = setOf("News")))
    }

    @Test
    fun aGrownUpChannelShowsOnlyBesideAnother() {
        assertTrue(ADULT_GROUP.containsMatchIn(adult.group))
        assertEquals(listOf("s1"), ids(listOf("x1", "s1"), on = "s2"))
        val more = byId + ("x2" to ch("x2", adult.group))
        assertEquals(listOf("x1", "s1"), LastChannels.pick(listOf("x2", "x1", "s1"), more, more["x2"], emptySet()).map { it.id })
    }

    @Test
    fun tenAtMost() {
        assertEquals(LastChannels.MOST, ids(sports.map { it.id }, on = "s1").size)
    }

    @Test
    fun theChannelKeysGoOnInTheListItIsIn() {
        val favorites = listOf(sports[4], news[0])
        // In the list playing now: that list.
        LastChannels.listFor(sports[9], sports, favorites, sports.toList()).let { (l, at) -> assertSame(sports, l); assertEquals(9, at) }
        // Else the list before it (Favorites here), not its group.
        LastChannels.listFor(news[0], sports, favorites, news).let { (l, at) -> assertSame(favorites, l); assertEquals(1, at) }
        // Else its group; none (hidden since): the channel alone.
        LastChannels.listFor(news[3], sports, null, news).let { (l, at) -> assertSame(news, l); assertEquals(3, at) }
        assertEquals(listOf(news[3]) to 0, LastChannels.listFor(news[3], sports, null, null))
    }
}
