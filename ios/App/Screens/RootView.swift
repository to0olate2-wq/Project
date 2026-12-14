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
            .sheet(isPresented: $touring, onDismiss: { WelcomeTour.seen = true }) { WelcomeTour() }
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
        if library.playlists.isEmpty {
            NavigationStack { AddPlaylistView(firstRun: true) }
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
}
