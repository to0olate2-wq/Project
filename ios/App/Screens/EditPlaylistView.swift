import PlayerCore
import SwiftUI

/// A playlist's details: its name, its link or logins, and its TV guides, as Android's playlist editor has them.
struct EditPlaylistView: View {
    let original: Playlist
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var p: Playlist
    @State private var newGuide = ""
    @State private var showPassword = false

    init(_ playlist: Playlist) {
        original = playlist
        _p = State(initialValue: playlist)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Name") {
                    TextField(original.name, text: $p.name)
                }
                if !p.isCombined {
                    connection
                }
                Section {
                    TextField("Your provider's guide", text: $p.epgUrl)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                } header: {
                    Text("TV guide link")
                } footer: {
                    Text("Leave it empty to use the guide your provider sends.")
                }
                Section {
                    ForEach(p.extraEpg, id: \.self) { link in
                        Text(link).font(.callout).lineLimit(2).textSelection(.enabled)
                    }
                    .onDelete { p.extraEpg.remove(atOffsets: $0) }
                    HStack {
                        TextField("Add a guide link", text: $newGuide)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                            .onSubmit(addGuide)
                        Button("Add", action: addGuide)
                            .disabled(!newGuide.lowercased().hasPrefix("http"))
                    }
                } header: {
                    Text("Extra TV guides")
                } footer: {
                    Text("Read after the main guide, for channels it leaves out. Swipe left on a link to remove it.")
                }
                Section {
                    Stepper(value: $p.epgShiftMinutes, in: -720...720, step: 30) {
                        LabeledContent("Guide time fix", value: shiftText(p.epgShiftMinutes))
                    }
                } footer: {
                    Text("If the guide shows programmes an hour early or late, move it here.")
                }
                if !p.isCombined {
                    Section {
                        TextField("The Player's own", text: $p.userAgent)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                    } header: {
                        Text("User agent")
                    } footer: {
                        Text("Only if your provider asks for a particular one.")
                    }
                }
            }
            .navigationTitle("Edit playlist")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        addGuide()
                        var done = p
                        done.name = done.name.trimmingCharacters(in: .whitespaces)
                        if done.name.isEmpty { done.name = original.name }
                        done.url = done.url.trimmingCharacters(in: .whitespacesAndNewlines)
                        done.username = done.username.trimmingCharacters(in: .whitespaces)
                        done.epgUrl = done.epgUrl.trimmingCharacters(in: .whitespacesAndNewlines)
                        done.userAgent = done.userAgent.trimmingCharacters(in: .whitespaces)
                        library.editPlaylist(done)
                        dismiss()
                    }
                    .disabled(!p.isCombined && p.type != .m3uFile && p.url.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }

    @ViewBuilder private var connection: some View {
        if p.isPortal {
            Section("Your provider's portal") {
                TextField("Portal address", text: $p.url)
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("MAC address", text: $p.mac).font(.body.monospaced())
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
            }
        } else {
            switch p.type {
            case .xtream:
                Section("Your provider's login") {
                    TextField("Server address", text: $p.url)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    TextField("Username", text: $p.username)
                        .textContentType(.username).textInputAutocapitalization(.never).autocorrectionDisabled()
                    HStack {
                        if showPassword {
                            TextField("Password", text: $p.password)
                                .textInputAutocapitalization(.never).autocorrectionDisabled()
                        } else {
                            SecureField("Password", text: $p.password)
                        }
                        Button {
                            showPassword.toggle()
                        } label: {
                            Image(systemName: showPassword ? "eye.slash" : "eye")
                        }
                        .buttonStyle(.borderless)
                    }
                }
            case .m3uURL:
                Section("Playlist link") {
                    TextField("http://…", text: $p.url, axis: .vertical)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                }
            case .m3uFile:
                Section {
                    Text("A playlist file kept in The Player.").foregroundStyle(.secondary)
                } header: {
                    Text("Playlist file")
                } footer: {
                    Text("To use a newer file, add it as a new playlist.")
                }
            }
        }
    }

    private func addGuide() {
        let link = newGuide.trimmingCharacters(in: .whitespacesAndNewlines)
        guard link.lowercased().hasPrefix("http"), !p.extraEpg.contains(link), link != p.epgUrl else { return }
        p.extraEpg.append(link)
        newGuide = ""
    }

    private func shiftText(_ m: Int) -> String {
        if m == 0 { return "None" }
        let sign = m > 0 ? "+" : "−"
        let a = abs(m)
        return a % 60 == 0 ? "\(sign)\(a / 60) h" : "\(sign)\(a / 60) h \(a % 60) min"
    }
}
