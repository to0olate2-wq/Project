import PlayerCore
import SwiftUI

struct RootView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// The tab open at start: the one chosen in Settings (Home or Live TV), or the one the screenshots pick with the
    /// launch argument "-tab" (3 = Settings, which opens over Home).
    @State private var tab = RootView.startTab
    @State private var startedSettings = false
    /// The mark over the page as the app starts.
    @State private var opening = OpeningCover.due && !Library.shared.playlists.isEmpty
    @AppStorage("miniLook") private var miniLook = "bar"

    private static var startTab: Int {
        let d = UserDefaults.standard
        if d.object(forKey: "tab") == nil, let p = LastPlace.start { return p.tab }
        if d.object(forKey: "tab") == nil { return tag(PhoneTabs.start(Prefs.shared.settings.startOn)) }
        let t = d.integer(forKey: "tab")
        return [0, 1, 2, 4, 5, 6, 7].contains(t) ? t : 5
    }

    /// Each tab's number, as the rest of the app asks for them (Library.wantedTab).
    static func tag(_ tab: String) -> Int {
        switch tab {
        case PhoneTabs.live: return 0
        case PhoneTabs.movies: return 1
        case PhoneTabs.series: return 2
        case PhoneTabs.search: return 4
        case PhoneTabs.downloads: return 6
        case PhoneTabs.recordings: return 7
        default: return 5
        }
    }

    var body: some View {
        @Bindable var library = library
        content
            .overlay {
                if opening {
                    OpeningCover { OpeningCover.due = false; opening = false }.ignoresSafeArea()
                }
            }
            #if DEBUG
            .task { await stallCheck() }
            .task { SelfTest.race(); await SelfTest.run(library) }
            #endif
            // Alerts for words: set again each time a guide comes in.
            .task(id: "\(library.currentId ?? "")|\(library.guide.count)") {
                if !prefs.settings.alertWords.isEmpty { await ProgramAlerts.schedule(library, words: prefs.settings.alertWords) }
            }
            .fullScreenCover(item: $library.requested) { ch in PlayerScreen(channel: ch) }
            .sheet(isPresented: Binding(get: { library.openedFile != nil }, set: { if !$0 { library.openedFile = nil } })) {
                NavigationStack { AddPlaylistView(initialFile: library.openedFile) }
            }
            .fullScreenCover(isPresented: Binding(get: { prefs.askWho && !library.playlists.isEmpty && library.openedFile == nil },
                                                  set: { if !$0 { prefs.askWho = false } })) {
                WhoView()
            }
            .fullScreenCover(isPresented: Binding(get: { library.choosing && !library.playlists.isEmpty }, set: { library.choosing = $0 })) {
                NavigationStack { ChooseGroupsView(firstTime: true) { library.choosing = false } }
            }
            .onChange(of: bar) { _, now in
                let tags = now.map(Self.tag)
                if !tags.contains(tab) { tab = tags.first ?? 5 }
            }
            .onChange(of: tab, initial: true) { _, t in LastPlace.tab = t }
            .task { if let p = LastPlace.start { await LastPlace.restore(p, library) } }
            .onChange(of: library.wantedTab) { _, t in
                if let t { tab = t; library.wantedTab = nil }
            }
            .onChange(of: prefs.kidsActive) { _, on in if on { prefs.settingsOpen = false } }
            .sheet(isPresented: Binding(get: { prefs.settingsOpen && !library.playlists.isEmpty }, set: { prefs.settingsOpen = $0 })) {
                Group {
                    if prefs.kidsActive && !prefs.kidsSettingsOpen { KidsLockView() } else { SettingsView() }
                }
            }
            .task {
                guard !startedSettings else { return }
                startedSettings = true
                let d = UserDefaults.standard
                if d.object(forKey: "tab") != nil && d.integer(forKey: "tab") == 3 { prefs.settingsOpen = true }
                #if DEBUG
                PlayCheck.open(library)
                if d.bool(forKey: "askDelete"), let one = DownloadCenter.shared.items.first(where: { $0.state == .done }) { AskDelete.download(one.id) }
                if d.bool(forKey: "demoChoose") { library.choosing = true }
                if let c = d.string(forKey: "openCollections") {
                    try? await Task.sleep(for: .seconds(6))
                    NotificationCenter.default.post(name: .init("collections"), object: c)
                }
                #endif
            }
            // Kids screen time is up, or it's bedtime: a friendly page over everything.
            .fullScreenCover(isPresented: Binding(get: { KidsClock.shared.blocked != nil && prefs.kidsActive && library.requested == nil },
                                                  set: { if !$0 { KidsClock.shared.dismiss() } })) {
                KidsTimePage()
            }
    }

    /// The tabs, without the kinds switched off in "What do you want to see?".
    private var bar: [String] {
        PhoneTabs.of(prefs.settings.phoneTabs).filter { t in
            switch t {
            case PhoneTabs.live: !library.isOff(.live)
            case PhoneTabs.movies: !library.isOff(.movie)
            case PhoneTabs.series: !library.isOff(.series)
            default: true
            }
        }
    }

    @ViewBuilder private var content: some View {
        if library.playlists.isEmpty {
            NavigationStack { WelcomeView() }
        } else {
            TabView(selection: $tab) {
                ForEach(bar, id: \.self) { t in
                    screen(t)
                        .id(prefs.tidiesNames)
                        .miniBar(tab == Self.tag(t) && miniLook != "window")
                        .tabItem { Label(PhoneTabs.label(t), systemImage: PhoneTabs.icon(t)) }
                        .tag(Self.tag(t))
                }
            }
            .overlay { if miniLook == "window" { MiniWindow() } }
            .animation(.snappy, value: MiniPlayer.shared.on)
            .onChange(of: library.currentId) { MiniPlayer.shared.close() }
            .onChange(of: prefs.kidsActive) { MiniPlayer.shared.close() }
        }
    }

    /// One tab's screen. Downloads and Recordings, kept in Settings, get their own title bar when on the bar.
    @ViewBuilder private func screen(_ t: String) -> some View {
        switch t {
        case PhoneTabs.live: BrowseView(kind: .live, title: "Live TV")
        case PhoneTabs.movies: BrowseView(kind: .movie, title: "Films")
        case PhoneTabs.series: BrowseView(kind: .series, title: "Series")
        case PhoneTabs.search: SearchView()
        case PhoneTabs.downloads:
            NavigationStack {
                DownloadsView().toolbar { ToolbarItem(placement: .topBarTrailing) { AccountButton() } }
            }
        case PhoneTabs.recordings:
            NavigationStack {
                RecordingsView().toolbar { ToolbarItem(placement: .topBarTrailing) { AccountButton() } }
            }
        default: HomeView()
        }
    }

    #if DEBUG
    /// "-stallCheck YES": goes through the tabs and writes the longest time the screen couldn't move on each
    /// (Documents/stalls.txt), for the checks on GitHub with a big list.
    private func stallCheck() async {
        // "-stallTab 1": says it's about to (Documents/go.txt), waits for the sampler, then opens that tab once.
        if UserDefaults.standard.object(forKey: "stallTab") != nil {
            try? await Task.sleep(for: .seconds(5))
            let go = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("go.txt")
            try? "go".write(to: go, atomically: true, encoding: .utf8)
            try? await Task.sleep(for: .seconds(9))
            tab = UserDefaults.standard.integer(forKey: "stallTab")
            return
        }
        guard UserDefaults.standard.bool(forKey: "stallCheck") else { return }
        var lines: [String] = []
        func watch(_ label: String, seconds: Int) async {
            var last = Date(), most = 0.0
            for _ in 0..<(seconds * 20) {
                try? await Task.sleep(nanoseconds: 50_000_000)
                let now = Date()
                most = max(most, now.timeIntervalSince(last) - 0.05)
                last = now
            }
            lines.append("\(label): longest stall \(Int(most * 1000)) ms")
            // (As far as it got, should the rest take too long.)
            let sofar = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("stalls-now.txt")
            try? lines.joined(separator: "\n").write(to: sofar, atomically: true, encoding: .utf8)
        }
        await watch("start", seconds: 4)
        lines.append(contentsOf: Slow.lines.map { "   " + $0 }); Slow.lines = []
        for (t, name) in [(1, "Films"), (2, "Series"), (0, "Live TV"), (4, "Search"), (5, "Home"), (1, "Films again")] {
            tab = t
            await watch(name, seconds: 2)
            lines.append(contentsOf: Slow.lines.map { "   " + $0 }); Slow.lines = []
        }
        // (Found in the names in the background: a slow machine needs a while for 60,000 films.)
        let from = Date()
        while library.collections().isEmpty && Date().timeIntervalSince(from) < 120 { try? await Task.sleep(for: .seconds(1)) }
        lines.append("collections ready after \(Int(Date().timeIntervalSince(from))) s more")
        for how in ["new", "one"] {
            NotificationCenter.default.post(name: .init("collections"), object: "none")
            try? await Task.sleep(for: .seconds(1))
            NotificationCenter.default.post(name: .init("collections"), object: how)
            await watch("Collections (\(library.collections().count)), \(how) page", seconds: 6)
            Slow.lines = []
        }
        lines.insert("\(library.channels.count) items", at: 0)
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("stalls.txt")
        try? lines.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }
    #endif
}
