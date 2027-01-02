package app.falak.player.ui

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.falak.player.FalakApp
import app.falak.player.data.Channel
import app.falak.player.data.Program
import app.falak.player.data.Repository
import java.util.Date

private enum class PreviewStatus { LOADING, PLAYING, FAILED }

/**
 * The guide's preview: the channel playing small above the guide, with what's on. Picking the same
 * channel again (or tapping the picture) opens it full screen.
 */
@Composable
fun GuidePreviewPane(
    ch: Channel,
    userAgent: String,
    programs: List<Program>?,
    now: Long,
    onOpen: () -> Unit,
) {
    // (12.0) A tablet has a TV's room: a larger picture with its words and a button beside it.
    val tablet = isTablet()
    val tv = isTv() || tablet
    val timeFormat = rememberTimeFormat()
    val current = programs?.firstOrNull { now >= it.start && now < it.stop }
    val next = programs?.firstOrNull { it.start >= (current?.stop ?: now) }
    val height: Dp = if (tablet) 216.dp else if (tv) 168.dp else 124.dp
    Row(
        Modifier.fillMaxWidth().height(height).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PreviewPicture(
            ch,
            userAgent,
            onOpen,
            Modifier
                .fillMaxHeight()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black),
        )
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // Phones: no room for the label; the picture says it.
            if (tv) Kicker("Preview", color = Signal)
            Text(
                ch.name,
                fontFamily = Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (tv) 21.sp else 16.sp,
                lineHeight = if (tv) 27.sp else 20.sp,
                color = Paper,
                // (12.2) A phone has little width beside the picture: two lines, or a name was three letters and dots.
                maxLines = if (tv) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (current != null) {
                Text(
                    current.title,
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (tv) 15.sp else 13.sp,
                    color = Paper,
                    maxLines = if (tv) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${timeFormat.format(Date(current.start))}–${timeFormat.format(Date(current.stop))}" +
                        (next?.let { " · Next: ${it.title}" } ?: ""),
                    fontFamily = Sans,
                    fontSize = 12.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tv && current.desc.isNotBlank()) {
                    Text(current.desc, fontFamily = Sans, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.weight(1f))
            if (tablet) PaperButton("Watch", androidx.compose.material.icons.Icons.Filled.PlayArrow, onClick = onOpen)
            else if (tv || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 360) Text(
                if (tv) "Press OK again for full screen · Back to stop" else "Tap again for full screen",
                fontFamily = Sans,
                fontSize = 11.sp,
                color = Faint,
                maxLines = 1,
            )
        }
    }
}

/** A channel playing small, without controls; a tap opens it (the guide's preview, the mini player). */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
internal fun PreviewPicture(
    ch: Channel,
    userAgent: String,
    onOpen: () -> Unit,
    modifier: Modifier,
    onPlayer: ((Player?) -> Unit)? = null,
    /** The mini player's picture (left playing small), not a page's own. */
    mini: Boolean = false,
    /** (12.1, Glass) Behind a page: the picture alone, no "loading" ring or words over it, and nothing to tap. */
    bare: Boolean = false,
    /** (12.1) What stands in the picture's place until its first frame (it was black). */
    cover: (@Composable () -> Unit)? = null,
    /** (12.6) Why it doesn't play, in a few words, or null. */
    onTrouble: ((String?) -> Unit)? = null,
) {
    val context = LocalContext.current
    var trouble by remember { mutableStateOf<String?>(null) }
    val tell by androidx.compose.runtime.rememberUpdatedState(onTrouble)
    LaunchedEffect(trouble) { tell?.invoke(trouble) }
    // Refusals so far that may pass, and how often this channel was asked for again after one.
    var failures by remember { mutableStateOf(0) }
    var tries by remember { mutableStateOf(0) }
    val repo = remember { (context.applicationContext as FalakApp).repo }
    var status by remember { mutableStateOf(PreviewStatus.LOADING) }
    var view by remember { mutableStateOf<PlayerView?>(null) }
    var shownUrl by remember { mutableStateOf("") }
    // (8.69) The player is kept between pictures (PreviewPlayers): building one and releasing it on every move
    // stopped the screen each time on a TV box (releasing waits for the decoder to let go).
    // (9.3) A player taken over by the full player (PreviewHandoff) is its now: coming back here gets a new one.
    var exo by remember { mutableStateOf(PreviewPlayers.take(context)) }
    // The full player's way of reading captions in the stream, and its data-rate count, go with the player.
    val sniffHolder = remember(exo) { PreviewHandoff.SnifferHolder() }
    val meter = remember(exo) { PreviewHandoff.Meter() }
    // (8.71) A channel the guide knows nothing about now: its provider is asked about this one channel.
    LaunchedEffect(ch.id) { runCatching { repo.shortGuide(ch, userAgent) } }
    DisposableEffect(exo) {
        repo.previewOpen = true
        // Live from the provider: downloads wait while the preview plays.
        app.falak.player.OfflineCenter.streaming(exo, true)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    status = PreviewStatus.PLAYING
                    sniffHolder.played = true
                    trouble = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                status = PreviewStatus.FAILED
                val no = Refusal.code(error)
                trouble = no?.let { Refusal.short(it) } ?: "This channel isn't opening right now"
                failures = if (no != null && Refusal.mayPass(no)) failures + 1 else 0
            }
        }
        exo.addListener(listener)
        onPlayer?.invoke(exo)
        onDispose {
            onPlayer?.invoke(null)
            SmallPictures.gone(exo)
            exo.removeListener(listener)
            repo.previewOpen = false
            app.falak.player.OfflineCenter.streaming(exo, false)
            // (Taken over by the full player: not this picture's to stop or keep.)
            if (!PreviewHandoff.isGone(exo)) PreviewPlayers.give(exo)
        }
    }
    // The Kids profile: this counts as watching too, and stops when time is up or it's bedtime.
    LaunchedEffect(exo) {
        while (true) {
            kotlinx.coroutines.delay(1_000)
            if (!repo.kidsActive) continue
            if (PreviewHandoff.isGone(exo)) break
            if (exo.isPlaying) app.falak.player.data.KidsClock.watched(context, 1_000L)
            val block = app.falak.player.data.KidsClock.state(context, repo.state.value.settings).block ?: continue
            // (11.3: it goes on looking. Coming back to the app, or the next channel, started the picture again.)
            if (exo.playbackState == Player.STATE_IDLE) continue
            exo.stop()
            app.falak.player.data.KidsClock.flush(context)
            app.falak.player.data.KidsClock.stop(block)
        }
    }
    // 8.61: while it plays, opening this channel full screen starts from its picture (PreviewHandoff).
    val shownView = view
    DisposableEffect(shownView, ch.id, status, exo) {
        val mine = if (shownView != null && status == PreviewStatus.PLAYING) {
            PreviewHandoff.Live(ch.id, shownView, exo, shownUrl, sniffHolder, meter)
        } else {
            null
        }
        if (mine != null) PreviewHandoff.live = mine
        onDispose { if (mine != null && PreviewHandoff.live === mine) PreviewHandoff.live = null }
    }
    // Sent to the background (Home pressed, full player opened): stop the sound and the download.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // (11.9) Its turn came while this page was no longer in front: it waits for it (see below).
    val held = remember { booleanArrayOf(false) }
    DisposableEffect(lifecycle, exo) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    // (A player the full player took over plays on there.)
                    if (!PreviewHandoff.isGone(exo)) LetGo.stop(exo)
                    app.falak.player.OfflineCenter.streaming(exo, false)
                    PreviewPlayers.drop()
                }
                // Back from the full player that took this picture's player: a new one plays the channel again.
                // (11.9) The channel left just now plays small in its corner: this page's picture waits.
                Lifecycle.Event.ON_START -> if (!mini && MiniPlayerState.request.value != null) {
                    Unit
                } else if (PreviewHandoff.isGone(exo)) {
                    exo = PreviewPlayers.take(context)
                } else if (exo.mediaItemCount > 0) {
                    app.falak.player.OfflineCenter.streaming(exo, true)
                    SmallPictures.playing(exo)
                    held[0] = false
                    LetGo.show(exo, view)
                    exo.prepare()
                    exo.playWhenReady = true
                }
                Lifecycle.Event.ON_RESUME -> if (held[0] && (mini || MiniPlayerState.request.value == null) && !PreviewHandoff.isGone(exo)) {
                    held[0] = false
                    app.falak.player.OfflineCenter.streaming(exo, true)
                    SmallPictures.playing(exo)
                    LetGo.show(exo, view)
                    exo.prepare()
                    exo.playWhenReady = true
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(ch.id, ch.url, exo) {
        status = PreviewStatus.LOADING
        trouble = null
        tries = 0
        failures = 0
        sniffHolder.played = false
        exo.stop()
        exo.clearMediaItems()
        // (12.6) The channel just left with VLC is still letting go of the provider's connection.
        var waited = 0L
        while (app.falak.player.player.VlcClosing.busy && waited < app.falak.player.player.VlcClosing.MOST_MS) {
            kotlinx.coroutines.delay(100)
            waited += 100
        }
        val settings = repo.state.value.settings
        val url = if (settings.preferHls && ch.url.contains("/live/") && ch.url.endsWith(".ts")) {
            ch.url.removeSuffix(".ts") + ".m3u8"
        } else {
            ch.url
        }
        val http = OkHttpDataSource.Factory(repo.streams).setUserAgent(userAgent.ifBlank { Repository.DEFAULT_UA }).setTransferListener(meter)
        if (ch.referrer.isNotBlank()) http.setDefaultRequestProperties(mapOf("Referer" to ch.referrer))
        val data = DefaultDataSource.Factory(context, http)
        // (9.3) Opened as the full player opens it (ExoBuild.source), so the full player can go on with it.
        val source = ExoBuild.source(data, url, ch.name, sniffHolder.sniffer) { sniffHolder.played }.second
        shownUrl = url
        // (11.9, the owner: the same channel on Home and full screen) Classic's Home follows the channel watched last, so
        // opening one changed its picture just as the player covered the page: it started under it, after the page's
        // "stop", and played on unseen, with a connection of its own. Only the page in front starts a picture.
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            held[0] = true
            exo.playWhenReady = false
            exo.setMediaSource(source)
            return@LaunchedEffect
        }
        held[0] = false
        SmallPictures.playing(exo)
        LetGo.show(exo, view)
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = true
    }
    // (12.6) Refused: said at once, and asked for again while the page stays on it (ExoPlayer did that before saying anything).
    LaunchedEffect(failures, ch.id) {
        if (failures == 0 || tries >= 3) return@LaunchedEffect
        kotlinx.coroutines.delay(2_500L * (tries + 1))
        if (status != PreviewStatus.FAILED || PreviewHandoff.isGone(exo) || exo.playerError == null) return@LaunchedEffect
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        tries++
        exo.prepare()
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    player = exo
                }.also { view = it }
            },
            update = { if (it.player !== exo) it.player = exo },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (cover != null && (status == PreviewStatus.LOADING || bare && status == PreviewStatus.FAILED)) cover()
        if (bare) return@Box
        when (status) {
            PreviewStatus.LOADING -> CircularProgressIndicator(color = Signal, strokeWidth = 2.dp)
            PreviewStatus.FAILED -> Text(
                // (12.6: one the provider refuses is refused full screen too.)
                trouble ?: "No preview right now",
                fontFamily = Sans,
                fontSize = 12.sp,
                // (On black, by day too.)
                color = OnBlack.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp),
            )
            PreviewStatus.PLAYING -> Unit
        }
        // A tap on the picture opens it full screen (not a focus stop for the remote).
        Box(Modifier.fillMaxSize().pointerInput(onOpen) { detectTapGestures { onOpen() } })
    }
}

/**
 * (11.9, the owner: Back from a live channel, and another one played with it) One small picture at a time, whoever
 * shows it: the last one started plays, and none once the full player opens. Main thread only.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object SmallPictures {
    private val on = LinkedHashSet<Player>()

    /** [p] starts: any other stops (its provider's connection is free at once). */
    fun playing(p: Player) {
        // (Its picture goes now, with its page or its row: the surface first, LetGo.)
        others(p).forEach { runCatching { LetGo.stop(it) } }
        on += p
    }

    /** [p]'s picture is no longer shown. */
    fun gone(p: Player) {
        on -= p
    }

    /**
     * Stops them all but [except] (and one the full player took over: that is its own now). The full player opens over their
     * page: they stay where they are under it, so only "stop" is said, and nothing waits (12.6).
     */
    fun stop(except: Player? = null) {
        others(except).forEach { runCatching { it.stop() } }
    }

    private fun others(p: Player?) = on.filter { it !== p && !PreviewHandoff.isGone(it) }
}

/**
 * The channel a page's own small picture plays, or null: [ch] after [dwellMs] on it while [active]. (11.9: one rule for
 * every page; each had its own, and Classic's Home went on playing beside the channel just left.)
 *
 * What was left playing small in the corner (the mini player) comes first. It stays until it is closed ([waits]), or
 * until the remote (a phone: a tap) picks another channel here: then this one plays and the corner's goes.
 */
@Composable
internal fun rememberSmallPicture(ch: Channel?, active: Boolean, dwellMs: Long, waits: Boolean = false): androidx.compose.runtime.MutableState<Channel?> {
    val tv = isTv()
    val playing = remember { mutableStateOf<Channel?>(null) }
    val mini by MiniPlayerState.request.collectAsStateWithLifecycle()
    val here = ch?.id?.takeIf { active }
    // What this page stood on as the corner's picture came.
    val stood = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(mini) {
        if (mini == null) return@LaunchedEffect
        playing.value = null
        stood[0] = here
    }
    LaunchedEffect(here, mini == null) {
        if (ch == null || here == null) {
            playing.value = null
            return@LaunchedEffect
        }
        if (playing.value?.id == here) return@LaunchedEffect
        playing.value = null
        val corner = mini
        if (corner != null && (waits || here == stood[0] || (tv && NavKeys.lastAt <= corner.at))) return@LaunchedEffect
        kotlinx.coroutines.delay(dwellMs)
        MiniPlayerState.close()
        playing.value = ch
    }
    return playing
}

/**
 * (8.69) The small pictures' player, kept for the next one: building an ExoPlayer and releasing it took the main
 * thread for a moment each time the remote moved on (release waits for the decoder). One spare is kept stopped
 * and empty; it is released after [IDLE_MS] without a picture, or when the app goes to the background.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object PreviewPlayers {
    private const val IDLE_MS = 60_000L
    private var spare: ExoPlayer? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val releaseSpare = Runnable { drop() }

    /** A player for a small picture (main thread). */
    fun take(context: android.content.Context): ExoPlayer {
        main.removeCallbacks(releaseSpare)
        spare?.let {
            spare = null
            // (12.1: a phone's Glass page can play without sound; the next picture has it again.)
            it.volume = 1f
            return it
        }
        // (9.3) Built as the full player builds its own (ExoBuild), so opening the channel full screen can go on with
        // it; its buffer is held small while it is a preview (ExoBuild.Load).
        val appContext = context.applicationContext
        val s = (appContext as FalakApp).repo.state.value.settings
        val dolby = screenDolby ?: app.falak.player.player.DolbyVision.screenShowsIt(appContext).also { screenDolby = it }
        val night = if (s.nightSound != "off") app.falak.player.player.NightSound() else null
        val chain = ExoBuild.Chain(night = night)
        val built = ExoBuild.build(appContext, s, chain, software = false, screenDolby = dolby, seekStepMs = PlayerActivity.SEEK_STEP_MS, small = true)
        made[built.player] = Made(chain, built.load, ExoBuild.recipe(s, false, dolby))
        return built.player
    }

    private var screenDolby: Boolean? = null

    /** How each small picture's player was built (for the full player to take it over). */
    class Made(val chain: ExoBuild.Chain, val load: ExoBuild.Load, val recipe: ExoBuild.Recipe)

    private val made = java.util.WeakHashMap<ExoPlayer, Made>()

    fun made(exo: ExoPlayer): Made? = made[exo]

    /** A small picture is gone: its player is stopped and kept for the next one (main thread). */
    fun give(exo: ExoPlayer) {
        runCatching {
            LetGo.stop(exo)
            exo.clearMediaItems()
            exo.playWhenReady = false
        }
        if (spare == null) {
            spare = exo
            main.removeCallbacks(releaseSpare)
            main.postDelayed(releaseSpare, IDLE_MS)
        } else {
            LetGo.release(exo)
        }
    }

    /** Lets the spare player go (the app went to the background, or none was needed for a while). */
    fun drop() {
        main.removeCallbacks(releaseSpare)
        spare?.let { LetGo.release(it) }
        spare = null
    }

    /** A player taken over by the full player is never kept here (its own now). */
    fun forget(exo: ExoPlayer) {
        made.remove(exo)
        if (spare === exo) spare = null
    }
}

/**
 * From the small picture to full screen without a black wait (8.61; the owner: "it should just open, like zoom").
 * While a small picture plays it is [live]; opening that channel ([MainActivity.play]) copies its last frame
 * ([grab], PixelCopy), stops it (the provider gets its one connection back at once) and starts the player with a
 * zoom from where the picture was. The player shows the copied frame ([take]) until its own picture comes.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object PreviewHandoff {
    class Live(
        val channelId: String,
        val view: PlayerView,
        val player: Player,
        val url: String = "",
        val sniffer: SnifferHolder? = null,
        val meter: Meter? = null,
    )

    /** The caption finder a small picture's stream is opened with; the full player gets its news once it takes over. */
    class SnifferHolder {
        @Volatile var onChange: (() -> Unit)? = null

        /** (12.6) Its picture came: a refusal after that is tried again by ExoPlayer itself ([Refusal.Policy]). */
        @Volatile var played = false
        val sniffer = app.falak.player.player.CaptionSniffer { onChange?.invoke() }
    }

    /** The data-rate count of a small picture's stream, passed on to the full player's once it takes over. */
    class Meter : androidx.media3.datasource.TransferListener {
        @Volatile var to: androidx.media3.datasource.TransferListener? = null
        override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
            to?.onTransferInitializing(source, dataSpec, isNetwork)
        }
        override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
            to?.onTransferStart(source, dataSpec, isNetwork)
        }
        override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            to?.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
        }
        override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {
            to?.onTransferEnd(source, dataSpec, isNetwork)
        }
    }

    /**
     * (9.3, the owner picked Haven's "seamless Live TV", way "a": no rewinding for that channel) A small picture's
     * player handed to the full player as it plays: [claim]ed by it, the channel goes on with no new connection.
     * Not claimed within [HAND_MS] (the full player didn't start, or can't use it) it is stopped and let go.
     */
    class Handed(
        val channelId: String,
        val player: ExoPlayer,
        val url: String,
        val chain: ExoBuild.Chain,
        val load: ExoBuild.Load,
        val recipe: ExoBuild.Recipe,
        val sniffer: app.falak.player.player.CaptionSniffer,
        private val holder: SnifferHolder,
        val meter: Meter,
    ) {
        var onCaptions: (() -> Unit)?
            get() = holder.onChange
            set(v) {
                holder.onChange = v
            }
    }

    private const val HAND_MS = 8_000L
    private var handed: Handed? = null
    private val gone = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Player, Boolean>())
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { handed?.let { letGo(it) } }

    /** True for a player the full player has (or had) taken over: its small picture leaves it alone. */
    fun isGone(player: Player): Boolean = player in gone

    /** The player handed over for [id], once (main thread); null if none. */
    fun claim(id: String): Handed? {
        val h = handed?.takeIf { it.channelId == id } ?: return null
        handed = null
        mainHandler.removeCallbacks(expire)
        return h
    }

    /** A handed player the full player didn't use: stopped and released (the provider's connection is free). */
    fun letGo(h: Handed) {
        if (handed === h) {
            handed = null
            mainHandler.removeCallbacks(expire)
        }
        runCatching {
            LetGo.release(h.player)
        }
        app.falak.player.OfflineCenter.streaming(h.player, false)
    }

    /** Whatever was handed and not claimed yet is let go (a new hand-over, or nothing is to play it). */
    fun letGoAll() {
        handed?.let { letGo(it) }
    }

    /** The small picture playing now (main thread only). */
    var live: Live? = null

    private var frame: android.graphics.Bitmap? = null
    private var frameFor: String? = null
    private var at = 0L

    /** The frame copied for [id] a moment ago (once). */
    fun take(id: String): android.graphics.Bitmap? {
        val f = frame?.takeIf { frameFor == id && android.os.SystemClock.uptimeMillis() - at < 10_000 }
        frame = null
        frameFor = null
        return f
    }

    /** [l]'s player handed to the full player (still playing), or null when it can't be (then it is stopped). */
    private fun handOver(l: Live): Unit? {
        val exo = l.player as? ExoPlayer ?: return null
        val made = PreviewPlayers.made(exo) ?: return null
        val holder = l.sniffer ?: return null
        val meter = l.meter ?: return null
        if (l.url.isEmpty() || exo.playerError != null) return null
        letGoAll()
        gone += exo
        exo.volume = 1f
        PreviewPlayers.forget(exo)
        handed = Handed(l.channelId, exo, l.url, made.chain, made.load, made.recipe, holder.sniffer, holder, meter)
        mainHandler.removeCallbacks(expire)
        mainHandler.postDelayed(expire, HAND_MS)
        return Unit
    }

    /** Copies [id]'s small picture if it is the one playing, then [then] with where it was in the window (or null). */
    fun grab(id: String, then: (android.graphics.Rect?) -> Unit) {
        val l = live?.takeIf { it.channelId == id && it.player.playbackState == Player.STATE_READY }
        // (11.9) Another channel's picture on the page stops now: it kept the provider's connection until the page was
        // out of sight, while the full player was already asking for its own.
        SmallPictures.stop(except = l?.player)
        if (l == null) {
            then(null)
            return
        }
        val loc = IntArray(2)
        l.view.getLocationInWindow(loc)
        val rect = android.graphics.Rect(loc[0], loc[1], loc[0] + l.view.width, loc[1] + l.view.height)
        val sv = l.view.videoSurfaceView as? android.view.SurfaceView
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var done = false
        fun finish(bitmap: android.graphics.Bitmap?) {
            if (done) return
            done = true
            if (bitmap != null) {
                frame = bitmap
                frameFor = id
                at = android.os.SystemClock.uptimeMillis()
            }
            handOver(l) ?: l.player.stop()
            then(rect)
        }
        if (sv == null || sv.width <= 0 || sv.height <= 0 || !sv.holder.surface.isValid) {
            finish(null)
            return
        }
        try {
            val bmp = android.graphics.Bitmap.createBitmap(sv.width, sv.height, android.graphics.Bitmap.Config.ARGB_8888)
            android.view.PixelCopy.request(sv, bmp, { r -> finish(if (r == android.view.PixelCopy.SUCCESS) bmp else null) }, main)
            // (A copy that never answers doesn't hold the player up.)
            main.postDelayed({ finish(null) }, 250)
        } catch (e: Exception) {
            finish(null)
        }
    }
}
