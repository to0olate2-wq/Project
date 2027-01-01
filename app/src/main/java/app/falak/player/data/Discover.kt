package app.falak.player.data

import java.util.Locale

/**
 * Ways to show what a playlist has (8.34, the owner picked them from what paid apps do). The pieces
 * here need no network and no Android, so they are tested on their own (DiscoverTest).
 */

/**
 * One poster per film or series: providers list the same title several times ("EN - Dune (2021)",
 * "4K - Dune (2021)", "MULTI-SUB | Dune (2021)"). Copies share their cleaned name and year. (9.2, the owner
 * found no versions on his films) Words after the year are the copy's own ("Joker 2019 4K HDR", "Joker (2019)
 * Arabic Dubbed"), so are dubbed/subtitled marks at the end, Arabic letters and digits are written one way,
 * and a title without a year goes with the copies that have one when they all have the same year ("Dune",
 * "Dune 4K" and "Dune (2021)"; not when "Dune (1984)" is there too). The lists of everything (All films,
 * Home's rows) show one; its page offers the others as versions; a group's own list keeps its copies.
 */
object Versions {
    private val LEAD = Regex("^\\s*([A-Za-z0-9][A-Za-z0-9+/_ -]{0,14}?)\\s*[|:–—-]\\s+")
    private val TAGS = setOf(
        "MULTI", "SUB", "SUBS", "VIP", "4K", "8K", "3D", "UHD", "FHD", "HD", "SD", "HEVC", "DUB", "DUBBED", "VF", "VO", "VOST", "VOSTFR",
        "NF", "AMZ", "LAT", "ENG", "ARA", "ARB", "TUR", "HDR", "IMAX", "CAM", "TS", "WEB", "BLURAY", "NEW",
    )

    /** "MULTI-SUB | Dune (2021)", "4K-AR - Dune" → "Dune (2021)", "Dune": a provider's tags in front, gone. */
    fun withoutTags(name: String): String {
        // (8.49) The pattern only where a mark followed by a space is there at all: most names have none.
        if (!markThenSpace(name)) return name
        val m = LEAD.find(name) ?: return name
        val words = m.groupValues[1].split('-', '+', '/', '_', ' ').filter { it.isNotEmpty() }
        val tags = words.isNotEmpty() && words.all { w -> w.uppercase(Locale.ROOT) in TAGS || (w.length in 2..3 && w.all { it.isUpperCase() }) }
        return if (tags && m.range.last + 1 < name.length) name.substring(m.range.last + 1) else name
    }

    /** One of [LEAD]'s marks followed by a space (or a no-break space) somewhere in [s]. */
    internal fun markThenSpace(s: String): Boolean {
        for (i in 0 until s.length - 1) {
            val c = s[i]
            if (c == '|' || c == ':' || c == '-' || c == '–' || c == '—') {
                val d = s[i + 1]
                if (d.isWhitespace() || Character.isSpaceChar(d)) return true
            }
        }
        return false
    }

    /** A title's cleaned name and year. */
    fun title(name: String, thisYear: Int = TitleMatch.currentYear()): Pair<String, Int?> = TitleMatch.clean(withoutTags(name), thisYear)

    /**
     * (9.2) The name copies share and the year: [title], then only what comes before the year, without
     * dubbed/subtitled marks at the end, Arabic letters and digits written one way.
     */
    fun core(name: String, thisYear: Int = TitleMatch.currentYear()): Pair<String, Int?> {
        val base = withoutTags(name)
        val (clean, year) = TitleMatch.clean(base, thisYear)
        var n = TitleMatch.norm(clean)
        if (year != null) {
            // What comes after the year is this copy's own: "Joker 2019 4K HDR", "The.Matrix.1999.1080p".
            // (Most names end with their year: nothing to do, and no second cleaning.)
            val cut = beforeYear(base, year)
            if (cut != null && afterYear(base, cut, year).any(Char::isLetterOrDigit)) {
                TitleMatch.norm(TitleMatch.clean(cut, thisYear).first)
                    .takeIf { it.count(Char::isLetter) >= 2 }
                    ?.let { n = it }
            }
        }
        // (With a year, what came after it is gone already.)
        return oneWay(dropTrailing(n, marked = year == null && DUB_MARK.containsMatchIn(name))) to year
    }

    /** [name] up to its year (the one in brackets if any, else the last written), or null. */
    internal fun beforeYear(name: String, year: Int): String? {
        val y = year.toString()
        var at = maxOf(name.lastIndexOf("($y"), name.lastIndexOf("[$y"))
        if (at < 0) {
            var i = name.lastIndexOf(y)
            while (i >= 0) {
                val before = i == 0 || !name[i - 1].isDigit()
                val after = i + 4 >= name.length || !name[i + 4].isDigit()
                if (before && after) break
                i = if (i == 0) -1 else name.lastIndexOf(y, i - 1)
            }
            at = i
        }
        if (at <= 0) return null
        return name.substring(0, at)
    }

    /** What follows [year] in [name] after [beforeYear] cut it there. */
    private fun afterYear(name: String, cut: String, year: Int): String {
        val rest = name.substring(cut.length)
        val i = rest.indexOf(year.toString())
        return if (i < 0) "" else rest.substring(i + 4)
    }

    // Marks at the end of a name that say how a copy is dubbed or subtitled, and the language before them.
    private val TRAILING = setOf("dubbed", "dub", "subbed", "subtitled", "sub", "subs", "multi", "multisub",
        "مدبلج", "مدبلجه", "مترجم", "مترجمه")
    private val LANGUAGES = setOf("arabic", "english", "french", "turkish", "spanish", "german", "hindi", "عربي", "انجليزي")

    // A name that says it is dubbed or subtitled ("Inception Arabic Dubbed": the mark may be gone already).
    private val DUB_MARK = Regex("(?i)\\b(?:dub|dubbed|subbed|subtitled|multi[- ]?subs?)\\b|مدبلج|مترجم")

    /** [n] without dubbed/subtitled marks at its end, and the language before them ([marked]: the name had one). */
    internal fun dropTrailing(n: String, marked: Boolean = false): String {
        val words = n.split(' ').filter { it.isNotEmpty() }.toMutableList()
        var dropped = marked
        while (words.size > 1 && words.last() in TRAILING) { words.removeAt(words.size - 1); dropped = true }
        if (dropped && words.size > 1 && words.last() in LANGUAGES) words.removeAt(words.size - 1)
        return words.joinToString(" ")
    }

    /** Arabic letters that are written several ways (أ إ آ ا, ة ه, ى ي) and Arabic digits, one way. */
    internal fun oneWay(n: String): String {
        if (n.all { it.code < 128 }) return n
        val b = StringBuilder(n.length)
        for (c in n) {
            b.append(
                when (c) {
                    'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                    'ة' -> 'ه'
                    'ى' -> 'ي'
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    else -> c
                },
            )
        }
        return b.toString()
    }

    /** What copies of one title share, before titles without a year are joined to theirs (see [keys]). */
    private fun parts(ch: Channel, thisYear: Int): Pair<String, Int?>? {
        val tag = when {
            ch.kind == Kind.MOVIE && !ch.urlEmpty -> "m"
            ch.kind == Kind.SERIES && ch.isSeriesFolder -> "s"
            else -> return null
        }
        val (n, year) = core(ch.name, thisYear)
        if (n.length < 2) return null
        return "$tag|$n" to year
    }

    /** What copies of one title share; null for what can't have copies (live channels, episodes, short names). */
    fun key(ch: Channel, thisYear: Int = TitleMatch.currentYear()): String? =
        parts(ch, thisYear)?.let { (n, year) -> "$n|${year ?: ""}" }

    /** Each title with copies: id → its key (titles listed once aren't in it). */
    fun keys(list: List<Channel>, thisYear: Int = TitleMatch.currentYear()): Map<String, String> {
        val partsOf = arrayOfNulls<Pair<String, Int?>>(list.size)
        // The years each name is listed with: a copy without one joins them when there is only one.
        val years = HashMap<String, Any>()
        list.forEachIndexed { i, ch ->
            val p = parts(ch, thisYear) ?: return@forEachIndexed
            partsOf[i] = p
            val y = p.second ?: return@forEachIndexed
            when (val seen = years[p.first]) {
                null -> years[p.first] = y
                is Int -> if (seen != y) years[p.first] = MANY
            }
        }
        val byKey = HashMap<String, MutableList<String>>()
        val keyOf = arrayOfNulls<String>(list.size)
        list.forEachIndexed { i, ch ->
            val (n, y) = partsOf[i] ?: return@forEachIndexed
            val year = y ?: (years[n] as? Int)
            val k = "$n|${year ?: ""}"
            keyOf[i] = k
            byKey.getOrPut(k) { ArrayList(1) } += ch.id
        }
        // (8.87) Compact, and in the playlist's order (copies are listed in that order).
        val out = TitleKeys.Builder()
        list.forEachIndexed { i, ch ->
            val k = keyOf[i] ?: return@forEachIndexed
            if (byKey[k]!!.size >= 2) out.add(ch.id, k)
        }
        return out.build()
    }

    private val MANY = Any()

    /** [list] with each title once (its first copy), in the same order. */
    fun oneEach(list: List<Channel>, keys: Map<String, String>): List<Channel> {
        if (keys.isEmpty()) return list
        val seen = HashSet<String>()
        return list.filter { ch -> keys[ch.id]?.let { seen.add(it) } ?: true }
    }

    /**
     * What tells a copy apart, from the words its name has besides the title and the year
     * ("EN - Dune (2021) 4K" → "EN · 4K"), else its group; made unique among [copies].
     */
    fun labels(copies: List<Channel>, thisYear: Int = TitleMatch.currentYear()): List<String> {
        val raw = copies.map { ch ->
            val (name, year) = core(ch.name, thisYear)
            val titleWords = name.split(' ').filter { it.isNotEmpty() }.toSet()
            ch.name.split(Regex("[^\\p{L}\\p{N}+]+"))
                .filter { it.isNotEmpty() && oneWay(TitleMatch.norm(it)) !in titleWords && it != year?.toString() }
                .distinctBy { it.uppercase(Locale.ROOT) }
                .joinToString(" · ")
                .ifEmpty { ch.group.ifBlank { "Version" } }
        }
        return raw.mapIndexed { i, label ->
            if (raw.count { it == label } > 1 && copies[i].group.isNotBlank() && label != copies[i].group) "$label · ${copies[i].group}" else label
        }.mapIndexed { i, label -> if (raw.count { it == label } > 1) "$label ${i + 1}" else label }
    }
}

/**
 * Collections of films, found in their names (no internet, so Arabic names too): "Toy Story",
 * "Toy Story 2", "Toy Story 3"; "John Wick: Chapter 4"; "The Godfather Part II"; "Avengers: Endgame".
 * A collection has two films or more, at least one of them named as a sequel or a part.
 */
object Collections {
    // A sequel's mark at the end: "2", "II", "Part 2", "Chapter Three"… (after a space, ":" or "-").
    private val MARK = Regex(
        "(?i)[\\s:–—-]+(?:(?:part|chapter|episode|vol(?:ume)?\\.?|الجزء|جزء)\\s*)?" +
            "(?:\\d{1,2}|[ivx]{1,5}|one|two|three|four|five|six|seven|eight|nine|ten|الأول|الثاني|الثالث|الرابع|الخامس)\\s*$",
    )

    private val SUBTITLE_DASH = Regex("\\s[-–—]\\s")

    /** "John Wick: Chapter 3 - Parabellum" → ("John Wick", true); "Heat" → ("Heat", false). */
    fun stem(title: String): Pair<String, Boolean> {
        var s = title.trim()
        var marked = false
        // A subtitle after " - ". (8.87) Both patterns only where they can match: run on every film, they left
        // 100,000+ native matchers to clean up on a big playlist (same answers, `CollectionsTest`).
        val dash = if (s.indexOf('-') >= 0 || s.indexOf('–') >= 0 || s.indexOf('—') >= 0) SUBTITLE_DASH.find(s) else null
        if (dash != null && dash.range.first >= 3) {
            s = s.substring(0, dash.range.first).trim()
            marked = true
        }
        (if (mayEndWithMark(s)) MARK.find(s) else null)?.let { m ->
            val left = s.substring(0, m.range.first).trim()
            if (TitleMatch.norm(left).length >= 3) {
                s = left
                marked = true
            }
        }
        // A subtitle after ":" ("Avengers: Endgame"): kept apart only when what's before it is a name of its own.
        val colon = s.indexOf(':')
        if (colon > 0) {
            val left = s.substring(0, colon).trim()
            if (TitleMatch.norm(left).replace(" ", "").length >= 4) {
                s = left
                marked = true
            }
        }
        return s.trim().trimEnd(':', '-', '–', '—', ',').trim() to marked
    }

    private val MARK_WORDS = setOf(
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "الأول", "الثاني", "الثالث", "الرابع", "الخامس",
    )

    /** Whether [s] can end with a sequel's [MARK] (never false when it does): a digit, i/v/x or one of the words last. */
    internal fun mayEndWithMark(s: String): Boolean {
        var end = s.length
        while (end > 0 && s[end - 1].isWhitespace()) end--
        if (end == 0) return false
        if (s[end - 1].isDigit()) return true
        var start = end
        while (start > 0 && s[start - 1].isLetter()) start--
        if (start == end) return false
        // (Ends with, not equals: "Partii" and "Chapterone" are marks too, the word glued to "part"/"chapter".)
        val w = s.substring(start, end).lowercase(Locale.ROOT)
        val last = w.last()
        return last == 'i' || last == 'v' || last == 'x' || MARK_WORDS.any { w.endsWith(it) }
    }

    class Collection(val name: String, val films: List<Channel>)

    /**
     * The collections in [movies] (each title once: pass the list after [Versions.oneEach]), the
     * biggest first; their films oldest first.
     */
    fun find(movies: List<Channel>, thisYear: Int = TitleMatch.currentYear()): List<Collection> {
        class Film(val ch: Channel, val title: String, val year: Int?, val marked: Boolean)
        val byStem = LinkedHashMap<String, MutableList<Film>>()
        for (ch in movies) {
            if (ch.kind != Kind.MOVIE) continue
            val (title, year) = Versions.title(ch.name, thisYear)
            val (stem, marked) = stem(title)
            val key = TitleMatch.norm(stem)
            if (key.replace(" ", "").length < 3) continue
            byStem.getOrPut(key) { ArrayList(2) } += Film(ch, title, year, marked)
        }
        val out = ArrayList<Collection>()
        for (films in byStem.values) {
            val distinct = films.distinctBy { TitleMatch.norm(it.title) + "|" + (it.year ?: "") }
            if (distinct.size < 2 || distinct.none { it.marked }) continue
            val sorted = distinct.sortedWith(compareBy<Film>({ it.year ?: Int.MAX_VALUE }, { sequelNumber(it.title) }, { it.title.length }))
            out += Collection(commonName(sorted.map { it.title }), sorted.map { it.ch })
        }
        return out.sortedWith(compareByDescending<Collection> { it.films.size }.thenBy { it.name })
    }

    /** The words the films' names start with ("Mission: Impossible" for the Mission: Impossible films). */
    internal fun commonName(titles: List<String>): String {
        val split = titles.map { it.split(' ').filter { w -> w.isNotEmpty() } }
        val first = split.first()
        var n = 0
        while (n < first.size && split.all { it.size > n && TitleMatch.norm(it[n]) == TitleMatch.norm(first[n]) }) n++
        val name = first.take(n).joinToString(" ").trimEnd(':', '-', '–', '—', ',', ' ')
        return name.ifBlank { stem(titles.first()).first }
    }

    private fun sequelNumber(title: String): Int {
        val m = Regex("(?i)(\\d{1,2}|\\b[ivx]{1,5})\\s*$").find(title.trim())?.value?.trim()?.lowercase(Locale.ROOT) ?: return 1
        return m.toIntOrNull() ?: ROMAN[m] ?: 1
    }

    private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10)
}

/**
 * The sports hub (8.34): matches and races on now and later today, found in the TV guide of the
 * sports channels ("Real Madrid v Barcelona", "Formula 1: Abu Dhabi Grand Prix", "LIVE: …"). The
 * same match on several channels is one, with all of them. Only as good as the provider's guide.
 */
object Sports {
    private val SPORTS = Regex(
        "(?i)(sport|bein|\\bssc\\b|espn|dazn|eurosport|arena|supersport|setanta|premier|laliga|la liga|bundesliga|serie a|ligue 1|" +
            "champions|football|soccer|futbol|fútbol|\\bnba\\b|\\bnfl\\b|\\bnhl\\b|\\bmlb\\b|\\bufc\\b|\\bwwe\\b|boxing|\\bf1\\b|formula|motogp|" +
            "tennis|golf|cricket|rugby|racing|رياض|كورة|كرة|ملاعب|الدوري)",
    )
    private val VERSUS = Regex("(?i)\\S\\s+(?:v|vs\\.?|x|×|ضد)\\s+\\S")
    private val EVENT = Regex("(?i)(grand prix|\\bgp\\b|\\bufc\\s?\\d|fight night|\\bfinal\\b|derby|cl[aá]sico|qualifying|\\brace\\b|نهائي|ديربي|كلاسيكو)")
    private val LIVE = Regex("(?i)^\\s*(?:live|en vivo|en direct|مباشر|\\(l\\)|\\[live\\])(?:\\s|:|-|$)")
    private val NOT_LIVE = Regex(
        "(?i)(highlight|replay|review|preview|magazine|classic|rewind|best of|\\bgoals\\b|countdown|build-?up|\\btalk|\\bnews\\b|studio|" +
            "documentary|ملخص|إعادة|اعادة|استوديو|تحليل)",
    )
    // (Followed by something that isn't a letter: "Liverpool v Everton" lost its "Live" until 11.7.)
    private val LIVE_WORD = Regex("(?i)^\\s*(?:live|en vivo|en direct|مباشر|\\(l\\)|\\[live\\])(?!\\p{L})\\s*[:\\-–|]?\\s*")

    fun isSportsChannel(ch: Channel): Boolean = SPORTS.containsMatchIn(ch.group) || SPORTS.containsMatchIn(ch.name)

    /** A programme that is a match or a race, not talk about one. */
    fun isMatch(title: String): Boolean {
        val t = title.trim()
        if (t.length < 5 || t.length > 120 || NOT_LIVE.containsMatchIn(t)) return false
        return VERSUS.containsMatchIn(t) || EVENT.containsMatchIn(t) || LIVE.containsMatchIn(t)
    }

    /** No word in it says it's talk about a match, a repeat or a summary (12.5, for the names of channels). */
    fun mayBeLive(text: String): Boolean = text.length in 5..120 && !NOT_LIVE.containsMatchIn(text)

    /** The name to show ("LIVE: Arsenal v Chelsea" → "Arsenal v Chelsea"). */
    fun display(title: String): String = LIVE_WORD.replace(title.trim(), "").trim().ifEmpty { title.trim() }

    /**
     * [channels]: every one showing it, the clearest picture first (11.7); [program]: the first one's.
     * [read]: what its name says (teams, competition, sport). [again]: it was on earlier too (a repeat).
     */
    class Match(
        val title: String,
        val start: Long,
        val stop: Long,
        val channels: List<Channel>,
        val program: Program,
        private val programs: List<Program> = emptyList(),
        val read: MatchWords.Reading? = null,
        val again: Boolean = false,
        /**
         * (12.5) Read from a channel's name, which doesn't say whose time it is (or gives none): the time as it is written there
         * ("" for none). [start] means nothing then. Null: its times are known.
         */
        val written: String? = null,
        /** (12.5) No guide has it: only channels' names do. */
        val fromName: Boolean = false,
        /** (12.5) The rest of that name ("PPV 03"), to tell which channel it is without the match's name again. */
        val beside: String = "",
    ) {
        /** On now. One whose time isn't known can always be opened, so it counts ([written] tells them apart). */
        fun live(now: Long) = now in start until stop

        /** The match as [ch]'s own guide has it (its times can differ by some minutes from another's). */
        fun on(ch: Channel): Program = programs.getOrNull(channels.indexOfFirst { it.id == ch.id }) ?: program

        val key: String get() = if (written != null) "$title|name" else "$title|$start"
    }

    private val SHARP = listOf(
        Regex("(?i)\\b(4k|uhd|2160p?|3840p?)\\b") to 4,
        Regex("(?i)\\b(fhd|1080p?)\\b") to 3,
        Regex("(?i)\\b(sd|360p?|480p?|576p?|low)\\b") to 0,
        Regex("(?i)\\b(hd|720p?)\\b") to 2,
    )

    /** How clear a channel says it is: 4K 4, FHD 3, HD 2, nothing said 1, SD 0. */
    fun clearness(ch: Channel): Int {
        val words = ch.name + " " + ch.tidyQuality.orEmpty()
        return SHARP.firstOrNull { it.first.containsMatchIn(words) }?.second ?: SHARP.firstOrNull { it.first.containsMatchIn(ch.group) }?.second ?: 1
    }

    /** The same match on two channels: they start it within this of each other (one shows the build-up). */
    private const val SAME_START_MS = 40 * 60_000L
    private const val REPEAT_WITHIN_MS = 18 * 3_600_000L

    /**
     * What each programme's name was found to be: its match's name, "" when it is none; and whether a channel's name is a sports
     * channel's. Kept while the app runs: the guide is gone through again every few minutes, and the patterns are slow on a TV box.
     */
    private val matchNames = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val channelNames = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    private fun matchName(title: String): String {
        matchNames[title]?.let { return it }
        val name = if (isMatch(title)) MatchWords.name(title) else ""
        if (matchNames.size > 20_000) matchNames.clear()
        matchNames[title] = name
        return name
    }

    private fun named(name: String): Boolean {
        channelNames[name]?.let { return it }
        val yes = SPORTS.containsMatchIn(name)
        if (channelNames.size > 20_000) channelNames.clear()
        channelNames[name] = yes
        return yes
    }

    /** Groups of channels named after what they show. */
    private val EVENTS = Regex("(?i)(\\bppv\\b|\\bevents?\\b|\\bmatch(?:es|day)?\\b|\\bfixtures?\\b|مباريات|مباراة|أحداث|احداث)")
    private val eventGroups = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * On now, then the next [aheadMs] (18 hours), soonest first; [limit] at most. (12.5) [listAt]: when the channels' names were
     * read from the provider; with it, matches written in the names of channels are found too ([EventNames]). [untimed]: also those
     * whose time isn't known, at the end.
     */
    fun find(
        live: List<Channel>, epg: Map<String, List<Program>>, now: Long, aheadMs: Long = 18 * 3_600_000L, limit: Int = 60,
        listAt: Long = 0L, untimed: Boolean = false,
    ): List<Match> {
        if (epg.isEmpty() && listAt <= 0) return emptyList()
        class On(val ch: Channel, val p: Program)
        class Found(val read: MatchWords.Reading, val on: ArrayList<On>)
        val byName = LinkedHashMap<String, ArrayList<Found>>()
        val sportsChannels = HashMap<String, Boolean>()
        // When each was first on, over or not: the ones that come round again are repeats.
        val first = HashMap<String, Long>()
        val until = now + aheadMs
        // (12.5) Channels whose name is a match.
        val named = ArrayList<Pair<Channel, EventNames.Event>>()
        for (ch in live) {
            if (ch.kind != Kind.LIVE) continue
            // (The guide first: a channel without one needs no looking at its name.)
            val progs = epg[ch.epgKey]
            if (listAt > 0) event(ch, sportsChannels)?.let { named += ch to it }
            if (progs == null) continue
            if (!sportsChannels.getOrPut(ch.group) { SPORTS.containsMatchIn(ch.group) } && !named(ch.name)) continue
            for (p in progs) {
                if (p.start > until) break
                val name = matchName(p.title)
                if (name.isEmpty()) continue
                val over = p.stop <= now
                first[name] = minOf(first[name] ?: Long.MAX_VALUE, p.start)
                if (over) continue
                val same = byName.getOrPut(name) { ArrayList(1) }
                val there = same.firstOrNull { f -> kotlin.math.abs(f.on.first().p.start - p.start) <= SAME_START_MS }
                if (there != null) there.on += On(ch, p) else {
                    same += Found(MatchWords.read(p.title, p.desc, ch.name + " " + ch.group), arrayListOf(On(ch, p)))
                }
            }
        }
        // (12.5) Those join the guide's: the same match, or one of its own.
        val loose = LinkedHashMap<String, ArrayList<Pair<Channel, EventNames.Event>>>()
        val fromNames = HashMap<Found, String>()
        if (named.isNotEmpty()) {
            val ids = named.map { MatchWords.name(it.second.title) }
            // Whose time the names give, learned from the matches the guide has too.
            val shift = EventNames.offset(
                named.indices.mapNotNull { i ->
                    val inGuide = byName[ids[i]]?.singleOrNull() ?: return@mapNotNull null
                    named[i].second.gap(inGuide.on.first().p.start)?.let { ids[i] to it }
                }.distinctBy { it.first }.map { it.second },
            )
            for (i in named.indices) {
                val (ch, e) = named[i]
                val name = ids[i]
                val there = byName[name]
                val start = e.start(listAt, shift)
                // (In the guide with its time: that one holds.)
                val same = there?.let { l -> if (start == null) l.singleOrNull() else l.minByOrNull { kotlin.math.abs(it.on.first().p.start - start) }?.takeIf { kotlin.math.abs(it.on.first().p.start - start) <= 90 * 60_000L } }
                if (same != null) {
                    if (same.on.none { it.ch.id == ch.id }) same.on += On(ch, same.on.first().p)
                    continue
                }
                val read = MatchWords.read(e.title, e.rest, ch.name + " " + ch.group)
                if (start != null) {
                    val stop = start + (e.lengthMs.takeIf { it in 30 * 60_000L..12 * 3_600_000L } ?: EventNames.length(read.kind))
                    if (stop <= now || start > until) continue
                    val f = Found(read, arrayListOf(On(ch, Program(start, stop, e.title, ""))))
                    fromNames[f] = e.rest
                    byName.getOrPut(name) { ArrayList(1) } += f
                } else if (untimed && now - listAt < EventNames.DAY) {
                    // A date that isn't today (or the day beside it, whose clock it is isn't known): not now.
                    if (e.day >= 0 && kotlin.math.abs(e.day + 12 * 3_600_000L - now) > 36 * 3_600_000L) continue
                    loose.getOrPut(name) { ArrayList(1) } += ch to e
                }
            }
        }
        val out = ArrayList<Match>()
        for ((name, list) in byName) for (f in list) {
            val on = f.on.distinctBy { it.ch.id }
                // (On now: a channel that starts it later isn't the first one to open.)
                .sortedWith(compareByDescending<On> { now in it.p.start until it.p.stop }.thenByDescending { clearness(it.ch) })
            val start = on.minOf { it.p.start }
            // (What another channel's guide says more: the competition, the sport.)
            val read = if (f.read.league.isNotEmpty() && f.read.sport.isNotEmpty()) f.read else {
                f.on.asSequence().distinctBy { it.p.title + "|" + it.p.desc }.take(6)
                    .map { MatchWords.read(it.p.title, it.p.desc, it.ch.name + " " + it.ch.group) }
                    .maxByOrNull { (if (it.sport.isNotEmpty()) 2 else 0) + (if (it.league.isNotEmpty()) 1 else 0) } ?: f.read
            }
            // (A race's sessions share a name over a weekend, and two sides can meet again the next day: a repeat is a match
            // between two sides that was on earlier the same day and isn't called live.)
            val since = start - (first[name] ?: start)
            val again = read.teams != null && since > SAME_START_MS && since < REPEAT_WITHIN_MS && f.on.none { LIVE.containsMatchIn(it.p.title) }
            out += Match(read.title, start, on.maxOf { it.p.stop }, on.map { it.ch }, on.first().p, on.map { it.p }, read, again, fromName = f in fromNames, beside = fromNames[f].orEmpty())
        }
        val timed = out.sortedWith(compareBy<Match>({ !it.live(now) }, { it.start }, { it.title })).take(limit)
        if (loose.isEmpty()) return timed
        return timed + loose.values.map { l ->
            val (ch, e) = l.first()
            val p = Program(now, Long.MAX_VALUE, e.title, "")
            Match(
                e.title, 0L, Long.MAX_VALUE, l.map { it.first }.distinctBy { it.id }.sortedByDescending { clearness(it) }, p, emptyList(),
                MatchWords.read(e.title, e.rest, ch.name + " " + ch.group), written = e.written, fromName = true, beside = e.rest,
            )
        }.sortedWith(compareBy({ it.written!!.isEmpty() }, { it.written!!.padStart(12) }, { it.title })).take(limit)
    }

    /** The match [ch] is named after, when it is a channel for sports or events and not one of films. */
    private fun event(ch: Channel, sportsGroups: HashMap<String, Boolean>): EventNames.Event? {
        val e = EventNames.read(ch.name) ?: return null
        val sports = sportsGroups.getOrPut(ch.group) { SPORTS.containsMatchIn(ch.group) } || named(ch.name)
        val events = eventGroups.getOrPut(ch.group) { EVENTS.containsMatchIn(ch.group) } || EVENTS.containsMatchIn(ch.name)
        if (!sports && !events && (e.clock < 0 || !e.sure)) return null
        return e.takeUnless { FilmsOnNow.isFilmChannel(ch) }
    }
}

/**
 * Films on now (8.44; the owner picked "Films" of "On now by type"): live channels showing a film at
 * this moment. A film = the guide says so (its <category>, see [Program.film]) or the channel is a film
 * channel by its group or name ("UK | Movies", "Cinema 1", "أفلام"), when the guide gives no types.
 */
object FilmsOnNow {
    private val CATEGORY = Regex("(?i)\\b(movies?|films?|feature film|spielfilm|pel[ií]culas?|filmes?|cin[eé]ma)\\b|فيلم|أفلام|افلام|سينما")
    private val CHANNEL = Regex("(?i)(movies?|\\bfilms?|film\\d|\\bcin[eé]ma|cinemax|\\bkino|pel[ií]culas|filmes|فيلم|أفلام|افلام|سينما)")
    /** Not a film even on a film channel: trailers, promos, the shop. */
    private val NOT_FILM = Regex(
        "(?i)(trailer|making of|behind the scenes|coming soon|coming up|promo|teleshopping|infomercial|\\bclosedown\\b|" +
            "off air|إعلان|اعلان|برومو)",
    )

    /** Less than this left: nearly over, not worth starting. */
    const val MIN_LEFT_MS = 10 * 60_000L

    fun isFilmCategory(text: String): Boolean = CATEGORY.containsMatchIn(text)

    fun isFilmChannel(ch: Channel): Boolean = CHANNEL.containsMatchIn(ch.group) || CHANNEL.containsMatchIn(ch.name)

    /** On now, the most left to watch first; the same film on several channels is one card. */
    fun find(live: List<Channel>, epg: Map<String, List<Program>>, now: Long, limit: Int = 30): List<Sports.Match> {
        if (epg.isEmpty()) return emptyList()
        val byTitle = LinkedHashMap<String, MutableList<Pair<Channel, Program>>>()
        for (ch in live) {
            if (ch.kind != Kind.LIVE) continue
            val p = Epg.current(epg[ch.epgKey], now) ?: continue
            if (!p.film && !isFilmChannel(ch)) continue
            val title = p.title.trim()
            if (title.length < 2 || p.stop - now < MIN_LEFT_MS || NOT_FILM.containsMatchIn(title)) continue
            byTitle.getOrPut(TitleMatch.norm(title).ifEmpty { title.lowercase(Locale.ROOT) }) { ArrayList(2) } += ch to p
        }
        return byTitle.values.map { l ->
            val first = l.first().second
            Sports.Match(first.title.trim(), l.minOf { it.second.start }, l.maxOf { it.second.stop }, l.map { it.first }.distinctBy { it.id }, first)
        }.sortedWith(compareByDescending<Sports.Match> { it.stop }.thenBy { it.title }).take(limit)
    }
}
