package app.falak.player.ui

import app.falak.player.data.PlayFrom
import app.falak.player.FreezeWatch
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Rational
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import app.falak.player.PrayerAlerts
import app.falak.player.ProgramAlerts
import app.falak.player.data.done
import app.falak.player.data.ProgramAlert
import app.falak.player.player.TrackMatch
import app.falak.player.player.TrackMemory
import app.falak.player.player.LiveCaptions
import app.falak.player.player.SleepTimer
import app.falak.player.player.SpeechModel
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.text.CueGroup
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import app.falak.player.player.NoPicture
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.DefaultTrackNameProvider
import androidx.media3.ui.PlayerView
import app.falak.player.player.FrameRateMatch
import app.falak.player.player.SubtitleStyle
import app.falak.player.player.CaptionLayout
import app.falak.player.player.CaptionText
import app.falak.player.player.Word
import app.falak.player.data.Settings
import app.falak.player.data.PlayerInfo
import app.falak.player.R
import app.falak.player.player.CaptionSniffer
import app.falak.player.player.Captions
import app.falak.player.player.Engine
import app.falak.player.player.EngineAdvisor
import app.falak.player.player.SniffingExtractorsFactory
import app.falak.player.player.SniffingHlsExtractorFactory
import app.falak.player.player.VlcPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import app.falak.player.data.mine
import app.falak.player.data.Habits
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.Kind
import app.falak.player.data.OpenSubtitles
import app.falak.player.data.SubtitleResult
import app.falak.player.data.Repository
import app.falak.player.data.progressKey
import app.falak.player.repo
import app.falak.player.autoSync

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_INDEX = "index"
        /** The picture-in-picture window's buttons (8.50). */
        private const val PIP_ACTION = "app.falak.player.PIP"
        private const val PIP_DO = "pip_do"
        private const val PIP_TOGGLE = 1
        private const val PIP_NEXT = 2
        private const val PIP_PREVIOUS = 3
        /** The half-time hop's button (8.42). */
        private const val HOP_LABEL = "Back in…"
        /** "Still watching?": seconds to answer before it stops. */
        private const val STILL_ANSWER_S = 60
        private const val SEEK_STEP_MS = 10_000L

        /** After ◀ ▶ on the time bar, OK within this finishes the jump instead of pausing (Media3 waits 1 s). */
        private const val BAR_JUMP_MS = 1_500L
        /** Pictures at once, the main one included (8.33). */
        internal const val MAX_SCREENS = 4
        internal const val LEVEL_BRIGHTNESS = 1
        private const val LEVEL_VOLUME = 2
        private const val ASPECT_FIT = 0
        internal const val ASPECT_ZOOM = 2
        /** The Up next card comes up this long before an episode ends. */
        internal const val UP_NEXT_MS = 20_000L

        /** Added to a show's key (see showKey) for where its credits start, kept with the intros. */
        internal const val OUTRO_KEY = "|outro"
        /** …and the next episode starts after this many seconds. */
        internal const val COUNTDOWN_S = 10
        /** A forward jump that starts this early in an episode can be the intro being skipped. */
        private const val INTRO_WINDOW_MS = 6 * 60_000L
        /** "S01E02", "S1 E2", "Season 1", "Episode 2", "1x02" and everything after it. */
        internal val EPISODE_MARK = Regex("(?i)\\s*[-–|:·]?\\s*(\\bS\\d{1,2}\\s*[ .x-]?\\s*E\\d{1,3}\\b|\\bseason\\s*\\d+|\\bepisode\\s*\\d+|\\b\\d{1,2}x\\d{2,3}\\b).*$")

        /** Automatic mode: items ExoPlayer couldn't open this session; they go straight to VLC. */
        private val needsVlc = HashSet<String>()
        /** Sound for this long with a picture never drawn = no picture (8.52: was 6 s). */
        private const val NO_PICTURE_MS = 4_000L
        /** TV glass (8.55): the tint and hairline at rest and under the remote (ARGB). */
        internal const val GLASS_REST = 0x1AFFFFFF
        internal const val GLASS_REST_EDGE = 0x38FFFFFF
        internal const val GLASS_LIT = 0x42FFFFFF
        internal val GLASS_LIT_EDGE = 0xCCFFFFFF.toInt()
        /** Phones: the least room the name keeps beside the top buttons before it goes under them. */
        const val TITLE_ROOM_DP = 140

        /** Player picked in the player for this session (overrides Settings until the app restarts). */
        private var sessionEngine: Engine? = null
    }

    // Code moved to other Player*.kt files can't read `::view.isInitialized` of this class; these can.
    internal val dualHintReady: Boolean get() = ::dualHint.isInitialized
    internal val liveBarReady: Boolean get() = ::liveBar.isInitialized
    internal val liveButtonReady: Boolean get() = ::liveButton.isInitialized
    internal val recordButtonReady: Boolean get() = ::recordButton.isInitialized
    internal val seekViewReady: Boolean get() = ::seekView.isInitialized
    internal val autoCapsViewReady: Boolean get() = ::autoCapsView.isInitialized
    internal val clockPillReady: Boolean get() = ::clockPill.isInitialized
    internal val drawerReady: Boolean get() = ::drawer.isInitialized
    internal val engineButtonReady: Boolean get() = ::engineButton.isInitialized
    internal val favButtonReady: Boolean get() = ::favButton.isInitialized
    internal val handoffButtonReady: Boolean get() = ::handoffButton.isInitialized
    internal val pausePillReady: Boolean get() = ::pausePill.isInitialized
    internal val playerViewReady: Boolean get() = ::playerView.isInitialized
    internal val sleepButtonReady: Boolean get() = ::sleepButton.isInitialized
    internal val speedButtonReady: Boolean get() = ::speedButton.isInitialized
    internal val titleViewReady: Boolean get() = ::titleView.isInitialized
    internal val messageViewReady: Boolean get() = ::messageView.isInitialized
    internal val topBarReady: Boolean get() = ::topBar.isInitialized

    internal lateinit var playerView: PlayerView
    internal lateinit var bannerView: TextView
    internal lateinit var messageView: TextView
    internal lateinit var seekView: TextView
    internal lateinit var aspectButton: TextView

    /** Audio and subtitles in one button (one panel with both lists). */
    internal lateinit var tracksButton: TextView
    // (8.71, the new player the owner OK'd) Subtitles and audio as two buttons, a film's start over, a series'
    // episodes and next one, a TV's Pause button with its word, the clock with "ends at", the name and what's on at
    // the bottom left, and one see-through panel on the right for every list.
    internal lateinit var subsButton: TextView
    internal lateinit var audioButton: TextView
    internal lateinit var restartButton: TextView
    internal lateinit var episodesButton: TextView
    internal lateinit var nextButton: TextView
    internal lateinit var pausePill: TextView
    internal lateinit var clockPill: TextView
    internal lateinit var kickerView: TextView
    internal lateinit var subLineView: TextView
    internal lateinit var badgesRow: LinearLayout
    internal lateinit var infoBlock: LinearLayout
    internal lateinit var drawer: PlayerDrawer
    internal var timesBox: View? = null
    internal lateinit var toolbar: FrameLayout
    internal lateinit var browseButton: TextView
    internal lateinit var engineButton: TextView
    internal lateinit var speedButton: TextView
    internal lateinit var sleepButton: TextView

    /** The star before the name at the top of the controls: Favorites. */
    internal lateinit var favButton: TextView
    internal lateinit var homeButton: TextView
    internal lateinit var searchButton: TextView
    /** Half-time hop (8.42): "Back in 15", then the time left; live channels only. */
    internal lateinit var hopButton: TextView
    /** Hand-off (8.42): "On TV" on a phone, "On phone" on a TV, when a linked device is near. */
    internal lateinit var handoffButton: TextView
    // 8.28: the screen lock (phones), Chromecast (phones).
    internal lateinit var lockButton: TextView
    internal lateinit var castButton: TextView
    private var locked = false
    private var lockShield: FrameLayout? = null
    private var unlockPill: TextView? = null
    private val hideUnlockPill = object : Runnable {
        override fun run() {
            unlockPill?.visibility = View.GONE
        }
    }
    internal var cast: com.google.android.gms.cast.framework.CastContext? = null
    /** The item this phone itself last started (casting can move on without it). */
    internal var playingHere = -1
    /** The Chromecast playing what this player had ("Living room TV"), or null. */
    internal var castingTo: String? = null
    internal val castListener = object : com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession> {
        override fun onSessionStarting(session: com.google.android.gms.cast.framework.CastSession) {}
        override fun onSessionStarted(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {
            castNow()
        }
        override fun onSessionStartFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) = toast("Couldn't connect to the Chromecast")
        override fun onSessionEnding(session: com.google.android.gms.cast.framework.CastSession) {}
        override fun onSessionEnded(session: com.google.android.gms.cast.framework.CastSession, error: Int) = castEnded()
        override fun onSessionResuming(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {}
        override fun onSessionResumed(session: com.google.android.gms.cast.framework.CastSession, wasSuspended: Boolean) = markCasting(session)
        override fun onSessionResumeFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) {}
        override fun onSessionSuspended(session: com.google.android.gms.cast.framework.CastSession, reason: Int) {}
    }
    /** Frames the picture dropped since this item started (Stream info). */
    private var droppedFrames = 0
    private val statsListener = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            this@PlayerActivity.droppedFrames += droppedFrames
        }
    }

    /** The top of the controls: ☆, what's playing (and what's on now); phones also the setting icons. */
    internal lateinit var topBar: LinearLayout
    internal lateinit var titleView: TextView
    internal lateinit var browserView: ComposeView
    internal lateinit var root: FrameLayout

    /** The Menu (Home, Films, Series, Settings…) is over the picture. */
    internal var menuOpen by mutableStateOf(false)

    /** Digits typed on the remote ("12" → channel 12), shown top-right until they are used. */
    internal val typed = StringBuilder()
    internal lateinit var numberView: TextView
    internal val commitTyped = Runnable { useTypedNumber() }

    /** The channel watched before this one (list and position), for the remote's "last channel". */
    internal var previous: Pair<List<Channel>, Int>? = null

    /** A channel that wouldn't play, and the copies of it already tried (see [tryBackup]). */
    internal var backupOf: String? = null
    internal val backupTried = HashSet<String>()

    // In-player channel & group browser
    internal var browserOpen by mutableStateOf(false)
    /** The list of groups is showing beside the channels. */
    internal var browserShowGroups by mutableStateOf(false)
    internal var browserGroups by mutableStateOf<Map<String, List<Channel>>>(emptyMap())
    private var currentChannelId by mutableStateOf<String?>(null)
    /** The key that opened/closed the browser: its release must not reach the newly shown views. */
    private var swallowUpKey = KeyEvent.KEYCODE_UNKNOWN
    internal val hideBrowserView = Runnable { if (!browserOpen && !menuOpen && !styleOpen) browserView.visibility = View.GONE }
    internal val trackNames by lazy { DefaultTrackNameProvider(resources) }
    internal var autoSubtitlesDone = false
    internal var bannerFor: Channel? = null
    internal var currentItem: MediaItem? = null
    internal var currentDataSource: DataSource.Factory? = null
    internal var currentExtractors: ExtractorsFactory? = null

    // Two engines behind the same Player interface: ExoPlayer, or VLC through VlcPlayer.
    internal var exo: ExoPlayer? = null
    internal var vlc: VlcPlayer? = null

    /**
     * Lets the rest of the phone or TV control the player: earbud and headset buttons, Bluetooth in
     * the car, Assistant, and the play/pause and next/previous buttons of the picture-in-picture window.
     */
    internal var session: androidx.media3.session.MediaSession? = null

    /** Auto frame rate: TVs only (Settings → Picture & playback → Match frame rate). */
    private val frameMatch by lazy { FrameRateMatch(this) }
    internal val isTvDevice by lazy { detectTv(this) }
    internal val player: Player? get() = exo ?: vlc
    internal var engine = Engine.EXO
    internal var vlcLayout: VLCVideoLayout? = null
    /** Watches the captions of the current item (see Captions.kt). */
    internal var sniffer = CaptionSniffer { onCaptionsChanged() }
    /** Teletext asked for from the CC menu: pick a VLC subtitle track once VLC lists them. */
    internal var wantVlcSubtitles = false

    internal var queue: List<Channel> = emptyList()
    internal var index = 0
    internal var retried = false
    internal var resumePositionMs = C.TIME_UNSET
    internal var inPip = false
    internal var currentUrl = ""
    internal var aspect = 0

    /** Phones: a finger sliding up or down sets [LEVEL_BRIGHTNESS] or [LEVEL_VOLUME] (0: neither). */
    internal var levelSwipe = 0
    internal var levelValue = 0f
    private var pinching = false
    private var pinchScale = 1f
    internal lateinit var levelView: LinearLayout
    internal lateinit var levelLabel: TextView
    internal lateinit var levelBar: android.widget.ProgressBar
    internal val hideLevel = Runnable { levelView.visibility = View.GONE }

    internal val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_FILL,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
    )
    internal val aspectNames = arrayOf("Fit", "Fill", "Zoom")

    internal val handler = Handler(Looper.getMainLooper())

    // While a channel or film is opening (8.22; the owner: "something that the channel is loading,
    // either channel logo or something else, instead of black"): its logo and name over the dark
    // picture, with three dots taking turns, until the picture is there. See buildLoadingView.
    internal var loadingView: LinearLayout? = null
    internal lateinit var loadingLogo: android.widget.ImageView
    internal lateinit var loadingName: TextView
    internal var loadingDots: List<View> = emptyList()
    private var loadingStep = 0
    internal var loadingLogoFor: String? = null
    internal var loadingLogoJob: coil.request.Disposable? = null
    internal val loadingTick = object : Runnable {
        override fun run() {
            val lit = loadingStep++ % (loadingDots.size + 1)
            loadingDots.forEachIndexed { i, dot -> dot.alpha = if (i == lit) 1f else 0.28f }
            handler.postDelayed(this, 320)
        }
    }
    internal val hideBanner = Runnable { bannerView.visibility = View.GONE }
    private val timeFormat by lazy { android.text.format.DateFormat.getTimeFormat(this) }

    // ---- two channels at once ----

    /**
     * The other pictures while several screens are on (8.33: up to four; empty: one picture, as
     * usual). The main player is picture 0; these are 1, 2, 3.
     */
    internal val panes = ArrayList<DualPane>()

    /** The second picture: set while two or more screens are on (the many `dual != null` checks). */
    internal val dual: DualPane? get() = panes.firstOrNull()

    /** The picture heard and steered: 0 = the main one, 1..3 = [panes]. */
    internal var heard = 0

    internal val heardPane: DualPane? get() = if (heard > 0) panes.getOrNull(heard - 1) else null

    /** The channel list is open to pick a channel for a new screen. */
    internal var pickingSecond = false

    /** Where each picture is (left, top, right, bottom), main first, for taps. */
    internal val rects = Array(MAX_SCREENS) { IntArray(4) }
    internal lateinit var twoButton: TextView
    internal lateinit var dualFrame: View
    internal val dualLabels = ArrayList<TextView>()
    internal lateinit var dualHint: TextView
    internal var addScreenButton: View? = null
    internal lateinit var dualBar: LinearLayout
    internal lateinit var touchLayer: View
    internal val hideDualHint = Runnable { if (::dualHint.isInitialized) dualHint.visibility = View.GONE }

    /** The channel the list opens on when it isn't the main picture's (two-screen mode). */
    internal var browserFocusId by mutableStateOf<String?>(null)

    // ---- start over ----

    /** A show already under way on a channel with replay: offered from its start for a few seconds. */
    internal var startOverOffer by mutableStateOf<Pair<Channel, app.falak.player.data.Program>?>(null)

    /** The live list and place to go back to from a replay started with "From the start". */
    internal var liveBeforeStartOver: Pair<List<Channel>, Int>? = null
    internal val hideStartOver = Runnable { startOverOffer = null }
    internal lateinit var liveButton: TextView

    /** Pause & rewind live TV: the buffer as a bar where the seek bar is for films. */
    internal lateinit var liveBar: LiveTimeline
    /** Live TV: record this channel (or stop recording it). */
    internal lateinit var recordButton: TextView

    /** Pause & rewind live TV: the buffer the live channel plays from (null: it plays directly). */
    internal var shift: app.falak.player.record.Timeshift? = null

    /** Live channels that wouldn't play through the buffer this time: they play directly. */
    internal val noShift = HashSet<String>()

    /** "A recording uses a connection" said once. */
    internal var recordHintShown = false
    internal val shiftTick = object : Runnable {
        override fun run() {
            // The provider refused the buffer's connection: the channel plays directly, at once.
            val t = shift
            val ch = queue.getOrNull(index)
            if (t != null && t.failed && ch != null) {
                FreezeWatch.note("buffer couldn't start: " + t.capture.problem)
                noShift += ch.id
                releaseShift()
                playCurrent(showInfo = false)
                return
            }
            // (8.50) Its own subtitles or languages would be lost through the buffer (the owner: "this
            // channel has subtitles"): it plays directly, with all of them; pausing live isn't offered.
            if (t != null && t.capture.extras && ch != null) {
                FreezeWatch.note("buffer left out: the channel has its own subtitles or languages")
                noShift += ch.id
                releaseShift()
                playCurrent(showInfo = false)
                return
            }
            updateShiftViews()
            if (shift != null) handler.postDelayed(this, 500)
        }
    }

    // ---- Listen mode (phones): the sound carries on in the background ----

    /** The sound is with ListenService while this player is off screen. */
    private var listening = false

    /** Handing the stream to another app: not a reason to listen on. */
    private var handingOff = false

    // ---- Auto captions: English speech made into captions on this device ----

    /** The speech engine (made when a channel with auto captions plays; let go when the player stops). */
    internal var liveCaptions: LiveCaptions? = null

    /** The ExoPlayer was built hearing the sound for auto captions. */
    internal var exoCaptions = false

    /** ... and with the head start that shows each word as it's said ("In time with the speech"). */
    internal var exoSynced = false

    /** Auto captions are running for what's playing. */
    internal var autoCapsOn = false

    /** A channel waiting for the speech model to arrive before its auto captions start. */
    internal var autoCapsPending: String? = null
    internal lateinit var autoCapsView: androidx.media3.ui.SubtitleView

    /**
     * What auto captions say now, all of it ([renderAutoCaption] shows the words heard by now and
     * fits them to the lines chosen); null: nothing.
     */
    internal var autoCapsWords: List<Word>? = null
    internal val clearAutoCaps = Runnable {
        autoCapsWords = null
        renderAutoCaption()
    }

    /** The next word is due: show it. */
    internal val nextAutoCaption = Runnable { renderAutoCaption() }

    /** How late words come out of the speech engine, smoothed (ms; null: not measured yet). */
    internal var autoCapsLateMs: Double? = null

    /** Measures auto captions' lines as they'll be drawn (the size and typeface of the captions). */
    internal val capsPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /** How wide a line of auto captions may be, in pixels (0: not known yet). */
    internal var capsLineWidth = 0f
    private val refitCaptions = Runnable { fitCaptions() }

    /** The stream's own captions have words on screen. */
    internal var streamCuesShowing = false

    /** The caption style panel is over the picture. */
    internal var styleOpen by mutableStateOf(false)

    /** Auto captions' place and lines are in the panel. */
    internal var styleAuto by mutableStateOf(false)

    /** A line under the panel's title (null: none). */
    internal var styleNote by mutableStateOf<String?>(null)

    // ---- audio and subtitle choices remembered per channel, film or series ----
    internal val trackMemory by lazy { TrackMemory(this) }
    internal var audioMemoryDone = false
    internal var textMemoryDone = false
    private var alertJob: kotlinx.coroutines.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NoPicture.init(this)
        // The mini player (and Listen mode) let go of their stream before this one connects.
        MiniPlayerState.close()
        app.falak.player.ListenService.handBack("")
        // A sleep timer that ran out while nothing was playing is over.
        if (SleepTimer.due(android.os.SystemClock.elapsedRealtime())) SleepTimer.cancel()
        queue = repo.playQueue
        // Android closed the app while the player was in the background: back to what was playing.
        val restored = if (queue.isEmpty()) PlayerRestore.read(savedInstanceState) else null
        if (restored != null) {
            queue = restored.queue
            repo.playQueue = restored.queue
            repo.currentPlaylist = restored.playlistId?.let { id -> repo.state.value.playlists.firstOrNull { it.id == id } }
            repo.currentSeries = restored.series
            if (restored.positionMs > 0) resumePositionMs = restored.positionMs
        }
        if (queue.isEmpty()) {
            finish()
            return
        }
        index = restored?.index ?: intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, queue.lastIndex)
        // Kids screen time used up, or bedtime: nothing plays (the main screen says why).
        if (repo.kidsActive) {
            app.falak.player.data.KidsClock.state(this, repo.state.value.settings).block?.let {
                app.falak.player.data.KidsClock.stop(it)
                finish()
                return
            }
        }
        tvLayout = when (repo.state.value.settings.layout) {
            "tv" -> true
            "phone" -> false
            else -> detectTv(this)
        }

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            // VLC draws underneath this view, so nothing here may paint the background.
            setShutterBackgroundColor(Color.TRANSPARENT)
            setBackgroundColor(Color.TRANSPARENT)
            keepScreenOn = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            controllerShowTimeoutMs = 3500
            setShowNextButton(true)
            setShowPreviousButton(true)
            // Our CC button lists only captions that really carry text; the built-in one would list them all.
            setShowSubtitleButton(false)
        }
        aspect = repo.state.value.settings.aspect.coerceIn(0, 2)
        playerView.resizeMode = resizeModes[aspect]
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        buildLoadingView()
        // Auto captions take the very space of the stream's own: the same box as the picture
        // (letterboxed or pillarboxed with it), just above the stream's captions, under the controls.
        autoCapsView = androidx.media3.ui.SubtitleView(this)
        val streamCaptions = playerView.subtitleView
        val pictureBox = streamCaptions?.parent as? ViewGroup
        if (streamCaptions != null && pictureBox != null) {
            pictureBox.addView(
                autoCapsView,
                pictureBox.indexOfChild(streamCaptions) + 1,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        } else {
            (playerView.overlayFrameLayout ?: root).addView(
                autoCapsView,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
        // Whenever the picture's box moves or changes size (turning the phone, Fit/Fill/Zoom, the
        // channel list beside it), both kinds of captions are fitted to it again.
        (autoCapsView.parent as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            handler.removeCallbacks(refitCaptions)
            handler.post(refitCaptions)
        }
        applySubtitleStyle()
        lifecycleScope.launch { SpeechModel.state.collect { onSpeechModel(it) } }
        lifecycleScope.launch { app.falak.player.record.RecordCenter.book.collect { if (::recordButton.isInitialized) updateRecordButton() } }

        bannerView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setLineSpacing(0f, 1.2f)
            // Falak glass: night→violet gradient with a thin light edge
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xE6111010.toInt())
                setStroke(dp(1), 0x26FFFFFF)
            }
            typeface = ResourcesCompat.getFont(this@PlayerActivity, R.font.inter_medium)
            setPadding(dp(20), dp(14), dp(22), dp(14))
            visibility = View.GONE
        }
        root.addView(
            bannerView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
                .apply { setMargins(dp(24), dp(24), dp(24), dp(24)) },
        )

        messageView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xCC000000.toInt())
            }
            setPadding(dp(20), dp(14), dp(20), dp(14))
            visibility = View.GONE
        }
        root.addView(
            messageView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )

        // Channel number being typed on the remote, top right like a TV.
        numberView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setLineSpacing(0f, 1.1f)
            gravity = Gravity.END
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xE6111010.toInt())
                setStroke(dp(1), 0x26FFFFFF)
            }
            typeface = ResourcesCompat.getFont(this@PlayerActivity, R.font.inter_medium)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            visibility = View.GONE
        }
        root.addView(
            numberView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
                .apply { setMargins(dp(24), dp(24), dp(24), dp(24)) },
        )

        // The buttons used while watching, with their names: one tidy row on the bottom line of the
        // screen, under the seek bar, shown and hidden together with the player controls. The ones
        // set once (Picture size, Sleep, Player) are icons: phones at the top right, TV at the end of
        // the row (the one the remote is on shows its name). Every button is on screen, none under
        // a More. (8.10: Menu went, Back does the same; Rotation went, the phone's own setting does it.)
        browseButton = pill("Channels", R.drawable.ic_pl_channels) { openBrowser() }
        // Live TV: a second channel beside this one.
        twoButton = pill("Two screens", R.drawable.ic_pl_two) { startPickingSecond() }.apply { visibility = View.GONE }
        // Watching a show from its start: back to the live channel.
        // (Or, paused or rewound on a live channel: back to what's on now.)
        liveButton = pill("Back to live", R.drawable.ic_pl_live) {
            if (liveBeforeStartOver != null) backToLive() else shiftToLive()
        }.apply { visibility = View.GONE }
        recordButton = pill("Record", R.drawable.ic_pl_record) { showRecordDialog() }.apply { visibility = View.GONE }
        // Add what's playing to Favorites without leaving the player: the star before its name.
        favButton = pill("", R.drawable.ic_pl_star_outline) { queue.getOrNull(index)?.let { toggleFavorite(it) } }
            .apply { visibility = View.GONE }
        // Straight to the app's Home from anything playing (8.27, the owner asked): phones only (8.28:
        // the owner had it taken off the TV, where Back does it).
        homeButton = pill("", R.drawable.ic_pl_home) { goHome() }.apply {
            tag = "Home"
            contentDescription = "Home"
        }
        // The search of everything from the player (8.49, the owner asked; phones and TV): like Home, a
        // live channel carries on in the mini player and a film or episode keeps its place.
        searchButton = pill("", R.drawable.ic_nav_search) { goHome("SEARCH") }.apply {
            tag = "Search"
            contentDescription = "Search"
        }
        // Phones (8.28): lock the screen while watching (a pocket, a child's hands), and Chromecast.
        lockButton = pill("", R.drawable.ic_pl_lock) { lockScreen() }.apply {
            tag = "Lock the screen"
            contentDescription = "Lock the screen"
        }
        if (!tvLayout) cast = app.falak.player.cast.Cast.context(this)
        castButton = pill("", R.drawable.ic_pl_cast) { castClicked() }.apply {
            tag = "Cast"
            contentDescription = "Cast to a Chromecast"
            visibility = if (cast != null) View.VISIBLE else View.GONE
        }
        tracksButton = pill("Audio and subtitles", R.drawable.ic_pl_subtitles) { showTracksPanel() }.apply { visibility = View.GONE }
        // 8.42: zap away and be brought back (a break in a match), and play this on the other device.
        hopButton = pill(HOP_LABEL, R.drawable.ic_pl_hop) { hopClicked() }.apply { visibility = View.GONE }
        handoffButton = pill(if (tvLayout) "On phone" else "On TV", if (tvLayout) R.drawable.ic_pl_phone else R.drawable.ic_pl_tv) { handoffClicked() }
            .apply { visibility = View.GONE }
        aspectButton = pill("Picture size  ·  " + aspectNames[aspect], R.drawable.ic_pl_fit) { showAspectDrawer() }
        engineButton = pill("Player", R.drawable.ic_pl_player) { showEngineDialog() }
        // Films and episodes only (live TV always plays at normal speed).
        speedButton = pill(speedLabel(speed), R.drawable.ic_pl_speed) { showSpeedDialog() }.apply { visibility = View.GONE }
        // Stop after a while, or at the end of what's on (the sound fades out over the last minute).
        sleepButton = pill(SleepTimer.buttonLabel(android.os.SystemClock.elapsedRealtime()), R.drawable.ic_pl_sleep) { showSleepDialog() }
        subsButton = pill("Subtitles", R.drawable.ic_pl_subtitles) { showTracksDrawer(C.TRACK_TYPE_TEXT) }.apply { visibility = View.GONE }
        audioButton = pill("Audio", R.drawable.ic_pl_audio) { showTracksDrawer(C.TRACK_TYPE_AUDIO) }.apply { visibility = View.GONE }
        restartButton = pill("From the start", R.drawable.ic_pl_restart) { player?.seekTo(0) }.apply { visibility = View.GONE }
        episodesButton = pill("Episodes", R.drawable.ic_pl_episodes) { openBrowser() }.apply { visibility = View.GONE }
        nextButton = pill("Next episode", R.drawable.exo_styled_controls_next) { zap(1) }.apply { visibility = View.GONE }
        pausePill = pill("Pause", R.drawable.exo_styled_controls_pause) { player?.let { androidx.media3.common.util.Util.handlePlayPauseButtonAction(it) } }
        applyIconLabels()
        // (8.71, the owner OK'd the pictures) Two groups on one line under the seek bar: what to do with what's
        // playing on the left (a TV's Pause button with its word first), the tools on the right. Each button is a
        // see-through circle of its own; the one the remote is on lights up. Too narrow: the line scrolls sideways.
        fun group(list: List<TextView>) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipToPadding = false
            clipChildren = false
            for (b in list) {
                b.background = glassBackground(oval = false, rest = true)
                addView(b, pillParams())
            }
        }
        val left = group((if (tvLayout) listOf(pausePill) else emptyList()) + leftGroup())
        val right = group(rightGroup())
        if (tvLayout) {
            // The Pause button: a pill with its word, white under the remote.
            pausePill.setPadding(dp(18), 0, dp(22), 0)
            pausePill.compoundDrawablePadding = dp(10)
            pausePill.text = "Pause"
            (pausePill.layoutParams as? LinearLayout.LayoutParams)?.marginEnd = dp(14)
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipToPadding = false
            clipChildren = false
            val side = dp(if (tvLayout) 40 else 8)
            setPadding(side, 0, side, 0)
            addView(left, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(android.widget.Space(this@PlayerActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(right, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(24) })
        }
        // A button shown or hidden (subtitles found, a film's speed): do the labels still fit?
        buttons.addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) v.post { fitPills() } }
        val scroller = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
            addView(buttons, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        toolbar = FrameLayout(this).apply {
            addView(scroller, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) post { fitPills() } }
        }
        buildInfoBlock()
        drawer = PlayerDrawer(this, tvLayout).also { d ->
            root.addView(d.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            d.onClosed = {
                playerView.controllerShowTimeoutMs = 3500
                if (playerView.isControllerFullyVisible || !tvLayout) playerView.showController()
            }
        }
        topBar = buildTopBar()
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_controller)?.let { styleControls(it) }
        attachToolbar()
        applyRotation()
        // Seek bar: 10 seconds per press of the remote (Media3's default is 1/20 of the film).
        playerView.findViewById<androidx.media3.ui.DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
            setKeyTimeIncrement(SEEK_STEP_MS)
            setScrubberColor(Color.WHITE)
            // A soft band shows when the remote is on the seek bar (the dot also grows).
            background = android.graphics.drawable.StateListDrawable().apply {
                val band = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0x2EFFFFFF)
                }
                addState(intArrayOf(android.R.attr.state_focused), android.graphics.drawable.InsetDrawable(band, dp(8), dp(6), dp(8), dp(6)))
                addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            }
        }
        updateTimeViews()

        // "+30s · 12:30 / 1:45:00" while seeking with the remote or by double-tapping.
        seekView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            typeface = ResourcesCompat.getFont(this@PlayerActivity, R.font.inter_semibold)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xD9111010.toInt())
            }
            setPadding(dp(26), dp(14), dp(26), dp(14))
            visibility = View.GONE
        }
        root.addView(
            seekView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        // Phones: the brightness or volume while a finger slides up or down, and the picture's shape after a pinch.
        levelLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            gravity = Gravity.CENTER
            typeface = ResourcesCompat.getFont(this@PlayerActivity, R.font.inter_semibold)
        }
        levelBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(accentInt)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x40FFFFFF)
        }
        levelView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xD9111010.toInt())
            }
            setPadding(dp(24), dp(12), dp(24), dp(14))
            visibility = View.GONE
            addView(levelLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(levelBar, LinearLayout.LayoutParams(dp(170), dp(6)).apply { topMargin = dp(10) })
        }
        root.addView(
            levelView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        createDualViews()

        // Touch: double-tap the left or right side to jump 10 s (films and episodes); single tap shows the controls.
        val gestures = android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: android.view.MotionEvent): Boolean {
                    swipeStart = -1L
                    levelSwipe = 0
                    return true
                }

                // Sliding a finger sideways across the picture scrubs precisely: one screen width ≈ 3 minutes.
                // Phones: up or down on the left half sets the brightness, on the right half the volume.
                override fun onScroll(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                    val start = e1 ?: return false
                    if (pinching) return true
                    val dx = e2.x - start.x
                    val dy = e2.y - start.y
                    if (levelSwipe == 0 && swipeStart < 0 && canLevelSwipe(start) &&
                        kotlin.math.abs(dy) > kotlin.math.abs(dx) && kotlin.math.abs(dy) > dp(24)
                    ) {
                        beginLevel(if (start.x < playerView.width / 2f) LEVEL_BRIGHTNESS else LEVEL_VOLUME)
                    }
                    if (levelSwipe != 0) {
                        // Up raises it; most of the screen's height goes from nothing to full.
                        changeLevel(distanceY / (playerView.height.coerceAtLeast(1) * 0.8f))
                        return true
                    }
                    if (!canSeek() || kotlin.math.abs(dx) < kotlin.math.abs(dy) || kotlin.math.abs(dx) < dp(24)) return false
                    val p = player ?: return false
                    if (swipeStart < 0) swipeStart = pendingSeek ?: p.currentPosition
                    val offset = (dx / playerView.width.coerceAtLeast(1) * 180_000f).toLong()
                    showSeekTarget(swipeStart, swipeStart + offset, commitDelayMs = -1)
                    return true
                }

                override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                    if (pinching) return true
                    if (canSeek()) return false // wait: it may be the first tap of a double tap
                    toggleControls()
                    return true
                }

                override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                    if (pinching) return true
                    if (canSeek()) toggleControls()
                    return true
                }

                override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                    if (pinching || !canSeek()) return false
                    val w = playerView.width.coerceAtLeast(1)
                    when {
                        e.x < w / 3f -> seekBy(-SEEK_STEP_MS)
                        e.x > w * 2 / 3f -> seekBy(SEEK_STEP_MS)
                        else -> toggleControls()
                    }
                    return true
                }
            },
        )
        // Phones: pinch out to fill the screen (the edges are cut), pinch in to see the whole picture.
        val pinch = android.view.ScaleGestureDetector(
            this,
            object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: android.view.ScaleGestureDetector): Boolean {
                    if (isTvDevice || inPip || dual != null || browserOpen) return false
                    pinching = true
                    pinchScale = 1f
                    return true
                }

                override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                    pinchScale *= detector.scaleFactor
                    return true
                }

                override fun onScaleEnd(detector: android.view.ScaleGestureDetector) {
                    val want = when {
                        pinchScale > 1.12f -> ASPECT_ZOOM
                        pinchScale < 0.9f -> ASPECT_FIT
                        else -> -1
                    }
                    if (want >= 0) setAspect(want, byPinch = true)
                }
            },
        )
        playerView.setOnTouchListener { _, e ->
            // A new touch: whatever the last one was is over.
            if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) pinching = false
            pinch.onTouchEvent(e)
            gestures.onTouchEvent(e)
            if ((e.actionMasked == android.view.MotionEvent.ACTION_UP || e.actionMasked == android.view.MotionEvent.ACTION_CANCEL) && swipeStart >= 0) {
                swipeStart = -1L
                handler.removeCallbacks(commitSeek)
                handler.post(commitSeek)
            }
            true
        }

        // "Skip intro" and "Up next" in the corner: drawn over the picture, never taking the remote's
        // focus (the player handles OK and Back for them).
        extrasView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            setContent {
                val app by repo.state.collectAsState()
                FalakTheme(dark = true, layout = app.settings.layout, accent = app.settings.accent) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                        SkipIntroButton(skipIntroShown && upNext == null, skipLabel) { skipIntro() }
                        val offer = startOverOffer
                        StartOverButton(
                            visible = offer != null && dual == null,
                            title = offer?.second?.title.orEmpty(),
                            minutes = offer?.let { ((System.currentTimeMillis() - it.second.start) / 60_000L).toInt() } ?: 0,
                        ) { startOver() }
                        UpNextCard(upNext, upNextLabel, upNextSecs, onPlay = { playUpNext() }, onHide = { dismissUpNext() })
                        val prayer by PrayerAlerts.current.collectAsState()
                        PrayerBanner(prayer, paused = prayerPaused) { endPrayerPause(resume = false) }
                        // A programme reminder (not for the channel already on screen).
                        val alert by ProgramAlerts.current.collectAsState()
                        ProgramAlertCard(
                            alert?.takeIf { it.channelId != currentChannelId },
                            keysHint = true,
                            onWatch = { watchAlert(it) },
                            onDismiss = { ProgramAlerts.dismiss() },
                        )
                        // Paused for a while: the ambient screen, over everything.
                        if (ambientOn) AmbientScreen(ambientSlides, paused = queue.getOrNull(index)?.name) { hideAmbient() }
                    }
                }
            }
        }
        root.addView(extrasView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        browserView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            visibility = View.GONE
            setContent {
                val app by repo.state.collectAsState()
                val epg by repo.epg.collectAsState()
                val favorites = remember(app.favorites) {
                    repo.currentPlaylist?.let { app.favorites[app.mine(it.id)] }.orEmpty().toHashSet()
                }
                // Over the picture the channel list is always dark, whatever the time of day.
                FalakTheme(dark = true, layout = app.settings.layout, accent = app.settings.accent) {
                    ChannelBrowser(
                        open = browserOpen,
                        showGroups = browserShowGroups,
                        groups = browserGroups,
                        startIn = browserStart,
                        currentId = browserFocusId ?: currentChannelId,
                        epg = epg,
                        favorites = favorites,
                        canFavorite = { canFavorite(it) },
                        onFavorite = { toggleFavorite(it) },
                        onShowGroups = { setBrowserGroups(it) },
                        onPick = { list, ch -> pickFromBrowser(list, ch) },
                        onClose = { closeBrowser() },
                    )
                    // Drawn above the channel list (only one of them is open at a time).
                    PlayerMenu(
                        open = menuOpen,
                        nowPlaying = queue.getOrNull(index)?.name,
                        places = menuPlaces(),
                        onPick = { leaveTo(it) },
                        onClose = { closeMenu() },
                    )
                    CaptionStylePanel(
                        open = styleOpen,
                        settings = app.settings,
                        autoCaptions = styleAuto,
                        note = styleNote,
                        onChange = { changeCaptionStyle(it) },
                        onClose = { closeCaptionStyle() },
                        onSetting = { leaveTo(it.encode()) },
                    )
                }
            }
        }
        root.addView(browserView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(root)
        // Back: from a show watched from its start, to live; otherwise out of the player (a live
        // channel carrying on in the mini player).
        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Locked: Back does nothing but say how to unlock.
                    if (locked) {
                        showUnlockPill()
                        return
                    }
                    if (liveBeforeStartOver != null) {
                        backToLive()
                        return
                    }
                    offerMini()
                    finish()
                }
            },
        )
        // A phone turned while the browser is open: fit the picture into the new free space.
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, oldR, ob ->
            if (r - l != oldR - ol || b - t != ob - ot) handler.post { applyVideoArea() }
        }
        hideSystemBars()
        playerView.requestFocus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Back from Listen mode's notification: onStart takes the sound back, nothing new to play.
        if (intent.action == app.falak.player.ListenService.ACTION_BACK) return
        val q = repo.playQueue
        if (q.isEmpty()) return
        saveProgress()
        queue = q
        index = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, queue.lastIndex)
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = true)
    }

    override fun onStart() {
        super.onStart()
        handingOff = false
        cast?.let { c ->
            runCatching { c.sessionManager.addSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java) }
            // Already casting (from before): this player stays quiet.
            c.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let { markCasting(it) }
        }
        // Back from Listen mode: the picture again, from where the sound got to.
        if (listening) {
            listening = false
            val pos = app.falak.player.ListenService.handBack(currentUrl)
            if (pos != null && queue.getOrNull(index)?.kind != Kind.LIVE) resumePositionMs = pos
        }
        repo.playerOpen = true
        FreezeWatch.note("player opened")
        if (::playerView.isInitialized) initPlayer()
        handler.removeCallbacks(rateTick)
        handler.postDelayed(rateTick, 1_000)
        handler.removeCallbacks(freezeTick)
        if (!FREEZE_OFF) handler.postDelayed(freezeTick, 2_000)
        prayerJob?.cancel()
        prayerJob = lifecycleScope.launch { app.falak.player.PrayerAlerts.current.collect { onPrayer(it) } }
        // A reminder for the channel already playing needs no card.
        alertJob?.cancel()
        alertJob = lifecycleScope.launch {
            ProgramAlerts.current.collect { a -> if (a != null && a.channelId == currentChannelId) ProgramAlerts.dismiss() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // (After onStop the player is let go: a film's place is in resumePositionMs then.)
        val ch = queue.getOrNull(index)
        val position = when {
            ch == null || ch.kind == Kind.LIVE -> -1L
            player != null -> player?.currentPosition ?: -1L
            else -> resumePositionMs
        }
        runCatching { PlayerRestore.save(outState, queue, index, repo.currentPlaylist?.id, repo.currentSeries, position) }
    }

    override fun onPause() {
        super.onPause()
        // The screen turned off: Listen mode carries the sound on.
        if (!listening && !inPip && !screenOn()) startListening()
    }

    override fun onStop() {
        super.onStop()
        repo.tvRow?.let { w -> runCatching { w() } }
        rememberPlayedFrom()
        cast?.let { c -> runCatching { c.sessionManager.removeSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java) } }
        if (!listening && !inPip && !screenOn()) startListening()
        repo.nowPlaying = null
        repo.handNow = null
        // A hop and "Still watching?" end with the player.
        hop = null
        stillDialog?.let { d -> runCatching { d.dismiss() } }
        stillDialog = null
        prayerJob?.cancel()
        alertJob?.cancel()
        // Two-screen mode ends when the player leaves the screen.
        if (dual != null) endDual(keep = 0, replay = false)
        handler.removeCallbacks(rateTick)
        handler.removeCallbacks(freezeTick)
        internetWait.cancel()
        if (repo.kidsActive) app.falak.player.data.KidsClock.flush(this)
        // The service report's figures so far, to the file (off the main thread).
        flushWatched()
        val dir = filesDir
        Thread { app.falak.player.data.ServiceLogStore.save(dir) }.start()
        repo.playerOpen = false
        FreezeWatch.note("player closing")
        // (The loading page's dots stop with the player; coming back starts the channel, and them, again.)
        handler.removeCallbacks(loadingTick)
        if (::playerView.isInitialized) releasePlayer()
        // The picture has stopped (it starts again on coming back): downloads needn't wait meanwhile.
        app.falak.player.OfflineCenter.streaming(this, false)
        // The speech engine's memory goes back too (it loads again when captions are next needed).
        liveCaptions?.release()
        liveCaptions = null
        // The screen goes back to its own refresh rate while the player isn't showing.
        if (isTvDevice) frameMatch.start(false)
        // Closing the picture-in-picture window stops the activity: finish so it doesn't linger.
        if (inPip) finish()
    }

    override fun onDestroy() {
        if (pipReceiverOn) {
            runCatching { unregisterReceiver(pipReceiver) }
            pipReceiverOn = false
        }
        if (listening) {
            listening = false
            app.falak.player.ListenService.handBack(currentUrl)
        }
        // The player closed: the saved copies watched to the end go.
        deleteWatchedCopies()
        // Nothing streams from here any more: downloads go on (Listen mode counts on its own).
        app.falak.player.OfflineCenter.streaming(this, false)
        handler.removeCallbacksAndMessages(null)
        if (isTvDevice) frameMatch.release()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::playerView.isInitialized) hideSystemBars()
    }

    // ---- playback ----

    private fun initPlayer() {
        if (player != null) return
        playCurrent(showInfo = true)
    }

    /** Settings' choice, the in-player choice, or (Automatic) what suits this TV and this channel. */
    private fun desiredEngine(ch: Channel): Engine {
        sessionEngine?.let { if (it != Engine.EXTERNAL) return it }
        // A title that came up black here (NoPicture): VLC from the start, decoding the picture itself.
        if (NoPicture.has(ch.id)) return Engine.VLC
        // Smooth interlaced channels (8.35): VLC deinterlaces live channels; ExoPlayer can't.
        if (repo.state.value.settings.deinterlace && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) return Engine.VLC
        val setting = repo.state.value.settings.player
        val auto = Engine.of(setting) == null
        val base = EngineAdvisor.resolve(this, setting).let { if (it == Engine.EXTERNAL) EngineAdvisor.advise(this).engine else it }
        return if (auto && ch.id in needsVlc) Engine.VLC else base
    }

    private val isAutomatic: Boolean
        get() = sessionEngine == null && Engine.of(repo.state.value.settings.player) == null

    private fun startEngine(e: Engine, captions: Boolean = false) {
        releaseEngine()
        engine = e
        if (e == Engine.VLC) createVlc() else createExo(software = e == Engine.EXO_SOFT, captions = captions)
        setPillLabel(engineButton, "Player  ·  " + e.short)
        applyDualVolume()
    }

    private fun createExo(software: Boolean, captions: Boolean = false) {
        val s = repo.state.value.settings
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // FFmpeg takes over audio the device can't decode (AC-3, E-AC-3, DTS, MP2…),
        // or all audio when "Software audio" is on.
        val level = s.levelVolume
        // Night sound stays in the chain whenever it's not off, so it can come on at sunset mid-film.
        val night = if (s.nightSound != "off") app.falak.player.player.NightSound().also { it.enabled = nightNow() } else null
        nightSound = night
        // Auto captions hear the sound through a tap at the start of the chain.
        val tap = if (captions) captionsEngine().newTap() else null
        // "In time with the speech": the audio output holds 2 seconds, so the captions hear each
        // word that long before you do (the picture follows the sound, so lips stay in sync).
        val synced = captions && s.syncedCaptions
        val renderers = object : DefaultRenderersFactory(this) {
            // Subtitles that reach the player still in their file's own format (SRT, ASS, WebVTT,
            // PGS…) are read here too, instead of the subtitles failing.
            @Suppress("DEPRECATION")
            override fun buildTextRenderers(
                context: android.content.Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                val start = out.size
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (i in start until out.size) {
                    (out[i] as? androidx.media3.exoplayer.text.TextRenderer)?.experimentalSetLegacyDecodingEnabled(true)
                    // Subtitle timing (8.72): the subtitles see the position moved by the setting.
                    out[i] = app.falak.player.player.SubtitleTiming.Delayed(out[i], subtitleTiming)
                }
            }

            // Volume levelling and night sound run inside the audio output, for every decoder (hardware or FFmpeg).
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): androidx.media3.exoplayer.audio.AudioSink? {
                val processors = listOfNotNull<androidx.media3.common.audio.AudioProcessor>(
                    tap,
                    if (level) app.falak.player.player.VolumeLeveler() else null,
                    night,
                )
                if (processors.isEmpty()) {
                    val plain = super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams) ?: return null
                    return app.falak.player.player.SoundTiming.wrap(plain, soundTiming)
                }
                // With auto captions the sound is always decoded here, never passed on encoded to a
                // sound system (Dolby to a soundbar), so the captions can hear it.
                @Suppress("DEPRECATION")
                val sink = if (tap != null) {
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder()
                        .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                } else {
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                }
                if (synced) {
                    sink.setAudioTrackBufferSizeProvider(
                        androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                            .setMinPcmBufferDurationUs(LiveCaptions.HEAD_START_US)
                            .setMaxPcmBufferDurationUs(LiveCaptions.HEAD_START_US)
                            .build(),
                    )
                }
                val built = sink
                    .setEnableFloatOutput(false) // all of them work on 16-bit sound
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(processors.toTypedArray())
                    .build()
                // Auto captions also see when each piece of sound is heard.
                val heard = if (tap != null) captionsEngine().watch(built) else built
                // Sound timing (8.29): the picture follows the sound's clock, moved by the setting.
                return app.falak.player.player.SoundTiming.wrap(heard, soundTiming)
            }
        }
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (s.softwareAudio || software) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            )
        // Software decoding puts software decoders first: slower, but avoids broken hardware decoders
        // (green or frozen picture). Dolby Vision the screen can't show goes to the HEVC decoder (8.53).
        screenDolby = app.falak.player.player.DolbyVision.screenShowsIt(this)
        renderers.setMediaCodecSelector(app.falak.player.player.DolbyVision.selector(screenDolby, software))
        val builder = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
        // Buffered video sits in the app's own memory. ExoPlayer's default limit (~140 MB) fills up
        // with 4K films and, next to a big playlist, ran phones out of memory: size it to this device.
        val bufferBytes = (Runtime.getRuntime().maxMemory() / 6).coerceIn(24L shl 20, 96L shl 20).toInt()
        builder.setLoadControl(
            DefaultLoadControl.Builder()
                .apply {
                    if (s.bigBuffer) setBufferDurationsMs(30_000, 120_000, 4_000, 8_000)
                }
                .setTargetBufferBytes(bufferBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        val p = builder.build()
        p.addAnalyticsListener(statsListener)
        soundTiming.us = repo.state.value.settings.audioDelayMs * 1000L
        // Language preferences from Settings.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().apply {
            if (s.audioLang.isNotEmpty()) setPreferredAudioLanguage(s.audioLang)
            if (s.subtitlesOn) {
                setPreferredTextLanguage(s.subtitleLang.ifEmpty { null })
                setSelectUndeterminedTextLanguage(true)
            }
        }.build()
        p.addListener(listener)
        if (isTvDevice) p.setVideoFrameMetadataListener(frameMatch.frames)
        p.playWhenReady = true
        playerView.videoSurfaceView?.visibility = View.VISIBLE
        playerView.player = ZapPlayer(p)
        startSession()
        streamCuesShowing = false
        applySubtitleStyle()
        exo = p
        exoCaptions = captions
        exoSynced = synced
    }

    private fun createVlc() {
        val caching = if (repo.state.value.settings.bigBuffer) 5_000 else 1_500
        val st = repo.state.value.settings
        nightSound = null
        val v = VlcPlayer(
            this, caching, st.levelVolume,
            nightSound = nightNow(),
            audioLang = st.audioLang,
            subtitleLang = if (st.subtitlesOn) st.subtitleLang.ifBlank { "en" } else "",
            subtitleLook = SubtitleStyle.vlcOptions(st.subSize, st.subColor, st.subEdge),
            deinterlace = st.deinterlace,
        )
        val layout = VLCVideoLayout(this)
        // Underneath the controls; ExoPlayer's own picture surface steps aside.
        root.addView(layout, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        playerView.videoSurfaceView?.visibility = View.GONE
        v.attach(layout)
        v.setAudioDelay(st.audioDelayMs)
        v.setSubtitleDelay((subtitleTiming.us / 1000).toInt())
        v.setScale(if (browserOpen) 0 else aspect)
        v.addListener(listener)
        v.onTracksChanged = {
            if (isTvDevice) frameMatch.declared(v.frameRate())
            updateTrackButtons()
            applyRememberedVlc(v)
            pickVlcSubtitle()
            if (bannerView.visibility == View.VISIBLE) bannerFor?.let { renderBanner(it) }
        }
        playerView.player = ZapPlayer(v)
        startSession()
        vlcLayout = layout
        vlc = v
        applyVideoArea()
    }

    /** Releases whichever engine is running (keeps the activity's views). */
    private fun releaseEngine() {
        // The buffer goes with the player (Listen mode, the mini player and the next start play directly or anew).
        releaseShift()
        stopAutoCaptions()
        exoCaptions = false
        exoSynced = false
        releaseSession()
        playerView.player = null
        exo?.let {
            it.removeListener(listener)
            if (isTvDevice) it.clearVideoFrameMetadataListener(frameMatch.frames)
            it.release()
        }
        exo = null
        vlc?.let {
            it.removeListener(listener)
            it.detach()
            it.release()
        }
        vlc = null
        vlcLayout?.let { root.removeView(it) }
        vlcLayout = null
        playerView.videoSurfaceView?.visibility = View.VISIBLE
    }

    private fun releasePlayer() {
        val p = player ?: return
        saveProgress()
        val ch = queue.getOrNull(index)
        resumePositionMs = if (ch != null && ch.kind != Kind.LIVE) p.currentPosition else C.TIME_UNSET
        releaseEngine()
    }

    /** The media session for the engine now playing (Listen mode has its own, "listen"). */
    private fun startSession() {
        releaseSession()
        val zp = playerView.player ?: return
        session = runCatching {
            androidx.media3.session.MediaSession.Builder(this, zp).setId("player").build()
        }.getOrNull()
        updatePipParams()
    }

    private fun releaseSession() {
        session?.let { runCatching { it.release() } }
        session = null
    }

    /** Switch player for this session, keeping the position of films and episodes. */
    internal fun switchEngine(e: Engine) {
        val ch = queue.getOrNull(index) ?: return
        if (e == Engine.EXTERNAL) {
            openExternally()
            return
        }
        player?.let { p -> if (ch.kind != Kind.LIVE) resumePositionMs = p.currentPosition }
        saveProgress()
        sessionEngine = e
        retried = false
        startEngine(e, captions = e != Engine.VLC && autoCaptionsChosen(ch))
        playCurrent(showInfo = false)
        toast("Playing with ${e.short}")
    }

    internal fun showEngineDialog() {
        val choices = listOf(Engine.EXO, Engine.EXO_SOFT, Engine.VLC, Engine.EXTERNAL)
        val advice = EngineAdvisor.advise(this)
        // (8.71) In the panel on the right: the players (the best one for this TV said), then stream info and the
        // sound's timing.
        val rows = choices.map { e ->
            PlayerDrawer.Row(e.label, if (e == advice.engine) "Best for this TV" else null, checked = e == engine) {
                if (e != engine || e == Engine.EXTERNAL) switchEngine(e)
            }
        } + listOf(
            PlayerDrawer.Row("") {},
            PlayerDrawer.Row("Stream info", more = true) { showStreamInfo() },
            PlayerDrawer.Row("Sound timing", more = true) { showSoundTiming() },
        )
        openDrawer("Player", rows)
    }

    internal fun playCurrent(showInfo: Boolean, overrideUrl: String? = null) {
        val ch = queue.getOrNull(index) ?: return
        internetWait.cancel()
        // Subtitle timing is the title's own (8.72): another one starts in step unless it was moved before.
        applySubtitleTiming(app.falak.player.player.SubtitleTiming.keptFor(ch.id))
        frameShown = false
        soundSinceMs = 0L
        vlcSoundSinceMs = 0L
        // Another item: the buffer of the one before goes (a recording of it carries on).
        releaseShift()
        // Downloaded ones watched to the end and left behind: deleted now (Delete when watched).
        deleteWatchedCopies(except = ch.id)
        droppedFrames = 0
        // Casting: the next channel or episode goes to the Chromecast, not here.
        if (castingTo != null && !castBypass && castNow()) return
        castBypass = false
        playingHere = index
        showLoading(ch)
        loadSkips(ch)
        serviceStarting(ch)
        val wanted = desiredEngine(ch)
        // Auto captions chosen for this channel: the player is built hearing its sound.
        val captions = wanted != Engine.VLC && dual == null && autoCaptionsChosen(ch)
        // "In time with the speech" changed since: the sound's head start is part of the player.
        val resync = captions && repo.state.value.settings.syncedCaptions != exoSynced
        if (player == null || wanted != engine || captions != exoCaptions || resync) startEngine(wanted, captions)
        // A new stream: its data rate is measured afresh.
        rateSamples.clear()
        rateBps = 0
        // A new episode: no card or button yet; a resumed episode gets the rest of its series.
        if (ch.id != currentChannelId) {
            upNextDismissed = null
            introSkippedFor = null
        }
        upNext = null
        upNextSecs = null
        skipIntroShown = false
        ensureSeriesQueue(ch)
        // For the phone remote's "now playing" line.
        repo.nowPlaying = ch.name to if (ch.kind == Kind.LIVE) {
            val now = System.currentTimeMillis()
            repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title.orEmpty()
        } else {
            ch.info.ifBlank { ch.group }
        }
        currentChannelId = ch.id
        // Auto frame rate for this video (or the screen's own rate back).
        if (isTvDevice) {
            frameMatch.start(
                when (settingsFrameRate()) {
                    "all" -> true
                    "vod" -> ch.kind != Kind.LIVE
                    else -> false
                },
            )
        }
        FreezeWatch.note("play ${ch.kind.name.lowercase()} with ${wanted.name.lowercase()}")
        updateFavButton()
        // Remembered so the list can put the selection back on this item after the player closes.
        if (!ch.id.startsWith("cu:") && !ch.id.startsWith("addon:")) repo.lastPlayedId = ch.id
        // And the live channel, to start with it when the app is opened fresh next time.
        if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) repo.currentPlaylist?.let { repo.setLastLive(it.id, ch.id) }
        setPillLabel(browseButton, when (ch.kind) {
            Kind.LIVE -> "Channels"
            Kind.MOVIE -> "Films"
            Kind.SERIES -> "Episodes"
        })
        // A replay on its own (such as "From the start"): there's no list to browse.
        browseButton.visibility = if (ch.kind != Kind.LIVE || ((ch.id.startsWith("cu:") || ch.id.startsWith("addon:")) && queue.size <= 1)) View.GONE else View.VISIBLE
        // (8.71) A film or episode: from the start; a series: its episodes and the next one.
        restartButton.visibility = if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) View.VISIBLE else View.GONE
        episodesButton.visibility = if (ch.kind == Kind.SERIES && queue.size > 1) View.VISIBLE else View.GONE
        nextButton.visibility = if (ch.kind == Kind.SERIES && index < queue.size - 1) View.VISIBLE else View.GONE
        val settings = repo.state.value.settings
        // A downloaded film or episode plays from its saved copy (no internet needed).
        val savedCopy = if (overrideUrl == null) app.falak.player.OfflineCenter.fileFor(ch.id) else null
        val url = overrideUrl
            ?: savedCopy?.let { android.net.Uri.fromFile(it).toString() }
            ?: if (settings.preferHls && ch.url.contains("/live/") && ch.url.endsWith(".ts")) {
                ch.url.removeSuffix(".ts") + ".m3u8"
            } else {
                ch.url
            }
        currentUrl = url
        // Streaming from the provider: downloads wait (many providers allow one connection at a time).
        app.falak.player.OfflineCenter.streaming(this, savedCopy == null)
        val ua = ch.userAgent
            .ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }
            .ifBlank { Repository.DEFAULT_UA }
        // (8.71) Nothing in the guide for this channel now: its provider is asked about it (once in 30 min).
        if (ch.kind == Kind.LIVE) lifecycleScope.launch {
            val before = repo.epg.value
            runCatching { repo.shortGuide(ch, ua) }
            if (repo.epg.value !== before && queue.getOrNull(index)?.id == ch.id) updateTopBar()
        }
        // Pause & rewind live TV: the channel plays from the buffer kept on this device (one
        // connection to the provider, shared with a recording of the same channel).
        val playUrl = openShift(ch, url, ua, savedCopy != null) ?: url
        updateRecordButton()
        hintRecording(ch, url)

        // Playing again after the sleep timer stopped it; "at the end of this episode" was for another one.
        if (sleptByTimer) {
            sleptByTimer = false
            playerView.keepScreenOn = true
        }
        if (SleepTimer.mode == SleepTimer.Mode.END_OF_ITEM && !SleepTimer.stopsAfter(ch.id)) SleepTimer.cancel()
        updateSleepButton()
        // A fresh caption watcher for every item.
        sniffer = CaptionSniffer { onCaptionsChanged() }
        autoSubtitlesDone = false
        audioMemoryDone = false
        textMemoryDone = false
        wasReady = false
        stalls.clear()
        failedUrl = null
        twoButton.visibility = if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && dual == null) View.VISIBLE else View.GONE
        updateHopButton()
        updateHandoffButton()
        // A replay of our own "From the start" keeps the way back to live; anything else forgets it.
        if (!ch.id.startsWith("cu:")) liveBeforeStartOver = null
        updateShiftViews()
        offerStartOver(ch)
        if (captions) startAutoCaptions() else stopAutoCaptions()
        // Two minutes on a live channel count towards Home's "For this hour".
        handler.removeCallbacks(noteHabit)
        if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) handler.postDelayed(noteHabit, 120_000)
        if (dual != null) updateDualLabels()
        hideMessage()
        // Resume movies/episodes where they were left (this session first, then saved progress).
        val saved = if (ch.id.startsWith("addon:")) {
            val video = ch.id.removePrefix("addon:")
            repo.state.value.settings.addonWatch.firstOrNull { it.videoId == video }?.pos?.takeIf { it > 0 }
        } else {
            repo.currentPlaylist?.let { pl -> repo.state.value.progress[progressKey(repo.state.value.mine(pl.id), ch.id)]?.takeUnless { it.done }?.pos }
        }
        val resume = when {
            ch.kind == Kind.LIVE -> C.TIME_UNSET
            resumePositionMs > 0 -> resumePositionMs
            saved != null -> saved
            else -> C.TIME_UNSET
        }
        resumePositionMs = C.TIME_UNSET

        val v = vlc
        if (v != null) {
            currentItem = null
            currentDataSource = null
            // (A title that came up black here: VLC decodes the picture itself, 8.52.)
            v.load(playUrl, ch.name, ua, ch.referrer, if (overrideUrl == null && resume > 0) resume else 0L, hardware = !NoPicture.has(ch.id))
            updateTrackButtons()
            applySpeed()
            if (showInfo) showBanner(ch)
            return
        }
        val p = exo ?: return
        // Each item starts from Settings' choices; ones picked by hand come back from TrackMemory.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        val httpSource = OkHttpDataSource.Factory(repo.http).setUserAgent(ua).setTransferListener(transferMeter)
        if (ch.referrer.isNotBlank()) httpSource.setDefaultRequestProperties(mapOf("Referer" to ch.referrer))
        // DefaultDataSource adds local files (downloaded subtitles) on top of the network source.
        val dataSource = DefaultDataSource.Factory(this, httpSource)
        // Media3 only exposes captions embedded in the video when the stream declares them, and
        // IPTV restreams almost never do: offer CC1–CC3 and CEA-708 and show the ones that carry text.
        val extractors = SniffingExtractorsFactory(sniffer)
        currentDataSource = dataSource
        currentExtractors = extractors

        val itemBuilder = MediaItem.Builder()
            .setUri(playUrl)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ch.name).build())
        when {
            playUrl.contains("m3u8", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            playUrl.contains(".mpd", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        val item = itemBuilder.build()
        currentItem = item
        val source = if (playUrl.contains("m3u8", ignoreCase = true)) {
            // Expose closed captions (CEA-608) carried inside HLS video even when the playlist doesn't declare them.
            @Suppress("DEPRECATION")
            HlsMediaSource.Factory(dataSource)
                .setExtractorFactory(SniffingHlsExtractorFactory(sniffer))
                // Subtitles (WebVTT and others) read as they arrive, as DefaultMediaSourceFactory
                // does: this factory is made by hand and otherwise leaves them in a form Media3 1.5
                // no longer shows.
                .experimentalParseSubtitlesDuringExtraction(true)
                .createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(dataSource, extractors).createMediaSource(item)
        }
        if (overrideUrl == null && resume > 0) p.setMediaSource(source, resume) else p.setMediaSource(source)
        p.prepare()
        p.playWhenReady = true
        updateTrackButtons()
        applySpeed()
        if (showInfo) showBanner(ch)
    }

    internal fun zap(delta: Int) {
        if (queue.size < 2) return
        if (delta == 1) learnOutro()
        saveProgress()
        rememberPrevious()
        index = (index + delta).mod(queue.size)
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = true)
    }

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            if (exo != null && error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            val ch = queue.getOrNull(index) ?: return
            // (8.74) The internet went away: wait for it and go on by itself (no VLC, not a channel that
            // doesn't work, the buffer kept).
            if (internetWait.explains(error.errorCode)) {
                waitForInternet(ch)
                return
            }
            // Through the buffer it didn't work: the channel plays directly, as before.
            if (shift != null) {
                FreezeWatch.note("buffer didn't play: " + (shift?.capture?.problem ?: error.errorCodeName))
                noShift += ch.id
                releaseShift()
                handler.post { playCurrent(showInfo = false) }
                return
            }
            if (!retried) {
                retried = true
                // Xtream live TV comes as .ts or HLS; if one format fails, try the other once.
                val cur = currentUrl
                val alt = when {
                    !cur.contains("/live/") -> null
                    cur.endsWith(".ts") -> cur.removeSuffix(".ts") + ".m3u8"
                    cur.endsWith(".m3u8") -> cur.removeSuffix(".m3u8") + ".ts"
                    else -> null
                }
                if (alt != null) {
                    playCurrent(showInfo = false, overrideUrl = alt)
                } else {
                    handler.postDelayed({ player?.prepare() }, 1500)
                }
                return
            }
            // Automatic mode: what ExoPlayer can't open (unusual codecs, odd streams) often plays in VLC.
            if (engine != Engine.VLC && isAutomatic) {
                needsVlc += ch.id
                retried = false
                showMessage("Trying VLC…")
                handler.post { playCurrent(showInfo = false) } // not from inside ExoPlayer's own callback
                return
            }
            // Same channel listed elsewhere in the playlist (another group or quality)?
            if (tryBackup(ch)) return
            serviceFailed(ch)
            // Nothing more is tried: the message says so, without the dots going on behind it.
            hideLoading()
            // A channel that can't be opened while the internet is there: hidden from the lists once
            // another channel plays (see DeadChannels).
            if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && online()) repo.noteLiveFailed(ch)
            val what = if (ch.kind == Kind.LIVE) "channel" else "video"
            val hint = if (engine != Engine.VLC) "\nTry the ${engine.short} button below → VLC" else ""
            showMessage("Can't play this $what right now\n${error.errorCodeName}$hint")
            explainRefusal()
        }

        override fun onRenderedFirstFrame() {
            hideLoading()
            frameShown = true
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                retried = false
                internetGone() // notes that this network had Android's "works" mark (see internetGone)
                hideLoading()
                queue.getOrNull(index)?.takeIf { it.kind == Kind.LIVE && !it.id.startsWith("cu:") }?.let { repo.noteLivePlayed(it) }
                hideMessage()
                wasReady = true
                failedUrl = null
                // Carried on after the sleep timer stopped it (the play button).
                if (sleptByTimer) {
                    sleptByTimer = false
                    playerView.keepScreenOn = true
                }
                serviceReady()
            }
            // Stopping to load again and again: a lighter version, if Tidy channel list merged one.
            if (playbackState == Player.STATE_BUFFERING && wasReady) {
                serviceStall()
                onStall()
            }
            if (playbackState == Player.STATE_ENDED) {
                saveProgress()
                // Sleep timer "at the end of this": nothing more plays.
                if (SleepTimer.stopsAfter(queue.getOrNull(index)?.id)) {
                    handler.post { sleepStop() }
                    return
                }
                // Kids' time ran out while this was on: it has finished, so that's all.
                kidsFinishing?.let { b ->
                    handler.post { kidsStop(b) }
                    return
                }
                // The show watched from its start has caught up with live: back to the channel.
                if (liveBeforeStartOver != null) {
                    handler.post { backToLive() }
                    return
                }
                val ch = queue.getOrNull(index)
                // An add-on's film or episode has no queue behind it (its links are picked one at a
                // time): back to its page, where the next episode is one tap (8.24).
                if (ch != null && ch.id.startsWith("addon:") && queue.size == 1) {
                    handler.post { finish() }
                    return
                }
                // Episodes: on to the next one (unless "Keep watching" was chosen).
                if (ch != null && nextEpisode() != null && upNextDismissed != ch.id) {
                    if (repo.state.value.settings.autoNextEpisode) playUpNext() else seriesTick()
                }
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                lastSeekAt = android.os.SystemClock.elapsedRealtime()
                learnIntro(oldPosition.positionMs, newPosition.positionMs)
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            if (cueGroup.cues.isNotEmpty()) {
                captionsSeen = true
                handler.removeCallbacks(captionWatch)
            }
            // The caption style panel's sample steps aside while the stream's own words show.
            val showing = cueGroup.cues.isNotEmpty()
            if (showing != streamCuesShowing) {
                streamCuesShowing = showing
                if (styleOpen) renderAutoCaption()
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            // A picture ExoPlayer can't read at all on this device (a codec it has no decoder for):
            // VLC at once, rather than sound over black.
            val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            if (video.isNotEmpty() && video.none { g -> (0 until g.length).any { g.isTrackSupported(it, true) } }) {
                queue.getOrNull(index)?.let { ch -> handler.post { noPictureSwitch(ch, "no decoder", video.first().getTrackFormat(0)) } }
                return
            }
            // A kind of picture that already came up black on this device (8.52): VLC at once, no wait.
            val picture = (video.firstOrNull { it.isSelected } ?: video.firstOrNull())?.getTrackFormat(0)
            if (engine != Engine.VLC && NoPicture.knownKind(picture)) {
                queue.getOrNull(index)?.let { ch -> handler.post { noPictureSwitch(ch, "known kind " + NoPicture.kindOf(picture), picture) } }
                return
            }
            // Dolby Vision only (profile 5) on a screen without it: it plays, but its colours can't be right.
            queue.getOrNull(index)?.let { ch ->
                if (!screenDolby && app.falak.player.player.DolbyVision.onlyDolby(picture) && toldDolby.add(ch.id)) {
                    FreezeWatch.note("Dolby Vision profile 5 on a screen without Dolby Vision: HEVC decoder")
                    handler.postDelayed({
                        showMessage("Dolby Vision version: this screen can't show its colours right. Another version of this film may look better.")
                    }, 1500)
                }
            }
            updateTrackButtons()
            applyRememberedTracks()
            maybeAutoSubtitles()
            if (bannerView.visibility == View.VISIBLE) bannerFor?.let { renderBanner(it) }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
                )
            ) {
                updateTimeViews()
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                updatePipParams()
                updatePipButtons()
            }
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                updatePausePill()
                pauseChanged()
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            // The picture is known: its frame rate too, when the stream declares one.
            if (isTvDevice) {
                exo?.videoFormat?.frameRate?.let { frameMatch.declared(it) }
                vlc?.let { frameMatch.declared(it.frameRate()) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { setPictureInPictureParams(pipParams()) }
            }
            // The quality is known a moment after the picture starts: add it to the banner on screen.
            if (::bannerView.isInitialized && bannerView.visibility == View.VISIBLE) bannerFor?.let { renderBanner(it) }
        }
    }

    /** Lets the player's previous/next buttons switch channels in the current list. */
    private inner class ZapPlayer(p: Player) : ForwardingPlayer(p) {
        private val zapCommands = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        )

        // Live channels: no seek bar and no ±10 s, so nothing moves the show back or forward.
        private val seekCommands = intArrayOf(
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        )
        private fun liveNow() = queue.getOrNull(index)?.kind == Kind.LIVE

        /** A live channel playing from the buffer: the rewind and forward buttons move in it. */
        private fun shifting() = shift != null && liveNow()

        override fun getAvailableCommands(): Player.Commands {
            var b = super.getAvailableCommands().buildUpon()
            if (queue.size > 1) b = b.addAll(*zapCommands)
            if (liveNow()) b = b.removeAll(*seekCommands)
            if (shifting()) b = b.addAll(Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD)
            return b.build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            if (shifting() && (command == Player.COMMAND_SEEK_BACK || command == Player.COMMAND_SEEK_FORWARD)) return true
            if (liveNow() && command in seekCommands) return false
            return (queue.size > 1 && command in zapCommands) || super.isCommandAvailable(command)
        }

        override fun seekBack() = if (shifting()) shiftBy(-SEEK_STEP_MS) else super.seekBack()
        override fun seekForward() = if (shifting()) shiftBy(SEEK_STEP_MS) else super.seekForward()
        override fun getSeekBackIncrement(): Long = if (shifting()) SEEK_STEP_MS else super.getSeekBackIncrement()
        override fun getSeekForwardIncrement(): Long = if (shifting()) SEEK_STEP_MS else super.getSeekForwardIncrement()

        override fun hasNextMediaItem(): Boolean = queue.size > 1
        override fun hasPreviousMediaItem(): Boolean = queue.size > 1
        override fun seekToNext() = zap(1)
        override fun seekToNextMediaItem() = zap(1)
        override fun seekToPrevious() = zap(-1)
        override fun seekToPreviousMediaItem() = zap(-1)
    }

    // ---- channel & group browser ----

    /** The list the channel list opens on (the one played from), or null: the current channel's group. */
    internal var browserStart: String? = null

    /**
     * Where the picture goes. Full screen normally; while the browser is open it fits into the free
     * space beside the list (above it on a phone held upright), always whole (Fit), never hidden.
     */
    internal fun applyVideoArea() {
        if (!::root.isInitialized) return
        val w = root.width
        val h = root.height
        if (dual != null) {
            layoutDual(w, h)
            return
        }
        // (8.71) On its side the channel list lies over the picture on the right: the picture keeps its size.
        val shrunk = browserOpen && w > 0 && h > w
        val m = if (shrunk) intArrayOf(0, 0, 0, (h - w * 9 / 16).coerceAtLeast(0)) else intArrayOf(0, 0, 0, 0)
        for (v in listOfNotNull<View>(playerView, vlcLayout, messageView)) {
            val lp = v.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (lp.leftMargin != m[0] || lp.topMargin != m[1] || lp.rightMargin != m[2] || lp.bottomMargin != m[3]) {
                lp.setMargins(m[0], m[1], m[2], m[3])
                v.layoutParams = lp
            }
        }
        playerView.resizeMode = if (shrunk) AspectRatioFrameLayout.RESIZE_MODE_FIT else resizeModes[aspect]
        vlc?.setScale(if (shrunk) 0 else aspect)
    }

    // ---- remote control keys ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::playerView.isInitialized) return super.dispatchKeyEvent(event)
        // (8.71) The panel on the right keeps the remote while it is open.
        if (::drawer.isInitialized && drawer.handleKey(event)) return true
        if (pauseKeys(event)) return true
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == swallowUpKey) {
            swallowUpKey = KeyEvent.KEYCODE_UNKNOWN
            return true
        }
        // A key held after it did its job (e.g. OK held to add a screen): its repeats go nowhere.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 && event.keyCode == swallowUpKey) return true
        // Stopped by the sleep timer: OK carries on.
        if (sleptByTimer && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !menuOpen && !browserOpen && !styleOpen &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            wakeFromSleep()
            swallowUpKey = event.keyCode
            return true
        }
        // The ambient screen: any key just brings the picture back.
        if (ambientOn) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                hideAmbient()
                swallowUpKey = event.keyCode
            }
            return true
        }
        // The Menu takes the remote while it is open; Back closes it.
        if (menuOpen) {
            if (event.action == KeyEvent.ACTION_DOWN &&
                (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)
            ) {
                closeMenu()
                swallowUpKey = event.keyCode
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        // So does the caption style panel; arrows past its edge stay in it (the remote's focus
        // never wanders off to the hidden controls).
        if (styleOpen) {
            if (event.action == KeyEvent.ACTION_DOWN &&
                (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)
            ) {
                closeCaptionStyle()
                swallowUpKey = event.keyCode
                return true
            }
            return super.dispatchKeyEvent(event) || event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN || event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        }
        if (browserOpen && event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)
        ) {
            // Back closes the groups first, then the browser.
            if (browserShowGroups) setBrowserGroups(false) else closeBrowser()
            swallowUpKey = event.keyCode
            return true
        }
        // While the browser is open, the remote moves through it instead of zapping.
        if (browserOpen) return super.dispatchKeyEvent(event)
        // A programme reminder on screen: OK switches to it, Back closes it.
        val alert = ProgramAlerts.current.value?.takeIf { it.channelId != currentChannelId }
        if (alert != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            (!playerView.isControllerFullyVisible || dual != null)
        ) {
            val ok = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
            if (ok || back) {
                if (ok) watchAlert(alert) else ProgramAlerts.dismiss()
                swallowUpKey = event.keyCode
                return true
            }
        }
        if (dual != null) return dualKey(event)
        // Remote buttons given a job (Settings → Remote buttons), and the remote's Record key.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val job = repo.state.value.settings.keyActions[event.keyCode.toString()]
                ?: if (event.keyCode == KeyEvent.KEYCODE_MEDIA_RECORD) KeyActions.RECORD else null
            if (job != null && runKeyAction(job)) {
                swallowUpKey = event.keyCode
                return true
            }
        }
        val live = queue.getOrNull(index)?.kind == Kind.LIVE
        val controlsShown = playerView.isControllerFullyVisible
        // Up next / Skip intro on screen: OK takes it, Back keeps watching.
        if (event.action == KeyEvent.ACTION_DOWN && !controlsShown && event.repeatCount == 0) {
            val ok = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
            // Paused for a prayer: OK carries on, Back just closes the banner.
            if (app.falak.player.PrayerAlerts.current.value != null && (ok || back)) {
                endPrayerPause(resume = ok)
                swallowUpKey = event.keyCode
                return true
            }
            if (upNext != null && (ok || back)) {
                if (ok) playUpNext() else dismissUpNext()
                swallowUpKey = event.keyCode
                return true
            }
            if (skipIntroShown && ok) {
                skipIntro()
                swallowUpKey = event.keyCode
                return true
            }
            if (startOverOffer != null && ok) {
                startOver()
                swallowUpKey = event.keyCode
                return true
            }
        }
        // (8.88) TV: OK on the time bar of a film or episode pauses / plays on (see barPlayPause).
        val onBar = tvLayout && controlsShown && !live && currentFocus?.id == androidx.media3.ui.R.id.exo_progress
        if (onBar && event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            barMovedAt = android.os.SystemClock.elapsedRealtime()
        }
        if (onBar && event.repeatCount == 0 && canSeek() && typed.isEmpty() &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) &&
            android.os.SystemClock.elapsedRealtime() - barMovedAt > BAR_JUMP_MS
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                barPlayPause()
                swallowUpKey = event.keyCode
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                    if (typed.isNotEmpty()) {
                        // OK after typing a number: go now instead of waiting.
                        handler.removeCallbacks(commitTyped)
                        useTypedNumber()
                        swallowUpKey = event.keyCode
                        return true
                    } else if (!controlsShown && event.repeatCount == 0) {
                        // The Classic look (8.60, TiviMate-like): OK on a live channel opens the channel list;
                        // Right brings up the controls. Otherwise OK always brings up the controls.
                        if (live && tvLayout && repo.state.value.settings.appLook == "classic") openBrowser() else playerView.showController()
                        swallowUpKey = event.keyCode
                        return true
                    }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9, in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
                    if (live && event.repeatCount == 0) {
                        val d = if (event.keyCode >= KeyEvent.KEYCODE_NUMPAD_0) event.keyCode - KeyEvent.KEYCODE_NUMPAD_0 else event.keyCode - KeyEvent.KEYCODE_0
                        typeDigit(d)
                        return true
                    }
                KeyEvent.KEYCODE_LAST_CHANNEL -> { recallPrevious(); return true }
                KeyEvent.KEYCODE_CHANNEL_UP -> { zap(1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(-1); return true }
                KeyEvent.KEYCODE_DPAD_UP -> if (live && !controlsShown) { zap(1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (live && !controlsShown) { zap(-1); return true }
                // Films and episodes: left/right jump 10 s per press, faster while held; the jump
                // happens once you stop pressing, so it is quick and precise.
                // Live channels: Left opens the channel list (Right brings up the controls).
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (live && !controlsShown && event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (event.repeatCount == 0) openBrowser()
                    swallowUpKey = event.keyCode
                    return true
                } else if (live && !controlsShown && tvLayout && repo.state.value.settings.appLook == "classic") {
                    // (Classic) Right on a live channel: the controls (OK opened the list).
                    if (event.repeatCount == 0) playerView.showController()
                    swallowUpKey = event.keyCode
                    return true
                } else if (!controlsShown && canSeek()) {
                    val dir = if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    val step = when {
                        event.repeatCount < 8 -> SEEK_STEP_MS
                        event.repeatCount < 24 -> 30_000L
                        else -> 60_000L
                    }
                    seekBy(dir * step)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (canSeek()) { seekBy(30_000L); return true } else if (live && shift != null) { shiftBy(30_000L); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> if (canSeek()) { seekBy(-30_000L); return true } else if (live && shift != null) { shiftBy(-30_000L); return true }
                KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE -> {
                    queue.getOrNull(index)?.let { showBanner(it) }
                    return true
                }
                KeyEvent.KEYCODE_BACK -> if (controlsShown) { playerView.hideController(); return true }
                KeyEvent.KEYCODE_MENU -> { cycleAspect(); return true }
                KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> { showTrackDialog(C.TRACK_TYPE_AUDIO); return true }
                KeyEvent.KEYCODE_CAPTIONS -> { showTrackDialog(C.TRACK_TYPE_TEXT); return true }
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        // The key-up of a seek press must not pop up the controls.
        if (event.action == KeyEvent.ACTION_UP && pendingSeek != null &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            return true
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    // ---- precise seeking ----

    /** Where the pending jump will land; several presses add up before seeking once. */
    internal var pendingSeek: Long? = null
    internal val commitSeek = Runnable {
        val target = pendingSeek
        pendingSeek = null
        if (target != null) player?.seekTo(target)
        handler.postDelayed(hideSeek, 900)
    }
    internal val hideSeek = Runnable { if (pendingSeek == null) seekView.visibility = View.GONE }
    internal var seekFrom = 0L

    /** When ◀ ▶ last moved the time bar (its own jump is still waiting for a moment after). */
    private var barMovedAt = 0L

    /** Screenshot tests: the controls (or the channel list) over a stand-in player, nothing playing. */
    @androidx.annotation.VisibleForTesting
    internal fun previewControls(stand: Player, browser: Boolean = false, groups: Boolean = false, menu: Boolean = false) {
        handler.removeCallbacksAndMessages(null)
        releaseEngine()
        hideMessage()
        bannerView.visibility = View.GONE
        playerView.player = ZapPlayer(stand)
        updateTrackButtons()
        updateTimeViews()
        if (browser) openBrowser() else playerView.showController()
        if (browser && groups) setBrowserGroups(true)
        if (menu) showAppMenu()
    }

    /** Screenshot tests (8.71): the page shown while paused. */
    @androidx.annotation.VisibleForTesting
    internal fun previewPaused() = showPausePage()

    /** Screenshot tests (8.71): a list in the panel on the right ("subs", "audio", "speed", "size", "sleep"). */
    @androidx.annotation.VisibleForTesting
    internal fun previewDrawer(what: String) {
        hidePausePage()
        playerView.showController()
        when (what) {
            "subs" -> showTracksDrawer(C.TRACK_TYPE_TEXT)
            "audio" -> showTracksDrawer(C.TRACK_TYPE_AUDIO)
            "speed" -> showSpeedDialog()
            "size" -> showAspectDrawer()
            "sleep" -> showSleepDialog()
            "timing" -> showSubtitleTiming()
        }
    }

    /** Screenshot tests: the live bar of a channel paused [behind] ms behind live, with [held] ms in the buffer. */
    @androidx.annotation.VisibleForTesting
    internal fun previewLiveBar(held: Long, behind: Long) {
        if (!::liveBar.isInitialized) return
        liveBar.visibility = View.VISIBLE
        liveBar.set(repo.state.value.settings.liveBufferMinutes.coerceAtLeast(1) * 60_000L, held, behind)
        setPillLabel(liveButton, "Live  ·  −" + clock(behind))
        liveButton.visibility = View.VISIBLE
        playerView.showController()
    }

    /** Screenshot tests: the Up next card over the picture. */
    @androidx.annotation.VisibleForTesting
    internal fun previewUpNext(next: Channel) {
        playerView.hideController()
        upNext = next
        upNextLabel = "S1 E3"
        upNextSecs = 8
    }

    /**
     * Tests: an add-on's film or episode [ch], where [stand] is in it, with the parts introdb.app
     * gave for it. Runs the check the player runs every second and returns what the skip button
     * says and where it would jump (null: no button).
     */
    @androidx.annotation.VisibleForTesting
    internal fun previewSkip(stand: Player, ch: Channel, parts: List<app.falak.player.data.SkipSegments.Part>): Pair<String, Long>? {
        playerView.hideController()
        queue = listOf(ch)
        index = 0
        skips = parts
        skipsFor = ch.id
        addonSkipTick(stand, ch)
        return if (skipIntroShown) skipLabel to skipTarget else null
    }

    /** Screenshot tests: the ambient screen over a paused video. */
    @androidx.annotation.VisibleForTesting
    internal fun previewAmbient() {
        val idx = repo.currentIndex
        ambientSlides = ambientSlides(idx.movies, idx.series, emptyMap(), emptySet())
        ambientOn = true
    }

    /**
     * Screenshot tests: "From the start" offered for the show on now; with [replaying], the show
     * already playing from its start, the controls up with "Back to live".
     */
    @androidx.annotation.VisibleForTesting
    internal fun previewStartOver(ch: Channel, replaying: Boolean) {
        val now = System.currentTimeMillis()
        if (replaying) {
            startOverOffer = null
            liveBeforeStartOver = queue to index
            liveButton.visibility = View.VISIBLE
            playerView.showController()
        } else {
            playerView.hideController()
            startOverOffer = ch to app.falak.player.data.Program(now - 38 * 60_000L, now + 22 * 60_000L, "The Big Match", "")
        }
    }

    /** Screenshot tests: paused for a prayer, with its banner. */
    @androidx.annotation.VisibleForTesting
    internal fun previewPrayer() {
        playerView.hideController()
        prayerPaused = true
        app.falak.player.PrayerAlerts.showForTest(app.falak.player.PrayerAlerts.Alert("Maghrib", "5:45 PM", 1L))
    }

    /** Finger position when a sideways swipe started (−1 = not swiping). */
    private var swipeStart = -1L

    /** 1:05:09, 4:07, or with [short] "45s" / "2m 30s". */
    internal fun clock(ms: Long, short: Boolean = false): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val sec = total % 60
        if (short) {
            return when {
                total < 60 -> "${sec}s"
                h == 0L -> if (sec == 0L) "${m}m" else "${m}m ${sec}s"
                else -> "${h}h ${m}m"
            }
        }
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(java.util.Locale.US, "%d:%02d", m, sec)
    }

    // ---- picture-in-picture ----

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Picture-in-picture shows one channel: the one being heard.
        if (dual != null) endDual(keep = heard)
        // Listen mode (phones): the sound carries on in the background instead of a small window.
        if (startListening()) return
        // (8.70, the owner: picture-in-picture "isn't the best thing on the TV": phones only.)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isTvDevice &&
            player?.isPlaying == true &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    /**
     * Android 12+: the small window opens as the Home gesture starts (smooth), when it would open
     * anyway: something playing, one screen, and Listen mode not taking over the sound. Otherwise
     * onUserLeaveHint decides, as before.
     */
    private fun pipAuto(): Boolean {
        if (isTvDevice) return false
        val p = player ?: return false
        if (!p.isPlaying || dual != null || listening || handingOff || isFinishing) return false
        val listenWanted = repo.state.value.settings.listenMode && !isTvDevice && !repo.kidsActive
        return !listenWanted
    }

    internal fun updatePipParams() {
        if (Build.VERSION.SDK_INT < 31 || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { setPictureInPictureParams(pipParams()) }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(): PictureInPictureParams {
        val vs = player?.videoSize
        var ratio = if (vs != null && vs.width > 0 && vs.height > 0) {
            vs.width * vs.pixelWidthHeightRatio / vs.height
        } else {
            16f / 9f
        }
        ratio = ratio.coerceIn(0.42f, 2.38f)
        return PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .setActions(pipActions())
            .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(pipAuto()) }
            .build()
    }

    /**
     * The small window's buttons (8.50; it had none, so nothing could be paused or changed there):
     * previous, play / pause, next — channels for live TV, episodes or the list's next item otherwise.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipActions(): List<android.app.RemoteAction> {
        fun action(code: Int, icon: Int, title: String): android.app.RemoteAction {
            val intent = Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_DO, code)
            val pending = android.app.PendingIntent.getBroadcast(
                this, code, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), title, title, pending)
        }
        val out = ArrayList<android.app.RemoteAction>()
        val several = queue.size > 1
        if (several) out += action(PIP_PREVIOUS, R.drawable.exo_styled_controls_previous, "Previous")
        out += if (player?.isPlaying == true) {
            action(PIP_TOGGLE, R.drawable.exo_styled_controls_pause, "Pause")
        } else {
            action(PIP_TOGGLE, R.drawable.exo_styled_controls_play, "Play")
        }
        if (several) out += action(PIP_NEXT, R.drawable.exo_styled_controls_next, "Next")
        return out
    }

    private var pipReceiverOn = false

    private val pipReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            when (intent?.getIntExtra(PIP_DO, 0)) {
                PIP_TOGGLE -> player?.let { p -> if (p.isPlaying) p.pause() else p.play() }
                PIP_NEXT -> zap(1)
                PIP_PREVIOUS -> zap(-1)
            }
            updatePipButtons()
        }
    }

    /** The window's play / pause button follows the player (any Android with picture-in-picture). */
    private fun updatePipButtons() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !inPip) return
        runCatching { setPictureInPictureParams(pipParams()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        // The window's buttons are heard only while it's open.
        if (isInPictureInPictureMode && !pipReceiverOn) {
            androidx.core.content.ContextCompat.registerReceiver(
                this, pipReceiver, android.content.IntentFilter(PIP_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            pipReceiverOn = true
            updatePipButtons()
        } else if (!isInPictureInPictureMode && pipReceiverOn) {
            runCatching { unregisterReceiver(pipReceiver) }
            pipReceiverOn = false
        }
        playerView.useController = !isInPictureInPictureMode
        updateTimeViews()
        // Captions are too small to read in the little window: they pause meanwhile.
        if (isInPictureInPictureMode) stopAutoCaptions() else resumeAutoCaptions()
        if (isInPictureInPictureMode) {
            if (browserOpen) {
                browserOpen = false
                browserShowGroups = false
                applyVideoArea()
                browserView.visibility = View.GONE
            }
            if (styleOpen) {
                styleOpen = false
                browserView.visibility = View.GONE
                renderAutoCaption()
            }
            bannerView.visibility = View.GONE
            hideMessage()
        } else if (lifecycle.currentState == Lifecycle.State.CREATED) {
            finish()
        }
    }

    // ---- progress & picture size ----

    /** Saves how far a movie/episode got; finished or barely started items are cleared. */
    /** Downloaded films and episodes watched to the end here, by id (with their names), to delete on leaving them. */
    private val watchedCopies = LinkedHashMap<String, String>()

    /** Deletes the saved copies watched to the end, except the one still playing. */
    private fun deleteWatchedCopies(except: String? = null) {
        val gone = watchedCopies.keys.filter { it != except }
        if (gone.isEmpty()) return
        val names = gone.mapNotNull { watchedCopies[it] }
        gone.forEach { watchedCopies.remove(it) }
        app.falak.player.OfflineCenter.deleteMany(gone)
        val text = if (names.size == 1) "Watched: “${names[0]}” deleted from Downloads" else "Watched: ${names.size} deleted from Downloads"
        android.widget.Toast.makeText(applicationContext, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    internal fun saveProgress() {
        val p = player ?: return
        val ch = queue.getOrNull(index) ?: return
        // An add-on's film or episode (8.23): where it was left, for the portal's Continue watching.
        // (Not with the playlist's: its link can change, so carrying on starts from its page.)
        if (ch.id.startsWith("addon:")) {
            val length = p.duration
            if (length > 0) {
                val at = p.currentPosition
                repo.noteAddonProgress(ch.id.removePrefix("addon:"), at, length, p.playbackState == Player.STATE_ENDED || at > length - 120_000)
            }
            return
        }
        if (ch.kind == Kind.LIVE || ch.id.startsWith("cu:")) return
        val pl = repo.currentPlaylist ?: return
        val dur = p.duration
        if (dur <= 0) return
        val pos = p.currentPosition
        val finished = p.playbackState == Player.STATE_ENDED || pos > dur - 120_000
        val show = repo.currentSeries
        val meta = metaFor(ch)
        val key = progressKey(repo.state.value.mine(pl.id), ch.id)
        // Finished: kept as watched (8.31, see Watch.done); barely started: forgotten.
        val kept = when {
            finished -> dur
            pos < 30_000 -> 0
            else -> pos
        }
        repo.saveProgress(key, kept, dur, meta, show?.seriesId.orEmpty())
        // Its saved copy goes once the player leaves it (Downloads → Delete when watched).
        if (finished && repo.state.value.settings.downloadDeleteWatched && app.falak.player.OfflineCenter.fileFor(ch.id) != null) {
            watchedCopies += ch.id to ch.name
        } else {
            watchedCopies.remove(ch.id)
        }
        // Android TV home screen row: never for hidden, locked or adult groups, nor in kids mode.
        val s = repo.state.value.settings
        val group = if (show != null && ch.kind == Kind.SERIES) show.group else ch.group
        val onHome = !repo.kidsActive && group !in repo.excludedGroups &&
            group !in s.lockedGroups[pl.id].orEmpty() && !app.falak.player.data.ADULT_GROUP.containsMatchIn(group)
        app.falak.player.data.WatchNext.update(this, key, meta, if (finished) 0 else kept, dur, onHome && !ch.id.startsWith("rec:"))
        if (finished && ch.kind == Kind.SERIES) {
            // Watched to the end: the next episode waits in Continue watching (and on the TV's
            // Play next row), and the show is followed for new episodes.
            nextEpisode()?.let { n ->
                val nextKey = progressKey(repo.state.value.mine(pl.id), n.id)
                if (repo.state.value.progress[nextKey] == null) {
                    val nm = metaFor(n)
                    repo.saveProgress(nextKey, 1, 0, nm, show?.seriesId.orEmpty())
                    app.falak.player.data.WatchNext.update(this, nextKey, nm, 1, 0, onHome, next = true)
                }
            }
            if (show != null && show.seriesId.isNotEmpty() && !repo.kidsActive) {
                repo.follow(pl.id, show, if (queue.size > 1) queue.size else 0)
            }
        }
    }

    /** Episodes are saved with the show's name and artwork so "Continue watching" looks right. */
    private fun metaFor(ch: Channel): Channel {
        val show = repo.currentSeries
        if (show == null || ch.kind != Kind.SERIES) return ch
        val episode = ch.info.split(" · ").take(2).joinToString(" ").ifBlank { ch.name }
        return ch.copy(name = "${show.name} · $episode", logo = show.logo.ifBlank { ch.logo })
    }

    // ---- rotation (phone layout) ----

    internal var tvLayout = false

    /**
     * The player turns with the phone the way the phone's own rotate setting says (Auto-rotate in
     * quick settings; with it off, Android offers a small rotate button when the phone is turned).
     * 8.10: the player's own Rotation button went (an old choice of it is no longer used).
     */
    private fun applyRotation() {
        if (tvLayout) return
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    }

    // ---- phones: brightness and volume by sliding a finger ----

    // ---- overlays ----

    // ---- audio & subtitle tracks ----

    /** [memo]: what to remember when it's picked (see TrackMemory). */
    internal class TrackOption(val label: String, val selected: Boolean, val memo: String? = null, val sub: String? = null, val select: () -> Unit)

    internal var captionsSeen = false

    /** Films and episodes: where it was when subtitles were turned on (their first line can be minutes in). */
    internal var captionWatchFrom = 0L

    internal val captionWatch = object : Runnable {
        override fun run() {
            val p = exo ?: return
            val textOn = p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            if (captionsSeen || !textOn) return
            val ch = queue.getOrNull(index)
            if (ch != null && ch.kind != Kind.LIVE) {
                // Only after three minutes of the film with not a single line.
                if (p.currentPosition - captionWatchFrom < 180_000L) {
                    handler.postDelayed(this, 30_000)
                    return
                }
                toast("No subtitles have come from this track in 3 minutes. Try another one, or Subtitles → “Open with VLC”.")
            } else {
                toast("This channel isn't sending captions right now. Try another track, or switch the player to VLC.")
            }
        }
    }

    /** Hands the stream to VLC or another player (for teletext subtitles, rare codecs, …). */
    private fun openExternally() {
        val ch = queue.getOrNull(index) ?: return
        val url = currentUrl.ifBlank { ch.url }
        val intent = app.falak.player.player.ExternalPlayer.intent(
            Uri.parse(url), ch.name, ch.userAgent.ifBlank { repo.currentPlaylist?.userAgent.orEmpty() }, ch.referrer,
        )
        try {
            handingOff = true
            // No small window on the way to the other player.
            updatePipParams()
            startActivity(intent)
        } catch (e: Exception) {
            handingOff = false
            toast("No other video player is installed. VLC for Android is free.")
        }
    }

    // ---- subtitle timing (8.72) ----

    /** What ExoPlayer's subtitles are moved by, read on its playback thread. */
    internal val subtitleTiming = app.falak.player.player.SubtitleTiming.Offset()

    // ---- online subtitles (OpenSubtitles.com) ----

    internal fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---- player controls: layout & the remote's highlight ----

    /** Dark text and icons on the white highlight. */
    private val focusInk = 0xFF121110.toInt()

    /** The accent colour picked in Settings (8.45), for the player's own views. */
    internal val accentInt: Int get() = Accents.of(repo.state.value.settings.accent).darkArgb.toInt()

    /** Phones: the row of buttons the name shares when it fits ([fitTitle]). */
    internal var titleRow: LinearLayout? = null
    internal var titleGap: View? = null
    internal var titleBelow = false

    // ---- (8.71) the page shown while paused ----

    internal var pausePage: FrameLayout? = null
    internal var pauseButtons: List<TextView> = emptyList()
    internal var pauseAt = 0
    /** A film's story and cast for the page, read once per film. */
    internal var pauseDetailsFor: String? = null
    internal var pauseDetails: app.falak.player.data.VodInfo? = null

    internal val pauseCheck = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (p.playWhenReady || p.playbackState == Player.STATE_ENDED || p.playbackState == Player.STATE_IDLE) return
            // Five seconds without a key or a touch: the controls go and the page about what's paused comes.
            val quiet = android.os.SystemClock.elapsedRealtime() - lastTouchMs
            if (quiet < PAUSE_PAGE_MS || drawerOpen() || browserOpen || menuOpen) {
                handler.postDelayed(this, 1_000)
                return
            }
            showPausePage()
        }
    }

    /** The minute the top bar's clock shows (-1: no clock); the tick redraws it when the minute turns. */
    internal var clockShownAt = -1L

    // ---- channel numbers and last channel (remote control) ----

    // ---- backup streams ----

    // ---- series: up next, skip intro ----

    private lateinit var extrasView: ComposeView
    /** The next episode, while its card is up; null otherwise. */
    internal var upNext by mutableStateOf<Channel?>(null)
    internal var upNextLabel by mutableStateOf("")
    /** Seconds until it starts by itself (null: no countdown, "Play next" only). */
    internal var upNextSecs by mutableStateOf<Int?>(null)
    /** "Keep watching" was chosen for this episode: no card, no automatic next. */
    internal var upNextDismissed: String? = null
    internal var skipIntroShown by mutableStateOf(false)
    internal var introSkippedFor: String? = null
    internal var skippingIntro = false

    // What the skip button says and where it jumps (8.25): a part from introdb.app (an add-on's
    // film or episode, see SkipSegments) or the show's learned intro.
    internal var skipLabel by mutableStateOf("Skip intro")
    internal var skipTarget = -1L
    /** "<channel id>|<kind>" of the looked-up part on offer; null for a learned intro. */
    internal var skipPart: String? = null
    /** Parts skipped, or passed over with Back, in this session: not offered again. */
    internal val skipsDone = HashSet<String>()
    internal var skips: List<app.falak.player.data.SkipSegments.Part> = emptyList()
    internal var skipsFor: String? = null
    internal var skipsJob: kotlinx.coroutines.Job? = null

    /** Set while the next episode is being started from the Up next card. */
    internal var outroOffered = false

    // Learning a show's intro: a jump forward early in an episode (one drag, or several presses
    // in a row), 20 s to 4 min long, is taken as "skip the intro" for the show's next episodes.
    internal var introFrom = -1L
    internal var introTo = -1L
    internal var introAt = 0L
    internal val saveIntro = Runnable {
        val ch = queue.getOrNull(index)
        val key = ch?.let { showKey(it) }
        val from = introFrom
        val to = introTo
        introFrom = -1L
        if (key != null && from in 0..INTRO_WINDOW_MS && to - from in 20_000L..240_000L) repo.setIntro(key, from, to)
    }

    // ---- ambient screen ----

    private var ambientOn by mutableStateOf(false)
    private var ambientSlides: List<AmbientSlide> = emptyList()
    private var pausedSecs = 0

    /** Once a second: paused long enough (and nothing else on screen)? */
    private fun ambientTick() {
        val p = player
        val resting = p != null && !p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED &&
            !browserOpen && !menuOpen && !styleOpen && upNext == null && !inPip
        pausedSecs = if (resting) pausedSecs + 1 else 0
        if (!ambientOn && pausedSecs >= AMBIENT_PAUSED_S && repo.state.value.settings.ambient) {
            val idx = repo.currentIndex
            ambientSlides = ambientSlides(idx.movies, idx.series, emptyMap(), repo.excludedGroups)
            ambientOn = true
            FreezeWatch.note("ambient screen")
        }
    }

    private fun hideAmbient() {
        ambientOn = false
        pausedSecs = 0
        playerView.showController()
    }

    // ---- prayer times ----

    /** Paused by a prayer reminder (Settings → Prayer times → Reminder and pause). */
    private var prayerPaused by mutableStateOf(false)
    private var prayerSeen = 0L

    /** A new reminder: pause what's playing, if that's what was chosen. */
    private fun onPrayer(alert: app.falak.player.PrayerAlerts.Alert?) {
        if (alert == null) {
            prayerPaused = false
            return
        }
        if (alert.at == prayerSeen) return
        prayerSeen = alert.at
        if (repo.state.value.settings.prayerMode == "pause" && dual != null) endDual(keep = 0, replay = false)
        val p = player ?: return
        if (repo.state.value.settings.prayerMode == "pause" && p.isPlaying) {
            p.pause()
            prayerPaused = true
            FreezeWatch.note("paused for prayer")
        }
    }

    private fun endPrayerPause(resume: Boolean) {
        val wasPaused = prayerPaused
        prayerPaused = false
        app.falak.player.PrayerAlerts.dismiss()
        if (resume && wasPaused) {
            val p = player ?: return
            // Live TV picks up where the channel is now, not where it stopped.
            if (queue.getOrNull(index)?.kind == Kind.LIVE) p.seekToDefaultPosition()
            p.play()
        }
    }

    // ---- subtitles look, frame rate ----

    private fun settingsFrameRate(): String = repo.state.value.settings.frameRate

    // ---- night sound ----

    /** ExoPlayer's night-sound stage (null with VLC or when it's set to Off). */
    private var nightSound: app.falak.player.player.NightSound? = null
    private var nightChecks = 0
    private var prayerJob: kotlinx.coroutines.Job? = null

    /** Night sound wanted right now: always, never, or from sunset to sunrise where the user is. */
    private fun nightNow(): Boolean = when (repo.state.value.settings.nightSound) {
        "on" -> true
        "off" -> false
        else -> app.falak.player.data.SunTimes.isDark(this)
    }

    // ---- data rate ----

    /** Bytes ExoPlayer has downloaded (VLC keeps its own count). */
    private val bytesIn = java.util.concurrent.atomic.AtomicLong()
    private val transferMeter = object : androidx.media3.datasource.TransferListener {
        override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
        override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) bytesIn.addAndGet(bytesTransferred.toLong())
        }
    }
    internal val rateSamples = ArrayDeque<Pair<Long, Long>>()
    internal var rateBps = 0L

    /** Once a second: how fast the stream is coming in, over the last few seconds. */
    private val rateTick = object : Runnable {
        override fun run() {
            val total = vlc?.readBytes() ?: bytesIn.get()
            val now = android.os.SystemClock.elapsedRealtime()
            rateSamples.addLast(now to total)
            while (rateSamples.size > 5) rateSamples.removeFirst()
            val (t0, b0) = rateSamples.first()
            rateBps = if (now > t0 && total >= b0) (total - b0) * 8_000 / (now - t0) else 0
            // The banner on screen shows it as it settles.
            val shown = bannerFor
            if (shown != null && ::bannerView.isInitialized && bannerView.visibility == View.VISIBLE) renderBanner(shown)
            seriesTick()
            sleepTick()
            hopTick()
            stillTick()
            linkTick()
            serviceTick()
            kidsTick()
            ambientTick()
            // Once a minute: night sound follows sunset and sunrise while something plays.
            if (++nightChecks % 60 == 0) nightSound?.enabled = nightNow()
            handler.postDelayed(this, 1_000)
        }
    }

    // ---- picture quality ----

    // ---- leaving for other parts of the app ----

    // ---- favorites ----

    // ---- playback speed (films and episodes) ----

    internal var speed = 1f
    internal val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    /**
     * The page shown while a channel or film opens. It sits in the player view's own overlay: over
     * the picture (ExoPlayer's and VLC's, which is drawn underneath) and the small loading ring,
     * under the controls, the banner and the messages, which stay usable while it is up.
     */
    /** The small picture's last frame while this player connects (8.61, [PreviewHandoff]). */
    internal var handoffFrame: android.widget.ImageView? = null

    internal fun time(ms: Long): String = timeFormat.format(java.util.Date(ms))

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    // ---- two channels at once ----

    /** OK went down on the remote (several screens): held, it adds a screen; let go, the channel list. */
    private var dualOkHeld = false

    /**
     * The remote with several screens. Two: Left/Right choose the picture heard, Up/Down (and CH±)
     * change its channel. Three or four (a 2×2 grid): the arrows choose the picture, CH± change
     * its channel. OK opens the channel list for it, OK held adds a screen, Back goes back to one
     * screen (the one heard).
     */
    private fun dualKey(event: KeyEvent): Boolean {
        val grid = panes.size >= 2
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    if (event.repeatCount == 0) endDual()
                    swallowUpKey = event.keyCode
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val right = event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    val next = if (grid) {
                        // The other picture in the same row (when there is one).
                        val col = heard % 2
                        val target = heard - col + (if (right) 1 else 0)
                        if (target <= panes.size) target else heard
                    } else {
                        if (right) 1 else 0
                    }
                    if (next != heard) {
                        heard = next
                        dualChanged()
                    }
                    showDualHint()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (grid) {
                        val down = event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        val target = (heard % 2) + (if (down) 2 else 0)
                        val next = when {
                            target <= panes.size -> target
                            down && 2 <= panes.size -> 2 // three screens: the one below on the left
                            else -> heard
                        }
                        if (next != heard) {
                            heard = next
                            dualChanged()
                        }
                        showDualHint()
                    } else if (event.repeatCount == 0) {
                        dualZap(if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) 1 else -1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (event.repeatCount == 0) dualZap(1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (event.repeatCount == 0) dualZap(-1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (event.repeatCount == 0) {
                        dualOkHeld = false
                    } else if (!dualOkHeld) {
                        // Held: a channel for one more screen.
                        dualOkHeld = true
                        swallowUpKey = event.keyCode
                        if (panes.size < MAX_SCREENS - 1) startPickingSecond()
                    }
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    if (event.repeatCount == 0) openBrowserForDual()
                    swallowUpKey = event.keyCode
                    return true
                }
                KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE -> {
                    showDualHint()
                    return true
                }
            }
        } else if (event.action == KeyEvent.ACTION_UP) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    // A short press: the channel list for the picture heard.
                    if (!dualOkHeld) openBrowserForDual()
                    dualOkHeld = false
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE,
                -> return true
            }
        }
        // Volume and the rest: as usual.
        return super.dispatchKeyEvent(event)
    }

    /** Screenshot tests: two-screen mode with stand-in players. */
    internal fun previewDual(main: Player, second: Player, secondChannel: Channel, heardSecond: Boolean) =
        previewScreens(main, listOf(second to secondChannel), if (heardSecond) 1 else 0)

    /** Screenshot tests: several screens (the main one and [others]) with stand-in players, [heardAt] heard. */
    internal fun previewScreens(main: Player, others: List<Pair<Player, Channel>>, heardAt: Int) {
        playerView.player = main
        for ((stand, ch) in others) {
            val d = DualPane(this, repo.http, { c -> headersFor(c) }, false) { updateDualLabels() }
            root.addView(
                d.container,
                root.indexOfChild(playerView) + 1 + panes.size,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            panes += d
            d.previewWith(stand, listOf(ch), 0)
        }
        heard = heardAt
        playerView.hideController()
        playerView.useController = false
        bannerView.visibility = View.GONE
        dualChanged()
        dualHint.visibility = View.VISIBLE
        handler.removeCallbacks(hideDualHint)
    }

    // ---- a stream that freezes is started again (8.31, see FreezeRule) ----

    private val freezeRule = app.falak.player.player.FreezeRule()

    /** (8.74) Waiting for the internet to come back (see [waitForInternet]). */
    private val internetWait = app.falak.player.player.InternetWait { internetGone() }

    /** The network had Android's "works" mark at some point while the player was open. */
    private var sawValidated = false

    /**
     * (8.74) The internet is gone: no network at all, or the network lost the "works" mark (VALIDATED) Android
     * gives it after it had it here. Some places block Android's own check, so a network that never had the mark
     * is taken as working (as before: the old error path).
     */
    private fun internetGone(): Boolean = try {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        val net = cm?.activeNetwork
        when {
            cm == null -> false
            net == null -> true
            else -> {
                val ok = cm.getNetworkCapabilities(net)
                    ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                if (ok) sawValidated = true
                sawValidated && !ok
            }
        }
    } catch (e: Exception) {
        false
    }

    /**
     * (8.74) The internet went away while [ch] played: keep its place, stop, say so, and play it again by itself
     * once the connection is back ([internetTick], every 2 s). Before: one more try, then VLC (kept for that
     * title until the app closed), then "Can't play", and nothing when the connection came back.
     */
    private fun waitForInternet(ch: Channel) {
        val p = player
        if (p != null && (ch.kind != Kind.LIVE || ch.id.startsWith("cu:"))) {
            val at = p.currentPosition
            if (at > 0) resumePositionMs = at
        }
        saveProgress()
        runCatching { p?.stop() }
        if (internetWait.waitingFor != ch.id) FreezeWatch.note("no internet: waiting")
        internetWait.start(ch.id)
        hideLoading()
        showMessage("No internet connection\nIt goes on by itself when the connection is back")
    }

    private fun internetTick() {
        val id = internetWait.tick() ?: return
        val ch = queue.getOrNull(index) ?: return
        if (ch.id != id) return
        FreezeWatch.note("internet back: playing again")
        retried = false
        playCurrent(showInfo = false)
    }
    /** (Screen tests: their stand-in players never move; nothing is started again there.) */
    internal val FREEZE_OFF = android.os.Build.FINGERPRINT == "robolectric"

    /** (8.71) Paused this long without a key or a touch: the page about what's paused comes. */
    private val PAUSE_PAGE_MS = 5_000L
    private val freezeTick = object : Runnable {
        override fun run() {
            checkPicture()
            checkFrozen()
            keepProgress()
            internetTick()
            handler.postDelayed(this, 2_000)
        }
    }

    /** (8.70) The item whose progress [keepProgress] saved last, and when. */
    internal var keptFor: String? = null
    private var keptAt = 0L

    /**
     * (8.70; the owner: films opened before the app closed "for any reason" weren't in Continue watching) The
     * progress was saved only when the player closed normally: a crash, Android closing the app or the power going
     * left nothing. Now a film or episode playing is saved once it is past 45 s (Continue watching keeps nothing
     * under 30 s), then every 2 minutes (one small write, off the main thread).
     */
    private fun keepProgress() {
        val p = player ?: return
        val ch = queue.getOrNull(index) ?: return
        if (ch.kind == Kind.LIVE || ch.id.startsWith("cu:") || !p.isPlaying) return
        val now = android.os.SystemClock.elapsedRealtime()
        val due = if (keptFor != ch.id) p.currentPosition >= 45_000 else now - keptAt >= 120_000
        if (!due) return
        keptFor = ch.id
        keptAt = now
        saveProgress()
    }

    /** The screen shows Dolby Vision (asked when ExoPlayer is made). */
    private var screenDolby = false
    /** Titles already told their Dolby Vision colours can't be right here (once each). */
    private val toldDolby = HashSet<String>()

    /** A picture was drawn for the item playing (ExoPlayer); when sound began without one. */
    private var frameShown = false
    private var soundSinceMs = 0L

    /**
     * Sound and subtitles but a black screen (8.51, the owner): ExoPlayer took the picture but never
     * drew a frame (a decoder that accepts it and shows nothing: some HEVC 10-bit, Dolby Vision, MPEG-2
     * or 4K on boxes that can't). After [NO_PICTURE_MS] of sound the item moves to VLC, at the same place.
     */
    private fun checkPicture() {
        // Only while the picture is on screen: in the background (Listen mode, screen off) there is none to draw.
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            soundSinceMs = 0L
            vlcSoundSinceMs = 0L
            return
        }
        vlc?.let { checkVlcPicture(it) }
        val p = exo ?: return
        val ch = queue.getOrNull(index) ?: return
        if (engine == Engine.VLC || frameShown || castingTo != null || dual != null || NoPicture.has(ch.id)) return
        val hasVideo = p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        if (!hasVideo || !p.isPlaying) {
            soundSinceMs = 0L
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (soundSinceMs == 0L) {
            soundSinceMs = now
            return
        }
        if (now - soundSinceMs >= NO_PICTURE_MS) noPictureSwitch(ch, "no frame in ${(now - soundSinceMs) / 1000} s")
    }

    /**
     * VLC with the hardware decoder and still no picture output after [NO_PICTURE_MS] of sound (8.52:
     * VLC used the same decoder that showed black): the title plays again with VLC decoding it itself.
     */
    private var vlcSoundSinceMs = 0L

    private fun checkVlcPicture(v: VlcPlayer) {
        val ch = queue.getOrNull(index) ?: return
        if (NoPicture.has(ch.id) || castingTo != null || dual != null || !v.isPlaying || v.vouts > 0 || !v.hasVideo()) {
            vlcSoundSinceMs = 0L
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (vlcSoundSinceMs == 0L) {
            vlcSoundSinceMs = now
            return
        }
        if (now - vlcSoundSinceMs < NO_PICTURE_MS) return
        vlcSoundSinceMs = 0L
        NoPicture.note(ch.id, null)
        FreezeWatch.note("no picture with VLC's hardware decoding: VLC decoding itself")
        if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) resumePositionMs = v.currentPosition
        saveProgress()
        showMessage("No picture · Trying again…")
        playCurrent(showInfo = false)
    }

    private fun noPictureSwitch(ch: Channel, why: String, picture: androidx.media3.common.Format? = null) {
        if (NoPicture.has(ch.id) || engine == Engine.VLC || queue.getOrNull(index)?.id != ch.id) return
        NoPicture.note(ch.id, picture ?: exo?.videoFormat)
        FreezeWatch.note("no picture with ${engine.short} ($why): VLC")
        player?.let { p -> if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) resumePositionMs = p.currentPosition }
        saveProgress()
        retried = false
        showMessage("No picture with this player · Trying VLC…")
        playCurrent(showInfo = false)
    }

    private fun checkFrozen() {
        val p = player ?: return
        val ch = queue.getOrNull(index) ?: return
        val state = p.playbackState
        // A torrent waits for its pieces (its own window says how it's going): not a freeze.
        val torrent = ch.id.startsWith("addon:") && currentUrl.contains("127.0.0.1")
        val watching = p.playWhenReady && castingTo == null && dual == null && !torrent &&
            state != Player.STATE_IDLE && state != Player.STATE_ENDED
        val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && liveBeforeStartOver == null
        val action = freezeRule.step(
            now = android.os.SystemClock.elapsedRealtime(),
            itemId = ch.id,
            watching = watching,
            buffering = state == Player.STATE_BUFFERING,
            ready = state == Player.STATE_READY,
            playing = p.isPlaying,
            position = p.currentPosition,
            moves = exo != null,
            started = wasReady,
            live = live,
        )
        // (8.74) Stuck because the internet went away: wait for it instead of restarting or giving up.
        if (action != app.falak.player.player.FreezeRule.Action.NONE && internetWait.goneNow()) {
            waitForInternet(ch)
            return
        }
        when (action) {
            app.falak.player.player.FreezeRule.Action.RESTART -> {
                FreezeWatch.note("stuck: started again")
                showMessage("Reconnecting…")
                retried = false
                if (live) {
                    handler.post { playCurrent(showInfo = false) }
                } else if (exo != null) {
                    // A film or episode: opened again where it was.
                    val at = p.currentPosition
                    p.stop()
                    p.prepare()
                    p.seekTo(at)
                    p.playWhenReady = true
                }
            }
            app.falak.player.player.FreezeRule.Action.GIVE_UP -> {
                FreezeWatch.note("stuck: gave up")
                val what = if (ch.kind == Kind.LIVE) "channel" else "video"
                val hint = if (engine != Engine.VLC) "\nTry another channel, or the ${engine.short} button below → VLC" else "\nTry another channel"
                showMessage("This $what keeps freezing$hint")
            }
            app.falak.player.player.FreezeRule.Action.NONE -> {}
        }
    }

    // ---- a lighter version when the stream keeps stalling (merged duplicates) ----

    private var wasReady = false
    private val stalls = ArrayDeque<Long>()

    private fun onStall() {
        val ch = queue.getOrNull(index) ?: return
        if (ch.kind != Kind.LIVE || dual != null) return
        val versions = repo.currentIndex.versions[ch.id] ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        stalls.addLast(now)
        while (stalls.isNotEmpty() && now - stalls.first() > 60_000L) stalls.removeFirst()
        if (stalls.size < 3) return
        fun base(u: String) = u.removeSuffix(".m3u8").removeSuffix(".ts")
        val playing = versions.indexOfFirst { base(it.url) == base(currentUrl) }.coerceAtLeast(0)
        val rank = app.falak.player.data.qualityRank(versions[playing])
        val next = versions.drop(playing + 1).firstOrNull { app.falak.player.data.qualityRank(it) < rank } ?: return
        stalls.clear()
        wasReady = false
        FreezeWatch.note("lighter version after stalls")
        val label = next.tidyQuality ?: app.falak.player.data.Tidy.qualityLabel(next.name)
        showMessage("Switching to a lighter version" + (label?.let { " ($it)" } ?: "") + " for smoother playback…")
        retried = false
        handler.post { playCurrent(showInfo = false, overrideUrl = next.url) }
    }

    // ---- service report (Settings → Playlists & TV guide) ----

    /** When the live channel being started was chosen (elapsedRealtime); 0 once it plays or fails. */
    private var serviceStartAt = 0L
    private var serviceStartFor: String? = null
    /** Live TV watched since it was last written down. */
    private var serviceWatchedMs = 0L
    private var serviceTicks = 0
    private var lastSeekAt = 0L

    /** Live channels only: films and episodes start and stop to load differently (seeking, big files). */
    private fun countsForService(ch: Channel?): Boolean = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && dual == null

    private fun serviceLog(change: (app.falak.player.data.ServiceLog) -> app.falak.player.data.ServiceLog) {
        val id = repo.currentPlaylist?.id ?: return
        app.falak.player.data.ServiceLogStore.update(filesDir, id, change)
    }

    private fun serviceStarting(ch: Channel) {
        if (!countsForService(ch)) {
            serviceStartAt = 0L
            return
        }
        // Tried again in another format or from a backup copy: still the same start.
        if (ch.id != serviceStartFor || serviceStartAt == 0L) {
            serviceStartFor = ch.id
            serviceStartAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    private fun serviceReady() {
        val at = serviceStartAt
        if (at == 0L) return
        serviceStartAt = 0L
        val took = android.os.SystemClock.elapsedRealtime() - at
        if (took in 0L..60_000L) serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), startMs = took) }
    }

    private fun serviceStall() {
        if (!countsForService(queue.getOrNull(index))) return
        if (android.os.SystemClock.elapsedRealtime() - lastSeekAt < 3_000L) return
        serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), stalls = 1) }
    }

    private fun serviceFailed(ch: Channel) {
        serviceStartAt = 0L
        if (!countsForService(ch)) return
        serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), failed = ch.name) }
    }

    /** Once a second: live TV watched, written down every minute (and to the file every 5). */
    private fun serviceTick() {
        if (player?.isPlaying == true && countsForService(queue.getOrNull(index))) serviceWatchedMs += 1_000L
        serviceTicks++
        if (serviceTicks % 60 == 0) flushWatched()
        if (serviceTicks % 300 == 0) {
            val dir = filesDir
            Thread { app.falak.player.data.ServiceLogStore.save(dir) }.start()
        }
    }

    private fun flushWatched() {
        val ms = serviceWatchedMs
        if (ms <= 0L) return
        serviceWatchedMs = 0L
        serviceLog { app.falak.player.data.ServiceReport.add(it, System.currentTimeMillis(), watchedMs = ms) }
    }

    // ---- kids screen time ----

    /** Kids' time ran out but what's on ends soon: it finishes, then this stops playing. */
    internal var kidsFinishing: app.falak.player.data.KidsTime.Block? = null
    /** For a live programme: when it ends (epoch ms); 0 = when the film or episode ends. */
    private var kidsFinishAt = 0L
    private var kidsWarned = false

    /** Once a second in the Kids profile: time watched, "10 minutes left", and time up or bedtime. */
    private fun kidsTick() {
        if (!repo.kidsActive) return
        val p = player
        if (p?.isPlaying == true) app.falak.player.data.KidsClock.watched(this, 1_000L)
        val st = app.falak.player.data.KidsClock.state(this, repo.state.value.settings)
        val left = st.minutesLeft
        if (left != null && left in 1..10 && !kidsWarned && st.block == null) {
            kidsWarned = true
            android.widget.Toast.makeText(this, if (left == 1) "1 minute of watching left today" else "$left minutes of watching left today", android.widget.Toast.LENGTH_LONG).show()
        }
        val block = st.block ?: return
        val waiting = kidsFinishing
        if (waiting != null) {
            if (kidsFinishAt > 0L && System.currentTimeMillis() >= kidsFinishAt) kidsStop(waiting)
            return
        }
        // What's on ends soon: it finishes first.
        val ch = queue.getOrNull(index)
        val wall = System.currentTimeMillis()
        if (ch != null && p != null) {
            if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:")) {
                val rest = p.duration - p.currentPosition
                if (p.duration > 0 && rest in 0L..app.falak.player.data.KidsTime.GRACE_MS) {
                    kidsFinishing = block
                    kidsFinishAt = 0L
                    android.widget.Toast.makeText(this, "That's all after this one", android.widget.Toast.LENGTH_LONG).show()
                    return
                }
            } else {
                val prog = repo.epg.value[ch.epgKey]?.firstOrNull { wall >= it.start && wall < it.stop }
                if (prog != null && prog.stop - wall in 0L..app.falak.player.data.KidsTime.GRACE_MS) {
                    kidsFinishing = block
                    kidsFinishAt = prog.stop
                    android.widget.Toast.makeText(this, "That's all after “${prog.title}”", android.widget.Toast.LENGTH_LONG).show()
                    return
                }
            }
        }
        kidsStop(block)
    }

    private fun kidsStop(block: app.falak.player.data.KidsTime.Block) {
        kidsFinishing = null
        FreezeWatch.note("kids screen time: stopped")
        app.falak.player.data.KidsClock.flush(this)
        saveProgress()
        app.falak.player.data.KidsClock.stop(block)
        finish()
    }

    // ---- half-time hop (8.42) ----

    /** Zapped away for a while: back to [id] (the [at]th of [list]) at [until] (wall clock). */
    internal class Hop(val list: List<Channel>, val at: Int, val id: String, val name: String, val until: Long)

    internal var hop: Hop? = null

    internal fun updateHopButton() {
        if (!::hopButton.isInitialized) return
        val ch = queue.getOrNull(index)
        val live = ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
        val h = hop
        val v = if (h != null || (live && dual == null && !inPip)) View.VISIBLE else View.GONE
        val changed = hopButton.visibility != v
        hopButton.visibility = v
        val label = if (h == null) {
            HOP_LABEL
        } else {
            val left = ((h.until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            "Back in " + if (left >= 60) "${(left + 59) / 60} min" else "$left s"
        }
        if (hopButton.tag != label) setPillLabel(hopButton, label)
        if (changed && ::sleepButton.isInitialized) {
            if (tvLayout) fitTvPills() else fitPills()
        }
    }

    private fun hopClicked() {
        val h = hop
        if (h != null) {
            android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Back to ${h.name} at ${time(h.until)}")
                .setItems(arrayOf("Go back now", "Stay here (cancel)")) { d, which ->
                    d.dismiss()
                    if (which == 0) hopBack() else hop = null
                    updateHopButton()
                }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val ch = queue.getOrNull(index) ?: return
        val wall = System.currentTimeMillis()
        val choices = ArrayList<Pair<String, Long>>()
        for (m in listOf(5, 10, 15, 20)) choices += "In $m minutes" to wall + m * 60_000L
        // The guide: when this channel's next programme starts (the match after the studio talk).
        val progs = repo.epg.value[ch.epgKey]
        val nextStart = progs?.firstOrNull { wall >= it.start && wall < it.stop }?.stop ?: progs?.firstOrNull { it.start > wall }?.start
        val next = progs?.firstOrNull { it.start == nextStart }
        if (nextStart != null && nextStart - wall in 60_000L..4 * 3_600_000L) {
            choices += (if (next != null) "When “${next.title}” starts (${time(nextStart)})" else "When the next programme starts (${time(nextStart)})") to nextStart
        }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Watch something else, then back to ${ch.name}")
            .setItems(choices.map { it.first }.toTypedArray()) { d, which ->
                d.dismiss()
                val until = choices[which].second
                hop = Hop(queue, index, ch.id, ch.name, until)
                updateHopButton()
                Toast.makeText(this, "Back to ${ch.name} at ${time(until)}. Change channel as you like.", Toast.LENGTH_LONG).show()
                openBrowser()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    /** Once a second: the time left on the button, and back when it's time. */
    private fun hopTick() {
        val h = hop ?: return
        if (System.currentTimeMillis() >= h.until) hopBack() else updateHopButton()
    }

    private fun hopBack() {
        val h = hop ?: return
        hop = null
        updateHopButton()
        // Already there, stopped by the sleep timer or "Still watching?": nothing to do.
        if (queue.getOrNull(index)?.id == h.id || sleptByTimer || h.at !in h.list.indices) return
        saveProgress()
        rememberPrevious()
        queue = h.list
        repo.playQueue = h.list
        index = h.at
        retried = false
        resumePositionMs = C.TIME_UNSET
        playCurrent(showInfo = true)
        Toast.makeText(this, "Back to ${h.name}", Toast.LENGTH_SHORT).show()
    }

    // ---- hand-off and the second screen (8.42) ----

    /** What plays here, as a linked device would play it (null for what only this device can open). */
    private fun handItem(): app.falak.player.data.HandItem? {
        val ch = queue.getOrNull(index) ?: return null
        val pl = repo.currentPlaylist ?: return null
        if (!app.falak.player.data.Handoff.canHand(ch, pl.isPortal)) return null
        val p = player
        val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
        val state = repo.state.value
        val seriesId = repo.currentSeries?.seriesId?.takeIf { ch.kind == Kind.SERIES }
            ?: state.progress[progressKey(state.mine(pl.id), ch.id)]?.seriesId.orEmpty()
        return app.falak.player.data.HandItem(
            playlist = app.falak.player.data.SyncMerge.syncId(state, pl.id),
            channel = ch,
            pos = if (live) 0 else p?.currentPosition?.coerceAtLeast(0) ?: 0,
            dur = if (live) 0 else p?.duration?.takeIf { it > 0 } ?: 0,
            seriesId = seriesId,
        )
    }

    internal fun updateHandoffButton() {
        if (!::handoffButton.isInitialized) return
        val sync = autoSync
        val ch = queue.getOrNull(index)
        val show = ch != null && dual == null && castingTo == null && !inPip && sync.runningKey != null && sync.anyNearby &&
            app.falak.player.data.Handoff.canHand(ch, repo.currentPlaylist?.isPortal == true)
        val v = if (show) View.VISIBLE else View.GONE
        if (handoffButton.visibility != v) {
            handoffButton.visibility = v
            if (tvLayout) fitTvPills() else fitPills()
        }
    }

    private fun handoffClicked() {
        val devices = autoSync.nearby()
        when (devices.size) {
            0 -> toast("No linked device found on this Wi-Fi. Open The Player on it and try again.")
            1 -> handTo(devices[0].first, devices[0].second)
            else -> android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Play this on")
                .setItems(devices.map { it.first }.toTypedArray()) { d, which ->
                    d.dismiss()
                    handTo(devices[which].first, devices[which].second)
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    /** Sends what plays to [name]; once it plays there, it stops here. */
    private fun handTo(name: String, address: String) {
        val item = handItem() ?: return toast("This can't play on another device")
        saveProgress()
        Toast.makeText(this, "Sending to $name…", Toast.LENGTH_SHORT).show()
        val sync = autoSync
        Thread({
            val answer = sync.ask(address, app.falak.player.data.LinkAsk("play", System.currentTimeMillis(), item = item))
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (answer.ok) {
                    Toast.makeText(this, "Playing on $name", Toast.LENGTH_SHORT).show()
                    FreezeWatch.note("handed to another device")
                    finish()
                } else {
                    toast("$name: ${answer.message}")
                }
            }
        }, "handoff").start()
    }

    /** Once a second: what plays, for a linked phone's second screen; the hand-off button. */
    private fun linkTick() {
        updateHandoffButton()
        // The top bar's clock (8.45), when the minute turns while the controls are up.
        if (clockShownAt >= 0 && clockShownAt != System.currentTimeMillis() / 60_000 && playerView.isControllerFullyVisible) updateTopBar()
        val item = handItem()
        if (item == null) {
            repo.handNow = null
            return
        }
        val ch = item.channel
        val wall = System.currentTimeMillis()
        val progs = if (ch.kind == Kind.LIVE) repo.epg.value[ch.epgKey] else null
        val now = progs?.firstOrNull { wall >= it.start && wall < it.stop }
        val next = progs?.firstOrNull { it.start >= (now?.stop ?: wall) }
        repo.handNow = app.falak.player.data.NowState(
            item = item,
            playing = player?.playWhenReady == true && !sleptByTimer,
            now = now?.let { app.falak.player.data.HandProgram(it.start, it.stop, it.title, it.desc.take(600)) },
            next = next?.let { app.falak.player.data.HandProgram(it.start, it.stop, it.title, it.desc.take(300)) },
        )
    }

    // ---- still watching? (8.42) ----

    /** The last key or touch (elapsed time). */
    internal var lastTouchMs = android.os.SystemClock.elapsedRealtime()
    private var stillDialog: android.app.AlertDialog? = null
    private var stillLeft = 0

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouchMs = android.os.SystemClock.elapsedRealtime()
    }

    /** Once a second: hours without a key or touch → ask; a minute without an answer → stop. */
    private fun stillTick() {
        val d = stillDialog
        if (d != null) {
            stillLeft--
            if (stillLeft <= 0) {
                stillDialog = null
                runCatching { d.dismiss() }
                stillStop()
            } else {
                d.setMessage(stillText())
            }
            return
        }
        val hours = repo.state.value.settings.stillWatchingHours
        val now = android.os.SystemClock.elapsedRealtime()
        // Paused, stopped or sent to a Chromecast: nothing is used up here; the count starts again.
        if (hours <= 0 || sleptByTimer || castingTo != null || inPip || player?.playWhenReady != true) {
            lastTouchMs = now
            return
        }
        if (now - lastTouchMs < hours * 3_600_000L) return
        showStillDialog()
    }

    private fun showStillDialog() {
        stillLeft = STILL_ANSWER_S
        stillDialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Still watching?")
            .setMessage(stillText())
            .setPositiveButton("Keep watching") { _, _ ->
                stillDialog = null
                lastTouchMs = android.os.SystemClock.elapsedRealtime()
            }
            .setNegativeButton("Stop") { _, _ ->
                stillDialog = null
                stillStop()
            }
            .setOnCancelListener {
                // Back: as Keep watching (someone is there).
                stillDialog = null
                lastTouchMs = android.os.SystemClock.elapsedRealtime()
            }
            .show()
    }

    private fun stillText() = "Nothing pressed for a while. It stops in $stillLeft s to save your data and your provider's connection."

    private fun stillStop() {
        FreezeWatch.note("still watching: no answer, stopped")
        if (dual != null) endDual(keep = 0, replay = false)
        stopForNow("Stopped: nobody seemed to be watching\n${if (tvLayout) "OK" else "Play"} carries on")
        lastTouchMs = android.os.SystemClock.elapsedRealtime()
    }

    // ---- sleep timer ----

    /** Stopped by the sleep timer: the message is up and OK carries on. */
    private var sleptByTimer = false

    /** The fade's volume as last set (1 = full). */
    private var sleepVolume = 1f

    private fun updateSleepButton() {
        if (!::sleepButton.isInitialized) return
        val label = SleepTimer.buttonLabel(android.os.SystemClock.elapsedRealtime())
        if (sleepButton.tag != label) setPillLabel(sleepButton, label)
    }

    internal fun showSleepDialog() {
        val ch = queue.getOrNull(index) ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        val choices = ArrayList<Pair<String, () -> Unit>>()
        if (SleepTimer.isOn) choices += "Off" to { SleepTimer.cancel() }
        val live = ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")
        if (!live) {
            val what = when (ch.kind) {
                Kind.SERIES -> "episode"
                Kind.MOVIE -> "film"
                else -> "programme"
            }
            choices += "At the end of this $what" to { SleepTimer.endOf(ch.id, "End of this $what") }
        } else {
            // The programme on now, from the guide: stop when it ends.
            val wall = System.currentTimeMillis()
            val prog = repo.epg.value[ch.epgKey]?.firstOrNull { wall >= it.start && wall < it.stop }
            if (prog != null && prog.stop - wall in 2 * 60_000L..6 * 3_600_000L) {
                choices += "At the end of “${prog.title}” (${time(prog.stop)})" to {
                    SleepTimer.at(android.os.SystemClock.elapsedRealtime() + (prog.stop - System.currentTimeMillis()), "End of the programme")
                }
            }
        }
        for (m in listOf(15, 30, 45, 60, 90, 120)) {
            val label = when (m) {
                60 -> "In 1 hour"
                90 -> "In 1½ hours"
                120 -> "In 2 hours"
                else -> "In $m minutes"
            }
            choices += label to { SleepTimer.after(m, android.os.SystemClock.elapsedRealtime()) }
        }
        val title = when (SleepTimer.mode) {
            SleepTimer.Mode.OFF -> "Sleep timer"
            SleepTimer.Mode.END_OF_ITEM -> "Sleep timer · ${SleepTimer.label}"
            SleepTimer.Mode.AT_TIME -> "Sleep timer · stops at ${time(System.currentTimeMillis() + (SleepTimer.remaining(now) ?: 0L))}"
        }
        // (8.71) In the panel on the right, like every list of the player.
        openDrawer(title, choices.map { (label, act) ->
            PlayerDrawer.Row(label, muted = label == "Off") {
                act()
                if (dual == null && !SleepTimer.isOn) setSleepVolume(1f)
                updateSleepButton()
            }
        })
    }

    /** Once a second: the button's time left, the fade over the last minute, and the stop. */
    private fun sleepTick() {
        updateSleepButton()
        val now = android.os.SystemClock.elapsedRealtime()
        if (!SleepTimer.isOn) {
            if (dual == null) setSleepVolume(1f)
            return
        }
        // Set every second while it runs: a new stream (or player) starts at full volume.
        if (dual == null) setSleepVolume(SleepTimer.volume(now), always = true)
        if (SleepTimer.due(now)) sleepStop()
    }

    private fun setSleepVolume(v: Float, always: Boolean = false) {
        if (v == sleepVolume && !always) return
        sleepVolume = v
        exo?.volume = v
        vlc?.setLevel(v)
    }

    /** Time's up: what plays stops (a live channel lets go of its connection) and the screen may sleep. */
    private fun sleepStop() {
        SleepTimer.cancel()
        FreezeWatch.note("sleep timer stopped playback")
        stopForNow("Stopped by the sleep timer\n${if (tvLayout) "OK" else "Play"} carries on")
    }

    /** What plays stops (a live channel lets go of its connection), [message] shows, and OK carries on. */
    private fun stopForNow(message: String) {
        saveProgress()
        val ch = queue.getOrNull(index)
        val p = player
        if (ch != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) {
            p?.stop()
            releaseShift()
        } else {
            p?.pause()
        }
        stopAutoCaptions()
        if (dual == null) setSleepVolume(1f)
        sleptByTimer = true
        playerView.keepScreenOn = false
        playerView.hideController()
        showMessage(message)
        updateSleepButton()
    }

    private fun wakeFromSleep() {
        sleptByTimer = false
        playerView.keepScreenOn = true
        hideMessage()
        val ch = queue.getOrNull(index) ?: return
        if (ch.kind == Kind.LIVE && !ch.id.startsWith("cu:")) {
            playCurrent(showInfo = true)
        } else {
            player?.play()
            resumeAutoCaptions()
        }
    }

    // ---- start over ----

    // ---- pause & rewind live TV ----

    // ---- recording ----

    // ---- remote buttons given a job (Settings → Remote buttons) ----

    // ---- Subscription watch: why a channel was refused ----

    /** The stream that failed for good, while its explanation is being looked up. */
    private var failedUrl: String? = null

    /**
     * Xtream logins: asks the provider about the account, and when it explains the refusal (every
     * connection in use, the subscription ended or suspended) says so instead of a bare error.
     */
    private fun explainRefusal() {
        // A combined playlist: the account of the playlist this channel came from.
        val pl = repo.currentPlaylist?.let { cur -> queue.getOrNull(index)?.let { repo.sourceOf(cur, it.id) } ?: cur } ?: return
        val api = repo.xtreamFor(pl) ?: return
        val url = currentUrl
        failedUrl = url
        lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) { runCatching { api.account() }.getOrNull() } ?: return@launch
            val a = read.copy(who = app.falak.player.data.Accounts.owner(pl))
            app.falak.player.data.AccountStore.put(applicationContext, pl.id, a)
            val format = android.text.format.DateFormat.getMediumDateFormat(this@PlayerActivity)
            val why = app.falak.player.data.Accounts.refusal(a, System.currentTimeMillis()) { format.format(java.util.Date(it)) }
                ?: return@launch
            if (failedUrl == url && !isFinishing) showMessage(why)
        }
    }

    // ---- Home's "For this hour" ----

    /** The live channel still playing two minutes on: noted on this device (never sent anywhere). */
    private val noteHabit = Runnable {
        val ch = queue.getOrNull(index)
        val pl = repo.currentPlaylist
        if (ch != null && pl != null && ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && player?.isPlaying == true) {
            val key = repo.state.value.mine(pl.id)
            val dir = filesDir
            Thread { Habits.record(dir, key, ch.id) }.start()
        }
    }

    // ---- Auto captions ----

    // ---- Caption style: the look of captions (and auto captions' place and lines), as you watch ----

    /** Screenshot tests: auto captions over the picture. */
    @androidx.annotation.VisibleForTesting
    internal fun previewAutoCaptions(text: String) {
        playerView.hideController()
        autoCapsOn = true
        showAutoCaption(Word.of(text))
    }

    /** Screenshot tests: the caption style panel. */
    @androidx.annotation.VisibleForTesting
    internal fun previewCaptionStyle() = showCaptionStyle()

    /** Screenshot tests: a pick in the caption style panel. */
    @androidx.annotation.VisibleForTesting
    internal fun previewCaptionChange(change: (Settings) -> Settings) = changeCaptionStyle(change)

    /** Screenshot tests: a picture of this shape ([ratio]: width / height), in the Fit/Fill/Zoom mode [aspectMode]. */
    @androidx.annotation.VisibleForTesting
    internal fun previewPicture(ratio: Float, aspectMode: Int = 0) {
        aspect = aspectMode
        playerView.resizeMode = resizeModes[aspect]
        playerView.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)?.setAspectRatio(ratio)
    }

    /** Screenshot tests: the stream's own captions saying [text]. */
    @androidx.annotation.VisibleForTesting
    internal fun previewStreamCaptions(text: String) {
        playerView.hideController()
        streamCuesShowing = text.isNotEmpty()
        playerView.subtitleView?.setCues(
            if (text.isEmpty()) emptyList() else listOf(androidx.media3.common.text.Cue.Builder().setText(text).build()),
        )
    }

    /** Tests: the two caption views (the stream's, auto captions'). */
    @androidx.annotation.VisibleForTesting
    internal fun captionViews(): Pair<androidx.media3.ui.SubtitleView?, androidx.media3.ui.SubtitleView> = playerView.subtitleView to autoCapsView

    // ---- Listen mode ----

    private fun screenOn(): Boolean =
        getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: true

    /**
     * Phones with Listen mode on, leaving the player (Home, another app) or turning the screen off
     * while something plays: the sound carries on in ListenService, and this player lets go of the
     * stream. Coming back (onStart) takes it back. False when it doesn't apply.
     */
    private fun startListening(): Boolean {
        if (listening) return true
        if (isFinishing) return false
        val ch = queue.getOrNull(index) ?: return false
        val p = player ?: return false
        if (!repo.state.value.settings.listenMode || isTvDevice || inPip || dual != null || handingOff || repo.kidsActive) return false
        if (p.playerError != null || !p.playWhenReady || currentUrl.isBlank()) return false
        val live = ch.kind == Kind.LIVE
        val now = System.currentTimeMillis()
        val onNow = if (live) repo.epg.value[ch.epgKey]?.firstOrNull { now >= it.start && now < it.stop }?.title.orEmpty() else ""
        val language = exo?.currentTracks?.groups
            ?.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
        val (ua, referrer) = headersFor(ch)
        val item = app.falak.player.ListenService.Item(
            url = currentUrl,
            title = ch.name,
            subtitle = onNow,
            userAgent = ua,
            referrer = referrer,
            position = if (live) C.TIME_UNSET else p.currentPosition,
            live = live,
            audioLanguage = language,
            index = index,
        )
        if (!app.falak.player.ListenService.start(this, item)) return false
        listening = true
        FreezeWatch.note("listen mode")
        // The service connects once this player has let go (one connection at a time).
        releasePlayer()
        return true
    }

    // ---- mini player ----

    /**
     * Back from a live channel that is playing: it carries on small over the lists (Settings →
     * Mini player). This player lets go of the stream first, as many providers allow one
     * connection at a time.
     */
    // ---- the screen lock (phones, 8.28) ----

    /** Touches do nothing until the lock is pressed again (Back too); the picture and sound go on. */
    private fun lockScreen() {
        if (locked) return
        locked = true
        playerView.hideController()
        playerView.useController = false
        val shield = FrameLayout(this).apply {
            isClickable = true
            setOnClickListener { showUnlockPill() }
        }
        val pill = pill("Tap to unlock", R.drawable.ic_pl_lock_open) { unlockScreen() }
        shield.addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(18) })
        root.addView(shield, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        lockShield = shield
        unlockPill = pill
        showUnlockPill()
    }

    /** Screen tests: the lock and the stream info window, as if pressed. */
    /** Screen tests (8.42): the hand-off button as if a linked TV were near, and a hop 12 minutes from its end. */
    internal fun previewHop(): Pair<String, String> {
        val ch = queue.getOrNull(index) ?: return "" to ""
        handoffButton.visibility = View.VISIBLE
        hop = Hop(queue, index, ch.id, ch.name, System.currentTimeMillis() + 12 * 60_000L - 1_000)
        updateHopButton()
        if (tvLayout) fitTvPills() else fitPills()
        playerView.showController()
        return (hopButton.tag as? String).orEmpty() to (handoffButton.tag as? String).orEmpty()
    }

    /** Screen tests (8.45): the channel banner as it shows now (its text, to check what's in it). */
    internal fun previewBanner(): String {
        playerView.hideController()
        val ch = queue.getOrNull(index) ?: return ""
        renderBanner(ch)
        bannerView.visibility = View.VISIBLE
        handler.removeCallbacks(hideBanner)
        return bannerView.text.toString()
    }

    /** Screen tests: "Still watching?" as it asks. */
    internal fun askStillWatchingForTest(): Boolean {
        playerView.hideController()
        showStillDialog()
        return stillDialog != null
    }

    internal fun lockForTest(): Boolean {
        lockScreen()
        return locked && lockShield != null
    }

    internal fun streamInfoForTest(): String {
        unlockScreen()
        showStreamInfo()
        return streamInfoText().toString()
    }

    private fun showUnlockPill() {
        val pill = unlockPill ?: return
        pill.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlockPill)
        handler.postDelayed(hideUnlockPill, 3_000)
    }

    private fun unlockScreen() {
        handler.removeCallbacks(hideUnlockPill)
        lockShield?.let { root.removeView(it) }
        lockShield = null
        unlockPill = null
        locked = false
        playerView.useController = true
        playerView.showController()
    }

    // ---- sound timing (8.29) ----

    /** What ExoPlayer's sound clock is moved by, read on its playback thread. */
    private val soundTiming = app.falak.player.player.SoundTiming.Offset()

    private fun applySoundTiming(ms: Int) {
        soundTiming.us = ms * 1000L
        vlc?.setAudioDelay(ms)
    }

    /** Player → Sound timing: the sound earlier or later in steps of 50 ms, heard at once, kept for this device. */
    internal fun showSoundTiming() {
        var ms = repo.state.value.settings.audioDelayMs
        val themed = android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        val value = TextView(themed).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(4))
        }
        val hint = TextView(themed).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            alpha = 0.7f
            gravity = Gravity.CENTER
            setPadding(dp(20), 0, dp(20), dp(12))
            text = "Lips move after you hear the words: sound later. Words come after the lips (a soundbar): sound earlier."
        }
        fun show() {
            value.text = app.falak.player.player.SoundTiming.label(ms)
        }
        fun step(by: Int) {
            ms = app.falak.player.player.SoundTiming.clamp(ms + by)
            show()
            applySoundTiming(ms)
            val keep = ms
            repo.updateSettings { it.copy(audioDelayMs = keep) }
        }
        val earlier = android.widget.Button(themed).apply { text = "− Earlier"; setOnClickListener { step(-50) } }
        val reset = android.widget.Button(themed).apply { text = "In step"; setOnClickListener { step(-ms) } }
        val later = android.widget.Button(themed).apply { text = "Later +"; setOnClickListener { step(50) } }
        val buttons = LinearLayout(themed).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            for (b in listOf(earlier, reset, later)) addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        val box = LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
            addView(value)
            addView(hint)
            addView(buttons)
        }
        show()
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Sound timing")
            .setView(box)
            .setNegativeButton("Done", null)
            .create()
            .apply { setOnShowListener { later.requestFocus() } }
            .show()
    }

    // ---- stream info (8.28) ----

    /** Player → Stream info: what is playing, in figures, kept up to date each second. */
    private fun showStreamInfo() {
        val text = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tvLayout) 16f else 15f)
            typeface = ResourcesCompat.getFont(this@PlayerActivity, R.font.inter_medium)
            setLineSpacing(0f, 1.3f)
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        val dialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Stream info")
            .setView(text)
            .setNegativeButton("Close", null)
            .create()
        val tick = object : Runnable {
            override fun run() {
                text.text = streamInfoText()
                if (dialog.isShowing) handler.postDelayed(this, 1_000)
            }
        }
        dialog.setOnShowListener { handler.post(tick) }
        dialog.setOnDismissListener { handler.removeCallbacks(tick) }
        dialog.show()
    }

    private fun streamInfoText(): CharSequence {
        val ch = queue.getOrNull(index)
        val p = player
        val v = exo?.videoFormat
        val a = exo?.audioFormat
        val size = p?.videoSize
        val lines = app.falak.player.player.StreamInfo.lines(
            engine = engine.short,
            width = v?.width?.takeIf { it > 0 } ?: size?.width ?: 0,
            height = v?.height?.takeIf { it > 0 } ?: size?.height ?: 0,
            fps = v?.frameRate?.takeIf { it > 0f } ?: vlc?.frameRate() ?: -1f,
            videoMime = v?.sampleMimeType,
            declaredBps = listOfNotNull(v?.peakBitrate, v?.averageBitrate, v?.bitrate).firstOrNull { it > 0 }?.toLong() ?: 0L,
            audioMime = a?.sampleMimeType,
            channels = a?.channelCount ?: 0,
            sampleRate = a?.sampleRate ?: 0,
            audioLang = a?.language,
            incomingBps = if (rateSamples.size >= 2) rateBps else 0L,
            bufferedMs = p?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0) } ?: 0L,
            dropped = droppedFrames,
            link = app.falak.player.player.StreamInfo.linkKind(currentUrl.ifEmpty { ch?.url.orEmpty() }),
        )
        val out = SpannableStringBuilder()
        ch?.let { out.append(it.name, StyleSpan(Typeface.BOLD), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n") }
        for ((label, value) in lines) {
            val start = out.length
            out.append(label).append("   ")
            out.setSpan(ForegroundColorSpan(0x99FFFFFF.toInt()), start, out.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.append(value).append("\n")
        }
        return out.trimEnd()
    }

    // ---- Chromecast (phones, 8.28) ----

    /** Casting stopped by a portal link that couldn't go: the next play is here. */
    internal var castBypass = false

    internal fun TextView.setColorFilterTint(on: Boolean) {
        compoundDrawablesRelative.firstOrNull()?.setTint(if (on) accentInt else Color.WHITE)
    }

    /**
     * The Home button: out of the player onto the app's Home, whichever page it was opened from
     * (a film's page, the add-ons' portal, the guide). A live channel carries on in the mini
     * player, as with Back (Settings → Mini player).
     */
    private fun goHome(where: String = "HOME") {
        saveProgress()
        offerMini()
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(app.falak.player.data.Notifier.EXTRA_OPEN, where)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    internal fun offerMini(takeFocus: Boolean = true) {
        val ch = queue.getOrNull(index) ?: return
        val p = player ?: return
        if (!repo.state.value.settings.miniPlayer || inPip || dual != null) return
        if (ch.kind != Kind.LIVE || ch.id.startsWith("cu:") || p.playerError != null || !p.playWhenReady) return
        val list = queue
        val at = index
        val ua = headersFor(ch).first
        releasePlayer()
        MiniPlayerState.show(list, at, ua, repo.currentPlaylist?.id, takeFocus)
    }

    // ---- programme reminders ----

    /** "Watch now" on a reminder: its channel, with its group to zap through. */
    private fun watchAlert(a: ProgramAlert) {
        ProgramAlerts.dismiss()
        val idx = repo.currentIndex
        val ch = idx.byId[a.channelId]
        if (ch == null || repo.currentPlaylist?.id != a.playlistId || ch.group in repo.excludedGroups) {
            Toast.makeText(this, "“${a.channelName}” isn't in this playlist", Toast.LENGTH_SHORT).show()
            return
        }
        if (dual != null) endDual(keep = 0, replay = false)
        if (browserOpen) closeBrowser()
        val list = idx.groupsOf(Kind.LIVE)[ch.group] ?: listOf(ch)
        saveProgress()
        rememberPrevious()
        queue = list
        repo.playQueue = list
        index = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
        retried = false
        resumePositionMs = C.TIME_UNSET
        repo.currentPlaylist?.let { repo.addRecent(it.id, ch.id) }
        playCurrent(showInfo = true)
    }

    // ---- audio and subtitles picked by hand, remembered ----

    internal fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}

/** A typeface for part of a text (TypefaceSpan(Typeface) needs Android 9; the app runs from Android 7). */
private class FontSpan(private val face: Typeface) : android.text.style.MetricAffectingSpan() {
    override fun updateDrawState(tp: android.text.TextPaint) {
        tp.typeface = face
    }

    override fun updateMeasureState(tp: android.text.TextPaint) {
        tp.typeface = face
    }
}
