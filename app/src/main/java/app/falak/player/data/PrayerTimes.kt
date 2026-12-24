package app.falak.player.data

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * The five daily prayer times, worked out on the device (no internet) from where the user is
 * (the time zone's city, as for the sunrise theme) with the usual astronomical method
 * (praytimes.org): the sun's position for the day, Fajr and Isha at a sun angle below the horizon
 * (or Isha a set time after Maghrib), Asr by the shadow length.
 */
object PrayerTimes {
    /** A calculation method: Fajr angle, and Isha as an angle or minutes after Maghrib. */
    enum class Method(val key: String, val label: String, val fajr: Double, val isha: Double = 0.0, val ishaMinutes: Int = 0) {
        UAE("uae", "UAE (Awqaf)", 18.2, isha = 18.2),
        UMM_AL_QURA("uqura", "Umm al-Qura (Makkah)", 18.5, ishaMinutes = 90),
        MWL("mwl", "Muslim World League", 18.0, isha = 17.0),
        EGYPT("egypt", "Egyptian Authority", 19.5, isha = 17.5),
        KARACHI("karachi", "Karachi", 18.0, isha = 18.0),
        ISNA("isna", "North America (ISNA)", 15.0, isha = 15.0),
        QATAR("qatar", "Qatar", 18.0, ishaMinutes = 90),
        KUWAIT("kuwait", "Kuwait", 18.0, isha = 17.5),
        TURKEY("turkey", "Turkey (Diyanet)", 18.0, isha = 17.0),
        ;

        companion object {
            fun of(key: String): Method? = entries.firstOrNull { it.key == key }
        }
    }

    /** One prayer at [minute] minutes after local midnight (1440 and more: that night, after midnight). */
    data class Prayer(val name: String, val minute: Int)

    val NAMES = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")

    /** The method most used where the time zone is (Settings can change it). */
    fun defaultMethod(zone: String): Method = when (zone) {
        "Asia/Dubai", "Asia/Muscat" -> Method.UAE
        "Asia/Riyadh", "Asia/Aden" -> Method.UMM_AL_QURA
        "Asia/Qatar", "Asia/Bahrain" -> Method.QATAR
        "Asia/Kuwait" -> Method.KUWAIT
        "Africa/Cairo" -> Method.EGYPT
        "Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka" -> Method.KARACHI
        "Europe/Istanbul" -> Method.TURKEY
        else -> if (zone.startsWith("America/")) Method.ISNA else Method.MWL
    }

    /** Hanafi Asr (shadow twice the length) is the custom in South Asia. */
    fun defaultHanafi(zone: String): Boolean = zone in setOf("Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka")

    /** Umm al-Qura's Isha during Ramadan: two hours after Maghrib (11.3). */
    const val RAMADAN_ISHA_MINUTES = 120

    /** Farther from the equator than this, Fajr and Isha stay within a seventh of the night (11.3). */
    private const val FAR = 48.0

    /**
     * The five prayers for [day] (local date), in order. [ishaMinutes]: Isha this long after Maghrib (0: by the
     * method's angle).
     */
    fun forDay(
        day: Calendar,
        lat: Double,
        lon: Double,
        method: Method,
        hanafi: Boolean,
        ishaMinutes: Int = method.ishaMinutes,
    ): List<Prayer> {
        val y = day.get(Calendar.YEAR)
        val m = day.get(Calendar.MONTH) + 1
        val d = day.get(Calendar.DAY_OF_MONTH)
        val noon = (day.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
        }
        val tz = day.timeZone.getOffset(noon.timeInMillis) / 3_600_000.0
        val jd = julian(y, m, d) - lon / (15 * 24)

        fun sun(t: Double): Pair<Double, Double> = sunPosition(jd + t)
        fun midDay(t: Double) = fixHour(12 - sun(t).second)
        fun reach(angle: Double, t: Double): Double {
            val decl = sun(t).first
            return (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
        }
        fun angleTime(angle: Double, t: Double, before: Boolean): Double {
            val noonT = midDay(t)
            val h = darccos(reach(angle, t).coerceIn(-1.0, 1.0)) / 15
            return if (before) noonT - h else noonT + h
        }
        fun asrTime(t: Double): Double {
            val decl = sun(t).first
            val angle = -darccot((if (hanafi) 2.0 else 1.0) + dtan(abs(lat - decl)))
            return angleTime(angle, t, before = false)
        }

        val shift = tz - lon / 15
        val sunrise = angleTime(0.833, 6 / 24.0, before = true) + shift
        val dhuhr = midDay(12 / 24.0) + shift + 1 / 60.0 // a minute after noon, as timetables do
        val asr = asrTime(13 / 24.0) + shift
        val maghrib = angleTime(0.833, 18 / 24.0, before = false) + shift
        // (11.3) Summer far north: the sun never gets that low (Fajr and Isha both came out as the middle of the
        // night), or only near midnight. The usual rule there: a seventh of the night from sunrise and from sunset.
        val seventh = (24 - (maghrib - sunrise)) / 7
        fun nightTime(angle: Double, t: Double, before: Boolean): Double {
            val edge = if (before) sunrise else maghrib
            val at = angleTime(angle, t, before) + shift
            val never = reach(angle, t) !in -1.0..1.0
            return if (never || (abs(lat) > FAR && abs(at - edge) > seventh)) (if (before) edge - seventh else edge + seventh) else at
        }
        val fajr = nightTime(method.fajr, 5 / 24.0, before = true)
        val isha = if (ishaMinutes > 0) maghrib + ishaMinutes / 60.0 else nightTime(method.isha, 18 / 24.0, before = false)
        // Hours of this date (some zones by the date line come out a day on); an Isha after midnight stays past 24.
        val dayOn = floor(dhuhr / 24) * 24
        return listOf(fajr, dhuhr, asr, maghrib, isha).mapIndexed { i, h ->
            val minute = ((h - dayOn) * 60).roundToInt()
            Prayer(NAMES[i], if (minute < 0) minute.mod(24 * 60) else minute)
        }
    }

    /** "5:45 PM" style label for minutes after midnight, in the device's 12/24-hour format. */
    fun label(minute: Int, format: java.text.DateFormat): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
        }
        return format.format(c.time)
    }

    // ---- astronomy (degrees) ----

    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun darcsin(x: Double) = Math.toDegrees(asin(x))
    private fun darccos(x: Double) = Math.toDegrees(acos(x))
    private fun darctan2(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
    private fun darccot(x: Double) = Math.toDegrees(atan(1 / x))
    private fun fix(a: Double, b: Double): Double {
        val r = a - b * floor(a / b)
        return if (r < 0) r + b else r
    }
    private fun fixHour(h: Double) = fix(h, 24.0)

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    /** The sun's declination and the equation of time (hours) for a Julian date. */
    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
        val eqt = q / 15 - fixHour(ra)
        val decl = darcsin(dsin(e) * dsin(l))
        return decl to eqt
    }

    /** The zone's default when no method is chosen. */
    fun methodFor(key: String, zone: TimeZone = TimeZone.getDefault()): Method = Method.of(key) ?: defaultMethod(zone.id)
}

/**
 * (11.3) Other cities of a time zone, for prayer times only: a whole country shares one zone, and Maghrib in Jeddah is
 * half an hour after Riyadh's (Iftar was that early). Settings → Prayer times → City (`Settings.prayerCity`).
 */
object PrayerCities {
    data class City(val name: String, val lat: Double, val lon: Double)

    private val ALL: Map<String, List<City>> = mapOf(
        "Asia/Riyadh" to listOf(
            City("Jeddah", 21.49, 39.19), City("Makkah", 21.42, 39.83), City("Madinah", 24.47, 39.61), City("Dammam", 26.43, 50.10),
            City("Abha", 18.22, 42.51), City("Tabuk", 28.38, 36.57), City("Buraydah", 26.33, 43.97),
        ),
        "Africa/Cairo" to listOf(
            City("Alexandria", 31.20, 29.92), City("Aswan", 24.09, 32.90), City("Luxor", 25.69, 32.64), City("Port Said", 31.26, 32.30),
        ),
        "Asia/Dubai" to listOf(
            City("Abu Dhabi", 24.45, 54.38), City("Sharjah", 25.35, 55.42), City("Al Ain", 24.21, 55.76),
            City("Ras Al Khaimah", 25.79, 55.94), City("Fujairah", 25.13, 56.33),
        ),
        "Asia/Amman" to listOf(City("Irbid", 32.55, 35.85), City("Aqaba", 29.53, 35.01)),
        "Asia/Baghdad" to listOf(City("Basra", 30.51, 47.78), City("Mosul", 36.34, 43.13), City("Erbil", 36.19, 44.01)),
        "Europe/Istanbul" to listOf(City("Ankara", 39.93, 32.86), City("Izmir", 38.42, 27.14), City("Gaziantep", 37.07, 37.38)),
        "Asia/Karachi" to listOf(City("Lahore", 31.55, 74.34), City("Faisalabad", 31.42, 73.08), City("Islamabad", 33.68, 73.05)),
        "Africa/Casablanca" to listOf(City("Rabat", 34.02, -6.84), City("Fes", 34.03, -5.00), City("Marrakesh", 31.63, -7.99)),
        "Africa/Algiers" to listOf(City("Oran", 35.70, -0.63), City("Constantine", 36.37, 6.61)),
    )

    /** The other cities of [zone] (its own city, the usual one, isn't among them); empty where there are none to pick. */
    fun of(zone: String): List<City> = ALL[if (zone == "Asia/Istanbul") "Europe/Istanbul" else zone].orEmpty()

    /** The city [saved] in Settings when it is one of [zone]'s; null: the zone's own city. */
    fun pick(zone: String, saved: String): City? = of(zone).firstOrNull { it.name == saved }
}
