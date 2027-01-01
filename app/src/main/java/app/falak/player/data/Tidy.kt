package app.falak.player.data

/**
 * Tidy channel list (Settings → Playlists & channels; both on unless switched off, the names since 11.4):
 * - clean names: "AR: MBC 1 FHD ᴴᴰ" shows as "MBC 1", its quality as a small mark (the guide,
 *   favorites and everything else work as before: only the name on screen changes; live
 *   channels only, film and series titles stay as they are);
 * - merge duplicates: a group that lists the same channel in several qualities shows it once;
 *   the best one plays, and the others stay ready as a fall-back (see [Result.versions]).
 * Channels with different words in brackets ("(English)", "(Arabic)") or in their names are
 * never merged; "(Backup)" and quality tags don't count.
 */
object Tidy {
    class Result(
        /** What the lists show, in the playlist's order. */
        val shown: List<Channel>,
        /** Every channel, tidied (merged-away ones too, for favorites and recents that point at them). */
        val all: List<Channel>,
        /** A merged channel's versions, best quality first (itself included), by the shown one's id. */
        val versions: Map<String, List<Channel>>,
    )

    fun apply(list: List<Channel>, clean: Boolean, merge: Boolean, took: ((String, Long) -> Unit)? = null): Result {
        var mark = System.nanoTime()
        fun lap(step: String) {
            val now = System.nanoTime()
            took?.invoke(step, (now - mark) / 1_000_000)
            mark = now
        }
        // Channel names only: film and series titles stay exactly as the provider wrote them.
        val tidied = if (!clean) list else cleanAll(list)
        if (clean) lap("tidy names")
        if (!merge) return Result(tidied, tidied, emptyMap())
        // (10.0) The keys are remembered like the cleaned names: worked out for every live channel at every opening,
        // they took 8-13 s of a 300,000-item playlist's opening on the emulators once merging was on by default (9.3).
        keyAll(list)
        val byKey = LinkedHashMap<String, MutableList<Int>>()
        list.forEachIndexed { i, ch ->
            if (ch.kind != Kind.LIVE || ch.urlBlank) return@forEachIndexed
            val key = mergeKey(ch) ?: return@forEachIndexed
            byKey.getOrPut(key) { ArrayList(2) } += i
        }
        val hidden = HashSet<Int>()
        val shownAt = HashMap<Int, Int>()
        val versions = HashMap<String, List<Channel>>()
        for (at in byKey.values) {
            if (at.size < 2) continue
            // Each version's quality once (three patterns), not at every comparison of the sort.
            val rank = IntArray(at.size) { qualityRank(list[at[it]]) }
            val best = at.indices.sortedWith(compareByDescending<Int> { rank[it] }.thenBy { at[it] }).map { at[it] }
            // The best version takes the place of the first one the playlist lists.
            shownAt[at.first()] = best.first()
            for (i in at) if (i != at.first()) hidden += i
            versions[tidied[best.first()].id] = best.map { tidied[it] }
        }
        val shown = ArrayList<Channel>(list.size - hidden.size)
        for (i in tidied.indices) {
            if (i in hidden) continue
            shown += tidied[shownAt[i] ?: i]
        }
        lap("tidy merge")
        return Result(shown, tidied, versions)
    }

    /** A live channel's name as Tidy shows it, and its quality mark (only worked out when the name changed). */
    class Clean(val display: String, val quality: String?)

    /**
     * (8.67) Names already cleaned, by the provider's name: the owner's 57,577 channels took 25 s to clean on his
     * TV box at every opening (seven patterns per name). Kept on disk per playlist ([loadMemo] / [saveMemo]), so
     * only new names are cleaned; cleaning a name gives the same answer every time, so a kept one is as good.
     */
    private val memo = java.util.concurrent.ConcurrentHashMap<String, Clean>()
    private val memoAdded = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var memoFor: String? = null

    /** [raw] cleaned (remembered). */
    fun clean(raw: String): Clean = memo[raw] ?: run {
        val display = cleanName(raw)
        Clean(display, if (display == raw) null else qualityLabel(raw)).also {
            if (memo.putIfAbsent(raw, it) == null) memoAdded.incrementAndGet()
        }
    }

    /** Runs [work] on each of [todo] on all the processor's cores (up to 4) when there are many (each is on its own). */
    private fun <T> spread(todo: List<T>, work: (T) -> Unit) {
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        if (todo.size < PARALLEL_FROM || cores <= 1) return
        val per = (todo.size + cores - 1) / cores
        var failed: Throwable? = null
        // (8.80) The helpers work at the caller's priority: a quiet refresh's cleaning stays quiet.
        val nice = runCatching { android.os.Process.getThreadPriority(android.os.Process.myTid()) }.getOrNull()
        (0 until cores).map { part ->
            Thread {
                nice?.let { n -> runCatching { android.os.Process.setThreadPriority(n) } }
                try {
                    for (i in part * per until minOf(todo.size, (part + 1) * per)) work(todo[i])
                } catch (e: Throwable) {
                    failed = e
                }
            }.apply { start() }
        }.forEach { it.join() }
        failed?.let { throw it }
    }

    private fun cleanAll(list: List<Channel>): List<Channel> {
        // The names not cleaned yet are cleaned on all the processor's cores first.
        val todo = ArrayList<String>()
        for (ch in list) if (ch.kind == Kind.LIVE && !memo.containsKey(ch.name)) todo += ch.name
        spread(todo) { clean(it) }
        return list.map { ch ->
            if (ch.kind != Kind.LIVE) return@map ch
            val c = clean(ch.name)
            if (c.display == ch.name) ch else {
                EventNames.cleaned(c.display, ch.name)
                ch.tidied(c.display, c.quality)
            }
        }
    }

    /** Below this many new names they are cleaned in one go. */
    private const val PARALLEL_FROM = 2_000
    /**
     * Bump when [cleanName], [qualityLabel] or the merge key ([keyPart]: [normName], [sameChannelKey]…) change what
     * they answer: kept names and keys are then worked out again. 2 (10.0): the merge keys are kept too.
     */
    private const val MEMO_VERSION = 2
    private const val MEMO_MAGIC = 0x54445931 // "TDY1"

    /** The names kept for playlist [key] (once per playlist; a different playlist replaces them). */
    fun loadMemo(file: java.io.File, key: String) {
        if (memoFor == key) return
        memo.clear()
        keys.clear()
        memoAdded.set(0)
        memoFor = key
        if (!file.exists()) return
        try {
            java.io.DataInputStream(java.io.BufferedInputStream(file.inputStream(), 128 * 1024)).use { inp ->
                if (inp.readInt() != MEMO_MAGIC || inp.readInt() != MEMO_VERSION) {
                    memoAdded.incrementAndGet() // an older file: written anew in this version's form
                    return
                }
                repeat(inp.readInt()) {
                    val raw = inp.readUTF()
                    val display = inp.readUTF()
                    val quality = if (inp.readBoolean()) inp.readUTF() else null
                    memo[raw] = Clean(display, quality)
                }
                repeat(inp.readInt()) {
                    val k = inp.readUTF()
                    keys[k] = inp.readUTF()
                }
            }
        } catch (e: Exception) {
            // A damaged file: the names are cleaned again (and saved anew).
            memo.clear()
            keys.clear()
            memoAdded.incrementAndGet()
        }
    }

    /** Names were cleaned since the last [loadMemo] / [saveMemo]. */
    fun memoGrew(): Boolean = memoAdded.get() > 0

    /** Keeps the cleaned names and merge keys of [live] (the open playlist's live channels) for the next opening. */
    fun saveMemo(file: java.io.File, live: List<Channel>) {
        val keep = live.asSequence().map { it.name }.distinct().mapNotNull { n -> memo[n]?.let { n to it } }.filter { (n, c) ->
            // writeUTF takes at most 64 KB a string.
            n.length < 4_000 && c.display.length < 4_000 && (c.quality?.length ?: 0) < 100
        }.toList()
        val keepKeys = live.asSequence().map { keyOf(it) }.distinct().mapNotNull { k -> keys[k]?.let { k to it } }
            .filter { (k, v) -> k.length < 8_000 && v.length < 8_000 }.toList()
        val tmp = java.io.File(file.path + ".tmp")
        try {
            java.io.DataOutputStream(java.io.BufferedOutputStream(tmp.outputStream(), 128 * 1024)).use { out ->
                out.writeInt(MEMO_MAGIC)
                out.writeInt(MEMO_VERSION)
                out.writeInt(keep.size)
                for ((raw, c) in keep) {
                    out.writeUTF(raw)
                    out.writeUTF(c.display)
                    out.writeBoolean(c.quality != null)
                    c.quality?.let { out.writeUTF(it) }
                }
                out.writeInt(keepKeys.size)
                for ((k, v) in keepKeys) {
                    out.writeUTF(k)
                    out.writeUTF(v)
                }
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            memoAdded.set(0)
        } catch (e: Exception) {
            tmp.delete()
        }
    }

    /** Same group, same channel (country and name without quality tags), same words in brackets. */
    internal fun mergeKey(ch: Channel): String? {
        val k = keyOf(ch)
        val part = keys[k] ?: keyPart(ch).also { if (keys.putIfAbsent(k, it) == null) memoAdded.incrementAndGet() }
        return if (part.isEmpty()) null else ch.group + "|" + part
    }

    /** What the merge key takes from the name (and the group, for its country); "" = never merged. */
    private fun keyPart(ch: Channel): String {
        val name = normName(ch.name)
        if (name.isEmpty()) return ""
        val brackets = BRACKETED.findAll(ch.name)
            .map { m -> nameWords(m.value.trim('(', ')', '[', ']', ' ')).joinToString(" ") }
            .filter { it.isNotEmpty() }
            .sorted()
            .toList()
        return sameChannelKey(ch) + "|" + brackets.joinToString(",")
    }

    /** (10.0) Merge keys worked out before, by name and group (see [keyPart]); kept on disk with the names. */
    private val keys = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun keyOf(ch: Channel): String = ch.name + "\u0001" + ch.group

    /** The merge keys not known yet, on all the processor's cores first. */
    private fun keyAll(list: List<Channel>) {
        val todo = ArrayList<Channel>()
        for (ch in list) if (ch.kind == Kind.LIVE && !ch.urlBlank && !keys.containsKey(keyOf(ch))) todo += ch
        spread(todo) { mergeKey(it) }
    }

    private val BRACKETED = Regex("[\\[(][^\\])]*[\\])]")

    // Provider labels in front ("AR: ", "|AR| ", "[AE] ", "AR - "): capitals only, so "Up: The Movie" stays.
    private val PREFIX = Regex("^\\s*(?:[\\[(|]\\s*[A-Z]{2,3}(?:[ /-][A-Z]{2,3})?\\s*[\\])|]|[A-Z]{2,3}(?:[ /-][A-Z]{2,3})?\\s*(?:[|:▎┃•]|\\s[-–—]))\\s*[|:▎┃•\\-–—]*\\s*")
    private val QUALITY_WORD = Regex(
        "(?i)(?<![\\p{L}\\p{N}])(fhd|uhd|hd|sd|4k|8k|hevc|h\\.?26[45]|1080[pi]?|720p|2160p|50 ?fps|60 ?fps|hq|lq|hdr|full ?hd|ultra ?hd|backup)(?![\\p{L}\\p{N}])",
    )
    private val TAG_BRACKET = Regex("(?i)[\\[(]\\s*(?:(?:fhd|uhd|hd|sd|4k|8k|hevc|h\\.?26[45]|1080[pi]?|720p|2160p|50 ?fps|60 ?fps|hq|lq|hdr|backup|multi[ -]?sub[s]?|vip)[\\s/,+-]*)+[\\])]")
    private val SUPERSCRIPT = Regex("[\\u1D00-\\u1DBF\\u2070-\\u209F\\u24B6-\\u24E9]+")
    private val DECOR = Regex("[★☆●◉○◆◇■□▶►▪▫♦✦✪❤|]+")

    /** "AR: MBC 1 FHD ᴴᴰ" → "MBC 1"; "|UK| BBC One (Backup)" → "BBC One". Never empty. */
    fun cleanName(raw: String): String {
        var t = PREFIX.replace(raw, "")
        t = SUPERSCRIPT.replace(t, " ")
        t = TAG_BRACKET.replace(t, " ")
        t = QUALITY_WORD.replace(t, " ")
        t = DECOR.replace(t, " ")
        t = t.replace(EMPTY_BRACKETS, " ")
            .replace(SPACES, " ")
            .trim()
            .trim('-', '–', '—', ':', '·', '|', ',', '.', '/')
            .trim()
        return t.ifEmpty { raw.trim() }
    }

    /** "4K", "FHD", "HD", "SD" when the provider's name says so. */
    fun qualityLabel(raw: String): String? {
        val s = SUPERSCRIPT.replace(raw) { m -> java.text.Normalizer.normalize(m.value, java.text.Normalizer.Form.NFKD) }
        return when (qualityRank(Channel(id = "", name = s, group = "", url = ""))) {
            4 -> "4K"
            3 -> "FHD"
            1 -> "SD"
            else -> if (HD_WORD.containsMatchIn(s)) "HD" else null
        }
    }

    // Made once: a big playlist runs every channel name through these.
    private val EMPTY_BRACKETS = Regex("\\(\\s*\\)|\\[\\s*]")
    private val SPACES = Regex("\\s+")
    private val HD_WORD = Regex("(?i)(?<![\\p{L}\\p{N}])(hd|720p)(?![\\p{L}\\p{N}])")
}
