import PlayerCore
import SwiftUI

struct SettingsView: View {
    @Environment(Library.self) private var library
    @State private var adding = false
    @State private var removing: Playlist?

    var body: some View {
        NavigationStack {
            List {
                Section("Playlists") {
                    ForEach(library.playlists) { p in
                        Button {
                            library.open(p)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(p.name).foregroundStyle(.primary)
                                    Text(kindName(p) + " · " + maskHost(p.url)).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if p.id == library.currentId {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.accent)
                                }
                            }
                        }
                        .swipeActions {
                            Button("Remove", role: .destructive) { removing = p }
                        }
                    }
                    Button {
                        adding = true
                    } label: {
                        Label("Add playlist", systemImage: "plus")
                    }
                }
                if let p = library.current {
                    Section {
                        Button {
                            library.open(p, refresh: true)
                        } label: {
                            HStack {
                                Label("Reload \(p.name)", systemImage: "arrow.clockwise")
                                Spacer()
                                if library.loading != nil { ProgressView() }
                            }
                        }
                        .disabled(library.loading != nil)
                    } footer: {
                        if library.savedAt > 0 {
                            Text("Loaded \(Date(timeIntervalSince1970: Double(library.savedAt) / 1000).formatted(.relative(presentation: .named))).")
                        }
                    }
                }
                Section("About") {
                    LabeledContent("Version", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                }
            }
            .navigationTitle("Settings")
            .sheet(isPresented: $adding) {
                NavigationStack { AddPlaylistView() }
            }
            .confirmationDialog("Remove \(removing?.name ?? "")?", isPresented: Binding(
                get: { removing != nil }, set: { if !$0 { removing = nil } }
            ), titleVisibility: .visible) {
                Button("Remove", role: .destructive) {
                    if let p = removing { library.remove(p) }
                    removing = nil
                }
            } message: {
                Text("Its saved channels are deleted from this iPhone.")
            }
        }
    }

    private func kindName(_ p: Playlist) -> String {
        if p.isPortal { return "MAC portal" }
        switch p.type {
        case .xtream: return "Xtream"
        case .m3uURL: return "M3U link"
        case .m3uFile: return "M3U file"
        }
    }
}
