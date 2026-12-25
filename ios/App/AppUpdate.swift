import Foundation
import Observation
import PlayerCore
import SwiftUI
import UIKit

/// New versions of the iPhone app. An iPhone app can't replace itself: this one looks whether there is a newer version,
/// says what changed, and hands its file to Feather, which signs it and puts it in place. The versions stand in the
/// project's releases page on GitHub under the tag "ios" (a pre-release, which the Android app never offers), with a
/// small list in the form sideloading apps read, so Feather can also watch it by itself.
@Observable
@MainActor
final class AppUpdate {
    static let shared = AppUpdate()
    static let list = "https://github.com/to0olate2-wq/Project/releases/download/ios/source.json"

    struct Release: Equatable {
        var version: String
        var url: String
        var notes: String
        var date: String
        var size: Int64
    }

    private struct Source: Decodable {
        struct App: Decodable { var versions: [Version] }
        struct Version: Decodable {
            var version: String
            var downloadURL: String
            var localizedDescription: String?
            var date: String?
            var size: Int64?
        }
        var apps: [App]
    }

    private(set) var latest: Release?
    private(set) var checking = false
    private(set) var problem: String?
    private(set) var checkedAt: Date?

    var installed: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0" }
    var waiting: Release? { latest.flatMap { Self.newer($0.version, than: installed) ? $0 : nil } }

    /// "0.94" is newer than "0.93", part by part.
    static func newer(_ a: String, than b: String) -> Bool {
        a.compare(b, options: .numeric) == .orderedDescending
    }

    /// Looks again when the last look is older than six hours, or when asked to.
    func check(now asked: Bool = false) async {
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "demoUpdate") {
            latest = Release(version: "99.0", url: "https://example.com/ThePlayer.ipa", notes: "A new player.\nSubtitles that stay where you put them.", date: "2026-12-26", size: 58_000_000)
            checkedAt = Date()
            return
        }
        #endif
        if checking || (!asked && checkedAt.map { Date().timeIntervalSince($0) < 6 * 3600 } == true) { return }
        checking = true
        defer { checking = false }
        do {
            var request = URLRequest(url: URL(string: Self.list)!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            let (data, response) = try await URLSession.shared.data(for: request)
            checkedAt = Date()
            guard (response as? HTTPURLResponse)?.statusCode == 200 else {
                problem = "No version for the iPhone has been published yet."
                return
            }
            let v = try JSONDecoder().decode(Source.self, from: data).apps.first?.versions.first
            guard let v, v.downloadURL.hasPrefix("https://github.com/to0olate2-wq/Project/") else {
                problem = "The list of versions couldn't be read."
                return
            }
            latest = Release(version: v.version, url: v.downloadURL, notes: v.localizedDescription ?? "", date: String((v.date ?? "").prefix(10)), size: v.size ?? 0)
            problem = nil
        } catch {
            problem = "Couldn't look for a new version: \(error.localizedDescription)"
        }
    }
}

/// Settings → Update.
struct UpdateView: View {
    @State private var update = AppUpdate.shared
    @State private var noFeather = false
    @State private var copied = false

    var body: some View {
        List {
            Section {
                LabeledContent("This iPhone has", value: update.installed)
                if let l = update.latest { LabeledContent("Newest", value: l.version) }
            }
            if let new = update.waiting {
                Section {
                    Text(new.notes.isEmpty ? "Fixes and improvements." : new.notes)
                    Button { install(new) } label: {
                        Text("Update with Feather").fontWeight(.semibold).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    .listRowInsets(EdgeInsets(top: 10, leading: 16, bottom: 10, trailing: 16))
                } header: {
                    Text("What's new in \(new.version)")
                } footer: {
                    Text("Feather opens and asks to download\(new.size > 0 ? " (\(new.size / 1_000_000) MB)" : ""). Then sign and install it there, over this one: your playlists and settings stay.")
                }
                Section {
                    Button(copied ? "Copied" : "Copy the file's link") {
                        UIPasteboard.general.string = new.url
                        copied = true
                    }
                    if let url = URL(string: new.url) { Link("Download it in Safari", destination: url) }
                }
            } else {
                Section {
                    if update.checking {
                        HStack(spacing: 10) { ProgressView(); Text("Looking for a new version…") }
                    } else {
                        Text(update.problem ?? (update.latest == nil ? "Not looked yet." : "You have the newest version."))
                    }
                    Button("Look again") { Task { await update.check(now: true) } }.disabled(update.checking)
                }
            }
        }
        .navigationTitle("Update")
        .navigationBarTitleDisplayMode(.inline)
        .task { await update.check() }
        .alert("Feather didn't open", isPresented: $noFeather) {
            Button("OK") {}
        } message: {
            Text("Install Feather first, or use \u{201C}Download it in Safari\u{201D} and open the file with the app you install with.")
        }
    }

    private func install(_ r: AppUpdate.Release) {
        guard let url = URL(string: "feather://install/" + r.url) else { return }
        UIApplication.shared.open(url) { opened in if !opened { noFeather = true } }
    }
}
