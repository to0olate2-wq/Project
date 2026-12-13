import Foundation

/// A channel renamed or given another picture by hand (as Android's `ChannelEdit`).
public struct ChannelEdit: Codable, Equatable, Sendable {
    public var name: String
    public var logo: String

    public init(name: String = "", logo: String = "") { self.name = name; self.logo = logo }

    public var isEmpty: Bool { name.blank && logo.blank }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        logo = (try? c.decodeIfPresent(String.self, forKey: .logo)) ?? ""
    }

    private enum CodingKeys: String, CodingKey { case name, logo }
}

/// A playlist's own order (as Android's `Arrangement`): the groups and channels listed come first, in this
/// order; the rest, and anything new from the provider, follow in the playlist's own order.
public struct Arrangement: Codable, Equatable, Sendable {
    /// "LIVE", "MOVIE", "SERIES" -> group names.
    public var groups: [String: [String]]
    /// "<kind>|<group>" -> channel ids.
    public var channels: [String: [String]]

    public init(groups: [String: [String]] = [:], channels: [String: [String]] = [:]) {
        self.groups = groups; self.channels = channels
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        groups = (try? c.decodeIfPresent([String: [String]].self, forKey: .groups)) ?? [:]
        channels = (try? c.decodeIfPresent([String: [String]].self, forKey: .channels)) ?? [:]
    }

    private enum CodingKeys: String, CodingKey { case groups, channels }

    public var isEmpty: Bool { groups.values.allSatisfy(\.isEmpty) && channels.values.allSatisfy(\.isEmpty) }

    public static func channelsKey(_ kind: Kind, _ group: String) -> String { kind.rawValue + "|" + group }

    /// What to keep of a whole new [order]: only its start, up to where the rest already follows the playlist's own
    /// order ([natural]: each item's place in the playlist).
    public static func trimmed<T: Hashable>(_ order: [T], natural: [T: Int]) -> [T] {
        var k = order.count
        while k > 0 {
            guard let here = natural[order[k - 1]] else { break }
            let next = k < order.count ? natural[order[k]] ?? Int.max : Int.max
            if here > next { break }
            k -= 1
        }
        return Array(order[..<k])
    }
}

public enum Arrange {
    /// [list] with the chosen order: groups listed first, then the rest as they came; in each group, the
    /// channels listed first. Kinds keep their own groups apart.
    public static func apply(_ list: [Channel], _ a: Arrangement) -> [Channel] {
        guard !a.isEmpty else { return list }
        var out: [Channel] = []
        out.reserveCapacity(list.count)
        for kind in Kind.allCases {
            let mine = list.filter { $0.kind == kind }
            if mine.isEmpty { continue }
            var byGroup: [String: [Channel]] = [:]
            var natural: [String] = []
            for ch in mine {
                if byGroup[ch.group] == nil { natural.append(ch.group) }
                byGroup[ch.group, default: []].append(ch)
            }
            let first = (a.groups[kind.rawValue] ?? []).filter { byGroup[$0] != nil }
            let chosen = Set(first)
            for g in first + natural.filter({ !chosen.contains($0) }) {
                out += ordered(byGroup[g] ?? [], a.channels[Arrangement.channelsKey(kind, g)] ?? [])
            }
        }
        return out
    }

    private static func ordered(_ items: [Channel], _ ids: [String]) -> [Channel] {
        guard !ids.isEmpty else { return items }
        let place = Dictionary(ids.enumerated().map { ($1, $0) }, uniquingKeysWith: { a, _ in a })
        let firstOnes = items.filter { place[$0.id] != nil }.sorted { place[$0.id]! < place[$1.id]! }
        return firstOnes + items.filter { place[$0.id] == nil }
    }

    /// The arrangement after [order] (the whole new order of [kind]'s groups) was chosen.
    public static func settingGroups(_ a: Arrangement, _ kind: Kind, _ order: [String], natural: [String]) -> Arrangement {
        var a = a
        let place = Dictionary(natural.enumerated().map { ($1, $0) }, uniquingKeysWith: { x, _ in x })
        let keep = Arrangement.trimmed(order, natural: place)
        a.groups[kind.rawValue] = keep.isEmpty ? nil : keep
        return a
    }

    /// The arrangement after [order] (the whole new order of a group's channel ids) was chosen.
    public static func settingChannels(_ a: Arrangement, _ kind: Kind, _ group: String, _ order: [String],
                                       natural: [String]) -> Arrangement {
        var a = a
        let place = Dictionary(natural.enumerated().map { ($1, $0) }, uniquingKeysWith: { x, _ in x })
        let keep = Arrangement.trimmed(order, natural: place)
        a.channels[Arrangement.channelsKey(kind, group)] = keep.isEmpty ? nil : keep
        return a
    }

    /// [ch] as renamed or given another picture by hand; its guide stays the one it had.
    public static func edited(_ ch: Channel, _ e: ChannelEdit?) -> Channel {
        guard let e, !e.isEmpty else { return ch }
        var c = ch
        c.guideKey = ch.epgKey
        if !e.name.blank { c.name = e.name.trimmingCharacters(in: .whitespacesAndNewlines) }
        if !e.logo.blank { c.logo = e.logo.trimmingCharacters(in: .whitespacesAndNewlines) }
        return c
    }
}

private extension String {
    var blank: Bool { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
}
