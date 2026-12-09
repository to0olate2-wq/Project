package app.falak.player.data

/**
 * (8.87) Lighter tables for a big playlist. On the 238,000-item test playlist the lookup by id (a LinkedHashMap)
 * took ~12 MB and the "one poster per title" table (a HashMap of id → key, its keys and keys read back from the
 * saved file as new strings) ~30 MB: an entry object per item, often its own copy of the same text. These keep
 * one array of references (and of numbers) instead, and every text once. They answer like the maps they replace.
 */

/** id → item, for [items] (the last one wins when two share an id, as `associateBy` did). */
class ChannelById(items: List<Channel>) : AbstractMap<String, Channel>() {
    private val table: Array<Channel?>
    private val mask: Int
    private var count = 0

    init {
        var cap = 16
        while (cap < items.size * 2) cap = cap shl 1
        table = arrayOfNulls(cap)
        mask = cap - 1
        for (ch in items) put(ch)
    }

    private fun put(ch: Channel) {
        var i = spread(ch.id.hashCode()) and mask
        while (true) {
            val at = table[i]
            if (at == null) {
                table[i] = ch
                count++
                return
            }
            if (at.id == ch.id) {
                table[i] = ch
                return
            }
            i = (i + 1) and mask
        }
    }

    override fun get(key: String): Channel? {
        var i = spread(key.hashCode()) and mask
        while (true) {
            val at = table[i] ?: return null
            if (at.id == key) return at
            i = (i + 1) and mask
        }
    }

    override fun containsKey(key: String): Boolean = get(key) != null

    override val size: Int get() = count

    override val entries: Set<Map.Entry<String, Channel>> by lazy {
        val out = LinkedHashMap<String, Channel>(count * 2)
        for (ch in table) if (ch != null) out[ch.id] = ch
        out.entries
    }
}

/**
 * id → what its copies share (see [Versions.keys]); each key text kept once, the ids being the items' own
 * strings. [copies] gives a key's ids in the order they were added (the playlist's).
 */
class TitleKeys private constructor(
    private val ids: Array<String?>,
    private val keyOf: IntArray,
    private val texts: Array<String>,
    private val order: IntArray,
) : AbstractMap<String, String>() {
    private val mask = ids.size - 1

    private fun slot(id: String): Int {
        var i = spread(id.hashCode()) and mask
        while (true) {
            val at = ids[i] ?: return -1
            if (at == id) return i
            i = (i + 1) and mask
        }
    }

    override fun get(key: String): String? = slot(key).let { if (it < 0) null else texts[keyOf[it]] }

    override fun containsKey(key: String): Boolean = slot(key) >= 0

    override val size: Int get() = order.size

    override val entries: Set<Map.Entry<String, String>> by lazy {
        val out = LinkedHashMap<String, String>(order.size * 2)
        for (s in order) out[ids[s]!!] = texts[keyOf[s]]
        out.entries
    }

    // A key's ids, as a chain through the slots in the order they were added; made when first asked.
    private val chain: Pair<IntArray, IntArray> by lazy {
        val first = IntArray(texts.size) { -1 }
        val last = IntArray(texts.size) { -1 }
        val next = IntArray(ids.size) { -1 }
        for (s in order) {
            val k = keyOf[s]
            if (first[k] < 0) first[k] = s else next[last[k]] = s
            last[k] = s
        }
        first to next
    }

    /** The ids that share [key], in the order they were added; empty when none. */
    fun copies(key: String): List<String> {
        val k = keyIndex[key] ?: return emptyList()
        val (first, next) = chain
        val out = ArrayList<String>(2)
        var s = first[k]
        while (s >= 0) {
            out += ids[s]!!
            s = next[s]
        }
        return out
    }

    private val keyIndex: Map<String, Int> by lazy { HashMap<String, Int>(texts.size * 2).also { m -> texts.forEachIndexed { i, k -> m[k] = i } } }

    class Builder(expected: Int = 16) {
        private val pairs = ArrayList<String>(expected * 2)
        private val texts = HashMap<String, String>()

        /** Adds [id] → [key] (an id added twice keeps its last key). */
        fun add(id: String, key: String) {
            pairs += id
            pairs += texts.getOrPut(key) { key }
        }

        fun build(): TitleKeys {
            val n = pairs.size / 2
            var cap = 16
            while (cap < n * 2) cap = cap shl 1
            val ids = arrayOfNulls<String>(cap)
            val keyOf = IntArray(cap)
            val keyNumber = HashMap<String, Int>(texts.size * 2)
            val keys = ArrayList<String>(texts.size)
            val order = IntArray(n)
            var added = 0
            val mask = cap - 1
            for (p in 0 until n) {
                val id = pairs[p * 2]
                val key = pairs[p * 2 + 1]
                val k = keyNumber.getOrPut(key) { keys.add(key); keys.size - 1 }
                var i = spread(id.hashCode()) and mask
                while (true) {
                    val at = ids[i]
                    if (at == null) {
                        ids[i] = id
                        keyOf[i] = k
                        order[added++] = i
                        break
                    }
                    if (at == id) {
                        keyOf[i] = k
                        break
                    }
                    i = (i + 1) and mask
                }
            }
            return TitleKeys(ids, keyOf, keys.toTypedArray(), order.copyOf(added))
        }
    }

    companion object {
        val EMPTY: TitleKeys = Builder().build()

        /** A copy of [map] (e.g. one read from the saved file), its ids swapped for the items' own via [own]. */
        fun of(map: Map<String, String>, own: (String) -> String = { it }): TitleKeys {
            if (map is TitleKeys) return map
            val b = Builder(map.size)
            for ((id, key) in map) b.add(own(id), key)
            return b.build()
        }
    }
}

/** HashMap's spreading of a hash's high bits (the probing uses the low ones). */
private fun spread(h: Int): Int = h xor (h ushr 16)

/**
 * (8.89) The starts of links and logos, each kept once: "http://host:port/movie/user/pass/" is the same for every film
 * of an Xtream playlist, only "12345.mkv" differs. [headOf] gives a text's start number ([NONE]: kept whole, e.g. no
 * '/' or a start shorter than [MIN_HEAD]), [tailOf] the rest, [join] the whole text again. A text is always split the
 * same way: its start, once known, keeps its number, and once the table is full ([MAX]) no start is added. Reading is
 * without a lock (the playlist is read on 4 cores); a new start is added under one.
 */
object Links {
    const val NONE = 0xFFFF
    private const val MAX = 60_000
    private const val MIN_HEAD = 12

    private class Head(@JvmField val text: String, @JvmField val hash: Int, @JvmField val id: Int)

    @Volatile private var slots = arrayOfNulls<Head>(256)
    @Volatile private var texts = arrayOfNulls<String>(64)
    private var count = 0
    private val lock = Any()

    fun headOf(s: String): Int {
        val cut = s.lastIndexOf('/') + 1
        if (cut < MIN_HEAD) return NONE
        var h = 0
        for (i in 0 until cut) h = 31 * h + s[i].code
        find(slots, s, cut, h)?.let { return it.id }
        synchronized(lock) {
            find(slots, s, cut, h)?.let { return it.id }
            if (count >= MAX) return NONE
            val id = count
            val head = Head(s.substring(0, cut), h, id)
            var t = texts
            if (id >= t.size) t = t.copyOf(t.size * 2)
            t[id] = head.text
            texts = t
            count = id + 1
            var table = slots
            if (count * 2 > table.size) {
                val bigger = arrayOfNulls<Head>(table.size * 2)
                for (e in table) if (e != null) put(bigger, e)
                table = bigger
            }
            put(table, head)
            slots = table
            return id
        }
    }

    /** The part of [s] kept with the item when its start is [head] (from [headOf] of the same text). */
    fun tailOf(s: String, head: Int): String = if (head == NONE) s else s.substring(s.lastIndexOf('/') + 1)

    fun join(head: Int, tail: String): String = if (head == NONE) tail else texts[head] + tail

    /** How many starts are kept (tests, memory notes). */
    val size: Int get() = synchronized(lock) { count }

    private fun find(table: Array<Head?>, s: String, cut: Int, h: Int): Head? {
        val mask = table.size - 1
        var i = spread(h) and mask
        while (true) {
            val e = table[i] ?: return null
            if (e.hash == h && e.text.length == cut && s.regionMatches(0, e.text, 0, cut)) return e
            i = (i + 1) and mask
        }
    }

    private fun put(table: Array<Head?>, e: Head) {
        val mask = table.size - 1
        var i = spread(e.hash) and mask
        while (table[i] != null) i = (i + 1) and mask
        table[i] = e
    }
}
