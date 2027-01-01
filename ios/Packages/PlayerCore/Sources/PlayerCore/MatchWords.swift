import Foundation

/// The kinds of sport the Sports page can show on their own (Android's SportKind).
public enum SportKind: String, Sendable, CaseIterable {
    case football = "Football", basketball = "Basketball", motor = "Motorsport", tennis = "Tennis", fighting = "Fighting", other = "Other"
}

/// Which sport a match in the guide is (Android's MatchWords). The guide only has a line of text, so nothing here is
/// certain: one side against another with nothing said is taken for football, by far the likeliest.
public enum MatchWords {
    /// With a space beside them they stand alone (the text is made of words with one space round each). Plain words, no
    /// patterns: this reads every match of the guide. The ones with "football", "hockey" or "tennis" in them come first.
    private static let named: [(SportKind, [String])] = [
        (.other, [" nfl ", " ncaaf ", "american football", "super bowl", "college football", " afl ", "aussie rules", "australian football",
                  " rugby ", " nrl ", "six nations", " cricket ", " t20 ", " odi ", " ipl ", " psl ", "big bash", "test match", "the ashes",
                  " golf ", " pga ", "ryder cup", "the masters", " nhl ", " khl ", " hockey ", " mlb ", " baseball ", " handball ", "كرة اليد",
                  " volleyball ", "كرة الطائرة", "الكرة الطائرة", " darts ", " snooker ", " cycling ", "tour de france", "giro d italia", "la vuelta",
                  "table tennis", " padel ", " badminton ", " squash ", "horse racing", " dressage ", "showjumping", "show jumping"]),
        (.fighting, [" ufc ", " mma ", " boxing ", "fight night", " wwe ", " aew ", " wrestling ", " bellator ", "kickboxing", "heavyweight",
                     "welterweight", "featherweight", "lightweight", "bantamweight", "flyweight", "ملاكمة", "مصارعة", "فنون القتال"]),
        (.tennis, [" tennis ", " atp ", " wta ", "wimbledon", "roland garros", "australian open", "davis cup", " تنس ", " التنس "]),
        (.basketball, [" nba ", " wnba ", " basketball ", " euroleague ", " ncaab ", "كرة السلة"]),
        (.motor, ["formula 1 ", "formula 2 ", "formula 3 ", "formula e ", " formula1 ", " f1 ", " f2 ", " f3 ", " motogp ", " moto2 ", " moto3 ",
                  " nascar ", " indycar ", " wrc ", " superbike ", " motorsport ", "motor racing", "le mans", "فورمولا", "موتو جي بي"]),
    ]
    /// Said by an event without two sides only ("Coastal Grand Prix: qualifying"; not "World Cup qualifying: A v B").
    private static let race = ["grand prix", " gp ", " race ", " rally "]
    private static let football = [
        " football ", " soccer ", " futbol ", " fútbol ", "كرة القدم", " futsal ",
        // Competitions, as they are usually written.
        "champions league", "دوري أبطال أوروبا", "دوري ابطال اوروبا", "europa league", "الدوري الأوروبي", "conference league", "nations league",
        "world cup", "كأس العالم", "africa cup of nations", " afcon ", "كأس الأمم الأفريقية", "كأس أمم أفريقيا", "asian cup", "كأس آسيا",
        "copa libertadores", "copa del rey", "كأس ملك إسبانيا", "coppa italia", "dfb pokal", " fa cup", "carabao cup", "efl cup", "league cup",
        "saudi pro league", "roshn", "دوري روشن", "الدوري السعودي", "egyptian league", "egyptian premier league", "الدوري المصري",
        "premier league", "الدوري الإنجليزي", "الدوري الانجليزي", "efl championship", " la liga", " laliga", "الدوري الإسباني", "الدوري الاسباني",
        "bundesliga", "الدوري الألماني", " serie a ", "الدوري الإيطالي", " ligue 1 ", "الدوري الفرنسي", "eredivisie", " mls ", "major league soccer",
    ]
    private static let nba = [
        "lakers", "celtics", "warriors", "knicks", "bulls", "nets", "76ers", "sixers", "raptors", "bucks", "cavaliers", "pistons", "pacers", "hawks",
        "hornets", "magic", "wizards", "nuggets", "timberwolves", "thunder", "trail blazers", "trailblazers", "blazers", "jazz", "mavericks", "rockets",
        "grizzlies", "pelicans", "spurs", "suns", "clippers",
    ].map { " \($0) " }

    /// Small letters and digits, one space between words and at each end: "Formula-1: Race" → " formula 1 race ".
    private static func words(_ text: String) -> String {
        var b = " ", space = true
        for c in text {
            if c.isLetter || c.isNumber { b += c.lowercased(); space = false } else if !space { b += " "; space = true }
        }
        if !space { b += " " }
        // (A day of football, not a fight.)
        return b.replacingOccurrences(of: " boxing day ", with: " ")
    }

    private static func has(_ text: String, _ any: [String]) -> Bool { any.contains { text.contains($0) } }

    private static func said(_ text: String) -> SportKind? {
        named.first { has(text, $0.1) }?.0 ?? (has(text, football) ? .football : nil)
    }

    /// [title] as the guide has it, [desc] the programme's story, [channel] the channel's name and group (a channel of one
    /// sport says which it is).
    public static func kind(_ title: String, desc: String = "", channel: String = "") -> SportKind {
        let name = words(title), sides = Sports.sides(title)
        if let k = said(name) { return k }
        if sides == nil && has(name, race) { return .motor }
        if let s = sides, has(words(s.0), nba), has(words(s.1), nba) { return .basketball }
        if !desc.isEmpty {
            let story = words(String(desc.prefix(300)))
            if has(story, football) { return .football }
            if let k = said(story) { return k }
            if sides == nil && has(story, race) { return .motor }
        }
        if !channel.isEmpty, let k = said(words(channel)) { return k }
        return sides == nil ? .other : .football
    }

    // MARK: My teams (the alert words, as on Android)

    /// The word kept for a side that is followed: "Arsenal FC" → "Arsenal".
    public static func team(_ side: String) -> String { Sports.withoutClub(side) }

    /// [text] (a side's name, a match's) has one of the followed words.
    public static func follows(_ text: String, _ words: [String]) -> Bool {
        let t = text.lowercased()
        return words.contains { w in
            let k = w.trimmingCharacters(in: .whitespaces).lowercased()
            return k.count >= 2 && t.contains(k)
        }
    }

    /// The words without the ones that follow [side].
    public static func without(_ side: String, _ words: [String]) -> [String] { words.filter { !follows(side, [$0]) } }
}
