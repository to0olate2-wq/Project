import Foundation
import Network
import Observation
import PlayerCore
import UIKit

/// Linked with The Player on an Android phone or TV: favourites, Continue watching and the rest follow by themselves
/// while both apps are open on the same Wi-Fi. This iPhone finds the linked devices, sends what it has and takes back
/// what they made of it together (they answer with the result), when the app opens, soon after a change, and once a
/// minute. iOS lets no app wait for others in the background, so the iPhone always asks and never listens.
@Observable
@MainActor
final class AutoSync {
    static let shared = AutoSync()

    private(set) var linked = !AutoSync.key.isEmpty
    /// "Living room TV · just now", for the page.
    private(set) var status = ""
    private(set) var nearby = 0
    @ObservationIgnored private var meta = SyncMeta()
    @ObservationIgnored private var browser: NWBrowser?
    @ObservationIgnored private var found: [String: NWEndpoint] = [:]
    @ObservationIgnored private var work: Task<Void, Never>?
    @ObservationIgnored private var last: SyncState?
    @ObservationIgnored private var due = Date.distantPast
    @ObservationIgnored private var busy = false
    /// Why the last swap didn't work, if it didn't.
    private(set) var trouble = ""
    private static let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("ThePlayer/link.json")

    /// The linked devices' shared key: in the Keychain, or, where the app was signed in a way that has none, in a file
    /// iOS keeps locked like the playlists' own.
    private static var key: String {
        get {
            let k = Keychain.get("linkKey")
            return k.isEmpty ? (try? String(contentsOf: keyFile, encoding: .utf8)) ?? "" : k
        }
        set {
            Keychain.set("linkKey", newValue)
            try? FileManager.default.removeItem(at: keyFile)
            if !newValue.isEmpty, Keychain.get("linkKey") != newValue {
                try? Data(newValue.utf8).write(to: keyFile, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            }
        }
    }
    private static let keyFile = file.deletingLastPathComponent().appendingPathComponent("link.key")

    private init() {
        if let d = try? Data(contentsOf: Self.file), let m = try? JSONDecoder().decode(SyncMeta.self, from: d) { meta = m }
        if meta.deviceId.isEmpty { meta.deviceId = UUID().uuidString.lowercased() }
        say()
    }

    var deviceId: String { meta.deviceId }
    var names: [String] { meta.peers.values.sorted { $0.lastSync > $1.lastSync }.map(\.name) }

    /// Linked just now, from the page with the code.
    func link(key: String, peer: String, name: String) {
        stop()
        Self.key = key
        meta = SyncMeta(deviceId: meta.deviceId)
        meta.peers[peer] = SyncMeta.Peer(name: name, lastSync: 0)
        linked = true
        save()
        say()
        start()
    }

    /// Everything stays on both sides; they only stop following each other.
    func unlink() {
        stop()
        Self.key = ""
        meta = SyncMeta(deviceId: meta.deviceId)
        linked = false
        status = ""
        save()
    }

    /// The app is on the screen.
    func start() {
        guard linked, work == nil, let seal = LinkSeal(Self.key) else { return }
        #if DEBUG
        if DemoData.on { return }
        #endif
        let b = NWBrowser(for: .bonjour(type: "_theplayersync._tcp", domain: nil), using: .tcp)
        let mark = "tp-\(seal.tag)-"
        b.browseResultsChangedHandler = { [weak self] results, _ in
            var list: [String: NWEndpoint] = [:]
            for r in results { if case let .service(name, _, _, _) = r.endpoint, name.hasPrefix(mark) { list[name] = r.endpoint } }
            Task { @MainActor in self?.turnedUp(list) }
        }
        b.start(queue: .main)
        browser = b
        due = Date()
        work = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(2))
                await self?.look(seal)
            }
        }
    }

    /// The app is left: nothing goes on.
    func stop() {
        work?.cancel()
        work = nil
        browser?.cancel()
        browser = nil
        found = [:]
        nearby = 0
        save()
    }

    func now() { due = Date() }

    private func turnedUp(_ list: [String: NWEndpoint]) {
        if list.keys.contains(where: { found[$0] == nil }) { due = Date() }
        found = list
        nearby = list.count
        say()
    }

    /// Dates what was changed here, and swaps with the others when it's time.
    private func look(_ seal: LinkSeal) async {
        guard !busy, !Library.shared.opening else { return }
        let state = Library.shared.syncState
        if state != last {
            let changed = SyncMerge.note(&meta, state, now: nowMs())
            // Several changes usually come together.
            if last != nil && changed { due = min(due, Date().addingTimeInterval(4)) }
            last = state
            save()
        }
        guard Date() >= due, !found.isEmpty else { return }
        due = Date().addingTimeInterval(60)
        busy = true
        defer { busy = false }
        for (_, end) in found.sorted(by: { $0.key < $1.key }) {
            let state = Library.shared.syncState
            SyncMerge.note(&meta, state, now: nowMs())
            let ours = SyncMerge.snapshot(meta, state, device: UIDevice.current.name)
            let joining = meta.first
            let theirs: SyncSnapshot
            do {
                theirs = try await Self.exchange(end, seal, ours)
                trouble = ""
            } catch {
                trouble = error.localizedDescription
                due = Date().addingTimeInterval(20)
                say()
                continue
            }
            // What was changed while waiting is newer than the answer.
            let here = Library.shared.syncState
            if !joining { SyncMerge.note(&meta, here, now: nowMs()) }
            let made = SyncMerge.merge(&meta, here, theirs, now: nowMs())
            if made != here { Library.shared.take(made) }
            last = Library.shared.syncState
            // The first time, what the two have together goes back at once.
            if joining { due = Date() }
            save()
            say()
        }
    }

    private nonisolated static func exchange(_ end: NWEndpoint, _ seal: LinkSeal, _ ours: SyncSnapshot) async throws -> SyncSnapshot {
        guard let address = await DeviceFinder.address(of: end), let url = URL(string: "http://\(address)/sync") else {
            throw SyncError("it was found but couldn't be reached")
        }
        var r = URLRequest(url: url, timeoutInterval: 20)
        r.httpMethod = "POST"
        r.setValue(seal.tag, forHTTPHeaderField: "X-Group")
        r.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        r.httpBody = try seal.pack(ours)
        let (data, resp) = try await URLSession.shared.data(for: r)
        guard (resp as? HTTPURLResponse)?.statusCode == 200 else { throw SyncError("it answered with an error") }
        return try seal.unpack(data)
    }

    private func save() {
        let m = meta
        Disk.write("link") {
            if let d = try? JSONEncoder().encode(m) {
                try? d.write(to: Self.file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            }
        }
    }

    private func say() {
        guard linked else { return }
        let p = meta.peers.values.max { $0.lastSync < $1.lastSync }
        guard let p, p.lastSync > 0 else {
            status = nearby > 0 ? (trouble.isEmpty ? "Linked. Swapping for the first time…" : "Linked, but nothing went across yet: \(trouble)") : "Linked. Open The Player on the other device too."
            return
        }
        let when = Date(timeIntervalSince1970: Double(p.lastSync) / 1000)
        status = "\(p.name) · " + (Date().timeIntervalSince(when) < 90 ? "just now" : when.formatted(.relative(presentation: .named)))
    }
}

extension Library {
    var syncState: SyncState { SyncState(playlists: playlists, watching: watching, settings: Prefs.shared.settings) }
}
