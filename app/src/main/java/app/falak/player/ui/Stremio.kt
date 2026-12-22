package app.falak.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.Addon
import app.falak.player.data.AddonItem
import app.falak.player.data.AddonWatch
import app.falak.player.data.Addons
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Settings
import app.falak.player.data.Watch
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Stremio's pages (10.8; the owner: every add-on inside one entry, "one theme" for all of them, close to Nuvio's
 * way: a large picture on top, rows of posters under it). Always dark, the same in every look ([StremioTheme]).
 *
 *  - Home, Films, Series: the title on show large at the top, then Continue watching, My list and a row for each
 *    list of each add-on. On a TV the large title is the card the remote is on; on a phone the first titles take
 *    turns, a swipe goes on.
 *  - Add-ons: the one place to add, switch off and remove them, each with what it does here.
 *  - The title's page and its sources are in AddonsUi.kt.
 */

/** "★ 7.8  ·  1963  ·  Film  ·  Comedy, Mystery". */
internal fun titleLine(item: AddonItem): String = listOfNotNull(
    item.rating.ifBlank { null }?.let { ratingLabel(it) },
    item.year.ifBlank { null },
    if (item.type == "series") "Series" else if (item.type == "movie") "Film" else item.type.replaceFirstChar { it.uppercase() },
    item.genres.take(2).joinToString(", ").ifBlank { null },
).joinToString("  ·  ")

internal fun AddonWatch.asItem() = AddonItem(addonUrl = "", id = id, type = type, name = name, poster = poster)

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun StremioHome(
    m: AddonsModel,
    saved: List<AddonItem>,
    watch: List<AddonWatch>,
    onLeave: () -> Unit,
    onList: (AddonItem) -> Unit,
    onForget: (AddonWatch) -> Unit,
    onReload: () -> Unit,
    listsNote: String?,
    onAddLists: () -> Unit,
) {
    val tv = isTv()
    val tab = m.tab
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portrait = !tv && maxWidth < 600.dp && maxHeight >= maxWidth
        val phoneSide = !portrait && isPhone()
        val featured = if (tab == AddonsModel.Tab.MINE) emptyList() else m.featured(tab)
        val at = if (featured.isEmpty()) 0 else (m.heroAt[tab] ?: 0).mod(featured.size)
        val lead = featured.getOrNull(at)
        // TV: the card the remote is on; the picture behind follows once it rests there.
        val words = if (tv) rememberRested(m.spot ?: lead, PANEL_REST_MS) else lead
        val art = if (tv) rememberRested(m.spot ?: lead) else lead
        LaunchedEffect(words?.type, words?.id) {
            val item = words ?: return@LaunchedEffect
            delay(500)
            m.readAbout(item)
        }
        val list = m.pageState(tab)
        val atTop by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 } }
        // Phones and tablets: the large title's words have come up under the bar, which gets a ground of its own then.
        val underBar by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > list.layoutInfo.viewportSize.height / 5 } }
        LaunchedEffect(at, featured.size, tab, atTop, m.spot == null) {
            if (featured.size > 1 && (if (tv) m.spot == null else atTop)) {
                delay(7_000)
                m.heroAt[tab] = (at + 1) % featured.size
            }
        }
        val heroHeight = when {
            portrait -> minOf(maxHeight * 0.66f, maxWidth * 1.4f)
            phoneSide -> maxHeight * 0.78f
            else -> maxHeight * 0.58f
        }
        if (art != null && tab != AddonsModel.Tab.MINE) {
            val whole = m.whole(art)
            MarqueeBackdrop(
                backdrop = whole.background.ifBlank { null },
                poster = whole.poster.ifBlank { null },
                name = whole.name,
                list = list,
                mode = if (portrait) ArtMode.PORTRAIT else if (tv) ArtMode.BAND else ArtMode.POSTER,
                scrolls = !tv,
                full = tv,
                modifier = Modifier.fillMaxWidth().height(if (tv) maxHeight else heroHeight),
            )
        }

        // What a card tells the page, and where its row stands.
        val scope = rememberCoroutineScope()
        val inherited = LocalBringIntoViewSpec.current
        val scroller = remember(list, tv) { if (tv) HomeScroller(list, scope, inherited) else null }
        val returning = m.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 }
        LaunchedEffect(m.returnFocus) {
            if (m.returnFocus != null) {
                delay(2_500)
                m.returnFocus = null
            }
        }
        val rowStates = remember(m, tab) { { key: String -> m.rowState(tab, key) } }
        val tapped = remember(m) { { row: String?, id: String -> m.lastCard = ReturnFocus(row, id) } }
        val rows: LazyListScope.() -> Unit = {
            stremioRows(m, tab, saved, watch, onForget, onReload, listsNote, onAddLists)
        }
        CompositionLocalProvider(
            LocalHomeScroller provides scroller,
            LocalBringIntoViewSpec provides (scroller?.manual ?: inherited),
            LocalRowStates provides rowStates,
            LocalCardTap provides tapped,
            LocalReturnFocus provides returning,
            // (TV: the words over the rows name the card.)
            LocalPosterCaptions provides !tv,
        ) {
            if (tv) {
                Column(Modifier.fillMaxSize().padding(top = TV_SAFE_TOP)) {
                    StremioTopBar(m, focusTab = m.returnFocus == null, onLeave = onLeave)
                    if (tab == AddonsModel.Tab.MINE) {
                        PortalMine(m, saved)
                    } else {
                        if (words != null) StremioWords(m.whole(words), Modifier.padding(horizontal = TV_SAFE_SIDE).fillMaxWidth().height(172.dp))
                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth().onPlaced { scroller?.viewport = it },
                            state = list,
                            contentPadding = PaddingValues(bottom = 40.dp),
                        ) { rows() }
                    }
                }
            } else {
                val page: @Composable (Dp) -> Unit = { top ->
                    if (tab == AddonsModel.Tab.MINE) {
                        Box(Modifier.fillMaxSize().padding(top = top)) { PortalMine(m, saved) }
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = if (portrait) BAR_HEIGHT + 28.dp else 28.dp)) {
                            item(key = "hero") {
                                if (lead == null) {
                                    Spacer(Modifier.height(top))
                                } else {
                                    StremioHero(
                                        m.whole(lead), featured.size, at, heroHeight, centred = portrait, tight = phoneSide,
                                        saved = saved.any { it.type == lead.type && it.id == lead.id },
                                        onAt = { m.heroAt[tab] = it },
                                        onOpen = { m.openItem(lead) },
                                        onList = { onList(lead) },
                                    )
                                }
                            }
                            rows()
                        }
                    }
                }
                when {
                    phoneSide -> Row(Modifier.fillMaxSize()) {
                        PortalRail(m, onBack = onLeave)
                        Box(Modifier.weight(1f).fillMaxHeight()) { page(12.dp) }
                    }
                    !portrait -> Box(Modifier.fillMaxSize()) {
                        page(64.dp)
                        StremioTopBar(m, focusTab = false, onLeave = onLeave, modifier = Modifier.topShade(solid = underBar || lead == null))
                    }
                    else -> {
                        val chrome = remember { Chrome() }
                        LaunchedEffect(tab) { chrome.show() }
                        Box(Modifier.fillMaxSize().nestedScroll(chrome.connection)) {
                            page(60.dp)
                            AnimatedVisibility(!chrome.hidden, enter = fadeIn(), exit = fadeOut()) {
                                PhoneTopBar(m, onLeave, Modifier.topShade(solid = underBar || lead == null))
                            }
                            AnimatedVisibility(!chrome.hidden, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                                PortalBar(m.tab) { m.tab = it }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Around Stremio's grids (See all, the search): TV, back from a title the remote is on its poster again (10.9). */
@Composable
internal fun StremioReturn(m: AddonsModel, content: @Composable () -> Unit) {
    val tv = isTv()
    val returning = m.returnFocus?.takeIf { tv && System.currentTimeMillis() - it.at < 5_000 }
    LaunchedEffect(m.returnFocus) {
        if (m.returnFocus != null) {
            delay(2_500)
            m.returnFocus = null
        }
    }
    val tapped = remember(m) { { row: String?, id: String -> m.lastCard = ReturnFocus(row, id) } }
    CompositionLocalProvider(LocalCardTap provides tapped, LocalReturnFocus provides returning, content = content)
}

/** Dark behind the bar over the page: a soft shade on the picture, the page's own ground once it has scrolled past. */
@Composable
private fun Modifier.topShade(solid: Boolean): Modifier {
    val ink = Ink
    return background(if (solid) Brush.verticalGradient(0.7f to ink, 1f to ink.copy(alpha = 0f)) else Brush.verticalGradient(0f to ink.copy(alpha = 0.55f), 1f to Color.Transparent))
}

/** The rows of a page: what you were watching, your list, then each list of each add-on. */
private fun LazyListScope.stremioRows(
    m: AddonsModel,
    tab: AddonsModel.Tab,
    saved: List<AddonItem>,
    watch: List<AddonWatch>,
    onForget: (AddonWatch) -> Unit,
    onReload: () -> Unit,
    listsNote: String?,
    onAddLists: () -> Unit,
) {
    val rows = m.rowsFor(tab)
    if (m.loading && m.addons.isEmpty()) item(key = "loading") { Inset { StremioNote("Reading your add-ons…") } }
    val going = watch.filter {
        when (tab) {
            AddonsModel.Tab.FILMS -> it.type == "movie"
            AddonsModel.Tab.SERIES -> it.type == "series"
            else -> true
        }
    }
    if (going.isNotEmpty()) {
        item(key = "continue") {
            Inset {
                Shelf("Continue watching", key = "__continue") {
                    items(going, key = { "w:" + it.type + "|" + it.id }) { w ->
                        ContinueCard(
                            w,
                            modifier = Modifier.spots(m, w.asItem()),
                            // Its page again, a series on the season it was left in: a source is picked there
                            // (links change), and the player starts where it was left.
                            onOpen = { m.openItem(w.asItem(), w.season) },
                            onForget = { onForget(w) },
                        )
                    }
                }
            }
        }
    }
    if (tab == AddonsModel.Tab.HOME && saved.isNotEmpty()) {
        item(key = "mine") {
            Inset {
                Shelf("My list", onSeeAll = { m.tab = AddonsModel.Tab.MINE }, key = "__mine") {
                    items(saved.take(20), key = { "m:" + it.type + "|" + it.id }) { item -> AddonPoster(m, item) }
                }
            }
        }
    }
    // (Whose list it is, when there are several add-ons with lists.)
    val several = rows.distinctBy { it.addon.url }.size > 1
    for (r in rows) {
        item(key = r.key) {
            val list = m.rows[r.key]
            val err = m.rowErrors[r.key]
            Inset {
                when {
                    err != null -> RowNote(r.title, "Couldn't load it ($err).")
                    list == null -> RowNote(r.title, "Loading…")
                    list.isEmpty() -> RowNote(r.title, "Nothing here.")
                    // "See all": the whole list, page after page, with its genres (or years) to pick from.
                    else -> Shelf(r.title, onSeeAll = { m.openDiscover(r) }, key = r.key, count = r.addon.name.takeIf { several }) {
                        items(list, key = { it.type + "|" + it.id }) { item -> AddonPoster(m, item) }
                    }
                }
            }
        }
    }
    if (!m.loading && rows.isEmpty() && m.rowsToShow().isNotEmpty()) {
        item(key = "nokind") { Inset { StremioNote("Your add-ons have no lists of ${if (tab == AddonsModel.Tab.SERIES) "series" else "films"}.") } }
    }
    m.broken.forEach { (link, why) ->
        item(key = "broken:$link") { Inset { StremioNote("${m.known[link]?.name ?: hostOf(link)} can't be reached: $why", error = true) } }
    }
    if (!m.loading && m.rowsToShow().isEmpty()) {
        item(key = "norows") { Inset { NoLists(m, listsNote, onAddLists) } }
    }
    if (tab == AddonsModel.Tab.HOME && (rows.isNotEmpty() || m.broken.isNotEmpty())) {
        item(key = "reload") { Inset { TextButton(onClick = onReload, modifier = Modifier.pinToTop()) { Text("Reload the lists") } } }
    }
}

/** No list to pick films from: which add-on is missing, and the standard one a tap away. */
@Composable
private fun NoLists(m: AddonsModel, note: String?, onAddLists: () -> Unit) {
    Column(Modifier.pinToTop().fillMaxWidth().padding(top = 16.dp)) {
        if (m.canSearch) {
            StremioNote("Your add-ons have no lists to show: search them.")
            return@Column
        }
        Text("No films to pick from yet", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper)
        Spacer(Modifier.size(6.dp))
        Text(
            if (m.addons.isEmpty()) {
                "Every add-on is switched off, or none could be reached. Open Add-ons to look."
            } else {
                "Your add-ons bring sources or subtitles, but no lists of films and series. Add a list add-on, and theirs " +
                    "show on each film's page."
            },
            fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted,
        )
        Spacer(Modifier.size(14.dp))
        if (m.addons.isEmpty()) {
            StremioButton("Add-ons") { m.managing = true }
        } else {
            StremioButton("Add the standard lists (Cinemeta)", Icons.Filled.Add, onClick = onAddLists)
        }
        if (note != null) Text(note, fontFamily = Sans, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

/** A row within the page's margins (the picture behind goes to the edges). */
@Composable
internal fun Inset(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = pageMargin() - 4.dp)) { content() }
}

/** TV: [item] is the one shown large while the remote is on this. */
@Composable
private fun Modifier.spots(m: AddonsModel, item: AddonItem): Modifier = if (isTv()) onFocusChanged { if (it.hasFocus) m.spot = item } else this

@Composable
internal fun AddonPoster(m: AddonsModel, item: AddonItem, wide: Boolean = false) {
    PosterCard(
        Channel(
            id = "addon:${item.type}:${item.id}", name = item.name, group = "", url = "", logo = item.poster,
            kind = if (item.type == "series") Kind.SERIES else Kind.MOVIE, rating = item.rating,
        ),
        null,
        onClick = { m.openItem(item) },
        modifier = Modifier.spots(m, item),
        width = if (wide) null else if (isTv()) 126.dp else 116.dp,
    )
}

/** A title of Continue watching: its poster with how far it is, and the episode under it. A long press takes it out. */
@Composable
private fun ContinueCard(w: AddonWatch, modifier: Modifier, onOpen: () -> Unit, onForget: () -> Unit) {
    val width = if (isTv()) 126.dp else 116.dp
    Column(modifier.width(width)) {
        PosterCard(
            Channel(id = "addon:${w.type}:${w.id}", name = w.name, group = "", url = "", logo = w.poster, kind = if (w.type == "series") Kind.SERIES else Kind.MOVIE),
            if (w.pos > 0 && w.dur > 0) Watch(w.pos, w.dur) else null,
            onClick = onOpen,
            width = width,
            onLongClick = onForget,
        )
        val line = if (w.done) "Watched ${w.label}".trim() else w.label
        if (line.isNotEmpty()) Text(line, fontFamily = Sans, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- the title shown large ----------

/** Its name: the picture of it where the add-on has one, else in words. */
@Composable
private fun TitleName(item: AddonItem, centred: Boolean, big: Boolean) {
    LogoOr(
        item.logo, item.name, ContentScale.Fit,
        Modifier.height(if (big) 76.dp else 58.dp).widthIn(max = if (big) 380.dp else 280.dp),
        alignment = if (centred) Alignment.BottomCenter else Alignment.BottomStart,
    ) {
        Text(
            item.name,
            fontFamily = Sans, fontWeight = FontWeight.Bold,
            fontSize = if (big) 34.sp else 28.sp, lineHeight = if (big) 38.sp else 32.sp,
            color = Paper, maxLines = if (big) 1 else 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (centred) TextAlign.Center else TextAlign.Start,
        )
    }
}

/** TV: the words over the rows, about the card the remote is on. Nothing in it to press. */
@Composable
private fun StremioWords(item: AddonItem, modifier: Modifier) {
    Box(modifier) {
        Crossfade(item, animationSpec = tween(180), label = "stremioWords") { t ->
            Column(Modifier.fillMaxHeight().fillMaxWidth(0.56f), verticalArrangement = Arrangement.Bottom) {
                TitleName(t, centred = false, big = true)
                Text(titleLine(t), fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Amber, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                if (t.about.isNotBlank()) {
                    Text(t.about, fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Phones and tablets: the page's first titles, large, taking turns; a swipe goes on. */
@Composable
private fun StremioHero(
    item: AddonItem,
    count: Int,
    at: Int,
    height: Dp,
    /** A phone held upright: everything in the middle over the poster. */
    centred: Boolean,
    tight: Boolean,
    saved: Boolean,
    onAt: (Int) -> Unit,
    onOpen: () -> Unit,
    onList: () -> Unit,
) {
    val far = with(LocalDensity.current) { 56.dp.toPx() }
    val now by rememberUpdatedState(at)
    val go by rememberUpdatedState(onAt)
    Box(
        Modifier.fillMaxWidth().height(height).pointerInput(count) {
            if (count < 2) return@pointerInput
            var moved = 0f
            detectHorizontalDragGestures(
                onDragStart = { moved = 0f },
                onDragEnd = { if (moved <= -far) go((now + 1) % count) else if (moved >= far) go((now - 1 + count) % count) },
            ) { _, dx -> moved += dx }
        },
    ) {
        val side = if (centred) Alignment.CenterHorizontally else Alignment.Start
        Column(
            Modifier
                .align(if (centred) Alignment.BottomCenter else Alignment.BottomStart)
                .fillMaxWidth(if (centred) 1f else 0.6f)
                .padding(horizontal = if (centred) 24.dp else pageMargin(), vertical = 6.dp),
            horizontalAlignment = side,
        ) {
            Crossfade(item, animationSpec = tween(250), label = "stremioHero") { t ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = side) {
                    TitleName(t, centred, big = false)
                    Spacer(Modifier.height(8.dp))
                    Text(titleLine(t), fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Amber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (t.about.isNotBlank()) {
                        Text(
                            t.about, fontFamily = Sans, fontSize = 13.sp, lineHeight = 19.sp, color = Muted,
                            maxLines = if (tight) 2 else 3, overflow = TextOverflow.Ellipsis,
                            textAlign = if (centred) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StremioButton(if (item.type == "series") "Episodes" else "Watch", Icons.Filled.PlayArrow, onClick = onOpen)
                GlassButton(null, if (saved) Icons.Filled.Check else Icons.Filled.Add, label = if (saved) "In My list" else "My list", onClick = onList)
            }
            if (count > 1) {
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(count) { i ->
                        Box(Modifier.width(if (i == at) 18.dp else 6.dp).height(4.dp).clip(CircleShape).background(if (i == at) Paper else Paper.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

/** The main button of Stremio's pages: a white pill. */
@Composable
internal fun StremioButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    val ring = Signal
    Row(
        modifier
            .height(44.dp)
            .onFocusChanged { focused = it.isFocused }
            // (White on a dark page: the remote shows as a ring in the accent colour outside it.)
            .border(if (focused) 3.dp else 0.dp, if (focused) ring else Color.Transparent, shape)
            .padding(if (focused) 5.dp else 0.dp)
            .clip(shape)
            .background(Paper)
            .clickable(onClick = onClick)
            .padding(horizontal = if (focused) 19.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = Ink, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- the menu ----------

@Composable
internal fun tabIcon(t: AddonsModel.Tab): Painter = navIcon(
    when (t) {
        AddonsModel.Tab.HOME -> Section.HOME
        AddonsModel.Tab.FILMS -> Section.MOVIES
        AddonsModel.Tab.SERIES -> Section.SERIES
        AddonsModel.Tab.MINE -> Section.FAVORITES
    },
)

@Composable
private fun StremioName(modifier: Modifier = Modifier) {
    Text("Stremio", fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Paper, maxLines = 1, modifier = modifier)
}

/** A TV and a tablet: the pages, the search and Add-ons as words along the top. */
@Composable
private fun StremioTopBar(m: AddonsModel, focusTab: Boolean, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val tv = isTv()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (tv && focusTab) {
            delay(120)
            runCatching { first.requestFocus() }
        }
    }
    Row(
        modifier.fillMaxWidth().height(if (tv) 48.dp else 64.dp).padding(horizontal = if (tv) TV_SAFE_SIDE else 8.dp)
            // (Coming up from the rows lands on the page that is open, not on the nearest word.)
            .then(if (tv) Modifier.focusRestorer(first).focusGroup() else Modifier)
            .notesSideways(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!tv) IconButton(onClick = onLeave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper) }
        StremioName(Modifier.padding(end = 14.dp))
        AddonsModel.Tab.entries.forEach { t ->
            val on = t == m.tab
            // The remote resting on a page opens it, as in the app's own menu.
            TagChip(t.label, on, modifier = (if (on) Modifier.focusRequester(first) else Modifier).openOnRest(tv && !on) { m.tab = t }) { m.tab = t }
        }
        Spacer(Modifier.weight(1f))
        if (m.canSearch) TagChip("Search", false) { m.searchOpen = true }
        TagChip("Add-ons", false) { m.managing = true }
    }
}

/** A phone held upright: back, the name, the search and Add-ons over the picture. */
@Composable
private fun PhoneTopBar(m: AddonsModel, onLeave: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(60.dp).padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onLeave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper) }
        StremioName(Modifier.weight(1f))
        if (m.canSearch) IconButton(onClick = { m.searchOpen = true }) { Icon(painterResource(R.drawable.ic_nav_search), contentDescription = "Search", tint = Paper, modifier = Modifier.size(22.dp)) }
        IconButton(onClick = { m.managing = true }) { Icon(painterResource(R.drawable.ic_nav_addons), contentDescription = "Add-ons", tint = Paper, modifier = Modifier.size(22.dp)) }
    }
}

/** A phone on its side (8.38): everything in a rail at the left, so the whole height is the page's. */
@Composable
private fun PortalRail(m: AddonsModel, onBack: () -> Unit) {
    Column(
        Modifier.width(60.dp).fillMaxHeight().background(Ink2).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper) }
        Spacer(Modifier.weight(1f))
        AddonsModel.Tab.entries.forEach { t ->
            BarTab(
                icon = { tint -> Icon(tabIcon(t), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) },
                label = t.label, selected = t == m.tab, modifier = Modifier.padding(vertical = 1.dp), side = 42.dp,
            ) { m.tab = t }
        }
        Spacer(Modifier.weight(1f))
        if (m.canSearch) IconButton(onClick = { m.searchOpen = true }, modifier = Modifier.size(44.dp)) { Icon(painterResource(R.drawable.ic_nav_search), contentDescription = "Search", tint = Paper, modifier = Modifier.size(20.dp)) }
        IconButton(onClick = { m.managing = true }, modifier = Modifier.size(44.dp)) { Icon(painterResource(R.drawable.ic_nav_addons), contentDescription = "Add-ons", tint = Paper, modifier = Modifier.size(20.dp)) }
    }
}

/** A phone held upright: the pages as a bar at the foot, where a playlist has Home, Live, Films, Series. */
@Composable
private fun PortalBar(tab: AddonsModel.Tab, onTab: (AddonsModel.Tab) -> Unit) {
    FloatingBar(Modifier.fillMaxWidth(), overPage = true, fill = true) {
        AddonsModel.Tab.entries.forEach { t ->
            BarTab(
                icon = { tint -> Icon(tabIcon(t), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) },
                label = t.label, selected = t == tab, modifier = Modifier.weight(1f), wide = true,
            ) { onTab(t) }
        }
    }
}

@Composable
private fun PortalMine(m: AddonsModel, saved: List<AddonItem>) {
    if (saved.isEmpty()) {
        Inset { StremioNote("Nothing in your list yet. Open a film or series and choose My list.") }
        return
    }
    CompositionLocalProvider(LocalPosterCaptions provides true) {
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(if (isTv()) 126.dp else 104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = pageMargin(), end = pageMargin(), top = 10.dp, bottom = BAR_HEIGHT + 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(saved.size, key = { saved[it].type + "|" + saved[it].id }) { i -> AddonPoster(m, saved[i], wide = true) }
        }
    }
}

// ---------- the search ----------

/** Searches every add-on that can be searched, at once. */
@Composable
internal fun StremioSearch(m: AddonsModel, onBack: () -> Unit) = StremioReturn(m) {
    var text by rememberSaveable { mutableStateOf(m.query) }
    val box = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // (Back from a title it found: the results, not the keyboard.)
        if (m.results == null) {
            delay(150)
            runCatching { box.requestFocus() }
        }
    }
    val results = m.results
    LazyColumn(Modifier.fillMaxSize().padding(top = if (isTv()) TV_SAFE_TOP else 6.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item(key = "box") {
            Row(Modifier.fillMaxWidth().padding(horizontal = pageMargin() - 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper) }
                OutlinedTextField(
                    text,
                    { text = it.take(80) },
                    singleLine = true,
                    placeholder = { Text("Search films and series") },
                    trailingIcon = if (text.isEmpty()) null else {
                        {
                            IconButton(onClick = {
                                text = ""
                                m.search("")
                            }) { Icon(Icons.Outlined.Close, contentDescription = "Clear") }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { m.search(text) }),
                    modifier = Modifier.weight(1f).focusRequester(box),
                )
            }
        }
        when {
            m.searching -> item(key = "searching") { Inset { StremioNote("Searching…") } }
            results == null -> Unit
            results.isEmpty() -> item(key = "nothing") { Inset { StremioNote("Nothing found for “${m.query}”.") } }
            else -> {
                val kinds = results.groupBy { it.type }
                for ((type, found) in kinds.entries.sortedBy { listOf("movie", "series").indexOf(it.key).let { i -> if (i < 0) 9 else i } }) {
                    item(key = "k:$type") {
                        Inset {
                            Shelf(if (type == "movie") "Films" else if (type == "series") "Series" else type.replaceFirstChar { it.uppercase() }, count = found.size.toString()) {
                                items(found, key = { "r:" + it.type + "|" + it.id }) { item -> AddonPoster(m, item) }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Add-ons: adding, switching off, removing ----------

@Composable
internal fun StremioAddons(
    m: AddonsModel,
    settings: Settings,
    onAdd: () -> Unit,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    listsNote: String?,
    onAddLists: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(settings.addons) { m.readNames(settings.addons) }
    val add = remember { FocusRequester() }
    val tv = isTv()
    LaunchedEffect(Unit) {
        if (tv) {
            delay(120)
            runCatching { add.requestFocus() }
        }
    }
    val on = settings.addons.filter { it !in settings.addonsOff }
    val jobs = on.mapNotNull { m.known[it] }.flatMap { Addons.jobs(it) }.toSet()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = pageMargin()).padding(top = if (tv) TV_SAFE_TOP else 0.dp),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "head") {
            PageHeader(
                "Add-ons",
                onBack = onBack,
                search = false,
                subtitle = if (settings.addons.isEmpty()) null else "${on.size} of ${settings.addons.size} on",
            )
        }
        item(key = "about") {
            Text(
                "They all work together here: lists make the rows, sources show on a film's page, and subtitles go to the player.",
                fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = Muted, modifier = Modifier.widthIn(max = 640.dp).padding(bottom = 14.dp),
            )
        }
        item(key = "add") { StremioButton("Add an add-on", Icons.Filled.Add, Modifier.focusRequester(add), onClick = onAdd) }
        item(key = "gap") { Spacer(Modifier.height(12.dp)) }
        items(settings.addons, key = { "a:$it" }) { link ->
            AddonRow(m.known[link], link, link in on, m.broken[link], onToggle = { onToggle(link) }, onRemove = { onRemove(link) })
        }
        // What's still missing for a film to play.
        if (on.isNotEmpty() && on.all { it in m.known }) {
            if (Addons.Job.LISTS !in jobs) {
                item(key = "nolists") {
                    Column(Modifier.padding(top = 14.dp)) {
                        StremioNote("None of these brings lists of films and series.")
                        TextButton(onClick = onAddLists) { Text("Add the standard lists (Cinemeta)") }
                        if (listsNote != null) StremioNote(listsNote)
                    }
                }
            }
            if (Addons.Job.SOURCES !in jobs) item(key = "nosources") { StremioNote("None of these finds sources: films open, but there is nothing to play yet.") }
        }
    }
}

/** One add-on: its picture, what it does here, its switch and Remove. */
@Composable
private fun AddonRow(a: Addon?, link: String, on: Boolean, broken: String?, onToggle: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val name = a?.name ?: hostOf(link)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape).background(Ink2).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).focusRing(shape).clip(shape).clickable(onClick = onToggle).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Ink3), contentAlignment = Alignment.Center) {
                LogoOr(a?.logo.orEmpty(), null, ContentScale.Fit, Modifier.fillMaxSize()) { Initials(name, 15.sp) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (on) Paper else Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val does = when {
                    on && broken != null -> "Can't be reached: $broken"
                    a == null -> "Reading it…"
                    else -> Addons.jobs(a).filter { it != Addons.Job.DETAILS || Addons.jobs(a).size == 1 }.joinToString("  ·  ") { it.label }
                }
                Text(does, fontFamily = Sans, fontSize = 13.sp, color = if (on && broken != null) androidx.compose.material3.MaterialTheme.colorScheme.error else if (on) Muted else Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = on, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = Signal, checkedBorderColor = Signal,
                    uncheckedThumbColor = Muted, uncheckedTrackColor = Ink3, uncheckedBorderColor = Faint,
                ),
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.focusRing(CircleShape)) { Icon(Icons.Outlined.Delete, contentDescription = "Remove $name", tint = Muted) }
    }
}

/** The subtitles the add-ons have for this title, by language: the one picked is put on as it starts. */
@Composable
internal fun SubtitlesPart(m: AddonsModel, settings: Settings) {
    if (!m.subsLoading && m.subs.isEmpty() && m.addons.none { Addons.Job.SUBTITLES in Addons.jobs(it) }) return
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        SectionHeader("Subtitles", count = m.subs.size.takeIf { it > 0 }?.toString())
        val languages = Addons.subLanguages(m.subs, settings.subtitleLang.ifEmpty { "en" })
        when {
            m.subsLoading -> StremioNote("Looking for subtitles…")
            languages.isEmpty() -> StremioNote("Your add-ons have none for this one.")
            else -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                    item(key = "__off") { TagChip("Not now", languages.none { it.first == m.subLang }) { m.subLang = null } }
                    items(languages, key = { it.first }) { (code, sub) ->
                        TagChip(Addons.langName(sub.lang), code == m.subLang) { m.subLang = code }
                    }
                }
                StremioNote("The language you pick is put on as it starts. All of them are in the player's subtitles list too.")
            }
        }
    }
}
