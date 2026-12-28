import CommonCrypto
import Foundation
import PlayerCore
import UIKit
@preconcurrency import UserNotifications

/// Recordings of live TV: "Record" in the player and in the TV guide, "Record series", and replays saved from
/// the provider's archive. Android's RecordCenter, made for the iPhone: iOS doesn't let an app wake itself to
/// record, so a planned recording runs while The Player is open (or playing in the background), and a
/// notification at its start time is the reminder to open it.
@Observable
@MainActor
final class RecordCenter {
    static let shared = RecordCenter()

    private(set) var book = RecordBook()
    @ObservationIgnored let folder: URL
    @ObservationIgnored private let bookFile: URL
    @ObservationIgnored private var running: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var captures: [String: any Recorder] = [:]
    @ObservationIgnored private var timer: Timer?
    @ObservationIgnored private var background: UIBackgroundTaskIdentifier = .invalid

    private init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("ThePlayer", isDirectory: true)
        folder = base.appendingPathComponent("Recordings", isDirectory: true)
        bookFile = base.appendingPathComponent("recordings.json")
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var url = folder
        var keep = URLResourceValues()
        keep.isExcludedFromBackup = true
        try? url.setResourceValues(keep)
        #if DEBUG
        if DemoData.on {
            book = DemoData.recordings()
            return
        }
        #endif
        // (A list that can't be read is taken from its last good copy: starting empty would lose the recordings.)
        if let b = Disk.read(RecordBook.self, bookFile) { book = b }
        // Recordings that were under way when the app was closed.
        let now = nowMs()
        for i in book.recordings.indices where book.recordings[i].state == .recording {
            closeUp(i, note: "Stopped when The Player was closed.", now: now)
        }
        save()
        timer = Timer.scheduledTimer(withTimeInterval: 10, repeats: true) { _ in
            Task { @MainActor in RecordCenter.shared.tick() }
        }
        tick()
    }

    // MARK: What the screens ask

    /// A live channel with a web address, or a MAC portal's (its link is asked for when the recording starts).
    static func canRecord(_ ch: Channel) -> Bool {
        ch.kind == .live && (ch.url.hasPrefix("http://") || ch.url.hasPrefix("https://") || Portal.parseLink(ch.url) != nil)
    }

    /// Another channel of a MAC portal than [ch] is being recorded.
    func busyWith(portalOther ch: Channel) -> Bool {
        book.recordings.contains { $0.state == .recording && $0.channelId != ch.id && Portal.parseLink($0.url) != nil }
    }

    func recording(_ id: String) -> Recording? { book.recordings.first { $0.id == id } }

    /// A recording planned or under way for [prog] on [channelId].
    func planned(_ channelId: String, _ prog: Program) -> Recording? {
        book.recordings.first { $0.channelId == channelId && $0.progStart == prog.start && ($0.state == .scheduled || $0.state == .recording) }
    }

    /// The recording [channelId] is being recorded by now, if any.
    func busyNow(_ channelId: String) -> Recording? {
        book.recordings.first { $0.channelId == channelId && $0.state == .recording }
    }

    func ruleFor(_ channelId: String, _ title: String) -> SeriesRule? {
        book.rules.first { $0.channelId == channelId && RecordRules.key($0.title) == RecordRules.key(title) }
    }

    var usedSpace: Int64 { book.recordings.filter { $0.state == .done || $0.state == .recording }.reduce(0) { $0 + $1.size } }

    /// A saved recording as something the player plays (the file).
    func playable(_ r: Recording) -> Channel? {
        guard !r.file.isEmpty else { return nil }
        let url = folder.appendingPathComponent(r.file)
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        return Channel(id: "rec:" + r.id, name: r.title, group: r.channelName, url: url.absoluteString, logo: r.logo, kind: .movie,
                       info: r.channelName)
    }

    // MARK: Changes

    private var early: Int64 { 2 * 60_000 }
    private var late: Int64 { 5 * 60_000 }

    private func newId() -> String { String(Int64(Date().timeIntervalSince1970 * 1000), radix: 36) + String(Int.random(in: 1000 ... 9999)) }

    private func make(_ p: Playlist?, _ ch: Channel, _ prog: Program?, start: Int64, stop: Int64, ruleId: String = "") -> Recording {
        Recording(id: newId(), playlistId: p?.id ?? "", channel: ch, program: prog, start: start, stop: stop, url: ch.url,
                  userAgent: ch.userAgent.isEmpty ? (p?.userAgent ?? "") : ch.userAgent, ruleId: ruleId, now: nowMs())
    }

    /// Records [ch] now until [until].
    @discardableResult
    func recordNow(_ p: Playlist?, _ ch: Channel, _ prog: Program?, until: Int64) -> Recording? {
        guard Self.canRecord(ch) else { return nil }
        if let busy = busyNow(ch.id) { return busy }
        let now = nowMs()
        let r = make(p, ch, prog, start: now, stop: max(until, now + 60_000))
        book.recordings.append(r)
        save()
        tick()
        return r
    }

    /// Plans [prog] on [ch] (from the TV guide); if it's on now, it starts at once.
    @discardableResult
    func schedule(_ p: Playlist?, _ ch: Channel, _ prog: Program, ruleId: String = "") -> Recording? {
        guard Self.canRecord(ch) else { return nil }
        if let r = planned(ch.id, prog) { return r }
        let now = nowMs()
        guard prog.stop > now else { return nil }
        let r = make(p, ch, prog, start: max(prog.start - early, now), stop: prog.stop + late, ruleId: ruleId)
        book.recordings.append(r)
        save()
        remind(r)
        tick()
        return r
    }

    /// Saves a past programme from the provider's archive ([url]: its replay).
    @discardableResult
    func saveReplay(_ p: Playlist?, _ ch: Channel, _ prog: Program, url: String) -> Recording {
        if let r = planned(ch.id, prog), r.replay { return r }
        let now = nowMs()
        var r = make(p, ch, prog, start: now, stop: now + (prog.stop - prog.start) + 20 * 60_000)
        r.url = url
        r.replay = true
        book.recordings.append(r)
        save()
        tick()
        return r
    }

    /// "Record series": every programme called [prog]'s name on [ch], this one too.
    func addRule(_ p: Playlist?, _ ch: Channel, _ prog: Program, programsOf: (String) -> [Program]?) {
        let rule: SeriesRule
        if let r = ruleFor(ch.id, prog.title) {
            rule = r
        } else {
            rule = SeriesRule(id: newId(), playlistId: p?.id ?? "", channelId: ch.id, channelName: ch.name, title: prog.title,
                              logo: ch.logo, addedAt: nowMs())
            book.rules.append(rule)
        }
        schedule(p, ch, prog, ruleId: rule.id)
        planRules(p, programsOf: programsOf, channels: [ch.id: ch])
    }

    func removeRule(_ id: String) {
        let gone = book.recordings.filter { $0.ruleId == id && $0.state == .scheduled }
        book.rules.removeAll { $0.id == id }
        book.recordings.removeAll { $0.ruleId == id && $0.state == .scheduled }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: gone.map { "rec:" + $0.id })
        save()
    }

    /// The guide was read: the series rules plan what's on in the next 3 days.
    func planRules(_ p: Playlist?, programsOf: (String) -> [Program]?, channels: [String: Channel]) {
        guard let p, book.rules.contains(where: { $0.playlistId == p.id }) else { return }
        let now = nowMs()
        let added = RecordRules.plan(book, playlistId: p.id, programsOf: { id in channels[id].flatMap { programsOf($0.epgKey) } },
                                     now: now, horizonMs: 3 * 86_400_000) { rule, prog in
            guard let ch = channels[rule.channelId] else { return nil }
            return make(p, ch, prog, start: max(prog.start - early, now), stop: prog.stop + late, ruleId: rule.id)
        }
        guard !added.isEmpty else { return }
        book.recordings += added
        save()
        added.forEach(remind)
        tick()
    }

    /// Stops a recording now, keeping what it has (or cancels a planned one).
    func stop(_ id: String) {
        guard let r = recording(id) else { return }
        if r.state == .scheduled { return cancel(id) }
        captures[id]?.stop(note: nil)
    }

    /// A planned recording is called off (a series rule won't plan it again).
    func cancel(_ id: String) {
        guard let r = recording(id) else { return }
        book.recordings.removeAll { $0.id == id }
        if !r.ruleId.isEmpty { book.skipped = Array((book.skipped + [r.slot]).suffix(300)) }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["rec:" + id])
        save()
    }

    /// Removes a recording and its file (stopping it first if it's being made).
    func delete(_ id: String) {
        guard let r = recording(id) else { return }
        captures[id]?.stop(note: nil)
        running[id]?.cancel()
        running[id] = nil
        captures[id] = nil
        book.recordings.removeAll { $0.id == id }
        if !r.ruleId.isEmpty { book.skipped = Array((book.skipped + [r.slot]).suffix(300)) }
        if !r.file.isEmpty { try? FileManager.default.removeItem(at: folder.appendingPathComponent(r.file)) }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["rec:" + id])
        save()
    }

    // MARK: Running

    /// Starts what is due, and gives up on what was missed.
    func tick() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let now = nowMs()
        var changed = false
        for i in book.recordings.indices {
            let r = book.recordings[i]
            guard r.state == .scheduled else { continue }
            if r.stop <= now {
                book.recordings[i].state = .failed
                book.recordings[i].note = "The Player wasn't open while it was on."
                changed = true
            } else if r.start <= now {
                begin(i, now: now)
                changed = true
            }
        }
        if changed { save() }
        holdOnInBackground()
    }

    private func begin(_ i: Int, now: Int64) {
        let r = book.recordings[i]
        let name = uniqueName(RecordRules.fileName(r))
        book.recordings[i].state = .recording
        book.recordings[i].startedAt = now
        book.recordings[i].file = name
        let agent = r.userAgent.isEmpty ? defaultUserAgent : r.userAgent
        let file = folder.appendingPathComponent(name)
        let capture: any Recorder = Portal.parseLink(r.url) != nil ? PortalRecorder(r, file: file)
            : Self.recorder(r, url: r.url, userAgent: agent, file: file)
        captures[r.id] = capture
        let id = r.id
        running[id] = Task.detached(priority: .utility) {
            let problem = await capture.run { bytes in
                Task { @MainActor in RecordCenter.shared.grew(id, bytes) }
            }
            await MainActor.run { RecordCenter.shared.ended(id, problem: problem, bytes: capture.bytes) }
        }
    }

    /// The channel's one connection, shared with the player when it's being watched; a playlist of parts has its own.
    static func recorder(_ r: Recording, url: String, userAgent agent: String, file: URL,
                         renew: (@Sendable () async -> String?)? = nil) -> any Recorder {
        !r.replay && LiveShare.takes(url)
            ? SharedRecorder(LiveShare.open(url, userAgent: agent, referrer: r.referrer), recording: r, url: url, userAgent: agent, file: file, renew: renew)
            : Capture(url: url, userAgent: agent, referrer: r.referrer, file: file, stopAt: r.stop, finite: r.replay)
    }

    /// The link a MAC portal gives now for what [r] records.
    static func link(_ r: Recording) async throws -> Channel {
        let ch = Channel(id: r.channelId, name: r.channelName, group: "", url: r.url, kind: r.replay ? .movie : .live)
        return try await Library.shared.playable(ch, in: Library.shared.playlists.first { $0.id == r.playlistId })
    }

    private func grew(_ id: String, _ bytes: Int64) {
        // (Deleted while it was being made: only the phone is told that nothing holds it awake any more.)
        guard let i = book.recordings.firstIndex(where: { $0.id == id }) else { holdOnInBackground(); return }
        book.recordings[i].size = bytes
    }

    private func ended(_ id: String, problem: String?, bytes: Int64) {
        running[id] = nil
        captures[id] = nil
        // (Deleted while it was being made: only the phone is told that nothing holds it awake any more.)
        guard let i = book.recordings.firstIndex(where: { $0.id == id }) else { holdOnInBackground(); return }
        book.recordings[i].size = bytes
        closeUp(i, note: problem, now: nowMs())
        save()
        holdOnInBackground()
    }

    /// Done if anything was saved, else failed.
    private func closeUp(_ i: Int, note: String?, now: Int64) {
        let r = book.recordings[i]
        let url = folder.appendingPathComponent(r.file)
        let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0
        book.recordings[i].size = size
        book.recordings[i].endedAt = now
        if size > 0 {
            book.recordings[i].state = .done
            book.recordings[i].note = note ?? ""
        } else {
            book.recordings[i].state = .failed
            book.recordings[i].note = note ?? "Nothing came from the provider."
            if !r.file.isEmpty { try? FileManager.default.removeItem(at: url) }
        }
    }

    private func uniqueName(_ base: String) -> String {
        var name = base + ".ts"
        var n = 2
        while FileManager.default.fileExists(atPath: folder.appendingPathComponent(name).path)
            || book.recordings.contains(where: { $0.file == name }) {
            name = "\(base) (\(n)).ts"
            n += 1
        }
        return name
    }

    /// While something records, ask iOS for the time it allows after the app leaves the screen.
    private func holdOnInBackground() {
        let busy = !captures.isEmpty
        // Many subscriptions play one thing at a time: a download would take the recording's place.
        DownloadCenter.shared.streaming(busy, by: .recording)
        if busy && background == .invalid {
            background = UIApplication.shared.beginBackgroundTask(withName: "Recording") {
                Task { @MainActor in
                    // iOS won't give more time: what's recorded so far is kept.
                    for c in RecordCenter.shared.captures.values { c.stop(note: "Stopped when The Player left the screen.") }
                    RecordCenter.shared.endBackground()
                }
            }
        } else if !busy {
            endBackground()
        }
    }

    private func endBackground() {
        guard background != .invalid else { return }
        UIApplication.shared.endBackgroundTask(background)
        background = .invalid
    }

    /// A notification at the start time, so the app can be opened to record.
    private func remind(_ r: Recording) {
        let now = nowMs()
        guard r.start > now + 30_000 else { return }
        let center = UNUserNotificationCenter.current()
        let title = r.title
        let channel = r.channelName
        let id = "rec:" + r.id
        let seconds = Double(r.start - now) / 1000
        center.requestAuthorization(options: [.alert, .sound]) { ok, _ in
            guard ok else { return }
            let content = UNMutableNotificationContent()
            content.title = "Recording \(title)"
            content.body = "\(channel) starts now. Open The Player to record it."
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, seconds), repeats: false)
            center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
        }
    }

    private func save() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        if let data = try? JSONEncoder().encode(book) { try? data.write(to: bookFile, options: .atomic) }
    }
}

/// Writes a recording's file, however its bytes come.
protocol Recorder: AnyObject, Sendable {
    var bytes: Int64 { get }
    func stop(note: String?)
    func run(onGrow: @escaping @Sendable (Int64) -> Void) async -> String?
}

/// A recording taken from the channel's shared connection ([LiveShare]): no second one is opened when it's being
/// watched, and it goes on when the player leaves the channel. A programme already on starts from as far back as the
/// buffer has it.
final class SharedRecorder: Recorder, @unchecked Sendable {
    private var capture: LiveCapture
    private let r: Recording
    private let agent: String
    private let file: URL
    private let lock = NSLock()
    private var stopped = false
    private var note: String?
    private var written: Int64 = 0
    /// What it turned to when the link is a playlist of parts after all.
    private var other: Capture?
    private var isList = false
    private var url: String
    /// Asks for a new link when the connection was lost (a MAC portal's last a short while).
    private let renew: (@Sendable () async -> String?)?

    init(_ capture: LiveCapture, recording: Recording, url: String, userAgent: String, file: URL, renew: (@Sendable () async -> String?)? = nil) {
        self.capture = capture
        self.url = url
        self.renew = renew
        r = recording
        agent = userAgent
        self.file = file
    }

    var bytes: Int64 { lock.lock(); defer { lock.unlock() }; return other?.bytes ?? written }

    func stop(note: String?) {
        lock.lock()
        stopped = true
        if self.note == nil { self.note = note }
        let o = other
        lock.unlock()
        o?.stop(note: note)
    }

    private var done: Bool { lock.lock(); defer { lock.unlock() }; return stopped || nowMs() >= r.stop }

    func run(onGrow: @escaping @Sendable (Int64) -> Void) async -> String? {
        FileManager.default.createFile(atPath: file.path, contents: nil)
        var problem = await copy(onGrow)
        // The provider or the internet dropped it: opened again until the recording's end, in the same file.
        var gaps = 0, wait = 3
        while problem == Self.dropped, !done {
            let old = capture
            await MainActor.run { LiveShare.close(old) }
            for _ in 0 ..< wait * 4 where !done { try? await Task.sleep(for: .milliseconds(250)) }
            if done { gaps += 1; break }
            if let renew {
                guard let new = await renew() else { wait = min(wait * 2, 30); continue }
                self.url = new
            }
            let url = url, agent = agent, referrer = r.referrer
            capture = await MainActor.run { LiveShare.open(url, userAgent: agent, referrer: referrer) }
            let before = bytes
            problem = await copy(onGrow)
            if bytes > before { gaps += 1; wait = 3 } else { wait = min(wait * 2, 30) }
        }
        let c = capture
        await MainActor.run { LiveShare.close(c) }
        guard problem == nil || problem == Self.dropped, bytes == 0, isList || capture.state == .failed, !done else {
            let why = lock.withLock { note }
            if gaps > 0 { return why ?? "The connection dropped for a while: a part is missing." }
            return why ?? problem
        }
        let o = Capture(url: url, userAgent: agent, referrer: r.referrer, file: file, stopAt: r.stop, finite: false)
        lock.withLock { other = o }
        return await o.run(onGrow: onGrow)
    }

    private static let dropped = "The connection dropped."

    private func copy(_ onGrow: @Sendable (Int64) -> Void) async -> String? {
        guard let out = try? FileHandle(forWritingTo: file) else { return "Couldn't make the file." }
        defer { try? out.close() }
        _ = try? out.seekToEnd()
        // The picture can start only at some points: from the last one, or from the programme's start when it's kept.
        while !done && capture.state != .failed && capture.ring.oldestTime() == nil { try? await Task.sleep(for: .milliseconds(100)) }
        let ring = capture.ring
        var pos = r.progStart > 0 && written == 0 ? ring.offsetAt(max(r.progStart, ring.oldestTime() ?? 0)) : ring.nearLive(0)
        var reported: Int64 = 0
        while !done {
            let got: Data?
            do { got = try ring.read(pos, max: 256 * 1024, waitMs: 0) } catch { pos = ring.offsetAt(0); continue }
            guard let got else { return bytes > 0 ? Self.dropped : nil }
            if got.isEmpty {
                if capture.state == .failed { return bytes > 0 ? Self.dropped : nil }
                try? await Task.sleep(for: .milliseconds(250))
                continue
            }
            if written == 0, Hls.isPlaylist(String(decoding: got.prefix(64), as: UTF8.self)) { isList = true; return nil }
            do { try out.write(contentsOf: got) } catch { return "There's no room left on this \(Device.word)." }
            pos += Int64(got.count)
            let w = lock.withLock { written += Int64(got.count); return written }
            if w - reported >= 1_000_000 { reported = w; onGrow(w) }
        }
        return nil
    }
}

/// A recording from a MAC portal: its link is asked for first, as the player does, and again whenever it's lost.
final class PortalRecorder: Recorder, @unchecked Sendable {
    private let r: Recording
    private let file: URL
    private let lock = NSLock()
    private var inner: (any Recorder)?
    private var stopped = false
    private var note: String?

    init(_ r: Recording, file: URL) { self.r = r; self.file = file }

    var bytes: Int64 { lock.withLock { inner }?.bytes ?? 0 }

    func stop(note: String?) {
        let i = lock.withLock { () -> (any Recorder)? in
            stopped = true
            if self.note == nil { self.note = note }
            return inner
        }
        i?.stop(note: note)
    }

    private var done: Bool { lock.withLock { stopped } || nowMs() >= r.stop }

    func run(onGrow: @escaping @Sendable (Int64) -> Void) async -> String? {
        var words: String?, tries = 0
        while !done {
            do {
                let r = r, file = file
                let made = try await MainActor.run { () -> Task<any Recorder, Error> in
                    Task { @MainActor in
                        let l = try await RecordCenter.link(r)
                        return RecordCenter.recorder(r, url: l.url, userAgent: l.userAgent, file: file,
                                                     renew: { (try? await RecordCenter.link(r))?.url })
                    }
                }.value
                let late = lock.withLock { () -> Bool in inner = made; return stopped }
                if late { made.stop(note: nil) }
                return await made.run(onGrow: onGrow)
            } catch {
                words = error.localizedDescription
                tries += 1
                if r.replay && tries >= 3 { break }
                for _ in 0 ..< 20 where !done { try? await Task.sleep(for: .milliseconds(250)) }
            }
        }
        return lock.withLock { note } ?? words
    }
}

/// "Still here": some MAC portals stop a stream after a few minutes without it (Android's PortalLinks).
@MainActor
final class PortalKeeper {
    static let shared = PortalKeeper()
    private var work: Task<Void, Never>?

    func keep(_ api: PortalAPI) {
        work?.cancel()
        work = Task {
            // Until nothing has played or recorded for a while.
            var idle = 0
            while !Task.isCancelled && idle < 3 {
                try? await Task.sleep(for: .seconds(120))
                if Task.isCancelled { return }
                if DownloadCenter.shared.watching || LivePreview.now?.carry != nil {
                    idle = 0
                    await api.stillHere()
                } else {
                    idle += 1
                }
            }
        }
    }
}

/// One channel (or replay) read from the provider and written to a file: a plain stream (MPEG-TS) or HLS
/// parts (MPEG-TS or fMP4, AES-128 too). A dropped connection is opened again until the stop time; a
/// [finite] one (a replay) ends with what the provider sends. Android's Capture, without its pause buffer.
final class Capture: NSObject, URLSessionDataDelegate, Recorder, @unchecked Sendable {
    let url: String
    let userAgent: String
    let referrer: String
    let file: URL
    let stopAt: Int64
    let finite: Bool

    private let lock = NSLock()
    private var out: FileHandle?
    private var stopped = false
    private var stopNote: String?
    private var _bytes: Int64 = 0
    private var reported: Int64 = 0
    private var session: URLSession?
    private var current: URLSessionDataTask?
    // One fetch at a time: its head (to tell a playlist from a stream) and its end.
    private var head = Data()
    private var deciding = true
    private var isPlaylist = false
    private var playlistText = Data()
    private var finalURL: URL?
    private var status = 200
    private var done: CheckedContinuation<Error?, Never>?
    private var onGrow: (@Sendable (Int64) -> Void)?

    var bytes: Int64 { lock.lock(); defer { lock.unlock() }; return _bytes }

    init(url: String, userAgent: String, referrer: String, file: URL, stopAt: Int64, finite: Bool) {
        self.url = url; self.userAgent = userAgent; self.referrer = referrer; self.file = file; self.stopAt = stopAt; self.finite = finite
    }

    func stop(note: String? = nil) {
        lock.lock()
        stopped = true
        if stopNote == nil { stopNote = note }
        let t = current
        lock.unlock()
        t?.cancel()
    }

    private var isStopped: Bool { lock.lock(); defer { lock.unlock() }; return stopped || nowMs() >= stopAt }

    /// Records until the stop time (or the end of a replay). Returns why it ended early, if it did.
    func run(onGrow: @escaping @Sendable (Int64) -> Void) async -> String? {
        self.onGrow = onGrow
        FileManager.default.createFile(atPath: file.path, contents: nil)
        guard let h = try? FileHandle(forWritingTo: file) else { return "Couldn't make the file." }
        out = h
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        defer {
            try? out?.close()
            out = nil
            session?.invalidateAndCancel()
        }
        let stopTimer = Task { [weak self] in
            guard let self else { return }
            let wait = Double(self.stopAt - nowMs()) / 1000
            if wait > 0 { try? await Task.sleep(nanoseconds: UInt64(wait * 1_000_000_000)) }
            if !Task.isCancelled { self.stop() }
        }
        defer { stopTimer.cancel() }

        var problem: String?
        var drops = 0
        var target = URL(string: url)
        while !isStopped, let u = target {
            let error = await fetch(u)
            if isStopped { break }
            if isPlaylist {
                let text = String(decoding: playlistText, as: UTF8.self)
                problem = await hls(text, base: (finalURL ?? u).absoluteString)
                break
            }
            if !(200 ..< 300).contains(status) {
                problem = "Your provider answered with error \(status)."
                if bytes > 0 || drops >= 3 { break }
            } else if finite && error == nil {
                break // the whole replay came
            } else if error != nil {
                problem = "The connection dropped."
            }
            drops += 1
            if finite && drops >= 3 { break }
            if finite {
                // A replay is sent again from its start: begin the file again.
                try? out?.truncate(atOffset: 0)
                setBytes(0)
            }
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            target = URL(string: url)
        }
        if let note = lock.withLock({ stopNote }) { return note }
        if finite { return bytes > 0 && problem == nil ? nil : (problem ?? "Nothing came from the provider.") }
        return bytes > 0 && nowMs() >= stopAt - 2000 ? nil : problem
    }

    // MARK: HLS

    private func hls(_ firstText: String, base firstBase: String) async -> String? {
        var text = firstText
        var base = firstBase
        if Hls.isMaster(text) {
            let master = Hls.parseMaster(text, base: base)
            guard let v = Hls.pick(master) else { return "This channel's sound comes apart from its picture, so it can't be recorded." }
            guard let got = await getText(v.uri) else { return "The channel's stream didn't answer." }
            text = got.text
            base = got.base
        }
        var lastSeq: Int64 = -1
        var keys: [String: Data] = [:]
        var wroteMap: String?
        var misses = 0
        while !isStopped {
            let media = Hls.parseMedia(text, base: base)
            var parts = media.segments.filter { $0.sequence > lastSeq }
            if lastSeq < 0 && !finite && parts.count > 3 { parts = Array(parts.suffix(3)) } // start near live
            for seg in parts {
                if isStopped { break }
                if let map = seg.map, map != wroteMap, let head = await getData(map) {
                    write(head)
                    wroteMap = map
                }
                guard var data = await getData(seg.uri) else { continue }
                if let key = seg.key {
                    guard key.method == "AES-128", let ku = key.uri else { return "This channel is locked in a way that can't be recorded." }
                    if keys[ku] == nil { keys[ku] = await getData(ku) }
                    guard let k = keys[ku], let plain = Self.decrypt(data, key: k, iv: Hls.iv(key, sequence: seg.sequence)) else { continue }
                    data = plain
                }
                write(data)
                lastSeq = seg.sequence
            }
            if media.ended { return nil }
            if isStopped { break }
            let pause = max(1.0, Double(media.targetMs) / 2000)
            try? await Task.sleep(nanoseconds: UInt64(pause * 1_000_000_000))
            if let got = await getText(base) {
                text = got.text
                misses = 0
            } else {
                misses += 1
                if misses > 10 { return "The connection dropped." }
            }
        }
        return nil
    }

    private func request(_ u: URL) -> URLRequest {
        var req = URLRequest(url: u)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        if !referrer.isEmpty { req.setValue(referrer, forHTTPHeaderField: "Referer") }
        return req
    }

    private func getData(_ s: String) async -> Data? {
        guard let u = URL(string: s), let session else { return nil }
        guard let got = try? await session.data(for: request(u)),
              ((got.1 as? HTTPURLResponse)?.statusCode ?? 200) < 400 else { return nil }
        return got.0
    }

    /// A playlist's text and the address it came from (after any redirect).
    private func getText(_ s: String) async -> (text: String, base: String)? {
        guard let u = URL(string: s), let session else { return nil }
        guard let got = try? await session.data(for: request(u)),
              ((got.1 as? HTTPURLResponse)?.statusCode ?? 200) < 400 else { return nil }
        let text = String(decoding: got.0, as: UTF8.self)
        return Hls.isPlaylist(text) ? (text, got.1.url?.absoluteString ?? s) : nil
    }

    static func decrypt(_ data: Data, key: Data, iv: [UInt8]) -> Data? {
        guard key.count == kCCKeySizeAES128 else { return nil }
        var out = Data(count: data.count + kCCBlockSizeAES128)
        var moved = 0
        let outCount = out.count
        let status = out.withUnsafeMutableBytes { o in
            data.withUnsafeBytes { d in
                key.withUnsafeBytes { k in
                    iv.withUnsafeBytes { v in
                        CCCrypt(CCOperation(kCCDecrypt), CCAlgorithm(kCCAlgorithmAES), CCOptions(kCCOptionPKCS7Padding),
                                k.baseAddress, key.count, v.baseAddress, d.baseAddress, data.count, o.baseAddress, outCount, &moved)
                    }
                }
            }
        }
        guard status == CCCryptorStatus(kCCSuccess) else { return nil }
        return out.prefix(moved)
    }

    // MARK: Plain stream

    /// One GET: writes what comes to the file, unless it turns out to be a playlist (kept in memory).
    private func fetch(_ u: URL) async -> Error? {
        guard let session else { return nil }
        head = Data(); deciding = true; isPlaylist = false; playlistText = Data(); status = 200; finalURL = nil
        return await withCheckedContinuation { (c: CheckedContinuation<Error?, Never>) in
            lock.lock()
            done = c
            let t = session.dataTask(with: request(u))
            current = t
            let skip = stopped
            lock.unlock()
            if skip { t.cancel() }
            t.resume()
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        status = (response as? HTTPURLResponse)?.statusCode ?? 200
        finalURL = response.url
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        guard (200 ..< 300).contains(status) else { return }
        if deciding {
            head.append(data)
            if head.count < 16 { return }
            deciding = false
            if Hls.isPlaylist(String(decoding: head.prefix(64), as: UTF8.self)) {
                isPlaylist = true
                playlistText = head
            } else {
                write(head)
            }
            head = Data()
            return
        }
        if isPlaylist {
            if playlistText.count < 4_000_000 { playlistText.append(data) }
        } else {
            write(data)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if deciding && !head.isEmpty {
            deciding = false
            if Hls.isPlaylist(String(decoding: head.prefix(64), as: UTF8.self)) {
                isPlaylist = true
                playlistText = head
            } else if (200 ..< 300).contains(status) {
                write(head)
            }
        }
        lock.lock()
        let c = done
        done = nil
        current = nil
        lock.unlock()
        c?.resume(returning: error)
    }

    private func write(_ data: Data) {
        guard let out, !data.isEmpty else { return }
        do {
            try out.write(contentsOf: data)
        } catch {
            stop(note: "There's no room left on this \(Device.word).")
            return
        }
        lock.lock()
        _bytes += Int64(data.count)
        let b = _bytes
        let report = b - reported >= 1_000_000
        if report { reported = b }
        lock.unlock()
        if report { onGrow?(b) }
    }

    private func setBytes(_ b: Int64) {
        lock.lock()
        _bytes = b
        reported = b
        lock.unlock()
        onGrow?(b)
    }
}
