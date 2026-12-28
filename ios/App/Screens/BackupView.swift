import PlayerCore
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Make a backup file, or bring one back: the same file as The Player on Android, so it moves both ways.
struct BackupView: View {
    @Environment(Library.self) private var library
    @State private var password = ""
    @State private var again = ""
    @State private var made: BackupDocument?
    @State private var saving = false
    @State private var picking = false
    @State private var opened: Data?
    @State private var openedFile: BackupFile?
    @State private var openPassword = ""
    @State private var message: String?
    @State private var problem: String?
    @State private var busy = false

    var body: some View {
        Form {
            Section {
                SecureField("Password (optional)", text: $password)
                    .textContentType(.newPassword)
                if !password.isEmpty {
                    SecureField("The password again", text: $again)
                        .textContentType(.newPassword)
                }
                Button {
                    make()
                } label: {
                    Label("Make a backup", systemImage: "square.and.arrow.down.on.square")
                }
                .disabled(library.playlists.isEmpty || !passwordOk || busy)
            } header: {
                Text("Make a backup")
            } footer: {
                Text(password.isEmpty
                     ? "Playlists with their logins, favourites, recently watched and where films were left. With a password, nobody who finds the file can read the logins."
                     : password.count < Backup.minPassword ? "At least \(Backup.minPassword) characters." : "Keep the password: without it the file can't be opened.")
            }
            Section {
                Button {
                    picking = true
                } label: {
                    Label("Restore from a backup", systemImage: "arrow.counterclockwise")
                }
            } footer: {
                Text("A backup from The Player on this \(Device.word) or on Android. What the file has comes back; nothing here is removed.")
            }
            if let openedFile {
                Section {
                    if Backup.isLocked(openedFile) {
                        SecureField("The backup's password", text: $openPassword)
                        Button("Open") { unlock() }.disabled(openPassword.isEmpty || busy)
                    } else {
                        Text("From \(openedFile.device.isEmpty ? "another device" : openedFile.device), \(Date(timeIntervalSince1970: Double(openedFile.made) / 1000).formatted(date: .abbreviated, time: .shortened)): \(Backup.summary(openedFile)).")
                        Button("Restore") {
                            message = library.restore(openedFile).describe
                            self.openedFile = nil
                        }
                    }
                }
            }
            if let message {
                Section { Label(message, systemImage: "checkmark.circle.fill").foregroundStyle(.green) }
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .navigationTitle("Backup")
        .fileExporter(isPresented: $saving, document: made, contentType: .json,
                      defaultFilename: Backup.fileName(nowMs())) { result in
            switch result {
            case .success: message = "Backup saved."
            case .failure(let e): problem = e.localizedDescription
            }
            made = nil
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.json, .plainText, .data]) { result in
            problem = nil
            message = nil
            switch result {
            case .success(let url):
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                do {
                    let data = try Data(contentsOf: url)
                    openedFile = try Backup.outside(data)
                    opened = data
                    openPassword = ""
                } catch {
                    problem = error.localizedDescription
                }
            case .failure(let e):
                problem = e.localizedDescription
            }
        }
    }

    private var passwordOk: Bool {
        password.isEmpty || (password.count >= Backup.minPassword && password == again)
    }

    private func make() {
        problem = nil
        message = nil
        // A password is worked over 200,000 times on purpose: away from the screen.
        let work = library.backupWork(device: UIDevice.current.name, password: password.isEmpty ? nil : password)
        busy = true
        Task {
            defer { busy = false }
            do {
                made = BackupDocument(data: try await Task.detached(priority: .userInitiated) { try work() }.value)
                saving = true
            } catch {
                problem = error.localizedDescription
            }
        }
    }

    private func unlock() {
        guard let opened else { return }
        problem = nil
        let word = openPassword
        busy = true
        Task {
            defer { busy = false }
            do {
                openedFile = try await Task.detached(priority: .userInitiated) { try Backup.read(opened, password: word) }.value
            } catch {
                problem = error.localizedDescription
            }
        }
    }
}

struct BackupDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    let data: Data

    init(data: Data) { self.data = data }

    init(configuration: ReadConfiguration) throws {
        data = configuration.file.regularFileContents ?? Data()
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}
