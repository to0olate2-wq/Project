package app.falak.player.ui

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.Channel
import app.falak.player.data.Tidy
import app.falak.player.data.VodInfo
import app.falak.player.data.Watch
import app.falak.player.data.done
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.widthIn

/**
 * (8.75) Films and Series in the Classic look on a TV, "option A" of the pictures (the owner OK'd it): the
 * categories as buttons along the top, the titles as a list (poster, what kind, length, quality, rating) and, beside
 * it, the title the remote is on: poster, story, cast, Play. Its details are asked for once the remote rests on it.
 * OK on a line opens its page; Right reaches Play.
 */
@Composable
internal fun ClassicVodPage(
    vm: LibraryViewModel,
    series: Boolean,
    groups: Map<String, List<Channel>>,
    total: Int,
    favorites: Int,
    selected: String?,
    onSelect: (String?) -> Unit,
    list: List<Channel>,
    /** (10.9) The list's place, and the title the remote comes back to. */
    rows: androidx.compose.foundation.lazy.LazyListState,
    focusId: String?,
    head: @Composable () -> Unit,
    onOpen: (Channel) -> Unit,
    onPlay: (Channel) -> Unit,
    modifier: Modifier,
    /** (11.3) Hold OK on a title: its sheet, as in every other list. */
    onLongPress: (Channel) -> Unit,
    /** How far a title was watched (null: not started). */
    watched: (Channel) -> Watch?,
    /** Categories behind the PIN: a lock in place of how many they hold. */
    locked: Set<String>,
    /** Hold OK on a category: its menu; and the row's last button, "Edit groups". */
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
) {
    var focused by remember(list) { mutableStateOf(list.firstOrNull()) }
    val shown = focused?.takeIf { f -> list.any { it.id == f.id } } ?: list.firstOrNull()
    LaunchedEffect(shown?.id) {
        val ch = shown ?: return@LaunchedEffect
        delay(400)
        vm.loadHeroArt(listOf(ch), series = true)
    }
    // (12.0, the owner: the remote went to odd places) Right on a title goes to its Play, Left there back to that title: by
    // where they are on the screen, Right went up to Sort (or the menu) and Left to whatever line was beside the button.
    val play = remember { androidx.compose.ui.focus.FocusRequester() }
    val line = remember { androidx.compose.ui.focus.FocusRequester() }
    fun toward(key: Key, to: androidx.compose.ui.focus.FocusRequester) = Modifier.onPreviewKeyEvent { e ->
        e.type == KeyEventType.KeyDown && e.key == key && runCatching { to.requestFocus() }.isSuccess
    }
    Column(modifier) {
        ClassicCategoryRow(vm.rowState(if (series) Section.SERIES else Section.MOVIES, "\u0000categories"), series, groups, total, favorites, selected, onSelect, locked, onOptions, onManage)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(1.05f).fillMaxHeight()) {
                head()
                val shape = RoundedCornerShape(8.dp)
                val seen = LocalCardSeen.current
                if (list.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f).clip(shape).background(Ink2).border(1.dp, Hairline, shape), contentAlignment = Alignment.Center) {
                        Text("Nothing here yet", color = Muted)
                    }
                    return@Column
                }
                LazyColumn(
                    state = rows,
                    modifier = Modifier.fillMaxWidth().weight(1f).then(toward(Key.DirectionRight, play))
                        // (Nothing at its left: it went up to Sort.)
                        .onPreviewKeyEvent { it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft }.clip(shape).background(Ink2).border(1.dp, Hairline, shape),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(list, key = { it.id }) { ch ->
                        ClassicTitleLine(ch, vm.heroInfo[ch.id], watched(ch), ch.id == shown?.id, line.takeIf { ch.id == shown?.id }, ch.id == focusId, { focused = ch; seen?.invoke(null, ch.id) }, { onLongPress(ch) }) { onOpen(ch) }
                    }
                }
            }
            Spacer(Modifier.width(22.dp))
            if (shown != null) {
                ClassicTitlePane(shown, vm.heroInfo[shown.id], series, onOpen, onPlay, onLongPress, toward(Key.DirectionLeft, line).focusRequester(play), Modifier.weight(1f).fillMaxHeight())
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The categories as flat buttons along the top: All, Favorites, then the provider's groups; "Edit groups" at the end. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ClassicCategoryRow(
    row: androidx.compose.foundation.lazy.LazyListState,
    series: Boolean,
    groups: Map<String, List<Channel>>,
    total: Int,
    favorites: Int,
    selected: String?,
    onSelect: (String?) -> Unit,
    locked: Set<String>,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
) {
    val entries = remember(groups, total, favorites) {
        buildList {
            add(Triple<String?, String, Int>(null, if (series) "All series" else "All films", total))
            if (favorites > 0) add(Triple(FAV_FILTER, "Favorites", favorites))
            groups.forEach { (name, items) -> if (!app.falak.player.data.isDividerName(name)) add(Triple(name, name, items.size)) }
        }
    }
    LazyRow(Modifier.fillMaxWidth(), state = row, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
        items(entries, key = { it.first ?: "\u0000" }) { (key, name, count) ->
            val on = key == selected
            val shape = RoundedCornerShape(50)
            Row(
                Modifier
                    .height(40.dp)
                    .focusRing(shape)
                    .clip(shape)
                    .pickedChip(on, shape)
                    .combinedClickable(onClick = { onSelect(key) }, onLongClick = if (key == null || key == FAV_FILTER) null else ({ onOptions(key) }))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                if (key != null && key in locked) {
                    Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Faint, modifier = Modifier.size(14.dp))
                } else {
                    Text(countLabel(count), style = Tabular.copy(fontSize = 13.sp), color = Faint, maxLines = 1)
                }
            }
        }
        item(key = "\u0000manage") {
            val shape = RoundedCornerShape(50)
            Box(Modifier.height(40.dp).focusRing(shape).clip(shape).clickable(onClick = onManage).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text("Edit groups", fontFamily = Sans, fontSize = 15.sp, color = Muted, maxLines = 1)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ClassicTitleLine(ch: Channel, info: VodInfo?, watch: Watch?, current: Boolean, here: androidx.compose.ui.focus.FocusRequester?, focusMe: Boolean, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focusMe) {
        if (focusMe) {
            delay(120)
            runCatching { focus.requestFocus() }
        }
    }
    val shape = RoundedCornerShape(4.dp)
    val quality = remember(ch.name) { Tidy.qualityLabel(ch.name) }
    // (11.3) Started and not finished: the time left first, and how far it is under the words.
    val left = watch?.takeIf { it.dur > 0 && it.pos > 0 && !it.done }?.let { ((it.dur - it.pos) / 60_000L).coerceAtLeast(1) }
    val about = (listOfNotNull(left?.let { "$it min left" }) + listOfNotNull(
        info?.year?.takeIf { it.isNotBlank() }?.take(4),
        info?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',')?.trim(),
        info?.duration?.takeIf { it.isNotBlank() },
    ).ifEmpty { listOf(ch.group) }).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRequester(focus)
            .then(if (here != null) Modifier.focusRequester(here) else Modifier)
            .focusRing(shape)
            .clip(shape)
            .pickedLine(current, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(34.dp).height(50.dp).clip(RoundedCornerShape(4.dp)).background(Ink3)) {
            LogoOr(url = info?.poster?.takeIf { it.isNotBlank() } ?: ch.shownLogo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) { Initials(ch.name, 10.sp) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (ch.isNew()) {
                    Text(
                        "NEW",
                        fontFamily = Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = OnSignal,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 8.dp).background(Signal, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(about, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // (A watched title too, whole, as on the posters. The line's height stays what the poster makes it.)
            if (watch != null && watch.dur > 0) Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(3.dp).thinProgress(watch.pos.toFloat() / watch.dur))
        }
        if (quality != null) {
            Text(
                quality,
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = Faint,
                modifier = Modifier.padding(start = 8.dp).border(1.dp, Hairline, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        val rating = ratingLabel(info?.rating.orEmpty()) ?: ratingLabel(ch.rating)
        Text(rating.orEmpty(), style = Tabular.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Paper, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 58.dp).padding(start = 8.dp))
    }
}

@Composable
private fun ClassicTitlePane(ch: Channel, info: VodInfo?, series: Boolean, onOpen: (Channel) -> Unit, onPlay: (Channel) -> Unit, onList: (Channel) -> Unit, first: Modifier, modifier: Modifier) {
    Row(modifier) {
        // (9.5) 30 dp narrower than before: the TV's safe area took that much, and "More" was cut.
        Box(Modifier.width(180.dp).height(270.dp).clip(RoundedCornerShape(8.dp)).background(Ink3)) {
            LogoOr(url = info?.poster?.takeIf { it.isNotBlank() } ?: ch.shownLogo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Initials(ch.name, 30.sp) }
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 31.sp, color = Paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val chips = listOfNotNull(
                info?.year?.takeIf { it.isNotBlank() }?.take(4),
                info?.genre?.takeIf { it.isNotBlank() }?.substringBefore(',')?.trim(),
                info?.duration?.takeIf { it.isNotBlank() },
                remember(ch.name) { Tidy.qualityLabel(ch.name) },
            )
            if (chips.isNotEmpty()) {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach {
                        Text(it, fontFamily = Sans, fontSize = 13.sp, color = Paper, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Ink3).padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
            }
            val rating = ratingLabel(info?.rating.orEmpty()) ?: ratingLabel(ch.rating)
            if (rating != null) Text(rating, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Amber, modifier = Modifier.padding(top = 8.dp))
            val plot = info?.plot.orEmpty()
            Text(
                plot.ifBlank { if (info == null) " " else "No story from the provider." },
                fontFamily = Sans,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                color = Muted,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            val people = listOfNotNull(
                info?.director?.takeIf { it.isNotBlank() }?.let { "Director: $it" },
                info?.cast?.takeIf { it.isNotBlank() }?.let { "With: " + it.split(',').take(3).joinToString(", ") { s -> s.trim() } },
            ).joinToString("  ·  ")
            if (people.isNotEmpty()) Text(people, fontFamily = Sans, fontSize = 13.sp, color = Faint, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (series) {
                    PaperButton("Episodes", Icons.Filled.PlayArrow, first) { onOpen(ch) }
                } else {
                    PaperButton("Play", Icons.Filled.PlayArrow, first) { onPlay(ch) }
                    // (Round, as in Cinema: 11.3 put My list beside it, and there is no room for both words.)
                    GlassButton(null, Icons.Outlined.Info, label = "Info") { onOpen(ch) }
                }
                GlassButton(null, Icons.Filled.FavoriteBorder, label = "My list") { onList(ch) }
            }
        }
    }
}
