package app.falak.player.record

import app.falak.player.data.ADULT_GROUP
import app.falak.player.data.Channel
import app.falak.player.data.Program
import app.falak.player.data.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class RecState { SCHEDULED, RECORDING, DONE, FAILED }

/** A recording: planned, being made, or saved on this device (kept in recordings.json). */
@Serializable
data class Recording(
    val id: String,
    val playlistId: String,
    val channelId: String,
    val channelName: String,
    val logo: String = "",
    /** The programme's name (or the channel's, recorded without a programme). */
    val title: String,
    val desc: String = "",
    /** When recording starts and stops (with the minutes early and late). */
    val start: Long,
    val stop: Long,
    /** The programme's own times, to show; 0 when it was recorded without one. */
    val progStart: Long = 0,
    val progStop: Long = 0,
    /** Record from this time when the buffer still has it (a programme already under way); 0 = from now. */
    val from: Long = 0,
    val url: String,
    val userAgent: String = "",
    val referrer: String = "",
    /** A replay saved from the provider's archive (not live). */
    val replay: Boolean = false,
    val state: RecState = RecState.SCHEDULED,
    val file: String = "",
    val size: Long = 0,
    /** Why it stopped early or failed, shown under it. */
    val note: String = "",
    /** The series rule that planned it, if any. */
    val ruleId: String = "",
    val startedAt: Long = 0,
    val endedAt: Long = 0,
    val addedAt: Long = 0,
    /** (11.3) The channel's group, to keep it behind the PIN with its group; "" for those made before. */
    val group: String = "",
    /** (12.5) Kept: never deleted by itself, however old. */
    val keep: Boolean = false,
) {
    /** "this programme", for keeping a series rule from planning it twice. */
    val slot: String get() = "$channelId|${if (progStart > 0) progStart else start}"
}

/** (11.3) [r] is from a group that needs the PIN now: Home leaves it out and the Recordings page asks first. */
internal fun recordingLocked(r: Recording, s: Settings, unlocked: Boolean): Boolean =
    r.group.isNotEmpty() && s.pin.isNotEmpty() && !unlocked &&
        (r.group in s.lockedGroups[r.playlistId].orEmpty() || (s.lockAdult && ADULT_GROUP.containsMatchIn(r.group)))

/** When it was recorded (what the saved ones are listed by). */
internal val Recording.recordedAt: Long get() = startedAt.takeIf { it > 0 } ?: start

/** (12.5) The orders of the saved ones. */
enum class RecSort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), LARGEST("Largest first"), NAME("By name");

    fun of(list: List<Recording>): List<Recording> = when (this) {
        NEWEST -> list.sortedByDescending { it.recordedAt }
        OLDEST -> list.sortedBy { it.recordedAt }
        LARGEST -> list.sortedByDescending { it.size }
        NAME -> list.sortedWith(compareBy<Recording, String>(String.CASE_INSENSITIVE_ORDER) { it.title.trim() }.thenByDescending { it.recordedAt })
    }

    companion object {
        fun from(name: String): RecSort = entries.firstOrNull { it.name == name } ?: NEWEST
    }
}

/** (12.5) The saved ones that are more than [days] days old and not kept; none for 0. Never one planned or being made. */
internal fun oldRecordings(list: List<Recording>, days: Int, now: Long): List<Recording> {
    if (days <= 0) return emptyList()
    val before = now - days * 86_400_000L
    return list.filter { (it.state == RecState.DONE || it.state == RecState.FAILED) && !it.keep && maxOf(it.recordedAt, it.endedAt).let { t -> t in 1 until before } }
}

/** (11.3) [name] in at most [maxBytes] bytes: a file name's limit is in bytes (255), and a letter can take 3 or 4 of them. */
internal fun fitName(name: String, maxBytes: Int = 200): String {
    val out = StringBuilder()
    var bytes = 0
    var i = 0
    while (i < name.length) {
        val cp = name.codePointAt(i)
        bytes += when {
            cp < 0x80 -> 1
            cp < 0x800 -> 2
            cp < 0x10000 -> 3
            else -> 4
        }
        if (bytes > maxBytes) break
        out.appendCodePoint(cp)
        i += Character.charCount(cp)
    }
    return out.toString().trim()
}

/** "Record series": every programme with this name on this channel. */
@Serializable
data class SeriesRule(
    val id: String,
    val playlistId: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val logo: String = "",
    val addedAt: Long = 0,
)

@Serializable
data class RecordBook(
    val recordings: List<Recording> = emptyList(),
    val rules: List<SeriesRule> = emptyList(),
    /** Programmes a rule planned that were cancelled by hand (their [Recording.slot]): not planned again. */
    val skipped: List<String> = emptyList(),
)

internal object RecordBookStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun read(file: File): RecordBook =
        app.falak.player.data.SafeFile.read(file) { json.decodeFromString(RecordBook.serializer(), it) } ?: RecordBook()

    /** (Saved from the main thread too: no waiting for the disk, the `.bak` copy is the safety net.) */
    fun write(file: File, book: RecordBook) =
        app.falak.player.data.SafeFile.write(file, json.encodeToString(RecordBook.serializer(), book), sync = false)
}

/** Series rules: which programmes in the guide they mean. */
object RecordRules {
    /** A programme name to compare: small letters and digits, single spaces. */
    fun key(title: String): String = title.lowercase()
        .map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("")
        .split(' ')
        .filter { it.isNotEmpty() }
        .joinToString(" ")

    /** The programme is the rule's show: the same name, or its name and then more ("The Show: Part 2"). */
    fun matches(rule: SeriesRule, prog: Program): Boolean = matches(rule, prog.title)

    private fun matches(rule: SeriesRule, title: String): Boolean {
        val want = key(rule.title)
        if (want.isEmpty()) return false
        val have = key(title)
        return have == want || have.startsWith("$want ")
    }

    /** How long the programme [r] records and [p] are on at once. */
    private fun shared(r: Recording, p: Program): Long = minOf(r.progStop, p.stop) - maxOf(r.progStart, p.start)

    /** [p] is on at the time [r] records: more than half of the shorter one (guides let neighbours overlap by a minute). */
    private fun sameTime(r: Recording, p: Program): Boolean =
        r.progStart > 0 && shared(r, p) * 2 > minOf(r.progStop - r.progStart, p.stop - p.start)

    /**
     * (11.3) The guide moved an episode by a few minutes: the one a rule planned moves with it (before, both times
     * were recorded). Only planned ones whose old time isn't in the guide any more.
     */
    fun moveWithGuide(book: RecordBook, playlistId: String, programsOf: (String) -> List<Program>?): RecordBook {
        val taken = HashSet<String>()
        book.recordings.forEach { taken += it.slot }
        taken += book.skipped
        class Move(val r: Recording, val p: Program, val shared: Long)
        val moves = ArrayList<Move>()
        for (rule in book.rules) {
            if (rule.playlistId != playlistId) continue
            val planned = book.recordings.filter { it.ruleId == rule.id && it.state == RecState.SCHEDULED && it.progStart > 0 }
            if (planned.isEmpty()) continue
            val shows = programsOf(rule.channelId)?.filter { matches(rule, it) } ?: continue
            for (r in planned) {
                if (shows.any { it.start == r.progStart }) continue
                for (p in shows) {
                    if (sameTime(r, p) && "${rule.channelId}|${p.start}" !in taken) {
                        moves += Move(r, p, shared(r, p))
                    }
                }
            }
        }
        if (moves.isEmpty()) return book
        // The programme it shares the most time with, each one once.
        val to = HashMap<String, Program>()
        val used = HashSet<String>()
        for (m in moves.sortedByDescending { it.shared }) {
            if (m.r.id in to || !used.add("${m.r.channelId}|${m.p.start}")) continue
            to[m.r.id] = m.p
        }
        return book.copy(
            recordings = book.recordings.map { r ->
                val p = to[r.id] ?: return@map r
                // (The minutes early and late stay as they were.)
                r.copy(
                    start = p.start - (r.progStart - r.start).coerceAtLeast(0), stop = p.stop + (r.stop - r.progStop).coerceAtLeast(0),
                    progStart = p.start, progStop = p.stop, from = 0,
                )
            },
        )
    }

    /**
     * (11.3) What isn't over yet on playlist [playlistId] records from the address its channel has now: after the
     * playlist was edited (a new server or password) the planned ones kept the old one and failed. [fresh] gives a
     * channel's address, User-Agent and referrer; [channelOf] finds the channel (one that's gone stays as it is).
     */
    fun refreshed(
        book: RecordBook,
        playlistId: String,
        channelOf: (String) -> Channel?,
        fresh: (Channel) -> Triple<String, String, String>,
    ): RecordBook {
        var changed = false
        val next = book.recordings.map { r ->
            val open = r.state == RecState.SCHEDULED || r.state == RecState.RECORDING
            if (!open || r.replay || r.playlistId != playlistId) return@map r
            val ch = channelOf(r.channelId)?.takeIf { it.url.isNotBlank() } ?: return@map r
            val (url, agent, referrer) = fresh(ch)
            if (url == r.url && agent == r.userAgent && referrer == r.referrer) return@map r
            changed = true
            r.copy(url = url, userAgent = agent, referrer = referrer)
        }
        return if (changed) book.copy(recordings = next) else book
    }

    /** (11.3) A playlist was removed: what it had planned and its series go; what's recording or saved stays. */
    fun withoutPlaylist(book: RecordBook, playlistId: String): RecordBook {
        val rules = book.rules.filterNot { it.playlistId == playlistId }
        val recordings = book.recordings.filterNot { it.playlistId == playlistId && it.state == RecState.SCHEDULED }
        if (rules.size == book.rules.size && recordings.size == book.recordings.size) return book
        return book.copy(recordings = recordings, rules = rules)
    }

    /**
     * Recordings the rules ask for that aren't planned yet: programmes coming up in the next
     * [horizonMs] (or under way) on each rule's channel, from [programsOf] (the guide).
     */
    fun plan(
        book: RecordBook,
        playlistId: String,
        programsOf: (String) -> List<Program>?,
        now: Long,
        horizonMs: Long,
        make: (SeriesRule, Program) -> Recording?,
    ): List<Recording> {
        val taken = HashSet<String>()
        book.recordings.forEach { taken += it.slot }
        taken += book.skipped
        val out = ArrayList<Recording>()
        for (rule in book.rules) {
            if (rule.playlistId != playlistId) continue
            val programs = programsOf(rule.channelId) ?: continue
            for (p in programs) {
                if (p.stop <= now || p.start > now + horizonMs) continue
                if (!matches(rule, p)) continue
                val slot = "${rule.channelId}|${p.start}"
                if (slot in taken) continue
                // (11.3) The same episode under the time it had before the guide moved it: once is enough.
                if (book.recordings.any { it.channelId == rule.channelId && !it.replay && sameTime(it, p) && matches(rule, it.title) }) continue
                val r = make(rule, p) ?: continue
                taken += slot
                out += r
            }
        }
        return out
    }
}
