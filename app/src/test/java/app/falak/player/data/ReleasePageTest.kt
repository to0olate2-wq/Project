package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The pieces of GitHub's release pages the updater reads when the API refuses (copied from build-569's pages). */
class ReleasePageTest {
    @Test
    fun readsTheTagFromWhereLatestLeads() {
        assertEquals("build-569", ReleasePage.tagOf("https://github.com/to0olate2-wq/Project/releases/tag/build-569"))
        assertEquals(569, ReleasePage.buildOf("build-569"))
        assertNull(ReleasePage.tagOf("https://github.com/to0olate2-wq/Project/releases"))
    }

    @Test
    fun findsTheApkInTheFilesList() {
        val html = """
            <svg><path d="m8.878.392 5.25"></path></svg>
              <a href="/to0olate2-wq/Project/releases/download/build-569/ThePlayer-9.3-build569.apk" rel="nofollow" data-turbo="false" class="wb-break-all">
                <span class="text-bold">ThePlayer-9.3-build569.apk</span>
              </a>
              <a href="/to0olate2-wq/Project/archive/refs/tags/build-569.zip" rel="nofollow">Source code (zip)</a>
        """
        val apk = ReleasePage.apkOf(html)!!
        assertEquals("/to0olate2-wq/Project/releases/download/build-569/ThePlayer-9.3-build569.apk", apk.path)
        assertEquals("ThePlayer-9.3-build569.apk", apk.name)
        assertEquals("9.3", apk.version)
        assertNull(ReleasePage.apkOf("<a href=\"/x/y/archive/refs/tags/build-569.zip\">"))
    }

    @Test
    fun turnsTheNotesIntoPlainText() {
        val html = """<div data-pjax="true" data-test-selector="body-content" data-view-component="true" class="markdown-body tmp-my-3"><p>9.3: a channel playing small goes full screen</p>
<ul>
<li>That channel plays without "Pause &amp; rewind live TV".</li>
<li>Settings → Sound &amp; subtitles &#39;x&#39;</li>
</ul></div>
</div>
  <div data-view-component="true" class="Box-footer">Assets</div>"""
        assertEquals(
            "9.3: a channel playing small goes full screen\n- That channel plays without \"Pause & rewind live TV\".\n- Settings → Sound & subtitles 'x'",
            ReleasePage.notesOf(html),
        )
        assertEquals("", ReleasePage.notesOf("<html>no notes</html>"))
    }
}
