package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayFromTest {
    private fun ch(id: String, group: String) = Channel(id = id, name = id, group = group, url = "http://x/$id")

    private val sports = (1..30).map { ch("s$it", "Sports") }
    private val news = (1..10).map { ch("n$it", "News") }
    private val byId = (sports + news).associateBy { it.id }
    private val groups = linkedMapOf("Sports" to sports, "News" to news)

    private fun lists(favorites: List<String> = listOf("s3", "n2", "s7"), recents: List<String> = listOf("n2", "s3", "s1")) =
        PlayFrom.candidates(Kind.LIVE, byId, groups, favorites, listOf(FavList("a", "Evening", listOf("n1", "n2"))), recents, emptySet())

    @Test
    fun favoriteChannelPlayedFromFavoritesStaysInFavorites() {
        val queue = listOf("s3", "n2", "s7").map { byId.getValue(it) }
        assertEquals(PlayFrom.FAVORITES, PlayFrom.name(queue, lists()))
    }

    @Test
    fun sameChannelPlayedFromItsGroupStaysInTheGroup() {
        assertEquals("Sports", PlayFrom.name(sports, lists()))
    }

    @Test
    fun recentlyWatchedAndYourOwnLists() {
        assertEquals(PlayFrom.RECENT, PlayFrom.name(listOf("n2", "s3", "s1").map { byId.getValue(it) }, lists()))
        assertEquals(PlayFrom.listName("Evening"), PlayFrom.name(listOf(news[0], news[1]), lists()))
    }

    @Test
    fun recentlyWatchedAfterPlayingReordersIt() {
        // Playing moves the channel to the front of Recent; the row played from is still that row.
        val queue = listOf("n2", "s3", "s1").map { byId.getValue(it) }
        assertEquals(PlayFrom.RECENT, PlayFrom.name(queue, lists(recents = listOf("s3", "n2", "s1"))))
    }

    @Test
    fun aGroupWithAHiddenChannelIsStillThatGroup() {
        assertEquals("Sports", PlayFrom.name(sports.filter { it.id != "s9" }, lists()))
    }

    @Test
    fun aFewChannelsOfABigGroupAreNotThatGroup() {
        // A match's channels, a search: none of the lists.
        assertNull(PlayFrom.name(listOf(sports[0], sports[5], sports[9]), lists(favorites = emptyList(), recents = emptyList())))
    }

    @Test
    fun hiddenGroupsAreNoChoice() {
        val c = PlayFrom.candidates(Kind.LIVE, byId, groups, listOf("s1", "n1"), emptyList(), emptyList(), setOf("News"))
        assertEquals(listOf(PlayFrom.FAVORITES, "Sports"), c.keys.toList())
        assertEquals(listOf("s1"), c.getValue(PlayFrom.FAVORITES).map { it.id })
    }
}
