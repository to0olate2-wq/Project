import PlayerCore
import SwiftUI

/// One group of one kind: films' "Netflix" and the series' "Netflix" are two.
struct GroupRef: Hashable {
    let kind: Kind
    let name: String
}

/// What the page is choosing: every group of the open playlist, and the ones switched off.
@MainActor @Observable final class GroupChoice {
    typealias Folder = (code: String, title: String, groups: [GroupRef])

    var hidden: Set<GroupRef> = []
    private(set) var kinds: [(kind: Kind, groups: [GroupRef])] = []
    /// Countries and other marks at the start of a name, over the three kinds.
    private(set) var folders: [Folder] = []
    @ObservationIgnored private var counts: [GroupRef: Int] = [:]
    @ObservationIgnored private var was: Set<GroupRef>?
    /// A kind's own choices when it was switched off as a whole: switched on again it comes back as it was.
    @ObservationIgnored private var before: [Kind: Set<GroupRef>] = [:]

    func read(_ library: Library) {
        kinds = [Kind.live, .movie, .series].compactMap { k in
            let g = library.allGroups(k).map { GroupRef(kind: k, name: $0) }
            return g.isEmpty ? nil : (k, g)
        }
        let all = kinds.flatMap(\.groups)
        counts = Dictionary(uniqueKeysWithValues: all.map { ($0, library.groupCount($0.kind, $0.name)) })
        folders = Self.folders(all)
        // (The list came in again while the page is open: what was chosen so far stays.)
        guard was == nil else { return }
        let now = Set(library.hiddenNow().flatMap { k, names in names.map { GroupRef(kind: k, name: $0) } })
        was = now
        hidden = now
    }

    /// Puts the choice in place, if anything changed.
    func save(_ library: Library) {
        guard let was, hidden != was else { return }
        library.setHidden(Dictionary(grouping: hidden, by: \.kind).mapValues { Set($0.map(\.name)) })
        self.was = hidden
    }

    func count(_ g: GroupRef) -> Int { counts[g] ?? 0 }
    func shown(_ groups: [GroupRef]) -> Int { groups.count { !hidden.contains($0) } }

    func set(_ groups: [GroupRef], on: Bool) {
        if on { hidden.subtract(groups) } else { hidden.formUnion(groups) }
    }

    func set(_ kind: Kind, _ groups: [GroupRef], on: Bool) {
        if on {
            hidden.subtract(groups)
            hidden.formUnion(before[kind] ?? [])
            before[kind] = nil
        } else {
            before[kind] = hidden.intersection(groups)
            hidden.formUnion(groups)
        }
    }

    /// Countries first, the ones with the most groups on top; what has no mark last.
    static func folders(_ groups: [GroupRef]) -> [Folder] {
        var order: [String] = [], by: [String: Folder] = [:]
        for g in groups {
            let code = mark(g.name), title = GroupFolder.name(code)
            if by[title] == nil { order.append(title); by[title] = (code, title, []) }
            by[title]?.groups.append(g)
        }
        let rank = { (f: Folder) in f.code == "Other" ? 2 : GroupFolder.flag(f.code) != nil || f.title == "Arabic" ? 0 : 1 }
        return order.compactMap { by[$0] }.enumerated().sorted { a, b in
            let x = rank(a.element), y = rank(b.element)
            if x != y { return x < y }
            if a.element.groups.count != b.element.groups.count { return a.element.groups.count > b.element.groups.count }
            return a.offset < b.offset
        }.map(\.element)
    }

    /// "UK| SPORTS", "UK: Sports" and, as films' groups are often written, "EN - Action".
    private static func mark(_ name: String) -> String {
        let f = LiveGroups.folder(name)
        if !f.isEmpty { return f }
        if let r = name.range(of: " - ") {
            let head = name[..<r.lowerBound].trimmingCharacters(in: .whitespaces)
            if (2 ... 5).contains(head.count), head == head.uppercased(), head.contains(where: \.isLetter) { return head }
        }
        return "Other"
    }
}

/// "What do you want to see?": Live TV, films and series, each with a page of its own groups, and whole countries at once.
/// After a playlist is added, and the same page in Settings. What is switched off is hidden, never deleted.
struct ChooseGroupsView: View {
    /// Just added: Skip and Done at the foot, and nothing changes before Done. Otherwise the page of Settings.
    var firstTime = false
    var done: () -> Void = {}
    @Environment(Library.self) private var library
    @State private var choice = GroupChoice()
    #if DEBUG
    @State private var opened: Kind?
    #endif

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    if firstTime { Text("What do you want to see?").font(.largeTitle.bold()) }
                    Text("Tap one to choose its groups. What you switch off is hidden, not deleted."
                         + (firstTime ? " Change it any time in Settings, Playlists, Choose what to see." : ""))
                        .foregroundStyle(.secondary)
                }
                ChoiceBox {
                    ForEach(choice.kinds.indices, id: \.self) { i in
                        let k = choice.kinds[i]
                        if i > 0 { Divider().padding(.leading, 58) }
                        ChoiceRow(title: Self.title(k.kind), groups: k.groups, choice: choice, one: k.kind) {
                            Image(systemName: Self.icon(k.kind)).font(.system(size: 19, weight: .semibold)).foregroundStyle(Theme.accent)
                        } set: { on in
                            choice.set(k.kind, k.groups, on: on)
                        } page: {
                            GroupsPage(title: Self.title(k.kind), groups: k.groups, choice: choice, saves: !firstTime)
                        }
                    }
                }
                if choice.folders.count > 1 && choice.kinds.count > 1 {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Whole countries").font(.headline)
                        Text("In Live TV, films and series at once.").font(.footnote).foregroundStyle(.secondary)
                    }
                    .padding(.top, 6)
                    FolderRows(folders: choice.folders, choice: choice, saves: !firstTime)
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(firstTime ? "" : "Choose what to see")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            if firstTime {
                HStack(spacing: 10) {
                    Button { done() } label: { WideButton(text: "Skip", quiet: true) }.frame(width: 120)
                    Button { choice.save(library); done() } label: { WideButton(text: "Done") }
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16).padding(.vertical, 10)
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
                .background(Color(.systemGroupedBackground), ignoresSafeAreaEdges: .bottom)
            }
        }
        .onAppear { choice.read(library) }
        .onChange(of: library.listVersion) { choice.read(library) }
        .modifier(SavesChoice(choice: choice, on: !firstTime))
        #if DEBUG
        .navigationDestination(item: $opened) { k in
            GroupsPage(title: Self.title(k), groups: choice.kinds.first { $0.kind == k }?.groups ?? [], choice: choice, saves: !firstTime)
        }
        .task {
            // "-demoChooseKind MOVIE": that kind's page, for the pictures.
            if let k = UserDefaults.standard.string(forKey: "demoChooseKind").flatMap(Kind.init) { opened = k }
        }
        #endif
    }

    static func title(_ k: Kind) -> String { k == .live ? "Live TV" : k == .movie ? "Films" : "Series" }
    static func icon(_ k: Kind) -> String { k == .live ? "tv" : k == .movie ? "film" : "rectangle.stack" }
}

/// Puts the choice in place as a page goes: also when Settings is closed from an inner page, or the app leaves the screen.
private struct SavesChoice: ViewModifier {
    let choice: GroupChoice
    let on: Bool
    @Environment(Library.self) private var library
    @Environment(\.scenePhase) private var phase

    func body(content: Content) -> some View {
        content
            .onDisappear { if on { choice.save(library) } }
            .onChange(of: phase) { _, p in if on && p == .background { choice.save(library) } }
    }
}

/// The groups of one kind (by country when their names say one), or of one country.
private struct GroupsPage: View {
    let title: String
    let groups: [GroupRef]
    let choice: GroupChoice
    let saves: Bool
    /// A country's page lists its groups; a kind's page lists its countries first.
    var inside = false
    @State private var search = ""
    @State private var folders: [GroupChoice.Folder] = []

    var body: some View {
        let words = search.lowercased().split(separator: " ")
        let found = words.isEmpty ? groups : groups.filter { g in words.allSatisfy { g.name.lowercased().contains($0) } }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if groups.count > 12 {
                    HStack(spacing: 9) {
                        Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                        TextField("Search \(groups.count) groups", text: $search).autocorrectionDisabled()
                        if !search.isEmpty {
                            Button { search = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary).frame(width: 30, height: 44) }
                                .accessibilityLabel("Clear the search")
                        }
                    }
                    .padding(.horizontal, 14).frame(height: 46)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                HStack(spacing: 18) {
                    Text("\(choice.shown(found)) of \(found.count) shown").foregroundStyle(.secondary).monospacedDigit()
                    Spacer()
                    Button("Show all") { choice.set(found, on: true) }.disabled(choice.shown(found) == found.count)
                    Button("Hide all") { choice.set(found, on: false) }.disabled(choice.shown(found) == 0)
                }
                .buttonStyle(.borderless)
                .font(.subheadline.weight(.semibold))
                .tint(Theme.accent)
                .frame(minHeight: 36)
                if words.isEmpty && folders.count > 1 {
                    FolderRows(folders: folders, choice: choice, saves: saves)
                } else {
                    let kinds = [Kind.live, .movie, .series].filter { k in found.contains { $0.kind == k } }
                    ForEach(kinds, id: \.self) { k in
                        if inside && Set(groups.map(\.kind)).count > 1 {
                            Text(ChooseGroupsView.title(k)).font(.headline).padding(.top, 4)
                        }
                        GroupSwitches(groups: found.filter { $0.kind == k }, choice: choice)
                    }
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16).padding(.vertical, 12)
            .frame(maxWidth: 620).frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.immediately)
        .background(Color(.systemGroupedBackground))
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { if !inside && folders.isEmpty { folders = GroupChoice.folders(groups) } }
        .modifier(SavesChoice(choice: choice, on: saves))
    }
}

private struct ChoiceBox<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(spacing: 0) { content }
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

private struct FolderRows: View {
    let folders: [GroupChoice.Folder]
    let choice: GroupChoice
    let saves: Bool

    var body: some View {
        ChoiceBox {
            ForEach(folders.indices, id: \.self) { i in
                let f = folders[i]
                if i > 0 { Divider().padding(.leading, 58) }
                ChoiceRow(title: f.title, groups: f.groups, choice: choice) {
                    FolderBadge(code: f.code, size: 24)
                } set: { on in
                    choice.set(f.groups, on: on)
                } page: {
                    GroupsPage(title: f.title, groups: f.groups, choice: choice, saves: saves, inside: true)
                }
            }
        }
    }
}

/// A line that opens a page of groups, with a switch for all of them.
private struct ChoiceRow<Icon: View, Page: View>: View {
    let title: String
    let groups: [GroupRef]
    let choice: GroupChoice
    /// The line is a whole kind: how many channels, films or series it has.
    var one: Kind?
    @ViewBuilder let icon: Icon
    let set: (Bool) -> Void
    @ViewBuilder let page: () -> Page

    var body: some View {
        let shown = choice.shown(groups)
        HStack(spacing: 12) {
            NavigationLink(destination: page) {
                HStack(spacing: 12) {
                    icon.frame(width: 34)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(title).font(.body.weight(.semibold)).lineLimit(1)
                        Text(words(shown)).font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                    }
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
                .frame(minHeight: one == nil ? 58 : 68)
                .contentShape(Rectangle())
            }
            Toggle(title, isOn: Binding(get: { shown > 0 }, set: set))
                .labelsHidden().tint(Theme.accent)
        }
        .padding(.horizontal, 12)
    }

    private func words(_ shown: Int) -> String {
        let all = groups.count
        if shown == 0 { return "Hidden" }
        let g = shown < all ? "\(shown) of \(all) groups" : all == 1 ? "1 group" : "\(all) groups"
        guard let one else { return g }
        let n = groups.reduce(0) { $0 + (choice.hidden.contains($1) ? 0 : choice.count($1)) }
        return g + " · \(n.formatted()) " + (one == .live ? "channels" : one == .movie ? "films" : "series")
    }
}

private struct GroupSwitches: View {
    let groups: [GroupRef]
    let choice: GroupChoice

    var body: some View {
        LazyVStack(spacing: 0) {
            ForEach(groups, id: \.self) { g in
                if g != groups.first { Divider().padding(.leading, 14) }
                Toggle(isOn: Binding(get: { !choice.hidden.contains(g) }, set: { choice.set([g], on: $0) })) {
                    HStack(spacing: 8) {
                        Text(g.name).lineLimit(2)
                        Spacer(minLength: 4)
                        Text(choice.count(g).formatted()).font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                    }
                }
                .tint(Theme.accent)
                .padding(.horizontal, 14)
                .frame(minHeight: 52)
            }
        }
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}
