package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortEpgTest {
    @Test
    fun linkFromTheChannelsOwn() {
        assertEquals(
            "http://tv.example:8080/player_api.php?username=u1&password=p%402&action=get_short_epg&stream_id=123&limit=6",
            ShortEpg.urlFor("http://tv.example:8080/live/u1/p%402/123.ts"),
        )
        assertEquals(
            "http://tv.example/player_api.php?username=u&password=p&action=get_short_epg&stream_id=9&limit=6",
            ShortEpg.urlFor("http://tv.example/u/p/9"),
        )
        // Not an Xtream channel link.
        assertNull(ShortEpg.urlFor("http://cdn.example/hls/news/index.m3u8"))
        assertNull(ShortEpg.urlFor("rtmp://x/y"))
    }

    @Test
    fun readsTheAnswer() {
        // "News at Ten" / "The day's news" in base64, as providers send them.
        val json = """{"epg_listings":[
            {"title":"TmV3cyBhdCBUZW4=","description":"VGhlIGRheSdzIG5ld3M=","start_timestamp":"1000","stop_timestamp":"2800"},
            {"title":"","description":"","start_timestamp":"2800","stop_timestamp":"4600"},
            {"title":"U3BvcnQ=","start_timestamp":"2800","stop_timestamp":"4600"}
        ]}"""
        val list = ShortEpg.parse(json)
        assertEquals(listOf("News at Ten", "Sport"), list.map { it.title })
        assertEquals("The day's news", list[0].desc)
        assertEquals(1_000_000L, list[0].start)
        assertEquals(2_800_000L, list[0].stop)
        assertEquals(emptyList<Program>(), ShortEpg.parse("not json"))
        // Arabic, UTF-8, and text that isn't base64 at all.
        assertEquals("نشرة", ShortEpg.decode("2YbYtNix2Kk="))
        assertEquals("Plain title!", ShortEpg.decode("Plain title!"))
    }
}
