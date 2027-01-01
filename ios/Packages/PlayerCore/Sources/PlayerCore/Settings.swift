import Foundation

/// The iPhone app's settings. Keys and values follow Android's `Settings` where both apps have the
/// setting, so a linked Android device and this iPhone can read each other's later on.
public struct AppSettings: Codable, Equatable, Sendable {
    /// Video player: "auto" (Apple's, VLC for what Apple's can't open), "apple" or "vlc".
    public var player = "auto"
    /// 0 = fit, 1 = fill (stretch), 2 = zoom (crop).
    public var aspect = 0
    /// Keep more of the stream ahead (fewer pauses on a slow line, a slower start).
    public var bigBuffer = false
    /// ISO 639 code like "ar" or "en"; "" = what the stream prefers.
    public var audioLang = "en"
    /// On from the start (Ahmed, Dec 29).
    public var subtitlesOn = true
    public var subtitleLang = "en"
    /// Series: the next episode starts by itself at the end of one.
    public var autoNextEpisode = true
    /// Refresh the playlist when the saved copy is older than this; 0 = never by itself.
    public var autoRefreshHours = 6
    /// Tidy channel list: names without provider labels and quality tags ("AR: MBC 1 FHD" → "MBC 1").
    public var cleanNames = true
    /// Tidy channel list: one entry for a channel a group lists in several qualities.
    public var mergeDuplicates = true
    /// playlistId -> group names the user doesn't want to see.
    public var hiddenGroups: [String: [String]] = [:]
    /// The PIN that opens locked groups; "" = none set.
    public var pin = ""
    /// Adult groups need the PIN.
    public var lockAdult = true
    /// playlistId -> group names that need the PIN.
    public var lockedGroups: [String: [String]] = [:]
    /// The accent colour: "orange", "red", "pink", "purple", "blue", "teal", "green".
    public var accent = "orange"
    /// "auto" (as the iPhone is set), "light" or "dark".
    public var themeMode = "auto"
    /// "Still watching?" after this many hours with no touch; 0 = never.
    public var stillWatchingHours = 3
    /// Profiles: each person gets their own favourites, recently watched and Continue watching.
    public var profilesOn = false
    public var mainProfileName = "Me"
    /// The other profiles (the main one isn't listed).
    public var profiles: [Profile] = []
    /// Downloads wait for Wi-Fi (no mobile data).
    public var downloadWifiOnly = true
    /// Kids mode: a Kids profile that shows only [kidsGroups]; Settings and the other profiles need the PIN.
    public var kidsMode = false
    /// playlistId -> the groups the Kids profile shows.
    public var kidsGroups: [String: [String]] = [:]
    /// Kids profile: minutes of watching a day; 0 = no limit.
    public var kidsDailyMinutes = 0
    /// Kids profile: bedtime in minutes after midnight (-1 = none), until [kidsWakeUp].
    public var kidsBedtime = -1
    public var kidsWakeUp = 7 * 60
    /// iPhone: the PIN windows also open with Face ID (or Touch ID).
    public var unlockWithFaceID = false
    /// Prayer time reminders: "off", "remind" (a notification) or "pause" (and the player pauses), as on Android.
    public var prayerMode = "off"
    /// Calculation method key (PrayerTimes.methods); "" = the usual one where the user is.
    public var prayerMethod = ""
    /// Asr: "std", "hanafi", or "" for the local custom.
    public var prayerAsr = ""
    /// Ramadan mode: "auto" (on during Ramadan) or "off".
    public var ramadanMode = "auto"
    /// Ramadan dates moved by hand, by Hijri year: "1448" -> "2027-02-07|2027-03-08" (Ramadan.encode).
    public var ramadanDates: [String: String] = [:]
    /// A notification this many minutes before Imsak during Ramadan; 0 = none.
    public var suhoorReminder = 0
    /// Live TV: channels that didn't work are left out of the lists for a week (DeadChannels).
    public var hideDead = true
    /// playlistId -> channel id -> when it didn't work. This iPhone's own (not in backups).
    public var dead: [String: [String: Int64]] = [:]
    /// playlistId -> its own order of groups and channels (Arrange).
    public var arranged: [String: Arrangement] = [:]
    /// playlistId -> channel id -> its name or picture changed by hand.
    public var channelEdits: [String: [String: ChannelEdit]] = [:]
    /// playlistId -> guide key -> the guide channel picked by hand ("Wrong TV guide?").
    public var guideOverrides: [String: [String: String]] = [:]
    /// Home's rows in your own order (empty: the app's own), and the ones hidden.
    public var homeOrder: [String] = []
    public var homeHidden: [String] = []
    /// playlistId -> the series followed for new episodes.
    public var followed: [String: [FollowedSeries]] = [:]
    /// OpenSubtitles.com: the person's own free API key, and their username (the password is kept in the Keychain).
    public var osApiKey = ""
    public var osUser = ""
    /// Subtitles the player draws: size 0 small … 3 extra large, "white" or "yellow", a "box" behind or an "outline".
    public var subSize = 1
    public var subColor = "white"
    public var subEdge = "box"
    /// playlistId -> show ("s:<series id>" or "n:<name>") -> its learned intro (and "<show>|outro").
    public var intros: [String: [String: Intro]] = [:]
    /// The tab The Player opens on: "home" or "live" (Android's name for it).
    public var startOn = "home"
    /// The iPhone's tab bar, in order (PhoneTabs); empty is the bar as it comes.
    public var phoneTabs: [String] = []
    /// The main profile's and the Kids profile's pictures (Avatars; "" = a steady one). Android's names.
    public var mainAvatar = ""
    public var kidsAvatar = ""
    /// The app's look: "cinema" (warm near-black, serif headings), "classic" (cool and plain) or "aura" (violet).
    /// Android's name for it.
    public var appLook = "cinema"
    /// Night sound (clearer voices, softer bangs): "auto" = in the evening and at night, "on", "off".
    public var nightSound = "auto"
    /// Pause and rewind live TV (Android's liveBuffer): live channels play through a buffer kept on this iPhone.
    public var liveBuffer = "on"
    /// How far back live TV can be rewound, in minutes.
    public var liveBufferMinutes = 30
    /// Groups shown as rows on Home, as Android's "Pin to Home": "playlistId|KIND|group", in the order pinned.
    public var homePins: [String] = []
    /// Words to watch the TV guide for ("Real Madrid", "الهلال"): a notification when a programme with one starts.
    public var alertWords: [String] = []

    public init() {}

    public static func pinKey(_ playlistId: String, _ kind: Kind, _ group: String) -> String {
        "\(playlistId)|\(kind.rawValue)|\(group)"
    }

    /// Pins or unpins a group on Home.
    public mutating func togglePin(_ playlistId: String, _ kind: Kind, _ group: String) {
        let k = Self.pinKey(playlistId, kind, group)
        if let i = homePins.firstIndex(of: k) { homePins.remove(at: i) } else { homePins.append(k) }
    }

    /// This playlist's pinned groups, in the order pinned.
    public func pinnedGroups(_ playlistId: String) -> [(Kind, String)] {
        homePins.compactMap { k in
            let parts = k.split(separator: "|", maxSplits: 2, omittingEmptySubsequences: false).map(String.init)
            guard parts.count == 3, parts[0] == playlistId, let kind = Kind(rawValue: parts[1]) else { return nil }
            return (kind, parts[2])
        }
    }

    private enum CodingKeys: String, CodingKey {
        case player, aspect, bigBuffer, audioLang, subtitlesOn, subtitleLang, autoNextEpisode, autoRefreshHours
        case cleanNames, mergeDuplicates, hiddenGroups, pin, lockAdult, lockedGroups, accent, themeMode
        case stillWatchingHours, profilesOn, mainProfileName, profiles, downloadWifiOnly
        case kidsMode, kidsGroups, kidsDailyMinutes, kidsBedtime, kidsWakeUp, unlockWithFaceID, intros
        case osApiKey, osUser, subSize, subColor, subEdge, followed, arranged, channelEdits, hideDead, dead, prayerMode, prayerMethod, prayerAsr
        case ramadanMode, ramadanDates, suhoorReminder
        case guideOverrides, homeOrder, homeHidden, startOn, phoneTabs, mainAvatar, kidsAvatar, appLook, homePins, liveBuffer, liveBufferMinutes, nightSound, alertWords
    }

    /// Missing or unreadable fields keep their defaults, so an older or newer copy always reads.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func v<T: Decodable>(_ k: CodingKeys, _ d: T) -> T { (try? c.decodeIfPresent(T.self, forKey: k)) ?? d }
        let d = AppSettings()
        player = v(.player, d.player)
        if !["auto", "apple", "vlc"].contains(player) { player = "auto" }
        aspect = min(max(v(.aspect, d.aspect), 0), 2)
        bigBuffer = v(.bigBuffer, d.bigBuffer)
        audioLang = v(.audioLang, d.audioLang)
        subtitlesOn = v(.subtitlesOn, d.subtitlesOn)
        subtitleLang = v(.subtitleLang, d.subtitleLang)
        autoNextEpisode = v(.autoNextEpisode, d.autoNextEpisode)
        autoRefreshHours = max(v(.autoRefreshHours, d.autoRefreshHours), 0)
        cleanNames = v(.cleanNames, d.cleanNames)
        mergeDuplicates = v(.mergeDuplicates, d.mergeDuplicates)
        hiddenGroups = v(.hiddenGroups, d.hiddenGroups)
        pin = v(.pin, d.pin)
        lockAdult = v(.lockAdult, d.lockAdult)
        lockedGroups = v(.lockedGroups, d.lockedGroups)
        accent = v(.accent, d.accent)
        themeMode = v(.themeMode, d.themeMode)
        if !["auto", "light", "dark"].contains(themeMode) { themeMode = "auto" }
        stillWatchingHours = max(v(.stillWatchingHours, d.stillWatchingHours), 0)
        profilesOn = v(.profilesOn, d.profilesOn)
        mainProfileName = v(.mainProfileName, d.mainProfileName)
        profiles = v(.profiles, d.profiles)
        downloadWifiOnly = v(.downloadWifiOnly, d.downloadWifiOnly)
        kidsMode = v(.kidsMode, d.kidsMode)
        kidsGroups = v(.kidsGroups, d.kidsGroups)
        kidsDailyMinutes = max(v(.kidsDailyMinutes, d.kidsDailyMinutes), 0)
        kidsBedtime = v(.kidsBedtime, d.kidsBedtime)
        if kidsBedtime >= 24 * 60 { kidsBedtime = -1 }
        kidsWakeUp = min(max(v(.kidsWakeUp, d.kidsWakeUp), 0), 24 * 60 - 1)
        unlockWithFaceID = v(.unlockWithFaceID, d.unlockWithFaceID)
        intros = v(.intros, d.intros)
        followed = v(.followed, d.followed)
        arranged = v(.arranged, d.arranged)
        hideDead = v(.hideDead, d.hideDead)
        prayerMode = v(.prayerMode, d.prayerMode)
        if !["off", "remind", "pause"].contains(prayerMode) { prayerMode = "off" }
        prayerMethod = v(.prayerMethod, d.prayerMethod)
        if PrayerTimes.method(prayerMethod) == nil { prayerMethod = "" }
        prayerAsr = v(.prayerAsr, d.prayerAsr)
        if !["", "std", "hanafi"].contains(prayerAsr) { prayerAsr = "" }
        ramadanMode = v(.ramadanMode, d.ramadanMode)
        if !["auto", "off"].contains(ramadanMode) { ramadanMode = "auto" }
        ramadanDates = v(.ramadanDates, d.ramadanDates)
        suhoorReminder = v(.suhoorReminder, d.suhoorReminder)
        if ![0, 30, 60].contains(suhoorReminder) { suhoorReminder = 0 }
        dead = v(.dead, d.dead)
        channelEdits = v(.channelEdits, d.channelEdits)
        guideOverrides = v(.guideOverrides, d.guideOverrides)
        homeOrder = v(.homeOrder, d.homeOrder)
        homeHidden = v(.homeHidden, d.homeHidden)
        osApiKey = v(.osApiKey, d.osApiKey)
        osUser = v(.osUser, d.osUser)
        subSize = min(max(v(.subSize, d.subSize), 0), 3)
        subColor = v(.subColor, d.subColor)
        if !["white", "yellow"].contains(subColor) { subColor = "white" }
        subEdge = v(.subEdge, d.subEdge)
        if !["box", "outline"].contains(subEdge) { subEdge = "box" }
        startOn = v(.startOn, d.startOn) == "live" ? "live" : "home"
        phoneTabs = v(.phoneTabs, d.phoneTabs)
        mainAvatar = v(.mainAvatar, d.mainAvatar)
        kidsAvatar = v(.kidsAvatar, d.kidsAvatar)
        appLook = v(.appLook, d.appLook)
        homePins = v(.homePins, d.homePins)
        liveBuffer = v(.liveBuffer, d.liveBuffer) == "off" ? "off" : "on"
        nightSound = v(.nightSound, d.nightSound)
        if !["auto", "on", "off"].contains(nightSound) { nightSound = "auto" }
        alertWords = v(.alertWords, d.alertWords)
        liveBufferMinutes = min(max(v(.liveBufferMinutes, d.liveBufferMinutes), 5), 240)
        if !["cinema", "classic", "aura"].contains(appLook) { appLook = "cinema" }
    }

    /// Hidden under [kind] only: films' "Netflix", while the series' "Netflix" stays. A name on its own is hidden under
    /// every kind (what Android writes and reads; an entry like this one is a group it doesn't have, and it keeps it).
    static func hiddenKey(_ kind: Kind, _ group: String) -> String { "\u{1}\(kind.rawValue)|\(group)" }

    public func isHidden(_ group: String, _ kind: Kind, in playlistId: String) -> Bool {
        guard let l = hiddenGroups[playlistId] else { return false }
        return l.contains(group) || l.contains(Self.hiddenKey(kind, group))
    }

    /// The groups hidden under [kind].
    public func hidden(_ kind: Kind, in playlistId: String) -> Set<String> {
        let mark = Self.hiddenKey(kind, "")
        return Set((hiddenGroups[playlistId] ?? []).compactMap { e in
            e.hasPrefix(mark) ? String(e.dropFirst(mark.count)) : e.hasPrefix("\u{1}") ? nil : e
        })
    }

    /// Exactly these groups hidden. [all] is every kind with its groups in the playlist's order, so linked devices see the
    /// same list twice as the same. A name hidden under all the kinds that have it is written once, on its own; what is
    /// hidden and not in the playlist now (a group that comes back) stays.
    public mutating func setHidden(_ off: [Kind: Set<String>], all: [(Kind, [String])], in playlistId: String) {
        var having: [String: [Kind]] = [:], order: [String] = []
        for (k, list) in all { for g in list { if having[g] == nil { order.append(g) }; having[g, default: []].append(k) } }
        var out: [String] = []
        for g in order {
            let kinds = having[g] ?? [], gone = kinds.filter { off[$0]?.contains(g) ?? false }
            if gone.isEmpty { continue }
            if gone.count == kinds.count { out.append(g) } else { out += gone.map { Self.hiddenKey($0, g) } }
        }
        let marks = Kind.allCases.map { Self.hiddenKey($0, "") }
        out += (hiddenGroups[playlistId] ?? []).filter { e in
            let mark = marks.first { e.hasPrefix($0) }
            return having[mark.map { String(e.dropFirst($0.count)) } ?? e] == nil
        }
        hiddenGroups[playlistId] = out.isEmpty ? nil : out
    }

    /// The group needs the PIN (only once a PIN is set).
    public func isLocked(_ group: String, in playlistId: String) -> Bool {
        guard !pin.isEmpty else { return false }
        if lockAdult && isAdultGroup(group) { return true }
        return lockedGroups[playlistId]?.contains(group) ?? false
    }

    /// The Kids profile may see [group].
    public func isKidsGroup(_ group: String, in playlistId: String) -> Bool {
        kidsGroups[playlistId]?.contains(group) ?? false
    }

    public mutating func setKidsGroups(_ groups: [String], in playlistId: String, _ on: Bool) {
        var l = kidsGroups[playlistId] ?? []
        if on {
            for g in groups where !l.contains(g) { l.append(g) }
        } else {
            let off = Set(groups)
            l.removeAll { off.contains($0) }
        }
        kidsGroups[playlistId] = l.isEmpty ? nil : l
    }

    public mutating func setLocked(_ group: String, in playlistId: String, _ on: Bool) {
        lockedGroups[playlistId] = Self.toggled(lockedGroups[playlistId], group, on)
    }

    /// A playlist removed: its hidden and locked groups go too.
    public mutating func forget(_ playlistId: String) {
        hiddenGroups[playlistId] = nil
        lockedGroups[playlistId] = nil
        kidsGroups[playlistId] = nil
        intros[playlistId] = nil
        followed[playlistId] = nil
        arranged[playlistId] = nil
        dead[playlistId] = nil
        channelEdits[playlistId] = nil
        guideOverrides[playlistId] = nil
    }

    private static func toggled(_ list: [String]?, _ g: String, _ on: Bool) -> [String]? {
        var l = (list ?? []).filter { $0 != g }
        if on { l.append(g) }
        return l.isEmpty ? nil : l
    }
}

/// Languages the player can be set to prefer, by ISO 639-1 code.
public let PLAYER_LANGUAGES: [(code: String, name: String)] = [
    ("ar", "Arabic"), ("en", "English"), ("fr", "French"), ("de", "German"), ("es", "Spanish"), ("it", "Italian"),
    ("pt", "Portuguese"), ("tr", "Turkish"), ("hi", "Hindi"), ("ur", "Urdu"), ("fa", "Persian"), ("ru", "Russian"),
    ("nl", "Dutch"), ("pl", "Polish"), ("el", "Greek"), ("zh", "Chinese"), ("ja", "Japanese"), ("ko", "Korean"),
]

/// A track's language matches [code]: "ara", "Arabic", "ar-EG", "[Arabic]" all match "ar".
public func trackMatches(_ track: String, language code: String) -> Bool {
    guard !code.isEmpty else { return false }
    let t = track.lowercased()
    let words = t.split { !$0.isLetter }.map(String.init)
    let three: [String: [String]] = [
        "ar": ["ara", "arb"], "en": ["eng"], "fr": ["fra", "fre"], "de": ["ger", "deu"], "es": ["spa", "esp"],
        "it": ["ita"], "pt": ["por"], "tr": ["tur"], "hi": ["hin"], "ur": ["urd"], "fa": ["per", "fas"],
        "ru": ["rus"], "nl": ["nld", "dut"], "pl": ["pol"], "el": ["gre", "ell"], "zh": ["chi", "zho"],
        "ja": ["jpn"], "ko": ["kor"],
    ]
    let name = PLAYER_LANGUAGES.first { $0.code == code }?.name.lowercased()
    for w in words {
        if w == code || (three[code] ?? []).contains(w) || (name != nil && w == name) { return true }
    }
    if code == "ar" && t.contains("عرب") { return true }
    return false
}

/// The language a track says it is in ("Track 2 - [Arabic]" → "ar"); nil when it says none the app knows.
public func trackLanguage(_ track: String) -> String? {
    // Only what's in the brackets where there are any: "Track 1 - [English]".
    var said = track
    if track.hasSuffix("]"), let open = track.range(of: "[", options: .backwards) { said = String(track[open.upperBound...]) }
    return PLAYER_LANGUAGES.first { trackMatches(said, language: $0.code) }?.code
}

/// The language subtitles begin in, before one is picked: the phone's own first one other than English that the app
/// knows, Arabic where the phone's region speaks it, else English.
public func firstSubtitleLanguage(_ phone: [String], region: String?) -> String {
    let known = Set(PLAYER_LANGUAGES.map(\.code))
    let codes = phone.map { String($0.prefix { $0 != "-" && $0 != "_" }).lowercased() }
    if let other = codes.first(where: { $0 != "en" && known.contains($0) }) { return other }
    let arabic: Set<String> = ["AE", "BH", "DZ", "EG", "IQ", "JO", "KW", "LB", "LY", "MA", "OM", "PS", "QA", "SA", "SD", "SY", "TN", "YE"]
    return region.map { arabic.contains($0) } == true ? "ar" : "en"
}

/// Which of a channel's or film's subtitle tracks to show by itself: nil = leave as it is, -1 = none.
/// [kept]: the name picked by hand on this channel last time ("-" = turned off, "lang:ar" from Apple's player).
/// [lately]: on live channels, the language picked by hand last on any of them ("any" = one that names no language).
/// [wanted]: Settings' language, "" when subtitles aren't switched on there.
public func subtitleToShow(_ names: [String], kept: String?, lately: String?, wanted: String, live: Bool) -> Int? {
    guard !names.isEmpty else { return nil }
    if live, kept != "-", kept.map({ !names.contains($0) }) ?? true {
        // A channel's teletext pages that aren't subtitles (news, programmes) never come by themselves, nor the captions
        // hidden in its picture, which only VLC can draw (the picture stutters then): they're there to be picked.
        let can = names.indices.filter { !(names[$0].hasPrefix("Teletext") && !names[$0].hasPrefix("Teletext subtitles")) && !names[$0].contains("Closed captions") }
        if can.isEmpty { return -1 }
        if can.count < names.count { return subtitleToShow(can.map { names[$0] }, kept: kept, lately: lately, wanted: wanted, live: live).map { $0 < 0 ? $0 : can[$0] } }
    }
    let langs = names.map(trackLanguage)
    let unnamed = langs.firstIndex { $0 == nil }
    if let kept {
        if kept == "-" { return -1 }
        if let i = names.firstIndex(of: kept) { return i }
        // The same channel can name or number its tracks differently the next day.
        let lang = kept.hasPrefix("lang:") ? String(kept.dropFirst(5).prefix(2)) : trackLanguage(kept)
        if let lang, let i = langs.firstIndex(of: lang) { return i }
        if lang == nil, let unnamed { return unnamed }
        // (A pick goes for the other channels too: never another language.)
        if live && names.count == 1 && langs[0] == nil { return 0 }
    }
    if live, let lately {
        if let i = langs.firstIndex(of: lately) { return i }
        if let unnamed { return unnamed }
    }
    if !wanted.isEmpty {
        if let i = names.firstIndex(where: { trackMatches($0, language: wanted) }) { return i }
        // Many channels don't say which language theirs are.
        if live, let unnamed { return unnamed }
        // None in that language: English rather than nothing.
        if let i = langs.firstIndex(of: "en") { return i }
        if names.count == 1, let unnamed { return unnamed }
    }
    return kept == nil && wanted.isEmpty ? -1 : nil
}

/// A person who watches on this iPhone besides the main profile: Android's `Profile`.
public struct Profile: Codable, Hashable, Identifiable, Sendable {
    public var id: String
    public var name: String
    /// Android's colour number: the profile is drawn in tint (color + 1) of six.
    public var color: Int
    public var avatar: String

    public init(id: String, name: String, color: Int = 0, avatar: String = "") {
        self.id = id; self.name = name; self.color = color; self.avatar = avatar
    }

    private enum CodingKeys: String, CodingKey { case id, name, color, avatar }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        color = (try? c.decodeIfPresent(Int.self, forKey: .color)) ?? 0
        avatar = (try? c.decodeIfPresent(String.self, forKey: .avatar)) ?? ""
    }

    /// Android allows this many besides the main one.
    public static let most = 5
}
