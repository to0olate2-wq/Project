import PlayerCore
import SwiftUI

/// "What do you want to see?": live, films or series, whole countries, or single groups. After a playlist is added, and the
/// same page in Settings. What is switched off is hidden, never deleted; it is all put in place at once on leaving.
struct ChooseGroupsView: View {
    /// Just added: Skip and Done at the foot. Otherwise the page of Settings.
    var firstTime = false
    var done: () -> Void = {}
    @Environment(Library.self) private var library
    @State private var hidden: Set<String> = []
    @State private var was: Set<String>?
    @State private var search = ""
    @State private var lists = Lists()

    /// The playlist's groups by kind and by country, worked out once.
    struct Lists {
        var kinds: [(kind: Kind, groups: [String], count: Int)] = []
        var folders: [(name: String, groups: [String])] = []
        var all: [String] = []
        /// The kinds each group is in (a name can be in two).
        var of: [String: Set<Kind>] = [:]
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    if firstTime { Text("What do you want to see?").font(.largeTitle.bold()) }
                    Text(firstTime ? "What you switch off is hidden, not deleted. Change it any time in Settings, Playlists, Choose what to see."
                                   : "What you switch off is hidden, not deleted.").foregroundStyle(.secondary)
                }
                HStack(spacing: 10) { ForEach(lists.kinds, id: \.kind) { kindCard($0) } }
                    .dynamicTypeSize(...DynamicTypeSize.xxLarge)
                HStack(spacing: 9) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("Search \(lists.all.count) groups", text: $search).autocorrectionDisabled()
                    if !search.isEmpty {
                        Button { search = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary).frame(width: 30, height: 44) }
                            .accessibilityLabel("Clear the search")
                    }
                }
                .padding(.horizontal, 14).frame(height: 46)
                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                let words = search.lowercased().split(separator: " ")
                let found = words.isEmpty ? [] : lists.all.filter { g in words.allSatisfy { g.lowercased().contains($0) } }
                heading(words.isEmpty ? (lists.folders.count > 1 ? "Countries and kinds" : "Groups") : "\(found.count) groups",
                        words.isEmpty ? lists.all : found)
                if !words.isEmpty {
                    GroupSwitches(groups: Array(found.prefix(300)), hidden: $hidden)
                } else if lists.folders.count > 1 {
                    VStack(spacing: 0) {
                        ForEach(lists.folders.indices, id: \.self) { i in
                            if i > 0 { Divider().padding(.leading, 58) }
                            folderRow(lists.folders[i])
                        }
                    }
                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                } else {
                    GroupSwitches(groups: lists.all, hidden: $hidden)
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.immediately)
        .background(Color(.systemGroupedBackground))
        .navigationTitle(firstTime ? "" : "Choose what to see")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            if firstTime {
                HStack(spacing: 10) {
                    Button { hidden = was ?? []; done() } label: { WideButton(text: "Skip", quiet: true) }.frame(width: 120)
                    Button { save(); done() } label: { WideButton(text: "Done") }
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16).padding(.vertical, 10)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
                .background(Color(.systemGroupedBackground), ignoresSafeAreaEdges: .bottom)
            }
        }
        .onAppear(perform: read)
        .onDisappear { if !firstTime { save() } }
    }

    private func read() {
        guard was == nil, let id = library.currentId else { return }
        var l = Lists(), seen = Set<String>()
        for k in [Kind.live, .movie, .series] {
            let g = library.allGroups(k)
            if g.isEmpty { continue }
            l.kinds.append((k, g, g.reduce(0) { $0 + library.groupCount(k, $1) }))
            for x in g {
                l.of[x, default: []].insert(k)
                if seen.insert(x).inserted { l.all.append(x) }
            }
        }
        let f = LiveGroups.folders(l.all)
        // Countries first, the ones with the most groups on top; what has no mark last.
        let country = { (n: String) in GroupFolder.flag(n) != nil || GroupFolder.name(n) == "Arabic" }
        l.folders = f.enumerated().sorted { a, b in
            let x = (a.element.0 == "Other" ? 2 : country(a.element.0) ? 0 : 1), y = (b.element.0 == "Other" ? 2 : country(b.element.0) ? 0 : 1)
            if x != y { return x < y }
            if a.element.1.count != b.element.1.count { return a.element.1.count > b.element.1.count }
            return a.offset < b.offset
        }.map { ($0.element.0, $0.element.1) }
        lists = l
        let now = Set(Prefs.shared.settings.hiddenGroups[id] ?? [])
        was = now
        hidden = now
    }

    private func save() {
        guard let was, hidden != was else { return }
        library.setHidden(hidden)
        self.was = hidden
    }

    // MARK: Live, films, series

    private func isOn(_ k: (kind: Kind, groups: [String], count: Int)) -> Bool { k.groups.contains { !hidden.contains($0) } }

    private func kindCard(_ k: (kind: Kind, groups: [String], count: Int)) -> some View {
        let on = isOn(k)
        return Button {
            withAnimation(.easeOut(duration: 0.15)) {
                if on {
                    // A name another kind uses too stays, or that one would lose it.
                    let others = Set(lists.kinds.filter { $0.kind != k.kind && isOn($0) }.map(\.kind))
                    for g in k.groups where lists.of[g]?.isDisjoint(with: others) ?? true { hidden.insert(g) }
                } else {
                    hidden.subtract(k.groups)
                }
            }
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Image(systemName: k.kind == .live ? "tv" : k.kind == .movie ? "film" : "rectangle.stack").font(.system(size: 18, weight: .semibold)).frame(height: 22)
                    Spacer()
                    Image(systemName: "checkmark").font(.system(size: 14, weight: .black)).opacity(on ? 1 : 0)
                }
                VStack(alignment: .leading, spacing: 1) {
                    Text(k.kind == .live ? "Live" : k.kind == .movie ? "Films" : "Series").font(.subheadline.weight(.bold))
                    Text(k.count.formatted()).font(.caption).monospacedDigit()
                }
            }
            .foregroundStyle(on ? AnyShapeStyle(Color(.systemBackground)) : AnyShapeStyle(.secondary))
            .padding(12)
            .frame(maxWidth: .infinity, minHeight: 88)
            .background(on ? AnyShapeStyle(Color.primary) : AnyShapeStyle(Color(.secondarySystemGroupedBackground)),
                        in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .contentShape(Rectangle())
        }
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    // MARK: Countries

    private func heading(_ t: String, _ groups: [String]) -> some View {
        HStack(spacing: 18) {
            Text(t).font(.headline)
            Spacer()
            Button("All") { hidden.subtract(groups) }.disabled(hidden.isDisjoint(with: groups))
            Button("None") { hidden.formUnion(groups) }.disabled(hidden.isSuperset(of: groups))
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(.primary)
        .tint(Theme.accent)
        .frame(minHeight: 32)
    }

    private func folderRow(_ f: (name: String, groups: [String])) -> some View {
        let shown = f.groups.count { !hidden.contains($0) }
        let title = GroupFolder.name(f.name)
        return HStack(spacing: 12) {
            NavigationLink {
                FolderGroups(title: title, groups: f.groups, hidden: $hidden)
            } label: {
                HStack(spacing: 12) {
                    FolderBadge(code: f.name, size: 24).frame(width: 34)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(title).font(.body.weight(.semibold)).lineLimit(1)
                        Text(shown == f.groups.count || shown == 0 ? (f.groups.count == 1 ? "1 group" : "\(f.groups.count) groups") : "\(shown) of \(f.groups.count) groups")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
                .contentShape(Rectangle())
            }
            Toggle(title, isOn: Binding(get: { shown > 0 }, set: { on in
                if on { hidden.subtract(f.groups) } else { hidden.formUnion(f.groups) }
            }))
            .labelsHidden().tint(Theme.accent)
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 58)
    }
}

/// One country's groups.
private struct FolderGroups: View {
    let title: String
    let groups: [String]
    @Binding var hidden: Set<String>

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 18) {
                    Text("\(groups.count { !hidden.contains($0) }) of \(groups.count) shown").foregroundStyle(.secondary)
                    Spacer()
                    Button("All") { hidden.subtract(groups) }
                    Button("None") { hidden.formUnion(groups) }
                }
                .font(.subheadline.weight(.semibold))
                GroupSwitches(groups: groups, hidden: $hidden)
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .frame(maxWidth: 620).frame(maxWidth: .infinity)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct GroupSwitches: View {
    let groups: [String]
    @Binding var hidden: Set<String>

    var body: some View {
        LazyVStack(spacing: 0) {
            ForEach(Array(groups.enumerated()), id: \.element) { i, g in
                if i > 0 { Divider().padding(.leading, 14) }
                Toggle(isOn: Binding(get: { !hidden.contains(g) }, set: { if $0 { hidden.remove(g) } else { hidden.insert(g) } })) {
                    Text(g).lineLimit(2)
                }
                .tint(Theme.accent)
                .padding(.horizontal, 14)
                .frame(minHeight: 52)
            }
        }
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}
