import PlayerCore
import SwiftUI

extension Channel {
    private static let separatorPattern = try! NSRegularExpression(
        pattern: #"^\s*[#=*~_\-•★◆|]{3,}.*[#=*~_\-•★◆|]{3,}\s*$|^\s*[#=*~_\-]{4,}\s*$"#)

    /// A provider's heading listed as a channel ("#### SKY CINEMA HD/4K ####", "===== SPORTS ====="): shown as a
    /// heading over the channels after it, not as something to play.
    var isSeparator: Bool {
        guard kind == .live else { return false }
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

/// The group being watched, large, with a chevron: opens every group to pick from.
struct GroupSwitchButton: View {
    let title: String
    let count: Int
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 1) {
                    Text("Group").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                    Text(title).font(.title3.bold()).lineLimit(1).foregroundStyle(.primary)
                }
                Spacer(minLength: 8)
                Text("\(count)").font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                Image(systemName: "chevron.down.circle.fill").font(.title2).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 14).padding(.vertical, 10)
            .background(NewLook.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Group \(title), \(count) channels. Change group")
    }
}

/// Every Live TV group to pick from: a search, the ones used lately, then folders by country or kind.
struct GroupPicker: View {
    let current: String
    let pick: (String) -> Void
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    @State private var open: Set<String> = []

    var body: some View {
        let groups = library.groups(.live)
        let favs = library.favorites(.live).count
        NavigationStack {
            List {
                if search.isBlank {
                    let recent = LiveGroups.recent.filter { groups.contains($0) }
                    Section {
                        if favs > 0 { line("★", title: "Favourites", count: favs) }
                        ForEach(recent, id: \.self) { g in line(g, title: g, count: library.groupCount(.live, g)) }
                    } header: {
                        if favs > 0 || !recent.isEmpty { Text("Lately") }
                    }
                    let folders = LiveGroups.folders(groups)
                    if folders.count > 1 {
                        Section("By country or kind") {
                            ForEach(folders, id: \.0) { name, list in
                                DisclosureGroup(isExpanded: Binding(get: { open.contains(name) },
                                                                    set: { if $0 { open.insert(name) } else { open.remove(name) } })) {
                                    ForEach(list, id: \.self) { g in line(g, title: g, count: library.groupCount(.live, g)) }
                                } label: {
                                    HStack {
                                        Text(name).font(.body.weight(.semibold))
                                        Spacer()
                                        Text("\(list.count)").foregroundStyle(.secondary).monospacedDigit()
                                    }
                                }
                            }
                        }
                    } else {
                        Section("All groups") {
                            ForEach(groups, id: \.self) { g in line(g, title: g, count: library.groupCount(.live, g)) }
                        }
                    }
                } else {
                    let words = search.lowercased().split(separator: " ")
                    let found = groups.filter { g in let l = g.lowercased(); return words.allSatisfy { l.contains($0) } }
                    ForEach(found.prefix(200), id: \.self) { g in line(g, title: g, count: library.groupCount(.live, g)) }
                }
            }
            .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search \(groups.count) groups")
            .navigationTitle("Groups")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    @ViewBuilder private func line(_ value: String, title: String, count: Int) -> some View {
        let locked = value != "★" && library.isLocked(value) && !prefs.unlocked
        Button {
            pick(value)
            dismiss()
        } label: {
            HStack {
                Text(title).foregroundStyle(.primary).lineLimit(2)
                if locked { Image(systemName: "lock.fill").font(.caption).foregroundStyle(.secondary) }
                Spacer()
                if value == current { Image(systemName: "checkmark").foregroundStyle(Theme.accent) }
                Text("\(count)").foregroundStyle(.secondary).monospacedDigit()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
