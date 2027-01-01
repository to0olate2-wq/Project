package app.falak.player.ui

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.falak.player.R

// ---- Themes: every colour on screen comes from the active palette ----
@Immutable
class Palette(
    val name: String,
    val dark: Boolean,
    /** page background */
    val ink: Color,
    /** raised surface */
    val ink2: Color,
    /** cards, tiles */
    val ink3: Color,
    val hairline: Color,
    /** main text */
    val paper: Color,
    /** secondary text */
    val muted: Color,
    /** tertiary text */
    val faint: Color,
    /** accent: live, progress, selection */
    val signal: Color,
    /** ratings */
    val amber: Color,
    /** film grain strength 0..1 */
    val grain: Float,
)

/**
 * The accent colour (8.45; the owner picked "colour themes" of what premium apps have): what's live,
 * progress and the selected item. Orange is the app's own; the dark and light pages each get a shade
 * that reads on them (11.4: by day at least 4.5:1 on every ground of the light pages, the cards' too). Kept as ARGB numbers too, for the player's own (non-Compose) views.
 */
class Accent(val key: String, val name: String, val darkArgb: Long, val lightArgb: Long) {
    val dark: Color get() = Color(darkArgb)
    val light: Color get() = Color(lightArgb)
}

object Accents {
    val ALL = listOf(
        Accent("orange", "Orange", 0xFFFF5A3C, 0xFFBF3319),
        Accent("red", "Red", 0xFFFF4D5E, 0xFFC61D32),
        Accent("pink", "Pink", 0xFFFF5FA2, 0xFFBC2769),
        Accent("purple", "Purple", 0xFFB384FF, 0xFF7446D1),
        Accent("blue", "Blue", 0xFF4FA3FF, 0xFF1A63C5),
        Accent("teal", "Teal", 0xFF2CCBC0, 0xFF09726B),
        Accent("green", "Green", 0xFF4CD787, 0xFF127440),
    )

    fun of(key: String): Accent = ALL.firstOrNull { it.key == key } ?: ALL[0]
}

/** The accent of the theme around (for a theme drawn inside another, e.g. an alert's buttons). */
@Composable
fun currentAccentKey(): String {
    val signal = LocalPalette.current.signal
    return Accents.ALL.firstOrNull { it.dark == signal || it.light == signal }?.key ?: "orange"
}

/** (12.3) The quiet words of the windows over the playing picture: a step brighter, as the picture comes through behind them. */
private fun Palette.overPicture(clear: Boolean) = Palette(
    name, dark, ink, ink2, ink3, hairline, paper,
    muted = if (clear) Color(0xFFE0D9CE) else muted, faint = Color(WindowGlass.quietInk(clear)),
    signal = signal, amber = amber, grain = grain,
)

/** This palette with [a] as its accent (the same palette for Orange). */
fun Palette.withAccent(a: Accent): Palette =
    if (a.key == "orange") this else Palette(name, dark, ink, ink2, ink3, hairline, paper, muted, faint, if (dark) a.dark else a.light, amber, grain)

/** Evenings and night: warm near-black, like a screening room. */
val DarkPalette = Palette(
    "Dark", true,
    ink = Color(0xFF121110), ink2 = Color(0xFF1B1918), ink3 = Color(0xFF282523), hairline = Color(0x29FFFFFF),
    paper = Color(0xFFF7F3EC), muted = Color(0xFFD2CBC1), faint = Color(0xFFA0988E),
    signal = Color(0xFFFF5A3C), amber = Color(0xFFF4BF55), grain = 0.35f,
)

/** Daytime: warm paper white with ink text. */
val LightPalette = Palette(
    "Light", false,
    ink = Color(0xFFF6F2EA), ink2 = Color(0xFFFFFFFF), ink3 = Color(0xFFEBE5DA), hairline = Color(0x22000000),
    paper = Color(0xFF16130F), muted = Color(0xFF4A423A), faint = Color(0xFF6D645B),
    signal = Color(0xFFBF3319), amber = Color(0xFF8D5B0F), grain = 0.10f,
)

/** (8.75) The Classic look at night: cool slate, flat (no grain), so it reads as its own look. */
val ClassicDarkPalette = Palette(
    "Classic dark", true,
    ink = Color(0xFF0F1316), ink2 = Color(0xFF171C21), ink3 = Color(0xFF222A31), hairline = Color(0x29FFFFFF),
    paper = Color(0xFFEEF2F5), muted = Color(0xFFC3CCD4), faint = Color(0xFF8E99A4),
    signal = Color(0xFFFF5A3C), amber = Color(0xFFF4BF55), grain = 0f,
)

/** (8.75) The Classic look by day: cool white. */
val ClassicLightPalette = Palette(
    "Classic light", false,
    ink = Color(0xFFF3F5F7), ink2 = Color(0xFFFFFFFF), ink3 = Color(0xFFE4E8EC), hairline = Color(0x22000000),
    paper = Color(0xFF12171C), muted = Color(0xFF3E4852), faint = Color(0xFF5E6872),
    signal = Color(0xFFBF3319), amber = Color(0xFF8D5B0F), grain = 0f,
)

/** (10.8) Stremio's own ground, day and night and in every look: near-black, so the pictures carry the page. */
val StremioPalette = Palette(
    "Stremio", true,
    ink = Color(0xFF0A0A10), ink2 = Color(0xFF14141D), ink3 = Color(0xFF20202C), hairline = Color(0x26FFFFFF),
    paper = Color(0xFFFFFFFF), muted = Color(0xFFBDBECB), faint = Color(0xFF8A8C9F),
    signal = Color(0xFFFF5A3C), amber = Color(0xFFF4BF55), grain = 0f,
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink
val Ink2: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink2
val Ink3: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink3
val Hairline: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.hairline
val Paper: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.paper
val Muted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
val Faint: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.faint
val Signal: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.signal
val Amber: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.amber

/**
 * Text on the accent colour (badges such as REC): dark on the dark look's bright orange (6.1:1),
 * white on the light look's deeper red (4.5:1). White on the bright orange was only 3.1:1.
 */
val OnSignal: Color @Composable @ReadOnlyComposable get() =
    LocalPalette.current.let { if (it.dark) it.ink else Color.White }

private val Lora = FontFamily(
    Font(R.font.lora_semibold, FontWeight.SemiBold),
    Font(R.font.lora_bold, FontWeight.Bold),
    Font(R.font.lora_italic, FontWeight.Medium, FontStyle.Italic),
)

/**
 * The headings' face: Lora in Cinema, Inter in Classic (8.75: each look its own face; the owner OK'd the
 * pictures, Classic plain and quick).
 */
val Serif: FontFamily @Composable @ReadOnlyComposable get() =
    if (LocalClassic.current) Sans else Lora

val Sans = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold),
)

/** Tabular numerals so clocks and channel numbers don't jitter. */
val Tabular = TextStyle(fontFamily = Sans, fontFeatureSettings = "tnum")

/**
 * Every Material role mapped to the palette, so built-in parts (chips, switches, dialogs, text
 * fields) never fall back to Material's default purple or to black text on a dark page.
 */
private fun schemeFor(p: Palette): androidx.compose.material3.ColorScheme {
    val selected = p.signal.copy(alpha = if (p.dark) 0.26f else 0.16f).compositeOver(p.ink2)
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.paper, onPrimary = p.ink,
        primaryContainer = selected, onPrimaryContainer = p.paper,
        inversePrimary = p.ink,
        secondary = p.signal, onSecondary = Color.White,
        secondaryContainer = selected, onSecondaryContainer = p.paper,
        tertiary = p.amber, onTertiary = p.ink,
        tertiaryContainer = p.ink3, onTertiaryContainer = p.paper,
        background = p.ink, onBackground = p.paper,
        surface = p.ink2, onSurface = p.paper,
        surfaceVariant = p.ink3, onSurfaceVariant = p.muted,
        surfaceTint = Color.Transparent,
        inverseSurface = p.paper, inverseOnSurface = p.ink,
        surfaceBright = p.ink3, surfaceDim = p.ink,
        surfaceContainerLowest = p.ink, surfaceContainerLow = p.ink2,
        surfaceContainer = p.ink2, surfaceContainerHigh = p.ink3, surfaceContainerHighest = p.ink3,
        outline = p.faint, outlineVariant = p.hairline,
        scrim = Color.Black,
        error = if (p.dark) Color(0xFFFF8A75) else Color(0xFFC62828),
        onError = if (p.dark) Color.Black else Color.White,
    )
}
private fun typeFor(Serif: FontFamily) = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineLarge = t.headlineLarge.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp),
        titleMedium = t.titleMedium.copy(fontFamily = Sans, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = Sans, letterSpacing = 0.sp, fontWeight = FontWeight.Medium),
        bodyLarge = t.bodyLarge.copy(fontFamily = Sans, letterSpacing = 0.sp),
        bodyMedium = t.bodyMedium.copy(fontFamily = Sans, letterSpacing = 0.sp),
        bodySmall = t.bodySmall.copy(fontFamily = Sans, letterSpacing = 0.sp),
        labelLarge = t.labelLarge.copy(fontFamily = Sans, letterSpacing = 0.sp, fontWeight = FontWeight.Medium),
        labelMedium = t.labelMedium.copy(fontFamily = Sans, letterSpacing = 0.sp, fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.copy(fontFamily = Sans, letterSpacing = 0.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun FalakTheme(dark: Boolean = true, layout: String = "auto", accent: String = "orange", classic: Boolean = false, grid: Boolean = false, glass: Boolean = false, clearWindows: Boolean? = null, overPicture: Boolean? = null, content: @Composable () -> Unit) {
    // (9.8) The Grid look is Classic's, with its own Live TV, Films and Series on a TV ([isGrid]).
    val classic = classic || grid
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = when (layout) {
        "tv" -> true
        "phone" -> false
        else -> remember(context) { detectTv(context) }
    }
    // (12.1) Glass is for phones and TVs (a tablet has its own pages, Tablet.kt: Cinema's there). On a TV it is always
    // dark: its lists are glass over the channel playing.
    val glass = glass && (tv || androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600)
    val dark = dark || glass && tv
    // (Remembered: a new palette each time would redraw every page.)
    // (8.75) Each look its own ground: Classic cool slate, Cinema warm.
    val lit = overPicture == true
    val clearer = clearWindows == true
    val palette = remember(dark, accent, classic, lit, clearer) {
        when {
            classic -> if (dark) ClassicDarkPalette else ClassicLightPalette
            else -> if (dark) DarkPalette else LightPalette
        }.withAccent(Accents.of(accent)).let { if (lit) it.overPicture(clearer) else it }
    }
    val scheme = remember(palette) { schemeFor(palette) }
    // (8.74) Always left to right: the app is in English, and its remote keys (Left = the groups, the menu…)
    // match the screen only that way. A device in Arabic used to mirror every page. Arabic names still read
    // right to left inside their own text.
    CompositionLocalProvider(
        LocalPalette provides palette, LocalIsTv provides tv, LocalClassic provides classic, LocalGrid provides grid, LocalGlass provides glass,
        // (12.3) The windows' glass; a theme inside another one (a notice's buttons) keeps what is round it.
        LocalClearWindows provides (clearWindows ?: LocalClearWindows.current), LocalOverPicture provides (overPicture ?: LocalOverPicture.current),
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) {
        val type = remember(classic) { typeFor(if (classic) Sans else Lora) }
        MaterialTheme(colorScheme = scheme, typography = type) {
            // Text and icons without an explicit colour use the theme's text colour
            // (Compose's default is black, which disappeared on the dark themes).
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides palette.paper,
                content = content,
            )
        }
    }
}

/**
 * (10.8, the owner: every add-on "under one theme") Stremio's pages look the same whatever the app's look and
 * light or dark setting: [StremioPalette], plain headings; only the accent colour is the app's.
 */
@Composable
fun StremioTheme(content: @Composable () -> Unit) {
    val accent = currentAccentKey()
    val palette = remember(accent) { StremioPalette.withAccent(Accents.of(accent)) }
    val scheme = remember(palette) { schemeFor(palette) }
    val type = remember { typeFor(Sans) }
    // (LocalClassic: the plain face for headings, see [Serif].)
    CompositionLocalProvider(LocalPalette provides palette, LocalClassic provides true, LocalGrid provides false) {
        MaterialTheme(colorScheme = scheme, typography = type) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides palette.paper, content = content)
        }
    }
}

/**
 * Dark or light right now. "auto": light from sunrise, dark from sunset, for where the device is
 * (worked out from its time zone, see [app.falak.player.data.SunTimes]). Checked every minute, so
 * it switches by itself, and follows a change of time zone.
 */
@Composable
fun rememberDarkTheme(mode: String): Boolean {
    if (mode == "dark") return true
    if (mode == "light") return false
    val context = androidx.compose.ui.platform.LocalContext.current
    val dark by androidx.compose.runtime.produceState(app.falak.player.data.SunTimes.isDark(context)) {
        while (true) {
            value = app.falak.player.data.SunTimes.isDark(context)
            val now = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000L - now % 60_000L + 50)
        }
    }
    return dark
}

/** TV layout (remote control, big screen) or phone/tablet layout; see Settings → Appearance. */
val LocalIsTv = staticCompositionLocalOf { false }

/** True when the TV layout is in use (detected, or chosen in Settings). */
@Composable
@ReadOnlyComposable
fun isTv(): Boolean = LocalIsTv.current

/**
 * The Classic look (8.60; the owner asked for TiviMate's way of working under our own name, saw the pictures and
 * said "Okay"): the menu as a rail at the side (TV) or TV / Guide / Films / Series / More (phones), no Home, Live TV
 * as the picture and what's on above a guide of the channels, groups in a panel from the left, Films and Series as
 * categories beside a grid. Everything else is the Cinema look's. See `ui/Classic.kt`.
 */
val LocalClassic = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun isClassic(): Boolean = LocalClassic.current

/**
 * The Grid look (9.8; the owner asked for TiviMate's way of working under another name, saw the pictures and said
 * yes; not the default): on a TV, Live TV opens on the guide (what's on and the picture above, the channels and their
 * programmes under it), Left opens the groups, Left again the menu; Films and Series are categories beside the
 * posters; no menu along the top on those pages. Everything else is Classic's ([isClassic] is true too), phones
 * included. See `ui/Grid.kt`.
 */
val LocalGrid = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun isGrid(): Boolean = LocalGrid.current

/**
 * The Glass look (12.1; the owner saw the pictures and asked for it as a look of its own): the picture is the screen, the lists
 * are see-through glass over it. Everything it doesn't replace is Cinema's. False on tablets. See `ui/Glass.kt`.
 */
val LocalGlass = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun isGlass(): Boolean = LocalGlass.current

/**
 * Many Android TV boxes don't report themselves as televisions, so also look for the TV
 * launcher feature and for the absence of a touch screen.
 */
fun detectTv(context: android.content.Context): Boolean {
    tvDetected?.let { return it }
    val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    val pm = context.packageManager
    // (8.69) Asked once: each answer was a call to the system (the phone check saw it on the main thread).
    return (
        mode == Configuration.UI_MODE_TYPE_TELEVISION ||
            pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("android.software.leanback_only") ||
            !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
        ).also { if (android.os.Build.FINGERPRINT != "robolectric") tvDetected = it }
}

@Volatile private var tvDetected: Boolean? = null

/** Quiet surface: a step lighter than the page, with a hairline edge. */
@Composable
fun Modifier.panel(shape: Shape, raised: Boolean = false): Modifier = this
    .clip(shape)
    .background(if (raised) Ink3 else Ink2)
    .border(1.dp, Hairline, shape)

/**
 * Remote-control focus for rows and buttons: a clean paper outline. On a TV (8.48) the outline
 * fades in and the element grows a little (8 dp across at most, so wide rows barely move). Only
 * the drawing follows the animation (graphicsLayer / draw phase): nothing is measured or composed
 * again while it runs, and it runs only when the focus moves, never on its own.
 */
@Composable
fun Modifier.focusRing(shape: Shape = RoundedCornerShape(8.dp)): Modifier {
    var focused by remember { mutableStateOf(false) }
    val tv = isTv()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS), label = "focusRing")
    val grow = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    // (The same kinds of modifiers whatever the focus: a changing chain can lose the focus.)
    return this
        .zIndex(if (focused) 1f else 0f)
        .then(
            if (tv) {
                Modifier.graphicsLayer {
                    val s = 1f + lit * minOf(0.05f, if (size.width > 0f) grow / size.width else 0f)
                    scaleX = s
                    scaleY = s
                }
            } else {
                Modifier
            },
        )
        .onFocusChanged { focused = it.isFocused }
        .focusOutline(shape, Paper) { if (tv) lit else if (focused) 1f else 0f }
}

internal const val CARD_FOCUS_MS = 120

/** Remote-control focus for cards: lifts quickly (no bounce), the outline fading in with it, the shadow at once. */
@Composable
fun Modifier.cardFocus(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    // (8.90, the owner OK'd it) A short grow with no bounce (was a bouncy spring of ~0.5 s, two cards at each move),
    // and the shadow there at once instead of growing frame by frame: far fewer frames to draw on a slow box.
    val lit by animateFloatAsState(
        if (focused) 1f else 0f,
        tween(CARD_FOCUS_MS, easing = FastOutSlowInEasing),
        label = "cardFocus",
    )
    // (11.3) 8 dp across at most: a wide card grew past the edge of its row, which cut the outline on its left.
    val grow = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    return this
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            val s = 1f + lit * minOf(0.06f, if (size.width > 0f) grow / size.width else 0f)
            scaleX = s
            scaleY = s
            shadowElevation = if (focused) 18f else 0f
            this.shape = shape
            clip = false
        }
        .onFocusChanged { focused = it.isFocused }
        .focusOutline(shape, Paper) { lit }
}

/** How long the remote rests on a tab before it opens (TV, 8.49): passing over one opens nothing. */
internal const val OPEN_ON_REST_MS = 400L

/**
 * TV (8.49, the owner: Live, Films, Series… "only hover it should open its content"): the remote
 * resting on this tab for [OPEN_ON_REST_MS] opens it, no OK needed; [enabled] off (where it is open
 * already) does nothing.
 */
@Composable
fun Modifier.openOnRest(enabled: Boolean, moved: () -> Boolean = NavKeys::sideways, onOpen: () -> Unit): Modifier {
    // Moved here by Left / Right (8.50): focus that only lands here (a page or a window closing and
    // the focus falling back to the menu) opens nothing. In 8.49 it did, and some Settings went Home.
    var arrived by remember { mutableStateOf(false) }
    val open = androidx.compose.runtime.rememberUpdatedState(onOpen)
    androidx.compose.runtime.LaunchedEffect(arrived, enabled) {
        if (arrived && enabled) {
            kotlinx.coroutines.delay(OPEN_ON_REST_MS)
            NavKeys.restOpenNow()
            open.value()
        }
    }
    return this.onFocusChanged { arrived = it.hasFocus && moved() }
}

/**
 * When Left or Right was last pressed in a row of tabs (8.53: the rows note it themselves with
 * [notesSideways]; nothing app-wide listens to the keys): tells a move along the row from focus just landing.
 */
object NavKeys {
    @Volatile private var at = 0L

    fun sidewaysNow() {
        at = android.os.SystemClock.uptimeMillis()
    }

    /** Left or Right pressed in such a row a moment ago. */
    fun sideways(): Boolean = android.os.SystemClock.uptimeMillis() - at < 500

    /** (10.9) TV: the key pressed last (0: none yet), for whether the remote is on its way to the menu. */
    @Volatile var last = 0

    /** (11.3) TV: when it was pressed (uptime). */
    @Volatile var lastAt = 0L

    // 8.61, the Classic look's side menu: Up / Down pressed in it.
    @Volatile private var upDownAt = 0L

    fun upDownNow() {
        upDownAt = android.os.SystemClock.uptimeMillis()
    }

    /** Up or Down pressed in the side menu a moment ago. */
    fun upDown(): Boolean = android.os.SystemClock.uptimeMillis() - upDownAt < 500

    // 8.73 (the menu along the top in every look): a page opened by the remote resting on its tab.
    @Volatile private var restAt = 0L

    fun restOpenNow() {
        restAt = android.os.SystemClock.uptimeMillis()
    }

    /**
     * A page was just opened by the remote resting on its tab in a menu: the remote stays in the menu (pages that
     * take the remote as they open leave it there; Down brings it into the page).
     */
    fun restOpened(): Boolean = android.os.SystemClock.uptimeMillis() - restAt < 2_000
}

/** The side menu (8.61): notes Up / Down pressed in it, so its sections open on rest (and lets the key go on). */
fun Modifier.notesUpDown(): Modifier = onPreviewKeyEvent { e ->
    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
        (e.key == androidx.compose.ui.input.key.Key.DirectionUp || e.key == androidx.compose.ui.input.key.Key.DirectionDown)
    ) {
        NavKeys.upDownNow()
    }
    false
}

/** A row of tabs that open on rest: notes Left / Right pressed in it (and lets the key go on). */
fun Modifier.notesSideways(): Modifier = onPreviewKeyEvent { e ->
    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
        (e.key == androidx.compose.ui.input.key.Key.DirectionLeft || e.key == androidx.compose.ui.input.key.Key.DirectionRight)
    ) {
        NavKeys.sidewaysNow()
    }
    false
}

/**
 * Glass (8.55, the owner picked "C"): a see-through surface, a light tint of the text colour with a hairline,
 * so the picture behind shows through. Android can't blur what is behind a view on these TVs, so it is tint
 * only. [GLASS_LIT_FILL] = the tint under the remote.
 */
internal const val GLASS_FILL = 0.10f
internal const val GLASS_EDGE = 0.22f
internal const val GLASS_LIT_FILL = 0.26f

@Composable
fun Modifier.glass(shape: Shape): Modifier {
    val paper = Paper
    return this.clip(shape).background(paper.copy(alpha = GLASS_FILL), shape).border(1.dp, paper.copy(alpha = GLASS_EDGE), shape)
}

/**
 * (11.4) The one way "this is the one picked" is drawn, in lists as on the chips ([TagChip]): lit glass with a bright edge.
 * (It was five: white, orange, grey, an orange bar beside grey, an orange outline.) Not picked: nothing.
 */
@Composable
internal fun Modifier.pickedLine(selected: Boolean, shape: androidx.compose.ui.graphics.Shape): Modifier {
    if (!selected) return this
    val paper = Paper
    return this.background(paper.copy(alpha = GLASS_LIT_FILL * 0.7f), shape).border(1.dp, paper.copy(alpha = 0.55f), shape)
}

/** (11.4) The same for a chip: glass, lit when it is the one picked. */
@Composable
internal fun Modifier.pickedChip(selected: Boolean, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val paper = Paper
    return this.background(paper.copy(alpha = if (selected) GLASS_LIT_FILL else GLASS_FILL), shape)
        .border(if (selected) 1.5.dp else 1.dp, paper.copy(alpha = if (selected) 0.8f else GLASS_EDGE), shape)
}

/** (11.4) How far a programme or a film is, in the lists: quiet, not the accent (see [thinProgress]). */
val Along: Color @Composable get() = Paper.copy(alpha = 0.55f)

/**
 * (11.1) How far something is (a programme, a film), as one thin line over a quiet track. The same in every
 * look and on every page: some lists had it in the ratings' amber, and by day the track (white) didn't show at all.
 * (11.4) Quiet in the lists: with the accent on ten rows at once nothing stood out. The accent is for the channel or title
 * at the top of a page (the one the remote is on), the "now" line, what is live and what is recording.
 * Drawn as one element, not two boxes (rows of it scroll past). Under the remote, on a white row: [fill] and [track].
 */
@Composable
fun Modifier.thinProgress(done: Float, fill: Color = Along, track: Color = Paper.copy(alpha = 0.16f)): Modifier =
    this.drawBehind {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * done.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(fill, size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = r)
    }

/**
 * Where "now" is in a row of programmes: one line down the page (11.2, the owner: 11.1's short pieces at each row's foot
 * looked like a fault). It is drawn before the programmes, so their names are written over it, and carries on through the
 * [gap] under the row; a little see-through, so it never competes with the letters on it.
 */
internal fun Modifier.nowLine(x: androidx.compose.ui.unit.Dp, color: Color, gap: androidx.compose.ui.unit.Dp): Modifier =
    this.drawBehind {
        val at = x.toPx()
        if (at < 0f || at > size.width) return@drawBehind
        drawRect(color.copy(alpha = NOW_LINE), androidx.compose.ui.geometry.Offset(at, 0f), androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height + gap.toPx()))
    }

internal const val NOW_LINE = 0.5f

/**
 * (11.1) A tint of the text's colour over the page: lighter at night, darker by day. (Plain white was used in places, and by
 * day nothing of it showed: Classic's programme boxes, the channel picked on a phone.)
 */
@Composable
@ReadOnlyComposable
internal fun tint(alpha: Float): Color = Paper.copy(alpha = alpha)

/** (11.1) On the black of a picture or a badge, by day too: light words, the bright amber. */
internal val OnBlack = Color(0xFFF7F3EC)
internal val AmberOnBlack = Color(0xFFF4BF55)

/** How long the focus takes to show and to leave (TV, 8.48): quick, so the remote never waits for it. */
internal const val FOCUS_IN_MS = 140
internal const val FOCUS_OUT_MS = 110

/**
 * A 2 dp paper outline inside the edge, as `border` drew it, at the strength [alpha] gives (read
 * while drawing, so an animated value only redraws).
 */
internal fun Modifier.focusOutline(shape: Shape, color: Color, alpha: () -> Float): Modifier = drawWithContent {
    drawContent()
    val a = alpha()
    val w = 2.dp.toPx()
    // (Something squeezed to nothing, as in a window the keyboard has just come up over, has no inside: `inset` stops
    // the app there.)
    if (a > 0.01f && size.minDimension > w) {
        inset(w / 2f) {
            drawOutline(shape.createOutline(size, layoutDirection, this), color.copy(alpha = a.coerceAtMost(1f)), style = Stroke(w))
        }
    }
}
