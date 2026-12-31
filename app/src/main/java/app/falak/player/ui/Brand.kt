package app.falak.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import kotlinx.coroutines.delay
import java.util.Date

/** The page: theme background, a soft pool of light at the top, and a faint film grain. */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val pal = LocalPalette.current
    val grain = ImageBitmap.imageResource(R.drawable.grain)
    val brush = remember(grain) { ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)) }
    val glow = if (pal.dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.7f)
    // The grain is a full-screen layer drawn on every frame: skip it where the graphics chip is weak.
    val context = LocalContext.current
    val tv = isTv()
    val withGrain = remember(tv, pal) {
        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        pal.grain > 0f && !tv && !am.isLowRamDevice
    }
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        drawRect(pal.ink)
        drawRect(
            Brush.radialGradient(
                listOf(glow, Color.Transparent),
                center = Offset(size.width * 0.25f, 0f),
                radius = maxOf(size.width, size.height) * 0.75f,
            ),
        )
        if (withGrain) drawRect(brush, alpha = pal.grain)
    }
}

/** The "P" mark (counter = play button) on its ink tile. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(Color(0xFF211E1C))
            .border(1.dp, Hairline, RoundedCornerShape(size * 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "The Player",
            modifier = Modifier.size(size * 1.55f),
        )
    }
}

/** Screenshot tests: progress lines stand still (a moving one never lets a test settle: it hangs). */
internal var stillForTest = false

/** (11.6) The lock before the name of a group behind the PIN (an emoji until then, another picture on every device). */
@Composable
internal fun LockMark(size: Dp = 13.dp) {
    Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Muted, modifier = Modifier.padding(end = 6.dp).size(size))
}

/**
 * (11.6) How far something is, as one whole line, the same on every page: Material's own had a gap where it stopped and
 * a dot at its end. [modifier] says how wide and how high.
 */
@Composable
fun ProgressLine(done: Float, modifier: Modifier = Modifier, color: Color = Signal, track: Color = Hairline) {
    Spacer(
        modifier
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(done.coerceIn(0f, 1f), 0f..1f)
            }
            .thinProgress(done, color, track),
    )
}

/** A thin progress line that keeps moving (standing still in screenshot tests). */
@Composable
fun BusyLine(modifier: Modifier) {
    if (stillForTest) {
        ProgressLine(0.4f, modifier.height(4.dp))
    } else {
        androidx.compose.material3.LinearProgressIndicator(modifier = modifier, color = Signal, trackColor = Hairline)
    }
}

/**
 * The app opening: the logo in the middle (where Android's own launch screen had it), the name,
 * and what's happening, until the lists are ready.
 */
@Composable
fun StartScreen(status: String) {
    val tv = isTv()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark(if (tv) 104.dp else 88.dp)
            Spacer(Modifier.height(20.dp))
            Wordmark(if (tv) 28 else 24)
            Spacer(Modifier.height(22.dp))
            BusyLine(Modifier.width(120.dp).height(2.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                status,
                fontSize = if (tv) 15.sp else 13.sp,
                color = Muted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
        }
    }
}

/** "The Player•" — italic article, upright name, a signal-red full stop. */
@Composable
fun Wordmark(size: Int = 22) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            "The ",
            fontFamily = Serif,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Medium,
            fontSize = (size * 0.66f).sp,
            color = Muted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(bottom = (size * 0.12f).dp),
        )
        Text("Player", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = size.sp, color = Paper, maxLines = 1, softWrap = false)
        Box(
            Modifier
                .padding(start = (size * 0.08f).dp, bottom = (size * 0.24f).dp)
                .size((size * 0.2f).dp)
                .background(Signal, CircleShape),
        )
    }
}

@Composable
fun Clock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val format = remember(context) { app.falak.player.data.AppDates.time(context) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    Text(format.format(Date(now)), style = Tabular.copy(fontSize = 15.sp), color = Muted, maxLines = 1, softWrap = false, modifier = modifier)
}

/** Small red caps line above titles, like a newspaper kicker. */
@Composable
fun Kicker(text: String, color: Color = Signal) {
    Text(
        text.uppercase(),
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.6.sp,
        color = color,
    )
}

/**
 * Main action, in every look (11.2, the owner chose it over the glass one, Classic's accent one and the square-cornered one):
 * a white pill, dark by day. White already, it can't light up under the remote: a ring in the accent colour shows outside it.
 */
@Composable
fun PaperButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, /** (11.7) Several in a narrow place. */ compact: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by androidx.compose.animation.core.animateFloatAsState(
        if (focused) 1f else 0f,
        androidx.compose.animation.core.tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS),
        label = "mainButton",
    )
    val ring = Signal
    Row(
        modifier
            .heightIn(min = if (compact) 38.dp else 44.dp)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (lit > 0.01f) {
                    val out = 4.5.dp.toPx()
                    drawRoundRect(
                        ring.copy(alpha = lit),
                        topLeft = Offset(-out, -out),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + out),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()),
                    )
                }
            }
            .clip(RoundedCornerShape(50))
            .background(if (enabled) Paper else Paper.copy(alpha = 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = Ink, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 14.sp else 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * A glass button (8.55, the owner picked "C"; since 11.2 the main one, Play or Watch, is [PaperButton]): see-through over the picture; under the remote the tint grows,
 * the edge brightens and a soft ring shows outside it. [text] null = a round icon button with no words (its
 * [label] is read out).
 */
@Composable
fun GlassButton(
    text: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    label: String = text.orEmpty(),
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // (8.48) Only while the focus moves; read in the draw phase.
    val lit by androidx.compose.animation.core.animateFloatAsState(
        if (focused) 1f else 0f,
        androidx.compose.animation.core.tween(if (focused) FOCUS_IN_MS else FOCUS_OUT_MS),
        label = "glassButton",
    )
    val paper = Paper
    Row(
        modifier
            // (8.91) 44 dp, as Classic's buttons: one size in every look.
            .then(if (text == null) Modifier.size(44.dp) else Modifier.height(44.dp))
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                drawRoundRect(paper.copy(alpha = GLASS_FILL + (GLASS_LIT_FILL - GLASS_FILL) * lit), cornerRadius = r)
                drawRoundRect(
                    paper.copy(alpha = GLASS_EDGE + (0.8f - GLASS_EDGE) * lit),
                    cornerRadius = r,
                    style = androidx.compose.ui.graphics.drawscope.Stroke((1f + 0.5f * lit).dp.toPx()),
                )
                if (lit > 0.01f) {
                    val out = 4.dp.toPx()
                    drawRoundRect(
                        paper.copy(alpha = 0.35f * lit),
                        topLeft = Offset(-out, -out),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + out),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
                    )
                }
            }
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = if (text == null) 0.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = if (text == null) label else null, tint = paper, modifier = Modifier.size(if (text == null) 22.dp else 18.dp))
        if (text != null) {
            Spacer(Modifier.width(8.dp))
            Text(text, color = paper, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

/** Secondary action, beside [PaperButton]: the same pill, a hairline outline; under the remote it lights up as well. */
@Composable
fun GhostButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinePill(text, icon?.let { androidx.compose.ui.graphics.vector.rememberVectorPainter(it) }, modifier, onClick = onClick)
}

@Composable
internal fun OutlinePill(text: String, icon: androidx.compose.ui.graphics.painter.Painter?, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    val paper = Paper
    Row(
        modifier
            .heightIn(min = if (compact) 38.dp else 44.dp)
            .onFocusChanged { focused = it.hasFocus }
            .focusRing(shape)
            .clip(shape)
            .drawBehind { if (focused) drawRect(paper.copy(alpha = GLASS_LIT_FILL)) }
            .border(1.dp, paper.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = paper, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = paper, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = if (compact) 14.sp else 15.sp)
    }
}

/** (12.2) At least [min] tall, what is in it in the middle: small buttons are one height, not their letters' height and some. */
internal fun Modifier.tall(min: Dp = 36.dp): Modifier = this.heightIn(min = min).wrapContentHeight(Alignment.CenterVertically)

/** Filter chip: outline, or filled paper when selected. Long-press for options. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TagChip(
    text: String,
    selected: Boolean,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** A line icon before the words (11.4; an emoji looked different on every device). */
    icon: androidx.compose.ui.graphics.painter.Painter? = null,
    onClick: () -> Unit,
) {
    // (10.5) A TV's Settings: a chip is only its name when it is the one picked (the setting's line), or a line of
    // its own in the choices panel.
    when (LocalChoiceMode.current) {
        ChoiceMode.SUMMARY -> {
            if (selected) Text(text, color = if (isTv()) Paper else Muted, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            return
        }
        ChoiceMode.PANEL -> {
            ChoiceLine(text, selected, modifier, onClick)
            return
        }
        ChoiceMode.NORMAL -> Unit
    }
    val shape = RoundedCornerShape(50)
    // 8.57 ("C" everywhere): see-through glass; the one picked is lit, with a bright edge.
    val paper = Paper
    val fill by animateColorAsState(
        paper.copy(alpha = if (selected) GLASS_LIT_FILL else GLASS_FILL),
        tween(220),
        label = "chipBg",
    )
    val edge by animateColorAsState(paper.copy(alpha = if (selected) 0.8f else GLASS_EDGE), tween(220), label = "chipEdge")
    // (12.2) One height for every chip, its words in the middle of it whatever their letters.
    Row(
        modifier
            .focusRing(shape)
            .clip(shape)
            .background(fill)
            .border(if (selected) 1.5.dp else 1.dp, edge, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = paper, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = paper,
            fontFamily = Sans,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/** Serif section title with an optional count and "See all". */
@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null, count: String? = null, /** (10.9) The row it heads, for coming back to its "See all". */ row: String? = null, locked: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (locked) LockMark(18.dp)
            // Always one line: a long provider group name ("TOP MOVIES 4K 3840P DOLBY AUDIO") is cut
            // short instead of squeezing "See all" into a tall column that left a gap under the row.
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = Paper,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            // How many are in it (Live TV's rows), right after the name.
            if (count != null) {
                Spacer(Modifier.width(10.dp))
                Text(count, color = Muted, fontFamily = Sans, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
        }
        if (onSeeAll != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                "See all  →",
                color = Muted,
                fontFamily = Sans,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                modifier = (if (row != null) Modifier.comeBackHere(row, SEE_ALL) else Modifier)
                    .focusRing(RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSeeAll)
                    .tall(32.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** Thin rule used to separate list rows. */
@Composable
fun Rule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Hairline))
}

@Composable
fun LiveDot(size: Dp = 7.dp) {
    Box(Modifier.size(size).background(Signal, CircleShape))
}

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

/**
 * A page's title row: back arrow, title (and a small line under it), optional actions on the
 * right. The arrow and the action icons sit on the page's edges (their touch areas reach past
 * them), so the header lines up with the content below it.
 */
@Composable
fun PageHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    /** The search of everything at the right (8.48), unless the menu on show has it or the page has its own. */
    search: Boolean = true,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Paper,
            )
        }
        Column(Modifier.weight(1f).offset(x = (-10).dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = Paper,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (subtitle != null) Text(subtitle, fontFamily = Sans, fontSize = 12.sp, color = Faint, maxLines = 1)
        }
        Row(Modifier.offset(x = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            actions()
            if (search && LocalShell.current != ShellMode.TOP && !(LocalShell.current == ShellMode.RAIL && isTablet())) SearchAnywhereButton()
        }
    }
}

/** Opens the search of everything from any page (8.48); null while no playlist is open. */
val LocalOpenSearch = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** A magnifier that opens the search of everything ([LocalOpenSearch]); nothing when there is none. */
@Composable
fun SearchAnywhereButton(modifier: Modifier = Modifier) {
    val open = LocalOpenSearch.current ?: return
    androidx.compose.material3.IconButton(onClick = open, modifier = modifier.focusRing(androidx.compose.foundation.shape.CircleShape)) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(app.falak.player.R.drawable.ic_nav_search),
            contentDescription = "Search",
            tint = Paper,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Side margin of full-width pages: wide on TV (TV safe area), narrow on phones. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun pageMargin(): androidx.compose.ui.unit.Dp = if (isTv()) TV_SAFE_SIDE else 16.dp

/** Choice chips that wrap onto more lines when they don't fit (every option stays in view). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    when (LocalChoiceMode.current) {
        // (10.5) The picked ones side by side on the setting's line; in the panel, one line each.
        ChoiceMode.SUMMARY -> {
            androidx.compose.foundation.layout.Row(
                modifier,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { content() }
            return
        }
        ChoiceMode.PANEL -> {
            Column(modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) { content() }
            return
        }
        ChoiceMode.NORMAL -> Unit
    }
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) { content() }
}

/**
 * (10.5, the owner: Settings easier on the TV) How chips draw: as chips ([NORMAL]); only the picked one's name, on a
 * setting's line ([SUMMARY]); or one line each with a tick, in the panel that OK on the setting opens ([PANEL]).
 */
enum class ChoiceMode { NORMAL, SUMMARY, PANEL }

val LocalChoiceMode = androidx.compose.runtime.staticCompositionLocalOf { ChoiceMode.NORMAL }

/** In the choices panel: called after a choice is picked (the panel closes for a setting with one answer). */
val LocalChoicePicked = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** (11.3) The choices panel has just opened, until [over]: only then does the picked line take the remote. */
class ChoiceOpening {
    var over = false
}

val LocalChoiceOpening = androidx.compose.runtime.staticCompositionLocalOf<ChoiceOpening?> { null }

/** A choice in the panel: its name, and a tick on the one picked. The one picked takes the remote first. */
@Composable
private fun ChoiceLine(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val picked = LocalChoicePicked.current
    val opening = LocalChoiceOpening.current
    val shape = RoundedCornerShape(12.dp)
    val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    if (selected) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (opening?.over == true) return@LaunchedEffect
            repeat(6) {
                kotlinx.coroutines.delay(40)
                if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }
    androidx.compose.foundation.layout.Row(
        modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.focusRequester(first) else Modifier)
            .focusRing(shape)
            .clip(shape)
            .background(if (selected) Paper.copy(alpha = GLASS_LIT_FILL) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable {
                onClick()
                picked?.invoke()
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = Paper,
            fontFamily = Sans,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) Text("✓", color = Signal, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
