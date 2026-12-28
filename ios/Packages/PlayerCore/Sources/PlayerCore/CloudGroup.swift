#if canImport(CryptoKit) && canImport(Compression)
import CryptoKit
import Foundation

/// Kept in step through a folder of the person's own iCloud Drive: each device keeps one closed file there with what it has
/// ("<device>.device"), and joins the others' by the rules linked devices use (SyncMerge). "theplayer.sync" says how the
/// key is made from the code; the code itself is in no file.
public struct CloudGroup: Codable, Sendable {
    public static let file = "theplayer.sync", ending = ".device"

    public var v = 1
    public var salt: String
    public var rounds: Int
    /// A word closed with the key: whether a code is the right one.
    public var check: String

    private static let word = Data("The Player".utf8)
    /// Letters and numbers that aren't taken for one another.
    static let letters = Array("23456789ABCDEFGHJKMNPQRSTUVWXYZ")

    /// Twelve of them, "K7QM-2XRD-9HTA": too many to try them all.
    public static func newCode() -> String {
        shown(String((0 ..< 12).map { _ in letters.randomElement()! }))
    }

    /// As it is typed: in fours, small letters and spaces don't matter.
    public static func shown(_ text: String) -> String {
        let c = Array(clean(text))
        return stride(from: 0, to: c.count, by: 4).map { String(c[$0 ..< min($0 + 4, c.count)]) }.joined(separator: "-")
    }

    public static func clean(_ text: String) -> String { String(text.uppercased().filter { letters.contains($0) }.prefix(12)) }

    /// A new group and its key.
    public static func make(_ code: String, rounds: Int = 200_000) throws -> (group: CloudGroup, key: String) {
        let salt = Data((0 ..< 16).map { _ in UInt8.random(in: 0 ... 255) })
        let key = Backup.pbkdf2(clean(code), salt: salt, rounds: rounds)
        guard let box = try AES.GCM.seal(word, using: SymmetricKey(data: key)).combined else { throw SyncError("Couldn't close it") }
        return (CloudGroup(salt: salt.base64EncodedString(), rounds: rounds, check: box.base64EncodedString()), key.base64EncodedString())
    }

    /// The key [code] gives, or nil when it isn't this group's.
    public func key(_ code: String) -> String? {
        guard let s = Data(base64Encoded: salt), let c = Data(base64Encoded: check), let box = try? AES.GCM.SealedBox(combined: c) else { return nil }
        let k = Backup.pbkdf2(Self.clean(code), salt: s, rounds: min(max(rounds, 1), 5_000_000))
        guard (try? AES.GCM.open(box, using: SymmetricKey(data: k))) == Self.word else { return nil }
        return k.base64EncodedString()
    }
}

/// What a device's file holds.
public struct CloudNote: Codable, Sendable {
    public var at: Int64
    public var snapshot: SyncSnapshot
    public init(at: Int64, snapshot: SyncSnapshot) { self.at = at; self.snapshot = snapshot }

    /// One not written for this long says nothing any more: it could bring back what was removed since (the marks for that
    /// are kept 60 days).
    public static let old: Int64 = 45 * 86_400_000
}

extension LinkSeal {
    public func pack(_ n: CloudNote) throws -> Data { try close(JSONEncoder().encode(n)) }
    public func note(_ data: Data) throws -> CloudNote { try JSONDecoder().decode(CloudNote.self, from: opened(data)) }
}
#endif

import Foundation

extension SyncSnapshot {
    /// The same without some playlists (by the ids the devices share), and nothing said of them, their removal included.
    public func without(_ ids: Set<String>) -> SyncSnapshot {
        guard !ids.isEmpty else { return self }
        func theirs(_ scope: Substring) -> Bool { ids.contains(String(scope.prefix { $0 != "@" && $0 != "|" })) }
        var out = self
        out.playlists.removeAll { ids.contains($0.playlist.id) }
        out.removed = removed.filter { !ids.contains($0.key) }
        out.parts = parts.filter { k, _ in !(k.firstIndex(of: "|").map { theirs(k[k.index(after: $0)...]) } ?? false) }
        out.progress = progress.filter { !theirs($0.key[...]) }
        out.progressGone = progressGone.filter { !theirs($0.key[...]) }
        return out
    }
}

extension SyncMeta {
    /// The id the other devices know a playlist here by.
    public func shared(_ id: String) -> String { alias[id] ?? id }
}
