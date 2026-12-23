package app.falak.player

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.falak.player.data.AccountStore
import app.falak.player.data.Alerts
import app.falak.player.data.ProgramAlert
import app.falak.player.record.RecordCenter
import app.falak.player.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Programme reminders and alert words, as they happen. While the app is on screen, a card comes
 * up [Alerts.LEAD_MS] before the start with "Watch now" (the lists and the player show it). While
 * it isn't, a notification comes shortly before instead (Android may hold it a few minutes to save
 * battery, unless alarms are allowed). The list of what's coming up is worked out by the library screen ([update]).
 */
object ProgramAlerts {
    private val _current = MutableStateFlow<ProgramAlert?>(null)

    /** The reminder on screen now, if any. */
    val current: StateFlow<ProgramAlert?> = _current.asStateFlow()

    /** Null until the open playlist's lists are here (11.3): not the same as nothing coming up. */
    @Volatile private var upcoming: List<ProgramAlert>? = null

    /** Only for notifications, never a card here (see [Alerts.elsewhere]). */
    private var later: List<ProgramAlert> = emptyList()
    private var wordsKnown = true

    /** The Kids profile is on: nothing of a grown-up's shows while the app is on screen. */
    @Volatile private var quiet = false

    /** Shown (or dismissed) since the app started: each one comes up once. */
    private val shown = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    private val tick = Runnable { check() }
    @Volatile private var visible = false

    /** The alarm is set by one thread, in turn (11.3: a slow one could set it again after it was taken off). */
    private val planner = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "alert-plan").apply { isDaemon = true } }

    /**
     * What's coming up, soonest first (see [Alerts.upcoming]); null while it isn't known yet. [later], [wordsKnown]:
     * see [Alerts.toPlan]. Any thread.
     */
    fun update(
        context: Context,
        list: List<ProgramAlert>?,
        later: List<ProgramAlert> = emptyList(),
        wordsKnown: Boolean = true,
        quiet: Boolean = false,
    ) {
        main.post {
            upcoming = list
            this.later = later
            this.wordsKnown = wordsKnown
            this.quiet = quiet
            if (visible) check()
            plan(context)
        }
    }

    /** Sets the alarm for what is coming (also with the app on screen: it may be closed without a word). */
    private fun plan(context: Context) {
        val app = context.applicationContext
        val coming = upcoming?.filter { it.key !in shown }
        val others = later
        val words = wordsKnown
        planner.execute { runCatching { AlertAlarm.plan(app, coming, others, words) } }
    }

    /** With the app on screen, [a] comes as a card (or not at all, see [quiet]): no notification too. */
    internal fun covers(a: ProgramAlert): Boolean = visible && (quiet || upcoming?.any { it.key == a.key && it.playlistId == a.playlistId } == true)

    /** The app came on screen ([on]) or left it: in-app cards, or notifications planned instead. */
    fun setVisible(context: Context, on: Boolean) {
        visible = on
        if (on) {
            check()
        } else {
            main.removeCallbacks(tick)
            plan(context)
        }
    }

    /** Closes the card (it doesn't come back). */
    fun dismiss() {
        _current.value = null
        check()
    }

    /** Screenshot tests: a reminder on screen. */
    @androidx.annotation.VisibleForTesting
    fun showForTest(alert: ProgramAlert?) {
        _current.value = alert
    }

    private fun check() {
        main.removeCallbacks(tick)
        if (!visible) return
        val now = System.currentTimeMillis()
        val upcoming = upcoming.orEmpty()
        _current.value?.let { cur ->
            // Over, or the reminder was cancelled meanwhile.
            if (now >= cur.start + Alerts.LATE_MS || upcoming.none { it.key == cur.key }) _current.value = null
        }
        if (_current.value == null) {
            val due = upcoming.firstOrNull { it.key !in shown && now >= it.start - Alerts.LEAD_MS && now < it.start + Alerts.LATE_MS }
            if (due != null) {
                shown += due.key
                _current.value = due
            }
        }
        val nextDue = upcoming.asSequence().filter { it.key !in shown && it.start - Alerts.LEAD_MS > now }.map { it.start - Alerts.LEAD_MS }.minOrNull()
        val expiry = _current.value?.let { it.start + Alerts.LATE_MS }
        val at = listOfNotNull(nextDue, expiry).minOrNull() ?: return
        main.postDelayed(tick, (at - now).coerceIn(1_000L, 3_600_000L))
    }
}

/**
 * (11.3) Wakes the app at [at] though the device lies still (Doze), as planned recordings do: on time when alarms are
 * allowed (Android 12+ asks for that), else about then, asked for at [about].
 */
internal fun wakeAt(am: AlarmManager, at: Long, pi: PendingIntent, about: Long = at) {
    val exact = runCatching {
        if (RecordCenter.canWakeOnTime()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            true
        } else {
            false
        }
    }.getOrDefault(false)
    if (!exact) runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, about, pi) }
}

/** (11.3) The device restarted, and Android forgot the alarms: the reminders' are set again. */
internal fun remindersAfterRestart(context: Context, done: BroadcastReceiver.PendingResult) {
    val app = context.applicationContext
    Thread({
        try {
            runCatching { AlertAlarm.restore(app) }
            val repo = (app as? FalakApp)?.repo
            if (repo != null) {
                runCatching { SuhoorAlarm.plan(app, repo) }
                for (p in repo.state.value.playlists) {
                    AccountStore.get(app, p.id)?.let { a -> runCatching { SubscriptionAlarm.plan(app, p.id, p.name, a) } }
                }
            }
        } finally {
            done.finish()
        }
    }, "alerts-restart").start()
}

/**
 * Notifications for reminders while the app is closed: the list is saved, and one alarm wakes the app
 * a few minutes before the next programme (see [wakeAt]).
 */
internal object AlertAlarm {
    private const val FILE = "alerts.json"
    private const val CHANNEL = "reminders"
    private const val WINDOW_MS = 10 * 60_000L

    /** How long before the start, when Android wakes the app on time. */
    private const val AHEAD_MS = 5 * 60_000L

    /** Extras on a notification's tap: play this channel of this playlist. */
    const val EXTRA_PLAYLIST = "alert_playlist"
    const val EXTRA_CHANNEL = "alert_channel"

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(ProgramAlert.serializer())

    /** Notified since the app started: planned again (the app was opened and left), it doesn't come twice. */
    private val told = HashSet<String>()

    /** Plans what's coming, see [Alerts.toPlan]. */
    @Synchronized
    fun plan(context: Context, coming: List<ProgramAlert>?, later: List<ProgramAlert>, wordsKnown: Boolean) {
        val list = Alerts.toPlan(read(context), coming, later, wordsKnown, System.currentTimeMillis())
        val keep = list.filter { it.playlistId + it.key !in told }.take(80)
        write(context, keep)
        schedule(context, keep.firstOrNull()?.start)
    }

    /** The alarm again, for what was planned before (the device restarted). */
    fun restore(context: Context) = plan(context, null, emptyList(), wordsKnown = true)

    /** The alarm went off: notify what's about to start, then wait for the next one. */
    @Synchronized
    fun onAlarm(context: Context) {
        val now = System.currentTimeMillis()
        // (A playlist removed since: its reminders go with it.)
        val playlists = (context.applicationContext as? FalakApp)?.repo?.state?.value?.playlists?.mapTo(HashSet()) { it.id }
        val list = read(context).filter { playlists == null || it.playlistId in playlists }
        val due = list.filter { now >= it.start - WINDOW_MS && now < it.start + Alerts.LATE_MS }
        due.filterNot { ProgramAlerts.covers(it) }.take(4).forEach {
            told += it.playlistId + it.key
            notify(context, it)
        }
        val rest = list.filter { it.start - WINDOW_MS > now }
        write(context, rest)
        schedule(context, rest.firstOrNull()?.start)
    }

    private fun schedule(context: Context, start: Long?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context)
        if (start == null) {
            am.cancel(pi)
            return
        }
        val soonest = System.currentTimeMillis() + 5_000L
        wakeAt(am, maxOf(soonest, start - AHEAD_MS), pi, about = maxOf(soonest, start - WINDOW_MS))
    }

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlertReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun write(context: Context, list: List<ProgramAlert>) {
        val f = File(context.filesDir, FILE)
        if (list.isEmpty()) f.delete() else f.writeText(json.encodeToString(serializer, list))
    }

    private fun read(context: Context): List<ProgramAlert> = try {
        val f = File(context.filesDir, FILE)
        if (f.exists()) json.decodeFromString(serializer, f.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun notify(context: Context, a: ProgramAlert) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = context.getSystemService(NotificationManager::class.java)
                if (nm?.getNotificationChannel(CHANNEL) == null) {
                    nm?.createNotificationChannel(
                        NotificationChannel(CHANNEL, "Programme reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                            description = "Programmes you asked to be reminded of, and your alert words"
                        },
                    )
                }
            }
            val open = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_PLAYLIST, a.playlistId)
                .putExtra(EXTRA_CHANNEL, a.channelId)
            val tap = PendingIntent.getActivity(context, a.key.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(a.start))
            val text = buildString {
                append(a.channelName).append(" · ").append(time)
                if (a.alsoOn > 0) append(" · also on ").append(a.alsoOn).append(if (a.alsoOn == 1) " other channel" else " other channels")
            }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(a.title)
                .setContentText(text)
                .setSubText(if (a.word != null) "Alert: ${a.word}" else "Reminder")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setWhen(a.start)
                .setShowWhen(true)
                .setTimeoutAfter((a.start + Alerts.LATE_MS - System.currentTimeMillis()).coerceAtLeast(60_000L))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(a.key.hashCode(), n)
        } catch (e: SecurityException) {
            // permission withdrawn meanwhile
        } catch (e: Exception) {
            // a reminder is a convenience
        }
    }
}

/** Wakes up for [AlertAlarm] and [SubscriptionAlarm]. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val done = goAsync()
        Thread({
            try {
                // The same receiver rings for Subscription watch (an action of its own).
                if (intent.action == SubscriptionAlarm.ACTION) {
                    SubscriptionAlarm.onAlarm(context.applicationContext, intent)
                } else if (intent.action == SuhoorAlarm.ACTION) {
                    SuhoorAlarm.onAlarm(context.applicationContext, intent)
                } else {
                    AlertAlarm.onAlarm(context.applicationContext)
                }
            } catch (e: Exception) {
                // nothing to do
            } finally {
                done.finish()
            }
        }, "alert-alarm").start()
    }
}
