package app.falak.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.falak.player.data.PrayerCities
import app.falak.player.data.PrayerTimes
import app.falak.player.data.Ramadan
import app.falak.player.data.RamadanCalendar
import app.falak.player.data.Repository
import app.falak.player.data.SunTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.TimeZone

/**
 * Prayer time reminders while the app is open (Settings → Prayer times, off by default): at each
 * prayer a banner shows for a couple of minutes, and the player can pause for it.
 */
object PrayerAlerts {
    /** A prayer that has just come in: its name and time ("Maghrib", "5:45 PM"). */
    data class Alert(val name: String, val time: String, val at: Long)

    private val _current = MutableStateFlow<Alert?>(null)
    val current: StateFlow<Alert?> = _current.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var next: Runnable? = null
    private val clear = Runnable { _current.value = null }

    /** (Re)plans the next reminder; nothing when they are off. Main thread. */
    fun schedule(context: Context, repo: Repository, visible: Boolean) {
        next?.let { main.removeCallbacks(it) }
        next = null
        val s = repo.state.value.settings
        if (!visible || s.prayerMode == "off") {
            dismiss()
            return
        }
        val (at, prayer) = nextPrayer(context, repo) ?: return
        val r = Runnable {
            val fmt = android.text.format.DateFormat.getTimeFormat(context)
            _current.value = Alert(prayer.name, PrayerTimes.label(prayer.minute, fmt), at)
            main.removeCallbacks(clear)
            main.postDelayed(clear, SHOW_MS)
            schedule(context, repo, visible = true)
        }
        next = r
        main.postDelayed(r, (at - System.currentTimeMillis()).coerceAtLeast(0))
    }

    /** Screenshot tests: a reminder on screen. */
    @androidx.annotation.VisibleForTesting
    fun showForTest(alert: Alert?) {
        _current.value = alert
    }

    fun dismiss() {
        main.removeCallbacks(clear)
        _current.value = null
    }

    /** Where prayer times are for: the city chosen in Settings (11.3), else the time zone's own. */
    fun place(context: Context, repo: Repository, zone: TimeZone = TimeZone.getDefault()): SunTimes.Place {
        val home = SunTimes.place(context, zone)
        val city = PrayerCities.pick(zone.id, repo.state.value.settings.prayerCity) ?: return home
        return home.copy(city = city.name, lat = city.lat, lon = city.lon, guessed = false)
    }

    /** Today's five prayers where the user is, with the chosen (or local) method. */
    fun today(context: Context, repo: Repository, day: Calendar = Calendar.getInstance()): List<PrayerTimes.Prayer> {
        val s = repo.state.value.settings
        val place = place(context, repo, day.timeZone)
        val method = PrayerTimes.methodFor(s.prayerMethod, day.timeZone)
        val hanafi = when (s.prayerAsr) {
            "hanafi" -> true
            "std" -> false
            else -> PrayerTimes.defaultHanafi(day.timeZone.id)
        }
        // (11.3) Umm al-Qura's timetable has Isha two hours after Maghrib during Ramadan, not an hour and a half.
        val isha = if (method == PrayerTimes.Method.UMM_AL_QURA && inRamadan(day, s.ramadanDates)) PrayerTimes.RAMADAN_ISHA_MINUTES else method.ishaMinutes
        return PrayerTimes.forDay(day, place.lat, place.lon, method, hanafi, isha)
    }

    private fun inRamadan(day: Calendar, moved: Map<String, String>): Boolean = runCatching {
        val span = RamadanCalendar.current(day.timeInMillis, moved, day.timeZone)
        Ramadan.ymd(day.timeInMillis, day.timeZone) in span.first..span.last
    }.getOrDefault(false)

    private fun nextPrayer(context: Context, repo: Repository): Pair<Long, PrayerTimes.Prayer>? {
        val now = System.currentTimeMillis()
        // (11.3) From last night's: far north in summer, its Isha comes after midnight.
        for (offset in -1..1) {
            val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
            for (p in today(context, repo, day)) {
                val at = (day.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, p.minute / 60)
                    set(Calendar.MINUTE, p.minute % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                if (at > now) return at to p
            }
        }
        return null
    }

    private const val SHOW_MS = 2 * 60_000L
}
