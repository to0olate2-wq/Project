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

    private val SPORT_NAMES: List<Triple<Regex, SportKind, String>> = listOf(
        // (The ones with "football", "hockey" or "tennis" in their names before those.)
        Triple(Regex("(?i)\\bnfl\\b|\\bncaaf\\b|american football|super bowl|college football"), SportKind.OTHER, "American football"),
        Triple(Regex("(?i)\\bafl\\b|aussie rules|australian football"), SportKind.OTHER, "Australian football"),
        Triple(Regex("(?i)\\brugby\\b|\\bnrl\\b|six nations|super rugby"), SportKind.OTHER, "Rugby"),
        Triple(Regex("(?i)\\bcricket\\b|\\bt20\\b|\\bodi\\b|\\bipl\\b|\\bpsl\\b|big bash|test match|the ashes"), SportKind.OTHER, "Cricket"),
        Triple(Regex("(?i)\\bgolf\\b|\\bpga\\b|\\bliv golf\\b|ryder cup|the masters"), SportKind.OTHER, "Golf"),
        Triple(Regex("(?i)\\bnhl\\b|\\bkhl\\b|\\bhockey\\b"), SportKind.OTHER, "Hockey"),
        Triple(Regex("(?i)\\bmlb\\b|\\bbaseball\\b"), SportKind.OTHER, "Baseball"),
        Triple(Regex("(?i)\\bhandball\\b|كرة اليد"), SportKind.OTHER, "Handball"),
        Triple(Regex("(?i)\\bvolleyball\\b|الكرة الطائرة|كرة الطائرة"), SportKind.OTHER, "Volleyball"),
        Triple(Regex("(?i)\\bdarts\\b"), SportKind.OTHER, "Darts"),
        Triple(Regex("(?i)\\bsnooker\\b"), SportKind.OTHER, "Snooker"),
        Triple(Regex("(?i)\\bcycling\\b|tour de france|giro d.italia|la vuelta"), SportKind.OTHER, "Cycling"),
        Triple(Regex("(?i)table tennis|\\bpadel\\b|\\bbadminton\\b|\\bsquash\\b"), SportKind.OTHER, "Racket sports"),
        Triple(Regex("(?i)horse racing|\\bdressage\\b|show ?jumping"), SportKind.OTHER, "Horse racing"),
        Triple(
            Regex("(?i)\\bufc\\b|\\bmma\\b|\\bboxing\\b(?! day)|fight night|\\bwwe\\b|\\baew\\b|wrestling|\\bbellator\\b|kick-?boxing|(?:heavy|welter|feather|light|bantam|fly)weight|ملاكمة|مصارعة|فنون القتال"),
            SportKind.FIGHTING, "Fighting",
        ),
        Triple(Regex("(?i)\\btennis\\b|\\batp\\b|\\bwta\\b|wimbledon|roland garros|australian open|davis cup|\\bتنس\\b|التنس"), SportKind.TENNIS, "Tennis"),
        Triple(Regex("(?i)\\bw?nba\\b|\\bbasketball\\b|euro ?league basketball|euroleague|\\bncaab\\b|كرة السلة"), SportKind.BASKETBALL, "Basketball"),
        Triple(
            Regex("(?i)formula\\s?[1-4e]\\b|\\bf[1-3]\\b|motogp|\\bmoto\\s?[23]\\b|\\bnascar\\b|indycar|\\bwrc\\b|superbike|motorsport|motor racing|le mans|فورمولا|موتو"),
            SportKind.MOTOR, "Motorsport",
        ),
    )
    /** Said by an event without two sides only ("Coastal Grand Prix: qualifying"; not "World Cup qualifying: A v B"). */
    private val RACE = Regex("(?i)grand prix|\\bgp\\b|\\brace\\b|\\brally\\b")
    private val FOOTBALL = Regex("(?i)\\bfootball\\b|\\bsoccer\\b|\\bf[uú]tbol\\b|كرة القدم|\\bfutsal\\b")

    /** Competitions as they are usually written; the first found is the one said. */
    private val LEAGUES: List<Pair<Regex, String>> = listOf(
        "champions league|دوري أبطال أوروبا|دوري ابطال اوروبا" to "Champions League",
        "europa league|الدوري الأوروبي" to "Europa League",
        "conference league" to "Conference League",
        "nations league" to "Nations League",
        "club world cup|كأس العالم للأندية" to "Club World Cup",
        "world cup|كأس العالم" to "World Cup",
        "africa cup of nations|\\bafcon\\b|كأس الأمم الأفريقية|كأس أمم أفريقيا" to "Africa Cup of Nations",
        "asian cup|كأس آسيا" to "Asian Cup",
        "copa libertadores" to "Copa Libertadores",
        "copa del rey|كأس ملك إسبانيا" to "Copa del Rey",
        "coppa italia" to "Coppa Italia",
        "dfb.?pokal" to "DFB-Pokal",
        "fa cup|كأس الاتحاد الإنجليزي" to "FA Cup",
        "carabao cup|efl cup|league cup" to "League Cup",
        "saudi pro league|roshn|دوري روشن|الدوري السعودي" to "Saudi Pro League",
        "egyptian (?:premier )?league|الدوري المصري" to "Egyptian League",
        "premier league|الدوري الإنجليزي|الدوري الانجليزي" to "Premier League",
        "efl championship|sky bet championship" to "Championship",
        "la ?liga|الدوري الإسباني|الدوري الاسباني" to "La Liga",
        "bundesliga|الدوري الألماني" to "Bundesliga",
        "serie a|الدوري الإيطالي" to "Serie A",
        "ligue 1|الدوري الفرنسي" to "Ligue 1",
        "eredivisie" to "Eredivisie",
        "\\bmls\\b|major league soccer" to "MLS",
    ).map { (r, n) -> Regex("(?i)$r") to n }

    private val NBA = Regex(
        "(?i)\\b(lakers|celtics|warriors|knicks|bulls|nets|76ers|sixers|raptors|bucks|cavaliers|pistons|pacers|hawks|hornets|magic|wizards|" +
            "nuggets|timberwolves|thunder|trail ?blazers|jazz|mavericks|rockets|grizzlies|pelicans|spurs|suns|clippers)\\b",
    )

    /**
     * [title]: as the guide has it. [desc]: the programme's story; [channel]: the channel's name and group (a channel of
     * one sport says which it is).
     */
    fun read(title: String, desc: String = "", channel: String = ""): Reading {
        val shown = shown(title)
        val teams = teams(shown)
        val story = desc.take(400)
        val said = LEAGUES.firstOrNull { it.first.containsMatchIn(shown) }?.second ?: teams?.let { around(shown, it) }.orEmpty()
        val league = said.ifEmpty { LEAGUES.firstOrNull { it.first.containsMatchIn(story) }?.second.orEmpty() }
        val (kind, sport) = kind(shown, league, story, channel, teams)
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
        return word.trim().takeIf { it.length in 3..32 && it.any(Char::isLetter) && !FOOTBALL.matches(it) && SportKind.entries.none { k -> k.label.equals(it, true) } }.orEmpty()
    }

    private fun kind(title: String, league: String, story: String, channel: String, teams: Teams?): Pair<SportKind, String> {
        fun named(text: String) = SPORT_NAMES.firstOrNull { it.first.containsMatchIn(text) }?.let { it.second to it.third }
        val football = SportKind.FOOTBALL to "Football"
        named(title)?.let { return it }
        if (FOOTBALL.containsMatchIn(title) || LEAGUES.any { it.second == league }) return football
        if (teams == null && RACE.containsMatchIn(title)) return SportKind.MOTOR to "Motorsport"
        if (teams != null && NBA.containsMatchIn(teams.home) && NBA.containsMatchIn(teams.away)) return SportKind.BASKETBALL to "Basketball"
        if (FOOTBALL.containsMatchIn(story)) return football
        named(story)?.let { return it }
        if (teams == null && RACE.containsMatchIn(story)) return SportKind.MOTOR to "Motorsport"
        named(channel)?.let { return it }
        if (FOOTBALL.containsMatchIn(channel) || LEAGUES.any { it.first.containsMatchIn(channel) }) return football
        // One side against another and nothing said: football, by far the likeliest; not written beside it.
        return if (teams != null) SportKind.FOOTBALL to "" else SportKind.OTHER to ""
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
