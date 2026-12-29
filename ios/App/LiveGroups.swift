import PlayerCore
import SwiftUI

extension Channel {
    private static let separatorPattern = try! NSRegularExpression(
        pattern: #"^\s*[#=*~_\-•★◆|]{3,}.*[#=*~_\-•★◆|]{3,}\s*$|^\s*[#=*~_\-]{4,}\s*$"#)

    /// A provider's heading listed as a channel ("#### SKY CINEMA HD/4K ####", "===== SPORTS ====="): shown as a
    /// heading over the channels after it, not as something to play.
    var isSeparator: Bool {
        guard kind == .live, let first = name.first(where: { !$0.isWhitespace }), "#=*~_-•★◆|".contains(first) else { return false }
        let r = NSRange(name.startIndex..., in: name)
        return Channel.separatorPattern.firstMatch(in: name, range: r) != nil
    }

    /// A heading's words without the marks around them.
    var separatorTitle: String {
        name.trimmingCharacters(in: CharacterSet(charactersIn: "#=*~_-•★◆| "))
    }
}

/// A big playlist's Live TV groups: the ones used lately first, then folded by what comes before the mark in
/// their names ("UK| SPORTS", "UK: NEWS", "[AR] KIDS" fold into UK and AR), as Android's group folders.
@MainActor
enum LiveGroups {
    private static let recentKey = "liveRecentGroups"

    /// The app's own group: the day's matches from the TV guide (Android's "Sports today").
    static let sports = "\u{2726} Sports today"

    static var recent: [String] { UserDefaults.standard.stringArray(forKey: recentKey) ?? [] }

    static func used(_ group: String) {
        guard group != "★", !group.isEmpty else { return }
        let list = [group] + recent.filter { $0 != group }
        UserDefaults.standard.set(Array(list.prefix(10)), forKey: recentKey)
    }

    /// "UK| SPORTS" → "UK"; "4K| RELAX" → "4K"; a name with no mark → "".
    static func folder(_ group: String) -> String {
        let marks: Set<Character> = ["|", ":", "▎", "┃", "]", "•"]
        var t = group.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("[") || t.hasPrefix("|") { t.removeFirst() }
        guard let i = t.firstIndex(where: { marks.contains($0) }) else { return "" }
        let head = t[..<i].trimmingCharacters(in: .whitespaces)
        return head.count >= 2 && head.count <= 12 ? head : ""
    }

    /// The groups in folders, in the playlist's order; groups with no mark go under "Other".
    static func folders(_ groups: [String]) -> [(String, [String])] {
        var order: [String] = []
        var byFolder: [String: [String]] = [:]
        for g in groups {
            let f = folder(g)
            let key = f.isEmpty ? "Other" : f
            if byFolder[key] == nil { order.append(key) }
            byFolder[key, default: []].append(g)
        }
        return order.map { ($0, byFolder[$0] ?? []) }
    }
}
