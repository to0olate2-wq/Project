package app.falak.player.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.AppState
import app.falak.player.repo
import app.falak.player.sync.Announcer
import app.falak.player.sync.SyncServer
import app.falak.player.sync.deviceName
import kotlinx.coroutines.delay

/**
 * (11.4) The page this TV serves on the home network while a playlist is being added from a phone: the same as "Your
 * devices → Start sharing" (its address, QR code and 6-digit code), started by the page itself.
 */
internal object PhoneAdd {
    private var server: SyncServer? = null
    private var announcer: Announcer? = null
    private val main = Handler(Looper.getMainLooper())
    private val stop = Runnable { stopNow() }
    internal val sharing: Boolean get() = server != null

    /** Sharing, now or already; null: it can't start. */
    fun start(context: Context): SyncServer? {
        main.removeCallbacks(stop)
        server?.let { return it }
        val app = context.applicationContext
        val me = deviceName(app)
        val s = SyncServer(app.repo, me) { }
        val port = try {
            s.start()
        } catch (e: Exception) {
            return null
        }
        server = s
        announcer = Announcer(app).also { it.start(me, port) }
        return s
    }

    /** What was sent has come: the phone still gets its answer, then the page closes. */
    fun stopSoon() {
        main.removeCallbacks(stop)
        main.postDelayed(stop, 60_000)
    }

    fun stopNow() {
        main.removeCallbacks(stop)
        server?.stop()
        announcer?.stop()
        server = null
        announcer = null
    }
}

/**
 * (11.4) A TV's page for adding a playlist: a code for the phone's camera, where the provider's message is and can be
 * pasted from. Typing with the remote, and copying from another device, are its two buttons. What the phone sends opens by
 * itself ([watching]: not while something is being typed here, which opens on its own).
 */
@Composable
internal fun AddFromPhonePage(vm: LibraryViewModel, state: AppState, watching: Boolean, onType: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler { onClose() }
    var arrived by remember { mutableStateOf(false) }
    val server = remember { PhoneAdd.start(context) }
    DisposableEffect(Unit) { onDispose { if (arrived) PhoneAdd.stopSoon() else PhoneAdd.stopNow() } }
    val before = remember { state.playlists.map { it.id }.toSet() }
    LaunchedEffect(state.playlists, watching) {
        val came = state.playlists.filter { it.id !in before }
        if (!watching || arrived || came.isEmpty()) return@LaunchedEffect
        arrived = true
        vm.openArrived(came)
    }
    // The address, asked for again while there is none (Wi-Fi still coming up after the TV was switched on).
    var address by remember { mutableStateOf(phoneAddressForTest ?: SyncServer.localAddress()?.let { "$it:${server?.port}" }) }
    LaunchedEffect(Unit) {
        while (address == null) {
            delay(3_000)
            address = SyncServer.localAddress()?.let { "$it:${server?.port}" }
        }
    }
    val type = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { type.requestFocus() }
    }
    val at = address.takeIf { server != null }
    val code = if (phoneAddressForTest != null) "482913" else server?.code.orEmpty()
    Row(
        Modifier.fillMaxSize().padding(horizontal = 72.dp, vertical = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Add your playlist", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 38.sp, lineHeight = 46.sp, color = Paper)
            Spacer(Modifier.height(18.dp))
            if (at != null) {
                Step(1, "Point your phone's camera at the code")
                Step(2, "Enter what your provider sent you")
                Step(3, "Your channels open here by themselves")
            } else {
                Text(
                    "To add it from your phone, connect this TV to your home network (Wi-Fi or cable). A code for the phone's camera then shows here.",
                    fontFamily = Sans, fontSize = 18.sp, lineHeight = 26.sp, color = Muted,
                )
            }
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton("Type it with the remote", modifier = Modifier.focusRequester(type), onClick = onType)
                GhostButton("Copy from another device") { vm.screen = Screen.SYNC }
            }
            if (at != null) {
                Spacer(Modifier.height(18.dp))
                Text("The phone and the TV need to be on the same Wi-Fi.", fontFamily = Sans, fontSize = 15.sp, color = Muted)
            }
        }
        if (at != null) {
            Spacer(Modifier.width(48.dp))
            Column(Modifier.widthIn(min = 264.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val url = "http://$at/?code=$code"
                val qr = remember(url) { qrBitmap(url, 400) }
                if (qr != null) {
                    Image(
                        qr,
                        contentDescription = "QR code for this page",
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.size(264.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(12.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }
                Text("or open $at", fontFamily = Sans, fontSize = 15.sp, color = Muted)
                Text(
                    code.chunked(3).joinToString(" "),
                    style = Tabular.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp),
                    color = Paper,
                )
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(Ink3, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Text("$n", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Paper)
        }
        Spacer(Modifier.width(16.dp))
        Text(text, fontFamily = Sans, fontSize = 18.sp, lineHeight = 25.sp, color = Paper)
    }
}

/** Screen tests: this address (and a fixed code) instead of the machine's own. */
@androidx.annotation.VisibleForTesting
internal var phoneAddressForTest: String? = null
