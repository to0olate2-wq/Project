package app.falak.player.record

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.falak.player.R
import app.falak.player.remindersAfterRestart
import app.falak.player.data.Notifier
import app.falak.player.repo
import app.falak.player.ui.MainActivity

/**
 * Keeps recordings going in the background (Android needs a notification for that), and stops
 * itself when nothing records and nothing is about to start.
 */
class RecordingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var stopped = false

    /** The device stays awake (and on Wi-Fi) while something records, even with the screen off. */
    private var wake: android.os.PowerManager.WakeLock? = null
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    private fun stayAwake() {
        runCatching {
            val w = wake ?: (getSystemService(POWER_SERVICE) as android.os.PowerManager)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "ThePlayer:recording")
                .apply { setReferenceCounted(false) }
                .also { wake = it }
            // Renewed on every check, so it can't outlive the recorder by much.
            w.acquire(2 * 60_000L)
        }
        runCatching {
            if (wifi == null) {
                @Suppress("DEPRECATION")
                wifi = (applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager)
                    .createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ThePlayer:recording")
                    .apply { setReferenceCounted(false) }
            }
            if (wifi?.isHeld == false) wifi?.acquire()
        }
    }

    private fun letSleep() {
        runCatching { if (wake?.isHeld == true) wake?.release() }
        runCatching { if (wifi?.isHeld == true) wifi?.release() }
    }

    private val tick = object : Runnable {
        override fun run() {
            RecordCenter.tickAsync { busy ->
                handler.post {
                    if (stopped) return@post
                    if (busy) {
                        stayAwake()
                        show()
                        handler.removeCallbacks(this)
                        handler.postDelayed(this, 5_000)
                    } else {
                        finishUp()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RecordCenter.init(this)
        stopped = false
        try {
            val n = notification()
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTE_ID, n)
        } catch (e: Exception) {
            app.falak.player.data.Caught.note("starting a recording", e)
            // Android won't let it run in the background now. (11.3) Said once in a notice, and the alarm tries again in
            // a while (it did every few seconds, and nobody was told).
            RecordCenter.notAllowed()
            tellToOpen(this)
            stopSelf()
            return START_NOT_STICKY
        }
        RecordCenter.allowed()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    /** Android 15+: background work of this kind may run 6 hours a day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        RecordCenter.stopAll("Stopped: Android lets the app record in the background for 6 hours a day")
        finishUp()
    }

    private fun finishUp() {
        stopped = true
        letSleep()
        handler.removeCallbacksAndMessages(null)
        RecordCenter.planAlarm()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        letSleep()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun show() {
        if (!canNotify(this)) return
        runCatching { NotificationManagerCompat.from(this).notify(NOTE_ID, notification()) }
    }

    private fun notification(): Notification {
        channel(this)
        val now = RecordCenter.book.value.recordings.filter { it.state == RecState.RECORDING }
        val first = now.firstOrNull()
        val title = when {
            first == null -> "Getting ready to record"
            now.size == 1 -> "Recording ${first.title}"
            else -> "Recording ${now.size} programmes"
        }
        val text = when {
            first == null -> "The Player"
            now.size == 1 -> first.channelName + "  ·  " + app.falak.player.OfflineCenter.sizeLabel(first.size)
            else -> now.joinToString(" · ") { it.channelName }
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openRecordings(this))
            .build()
    }

    companion object {
        private const val NOTE_ID = 4470
        private const val CHANNEL = "recordings"

        internal fun channel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = context.getSystemService(NotificationManager::class.java)
                if (nm?.getNotificationChannel(CHANNEL) == null) {
                    nm?.createNotificationChannel(
                        NotificationChannel(CHANNEL, "Recordings", NotificationManager.IMPORTANCE_LOW).apply {
                            description = "While a programme is being recorded"
                        },
                    )
                }
            }
        }

        internal fun openRecordings(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(Notifier.EXTRA_OPEN, "RECORDINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, 4470, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun canNotify(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** A recording couldn't start with the app closed: a note to open the app. */
        internal fun tellToOpen(context: Context) {
            if (!canNotify(context)) return
            channel(context)
            // (11.3) The first by time (the list is in the order they were planned).
            val next = RecordCenter.book.value.recordings
                .filter { it.state == RecState.SCHEDULED || it.state == RecState.RECORDING }.minByOrNull { it.start } ?: return
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Open The Player to record ${next.title}")
                .setContentText("Android didn't let the recording start in the background")
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openRecordings(context))
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(4472, n) }
        }
    }
}

/**
 * The alarm for the next recording. Not open to other apps (the device-start receiver below has to
 * be), so nothing else can set the recorder going or put up "Open The Player to record".
 */
class RecordAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RecordCenter.ALARM_ACTION) return
        val app = context.applicationContext
        RecordCenter.init(app)
        try {
            ContextCompat.startForegroundService(app, Intent(app, RecordingService::class.java))
        } catch (e: Exception) {
            RecordCenter.notAllowed()
            RecordingService.tellToOpen(app)
        }
    }
}

/** The device starting (alarms are cleared then), and the app updated. */
class RecordReceiver : BroadcastReceiver() {
    private companion object {
        const val JUST_STARTED_MS = 10 * 60_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        RecordCenter.init(app)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON" -> {
                // (10.1) Android doesn't keep other apps from sending QUICKBOOT_POWERON: it counts only in the
                // first minutes after the device started (BOOT_COMPLETED only the system can send).
                if (intent.action != Intent.ACTION_BOOT_COMPLETED && android.os.SystemClock.elapsedRealtime() > JUST_STARTED_MS) return
                // Android 15 won't start this kind of background work straight from start-up: an alarm in a moment does.
                RecordCenter.planAlarm(soon = RecordCenter.book.value.recordings.any { it.state == RecState.RECORDING })
                StartWithTv.onBoot(app)
                // (11.3) Programme, Suhoor and subscription reminders: their alarms are gone too.
                remindersAfterRestart(app, goAsync())
            }
            // (11.3) One that was recording as the app was updated carries on.
            Intent.ACTION_MY_PACKAGE_REPLACED ->
                RecordCenter.planAlarm(soon = RecordCenter.book.value.recordings.any { it.state == RecState.RECORDING })
        }
    }
}

/**
 * "Open when the TV starts" (TVs, off unless switched on): the app opens when the TV starts, and
 * when it wakes from standby while the app was left open. Android 10+ lets an app open itself
 * only with "Display over other apps" allowed for it.
 */
object StartWithTv {
    @Volatile private var watching = false

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(context)

    /** Settings for "Display over other apps", for this app (or the list, where a TV has no page per app). */
    fun askIntent(context: Context): List<Intent> = listOf(
        Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName)),
        Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
    )

    private fun wanted(context: Context): Boolean =
        context.repo.state.value.settings.startOnBoot && app.falak.player.ui.detectTv(context)

    internal fun onBoot(context: Context) {
        if (wanted(context)) open(context)
    }

    private fun open(context: Context) {
        if (!allowed(context)) return
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
        }
    }

    /** While the app is in memory: the TV waking from standby opens it too (when it isn't on screen already). */
    fun watchWake(context: Context, onScreen: () -> Boolean) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_ON && wanted(app) && !onScreen()) open(app)
            }
        }
        runCatching { ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED) }
    }
}
