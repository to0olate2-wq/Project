import PlayerCore
import SwiftUI

/// Adds a playlist: an Xtream login, an M3U link or a MAC portal. It is loaded before it is saved, so a wrong
/// address or login is said straight away.
struct AddPlaylistView: View {
    var firstRun = false
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    enum Way: String, CaseIterable, Identifiable {
        case xtream = "Xtream login"
        case m3u = "M3U link"
        case portal = "MAC portal"
        var id: String { rawValue }
    }

    @State private var way: Way = .xtream
    @State private var name = ""
    @State private var server = ""
    @State private var username = ""
    @State private var password = ""
    @State private var link = ""
    @State private var mac = ""
    @State private var epg = ""
    @State private var busy = false
    @State private var problem: String?

    var body: some View {
        Form {
            if firstRun {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Welcome to The Player").font(.title2.bold())
                        Text("Add the playlist your TV provider gave you. It stays on this iPhone.")
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                }
            }
            Section {
                Picker("Type", selection: $way) {
                    ForEach(Way.allCases) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.segmented)
                TextField("Name (optional)", text: $name)
            }
            switch way {
            case .xtream:
                Section("Your provider's login") {
                    TextField("Server address", text: $server)
                        .keyboardType(.URL)
                        .textContentType(.URL)
                    TextField("Username", text: $username)
                        .textContentType(.username)
                    SecureField("Password", text: $password)
                        .textContentType(.password)
                }
            case .m3u:
                Section("Playlist link") {
                    TextField("http://…", text: $link, axis: .vertical)
                        .keyboardType(.URL)
                }
            case .portal:
                Section {
                    TextField("Portal address", text: $server)
                        .keyboardType(.URL)
                    TextField("MAC address (00:1A:79:…)", text: $mac)
                        .font(.body.monospaced())
                } header: {
                    Text("Your provider's portal")
                } footer: {
                    Text("The portal address and the MAC address your provider activated, as they gave them.")
                }
            }
            Section {
                TextField("TV guide link (optional)", text: $epg)
                    .keyboardType(.URL)
            } footer: {
                Text("Leave it empty to use your provider's guide.")
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
            Section {
                Button {
                    Task { await add() }
                } label: {
                    HStack {
                        Text(busy ? "Loading…" : "Add playlist")
                        Spacer()
                        if busy { ProgressView() }
                    }
                }
                .disabled(busy || !ready)
            }
        }
        .autocorrectionDisabled()
        .textInputAutocapitalization(.never)
        .navigationTitle(firstRun ? "The Player" : "Add playlist")
    }

    private var ready: Bool {
        switch way {
        case .xtream: return !server.isBlank && !username.isBlank && !password.isEmpty
        case .m3u: return !link.isBlank
        case .portal: return !server.isBlank && Portal.normalizeMac(mac) != nil
        }
    }

    private func add() async {
        busy = true
        problem = nil
        defer { busy = false }
        let id = UUID().uuidString.lowercased()
        let p: Playlist
        switch way {
        case .xtream:
            p = Playlist(id: id, name: name.isBlank ? "My TV" : name.trimmed, type: .xtream, url: server.trimmed,
                         username: username.trimmed, password: password, epgUrl: epg.trimmed)
        case .m3u:
            p = Playlist(id: id, name: name.isBlank ? "My TV" : name.trimmed, type: .m3uURL, url: link.trimmed,
                         epgUrl: epg.trimmed)
        case .portal:
            p = Playlist(id: id, name: name.isBlank ? "My TV" : name.trimmed, type: .m3uURL, url: server.trimmed,
                         epgUrl: epg.trimmed, userAgent: Portal.magUA, mac: Portal.normalizeMac(mac) ?? mac.trimmed)
        }
        do {
            try await library.add(p)
            if !firstRun { dismiss() }
        } catch {
            problem = error.localizedDescription
        }
    }
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    var isBlank: Bool { trimmed.isEmpty }
}
