import Foundation
import Observation
import PlayerCore
import UIKit

/// The iPhones and iPads of one person kept in step through iCloud, wherever they are (Ahmed asked for it, Dec 28: "like
/// Snappier"). iCloud's own storage for an app needs a paid Apple Developer account, so it goes through a folder of
/// iCloud Drive the person picks once on each device: iOS carries the files, no server of ours. See `CloudGroup`.
@Observable
@MainActor
final class CloudSync {
    static let shared = CloudSync()

    struct Peer: Codable, Equatable { var name: String; var at: Int64 }
    private struct Kept: Codable {
        var bookmark = Data()
        /// "The Player" inside the picked folder, when that wasn't an own one.
        var inner = ""
        var place = ""
        var skip: Set<String> = []
        var peers: [String: Peer] = [:]
    }

    enum Problem: LocalizedError {
        case notThere, wrongCode, already, noFolder
        var errorDescription: String? {
            switch self {
            case .notThere: "No device has turned iCloud on in this folder yet. Pick the same folder as on the first device; its files can take a minute to arrive."
            case .wrongCode: "That code isn't this folder's. It's on the first device: Settings, Devices, Backup, iCloud."
            case .already: "This folder is already used by another of your devices. Join it with its code instead."
            case .noFolder: "The folder can't be opened. Pick it again."
            }
        }
    }

    private(set) var on = false
    private(set) var status = ""
    private(set) var trouble = ""
    private(set) var busy = false
    var peers: [Peer] { kept.peers.values.sorted { $0.at > $1.at } }
    var place: String { kept.place }
    /// Not in iCloud: only this iPhone sees it.
    private(set) var stays = false
    private(set) var code = ""

    private var kept = Kept()
    @ObservationIgnored private var folder: CloudFolder?
    @ObservationIgnored private var seal: LinkSeal?
    @ObservationIgnored private var work: Task<Void, Never>?
    @ObservationIgnored private var due = Date.distantPast
    @ObservationIgnored private var seen: [String: Int] = [:]
    @ObservationIgnored private var state: SyncState?
    @ObservationIgnored private var changed: Date?
    @ObservationIgnored private var sent = Date.distantPast
    @ObservationIgnored private var sentText = Data()
    @ObservationIgnored private var last: Date?

    nonisolated private static let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("ThePlayer/cloud.json")
    private static let secretFile = file.deletingLastPathComponent().appendingPathComponent("cloud.key")

    /// "<key>|<code>": in the Keychain, or a file iOS keeps locked where the app has none (as `AutoSync.key`).
    private static var secret: String {
        get {
            let k = Keychain.get("cloudKey")
            return k.isEmpty ? (try? String(contentsOf: secretFile, encoding: .utf8)) ?? "" : k
        }
        set {
            Keychain.set("cloudKey", newValue)
            try? FileManager.default.removeItem(at: secretFile)
            if !newValue.isEmpty, Keychain.get("cloudKey") != newValue {
                try? Data(newValue.utf8).write(to: secretFile, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            }
        }
    }

    private init() {
        if let k = Disk.read(Kept.self, Self.file), !k.bookmark.isEmpty { kept = k }
        let s = Self.secret.split(separator: "|").map(String.init)
        if s.count == 2, let l = LinkSeal(s[0]), !kept.bookmark.isEmpty { seal = l; code = s[1]; on = true }
        #if DEBUG
        if DemoData.on, UserDefaults.standard.bool(forKey: "demoCloud") {
            on = true; code = "K7QM-2XRD-9HTA"; status = "Up to date · just now"
            kept.place = "The Player"
            kept.peers = ["a": Peer(name: "iPad", at: nowMs() - 40_000), "b": Peer(name: "iPhone", at: nowMs() - 3 * 3_600_000)]
        }
        #endif
    }

    // MARK: On and off

    /// The first device: a new group in [url], whose code the others type.
    func turnOn(_ url: URL) async throws {
        let c = CloudGroup.newCode()
        try await enter(url) { f in
            guard try await f.read(CloudGroup.file) == nil else { throw Problem.already }
            let (g, key) = try await Task.detached { try CloudGroup.make(c) }.value
            try await f.write(CloudGroup.file, JSONEncoder().encode(g))
            return (key, c)
        }
    }

    /// One more device, with the first one's code.
    func join(_ url: URL, code typed: String) async throws {
        try await enter(url) { f in
            guard let d = try await f.read(CloudGroup.file), let g = try? JSONDecoder().decode(CloudGroup.self, from: d) else { throw Problem.notThere }
            guard let key = await Task.detached(operation: { g.key(typed) }).value else { throw Problem.wrongCode }
            return (key, CloudGroup.shown(typed))
        }
    }

    private func enter(_ url: URL, _ open: (CloudFolder) async throws -> (key: String, code: String)) async throws {
        busy = true
        defer { busy = false }
        // (The access the picker gives; the kept bookmark opens it again later.)
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let mark = try? url.bookmarkData() else { throw Problem.noFolder }
        let inner = try await CloudFolder.inner(url)
        let f = CloudFolder(url, inner: inner)
        let made = try await open(f)
        guard let s = LinkSeal(made.key) else { throw Problem.wrongCode }
        close()
        Self.secret = made.key + "|" + made.code
        kept = Kept(bookmark: mark, inner: inner, place: inner.isEmpty ? url.lastPathComponent : inner)
        seal = s
        code = made.code
        on = true
        trouble = ""
        save()
        let others = try await f.list().filter { $0.hasSuffix(CloudGroup.ending) }.map { String($0.dropLast(CloudGroup.ending.count)) }
        AutoSync.shared.joinCloud(others.filter { $0 != AutoSync.shared.deviceId })
        start()
    }

    /// Everything stays here and on the others; this one only stops following them.
    func turnOff() async {
        let f = folder, mine = AutoSync.shared.deviceId + CloudGroup.ending
        work?.cancel()
        work = nil
        try? await f?.delete(mine)
        close()
        Self.secret = ""
        kept = Kept()
        seal = nil
        on = false
        code = ""
        status = ""
        trouble = ""
        try? FileManager.default.removeItem(at: Self.file)
        try? FileManager.default.removeItem(at: Self.file.appendingPathExtension("last"))
    }

    private func close() {
        work?.cancel()
        work = nil
        folder?.close()
        folder = nil
        seen = [:]
        state = nil
        changed = nil
        sent = .distantPast
        sentText = Data()
    }

    // MARK: Which playlists

    func follows(_ p: Playlist) -> Bool { !kept.skip.contains(AutoSync.shared.shared(p.id)) }

    func follow(_ p: Playlist, _ yes: Bool) {
        let id = AutoSync.shared.shared(p.id)
        if yes { kept.skip.remove(id) } else { kept.skip.insert(id) }
        save()
        seen = [:]
        state = nil
        now()
    }

    // MARK: Going on

    /// The app is on the screen.
    func start() {
        guard on, work == nil, let seal else { return }
        #if DEBUG
        if DemoData.on { return }
        #endif
        guard let f = openFolder() else { trouble = Problem.noFolder.localizedDescription; say(); return }
        folder = f
        f.watch { [weak self] in Task { @MainActor in self?.soon() } }
        due = Date()
        say()
        work = Task { [weak self] in
            while !Task.isCancelled {
                await self?.look(f, seal)
                try? await Task.sleep(for: .seconds(2))
            }
        }
    }

    private func openFolder() -> CloudFolder? {
        var old = false
        guard let url = try? URL(resolvingBookmarkData: kept.bookmark, bookmarkDataIsStale: &old) else { return nil }
        let f = CloudFolder(url, inner: kept.inner)
        f.open()
        if old, let again = try? url.bookmarkData() { kept.bookmark = again; save() }
        stays = !FileManager.default.isUbiquitousItem(at: url) && !url.path.contains("/Mobile Documents/")
        return f
    }

    func now() { due = Date(); changed = .distantPast; sent = .distantPast }
    private func soon() { due = min(due, Date().addingTimeInterval(1)) }

    /// The app is left: what changed goes out while iOS still lets it, then the folder is let go.
    func leave() {
        guard let f = folder, let seal else { return }
        work?.cancel()
        work = nil
        folder = nil
        let task = UIApplication.shared.beginBackgroundTask()
        Task {
            if state != Library.shared.syncState || changed != nil { try? await send(f, seal) }
            f.close()
            UIApplication.shared.endBackgroundTask(task)
        }
    }

    private func look(_ f: CloudFolder, _ seal: LinkSeal) async {
        guard !Library.shared.opening else { return }
        do {
            if Date() >= due {
                due = Date().addingTimeInterval(20)
                try await take(f, seal)
            }
            if Task.isCancelled { return }
            let here = Library.shared.syncState
            if here != state { state = here; if changed == nil { changed = Date() } }
            // Changes come together, and a film being watched moves on all the time: once a minute then.
            if let c = changed, Date().timeIntervalSince(c) > 4, Date().timeIntervalSince(sent) > 60 { try await send(f, seal) }
            trouble = ""
        } catch is CancellationError {
        } catch {
            trouble = error.localizedDescription
        }
        say()
    }

    private func send(_ f: CloudFolder, _ seal: LinkSeal) async throws {
        let snap = AutoSync.shared.forCloud(without: kept.skip)
        state = Library.shared.syncState
        let e = JSONEncoder()
        e.outputFormatting = .sortedKeys
        let text = (try? e.encode(snap)) ?? Data()
        // Nothing new; once in a while it says that this device is still there.
        if text != sentText || Date().timeIntervalSince(sent) > 3 * 86_400 {
            try await f.write(AutoSync.shared.deviceId + CloudGroup.ending, seal.pack(CloudNote(at: nowMs(), snapshot: snap)))
            sentText = text
        }
        changed = nil
        sent = Date()
        last = Date()
    }

    private func take(_ f: CloudFolder, _ seal: LinkSeal) async throws {
        var notes: [CloudNote] = [], strangers = 0
        let mine = AutoSync.shared.deviceId + CloudGroup.ending
        let names = try await f.list().filter { $0.hasSuffix(CloudGroup.ending) && $0 != mine }
        for n in names {
            // (One that hasn't come down yet is looked at again next time.)
            guard let d = try? await f.read(n) else { continue }
            // (Closed with chance in its first bytes: never the same twice.)
            let mark = d.hashValue
            guard seen[n] != mark else { continue }
            guard let note = try? seal.note(d) else { strangers += 1; continue }
            seen[n] = mark
            if nowMs() - note.at < CloudNote.old { notes.append(note) }
        }
        if Task.isCancelled || Library.shared.opening && !notes.isEmpty { notes.forEach { seen[$0.snapshot.deviceId + CloudGroup.ending] = nil }; return }
        for n in notes.sorted(by: { $0.at > $1.at }) {
            AutoSync.shared.fromCloud(n.snapshot, without: kept.skip)
            kept.peers[n.snapshot.deviceId] = Peer(name: n.snapshot.device, at: n.at)
        }
        let there = Set(names.map { String($0.dropLast(CloudGroup.ending.count)) })
        let gone = kept.peers.keys.filter { !there.contains($0) }
        gone.forEach { kept.peers[$0] = nil }
        if !notes.isEmpty || !gone.isEmpty { save() }
        last = Date()
        if strangers > 0 { throw SyncError("Another device in this folder uses a different code. Turn iCloud off there and join again.") }
    }

    private func save() {
        let k = kept
        Disk.write("cloud") {
            if let d = try? JSONEncoder().encode(k) { try? d.write(to: Self.file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
        }
    }

    private func say() {
        let s: String
        if !trouble.isEmpty { s = "Not up to date" }
        else if let last { s = "Up to date · " + (Date().timeIntervalSince(last) < 90 ? "just now" : last.formatted(.relative(presentation: .named))) }
        else { s = "Looking…" }
        if s != status { status = s }
    }
}

/// The folder in iCloud Drive: read and written the way iCloud asks (one at a time, away from the screen), and watched.
final class CloudFolder: NSObject, NSFilePresenter, @unchecked Sendable {
    private let picked: URL
    private let dir: URL
    private var scoped = false
    private var told: (@Sendable () -> Void)?
    private var watching = false
    private static let queue = DispatchQueue(label: "app.falak.player.cloud", qos: .utility)

    var presentedItemURL: URL? { dir }
    let presentedItemOperationQueue = OperationQueue()
    func presentedSubitemDidChange(at url: URL) { told?() }
    func presentedSubitemDidAppear(at url: URL) { told?() }
    func presentedItemDidChange() { told?() }

    init(_ url: URL, inner: String) {
        picked = url
        dir = inner.isEmpty ? url : url.appendingPathComponent(inner, isDirectory: true)
    }

    func open() { scoped = picked.startAccessingSecurityScopedResource() }

    func watch(_ told: @escaping @Sendable () -> Void) {
        self.told = told
        NSFileCoordinator.addFilePresenter(self)
        watching = true
    }

    func close() {
        if watching { NSFileCoordinator.removeFilePresenter(self); watching = false }
        told = nil
        // After what is still being written.
        Self.queue.async { [self] in if scoped { picked.stopAccessingSecurityScopedResource(); scoped = false } }
    }

    /// Where in [url] the files go: in it when it is ours already, called The Player or empty; else in a folder made there.
    static func inner(_ url: URL) async throws -> String {
        let own = "The Player"
        let here = try await CloudFolder(url, inner: "").list()
        if here.contains(CloudGroup.file) { return "" }
        if here.contains(own) { return own }
        if url.lastPathComponent == own || here.allSatisfy({ $0.hasPrefix(".") }) { return "" }
        return own
    }

    func list() async throws -> [String] {
        try await run { [self] in
            guard FileManager.default.fileExists(atPath: dir.path) else { return [] }
            return try coordinated(dir, writing: false) { u in
                // One that is only in the cloud so far can be there as ".name.icloud".
                try FileManager.default.contentsOfDirectory(atPath: u.path).map {
                    $0.hasPrefix(".") && $0.hasSuffix(".icloud") ? String($0.dropFirst().dropLast(7)) : $0
                }
            }
        }
    }

    /// Nil when there is no such file.
    func read(_ name: String) async throws -> Data? {
        guard try await list().contains(name) else { return nil }
        return try await run { [self] in
            let u = dir.appendingPathComponent(name)
            try? FileManager.default.startDownloadingUbiquitousItem(at: u)
            return try coordinated(u, writing: false) { try Data(contentsOf: $0) }
        }
    }

    func write(_ name: String, _ data: Data) async throws {
        try await run { [self] in
            if !FileManager.default.fileExists(atPath: dir.path) { try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true) }
            try coordinated(dir.appendingPathComponent(name), writing: true) { try data.write(to: $0, options: .atomic) }
        }
    }

    func delete(_ name: String) async throws {
        try await run { [self] in try coordinated(dir.appendingPathComponent(name), writing: true) { try FileManager.default.removeItem(at: $0) } }
    }

    private func run<T: Sendable>(_ body: @escaping @Sendable () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { c in Self.queue.async { c.resume(with: Result(catching: body)) } }
    }

    private func coordinated<T>(_ url: URL, writing: Bool, _ body: (URL) throws -> T) throws -> T {
        let c = NSFileCoordinator(filePresenter: watching ? self : nil)
        // iCloud out of reach doesn't hold everything up.
        let limit = DispatchWorkItem { c.cancel() }
        DispatchQueue.global().asyncAfter(deadline: .now() + 20, execute: limit)
        defer { limit.cancel() }
        var problem: NSError?
        var out: Result<T, Error>?
        if writing {
            c.coordinate(writingItemAt: url, options: .forReplacing, error: &problem) { u in out = Result { try body(u) } }
        } else {
            c.coordinate(readingItemAt: url, options: [], error: &problem) { u in out = Result { try body(u) } }
        }
        if let out { return try out.get() }
        throw problem ?? SyncError("iCloud didn't answer")
    }
}
