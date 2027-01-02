package app.falak.player.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** (12.6) What the audit found in Glass and in channels that are refused. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class StageOneTest {
    @get:Rule val compose = createComposeRule()

    private fun ch(id: String) = Channel(id = id, name = id, group = "G", url = "http://x/$id", kind = Kind.LIVE)

    @Before @After
    fun nothingPlays() = MiniPlayerState.close()

    private fun refused(code: Int): PlaybackException = PlaybackException(
        "x",
        HttpDataSource.InvalidResponseCodeException(code, "no", null, emptyMap(), DataSpec(android.net.Uri.parse("http://x/a")), ByteArray(0)),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )

    @Test
    fun aRefusalIsToldFromAStreamThatCantBeRead() {
        assertEquals(403, Refusal.code(refused(403)))
        assertEquals(404, Refusal.code(refused(404)))
        // How it was asked, maybe: another player may be luckier.
        assertNull(Refusal.code(refused(400)))
        assertNull(Refusal.code(refused(500)))
        assertNull(Refusal.code(PlaybackException("x", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertTrue(Refusal.isFormat(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(Refusal.isFormat(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(Refusal.isFormat(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertFalse(Refusal.isFormat(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(Refusal.isFormat(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        assertFalse(Refusal.isFormat(PlaybackException.ERROR_CODE_DRM_UNSPECIFIED))
    }

    @Test
    fun aRefusedChannelIsSaidAtOnceAndADropIsTriedAgain() {
        fun delay(played: Boolean, e: java.io.IOException): Long = Refusal.Policy { played }.getRetryDelayMsFor(
            androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(
                androidx.media3.exoplayer.source.LoadEventInfo(1L, DataSpec(android.net.Uri.parse("http://x/a")), 0L),
                androidx.media3.exoplayer.source.MediaLoadData(androidx.media3.common.C.DATA_TYPE_MEDIA), e, 1,
            ),
        )
        val no = refused(403).cause as java.io.IOException
        assertEquals(androidx.media3.common.C.TIME_UNSET, delay(false, no))
        assertTrue(delay(true, no) >= 0)
        assertTrue(delay(false, java.io.IOException("reset")) >= 0)
        assertTrue(delay(false, refused(500).cause as java.io.IOException) >= 0)
        assertTrue(Refusal.mayPass(403))
        assertFalse(Refusal.mayPass(404))
    }

    @Test
    fun aPlaylistsHeadingsAreNotTabs() {
        fun tabs(selected: String?) = glassTabs(emptyList(), listOf("##### UK #####", "UK | Sports", "━━━━━", "News"), listOf("##### UK #####", "News"), emptySet(), selected, { it })
            .map { it.key }
        assertEquals(listOf("News", "UK | Sports"), tabs(null))
        // The one open is always there.
        assertEquals(listOf("News", "UK | Sports", "##### UK #####"), tabs("##### UK #####"))
    }

    /** Live TV opened with a channel left playing small, before the playlist was read: it stayed on a logo for good. */
    @Test
    fun theChannelLeftPlayingGoesOnOnceThePlaylistIsRead() {
        var from by mutableStateOf<String?>(null)
        var shown: Channel? = null
        var taken: Channel? = null
        MiniPlayerState.show(listOf(ch("a")), 0, "", "p1")
        compose.setContent {
            val playing by rememberStagePicture(from, ch("b"), true, 1_000L) { taken = it }
            shown = playing
        }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertNull(shown)
        compose.runOnUiThread { from = "p1" }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertEquals("a", taken?.id)
        assertEquals("a", shown?.id)
    }

    @Test
    fun aChannelOfAnotherPlaylistIsLetGo() {
        var shown: Channel? = null
        MiniPlayerState.show(listOf(ch("a")), 0, "", "p1")
        compose.setContent {
            val playing by rememberStagePicture("p2", ch("b"), true, 1_000L) { }
            shown = playing
        }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertNull(MiniPlayerState.request.value)
        assertEquals("b", shown?.id)
    }
}
