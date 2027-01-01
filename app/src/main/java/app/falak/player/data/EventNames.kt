package app.falak.player.data

import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Matches written in a channel's own name (12.5): "PPV 03: Arsenal vs Chelsea @ 20:00 UK", "NBA 05 | Lakers @ Celtics 7:30 PM ET",
 * "ESPN+ 12 | Milan v Inter (2027-01-02 19:45:00)". Providers rename such channels for each event and give them no guide, so the
 * Sports page never saw them. No network and no Android here (EventNamesTest).
 *
 * **A time is only used when it is certain whose time it is:** the name says it (UK, ET, GMT+3…), or the same names agree with the
 * guide ([offset]). Otherwise the match is shown with the time as the channel writes it ([Event.written]), never worked out.
 */
object EventNames {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR

    /**
     * [title]: "Arsenal v Chelsea". [rest]: the other words of the name. [clock]: minutes after midnight as written, -1 when no
     * time is; [vague]: a "8:00" that may be the morning's or the evening's. [day]: the date written, as its midnight in UTC, -1 when none is. [weekday]: Calendar's number, 0 when none.
     * [zone]: whose time it is, when the name says it. [sure]: "v" or "@" stands between the two sides, not only a dash.
     */
    class Event(
        val title: String,
        val rest: String,
        val sure: Boolean,
        val clock: Int,
        val vague: Boolean,
        val day: Long,
        val weekday: Int,
        val zone: TimeZone?,
        val lengthMs: Long,
        /** "20:00", "Sat 20:00", "2 Jan 20:00": what to show when it isn't known whose time it is. */
        val written: String,
    ) {
        /**
         * When it starts; null when that isn't certain. [shift]: what to add to the clock of these names to have the real time, for
         * one that doesn't say whose it is ([offset]). [listAt]: when the names were read. With no date written, the one time of
         * that clock near [listAt]: from 4 hours before to 14 after; further away it may as well be yesterday's.
         */
        fun start(listAt: Long, shift: Long?): Long? {
            if (clock < 0 || vague || (zone == null && shift == null)) return null
            fun real(wall: Long): Long = zone?.let { z -> wall - z.getOffset(wall - z.getOffset(wall)) } ?: (wall + shift!!)
            if (day >= 0) return real(day + clock * MINUTE)
            val today = Math.floorDiv(listAt, DAY) * DAY
            return if (weekday > 0) {
                (-1..7).map { today + it * DAY }.filter { weekdayOf(it) == weekday }.map { real(it + clock * MINUTE) }.firstOrNull { it > listAt - 12 * HOUR }
            } else {
                (-1..1).map { real(today + it * DAY + clock * MINUTE) }.firstOrNull { it > listAt - 4 * HOUR && it <= listAt + 14 * HOUR }
            }
        }

        /** What its clock lacks to be [real], the start the guide gives it; null when it can't be said. */
        fun gap(real: Long): Long? {
            if (clock < 0 || vague || zone != null) return null
            if (day >= 0) return (real - day - clock * MINUTE).takeIf { it in -15 * HOUR..15 * HOUR }
            val d = Math.floorMod(real - clock * MINUTE, DAY)
            return if (d > DAY / 2) d - DAY else d
        }
    }

    private fun weekdayOf(utcMidnight: Long): Int = Math.floorMod(utcMidnight / DAY + 4, 7L).toInt() + 1

    private val AGAINST = Regex("(?i)(?<=\\S)\\s+(?:v|vs\\.?|ضد)\\s+(?=\\S)")
    private val CROSS = Regex("(?i)(?<=\\S)\\s+[x×]\\s+(?=\\S)")
    private val AT = Regex("(?<=\\p{L}|\\p{L}[.)]|\\d)\\s+@\\s+(?=\\p{L}{2}|76)")
    private val DASH = Regex("\\s+[-–—]\\s+")

    private val ISO = Regex("(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})(?:[\\sT,]+(\\d{1,2}):(\\d{2})(?::\\d{2})?)?")
    private val CLOCK = Regex("(?i)(?<![\\d:.])(\\d{1,2})(?:[:h](\\d{2})(?::\\d{2})?\\s*([ap])?\\.?(?:m\\b\\.?)?|\\.(\\d{2})\\s*([ap])\\.?m\\b\\.?|\\s*([ap])\\.?m\\b\\.?)(?![\\d:])")
    private val KL = Regex("(?i)\\bkl\\.?\\s*(\\d{1,2})[.:](\\d{2})\\b")
    private val OFFSET = Regex("(?i)^[\\s(\\[]*(?:GMT|UTC)\\s*([+-])\\s*(\\d{1,2})(?::?(\\d{2}))?")
    private val ZONE = Regex(
        "^[\\s(\\[]*(?:بتوقيت\\s+)?(ET|EST|EDT|CT|CST|CDT|MT|MST|MDT|PT|PST|PDT|UK|BST|GMT|UTC|CET|CEST|EET|EEST|KSA|UAE|GST|TRT|AEST|AEDT|BRT|" +
            "(?i:Mecca|Makkah|Cairo|Dubai|London|UK Time|السعودية|مكة|القاهرة))(?![\\p{L}\\p{N}])",
    )
    private val ZONES = mapOf(
        "ET" to "America/New_York", "EST" to "America/New_York", "EDT" to "America/New_York",
        "CT" to "America/Chicago", "CST" to "America/Chicago", "CDT" to "America/Chicago",
        "MT" to "America/Denver", "MST" to "America/Denver", "MDT" to "America/Denver",
        "PT" to "America/Los_Angeles", "PST" to "America/Los_Angeles", "PDT" to "America/Los_Angeles",
        "UK" to "Europe/London", "UK TIME" to "Europe/London", "LONDON" to "Europe/London", "BST" to "Europe/London",
        "GMT" to "UTC", "UTC" to "UTC",
        "CET" to "Europe/Paris", "CEST" to "Europe/Paris", "EET" to "Europe/Athens", "EEST" to "Europe/Athens",
        "KSA" to "Asia/Riyadh", "MECCA" to "Asia/Riyadh", "MAKKAH" to "Asia/Riyadh", "السعودية" to "Asia/Riyadh", "مكة" to "Asia/Riyadh",
        "CAIRO" to "Africa/Cairo", "القاهرة" to "Africa/Cairo", "UAE" to "Asia/Dubai", "GST" to "Asia/Dubai", "DUBAI" to "Asia/Dubai",
        "TRT" to "Europe/Istanbul", "AEST" to "Australia/Sydney", "AEDT" to "Australia/Sydney", "BRT" to "America/Sao_Paulo",
    )

    private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val MONTH_NAMES = MONTHS.split('|')
    private val DAY_MONTH = Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?[\\s-]+($MONTHS)[a-z]*\\b\\.?(?:[\\s,-]+(20\\d{2})\\b)?")
    private val MONTH_DAY = Regex("(?i)\\b($MONTHS)[a-z]*\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?!:)(?:[\\s,]+(20\\d{2})\\b)?")
    private val NUMERIC = Regex("(?<![\\d/.:])(\\d{1,2})([/.])(\\d{1,2})(?:\\2(20\\d{2}|\\d{2}))?(?![\\d/:])")
    private val WEEKDAY = Regex("(?i)\\b(sun|mon|tue|tues|wed|thu|thur|thurs|fri|sat)(?:day|nesday|rsday|urday|sday)?\\b\\.?")
    private val WEEKDAYS = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

    private val WORDS = Regex(
        "(?i)\\b(?:start|stop|end|kick-?off|ko)\\s*:?(?=\\s|$)|[\\[(]\\s*[\\])]|(?<=\\s)#\\d{1,2}(?=\\s+\\p{L})|" +
            "(?<!\\p{L})(?:مباراة|الساعة|بتوقيت)(?!\\p{L})",
    )
    private val NUMBERED = Regex("^.{0,24}?(?<![\\p{L}\\p{N}])#?\\d{1,3}\\s*[:.)-]?\\s+(?=.*\\p{L}{2})")
    private val EDGE = charArrayOf(' ', '-', '–', '—', '|', ':', ',', '.', '/', '@', '(', ')', '[', ']', '·', '•', '#', '،', '~', '*')

    /** Words of channels that never stop: a film or a show, not a match tonight. */
    private val ALWAYS = Regex("24\\s*[/\\\\]\\s*7")

    private val memo = ConcurrentHashMap<String, Any>()
    private val NONE = Any()

    /** [name] may have a match in it (no patterns: every channel without a guide comes through here). */
    fun mayBe(name: String): Boolean {
        if (name.length < 7) return false
        var dash = false
        var time = false
        for (i in 1 until name.length - 1) {
            when (val c = name[i]) {
                'v', 'V' -> if (name[i - 1] == ' ' && (name[i + 1] == ' ' || name[i + 1] == 's' || name[i + 1] == 'S')) return true
                'x', 'X', '×', '@' -> if (name[i - 1] == ' ' && name[i + 1] == ' ') return true
                'ض' -> if (name[i + 1] == 'د') return true
                '-', '–', '—' -> if (name[i - 1] == ' ' && name[i + 1] == ' ') dash = true
                ':', 'h' -> if (name[i - 1].isDigit() && name[i + 1].isDigit()) time = true
                else -> if ((c == 'p' || c == 'P' || c == 'a' || c == 'A') && (name[i + 1] == 'm' || name[i + 1] == 'M')) time = true
            }
        }
        return dash && time
    }

    /** Cleaned names (Tidy) to what the provider wrote: cleaning takes away the "|" and ":" that part an event's name. */
    private val written = ConcurrentHashMap<String, String>()

    /** Tidy shows [raw] as [display]. */
    fun cleaned(display: String, raw: String) {
        if (!mayBe(raw)) return
        if (written.size > 10_000) written.clear()
        written[display] = raw
    }

    /** What a channel shown as [shown] says; null when it isn't one side against another. Kept while the app runs (the names are gone through often). */
    fun read(shown: String): Event? {
        val name = written[shown] ?: shown
        if (!mayBe(name)) return null
        memo[name]?.let { return it as? Event }
        val e = runCatching { find(name) }.getOrNull()
        if (memo.size > 10_000) memo.clear()
        memo[name] = e ?: NONE
        return e
    }

    private fun find(raw: String): Event? {
        if (ALWAYS.containsMatchIn(raw)) return null
        val s = StringBuilder(KL.replace(latinDigits(raw), " $1:$2 "))
        var clock = -1
        var vague = false
        var day = -1L
        var zone: TimeZone? = null
        var length = 0L
        fun blank(r: IntRange) { for (i in r) s.setCharAt(i, ' ') }
        /** The zone written right after a time. */
        fun zoneAt(from: Int) {
            val rest = s.substring(from.coerceAtMost(s.length))
            val off = OFFSET.find(rest)
            if (off != null) {
                zone = TimeZone.getTimeZone("GMT" + off.groupValues[1] + off.groupValues[2].padStart(2, '0') + ":" + off.groupValues[3].ifEmpty { "00" })
                blank(from + off.range.first..from + off.range.last)
                return
            }
            val m = ZONE.find(rest) ?: return
            zone = ZONES[m.groupValues[1].uppercase(java.util.Locale.ROOT)]?.let(TimeZone::getTimeZone)
            blank(from + m.range.first..from + m.range.last)
        }

        // "2027-01-02 19:45:00", and a second one: its end.
        val iso = ISO.findAll(s).toList()
        for ((i, m) in iso.withIndex()) {
            val at = date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) ?: continue
            val minutes = m.groupValues[4].toIntOrNull()?.takeIf { it < 24 }?.let { it * 60 + m.groupValues[5].toInt() } ?: -1
            if (i == 0) {
                day = at
                clock = minutes
            } else if (clock >= 0 && minutes >= 0) {
                length = (at - day) + (minutes - clock) * MINUTE
            }
        }
        for (m in iso) blank(m.range)
        iso.firstOrNull()?.let { if (clock >= 0) zoneAt(it.range.last + 1) }

        if (clock < 0) {
            val m = CLOCK.find(s)
            if (m != null) {
                val g = m.groupValues
                var hour = g[1].toInt()
                val minute = (g[2].ifEmpty { g[4] }).toIntOrNull() ?: 0
                val half = (g[3] + g[5] + g[6]).lowercase()
                if (half.isNotEmpty() && hour in 1..12) hour = hour % 12 + if (half == "p") 12 else 0
                if (hour < 24 && minute < 60) {
                    clock = hour * 60 + minute
                    vague = half.isEmpty() && hour in 1..11 && !g[1].startsWith("0")
                    blank(m.range)
                    zoneAt(m.range.last + 1)
                    // ("7 PM ET / 4 PM PT": the same moment said again.)
                    while (true) {
                        val more = CLOCK.find(s) ?: break
                        blank(more.range)
                        val z = zone
                        zoneAt(more.range.last + 1)
                        if (z != null) zone = z
                    }
                }
            }
        }
        var weekday = 0
        if (day < 0) {
            val dm = DAY_MONTH.find(s)
            val md = if (dm == null) MONTH_DAY.find(s) else null
            val n = if (dm == null && md == null) NUMERIC.find(s) else null
            when {
                dm != null -> date(dm.groupValues[3], MONTH_NAMES.indexOf(dm.groupValues[2].lowercase()) + 1, dm.groupValues[1].toInt())?.let { day = it; blank(dm.range) }
                md != null -> date(md.groupValues[3], MONTH_NAMES.indexOf(md.groupValues[1].lowercase()) + 1, md.groupValues[2].toInt())?.let { day = it; blank(md.range) }
                n != null && clock >= 0 -> numeric(n)?.let { day = it; blank(n.range) }
            }
        }
        // (Beside a time or a date: "Sheffield Wednesday v Leeds" has no weekday.)
        if (clock >= 0 || day >= 0) {
            WEEKDAY.findAll(s).lastOrNull { m -> !partOfName(s, m.range) }?.let { m ->
                if (day < 0) weekday = WEEKDAYS.indexOf(m.groupValues[1].lowercase().take(3)) + 1
                blank(m.range)
            }
        }
        val rest = WORDS.replace(s, " ").replace(Regex("\\s+"), " ").trim(*EDGE)
        if (!Sports.mayBeLive(rest)) return null
        val cut = AGAINST.find(rest) ?: AT.find(rest) ?: (if (clock >= 0) CROSS.find(rest) else null)
        val sure = cut != null && cut.value.trim().lowercase() !in listOf("x", "×")
        val before: String
        val after: String
        if (cut != null) {
            before = rest.substring(0, cut.range.first)
            after = rest.substring(cut.range.last + 1)
        } else {
            // "PSG - Lyon 20h45": with a time only, and only two sides once what's before a ":" or "|" is gone.
            if (clock < 0) return null
            val last = rest.split('|', ':').last()
            val sides = last.trim(*EDGE).split(DASH)
            if (sides.size != 2) return null
            before = rest.dropLast(last.length) + sides[0]
            after = sides[1]
        }
        val head = before.split(Regex("\\s+[-–—|]\\s+|\\s*[|:]\\s*|\\s*،\\s*"))
        var home = head.last().trim(*EDGE)
        // "PPV 03 Arsenal": the channel's own number (not "Schalke 04" nor "1860 Munich" alone).
        NUMBERED.find(home)?.let { m -> home.substring(m.range.last + 1).trim(*EDGE).takeIf { it.length >= 2 }?.let { if (m.value.any(Char::isLetter)) home = it } }
        home = Sports.display(home).trim(*EDGE)
        val tail = after.split(Regex("\\s+[-–—|]\\s+|\\s*[|(\\[]\\s*|\\s*:\\s+|,\\s+|\\s*،\\s*|\\s+//"))
        val away = QUALITY.replace(tail.first(), "").trim(*EDGE)
        home = QUALITY.replace(home, "").trim(*EDGE)
        if (!side(home) || !side(away) || (cut == null && (NO_SIDE.containsMatchIn(home) || NO_SIDE.containsMatchIn(away)))) return null
        val arabic = home.first() in '\u0600'..'\u06FF'
        val words = (head.dropLast(1) + tail.drop(1)).joinToString(" ").trim()
        return Event("$home ${if (arabic) "ضد" else "v"} $away", words, sure, clock, vague, day, weekday, zone, length, said(clock, day, weekday))
    }

    private val QUALITY = Regex("(?i)(?:\\s+|^)(?:4k|uhd|fhd|hd|sd|hevc|h\\.?26[45]|1080[pi]?|720p|50\\s?fps|60\\s?fps|raw|live)\\s*$")

    /** With only a dash between them ("World Cup - Final 20:00"): these are no sides. */
    private val NO_SIDE = Regex(
        "(?i)\\b(?:finals?|semi|quarter|qualifying|practice|race|sprint|info|news|round|stage|matchday|day|week|card|prelims|show|cup|league|liga|ligue|" +
            "serie|bundesliga|formula|grand prix|gp|tour|open|session|event|ppv|channel|sports?)\\b",
    )

    private fun side(name: String): Boolean = name.length in 2..40 && name.count(Char::isLetter) >= 2 && !name.equals("tba", true)

    /** A weekday that belongs to a side's name ("Sheffield Wednesday"): a word right before it and "v" or the end right after. */
    private fun partOfName(s: CharSequence, r: IntRange): Boolean {
        val word = s.substring(r)
        return word.equals("wednesday", true) && s.substring(0, r.first).trimEnd().endsWith("sheffield", true)
    }

    private fun latinDigits(s: String): String {
        if (s.none { it in '٠'..'٩' }) return s
        return buildString(s.length) { for (c in s) append(if (c in '٠'..'٩') '0' + (c - '٠') else c) }
    }

    /** [year] "" = the one that brings the date nearest to now. */
    private fun date(year: String, month: Int, day: Int): Long? {
        year.toIntOrNull()?.let { return date(if (it < 100) 2000 + it else it, month, day) }
        val now = System.currentTimeMillis()
        val y = TitleMatch.currentYear()
        return listOfNotNull(date(y - 1, month, day), date(y, month, day), date(y + 1, month, day)).minByOrNull { Math.abs(it - now) }
    }

    private fun date(year: Int, month: Int, day: Int): Long? {
        if (month !in 1..12 || day !in 1..31) return null
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        c.clear()
        c.isLenient = false
        return runCatching { c.set(year, month - 1, day); c.timeInMillis }.getOrNull()
    }

    /** "02/01": the day first or the month first, whichever is nearer to now. */
    private fun numeric(m: MatchResult): Long? {
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[3].toInt()
        val y = m.groupValues[4]
        // (Scores and rounds are written with a dot too: a date with one needs its year.)
        if (m.groupValues[2] == "." && y.isEmpty()) return null
        val now = System.currentTimeMillis()
        return listOfNotNull(date(y, b, a), date(y, a, b)).minByOrNull { Math.abs(it - now) }
    }

    private fun said(clock: Int, day: Long, weekday: Int): String {
        val time = if (clock >= 0) "%d:%02d".format(java.util.Locale.ROOT, clock / 60, clock % 60) else ""
        val date = when {
            day >= 0 -> Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
                timeInMillis = day
                "${get(Calendar.DAY_OF_MONTH)} ${MONTH_NAMES[get(Calendar.MONTH)].replaceFirstChar(Char::uppercase)}"
            }
            weekday > 0 -> WEEKDAYS[weekday - 1].replaceFirstChar(Char::uppercase)
            else -> ""
        }
        return listOf(date, time).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /**
     * How far the names' clock is from the real time, learned from the matches that are in the guide too ([gaps]: one for each,
     * [Event.gap]): whole hours, and only when two different matches or more say the same and hardly any says otherwise.
     */
    fun offset(gaps: List<Long>): Long? {
        // (A guide often starts a match some minutes early; half an hour off says nothing.)
        val hours = gaps.mapNotNull { g ->
            val h = Math.round(g / HOUR.toDouble())
            h.takeIf { Math.abs(g - h * HOUR) <= 20 * MINUTE }
        }
        val (best, n) = hours.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
        return if (n >= 2 && n * 10 >= gaps.size * 7) best * HOUR else null
    }

    /** How long it lasts when nothing says: football about two hours, the others longer. */
    fun length(kind: SportKind): Long = when (kind) {
        SportKind.FOOTBALL -> 2 * HOUR + 10 * MINUTE
        SportKind.FIGHTING -> 4 * HOUR
        else -> 3 * HOUR
    }
}
