import CommonCrypto
import CryptoKit
import Foundation

/// A backup file, the same as Android's (8.28, locked with a password since 9.0): a backup made on the iPhone
/// restores on Android, and one made on Android restores here. Only what both apps have is read and written:
/// playlists with their logins, favourites, recently watched, where films were left, hidden and locked groups.
public struct BackupFile: Codable, Sendable {
    public var app = ""
    public var kind = ""
    public var v = 1
    /// When it was made (epoch ms).
    public var made: Int64 = 0
    public var version = ""
    public var device = ""
    public var snapshot = SyncSnapshot()
    public var lock: BackupLock?

    public init() {}

    private enum CodingKeys: String, CodingKey { case app, kind, v, made, version, device, snapshot, lock }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        app = (try? c.decodeIfPresent(String.self, forKey: .app)) ?? ""
        kind = (try? c.decodeIfPresent(String.self, forKey: .kind)) ?? ""
        v = (try? c.decodeIfPresent(Int.self, forKey: .v)) ?? 1
        made = (try? c.decodeIfPresent(Int64.self, forKey: .made)) ?? 0
        version = (try? c.decodeIfPresent(String.self, forKey: .version)) ?? ""
        device = (try? c.decodeIfPresent(String.self, forKey: .device)) ?? ""
        snapshot = try c.decodeIfPresent(SyncSnapshot.self, forKey: .snapshot) ?? SyncSnapshot()
        lock = try? c.decodeIfPresent(BackupLock.self, forKey: .lock)
    }
}

public struct BackupLock: Codable, Sendable {
    public var kdf = ""
    public var rounds = 0
    public var salt = ""
    public var data = ""
}

/// Android's linking data (SyncMerge.kt): playlists, and "parts" by "<kind>|<playlist id>".
public struct SyncSnapshot: Codable, Sendable {
    public var v = 1
    public var deviceId = ""
    public var device = ""
    public var playlists: [SyncedPlaylist] = []
    public var removed: [String: Int64] = [:]
    public var parts: [String: SyncPart] = [:]
    public var progress: [String: Watch] = [:]
    public var progressGone: [String: Int64] = [:]

    public init() {}

    private enum CodingKeys: String, CodingKey { case v, deviceId, device, playlists, removed, parts, progress, progressGone }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func v<T: Decodable>(_ k: CodingKeys, _ d: T) -> T { (try? c.decodeIfPresent(T.self, forKey: k)) ?? d }
        self.v = v(.v, 1)
        deviceId = v(.deviceId, "")
        device = v(.device, "")
        playlists = try c.decodeIfPresent([SyncedPlaylist].self, forKey: .playlists) ?? []
        removed = v(.removed, [:])
        parts = v(.parts, [:])
        progress = v(.progress, [:])
        progressGone = v(.progressGone, [:])
    }
}

public struct SyncedPlaylist: Codable, Sendable {
    public var at: Int64
    public var playlist: Playlist
}

/// One part: only the field for its kind is set. Parts the iPhone has no use for (settings, add-ons) are
/// read past.
public struct SyncPart: Codable, Sendable {
    public var at: Int64 = 0
    public var ids: [String]?
    public var lists: [FavList]?
    public var map: [String: String]?
    /// Whole-app parts (profiles, settings) as Android writes them.
    public var json: JSONValue?

    public init(at: Int64, ids: [String]? = nil, json: JSONValue? = nil) { self.at = at; self.ids = ids; self.json = json }

    private enum CodingKeys: String, CodingKey { case at, ids, lists, map, json }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        at = (try? c.decodeIfPresent(Int64.self, forKey: .at)) ?? 0
        ids = try? c.decodeIfPresent([String].self, forKey: .ids)
        lists = try? c.decodeIfPresent([FavList].self, forKey: .lists)
        map = try? c.decodeIfPresent([String: String].self, forKey: .map)
        json = try? c.decodeIfPresent(JSONValue.self, forKey: .json)
    }
}

/// Any JSON, kept as it came (whole numbers stay whole, as Android's reader wants them).
public enum JSONValue: Codable, Sendable, Equatable {
    case null, bool(Bool), int(Int64), double(Double), string(String), array([JSONValue]), object([String: JSONValue])

    public init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if c.decodeNil() { self = .null }
        else if let b = try? c.decode(Bool.self) { self = .bool(b) }
        else if let i = try? c.decode(Int64.self) { self = .int(i) }
        else if let d = try? c.decode(Double.self) { self = .double(d) }
        else if let s = try? c.decode(String.self) { self = .string(s) }
        else if let a = try? c.decode([JSONValue].self) { self = .array(a) }
        else { self = .object(try c.decode([String: JSONValue].self)) }
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        switch self {
        case .null: try c.encodeNil()
        case .bool(let b): try c.encode(b)
        case .int(let i): try c.encode(i)
        case .double(let d): try c.encode(d)
        case .string(let s): try c.encode(s)
        case .array(let a): try c.encode(a)
        case .object(let o): try c.encode(o)
        }
    }

    /// Through JSON: any Codable value as a JSONValue, and back.
    public static func from<T: Encodable>(_ value: T) -> JSONValue? {
        guard let data = try? JSONEncoder().encode(value) else { return nil }
        return try? JSONDecoder().decode(JSONValue.self, from: data)
    }

    public func decoded<T: Decodable>(_ type: T.Type) -> T? {
        guard let data = try? JSONEncoder().encode(self) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }
}

public enum Backup {
    public static let app = "The Player"
    public static let kind = "backup"
    public static let lockedV = 2
    public static let kdf = "pbkdf2-sha256"
    public static let rounds = 200_000
    public static let minPassword = 6
    static let aad = "The Player backup v2"

    public static let notABackup = "This isn't a backup file of The Player."
    public static let wrongPassword = "That password doesn't open this backup."

    public enum Problem: LocalizedError, Equatable {
        case notABackup, newer, needsPassword, wrongPassword

        public var errorDescription: String? {
            switch self {
            case .notABackup: return Backup.notABackup
            case .newer: return "This backup was made by a newer version of The Player: update the app first."
            case .needsPassword: return "This backup is locked with a password."
            case .wrongPassword: return Backup.wrongPassword
            }
        }
    }

    /// What this iPhone has, as a backup file's text; locked when there is a [password].
    public static func make(
        playlists: [Playlist], watching: Watching, settings: AppSettings,
        device: String, version: String, now: Int64, password: String? = nil, rounds: Int = rounds
    ) throws -> Data {
        var snap = SyncSnapshot()
        snap.device = device
        var parts: [String: SyncPart] = [:]
        let ids = Set(playlists.map(\.id))
        func ours(_ scope: some StringProtocol) -> Bool { ids.contains(String(scope.split(separator: "@", maxSplits: 1).first ?? "")) }
        for p in playlists {
            parts["fav|\(p.id)"] = SyncPart(at: now, ids: watching.favorites[p.id] ?? [])
            parts["recents|\(p.id)"] = SyncPart(at: now, ids: watching.recents[p.id] ?? [])
            parts["hidden|\(p.id)"] = SyncPart(at: now, ids: settings.hiddenGroups[p.id] ?? [])
            parts["locked|\(p.id)"] = SyncPart(at: now, ids: settings.lockedGroups[p.id] ?? [])
            if let kids = settings.kidsGroups[p.id], !kids.isEmpty { parts["kidsg|\(p.id)"] = SyncPart(at: now, ids: kids) }
            if let a = settings.arranged[p.id], !a.isEmpty { parts["arranged|\(p.id)"] = SyncPart(at: now, json: JSONValue.from(a)) }
            if let e = settings.channelEdits[p.id], !e.isEmpty { parts["edits|\(p.id)"] = SyncPart(at: now, json: JSONValue.from(e)) }
            if let f = settings.followed[p.id], !f.isEmpty { parts["followed|\(p.id)"] = SyncPart(at: now, json: JSONValue.from(f)) }
            if let intros = settings.intros[p.id], !intros.isEmpty { parts["intros|\(p.id)"] = SyncPart(at: now, json: JSONValue.from(intros)) }
        }
        // Kids screen time, as Android keeps it, only while kids mode is used here (kids mode itself is
        // each device's own), so restoring this on Android never clears its own limits.
        if settings.kidsMode {
            parts["set|kidsDailyMinutes"] = SyncPart(at: now, json: .int(Int64(settings.kidsDailyMinutes)))
            parts["set|kidsBedtime"] = SyncPart(at: now, json: .int(Int64(settings.kidsBedtime)))
            parts["set|kidsWakeUp"] = SyncPart(at: now, json: .int(Int64(settings.kidsWakeUp)))
        }
        // The OpenSubtitles key and username, as Android shares them (the password stays in this iPhone's Keychain).
        if !settings.osApiKey.isEmpty { parts["set|osApiKey"] = SyncPart(at: now, json: .string(settings.osApiKey)) }
        if !settings.osUser.isEmpty { parts["set|osUser"] = SyncPart(at: now, json: .string(settings.osUser)) }
        // Add-ons' links, as Android keeps them ("set|addons": a list of links).
        if !settings.addons.isEmpty { parts["set|addons"] = SyncPart(at: now, json: .array(settings.addons.map { .string($0) })) }
        // Other profiles' lists, where they have some ("<playlist id>@<profile>").
        for (k, v) in watching.favorites where k.contains("@") && ours(k) && !v.isEmpty { parts["fav|\(k)"] = SyncPart(at: now, ids: v) }
        for (k, v) in watching.recents where k.contains("@") && ours(k) && !v.isEmpty { parts["recents|\(k)"] = SyncPart(at: now, ids: v) }
        // Profiles go only when they are in use here, so restoring this on Android never turns its own off.
        if settings.profilesOn {
            parts["profiles|*"] = SyncPart(at: now, json: JSONValue.from(settings.profiles))
            parts["set|profilesOn"] = SyncPart(at: now, json: .bool(true))
            parts["set|mainProfileName"] = SyncPart(at: now, json: .string(settings.mainProfileName))
        }
        snap.parts = parts
        // A playlist loaded from a file keeps its contents on this device, as on Android: only its name goes.
        snap.playlists = playlists.map { p in
            var shared = p
            if p.type == .m3uFile { shared.url = "" }
            return SyncedPlaylist(at: now, playlist: shared)
        }
        snap.progress = watching.progress.filter { ours($0.key.split(separator: "|", maxSplits: 1).first ?? "") }
        var file = BackupFile()
        file.app = app
        file.kind = kind
        file.made = now
        file.version = version
        file.device = device
        file.snapshot = snap
        let text = try JSONEncoder().encode(file)
        guard let password, !password.isEmpty else { return text }

        let salt = Data((0..<16).map { _ in UInt8.random(in: 0...255) })
        let box = try AES.GCM.seal(text, using: SymmetricKey(data: pbkdf2(password, salt: salt, rounds: rounds)),
                                   authenticating: Data(aad.utf8))
        guard let sealed = box.combined else { throw Problem.notABackup }
        var locked = BackupFile()
        locked.app = app
        locked.kind = kind
        locked.v = lockedV
        locked.made = now
        locked.version = version
        locked.device = device
        locked.lock = BackupLock(kdf: kdf, rounds: rounds, salt: salt.base64EncodedString(), data: sealed.base64EncodedString())
        return try JSONEncoder().encode(locked)
    }

    /// The file's outside (when and where it was made, whether it's locked).
    public static func outside(_ data: Data) throws -> BackupFile {
        var d = data
        if d.starts(with: [0xEF, 0xBB, 0xBF]) { d = d.dropFirst(3) }
        guard let b = try? JSONDecoder().decode(BackupFile.self, from: d), b.app == app, b.kind == kind else {
            throw Problem.notABackup
        }
        if b.v > lockedV || (b.v == lockedV && b.lock?.kdf != kdf) { throw Problem.newer }
        return b
    }

    public static func isLocked(_ b: BackupFile) -> Bool { b.v == lockedV && b.lock != nil }

    /// Reads a backup; a locked one needs its [password] and comes back unlocked.
    public static func read(_ data: Data, password: String? = nil) throws -> BackupFile {
        let b = try outside(data)
        guard isLocked(b), let lock = b.lock else { return b }
        guard let password, !password.isEmpty else { throw Problem.needsPassword }
        let plain: Data
        do {
            guard let salt = Data(base64Encoded: lock.salt, options: .ignoreUnknownCharacters),
                  let sealed = Data(base64Encoded: lock.data, options: .ignoreUnknownCharacters) else { throw Problem.wrongPassword }
            let key = pbkdf2(password, salt: salt, rounds: min(max(lock.rounds, 1), 10_000_000))
            plain = try AES.GCM.open(AES.GCM.SealedBox(combined: sealed), using: SymmetricKey(data: key), authenticating: Data(aad.utf8))
        } catch {
            throw Problem.wrongPassword
        }
        let inner = try outside(plain)
        if isLocked(inner) { throw Problem.notABackup }
        return inner
    }

    /// "3 playlists, 12 favourites" for the screen.
    public static func summary(_ b: BackupFile) -> String {
        let n = b.snapshot.playlists.count
        let favs = b.snapshot.parts.filter { $0.key.hasPrefix("fav|") }.values.reduce(0) { $0 + ($1.ids?.count ?? 0) }
        var parts = ["\(n) playlist" + (n == 1 ? "" : "s")]
        if favs > 0 { parts.append("\(favs) favourite" + (favs == 1 ? "" : "s")) }
        let links = Self.addons(b).count
        if links > 0 { parts.append("\(links) add-on" + (links == 1 ? "" : "s")) }
        return parts.joined(separator: ", ")
    }

    /// "ThePlayer-backup-2026-12-13.json", as Android names it.
    public static func fileName(_ now: Int64) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return "ThePlayer-backup-" + f.string(from: Date(timeIntervalSince1970: Double(now) / 1000)) + ".json"
    }

    /// The playlists of [b] as a bundle (the main profile's parts), to join what is here by the Wi-Fi copy's
    /// rules. A playlist from a file comes without its contents, so it is left out, as on Android.
    public static func bundle(_ b: BackupFile) -> SyncBundle {
        var out = SyncBundle(device: b.device, createdAt: b.made)
        out.playlists = b.snapshot.playlists.map { SyncPlaylist(playlist: $0.playlist) }
        for (key, part) in b.snapshot.parts {
            let bits = key.split(separator: "|", maxSplits: 1).map(String.init)
            guard bits.count == 2, !bits[1].contains("@"), let ids = part.ids else { continue }
            switch bits[0] {
            case "fav": out.favorites[bits[1]] = ids
            case "hidden": out.hiddenGroups[bits[1]] = ids
            default: break
            }
        }
        return out
    }

    /// A part's ids by its scope ("<playlist id>" or "<playlist id>@<profile>") for one kind ("fav", "recents").
    public static func ids(_ b: BackupFile, _ kind: String) -> [String: [String]] {
        var out: [String: [String]] = [:]
        for (key, part) in b.snapshot.parts where key.hasPrefix(kind + "|") {
            if let ids = part.ids { out[String(key.dropFirst(kind.count + 1))] = ids }
        }
        return out
    }

    /// Each playlist's own order ("arranged|<playlist>").
    public static func arranged(_ b: BackupFile) -> [String: Arrangement] {
        var out: [String: Arrangement] = [:]
        for (key, part) in b.snapshot.parts where key.hasPrefix("arranged|") {
            if let a = part.json?.decoded(Arrangement.self) { out[String(key.dropFirst(9))] = a }
        }
        return out
    }

    /// Each playlist's channels renamed or given another picture ("edits|<playlist>").
    public static func edits(_ b: BackupFile) -> [String: [String: ChannelEdit]] {
        var out: [String: [String: ChannelEdit]] = [:]
        for (key, part) in b.snapshot.parts where key.hasPrefix("edits|") {
            if let e = part.json?.decoded([String: ChannelEdit].self) { out[String(key.dropFirst(6))] = e }
        }
        return out
    }

    /// Each playlist's followed series ("followed|<playlist>").
    public static func followed(_ b: BackupFile) -> [String: [FollowedSeries]] {
        var out: [String: [FollowedSeries]] = [:]
        for (key, part) in b.snapshot.parts where key.hasPrefix("followed|") {
            if let l = part.json?.decoded([FollowedSeries].self) { out[String(key.dropFirst(9))] = l }
        }
        return out
    }

    /// Each playlist's learned intros ("intros|<playlist>": show -> intro).
    public static func intros(_ b: BackupFile) -> [String: [String: Intro]] {
        var out: [String: [String: Intro]] = [:]
        for (key, part) in b.snapshot.parts where key.hasPrefix("intros|") {
            if let m = part.json?.decoded([String: Intro].self) { out[String(key.dropFirst(7))] = m }
        }
        return out
    }

    /// The other profiles the backup has.
    public static func profiles(_ b: BackupFile) -> [Profile] {
        b.snapshot.parts["profiles|*"]?.json?.decoded([Profile].self) ?? []
    }

    /// A whole-number setting ("set|<name>"), however the file wrote it.
    public static func intSetting(_ b: BackupFile, _ name: String) -> Int? {
        switch setting(b, name) {
        case .int(let i)?: return Int(i)
        case .double(let d)? where d.isFinite: return Int(d)
        default: return nil
        }
    }

    /// The add-ons' links in a backup (Android's "set|addons"), each as Addons.normalize reads it.
    public static func addons(_ b: BackupFile) -> [String] {
        guard case .array(let list)? = setting(b, "addons") else { return [] }
        var out: [String] = []
        for case .string(let link) in list {
            if let base = Addons.normalize(link), !out.contains(base) { out.append(base) }
        }
        return out
    }

    /// A shared setting's value as Android keeps it ("set|<name>").
    public static func setting(_ b: BackupFile, _ name: String) -> JSONValue? { b.snapshot.parts["set|\(name)"]?.json }

    /// PBKDF2-HMAC-SHA256, 32 bytes (an empty password counts as one zero byte, as on Android).
    static func pbkdf2(_ password: String, salt: Data, rounds: Int) -> Data {
        var pw = Array(password.utf8).map { CChar(bitPattern: $0) }
        if pw.isEmpty { pw = [0] }
        var out = [UInt8](repeating: 0, count: 32)
        let saltBytes = [UInt8](salt)
        _ = CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), pw, pw.count, saltBytes, saltBytes.count,
                                 CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(rounds), &out, out.count)
        return Data(out)
    }
}

extension Watching {
    /// Where films were left on another device: kept where it is newer than what's here.
    public mutating func mergeProgress(_ theirs: [String: Watch]) {
        for (key, w) in theirs.sorted(by: { $0.value.at < $1.value.at }) {
            if let mine = progress[key], mine.at >= w.at { continue }
            progressOrder.removeAll { $0 == key }
            progress[key] = w
            progressOrder.append(key)
        }
        while progressOrder.count > 300 { progress[progressOrder.removeFirst()] = nil }
    }

    /// Recently watched from another device after this one's, 40 at most.
    public mutating func mergeRecents(_ playlistId: String, _ theirs: [String]) {
        var seen = Set<String>()
        recents[playlistId] = Array(((recents[playlistId] ?? []) + theirs).filter { seen.insert($0).inserted }.prefix(40))
    }
}
