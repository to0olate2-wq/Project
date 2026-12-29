package app.falak.player.data

import java.util.Locale

/** The kinds of sport the Sports page can show on their own (11.7). */
enum class SportKind(val label: String) {
    FOOTBALL("Football"), BASKETBALL("Basketball"), MOTOR("Motorsport"), TENNIS("Tennis"), FIGHTING("Fighting"), OTHER("Other")
}

/**
 * What a match's name in the guide says (11.7, for the Sports page): who plays whom, in which competition, and which
 * sport it is. The guide only has a line of text, so nothing here is certain; what isn't known is left out.
 */
object MatchWords {
    class Teams(val home: String, val away: String)

    /** [sport]: the sport's name when the words say it, "" when only guessed. [league] "" when it isn't said. */
    class Reading(val title: String, val teams: Teams?, val league: String, val kind: SportKind, val sport: String)

    private val BETWEEN = Regex("(?i)\\s+(?:v|vs\\.?|x|×|ضد)\\s+")
    /** What stands between a competition and the teams: "La Liga: A v B", "La Liga - A v B", "A v B | La Liga". */
    private val BREAK = Regex("\\s+[-–—|]\\s+|\\s*:\\s+|\\s*،\\s*")
    private val AFTER = Regex("\\s+[-–—|]\\s+|\\s*:\\s+|\\s*\\(|,\\s+|\\s*،\\s*")
    private val TAIL = Regex("(?i)\\s*(?:\\((?:live|l|r|hd|repeat|replay)\\)|\\[[^\\]]*\\]|[ᴸᴵⱽᴱᴺᴱᵂ]+|\\b(?:live|hd|fhd|uhd|4k)\\b)\\s*$")

    /** Words to look for: with a space beside them they stand alone (the text is made of words with one space round each). */
    private class Named(val kind: SportKind, val name: String, vararg val words: String)

    // (Plain words, no patterns: this reads every match of the guide, and patterns are slow on a TV box.)
    private val SPORT_NAMES = listOf(
        // (The ones with "football", "hockey" or "tennis" in their names before those.)
        Named(SportKind.OTHER, "American football", " nfl ", " ncaaf ", "american football", "super bowl", "college football"),
        Named(SportKind.OTHER, "Australian football", " afl ", "aussie rules", "australian football"),
        Named(SportKind.OTHER, "Rugby", " rugby ", " nrl ", "six nations"),
        Named(SportKind.OTHER, "Cricket", " cricket ", " t20 ", " odi ", " ipl ", " psl ", "big bash", "test match", "the ashes"),
        Named(SportKind.OTHER, "Golf", " golf ", " pga ", "ryder cup", "the masters"),
        Named(SportKind.OTHER, "Hockey", " nhl ", " khl ", " hockey "),
        Named(SportKind.OTHER, "Baseball", " mlb ", " baseball "),
        Named(SportKind.OTHER, "Handball", " handball ", "كرة اليد"),
        Named(SportKind.OTHER, "Volleyball", " volleyball ", "كرة الطائرة", "الكرة الطائرة"),
        Named(SportKind.OTHER, "Darts", " darts "),
        Named(SportKind.OTHER, "Snooker", " snooker "),
        Named(SportKind.OTHER, "Cycling", " cycling ", "tour de france", "giro d italia", "la vuelta"),
        Named(SportKind.OTHER, "Racket sports", "table tennis", " padel ", " badminton ", " squash "),
        Named(SportKind.OTHER, "Horse racing", "horse racing", " dressage ", "showjumping", "show jumping"),
        Named(
            SportKind.FIGHTING, "Fighting", " ufc ", " mma ", " boxing ", "fight night", " wwe ", " aew ", " wrestling ", " bellator ", "kickboxing",
            "heavyweight", "welterweight", "featherweight", "lightweight", "bantamweight", "flyweight", "ملاكمة", "مصارعة", "فنون القتال",
        ),
        Named(SportKind.TENNIS, "Tennis", " tennis ", " atp ", " wta ", "wimbledon", "roland garros", "australian open", "davis cup", " تنس ", " التنس "),
        Named(SportKind.BASKETBALL, "Basketball", " nba ", " wnba ", " basketball ", " euroleague ", " ncaab ", "كرة السلة"),
        Named(
            SportKind.MOTOR, "Motorsport", "formula 1 ", "formula 2 ", "formula 3 ", "formula e ", " formula1 ", " f1 ", " f2 ", " f3 ", " motogp ", " moto2 ",
            " moto3 ", " nascar ", " indycar ", " wrc ", " superbike ", " motorsport ", "motor racing", "le mans", "فورمولا", "موتو جي بي",
        ),
    )
    /** Said by an event without two sides only ("Coastal Grand Prix: qualifying"; not "World Cup qualifying: A v B"). */
    private val RACE = listOf("grand prix", " gp ", " race ", " rally ")
    private val FOOTBALL = listOf(" football ", " soccer ", " futbol ", " fútbol ", "كرة القدم", " futsal ")

    /** Competitions as they are usually written; the first found is the one said. */
    private val LEAGUES: List<Pair<String, List<String>>> = listOf(
        "Champions League" to listOf("champions league", "دوري أبطال أوروبا", "دوري ابطال اوروبا"),
        "Europa League" to listOf("europa league", "الدوري الأوروبي"),
        "Conference League" to listOf("conference league"),
        "Nations League" to listOf("nations league"),
        "Club World Cup" to listOf("club world cup", "كأس العالم للأندية"),
        "World Cup" to listOf("world cup", "كأس العالم"),
        "Africa Cup of Nations" to listOf("africa cup of nations", " afcon ", "كأس الأمم الأفريقية", "كأس أمم أفريقيا"),
        "Asian Cup" to listOf("asian cup", "كأس آسيا"),
        "Copa Libertadores" to listOf("copa libertadores"),
        "Copa del Rey" to listOf("copa del rey", "كأس ملك إسبانيا"),
        "Coppa Italia" to listOf("coppa italia"),
        "DFB-Pokal" to listOf("dfb pokal"),
        "FA Cup" to listOf(" fa cup", "كأس الاتحاد الإنجليزي"),
        "League Cup" to listOf("carabao cup", "efl cup", "league cup"),
        "Saudi Pro League" to listOf("saudi pro league", "roshn", "دوري روشن", "الدوري السعودي"),
        "Egyptian League" to listOf("egyptian league", "egyptian premier league", "الدوري المصري"),
        "Premier League" to listOf("premier league", "الدوري الإنجليزي", "الدوري الانجليزي"),
        "Championship" to listOf("efl championship", "sky bet championship"),
        "La Liga" to listOf(" la liga", " laliga", "الدوري الإسباني", "الدوري الاسباني"),
        "Bundesliga" to listOf("bundesliga", "الدوري الألماني"),
        "Serie A" to listOf(" serie a ", "الدوري الإيطالي"),
        "Ligue 1" to listOf(" ligue 1 ", "الدوري الفرنسي"),
        "Eredivisie" to listOf("eredivisie"),
        "MLS" to listOf(" mls ", "major league soccer"),
    )

    private val NBA = listOf(
        "lakers", "celtics", "warriors", "knicks", "bulls", "nets", "76ers", "sixers", "raptors", "bucks", "cavaliers", "pistons", "pacers", "hawks",
        "hornets", "magic", "wizards", "nuggets", "timberwolves", "thunder", "trail blazers", "trailblazers", "blazers", "jazz", "mavericks", "rockets",
        "grizzlies", "pelicans", "spurs", "suns", "clippers",
    ).map { " $it " }

    /** Small letters and digits, one space between words and at each end: "Formula-1: Race" → " formula 1 race ". */
    private fun words(text: String): String {
        val b = StringBuilder(text.length + 2).append(' ')
        for (c in text) {
            if (c.isLetterOrDigit()) b.append(c.lowercaseChar()) else if (b.last() != ' ' && Character.getType(c) != Character.NON_SPACING_MARK.toInt()) b.append(' ')
        }
        if (b.last() != ' ') b.append(' ')
        // (A day of football, not a fight.)
        return b.toString().replace(" boxing day ", " ")
    }

    private fun has(text: String, any: List<String>): Boolean = any.any { text.contains(it) }

    private fun league(text: String): String = LEAGUES.firstOrNull { has(text, it.second) }?.first.orEmpty()

    private fun named(text: String): Pair<SportKind, String>? =
        SPORT_NAMES.firstOrNull { n -> n.words.any { text.contains(it) } }?.let { it.kind to it.name }

    /**
     * [title]: as the guide has it. [desc]: the programme's story; [channel]: the channel's name and group (a channel of
     * one sport says which it is).
     */
    fun read(title: String, desc: String = "", channel: String = ""): Reading {
        val shown = shown(title)
        val teams = teams(shown)
        val name = words(shown)
        val story = if (desc.isEmpty()) "" else words(desc.take(300))
        val league = league(name).ifEmpty { teams?.let { around(shown, it) }.orEmpty() }.ifEmpty { league(story) }
        val (kind, sport) = kind(name, league, story, channel, teams)
        return Reading(if (teams != null) "${teams.home} ${if (teams.home.first() in '\u0600'..'\u06FF') "ضد" else "v"} ${teams.away}" else shown, teams, league, kind, sport)
    }

    /** The name without the "LIVE:" before it and the marks after it. */
    private fun shown(title: String): String {
        var shown = Sports.display(title)
        while (true) {
            val cut = TAIL.replace(shown, "").trim()
            if (cut == shown || cut.length < 5) return shown
            shown = cut
        }
    }

    /** What the same match is called on every channel ("harbour fc v city rovers"). */
    fun name(title: String): String {
        val shown = shown(title)
        return teams(shown)?.let { TitleMatch.norm(it.home) + " v " + TitleMatch.norm(it.away) } ?: TitleMatch.norm(shown)
    }

    /** The two sides of "La Liga: Real Madrid v Barcelona (Round 5)"; null when it isn't one against the other. */
    fun teams(title: String): Teams? {
        val at = BETWEEN.find(title) ?: return null
        val home = title.substring(0, at.range.first).split(BREAK).last().trim()
        val away = title.substring(at.range.last + 1).split(AFTER).first().trim()
        if (home.length !in 2..40 || away.length !in 2..40) return null
        return Teams(home, away)
    }

    /** The words before the teams, or after them, when short enough to be a competition's name. */
    private fun around(title: String, t: Teams): String {
        val from = title.indexOf(t.home)
        val before = title.substring(0, from.coerceAtLeast(0)).trim().trimEnd(':', '-', '–', '—', '|', '،', ' ')
        val after = title.substring((title.lastIndexOf(t.away) + t.away.length).coerceAtMost(title.length))
            .trim().trim(':', '-', '–', '—', '|', '،', ',', '(', ')', ' ')
        val word = before.split(BREAK).firstOrNull { it.isNotBlank() } ?: after.split(BREAK).firstOrNull().orEmpty()
        // (A sport's own name is said beside it already.)
        return word.trim().takeIf { it.length in 3..32 && it.any(Char::isLetter) && !it.equals("soccer", true) && SportKind.entries.none { k -> k.label.equals(it, true) } }.orEmpty()
    }

    private fun kind(name: String, league: String, story: String, channel: String, teams: Teams?): Pair<SportKind, String> {
        val football = SportKind.FOOTBALL to "Football"
        named(name)?.let { return it }
        if (has(name, FOOTBALL) || LEAGUES.any { it.first == league }) return football
        if (teams == null && has(name, RACE)) return SportKind.MOTOR to "Motorsport"
        if (teams != null && has(words(teams.home), NBA) && has(words(teams.away), NBA)) return SportKind.BASKETBALL to "Basketball"
        if (story.isNotEmpty()) {
            if (has(story, FOOTBALL)) return football
            named(story)?.let { return it }
            if (teams == null && has(story, RACE)) return SportKind.MOTOR to "Motorsport"
        }
        if (channel.isNotEmpty()) {
            val said = channelMemo[channel] ?: channelSport(channel).also {
                if (channelMemo.size > 4_000) channelMemo.clear()
                channelMemo[channel] = it
            }
            if (said.second.isNotEmpty()) return said
        }
        // One side against another and nothing said: football, by far the likeliest; not written beside it.
        return if (teams != null) SportKind.FOOTBALL to "" else SportKind.OTHER to ""
    }

    /** What a channel's own name and group say, each once ("" = nothing). */
    private val channelMemo = java.util.concurrent.ConcurrentHashMap<String, Pair<SportKind, String>>()

    private fun channelSport(channel: String): Pair<SportKind, String> {
        val text = words(channel)
        return named(text) ?: if (has(text, FOOTBALL) || league(text).isNotEmpty()) SportKind.FOOTBALL to "Football" else SportKind.OTHER to ""
    }

    private val SMALL = setOf("fc", "cf", "sc", "ac", "as", "afc", "cd", "ud", "club", "the", "de", "al", "el", "نادي")

    /** One or two letters for a side's circle: "Real Madrid" → "RM", "Arsenal" → "AR", "الهلال" → "هـ". */
    fun letters(name: String): String {
        val words = name.split(' ', '-', '.').filter { w -> w.any(Char::isLetterOrDigit) }
        val main = words.filter { it.lowercase(Locale.ROOT) !in SMALL }.ifEmpty { words }
        if (main.isEmpty()) return "?"
        val first = main.first().filter(Char::isLetterOrDigit)
        if (first.first() in '\u0600'..'\u06FF') {
            val bare = if (first.startsWith("ال") && first.length > 3) first.drop(2) else first
            return bare.take(1)
        }
        val second = main.drop(1).firstOrNull()?.firstOrNull(Char::isLetterOrDigit)
        return (if (second != null) "${first.first()}$second" else first.take(2)).uppercase(Locale.ROOT)
    }
}
