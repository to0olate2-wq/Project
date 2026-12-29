package app.falak.player.data

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date
import java.util.Locale

/** (11.6) Dates and times read in English on a device in another language too. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AppDatesTest {
    private val before = Locale.getDefault()

    @After
    fun back() = Locale.setDefault(before)

    @Test
    fun anArabicDeviceStillReadsEnglish() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val at = Date(1_767_000_000_000L)
        for (l in listOf(Locale.forLanguageTag("ar-EG"), Locale.forLanguageTag("ar-AE"), Locale.GERMANY)) {
            Locale.setDefault(l)
            assertEquals(Locale.ENGLISH, AppDates.locale)
            for (text in listOf(AppDates.time(context).format(at), AppDates.date(context).format(at))) {
                assertTrue("$l: $text", text.all { it.code < 0x250 || it == '\u202f' })
            }
            assertTrue(AppDates.date(context).format(at).contains("Dec"))
        }
        // A device in English keeps its own way.
        Locale.setDefault(Locale.UK)
        assertEquals(Locale.UK, AppDates.locale)
    }
}
