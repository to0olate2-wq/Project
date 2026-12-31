package app.falak.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GroupFolders
import app.falak.player.data.Program

/*
 * Live TV for a big playlist (8.20; the owner chose a mix of three sketches):
 *  - Folders: groups whose names start the same way ("UK | Sports", "UK | News") fold into one
 *    folder ("UK") that opens in place (data/GroupFolders.kt; Settings → Playlists turns it off).
 *  - Find a group by typing: a window with a box; any words of the name, from any folder.
 *  - Your channels first: "All channels" opens on your favorites and on what you often watch
 *    around this time, as tiles above the list.
 * With many groups (or folders) a TV's group column gets "Find a group" at its top, and where
 * the groups were a long row of chips (phones, tablets, the grid view) the row is short: Find a
 * group, All, Favorites, the group open and the ones watched lately.
 */

/** More groups than this (or folders): the finder and the short chip row come in. */
internal const val MANY_GROUPS = 12

/** The window for finding a group is open (Live TV), and what is typed in it. */
internal var groupFinderOpen by mutableStateOf(false)
internal var groupFinderTyped by mutableStateOf("")

/** One group in a list of groups: its name, how many channels (or a lock); the open one is marked. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun GroupLine(
    name: String,
    count: Int,
    selected: Boolean,
    locked: Boolean,
    onLongClick: () -> Unit,
    /** Inside a folder: set in from the edge. */
    indent: Dp = 0.dp,
    /** A second, small line (the folder it is in, where the folders aren't drawn). */
    sub: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .pickedLine(selected, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = if (sub == null) 10.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(indent + 13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontFamily = Sans,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Paper else Muted,
            )
            if (sub != null) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Sans, fontSize = 11.sp, color = Faint)
        }
        if (locked) {
            Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Faint, modifier = Modifier.padding(start = 8.dp, end = 8.dp).size(14.dp))
        } else {
            Text("$count", style = Tabular.copy(fontSize = 12.sp), color = Faint, modifier = Modifier.padding(start = 8.dp, end = 8.dp))
        }
    }
}

/** A folder of groups: OK (or a tap) opens and closes it in place; marked when the open group is inside. */
@Composable
private fun FolderLine(name: String, groups: Int, open: Boolean, holdsPicked: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusRing(shape)
            .clip(shape)
            .clickable(onClickLabel = if (open) "Close folder" else "Open folder", onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = if (holdsPicked) Signal else Muted,
            modifier = Modifier.padding(end = 2.dp).size(16.dp),
        )
        Text(
            name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontFamily = Sans,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Paper,
            modifier = Modifier.weight(1f),
        )
        Text("$groups", style = Tabular.copy(fontSize = 12.sp), color = Faint, modifier = Modifier.padding(end = 8.dp))
    }
}

/** "Find a group", as the first line of a list of groups. */
@Composable
private fun FindLine(onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp).focusRing(shape).clip(shape).background(Ink2).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("Find a group", fontFamily = Sans, fontSize = 14.sp, color = Muted, maxLines = 1)
    }
}

/** The folders and loose groups of [tree], folders open in place. */
private fun LazyListScope.groupTree(
    tree: GroupFolders.Tree,
    groups: Map<String, List<Channel>>,
    selected: String?,
    locked: Set<String>,
    open: Set<String>,
    onToggle: (String) -> Unit,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onRest: ((String?) -> Unit)? = null,
    picked: androidx.compose.ui.focus.FocusRequester? = null,
    /** The line [picked] is on. */
    pickedOn: String? = selected,
) {
    fun rest(g: String?): Modifier =
        (if (onRest == null) Modifier else Modifier.onFocusChanged { if (it.isFocused) onRest(g) })
            .then(if (picked != null && g == pickedOn) Modifier.focusRequester(picked) else Modifier)
    for (e in tree.entries) when (e) {
        is GroupFolders.Leaf -> item(key = "g:${e.group}") {
            GroupLine(e.label, groups[e.group]?.size ?: 0, selected == e.group, e.group in locked, { onOptions(e.group) }, modifier = rest(e.group)) { onSelect(e.group) }
        }
        is GroupFolders.Folder -> {
            val isOpen = e.name in open
            item(key = "f:${e.name}") {
                FolderLine(e.name, e.groups.size, isOpen, holdsPicked = e.groups.any { it.group == selected }) { onToggle(e.name) }
            }
            if (isOpen) {
                items(e.groups, key = { "g:${it.group}" }) { leaf ->
                    GroupLine(
                        leaf.label, groups[leaf.group]?.size ?: 0, selected == leaf.group, leaf.group in locked, { onOptions(leaf.group) }, indent = 14.dp,
                        modifier = rest(leaf.group),
                    ) { onSelect(leaf.group) }
                }
            }
        }
    }
}

/**
 * TV, Live TV: "All channels", your favorites and the provider's groups as a column beside the
 * channels (OK picks one; hold OK on a group for its options). With folders, OK on a folder
 * opens it in place; the folder of the group that is open starts open.
 */
@Composable
internal fun GroupColumn(
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
    /** Many groups: "Find a group" at the top. */
    onFind: (() -> Unit)?,
    modifier: Modifier,
    /** (8.60, Classic's Films and Series) the first line's name. */
    allLabel: String = "All channels",
    /** (8.61, Classic's Live TV groups page, TV) the remote starts on the first line. */
    takeFocus: Boolean = false,
    /** (8.63) the group the remote is on (null: All channels; [FAV_FILTER]: favorites). */
    onRest: ((String?) -> Unit)? = null,
    /** (10.9) Its place, kept by the page while a group (or another page) is open. */
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    /** (10.9) With [takeFocus]: the line the remote goes to (null: the first), when that isn't the one marked. */
    focusOn: String? = selected,
    /**
     * (11.3) The app's own lines, under Favorites: Recently watched, Sports today, Films on now (Cinema has them as rows).
     * Not in [tree]: they come and go with the guide, and a new tree closes the folders opened.
     */
    own: Map<String, List<Channel>> = emptyMap(),
    /** (11.3) A panel over the page (Grid): Down on the last line stays there instead of going to the page behind. */
    closed: Boolean = false,
) {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    val picked = remember { androidx.compose.ui.focus.FocusRequester() }
    var open by remember(tree) { mutableStateOf(setOfNotNull(tree.folderOf(selected)?.name, tree.folderOf(focusOn)?.name)) }
    LaunchedEffect(selected, tree) { tree.folderOf(selected)?.let { if (it.name !in open) open = open + it.name } }
    // The lines in the order they're drawn, so the selected group can be scrolled to.
    fun keys(): List<String> = buildList {
        if (onFind != null) add("__find")
        add("__all")
        if (favorites > 0) add("__fav")
        own.keys.forEach { add("g:$it") }
        for (e in tree.entries) when (e) {
            is GroupFolders.Leaf -> add("g:${e.group}")
            is GroupFolders.Folder -> {
                add("f:${e.name}")
                if (e.name in open) e.groups.forEach { add("g:${it.group}") }
            }
        }
    }
    if (takeFocus) {
        LaunchedEffect(Unit) {
            // 8.63 (the owner: the group of what's playing "should be on top" when coming back): that group's line
            // at the top of the list, the remote on it; otherwise the first line.
            val at = focusOn?.let { g -> keys().indexOf(if (g == FAV_FILTER) "__fav" else "g:$g") } ?: -1
            runCatching { listState.scrollToItem(at.coerceAtLeast(0)) }
            // 8.64: opened by the remote resting in the side menu: the remote stays there (Right comes in, below);
            // the emulator showed it pulled out of the menu while going down it. Right then comes into the list.
            if (NavKeys.upDown() || NavKeys.restOpened()) return@LaunchedEffect
            // (The page and its list come in over a few frames: tried a few times.)
            repeat(12) { i ->
                kotlinx.coroutines.delay(60)
                // (That line not focusable after half the tries: the first line, at the top again.)
                val usePicked = at > 0 && i < 6
                if (at > 0 && i == 6) runCatching { listState.scrollToItem(0) }
                if (runCatching { (if (usePicked) picked else first).requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }
    // (11.3) Down from the menu comes in on "All channels", as before there was a line to find a group above it.
    val fromAbove = if (!takeFocus || onFind == null) Modifier else Modifier.focusProperties {
        onEnter = {
            if (requestedFocusDirection == FocusDirection.Down && listState.layoutInfo.visibleItemsInfo.any { it.key == "__all" }) first.requestFocus()
        }
    }.focusGroup()
    LazyColumn(
        modifier.then(fromAbove),
        state = listState, contentPadding = PaddingValues(top = 2.dp, bottom = 32.dp)) {
        if (onFind != null) item(key = "__find") { FindLine(onFind) }
        item(key = "__all") {
            GroupLine(
                allLabel, total, selected == null, false, {},
                modifier = Modifier.focusRequester(first).then(if (onRest != null) Modifier.onFocusChanged { if (it.isFocused) onRest(null) } else Modifier),
            ) { onSelect(null) }
        }
        if (favorites > 0) {
            item(key = "__fav") {
                GroupLine(
                    "★ Favorites", favorites, selected == FAV_FILTER, false, {},
                    modifier = (if (onRest != null) Modifier.onFocusChanged { if (it.isFocused) onRest(FAV_FILTER) } else Modifier)
                        .then(if (focusOn == FAV_FILTER) Modifier.focusRequester(picked) else Modifier),
                ) { onSelect(FAV_FILTER) }
            }
        }
        items(own.keys.toList(), key = { "g:$it" }) { g ->
            GroupLine(
                g, own[g]?.size ?: 0, selected == g, false, {},
                modifier = (if (onRest != null) Modifier.onFocusChanged { if (it.isFocused) onRest(g) } else Modifier)
                    .then(if (focusOn == g) Modifier.focusRequester(picked) else Modifier),
            ) { onSelect(g) }
        }
        groupTree(tree, groups, selected, locked, open, { open = if (it in open) open - it else open + it }, onSelect, onOptions, onRest, picked, focusOn)
        item(key = "__manage") {
            Text(
                "Edit groups",
                fontFamily = Sans,
                fontSize = 13.sp,
                color = Muted,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .onPreviewKeyEvent { e -> closed && e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown }
                    .focusRing(RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onManage() }
                    .tall(40.dp)
                    .padding(horizontal = 13.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Where the groups are chips above the list and there are many of them: a short row instead of
 * hundreds of chips. Find a group, All, Favorites, the group that is open, the ones watched lately.
 */
@Composable
internal fun GroupBar(
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    lately: List<String>,
    onSelect: (String?) -> Unit,
    onOptions: (String) -> Unit,
    onManage: () -> Unit,
    onFind: () -> Unit,
) {
    val shown = remember(selected, lately, groups) {
        (listOfNotNull(selected?.takeIf { it in groups }) + lately.filter { it in groups }).distinct()
    }
    val edge = rowEdge()
    LazyRow(
        Modifier.toEdges(edge).fillMaxWidth().padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp + edge),
    ) {
        item(key = "__find") { FindChip(RoundedCornerShape(8.dp), onFind) }
        item(key = "__all") { CountChip("All", total, selected == null) { onSelect(null) } }
        if (favorites > 0) {
            item(key = "__fav") { CountChip("★ Favorites", favorites, selected == FAV_FILTER) { onSelect(FAV_FILTER) } }
        }
        items(shown, key = { "g:$it" }) { g ->
            CountChip(
                tree.title(g),
                if (g in locked) null else groups[g]?.size,
                selected == g,
                locked = g in locked,
                onLongClick = { onOptions(g) },
            ) { onSelect(g) }
        }
        item(key = "__manage") { CountChip("Edit groups", null, false, onClick = onManage) }
    }
}

/** "Find a group": an outline, not filled (filled is how the chip that is picked looks). */
@Composable
internal fun FindChip(shape: androidx.compose.ui.graphics.Shape, onFind: () -> Unit) {
    Row(
        Modifier.focusRing(shape).clip(shape).border(1.dp, Muted, shape).clickable(onClick = onFind).tall().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Paper, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text("Find a group", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Paper, maxLines = 1)
    }
}

/**
 * The window for finding a group: type any part of its name ("spo" finds the sports groups of
 * every folder); with nothing typed, the groups watched lately and then all of them, folders
 * opening in place.
 */
@Composable
internal fun GroupFinderDialog(
    groups: Map<String, List<Channel>>,
    tree: GroupFolders.Tree,
    total: Int,
    favorites: Int,
    selected: String?,
    locked: Set<String>,
    lately: List<String>,
    onPick: (String?) -> Unit,
    onOptions: (String) -> Unit,
    /** (11.3) "Edit groups", the last line (Cinema's Live TV had it only behind a long press). */
    onManage: () -> Unit,
    onDismiss: () -> Unit,
    /** The app's own lines (see [GroupColumn]). */
    own: Map<String, List<Channel>> = emptyMap(),
    all: String = "All channels",
) {
    val typed = groupFinderTyped
    // (Opened afresh each time; a screen test types into it before it opens.)
    DisposableEffect(Unit) { onDispose { groupFinderTyped = "" } }
    var open by remember(tree) { mutableStateOf(setOfNotNull(tree.folderOf(selected)?.name)) }
    val names = remember(groups, own) { own.keys + groups.keys }.toList()
    val found = remember(names, typed) { GroupFolders.find(names, typed) }
    val tv = isTv()
    val box = rememberTypeBox()
    // (12.0) A TV: the remote starts on the group that is open (the keyboard was up over the groups, and the remote in it).
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    val recent = remember(lately, groups) { lately.filter { it in groups } }
    if (tv) LaunchedEffect(Unit) {
        val keys = buildList {
            if (recent.isNotEmpty()) { add(""); addAll(recent.map { "" }); add("") }
            add(null)
            if (favorites > 0) add(FAV_FILTER)
            addAll(own.keys)
            for (e in tree.entries) when (e) {
                is GroupFolders.Leaf -> add(e.group)
                is GroupFolders.Folder -> { add(""); if (e.name in open) addAll(e.groups.map { it.group }) }
            }
        }
        val at = keys.indexOf(selected).takeIf { it >= 0 } ?: keys.indexOf(null)
        repeat(12) {
            kotlinx.coroutines.delay(60)
            if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) runCatching { list.scrollToItem((at - 2).coerceAtLeast(0)) }
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // (The line it starts on: "All channels" when the group open isn't in the list any more.)
    val start = selected.takeIf { it == null || it == FAV_FILTER || it in own || it in groups }
    fun at(g: String?): Modifier = if (tv && g == start) Modifier.focusRequester(first) else Modifier
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            (if (tv) Modifier.width(440.dp) else Modifier.fillMaxWidth(0.94f).widthIn(max = 520.dp))
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(16.dp))
                .background(Ink2)
                .padding(16.dp),
        ) {
            Text("Choose a group", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Paper)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().typeBox(box, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(Ink3).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f).padding(vertical = 13.dp)) {
                    if (typed.isEmpty()) Text("Type part of its name", color = Faint, fontFamily = Sans, fontSize = 14.sp, maxLines = 1)
                    BasicTextField(
                        value = typed,
                        onValueChange = { groupFinderTyped = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Paper, fontFamily = Sans, fontSize = 14.sp),
                        cursorBrush = SolidColor(Signal),
                        modifier = Modifier.fillMaxWidth().typeField(box),
                    )
                }
                if (typed.isNotEmpty()) {
                    IconButton(onClick = { groupFinderTyped = "" }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
                when {
                    typed.isBlank() -> {
                        if (recent.isNotEmpty()) {
                            item(key = "__lately") { Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) { Kicker("Lately") } }
                            items(recent, key = { "l:$it" }) { g ->
                                GroupLine(tree.label(g), groups[g]?.size ?: 0, selected == g, g in locked, { onOptions(g) }, sub = tree.folderOf(g)?.name) { onPick(g) }
                            }
                            item(key = "__every") { Box(Modifier.padding(top = 12.dp, bottom = 4.dp)) { Kicker("Every group") } }
                        }
                        item(key = "__all") { GroupLine(all, total, selected == null, false, {}, modifier = at(null)) { onPick(null) } }
                        if (favorites > 0) {
                            item(key = "__fav") { GroupLine("★ Favorites", favorites, selected == FAV_FILTER, false, {}, modifier = at(FAV_FILTER)) { onPick(FAV_FILTER) } }
                        }
                        items(own.keys.toList(), key = { "g:$it" }) { g -> GroupLine(g, own[g]?.size ?: 0, selected == g, false, {}, modifier = at(g)) { onPick(g) } }
                        groupTree(tree, groups, selected, locked, open, { open = if (it in open) open - it else open + it }, onPick, onOptions, picked = if (tv && start != null) first else null)
                    }
                    found.isEmpty() -> item(key = "__none") {
                        Text("No group has “${typed.trim()}” in its name.", fontFamily = Sans, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 12.dp))
                    }
                    else -> {
                        item(key = "__count") {
                            Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) { Kicker(if (found.size == 1) "1 group" else "${found.size} groups") }
                        }
                        items(found, key = { "r:$it" }) { g ->
                            GroupLine(tree.label(g), (groups[g] ?: own[g])?.size ?: 0, selected == g, g in locked, { onOptions(g) }, sub = tree.folderOf(g)?.name) { onPick(g) }
                        }
                    }
                }
                item(key = "__manage") {
                    Text(
                        "Edit groups",
                        fontFamily = Sans,
                        fontSize = 14.sp,
                        color = Muted,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .focusRing(RoundedCornerShape(8.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onManage)
                            .tall(40.dp)
                            .padding(horizontal = 13.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * Live TV, "All channels": your own channels first, as tiles above the list. Your favorites (two
 * rows at most), then the channels you often watch around this time (one row), each with what is
 * on now. As many across as fit: three on a phone.
 */
@Composable
internal fun YourChannels(
    favorites: List<Channel>,
    often: List<Channel>,
    epg: Map<String, List<Program>>,
    now: Long,
    /** Open a channel, with the row it is in (next and previous step through that row). */
    onOpen: (List<Channel>, Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    /** The remote moved onto a tile. */
    onFocus: ((Channel) -> Unit)?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        val across = (maxWidth / 112.dp).toInt().coerceIn(3, 6)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (favorites.isNotEmpty()) {
                Kicker("Favorites")
                Tiles(favorites.take(across * 2), across, epg, now, { onOpen(favorites, it) }, onLongPress, onFocus)
            }
            if (often.isNotEmpty()) {
                Box(Modifier.padding(top = if (favorites.isNotEmpty()) 6.dp else 0.dp)) { Kicker("Often on at this time") }
                Tiles(often.take(across), across, epg, now, { onOpen(often, it) }, onLongPress, onFocus)
            }
            Box(Modifier.padding(top = 8.dp)) { Kicker("All channels", Muted) }
        }
    }
}

@Composable
private fun Tiles(
    list: List<Channel>,
    across: Int,
    epg: Map<String, List<Program>>,
    now: Long,
    onOpen: (Channel) -> Unit,
    onLongPress: (Channel) -> Unit,
    onFocus: ((Channel) -> Unit)?,
) {
    list.chunked(across).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { ch ->
                ChannelTile(ch, Epg.current(epg[ch.epgKey], now), now, Modifier.weight(1f), { onOpen(ch) }, { onLongPress(ch) }, onFocus)
            }
            // (A short last row keeps the tiles' size.)
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** One of your channels: its logo, its name, what's on now and how far in it is. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ChannelTile(
    ch: Channel,
    current: Program?,
    now: Long,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocus: ((Channel) -> Unit)?,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .then(if (onFocus != null) Modifier.onFocusChanged { if (it.isFocused) onFocus(ch) } else Modifier)
            .focusRing(shape)
            .clip(shape)
            .background(Ink2)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
    ) {
        Box(Modifier.size(60.dp, 36.dp).clip(RoundedCornerShape(8.dp)).background(Ink3), contentAlignment = Alignment.Center) {
            LogoOr(ch.shownLogo, null, ContentScale.Fit, Modifier.size(60.dp, 36.dp).padding(4.dp)) { Initials(ch.name, 13.sp) }
        }
        Spacer(Modifier.height(8.dp))
        Text(ch.name, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(current?.title.orEmpty(), fontFamily = Sans, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val length = if (current != null) (current.stop - current.start).coerceAtLeast(1L).toFloat() else 1f
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(if (current != null) Hairline else Color.Transparent)) {
            if (current != null) Box(Modifier.fillMaxWidth(((now - current.start) / length).coerceIn(0f, 1f)).height(2.dp).background(Along))
        }
    }
}
