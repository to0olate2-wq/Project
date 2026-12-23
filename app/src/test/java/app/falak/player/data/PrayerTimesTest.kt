package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PrayerTimesTest {
    private fun day(zone: String, y: Int, m: Int, d: Int) = Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(y, m - 1, d, 12, 0)
    }

    private fun near(name: String, got: Int, hh: Int, mm: Int) {
        val want = hh * 60 + mm
        assertTrue("$name: got ${got / 60}:${got % 60}, want $hh:$mm", kotlin.math.abs(got - want) <= 2)
    }

    @Test
    fun dubaiMatchesAPublishedTimetable() {
        // 23 October 2026, Karachi angles (18°/18°), as published for Dubai: 05:04 12:04 15:19 17:45 19:02.
        val t = PrayerTimes.forDay(day("Asia/Dubai", 2026, 10, 23), 25.3, 55.3, PrayerTimes.Method.KARACHI, hanafi = false)
        near("Fajr", t[0].minute, 5, 4)
        near("Dhuhr", t[1].minute, 12, 4)
        near("Asr", t[2].minute, 15, 19)
        near("Maghrib", t[3].minute, 17, 45)
        near("Isha", t[4].minute, 19, 2)
    }

    @Test
    fun ummAlQuraIshaIsNinetyMinutesAfterMaghrib() {
        val t = PrayerTimes.forDay(day("Asia/Riyadh", 2026, 10, 23), 24.63, 46.72, PrayerTimes.Method.UMM_AL_QURA, hanafi = false)
        assertTrue(t[4].minute - t[3].minute == 90)
    }

    /** 11.3: during Ramadan its timetable has two hours. */
    @Test
    fun ummAlQuraIshaInRamadan() {
        val t = PrayerTimes.forDay(
            day("Asia/Riyadh", 2027, 2, 15), 24.63, 46.72, PrayerTimes.Method.UMM_AL_QURA, hanafi = false,
            ishaMinutes = PrayerTimes.RAMADAN_ISHA_MINUTES,
        )
        near("Maghrib", t[3].minute, 17, 47)
        assertTrue(t[4].minute - t[3].minute == 120)
    }

    /** 11.3: Jeddah is on Riyadh's time zone, and its Maghrib half an hour later. */
    @Test
    fun anotherCityOfTheZone() {
        val d = day("Asia/Riyadh", 2027, 2, 15)
        val jeddah = PrayerCities.pick("Asia/Riyadh", "Jeddah")!!
        near("Maghrib in Jeddah", PrayerTimes.forDay(d, jeddah.lat, jeddah.lon, PrayerTimes.Method.UMM_AL_QURA, hanafi = false)[3].minute, 18, 21)
        // None chosen, or one of another zone (the phone travelled, or a linked device abroad chose it): the zone's own.
        assertNull(PrayerCities.pick("Asia/Riyadh", ""))
        assertNull(PrayerCities.pick("Asia/Dubai", "Jeddah"))
        assertTrue(PrayerCities.of("Europe/London").isEmpty())
        assertEquals(PrayerCities.of("Europe/Istanbul"), PrayerCities.of("Asia/Istanbul"))
    }

    /** 11.3: the sun doesn't get low enough there in June: a seventh of the night from sunrise and sunset. */
    @Test
    fun aNorthernSummer() {
        val t = PrayerTimes.forDay(day("Europe/London", 2026, 6, 21), 51.5, -0.12, PrayerTimes.Method.MWL, hanafi = false).map { it.minute }
        near("Fajr", t[0], 3, 40)
        near("Maghrib", t[3], 21, 22)
        near("Isha", t[4], 22, 25)
        // Every day of the year, in order, from Cairo to Stockholm.
        for ((zone, lat, lon) in listOf(
            Triple("Africa/Cairo", 30.05, 31.25), Triple("Europe/Madrid", 40.4, -3.68), Triple("Europe/Paris", 48.87, 2.33),
            Triple("Europe/London", 51.5, -0.12), Triple("Europe/Stockholm", 59.33, 18.05), Triple("Pacific/Kiritimati", 1.87, -157.4),
        )) {
            for (k in 0 until 365) {
                val c = day(zone, 2026, 1, 1).apply { add(Calendar.DAY_OF_YEAR, k) }
                val m = PrayerTimes.forDay(c, lat, lon, PrayerTimes.Method.MWL, hanafi = false).map { it.minute }
                assertTrue("$zone day $k: $m", m == m.sorted() && m.toSet().size == 5 && m.first() > 0)
            }
        }
    }

    /** Nothing changes where the sun does get that low (the seventh would cut Egypt's summer Fajr short). */
    @Test
    fun theGulfAndEgyptKeepTheirAngles() {
        val t = PrayerTimes.forDay(day("Africa/Cairo", 2026, 6, 21), 30.05, 31.25, PrayerTimes.Method.EGYPT, hanafi = false).map { it.minute }
        near("Fajr", t[0], 4, 8)
        near("Isha", t[4], 21, 33)
    }

    @Test
    fun hanafiAsrIsLater() {
        val c = day("Asia/Karachi", 2026, 10, 23)
        val std = PrayerTimes.forDay(c, 24.86, 67.01, PrayerTimes.Method.KARACHI, hanafi = false)[2].minute
        val han = PrayerTimes.forDay(c, 24.86, 67.01, PrayerTimes.Method.KARACHI, hanafi = true)[2].minute
        assertTrue(han > std + 20)
    }
}
