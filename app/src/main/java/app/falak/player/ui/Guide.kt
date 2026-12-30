package app.falak.player.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import app.falak.player.R
import app.falak.player.data.Addons
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * The welcome page, the guide over the app's buttons, and what changed in an update (8.27; the
 * owner: "first time installing the app, a welcome screen and features on each button, like a
 * guide, for the first time only", and "whenever there is a new update with big changes in core
 * features, show where the update is").
 *
 * Buttons say where they are with Modifier.guideAnchor(name) (the menu's sections and tools, the
 * search box). A guide is a list of steps, each naming the buttons it may point at: the first one
 * on screen gets a ring with the rest of the screen dimmed, and a card beside it says what it
 * does; a step whose button isn't on this screen (another layout) is left out; a step with no
 * button is a card in the middle. A tap anywhere or Next goes on; Skip or Back ends it.
 */

/** One card of a guide: [keys], the buttons it may point at (the first on screen); none: a card in the middle. */
data class GuideStep(val keys: List<String>, val title: String, val text: String)

object Guide {
    /** Where the buttons are, in the window. */
    val anchors = mutableStateMapOf<String, Rect>()

    var steps by mutableStateOf<List<GuideStep>?>(null)
        private set
    var at by mutableIntStateOf(0)
        private set
    private var onDone: (() -> Unit)? = null

    /**
     * The welcome page and the guides start by themselves (true in the app). Screen tests leave
     * them off (every other picture would have a guide over it) and turn them on to draw them.
     */
    var auto = android.os.Build.FINGERPRINT != "robolectric"

    fun start(all: List<GuideStep>, done: () -> Unit = {}) {
        // (Only the steps whose button is on this screen, and those that point at nothing.)
        val shown = all.filter { s -> s.keys.isEmpty() || s.keys.any { anchors[it]?.let { r -> r.width > 0f && r.height > 0f } == true } }
        if (shown.isEmpty()) {
            done()
            return
        }
        onDone = done
        at = 0
        steps = shown
    }

    fun next() {
        val s = steps ?: return
        if (at + 1 < s.size) at++ else finish()
    }

    fun finish() {
        steps = null
        at = 0
        onDone?.invoke()
        onDone = null
    }

    /**
     * The guide for a first start: three cards (11.4; it was ten, one for each button, whose names say it already),
     * for what isn't seen by looking at the screen.
     */
    fun tour(tv: Boolean) = listOf(
        GuideStep(
            listOf("Search"),
            "Find anything",
            "Channels, films, series and what's on, all in one search. Or press the microphone and say it.",
        ),
        GuideStep(
            listOf("Live", "Live TV"),
            "Hold for more",
            (if (tv) "Keep OK pressed on" else "Press and hold") + " a channel, a film or a series to save it, put it in a list, or record it.",
        ),
        GuideStep(
            emptyList(),
            "While you watch",
            (if (tv) "Up and Down change the channel, OK shows the buttons. " else "The house at the top of the player takes you straight back to Home. ") +
                "\"Skip intro\" shows while an intro plays: press it to skip, or let it play. " +
                "You can see this guide again in Settings → Fix a problem & help.",
        ),
    )
}

/** Tells the guide where this button is (by [key]: its name, as in Guide.tour). */
fun Modifier.guideAnchor(key: String): Modifier = composed {
    DisposableEffect(key) { onDispose { Guide.anchors.remove(key) } }
    onGloballyPositioned { c ->
        if (!c.isAttached) return@onGloballyPositioned
        val r = c.boundsInRoot()
        if (Guide.anchors[key] != r) Guide.anchors[key] = r
    }
}

/**
 * The guide running now, over everything (nothing when none is). (8.99) A step whose words name a setting
 * ("Settings → Fix a problem & help") has a button that ends the guide and opens it ([onSetting]).
 */
@Composable
fun GuideOverlay(onSetting: (SettingsTarget) -> Unit = {}) {
    val steps = Guide.steps ?: return
    val i = Guide.at.coerceIn(0, steps.lastIndex)
    val step = steps[i]
    val tv = isTv()
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val next = remember { FocusRequester() }
    val skip = remember { FocusRequester() }
    val open = remember { FocusRequester() }
    val link = remember(step) { SettingsLinks.find(step.text).firstOrNull()?.target }
    BackHandler { Guide.finish() }
    // (12.0) The remote is on Next, and stays in the card: the page under it still opening took it for a card or a group
    // of its own.
    var inCard by remember { mutableStateOf(false) }
    LaunchedEffect(i) {
        delay(60)
        runCatching { next.requestFocus() }
    }
    // (One watch for as long as the card is there. Started again at each change of [inCard], it missed the page taking the
    // remote in the same moment the card got it: seen once on the TV emulator, in Grid.)
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.snapshotFlow { inCard }.first { !it }
            delay(80)
            if (!inCard) runCatching { next.requestFocus() }
        }
    }
    val pad = with(density) { 6.dp.toPx() }
    val hole = step.keys.firstNotNullOfOrNull { Guide.anchors[it] }?.translate(-origin)?.inflate(pad)
    val ring = Signal
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .onFocusChanged { inCard = it.hasFocus }
            .pointerInput(i) { detectTapGestures { Guide.next() } }
            // The remote stays in the card: Left is Skip, Right is Next; Up is the setting's button (when the step has
            // one), Down leaves it.
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                if (k.action != KeyEvent.ACTION_DOWN) {
                    k.keyCode == KeyEvent.KEYCODE_DPAD_UP || k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                } else {
                    when (k.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> runCatching { skip.requestFocus() }.let { true }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> runCatching { next.requestFocus() }.let { true }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (link != null) runCatching { open.requestFocus() }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> runCatching { next.requestFocus() }.let { true }
                        else -> false
                    }
                }
            },
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            drawRect(Color.Black.copy(alpha = 0.74f))
            if (hole != null) {
                val corner = CornerRadius(14.dp.toPx())
                drawRoundRect(Color.Transparent, hole.topLeft, hole.size, corner, blendMode = BlendMode.Clear)
                drawRoundRect(ring, hole.topLeft, hole.size, corner, style = Stroke(2.5.dp.toPx()))
            }
        }
        val cardW = with(density) { minOf(380.dp.toPx(), w - 32.dp.toPx()) }
        val gap = with(density) { 14.dp.toPx() }
        val edge = with(density) { 16.dp.toPx() }
        val shape = RoundedCornerShape(12.dp)
        androidx.compose.ui.layout.Layout(content = { Column(
            Modifier
                .width(with(density) { cardW.toDp() })
                .background(Ink2, shape)
                .border(1.dp, Hairline, shape)
                // (A tap on the card isn't a tap beside it.)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(18.dp),
        ) {
            if (steps.size > 1) Text("${i + 1} of ${steps.size}", fontFamily = Sans, fontSize = 12.sp, color = Faint)
            Spacer(Modifier.height(4.dp))
            Text(step.title, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 22.sp else 20.sp, color = Paper)
            Spacer(Modifier.height(6.dp))
            HintText(
                step.text,
                onOpen = null,
                fontSize = if (tv) 15.sp else 14.sp,
                lineHeight = if (tv) 21.sp else 20.sp,
                color = Paper.copy(alpha = 0.86f),
            )
            if (link != null) {
                Spacer(Modifier.height(10.dp))
                SettingsLinkButton(link, Modifier.focusRequester(open)) {
                    Guide.finish()
                    onSetting(link)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (i + 1 < steps.size) {
                    GhostButton("Skip", modifier = Modifier.focusRequester(skip)) { Guide.finish() }
                } else {
                    Spacer(Modifier.focusRequester(skip).size(1.dp))
                }
                Spacer(Modifier.weight(1f))
                PaperButton(if (i + 1 < steps.size) "Next" else "Done", modifier = Modifier.focusRequester(next)) { Guide.next() }
            }
        } }) { measurables, constraints ->
            val card = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
            val cardH = card.height.toFloat()
            val cw = card.width.toFloat()
            // Beside a button at the left (the TV's menu), else under it, or over it near the bottom (the phone's bar).
            val pos: IntOffset = when {
                hole == null -> IntOffset(((w - cw) / 2).toInt(), ((h - cardH) / 2).toInt().coerceAtLeast(0))
                hole.right < w / 3 && hole.width < w / 4 && hole.bottom < h * 0.85f -> IntOffset(
                    (hole.right + gap).toInt(),
                    (hole.center.y - cardH / 2).coerceIn(edge, (h - cardH - edge).coerceAtLeast(edge)).toInt(),
                )
                h - hole.bottom >= cardH + gap + edge -> IntOffset(
                    (hole.center.x - cw / 2).coerceIn(edge, (w - cw - edge).coerceAtLeast(edge)).toInt(),
                    (hole.bottom + gap).toInt(),
                )
                else -> IntOffset(
                    (hole.center.x - cw / 2).coerceIn(edge, (w - cw - edge).coerceAtLeast(edge)).toInt(),
                    (hole.top - gap - cardH).coerceAtLeast(edge).toInt(),
                )
            }
            layout(constraints.maxWidth, constraints.maxHeight) { card.place(pos) }
        }
    }
}

/** The first page of a new install: what the app is, then "Get started" (adding a playlist). */
@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    val tv = isTv()
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { start.requestFocus() }
    }
    // (11.4) A TV: in two halves, all of it in view (in one column it was taller than the screen: going to the button at its
    // foot pushed the logo out at the top).
    if (tv) {
        Row(
            Modifier.fillMaxSize().background(Ink).padding(horizontal = 72.dp, vertical = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BrandMark(72.dp)
                Spacer(Modifier.height(22.dp))
                Text("Welcome to\nThe Player", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 48.sp, color = Paper)
                Spacer(Modifier.height(12.dp))
                Text("Your provider's live TV, films and series, in one place.", fontFamily = Sans, fontSize = 17.sp, lineHeight = 24.sp, color = Muted)
                Spacer(Modifier.height(28.dp))
                PaperButton("Get started", modifier = Modifier.focusRequester(start), onClick = onStart)
            }
            Spacer(Modifier.width(56.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { WelcomeLines(tv) }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandMark(64.dp)
            Spacer(Modifier.height(20.dp))
            Text("Welcome to The Player", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, color = Paper, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Your provider's live TV, films and series, in one place.",
                fontFamily = Sans,
                fontSize = 15.sp,
                color = Muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(26.dp))
            WelcomeLines(tv)
            Spacer(Modifier.height(26.dp))
            PaperButton("Get started", modifier = Modifier.focusRequester(start), onClick = onStart)
            Spacer(Modifier.height(10.dp))
            Text(
                "Next: add your playlist. Once it opens, a short guide shows you around.",
                fontFamily = Sans,
                fontSize = 12.sp,
                color = Faint,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun WelcomeLines(tv: Boolean) {
    WelcomeLine(navIcon(Section.LIVE), "Live TV with a TV guide", "Channels in rows by group, what's on now and later, reminders and recording.", tv)
    WelcomeLine(navIcon(Section.MOVIES), "Films and series", "Pick up where you stopped, follow a show, skip the intro.", tv)
    if (Addons.enabled) WelcomeLine(painterResource(R.drawable.ic_nav_addons), "Add-ons", "Stremio add-ons for even more films and series.", tv)
    WelcomeLine(painterResource(R.drawable.ic_pl_phone), "Phone and TV together", "Link them over Wi-Fi: your playlists, favourites and lists on both.", tv)
}

@Composable
private fun WelcomeLine(icon: Painter, title: String, text: String, tv: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.Start) {
        Box(Modifier.size(if (tv) 44.dp else 38.dp).background(Ink2, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Paper, modifier = Modifier.size(if (tv) 23.dp else 20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 18.sp else 15.sp, color = Paper)
            Text(text, fontFamily = Sans, fontSize = if (tv) 15.sp else 13.sp, lineHeight = if (tv) 21.sp else 18.sp, color = Muted)
        }
    }
}
