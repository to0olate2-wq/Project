package app.falak.player.data

/**
 * (12.1, the Glass look) What a channel's tile says where its logo says nothing: a provider often gives one logo to all of a
 * company's channels ("Sky Sports Football", "Sky Sports Golf"…) or none at all. The tile then has a colour of its own and
 * the words that tell the channel from the ones like it: FOOTBALL, GOLF.
 */
object TileWords {
    /** Fewer than this with one logo: the logo stays (a channel in HD and FHD). */
    private const val SAME = 3

    /** Words that say how clear a channel is, not which one it is. */
    private val QUALITY = setOf(
        "SD", "HD", "FHD", "UHD", "4K", "8K", "HQ", "LQ", "HEVC", "H264", "H265", "X265", "RAW", "50FPS", "60FPS", "FPS", "1080P", "720P", "VIP", "TV", "CHANNEL", "THE",
    )

    /** For one list: each shared logo's words that most of its channels have (left out of their tiles). */
    class Shared internal constructor(private val common: Map<String, Set<String>>, private val logo: (Channel) -> String) {
        /** What [ch]'s tile says, or null: its own logo is shown. */
        fun of(ch: Channel): String? = common[key(ch, logo)]?.let { label(ch.name, it) }

        val isEmpty: Boolean get() = common.isEmpty()
    }

    val NONE = Shared(emptyMap()) { it.logo }

    private fun key(ch: Channel, logo: (Channel) -> String): String = logo(ch).ifBlank { "\u0000" + words(ch.name).firstOrNull().orEmpty() }

    /** Works out [list]'s shared logos (away from the main thread: every name is read); [logo]: the one shown; [stop]: no longer wanted. */
    fun of(list: List<Channel>, logo: (Channel) -> String = { it.logo }, stop: () -> Boolean = { false }): Shared {
        val names = HashMap<String, MutableList<String>>()
        for (ch in list) {
            if (stop()) return NONE
            if (isDividerName(ch.name)) continue
            names.getOrPut(key(ch, logo)) { ArrayList(4) }.add(ch.name)
        }
        val out = HashMap<String, Set<String>>()
        for ((k, l) in names) {
            val blank = k.startsWith("\u0000")
            if (!blank && l.size < SAME) continue
            val seen = l.map { words(it).toSet() }
            // One channel in several qualities, all with its logo: the logo is right.
            if (!blank && seen.distinct().size < SAME) continue
            val counts = HashMap<String, Int>()
            seen.forEach { s -> s.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
            out[k] = if (l.size < SAME) emptySet() else counts.filterValues { it * 5 > l.size * 3 }.keys
        }
        return Shared(out, logo)
    }

    /** The name's words in capitals, without the country in front ("UK: …", "AR | …") and what its quality is. */
    internal fun words(name: String): List<String> {
        var from = 0
        val mark = name.indexOfFirst { it == '|' || it == ':' }
        if (mark in 1..5 && mark < name.length - 1) from = mark + 1
        val out = ArrayList<String>(6)
        val b = StringBuilder()
        fun end() {
            if (b.isNotEmpty()) {
                val w = b.toString().uppercase(java.util.Locale.ROOT)
                if (w !in QUALITY) out += w
                b.setLength(0)
            }
        }
        for (i in from until name.length) {
            val c = name[i]
            if (c.isLetterOrDigit() || c == '+') b.append(c) else end()
        }
        end()
        return out
    }

    private fun label(name: String, common: Set<String>): String? {
        val all = words(name)
        val own = all.filter { it !in common }.ifEmpty { all.takeLast(1) }.map(::short)
        if (own.isEmpty()) return null
        // (A number alone says little: its company's name with it.)
        if (own.size == 1 && own[0].all { it.isDigit() } && all.size > 1) {
            return short(all.first()) + " " + own[0]
        }
        return own.take(2).joinToString(" ")
    }

    /** A word that fits across a tile (each has a line of its own when they don't fit on one). */
    private fun short(w: String): String = if (w.length <= LONGEST) w else w.take(LONGEST - 1) + "."

    private const val LONGEST = 8

    /** Which of [colours] a tile saying [word] has: the same word, the same colour. */
    fun colour(word: String, colours: Int): Int = Math.floorMod(word.fold(7) { h, c -> h * 31 + c.code }, colours)
}
