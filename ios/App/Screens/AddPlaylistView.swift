import PlayerCore
import SwiftUI
import UniformTypeIdentifiers

/// Adds a playlist: an Xtream login, an M3U link, an M3U file or a MAC portal. It is loaded before it is saved, so a wrong
/// address or login is said straight away.
struct AddPlaylistView: View {
    var firstRun = false
    /// A file opened with The Player from another app.
    var initialFile: URL?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    enum Way: String, CaseIterable, Identifiable {
        case xtream = "Xtream"
        case m3u = "M3U link"
        case file = "M3U file"
        case portal = "Portal"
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
    @State private var picking = false
    @State private var file: URL?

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
            case .file:
                Section {
                    Button {
                        picking = true
                    } label: {
                        Label(file?.lastPathComponent ?? "Choose a file", systemImage: "doc")
                    }
                } header: {
                    Text("Playlist file")
                } footer: {
                    Text("An .m3u or .m3u8 file from Files, iCloud Drive or a download. A copy is kept in The Player.")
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
        .onAppear {
            if let initialFile, file == nil {
                way = .file
                file = initialFile
                if name.isBlank { name = initialFile.deletingPathExtension().lastPathComponent }
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.playlistTypes) { result in
            switch result {
            case .success(let url):
                file = url
                if name.isBlank { name = url.deletingPathExtension().lastPathComponent }
            case .failure(let e):
                problem = e.localizedDescription
            }
        }
    }

    private var ready: Bool {
        switch way {
        case .xtream: return !server.isBlank && !username.isBlank && !password.isEmpty
        case .m3u: return !link.isBlank
        case .file: return file != nil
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
        case .file:
            guard let file else { return }
            do {
                let kept = try library.keepFile(file, id: id)
                p = Playlist(id: id, name: name.isBlank ? "My TV" : name.trimmed, type: .m3uFile, url: kept, epgUrl: epg.trimmed)
            } catch {
                problem = "Couldn't read that file: \(error.localizedDescription)"
                return
            }
        case .portal:
            p = Playlist(id: id, name: name.isBlank ? "My TV" : name.trimmed, type: .m3uURL, url: server.trimmed,
                         epgUrl: epg.trimmed, userAgent: Portal.magUA, mac: Portal.normalizeMac(mac) ?? mac.trimmed)
        }
        do {
            try await library.add(p)
            if !firstRun { dismiss() }
        } catch {
            if p.type == .m3uFile { library.dropFile(p) }
            problem = error.localizedDescription
        }
    }

    /// .m3u and .m3u8 files (iOS knows .m3u8 as a playlist type; .m3u by its extension), and plain text.
    static let playlistTypes: [UTType] = {
        var t: [UTType] = [.m3uPlaylist, .plainText]
        for ext in ["m3u", "m3u8"] { if let u = UTType(filenameExtension: ext) { t.append(u) } }
        return t
    }()
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    var isBlank: Bool { trimmed.isEmpty }
}
