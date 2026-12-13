import PlayerCore
import SwiftUI

struct RootView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// The tab open at start; the screenshots pick one with the launch argument "-tab".
    @State private var tab = UserDefaults.standard.integer(forKey: "tab")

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
    }

    @ViewBuilder private var content: some View {
        if library.playlists.isEmpty {
            NavigationStack { AddPlaylistView(firstRun: true) }
        } else {
            TabView(selection: $tab) {
                BrowseView(kind: .live, title: "Live TV")
                    .tabItem { Label("Live TV", systemImage: "tv") }.tag(0)
                BrowseView(kind: .movie, title: "Films")
                    .tabItem { Label("Films", systemImage: "film") }.tag(1)
                BrowseView(kind: .series, title: "Series")
                    .tabItem { Label("Series", systemImage: "play.rectangle.on.rectangle") }.tag(2)
                SearchView()
                    .tabItem { Label("Search", systemImage: "magnifyingglass") }.tag(4)
                SettingsView()
                    .tabItem { Label("Settings", systemImage: "gearshape") }.tag(3)
            }
        }
    }
}
