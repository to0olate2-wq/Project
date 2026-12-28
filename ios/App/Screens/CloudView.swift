import PlayerCore
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// iCloud: turned on once on each device, with a folder of iCloud Drive and a code.
struct CloudView: View {
    @Environment(Library.self) private var library
    @State private var cloud = CloudSync.shared
    @State private var typed = ""
    @State private var joining = false
    @State private var picking = false
    @State private var problem: String?
    @State private var ending = false
    @State private var copied = false

    var body: some View {
        List {
            if cloud.on { running } else { start }
        }
        .navigationTitle("iCloud")
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $picking, allowedContentTypes: [.folder]) { r in
            guard case .success(let url) = r else { return }
            problem = nil
            let code = joining ? typed : nil
            Task {
                do {
                    if let code { try await cloud.join(url, code: code) } else { try await cloud.turnOn(url) }
                    typed = ""
                } catch {
                    problem = error.localizedDescription
                    if case CloudSync.Problem.already = error { withAnimation { joining = true } }
                }
            }
        }
        .confirmationDialog("Turn iCloud off on this device?", isPresented: $ending, titleVisibility: .visible) {
            Button("Turn off", role: .destructive) { Task { await cloud.turnOff() } }
        } message: {
            Text("Everything stays on this device and on the others. They only stop following each other.")
        }
    }

    @ViewBuilder private var start: some View {
        Section {
            VStack(alignment: .leading, spacing: 8) {
                Label("The same on all your iPhones and iPads", systemImage: "icloud.fill").font(.headline)
                Text("Playlists with their logins, favourites, where films were left, your order, renamed channels, hidden groups and profiles, wherever the devices are.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            .padding(.vertical, 4)
        }
        Section {
            Picker("This device", selection: $joining.animation()) {
                Text("First device").tag(false)
                Text("I have a code").tag(true)
            }
            .pickerStyle(.segmented)
            .listRowSeparator(.hidden)
            if joining {
                TextField("Code, like K7QM-2XRD-9HTA", text: $typed)
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .onChange(of: typed) { _, v in
                        let s = CloudGroup.shown(v)
                        if s != v { typed = s }
                    }
            }
            Button { picking = true } label: { Label("Choose the folder", systemImage: "folder") }
                .disabled(cloud.busy || (joining && CloudGroup.clean(typed).count != 12))
            if cloud.busy { HStack(spacing: 10) { ProgressView(); Text("Opening the folder…") } }
            if let problem { Text(problem).font(.callout).foregroundStyle(.red) }
        } footer: {
            Text(joining
                ? "The code is on the first device: Settings, Devices, Backup, iCloud. Then choose the same folder in iCloud Drive as there."
                : "Choose iCloud Drive, make a new folder called The Player, open it and touch Open. You get a code for your other devices.")
        }
    }

    @ViewBuilder private var running: some View {
        Section {
            Label(cloud.status, systemImage: cloud.trouble.isEmpty ? "checkmark.icloud.fill" : "exclamationmark.icloud.fill")
            if !cloud.trouble.isEmpty { Text(cloud.trouble).font(.callout).foregroundStyle(.red) }
            if cloud.stays { Text("This folder is only on this device. For iCloud, turn it off here and choose one in iCloud Drive.").font(.callout).foregroundStyle(.orange) }
            Button("Sync now") { cloud.now() }
        } footer: {
            Text("Folder: \(cloud.place). It syncs while The Player is open. iCloud usually needs a few seconds, sometimes a minute or two.")
        }
        Section {
            HStack {
                Text(cloud.code).font(.title3.monospaced().weight(.semibold)).minimumScaleFactor(0.7).lineLimit(1)
                Spacer()
                Button(copied ? "Copied" : "Copy") {
                    UIPasteboard.general.setItems([[UTType.plainText.identifier: cloud.code]], options: [.expirationDate: Date().addingTimeInterval(300)])
                    copied = true
                }
                .buttonStyle(.bordered)
            }
        } header: {
            Text("Code for another device")
        } footer: {
            Text("There: Settings, Devices, Backup, iCloud, I have a code. Then the same folder. Your logins are in the folder, locked with this code: keep it to yourself.")
        }
        if !cloud.peers.isEmpty {
            Section("Your other devices") {
                ForEach(Array(cloud.peers.enumerated()), id: \.offset) { _, p in
                    HStack {
                        Label(p.name, systemImage: p.name.contains("iPad") ? "ipad" : "iphone")
                        Spacer()
                        Text(Date(timeIntervalSince1970: Double(p.at) / 1000).formatted(.relative(presentation: .named))).foregroundStyle(.secondary)
                    }
                }
            }
        }
        if !library.playlists.isEmpty {
            Section {
                ForEach(library.playlists) { p in
                    Toggle(p.name, isOn: Binding { cloud.follows(p) } set: { cloud.follow(p, $0) })
                }
            } header: {
                Text("Playlists that follow")
            } footer: {
                Text("One that is off stays only on this device. Removing one that is on removes it on your other devices too. Playlists added from a file aren't copied.")
            }
        }
        Section { Button("Turn off on this device", role: .destructive) { ending = true } }
    }
}
