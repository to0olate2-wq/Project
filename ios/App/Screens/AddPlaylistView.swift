import PlayerCore
import SwiftUI
import UniformTypeIdentifiers

/// Adds a playlist, the way the iPhone's Mail adds an account: first how the provider sent it (an Xtream login, an M3U
/// link, an M3U file or a MAC portal), then its details. It is loaded before it is saved, so a wrong address or login is
/// said straight away.
struct AddPlaylistView: View {
    var firstRun = false
    /// A file opened with The Player from another app.
    var initialFile: URL?
    @Environment(\.dismiss) private var dismiss
    @State private var chosen: Way?

    enum Way: String, CaseIterable, Identifiable, Hashable {
        case xtream, m3u, file, portal
        var id: String { rawValue }

        var title: String {
            switch self {
            case .xtream: return "Xtream login"
            case .m3u: return "M3U link"
            case .file: return "M3U file"
            case .portal: return "MAC portal"
            }
        }

        var detail: String {
            switch self {
            case .xtream: return "A server address, a username and a password"
            case .m3u: return "One long link that ends in .m3u or get.php…"
            case .file: return "A playlist file in Files or iCloud Drive"
            case .portal: return "A portal address and your device's MAC address"
            }
        }

        var symbol: String {
            switch self {
            case .xtream: return "person.badge.key.fill"
            case .m3u: return "link"
            case .file: return "doc.fill"
            case .portal: return "tv.and.mediabox.fill"
            }
        }

        var color: Color {
            switch self {
            case .xtream: return .blue
            case .m3u: return .green
            case .file: return .orange
            case .portal: return .teal
            }
        }
    }

    var body: some View {
        List {
            Section {
                ForEach(Way.allCases) { way in
                    Button {
                        chosen = way
                    } label: {
                        HStack(spacing: 14) {
                            IconTile(symbol: way.symbol, color: way.color, size: 38)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(way.title).font(.body.weight(.semibold)).foregroundStyle(.primary)
                                Text(way.detail).font(.footnote).foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                        .padding(.vertical, 4)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            } header: {
                Text("How did your provider send it?")
            } footer: {
                Text("Not sure? Most providers send an Xtream login. Your playlist stays on this iPhone.")
            }
        }
        .brandPage()
        .navigationTitle("Add playlist")
        .toolbar {
            if !firstRun {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
        .navigationDestination(item: $chosen) { way in
            PlaylistForm(way: way, firstRun: firstRun, initialFile: way == .file ? initialFile : nil) {
                if !firstRun { dismiss() }
            }
        }
        .onAppear {
            if initialFile != nil, chosen == nil { chosen = .file }
            #if DEBUG
            if chosen == nil, let step = UserDefaults.standard.string(forKey: "addStep"), let way = Way(rawValue: step) {
                chosen = way
            }
            #endif
        }
    }

    /// .m3u and .m3u8 files (iOS knows .m3u8 as a playlist type; .m3u by its extension), and plain text.
    static let playlistTypes: [UTType] = {
        var t: [UTType] = [.m3uPlaylist, .plainText]
        for ext in ["m3u", "m3u8"] { if let u = UTType(filenameExtension: ext) { t.append(u) } }
        return t
    }()
}

/// The details of one way of adding a playlist, with a label beside each box and the button at the bottom.
struct PlaylistForm: View {
    let way: AddPlaylistView.Way
    var firstRun = false
    var initialFile: URL?
    /// Called once the playlist is in.
    var added: () -> Void = {}
    @Environment(Library.self) private var library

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
            Section {
                HStack(spacing: 14) {
                    IconTile(symbol: way.symbol, color: way.color, size: 48)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(way.title).brandHeading(22, relativeTo: .title3)
                        Text(way.detail).font(.footnote).foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 2)
            }
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets(top: 4, leading: 4, bottom: 4, trailing: 4))

            details

            Section {
                FormField(label: "Name", text: $name, prompt: "My TV")
                    .textInputAutocapitalization(.words)
                FormField(label: "TV guide", text: $epg, prompt: "Your provider's")
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
            } header: {
                Text("Optional")
            } footer: {
                Text("Leave the TV guide empty to use the one your provider sends.")
            }

            if let problem {
                Section {
                    Label(problem, systemImage: "exclamationmark.triangle.fill")
                        .foregroundStyle(.red)
                        .font(.callout)
                }
            }
        }
        .autocorrectionDisabled()
        .scrollDismissesKeyboard(.interactively)
        .onSubmit { if ready && !busy { Task { await add() } } }
        .safeAreaInset(edge: .bottom) { addButton }
        .brandPage()
        .navigationTitle(way.title)
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if let initialFile, file == nil {
                file = initialFile
                if name.isBlank { name = initialFile.deletingPathExtension().lastPathComponent }
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: AddPlaylistView.playlistTypes) { result in
            switch result {
            case .success(let url):
                file = url
                if name.isBlank { name = url.deletingPathExtension().lastPathComponent }
            case .failure(let e):
                problem = e.localizedDescription
            }
        }
    }

    @ViewBuilder private var details: some View {
        switch way {
        case .xtream:
            Section {
                FormField(label: "Server", text: $server, prompt: "http://example.com:8080")
                    .keyboardType(.URL)
                    .textContentType(.URL)
                    .textInputAutocapitalization(.never)
                FormField(label: "Username", text: $username, prompt: "Required")
                    .textContentType(.username)
                    .textInputAutocapitalization(.never)
                FormField(label: "Password", text: $password, prompt: "Required", secure: true)
                    .textContentType(.password)
                    .textInputAutocapitalization(.never)
            } header: {
                Text("Your provider's login")
            } footer: {
                pasteRow("Got one long link instead? Paste it and the login is filled in.")
            }
        case .m3u:
            Section {
                TextField("http://…", text: $link, axis: .vertical)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .lineLimit(2...5)
            } header: {
                Text("Playlist link")
            } footer: {
                pasteRow("Copy the link your provider sent, then paste it here.")
            }
        case .file:
            Section {
                Button {
                    picking = true
                } label: {
                    HStack {
                        Label(file?.lastPathComponent ?? "Choose a file", systemImage: file == nil ? "folder" : "doc.fill")
                        Spacer()
                        if file != nil { Text("Change").foregroundStyle(.secondary) }
                    }
                }
            } header: {
                Text("Playlist file")
            } footer: {
                Text("An .m3u or .m3u8 file from Files, iCloud Drive or a download. A copy is kept in The Player.")
            }
        case .portal:
            Section {
                FormField(label: "Portal", text: $server, prompt: "http://example.com/c/")
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                FormField(label: "MAC", text: $mac, prompt: "00:1A:79:…")
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.characters)
            } header: {
                Text("Your provider's portal")
            } footer: {
                Text("The portal address and the MAC address your provider activated, as they gave them.")
            }
        }
    }

    /// A line of help with the iPhone's own Paste button (it pastes without asking for permission).
    private func pasteRow(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(text)
            PasteButton(payloadType: String.self) { strings in
                guard let pasted = strings.first else { return }
                Task { @MainActor in paste(pasted) }
            }
            .buttonBorderShape(.capsule)
            .labelStyle(.titleAndIcon)
        }
    }

    private func paste(_ pasted: String) {
        let s = pasted.trimmed
        if let login = Self.xtreamLogin(in: s) {
            if way == .xtream {
                server = login.server; username = login.username; password = login.password
            } else {
                link = s
            }
        } else if way == .xtream {
            server = s
        } else {
            link = s
        }
        problem = nil
    }

    /// The server, username and password in a provider's long link ("http://host:8080/get.php?username=…&password=…").
    static func xtreamLogin(in link: String) -> (server: String, username: String, password: String)? {
        guard let c = URLComponents(string: link), let scheme = c.scheme, let host = c.host,
              let user = c.queryItems?.first(where: { $0.name == "username" })?.value, !user.isEmpty,
              let pass = c.queryItems?.first(where: { $0.name == "password" })?.value, !pass.isEmpty
        else { return nil }
        let port = c.port.map { ":\($0)" } ?? ""
        return ("\(scheme)://\(host)\(port)", user, pass)
    }

    private var addButton: some View {
        Button {
            Task { await add() }
        } label: {
            HStack(spacing: 10) {
                if busy { ProgressView().tint(.white) }
                Text(busy ? "Loading your channels…" : "Add playlist").font(.headline)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
        .disabled(busy || !ready)
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .frame(maxWidth: 560)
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
        guard !busy else { return }
        busy = true
        problem = nil
        defer { busy = false }
        let id = UUID().uuidString.lowercased()
        let title = name.isBlank ? "My TV" : name.trimmed
        let p: Playlist
        switch way {
        case .xtream:
            p = Playlist(id: id, name: title, type: .xtream, url: server.trimmed,
                         username: username.trimmed, password: password, epgUrl: epg.trimmed)
        case .m3u:
            p = Playlist(id: id, name: title, type: .m3uURL, url: link.trimmed, epgUrl: epg.trimmed)
        case .file:
            guard let file else { return }
            do {
                let kept = try library.keepFile(file, id: id)
                p = Playlist(id: id, name: title, type: .m3uFile, url: kept, epgUrl: epg.trimmed)
            } catch {
                problem = "Couldn't read that file: \(error.localizedDescription)"
                return
            }
        case .portal:
            p = Playlist(id: id, name: title, type: .m3uURL, url: server.trimmed,
                         epgUrl: epg.trimmed, userAgent: Portal.magUA, mac: Portal.normalizeMac(mac) ?? mac.trimmed)
        }
        do {
            try await library.add(p)
            added()
        } catch {
            if p.type == .m3uFile { library.dropFile(p) }
            problem = error.localizedDescription
        }
    }
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    var isBlank: Bool { trimmed.isEmpty }
}
