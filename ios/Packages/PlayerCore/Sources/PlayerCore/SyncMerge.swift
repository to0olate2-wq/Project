import Foundation

/// Linked devices kept in step by themselves, by Android's rules (SyncMerge.kt): each part of each playlist (the playlist,
/// favourites, recently watched, hidden, locked and Kids groups, your order, renamed channels, followed series, intros)
/// carries when it last changed and the newer one wins; Continue watching goes entry by entry; what was removed leaves a
/// dated mark so another device doesn't bring it back. The iPhone finds what changed here by comparing each part with how
/// it was the last time it looked.
public struct SyncMeta: Codable, Equatable, Sendable {
    /// This iPhone, for the others to tell it apart.
    public var deviceId = ""
    /// The devices it has synced with: id -> name and when.
    public var peers: [String: Peer] = [:]
    /// "<part>|<playlist id>[@<profile>]" -> when it last changed.
    public var stamps: [String: Int64] = [:]
    public var removed: [String: Int64] = [:]
    public var progressGone: [String: Int64] = [:]
    /// A playlist's id here -> the id the others know it by, where they differ.
    public var alias: [String: String] = [:]
    /// Each part as it was when it was last looked at.
    public var seen: [String: String] = [:]
    public var seenPlaylists: [String] = []
    public var seenProgress: [String] = []
    /// Linked, but nothing swapped yet: the first time both sides are joined, neither replaces the other.
    public var first = true

    public struct Peer: Codable, Equatable, Sendable {
        public var name: String
        public var lastSync: Int64
        public init(name: String, lastSync: Int64) { self.name = name; self.lastSync = lastSync }
    }

    public init(deviceId: String = "") { self.deviceId = deviceId }
}

/// What syncs.
public struct SyncState: Equatable, Sendable {
    public var playlists: [Playlist]
    public var watching: Watching
    public var settings: AppSettings

    public init(playlists: [Playlist], watching: Watching, settings: AppSettings) {
        self.playlists = playlists; self.watching = watching; self.settings = settings
    }
}

public enum SyncMerge {
    static let keepMarks: Int64 = 60 * 86_400_000
    /// The parts of a playlist this iPhone has, and the ones kept for each profile.
    static let parts: Set<String> = ["fav", "recents", "hidden", "locked", "kidsg", "arranged", "edits", "followed", "intros"]
    static let perProfile: Set<String> = ["fav", "recents"]

    static func hash(_ p: SyncPart) -> String {
        let e = JSONEncoder()
        e.outputFormatting = .sortedKeys
        var q = p
        q.at = 0
        var h: UInt64 = 0xcbf2_9ce4_8422_2325
        for b in (try? e.encode(q)) ?? Data() { h = (h ^ UInt64(b)) &* 0x100_0000_01b3 }
        return String(h, radix: 36)
    }

    private static func base(_ scope: String) -> String { String(scope.split(separator: "@", maxSplits: 1).first ?? "") }
    private static func rest(_ scope: String) -> String { String(scope.dropFirst(base(scope).count)) }
    static func syncId(_ m: SyncMeta, _ id: String) -> String { m.alias[id] ?? id }
    private static func syncScope(_ m: SyncMeta, _ scope: String) -> String { syncId(m, base(scope)) + rest(scope) }
    private static func split(_ key: String) -> (String, String) {
        let bits = key.split(separator: "|", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        return (bits.first ?? "", bits.count > 1 ? bits[1] : "")
    }

    /// Everything here that syncs, by this iPhone's own ids (undated).
    static func local(_ s: SyncState) -> [String: SyncPart] {
        var out: [String: SyncPart] = [:]
        let ids = Set(s.playlists.map(\.id)), set = s.settings
        for p in s.playlists {
            let id = p.id
            out["fav|\(id)"] = SyncPart(at: 0, ids: s.watching.favorites[id] ?? [])
            out["recents|\(id)"] = SyncPart(at: 0, ids: s.watching.recents[id] ?? [])
            out["hidden|\(id)"] = SyncPart(at: 0, ids: set.hiddenGroups[id] ?? [])
            out["locked|\(id)"] = SyncPart(at: 0, ids: set.lockedGroups[id] ?? [])
            out["kidsg|\(id)"] = SyncPart(at: 0, ids: set.kidsGroups[id] ?? [])
            out["arranged|\(id)"] = SyncPart(at: 0, json: .from(set.arranged[id] ?? Arrangement()))
            out["edits|\(id)"] = SyncPart(at: 0, json: .from(set.channelEdits[id] ?? [:]))
            out["followed|\(id)"] = SyncPart(at: 0, json: .from(set.followed[id] ?? []))
            out["intros|\(id)"] = SyncPart(at: 0, json: .from(set.intros[id] ?? [:]))
        }
        for (k, v) in s.watching.favorites where k.contains("@") && ids.contains(base(k)) { out["fav|\(k)"] = SyncPart(at: 0, ids: v) }
        for (k, v) in s.watching.recents where k.contains("@") && ids.contains(base(k)) { out["recents|\(k)"] = SyncPart(at: 0, ids: v) }
        out["profiles|*"] = SyncPart(at: 0, json: .from(set.profiles))
        out["alerts|*"] = SyncPart(at: 0, ids: set.alertWords)
        out["set|profilesOn"] = SyncPart(at: 0, json: .bool(set.profilesOn))
        out["set|mainProfileName"] = SyncPart(at: 0, json: .string(set.mainProfileName))
        out["set|pin"] = SyncPart(at: 0, json: .string(set.pin))
        out["set|kidsDailyMinutes"] = SyncPart(at: 0, json: .int(Int64(set.kidsDailyMinutes)))
        out["set|kidsBedtime"] = SyncPart(at: 0, json: .int(Int64(set.kidsBedtime)))
        out["set|kidsWakeUp"] = SyncPart(at: 0, json: .int(Int64(set.kidsWakeUp)))
        return out
    }

    /// Whether a part has anything in it (a setting: anything but how it comes).
    static func hasData(_ key: String, _ p: SyncPart) -> Bool {
        if key.hasPrefix("set|") {
            let d = local(SyncState(playlists: [], watching: Watching(), settings: AppSettings()))[key]?.json
            return p.json != nil && p.json != d
        }
        if key.hasPrefix("arranged|") { return !(p.json?.decoded(Arrangement.self)?.isEmpty ?? true) }
        if let ids = p.ids { return !ids.isEmpty }
        switch p.json {
        case .object(let o)?: return !o.isEmpty
        case .array(let a)?: return !a.isEmpty
        default: return false
        }
    }

    /// Dates what changed here since the last look. True when something did.
    @discardableResult
    public static func note(_ m: inout SyncMeta, _ s: SyncState, now: Int64) -> Bool {
        let before = (m.stamps, m.removed, m.progressGone)
        for (key, part) in local(s) {
            let h = hash(part)
            guard m.seen[key] != h else { continue }
            if m.seen[key] != nil || hasData(key, part) { m.stamps[key] = now }
            m.seen[key] = h
        }
        for p in s.playlists {
            let key = "pl|\(p.id)", h = hash(SyncPart(at: 0, json: .from(p)))
            if m.seen[key] != h { m.stamps[key] = now; m.seen[key] = h }
        }
        let ids = Set(s.playlists.map(\.id))
        for id in m.seenPlaylists where !ids.contains(id) {
            m.removed[syncId(m, id)] = now
            drop(&m, id)
        }
        m.seenPlaylists = s.playlists.map(\.id)
        // An entry gone from Continue watching was cleared by hand; near the most that is kept, it only made room.
        if s.watching.progress.count < 290 {
            for key in m.seenProgress where s.watching.progress[key] == nil {
                let (scope, item) = split(key)
                if ids.contains(base(scope)) { m.progressGone[syncScope(m, scope) + "|" + item] = now }
            }
        }
        m.seenProgress = Array(s.watching.progress.keys)
        return before.0 != m.stamps || before.1 != m.removed || before.2 != m.progressGone
    }

    private static func drop(_ m: inout SyncMeta, _ id: String) {
        func mine(_ key: String) -> Bool {
            let (kind, scope) = split(key)
            return (parts.contains(kind) || kind == "pl") && base(scope) == id
        }
        m.stamps = m.stamps.filter { !mine($0.key) }
        m.seen = m.seen.filter { !mine($0.key) }
        m.alias[id] = nil
    }

    /// What this iPhone sends (after [note]).
    public static func snapshot(_ m: SyncMeta, _ s: SyncState, device: String) -> SyncSnapshot {
        var out = SyncSnapshot()
        out.deviceId = m.deviceId
        out.device = device
        // Before anything was swapped the other side keeps what it has: this side joins the two and sends that.
        func at(_ key: String) -> Int64 { m.first ? 0 : (m.stamps[key] ?? 0) }
        let ids = Set(s.playlists.map(\.id))
        for (key, var part) in local(s) {
            let (kind, scope) = split(key)
            part.at = at(key)
            out.parts[parts.contains(kind) ? "\(kind)|\(syncScope(m, scope))" : key] = part
        }
        out.playlists = s.playlists.map { p in
            var shared = p
            shared.id = syncId(m, p.id)
            if p.type == .m3uFile { shared.url = "" }
            shared.sources = p.sources.map { syncId(m, $0) }
            return SyncedPlaylist(at: m.first ? 1 : (m.stamps["pl|\(p.id)"] ?? 0), playlist: shared)
        }
        out.removed = m.removed
        for (key, w) in s.watching.progress {
            let (scope, item) = split(key)
            if ids.contains(base(scope)) { out.progress[syncScope(m, scope) + "|" + item] = w }
        }
        out.progressGone = m.progressGone
        return out
    }

    static func sameSource(_ a: Playlist, _ b: Playlist) -> Bool {
        a.type == b.type && a.type != .m3uFile && a.username == b.username && a.mac == b.mac
            && BundleMerge.trimSlash(a.url).caseInsensitiveCompare(BundleMerge.trimSlash(b.url)) == .orderedSame
    }

    /// Takes in what a linked device sent.
    public static func merge(_ m: inout SyncMeta, _ s: SyncState, _ r: SyncSnapshot, now: Int64) -> SyncState {
        var out = s
        let joining = m.first
        for (k, t) in r.removed where t > (m.removed[k] ?? 0) { m.removed[k] = t }
        // The other device's id -> the id here.
        var here: [String: String] = [:]
        var fresh = Set<String>(), combined: [String: [String]] = [:]
        for rp in r.playlists {
            let rid = rp.playlist.id
            var i = out.playlists.firstIndex { syncId(m, $0.id) == rid }
            if i == nil {
                let used = Set(here.values)
                // Set up on both by hand: one playlist from now on, known by the smaller of its two ids.
                i = out.playlists.firstIndex { sameSource($0, rp.playlist) && !used.contains($0.id) }
                if let i {
                    let mine = out.playlists[i].id
                    if rid < syncId(m, mine) { m.alias[mine] = rid == mine ? nil : rid }
                }
            }
            if let i {
                let old = out.playlists[i]
                here[rid] = old.id
                if rp.at > (joining ? 0 : (m.stamps["pl|\(old.id)"] ?? 0)) {
                    var p = rp.playlist
                    p.id = old.id
                    if old.type == .m3uFile { p.url = old.url }
                    if p.isCombined { combined[p.id] = p.sources }
                    out.playlists[i] = p
                    m.stamps["pl|\(old.id)"] = rp.at
                }
            } else {
                if rp.playlist.type == .m3uFile && !rp.playlist.isCombined { continue }
                if (m.removed[rid] ?? -1) >= rp.at { continue }
                out.playlists.append(rp.playlist)
                if rp.playlist.isCombined { combined[rid] = rp.playlist.sources }
                m.stamps["pl|\(rid)"] = rp.at
                here[rid] = rid
                fresh.insert(rid)
            }
        }
        // Removed there after its last change here.
        for p in out.playlists {
            guard !joining, let t = m.removed[syncId(m, p.id)], t > (m.stamps["pl|\(p.id)"] ?? 0) else { continue }
            out.playlists.removeAll { $0.id == p.id }
            out.watching.forget(p.id)
            out.settings.forget(p.id)
            here = here.filter { $0.value != p.id }
            drop(&m, p.id)
        }
        let known = Dictionary(out.playlists.map { (syncId(m, $0.id), $0.id) }, uniquingKeysWith: { a, _ in a })
        func localId(_ sid: String) -> String? { here[sid] ?? known[sid] }
        for (id, theirs) in combined {
            guard let i = out.playlists.firstIndex(where: { $0.id == id }) else { continue }
            let mapped = theirs.compactMap(localId)
            out.playlists[i].sources = mapped.isEmpty ? theirs : mapped
        }

        let mineNow = local(out)
        // Profiles before what belongs to them.
        for key in ["profiles|*", "alerts|*"] + r.parts.keys.filter({ $0 != "profiles|*" && $0 != "alerts|*" }).sorted() {
            guard let part = r.parts[key] else { continue }
            let (kind, target) = split(key)
            var mine = key
            if parts.contains(kind) {
                guard let id = localId(base(target)) else { continue }
                let profile = rest(target)
                if !profile.isEmpty {
                    let known = profile == "@" + KIDS_PROFILE || out.settings.profiles.contains { "@" + $0.id == profile }
                    guard perProfile.contains(kind), known else { continue }
                }
                mine = "\(kind)|\(id)\(profile)"
            }
            let was = mineNow[mine]
            guard was != nil || parts.contains(kind) else { continue } // a setting the iPhone doesn't share
            let stamp = joining ? 0 : (m.stamps[mine] ?? 0)
            let empty = !(was.map { hasData(mine, $0) } ?? false)
            let isNew = fresh.contains(base(split(mine).1))
            // A removed PIN isn't removed here while kids mode is on.
            if key == "set|pin", out.settings.kidsMode, part.json == .string("") { continue }
            if joining && !isNew && !empty {
                join(&out, kind, split(mine).1, part)
            } else if isNew || part.at > stamp || (stamp == 0 && empty && hasData(mine, part)) {
                put(&out, kind, split(mine).1, part)
                if part.at > 0 { m.stamps[mine] = part.at }
            }
        }
        let profiles = Set(out.settings.profiles.map(\.id) + [KIDS_PROFILE])
        for p in s.settings.profiles where !profiles.contains(p.id) { out.watching.forgetProfile(p.id) }

        // Continue watching, entry by entry.
        for (k, t) in r.progressGone where t > (m.progressGone[k] ?? 0) { m.progressGone[k] = t }
        func localKey(_ key: String) -> String? {
            let (scope, item) = split(key)
            guard let id = localId(base(scope)) else { return nil }
            let profile = rest(scope)
            if !profile.isEmpty && !profiles.contains(String(profile.dropFirst())) { return nil }
            return "\(id)\(profile)|\(item)"
        }
        var progress = out.watching.progress
        for (k, w) in r.progress {
            guard let lk = localKey(k), w.at > (m.progressGone[k] ?? -1) else { continue }
            if let mine = progress[lk], mine.at >= w.at { continue }
            progress[lk] = w
        }
        for (k, t) in m.progressGone {
            if let lk = localKey(k), let w = progress[lk], w.at < t { progress[lk] = nil }
        }
        if progress != out.watching.progress {
            let order = progress.sorted { $0.value.at != $1.value.at ? $0.value.at < $1.value.at : $0.key < $1.key }.suffix(300)
            out.watching.progress = Dictionary(uniqueKeysWithValues: order.map { ($0.key, $0.value) })
            out.watching.progressOrder = order.map(\.key)
        }

        if !r.deviceId.isEmpty { m.peers[r.deviceId] = SyncMeta.Peer(name: r.device, lastSync: now) }
        m.removed = m.removed.filter { now - $0.value < keepMarks }
        m.progressGone = m.progressGone.filter { now - $0.value < keepMarks }
        m.first = false
        settle(&m, out, joined: joining ? r : nil, now: now)
        return out
    }

    /// Everything as it is now has been looked at; what joining two devices changed is new for the others.
    private static func settle(_ m: inout SyncMeta, _ s: SyncState, joined r: SyncSnapshot?, now: Int64) {
        for (key, part) in local(s) {
            let h = hash(part)
            if let r {
                let (kind, scope) = split(key)
                let theirs = r.parts[parts.contains(kind) ? "\(kind)|\(syncScope(m, scope))" : key]
                if theirs.map({ hash($0) }) != h && hasData(key, part) { m.stamps[key] = now }
            }
            m.seen[key] = h
        }
        for p in s.playlists { m.seen["pl|\(p.id)"] = hash(SyncPart(at: 0, json: .from(p))) }
        if let r {
            let sent = Set(r.playlists.map(\.playlist.id))
            for p in s.playlists where !sent.contains(syncId(m, p.id)) { m.stamps["pl|\(p.id)"] = now }
        }
        m.seenPlaylists = s.playlists.map(\.id)
        m.seenProgress = Array(s.watching.progress.keys)
    }

    /// The other device's part in place of this one's.
    private static func put(_ s: inout SyncState, _ kind: String, _ scope: String, _ p: SyncPart) {
        switch kind {
        case "fav": if let v = p.ids { s.watching.favorites[scope] = v }
        case "recents": if let v = p.ids { s.watching.recents[scope] = Array(v.prefix(40)) }
        case "hidden": if let v = p.ids { s.settings.hiddenGroups[scope] = v.isEmpty ? nil : v }
        case "locked": if let v = p.ids { s.settings.lockedGroups[scope] = v.isEmpty ? nil : v }
        case "kidsg": if let v = p.ids { s.settings.kidsGroups[scope] = v.isEmpty ? nil : v }
        case "arranged": if let v = p.json?.decoded(Arrangement.self) { s.settings.arranged[scope] = v.isEmpty ? nil : v }
        case "edits": if let v = p.json?.decoded([String: ChannelEdit].self) { s.settings.channelEdits[scope] = v.isEmpty ? nil : v }
        case "followed": if let v = p.json?.decoded([FollowedSeries].self) { s.settings.followed[scope] = v.isEmpty ? nil : v }
        case "intros": if let v = p.json?.decoded([String: Intro].self) { s.settings.intros[scope] = v.isEmpty ? nil : v }
        case "profiles": if let v = p.json?.decoded([Profile].self) { s.settings.profiles = v }
        case "alerts": if let v = p.ids { s.settings.alertWords = v }
        case "set":
            func whole() -> Int? {
                switch p.json {
                case .int(let i)?: return Int(exactly: i)
                case .double(let d)? where d.isFinite && abs(d) < 1e9: return Int(d)
                default: return nil
                }
            }
            switch (scope, p.json) {
            case ("profilesOn", .bool(let b)?): s.settings.profilesOn = b
            case ("mainProfileName", .string(let t)?): if !t.isEmpty { s.settings.mainProfileName = t }
            case ("pin", .string(let t)?): if t.isEmpty || ((4...8).contains(t.count) && t.allSatisfy(\.isNumber)) { s.settings.pin = t }
            case ("kidsDailyMinutes", _): if let v = whole(), v >= 0 { s.settings.kidsDailyMinutes = v }
            case ("kidsBedtime", _): if let v = whole(), v < 1440 { s.settings.kidsBedtime = max(v, -1) }
            case ("kidsWakeUp", _): if let v = whole(), (0 ..< 1440).contains(v) { s.settings.kidsWakeUp = v }
            default: break
            }
        default: break
        }
    }

    /// The first time two devices meet: what both have, together.
    private static func join(_ s: inout SyncState, _ kind: String, _ scope: String, _ p: SyncPart) {
        func both(_ a: [String]?, _ b: [String]?) -> [String] { BundleMerge.unique((a ?? []) + (b ?? [])) }
        switch kind {
        case "fav": s.watching.favorites[scope] = both(s.watching.favorites[scope], p.ids)
        case "recents": s.watching.mergeRecents(scope, p.ids ?? [])
        case "hidden": s.settings.hiddenGroups[scope] = both(s.settings.hiddenGroups[scope], p.ids)
        case "locked": s.settings.lockedGroups[scope] = both(s.settings.lockedGroups[scope], p.ids)
        case "kidsg": s.settings.kidsGroups[scope] = both(s.settings.kidsGroups[scope], p.ids)
        case "edits":
            if let v = p.json?.decoded([String: ChannelEdit].self) {
                s.settings.channelEdits[scope] = v.merging(s.settings.channelEdits[scope] ?? [:]) { _, ours in ours }
            }
        case "followed":
            if let v = p.json?.decoded([FollowedSeries].self) { s.settings.followed[scope] = Follow.merged(s.settings.followed[scope] ?? [], v) }
        case "intros":
            if let v = p.json?.decoded([String: Intro].self) {
                s.settings.intros[scope] = v.merging(s.settings.intros[scope] ?? [:]) { _, ours in ours }
            }
        case "alerts": s.settings.alertWords = both(s.settings.alertWords, p.ids)
        case "profiles":
            for x in p.json?.decoded([Profile].self) ?? [] where !s.settings.profiles.contains(where: { $0.id == x.id }) && s.settings.profiles.count < Profile.most {
                s.settings.profiles.append(x)
            }
        default: break // your order and single settings: this iPhone's own stay
        }
    }
}
