import PlayerCore
import SwiftUI

struct RootView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// The tab open at start: the one chosen in Settings (Home or Live TV), or the one the screenshots pick with the
    /// launch argument "-tab" (3 = Settings, which opens over Home).
    @State private var tab = RootView.startTab
    @State private var startedSettings = false
    /// The welcome tour: once, when the first playlist is in.
    @State private var touring = false

    private static var startTab: Int {
        let d = UserDefaults.standard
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
            #if DEBUG
            .task { await stallCheck() }
            #endif
            .fullScreenCover(item: $library.requested) { ch in PlayerScreen(channel: ch) }
            .sheet(isPresented: Binding(get: { library.openedFile != nil }, set: { if !$0 { library.openedFile = nil } })) {
                NavigationStack { AddPlaylistView(initialFile: library.openedFile) }
            }
            .fullScreenCover(isPresented: Binding(get: { prefs.askWho && !library.playlists.isEmpty && library.openedFile == nil },
                                                  set: { if !$0 { prefs.askWho = false } })) {
                WhoView()
            }
            .onChange(of: library.wantedTab) { _, t in
                if let t { tab = t; library.wantedTab = nil }
            }
            .onChange(of: prefs.kidsActive) { _, on in if on { prefs.settingsOpen = false } }
            .onChange(of: prefs.settings.phoneTabs) { _, saved in
                let tags = PhoneTabs.of(saved).map(Self.tag)
                if !tags.contains(tab) { tab = tags.first ?? 5 }
            }
            .sheet(isPresented: Binding(get: { prefs.settingsOpen && !library.playlists.isEmpty }, set: { prefs.settingsOpen = $0 })) {
                Group {
                    if prefs.kidsActive && !prefs.kidsSettingsOpen { KidsLockView() } else { SettingsView() }
                }
            }
            .overlay { GuideOverlay() }
            .onChange(of: touring) { _, on in
                guard on else { return }
                touring = false
                Task {
                    try? await Task.sleep(for: .seconds(1.5)) // the tab bar laid out first
                    Guide.shared.start()
                }
            }
            .onChange(of: library.playlists.isEmpty) { _, empty in if !empty { offerTour() } }
            .fullScreenCover(isPresented: Binding(get: { prefs.addonsOpen && !prefs.kidsActive }, set: { prefs.addonsOpen = $0 })) {
                AddonsPortal()
            }
            .task {
                guard !startedSettings else { return }
                startedSettings = true
                let d = UserDefaults.standard
                if d.object(forKey: "tab") != nil && d.integer(forKey: "tab") == 3 { prefs.settingsOpen = true }
                #if DEBUG
                if d.bool(forKey: "addons") { prefs.addonsOpen = true }
                if d.bool(forKey: "tour") { touring = true; return }
                #endif
                offerTour()
            }
            // Kids screen time is up, or it's bedtime: a friendly page over everything.
            .fullScreenCover(isPresented: Binding(get: { KidsClock.shared.blocked != nil && prefs.kidsActive && library.requested == nil },
                                                  set: { if !$0 { KidsClock.shared.dismiss() } })) {
                KidsTimePage()
            }
    }

    /// Shows the welcome tour the first time there's a playlist (not over the screenshots' made-up lists, and not
    /// while "Who's watching?" is up: it waits for the next start then).
    private func offerTour() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        guard !WelcomeTour.seen, !library.playlists.isEmpty, !prefs.askWho, !prefs.kidsActive, library.openedFile == nil else { return }
        Task {
            try? await Task.sleep(for: .seconds(1))
            touring = true
        }
    }

    @ViewBuilder private var content: some View {
        // Drawn again when the look changes, so every title bar takes its face.
        looked.id(prefs.settings.appLook)
            .onChange(of: prefs.settings.appLook) { _, l in BrandFont.styleBars(Look(rawValue: l) ?? .cinema) }
    }

    @ViewBuilder private var looked: some View {
        if library.playlists.isEmpty {
            NavigationStack { WelcomeView() }
        } else {
            TabView(selection: $tab) {
                ForEach(PhoneTabs.of(prefs.settings.phoneTabs), id: \.self) { t in
                    screen(t)
                        .tabItem { Label(PhoneTabs.label(t), systemImage: PhoneTabs.icon(t)) }
                        .tag(Self.tag(t))
                }
            }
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
        }
        await watch("start", seconds: 4)
        for (t, name) in [(1, "Films"), (2, "Series"), (0, "Live TV"), (4, "Search"), (5, "Home"), (1, "Films again")] {
            tab = t
            await watch(name, seconds: 2)
        }
        lines.insert("\(library.channels.count) items", at: 0)
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("stalls.txt")
        try? lines.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }
    #endif
}
