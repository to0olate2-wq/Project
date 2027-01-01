package app.falak.player.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.data.ADULT_GROUP
import app.falak.player.repo
import app.falak.player.data.AppState
import app.falak.player.data.Channel
import app.falak.player.data.Kind
import app.falak.player.data.Program
import app.falak.player.data.Sports
import app.falak.player.data.Versions
import kotlinx.coroutines.withContext

/**
 * 8.34, the owner picked them from what paid apps do: the sports hub, groups pinned to Home,
 * popular now, "Because you watched", collections and one poster per title (data/Discover.kt).
 */

/** A collection opened as a list: [COLLECTION_FILTER] + its name is the "group" shown. */
const val COLLECTION_FILTER = "\u0000collection:"

/** Screen tests: what the internet would say (titles' names: "popular-MOVIE", "popular-SERIES", "because"). */
@androidx.annotation.VisibleForTesting
internal var discoverForTest: Map<String, List<String>>? = null

/** The matches on now and later today on the sports channels you can see (every 5 minutes). */
@Composable
fun rememberSports(vm: LibraryViewModel, epg: Map<String, List<Program>>, now: Long, excluded: Set<String>): List<Sports.Match> {
    val index = vm.index
    val slot = now / 300_000
    val list by keptState(vm, "sports|" + excluded.hashCode(), emptyList<Sports.Match>(), index, Same(epg), slot, excluded) {
        BackgroundPass.settle()
        value = withContext(BackgroundPass.dispatcher) {
            runCatching {
                val live = index.live.filter { (excluded.isEmpty() || it.group !in excluded) && !ADULT_GROUP.containsMatchIn(it.group) }
                Sports.find(live, epg, System.currentTimeMillis(), listAt = vm.listAt())
            }.getOrDefault(emptyList())
        }
    }
    return list
}

/** Films on now on the live channels (8.44), worked out every 5 minutes and when the guide changes. */
@Composable
fun rememberFilmsOnNow(vm: LibraryViewModel, epg: Map<String, List<Program>>, now: Long, excluded: Set<String>): List<Sports.Match> {
    val index = vm.index
    val slot = now / 300_000
    val list by keptState(vm, "filmsNow|" + excluded.hashCode(), emptyList<Sports.Match>(), index, Same(epg), slot, excluded) {
        BackgroundPass.settle()
        value = withContext(BackgroundPass.dispatcher) {
            runCatching {
                val live = index.live.filter { (excluded.isEmpty() || it.group !in excluded) && !ADULT_GROUP.containsMatchIn(it.group) }
                app.falak.player.data.FilmsOnNow.find(live, epg, System.currentTimeMillis())
            }.getOrDefault(emptyList())
        }
    }
    // (A film that ended since: out at once, not at the next 5 minutes.)
    return list.filter { it.stop - now >= app.falak.player.data.FilmsOnNow.MIN_LEFT_MS / 2 }
}

/** Live TV's row of films on now (8.44): OK plays it (the other channels showing it come next when zapping). */
@Composable
fun FilmsShelf(films: List<Sports.Match>, now: Long, onPlay: (List<Channel>, Channel) -> Unit) {
    if (films.isEmpty()) return
    Shelf("Films on now", key = "films-now") {
        items(films, key = { "f:" + it.title + "|" + it.channels.first().id }) { m ->
            MatchCard(
                m, now, reminded = false,
                onClick = { onPlay(m.channels, m.channels.first()) },
                label = filmLeft(m.stop - now),
            )
        }
    }
}

/** "1 h 20 min left" / "45 min left". */
private fun filmLeft(ms: Long): String {
    val m = ((ms + 59_999) / 60_000).toInt().coerceAtLeast(1)
    return (if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min") + " left"
}

/** What a match does when chosen: on now, it plays; later, a reminder (or none). */
internal fun openMatch(vm: LibraryViewModel, m: Sports.Match, now: Long, context: android.content.Context, onPlay: (List<Channel>, Channel) -> Unit) {
    if (m.live(now)) {
        onPlay(m.channels, m.channels.first())
        return
    }
    // (On any of its channels: that one goes.)
    val set = m.channels.firstOrNull { vm.isReminded(it, m.on(it)) }
    val ch = set ?: m.channels.first()
    vm.toggleReminder(ch, m.on(ch))
    Toast.makeText(context, if (set != null) "Reminder off" else "I'll remind you when it starts", Toast.LENGTH_SHORT).show()
}

/** A reminder is set for it, on one of its channels. */
internal fun matchReminded(state: AppState, playlistId: String?, m: Sports.Match): Boolean =
    state.reminders.isNotEmpty() && m.channels.any { ch -> val at = m.on(ch).start; state.reminders.any { it.isFor(playlistId, ch.id, at) } }

/** Home's and Live TV's row of matches; "See all" opens the Sports page. */
@Composable
fun SportsShelf(vm: LibraryViewModel, state: AppState, matches: List<Sports.Match>, now: Long, onPlay: (List<Channel>, Channel) -> Unit) {
    if (matches.isEmpty()) return
    val context = LocalContext.current
    var choose by remember { mutableStateOf<Sports.Match?>(null) }
    Shelf("Sports on now & today", key = "sports", onSeeAll = { vm.screen = Screen.SPORTS }, seeAllHeight = 124.dp) {
        items(matches.take(30), key = { "m:" + it.key }) { m ->
            MatchCard(
                m, now, matchReminded(state, vm.playlist?.id, m),
                onClick = { openMatch(vm, m, now, context, onPlay) },
                onLongClick = if (m.channels.size > 1) ({ choose = m }) else null,
            )
        }
    }
    // A match on several channels: which one.
    choose?.let { m -> MatchChannels(m, m.channels, onDismiss = { choose = null }) { ch -> onPlay(m.channels, ch) } }
}

/** The playlist's films or series among what is popular now (Cinemeta; English names), most popular first. */
@Composable
fun rememberPopular(vm: LibraryViewModel, kind: Kind, excluded: Set<String>): List<Channel> {
    val index = vm.index
    val repo = LocalContext.current.repo
    val list by keptState(vm, "popular|$kind|" + excluded.hashCode(), emptyList<Channel>(), index, kind, excluded) {
        BackgroundPass.settle()
        value = withContext(BackgroundPass.dispatcher) {
            val found = discoverForTest?.get("popular-" + kind.name)?.mapNotNull { n -> index.all.firstOrNull { it.name == n } }
                ?: runCatching { repo.popularIn(index, kind) }.getOrDefault(emptyList())
            found.filter { (excluded.isEmpty() || it.group !in excluded) && !ADULT_GROUP.containsMatchIn(it.group) }.take(30)
        }
    }
    return list
}

/**
 * "Because you watched …": the film or series watched last ([kind] only, when given) and the
 * playlist's titles most like it (Wikidata). Null until there's something to show.
 */
@Composable
fun rememberBecause(vm: LibraryViewModel, state: AppState, me: String, kind: Kind?, excluded: Set<String>): Pair<Channel, List<Channel>>? {
    val index = vm.index
    val repo = LocalContext.current.repo
    val source = remember(state.progress, index, me, kind, excluded) {
        state.progress.entries.asSequence()
            .filter { it.key.startsWith("$me|") && it.value.kind != Kind.LIVE }
            .sortedByDescending { it.value.at }
            .mapNotNull { (key, w) ->
                val id = key.substringAfter('|')
                index.byId[id]?.takeIf { it.kind == Kind.MOVIE }
                    ?: w.seriesId.takeIf { it.isNotEmpty() }?.let { sid -> index.series.firstOrNull { it.seriesId == sid } }
            }
            // (11.3) The row's title names it: never one of a locked or hidden group.
            .filter { it.group !in excluded && !ADULT_GROUP.containsMatchIn(it.group) }
            .firstOrNull { kind == null || it.kind == kind }
    }
    val result by keptState<Pair<Channel, List<Channel>>?>(vm, "because|$kind|${source?.id}|" + excluded.hashCode(), null, source?.id, index, excluded, vm.kidsActive) {
        // Kids mode: nothing is asked of Wikidata (8.35, as the privacy policy says).
        val src = source?.takeIf { !vm.kidsActive } ?: run {
            value = null
            return@keptState
        }
        BackgroundPass.settle()
        value = withContext(BackgroundPass.dispatcher) {
            val found = discoverForTest?.get("because")?.mapNotNull { n -> index.all.firstOrNull { it.name == n } }
                ?: runCatching { repo.becauseYouWatched(index, src) }.getOrDefault(emptyList())
            val shown = found.filter { (excluded.isEmpty() || it.group !in excluded) && !ADULT_GROUP.containsMatchIn(it.group) }
            if (shown.isEmpty()) null else src to shown
        }
    }
    return result
}

/** "Because you watched The Matrix" (the name without the provider's tags and year). */
fun becauseTitle(ch: Channel): String = "Because you watched " + Versions.title(ch.name).first

/**
 * The groups that mustn't be reached from here (8.35): locked ones (until the PIN is given),
 * hidden ones, and in kids mode every group not chosen for kids, as the lists leave them out.
 */
@Composable
fun rememberExcluded(vm: LibraryViewModel, state: AppState): Set<String> {
    val locked = rememberLockedGroups(vm, state)
    val index = vm.index
    val id = vm.playlist?.id
    return remember(locked, state.settings.hiddenGroups, state.settings.kidsMode, state.settings.kidsGroups, vm.kidsActive, id, index) {
        val hidden = id?.let { state.settings.hiddenGroups[it] }.orEmpty().toHashSet()
        hidden.addAll(vm.kidsHidden(state.settings, index))
        locked + hidden
    }
}

/** A film's or series' other copies (8.34): chips under its buttons; choosing one opens it. Never one in [excluded]. */
@Composable
fun VersionChips(vm: LibraryViewModel, ch: Channel, excluded: Set<String>, onPick: (Channel) -> Unit) {
    val copies = remember(ch.id, vm.index, excluded) { vm.index.copiesOf(ch).filter { it.id == ch.id || it.group !in excluded } }
    if (copies.size < 2) return
    val labels = remember(copies) { Versions.labels(copies) }
    Column(Modifier.padding(top = 14.dp)) {
        Kicker("Versions", color = Muted)
        Spacer(Modifier.padding(top = 4.dp))
        ChipFlow {
            copies.forEachIndexed { i, c ->
                TagChip(labels[i], c.id == ch.id) { if (c.id != ch.id) onPick(c) }
            }
        }
    }
}
