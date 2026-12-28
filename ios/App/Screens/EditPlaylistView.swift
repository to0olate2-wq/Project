import PlayerCore
import SwiftUI

/// A playlist's page, as the iPhone's Settings shows a Wi-Fi network or a mail account: what it is at the top, then its
/// name, its link or login and its TV guides with a label beside each, and Remove at the bottom.
struct EditPlaylistView: View {
    let original: Playlist
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var p: Playlist
    @State private var newGuide = ""
    @State private var removing = false

    init(_ playlist: Playlist) {
        original = playlist
        _p = State(initialValue: playlist)
    }

    @State private var account: Account?

    var body: some View {
        NavigationStack {
            Form {
                header
                Section {
                    FormField(label: "Name", text: $p.name, prompt: original.name)
                        .textInputAutocapitalization(.words)
                }
                if !p.isCombined {
                    connection
                }
                if let acct = account {
                    Section("Subscription") {
                        if !acct.status.isEmpty { LabeledContent("Status", value: acct.status) }
                        if let end = acct.expires {
                            let days = Int((end - nowMs()) / 86_400_000)
                            LabeledContent("Ends") {
                                Text(Date(timeIntervalSince1970: Double(end) / 1000).formatted(date: .abbreviated, time: .omitted))
                                    + Text(days >= 0 ? " · in \(days) days" : " · ended").foregroundStyle(days < 7 ? Color.red : Color.secondary)
                            }
                        } else {
                            LabeledContent("Ends", value: "No end date")
                        }
                        if let max = acct.max, max > 0 {
                            LabeledContent("Watching now", value: "\(acct.active ?? 0) of \(max) screens")
                        }
                    }
                }
                Section {
                    FormField(label: "Guide link", text: $p.epgUrl, prompt: "Your provider's")
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    ForEach(p.extraEpg, id: \.self) { link in
                        HStack(spacing: 12) {
                            Text("Extra").frame(width: 92, alignment: .leading)
                            Text(link).font(.callout).foregroundStyle(.secondary).lineLimit(1).truncationMode(.middle)
                        }
                    }
                    .onDelete { p.extraEpg.remove(atOffsets: $0) }
                    HStack(spacing: 12) {
                        Image(systemName: "plus.circle.fill")
                            .foregroundStyle(.green)
                            .frame(width: 92, alignment: .leading)
                            .accessibilityHidden(true)
                        TextField("Add another guide link", text: $newGuide)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                            .onSubmit(addGuide)
                        if newGuide.lowercased().hasPrefix("http") {
                            Button("Add", action: addGuide).buttonStyle(.borderless).fontWeight(.semibold)
                        }
                    }
                    Stepper(value: $p.epgShiftMinutes, in: -720...720, step: 30) {
                        HStack(spacing: 12) {
                            Text("Time fix").frame(width: 92, alignment: .leading)
                            Text(shiftText(p.epgShiftMinutes)).foregroundStyle(.secondary)
                        }
                    }
                } header: {
                    Text("TV guide")
                } footer: {
                    Text("Leave the guide link empty to use your provider's. Extra guides fill in channels it leaves out; swipe left on one to remove it. If programmes show an hour early or late, use Time fix.")
                }
                if !p.isCombined {
                    Section {
                        FormField(label: "User agent", text: $p.userAgent, prompt: "The Player's own")
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                    } header: {
                        Text("Advanced")
                    } footer: {
                        Text("Only if your provider asks for a particular one.")
                    }
                }
                Section {
                    Button("Remove This Playlist", role: .destructive) { removing = true }
                        .frame(maxWidth: .infinity)
                }
            }
            .navigationTitle(p.name.isBlank ? original.name : p.name)
            .task { account = await library.account(original) }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save)
                        .fontWeight(.semibold)
                        .disabled(!p.isCombined && p.type != .m3uFile && p.url.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .confirmationDialog("Remove \(original.name)?", isPresented: $removing, titleVisibility: .visible) {
                Button("Remove", role: .destructive) {
                    library.remove(original)
                    dismiss()
                }
            } message: {
                Text("Its saved channels are deleted from this \(Device.word).")
            }
        }
    }

    /// The playlist's picture, kind and whether it's the one open, as the top of an iPhone settings page.
    private var header: some View {
        Section {
            VStack(spacing: 10) {
                IconTile(symbol: p.tileSymbol, color: p.tileColor, size: 64)
                Text(p.name.isBlank ? original.name : p.name)
                    .brandHeading(.title2)
                    .multilineTextAlignment(.center)
                Text(p.kindTitle).font(.subheadline).foregroundStyle(.secondary)
                if original.id == library.currentId {
                    HStack(spacing: 5) {
                        Image(systemName: "checkmark.circle.fill")
                        Text("Open now")
                    }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Theme.accent)
                } else {
                    Button {
                        library.open(original)
                        dismiss()
                    } label: {
                        Text("Use This Playlist").font(.subheadline.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.capsule)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 4)
        }
        .listRowBackground(Color.clear)
    }

    @ViewBuilder private var connection: some View {
        if p.isPortal {
            Section("Portal") {
                FormField(label: "Address", text: $p.url, prompt: "http://example.com/c/")
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                FormField(label: "MAC", text: $p.mac, prompt: "00:1A:79:…")
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
            }
        } else {
            switch p.type {
            case .xtream:
                Section("Login") {
                    FormField(label: "Server", text: $p.url, prompt: "http://example.com:8080")
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    FormField(label: "Username", text: $p.username, prompt: "Required")
                        .textContentType(.username).textInputAutocapitalization(.never).autocorrectionDisabled()
                    FormField(label: "Password", text: $p.password, prompt: "Required", secure: true)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                }
            case .m3uURL:
                Section("Playlist link") {
                    TextField("http://…", text: $p.url, axis: .vertical)
                        .lineLimit(1...4)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                }
            case .m3uFile:
                Section {
                    Label("A playlist file kept in The Player", systemImage: "doc.fill").foregroundStyle(.secondary)
                } header: {
                    Text("Playlist file")
                } footer: {
                    Text("To use a newer file, add it as a new playlist.")
                }
            }
        }
    }

    private func save() {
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
