import Foundation
import Network
import PlayerCore
import UIKit

/// Films and episodes saved on this iPhone to watch without internet. One download at a time, and none
/// while something plays from the provider (many providers allow one stream at once): Android's rules.
/// Downloads go on in the background through iOS's own downloader, also when the app is closed.
@Observable
@MainActor
final class DownloadCenter {
    static let shared = DownloadCenter()

    /// Every download, oldest first.
    private(set) var items: [OfflineItem] = []
    /// True while the player streams from the provider: downloads wait.
    private(set) var watching = false
    /// The phone has Wi-Fi (or a cable): downloads set to Wi-Fi only can go.
    private(set) var onWifi = true

    @ObservationIgnored let folder: URL
    @ObservationIgnored private let listFile: URL
    @ObservationIgnored private var session: URLSession!
    @ObservationIgnored private let watcher = SessionWatcher()
    /// For what iOS's background downloader wouldn't take: downloaded while The Player is open.
    @ObservationIgnored private lazy var plainSession = URLSession(configuration: .default, delegate: watcher, delegateQueue: nil)
    @ObservationIgnored private var plain: Set<String> = []
    @ObservationIgnored private var tasks: [String: URLSessionDownloadTask] = [:]
    /// Ids paused on purpose (so their cancel isn't shown as a failure).
    @ObservationIgnored private var stopping: Set<String> = []
    @ObservationIgnored private var lastSave = Date.distantPast
    @ObservationIgnored private let monitor = NWPathMonitor()
    /// iOS's call to make once the background downloader has handed everything over.
    @ObservationIgnored var backgroundDone: (() -> Void)?

    static let sessionId = "app.falak.player.downloads"

    private init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("ThePlayer", isDirectory: true)
        folder = base.appendingPathComponent("Downloads", isDirectory: true)
        listFile = base.appendingPathComponent("offline.json")
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var url = folder
        var keep = URLResourceValues()
        keep.isExcludedFromBackup = true // big files: not in iCloud backups
        try? url.setResourceValues(keep)
        #if DEBUG
        if DemoData.on {
            items = DemoData.downloads()
            return
        }
        #endif
        if let data = try? Data(contentsOf: listFile), let list = try? JSONDecoder().decode([OfflineItem].self, from: data) {
            items = list
        }
        watcher.center = self
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionId)
        config.sessionSendsLaunchEvents = true
        config.isDiscretionary = false
        config.httpMaximumConnectionsPerHost = 1
        config.timeoutIntervalForRequest = 60
        session = URLSession(configuration: config, delegate: watcher, delegateQueue: nil)
        monitor.pathUpdateHandler = { path in
            let wifi = path.status == .satisfied && !path.isExpensive
            Task { @MainActor in
                DownloadCenter.shared.onWifi = wifi
                DownloadCenter.shared.pump()
            }
        }
        monitor.start(queue: DispatchQueue(label: "downloads.network"))
        // Downloads iOS still runs from before the app was closed.
        session.getAllTasks { all in
            let running = all.compactMap { t -> (String, URLSessionDownloadTask)? in
                guard let d = t as? URLSessionDownloadTask, let id = d.taskDescription else { return nil }
                return (id, d)
            }
            Task { @MainActor in DownloadCenter.shared.reconnect(running) }
        }
    }

    private func reconnect(_ running: [(String, URLSessionDownloadTask)]) {
        for (id, t) in running {
            if items.contains(where: { $0.id == id }) && t.state != .completed { tasks[id] = t } else { t.cancel() }
        }
        for i in items.indices where items[i].state == .running && tasks[items[i].id] == nil {
            items[i].state = .queued
        }
        save(force: true)
        pump()
    }

    // MARK: What the screens ask

    func item(_ id: String) -> OfflineItem? { items.first { $0.id == id } }

    /// The saved copy of this film or episode, when it is fully downloaded and still there.
    func fileFor(_ id: String) -> URL? {
        guard let i = item(id), i.state == .done, !i.file.isEmpty else { return nil }
        let url = folder.appendingPathComponent(i.file)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// The channel to play: the saved file when there is one.
    func playable(_ ch: Channel) -> Channel {
        guard ch.kind != .live, let file = fileFor(ch.id), let d = item(ch.id) else { return ch }
        // Two providers can give two films the same number: only this very film's file.
        guard d.url == ch.url || d.name == ch.name || ch.url.hasPrefix("file:") else { return ch }
        var c = ch
        c.url = file.absoluteString
        return c
    }

    /// Space the finished downloads take, in bytes.
    var usedSpace: Int64 { items.filter { $0.state == .done }.reduce(0) { $0 + $1.size } }

    /// Free space on the iPhone, in bytes.
    var freeSpace: Int64 {
        let v = try? folder.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return v?.volumeAvailableCapacityForImportantUsage ?? 0
    }

    /// Why the waiting downloads aren't moving yet, for the pages ("" when they are).
    var waitingNote: String {
        guard items.contains(where: { $0.state == .queued }) else { return "" }
        if watching { return !holders.isDisjoint(with: [.player, .preview]) ? "Waiting while you watch" : "Waiting for the recording to end" }
        if Prefs.shared.settings.downloadWifiOnly && !onWifi { return "Waiting for Wi-Fi" }
        return ""
    }

    /// Can't be saved as one file: a live channel, or a stream made of parts.
    func canDownload(_ ch: Channel) -> Bool {
        ch.kind != .live && !ch.url.isEmpty && !ch.isSeriesFolder && !Offline.isStreamList(ch.url)
    }

    // MARK: Changes

    /// Adds [ch] to the downloads ([show]: the series an episode belongs to).
    func download(_ ch: Channel, playlist: Playlist?, show: Channel? = nil) {
        guard canDownload(ch) else { return }
        if let i = items.firstIndex(where: { $0.id == ch.id }) {
            if items[i].state == .failed || items[i].state == .paused { items[i].state = .queued; items[i].note = "" }
        } else {
            items.append(OfflineItem(channel: ch, playlistId: playlist?.id ?? "", userAgent: playlist?.userAgent ?? "",
                                     show: show, now: nowMs()))
        }
        save(force: true)
        pump()
    }

    func pause(_ id: String) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].state != .done else { return }
        items[i].state = .paused
        items[i].note = ""
        stop(id)
        save(force: true)
        pump()
    }

    func resume(_ id: String) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].state == .paused || items[i].state == .failed else { return }
        items[i].state = .queued
        items[i].note = ""
        save(force: true)
        pump()
    }

    /// A playlist's login was changed: its downloads go on with the new one, also those the old one made fail.
    func loginChanged() {
        for i in items.indices where items[i].state != .done && Library.shared.movedLink(items[i]) != nil {
            if items[i].state == .running { stop(items[i].id) }
            if items[i].state != .paused { items[i].state = .queued; items[i].note = "" }
        }
        save(force: true)
        pump()
    }

    /// Stops it if it's downloading and removes it, file and all.
    func delete(_ id: String) {
        guard let gone = item(id) else { return }
        tasks[id]?.cancel()
        tasks[id] = nil
        stopping.remove(id)
        removeFiles(gone)
        items.removeAll { $0.id == id }
        save(force: true)
        pump()
    }

    /// Removes every download, and anything left over in the downloads folder.
    func deleteAll() {
        for t in tasks.values { t.cancel() }
        tasks = [:]
        items = []
        if let left = try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil) {
            for f in left { try? FileManager.default.removeItem(at: f) }
        }
        save(force: true)
    }

    /// Who has the provider's connection now: the player (its page, the bar, the small window), a recording.
    enum Holder { case player, recording, preview }
    @ObservationIgnored private var holders: Set<Holder> = []
    /// Being stopped: what it has isn't written down yet, so it can't start again this moment (it would from nothing).
    @ObservationIgnored private var settling: Set<String> = []

    /// The player (or a recording) started or stopped streaming from the provider.
    func streaming(_ on: Bool, by who: Holder = .player) {
        if on { holders.insert(who) } else { holders.remove(who) }
        let on = !holders.isEmpty
        guard watching != on else { return }
        watching = on
        if on {
            for i in items.indices where items[i].state == .running {
                items[i].state = .queued
                stop(items[i].id)
            }
            save(force: true)
        } else {
            pump()
        }
    }

    /// Wi-Fi only was changed.
    func networkRuleChanged() {
        // A running download keeps the rule it started with: restart it under the new one.
        for i in items.indices where items[i].state == .running {
            items[i].state = .queued
            stop(items[i].id)
        }
        pump()
    }

    // MARK: Running

    /// Starts the oldest waiting download, when nothing else is going and nothing plays.
    func pump() {
        guard session != nil, !watching else { return }
        if Prefs.shared.settings.downloadWifiOnly && !onWifi { return }
        guard let next = Offline.next(items), !settling.contains(next.id), let i = items.firstIndex(where: { $0.id == next.id }) else { return }
        if let now = Library.shared.movedLink(next) {
            // The playlist's password (or server) changed since: what was kept asks with the old one, so it starts over.
            items[i].url = now
            items[i].done = 0
            try? FileManager.default.removeItem(at: resumeFile(next.id))
            return pump()
        }
        let task: URLSessionDownloadTask
        let session: URLSession = plain.contains(next.id) ? plainSession : self.session
        if let data = try? Data(contentsOf: resumeFile(next.id)) {
            task = session.downloadTask(withResumeData: data)
            try? FileManager.default.removeItem(at: resumeFile(next.id))
        } else {
            // A MAC portal's link is asked for now: they last a short while.
            if Portal.parseLink(next.url) != nil, links[next.id] == nil { return askLink(next, i) }
            let given = links.removeValue(forKey: next.id)
            guard let url = URL(string: given?.url ?? next.url) else {
                items[i].state = .failed
                items[i].note = "The address isn't a web address."
                save(force: true)
                return pump()
            }
            var req = URLRequest(url: url)
            let agent = given?.userAgent ?? next.userAgent
            req.setValue(agent.isEmpty ? defaultUserAgent : agent, forHTTPHeaderField: "User-Agent")
            if !next.referrer.isEmpty { req.setValue(next.referrer, forHTTPHeaderField: "Referer") }
            req.allowsCellularAccess = !Prefs.shared.settings.downloadWifiOnly
            req.allowsExpensiveNetworkAccess = !Prefs.shared.settings.downloadWifiOnly
            task = session.downloadTask(with: req)
        }
        task.taskDescription = next.id
        tasks[next.id] = task
        items[i].state = .running
        items[i].note = ""
        save(force: true)
        task.resume()
    }

    /// Links given by MAC portals, for the download that starts next.
    @ObservationIgnored private var links: [String: Channel] = [:]
    @ObservationIgnored private var askingLink: Set<String> = []

    private func askLink(_ d: OfflineItem, _ i: Int) {
        guard askingLink.insert(d.id).inserted else { return }
        items[i].note = ""
        Task {
            let playlist = Library.shared.playlists.first { $0.id == d.playlistId }
            do {
                links[d.id] = try await Library.shared.playable(d.channel, in: playlist)
                askingLink.remove(d.id)
            } catch {
                askingLink.remove(d.id)
                if let i = items.firstIndex(where: { $0.id == d.id }), items[i].state == .queued {
                    items[i].state = .failed
                    items[i].note = error.localizedDescription
                    save(force: true)
                }
            }
            pump()
            // (Something began to play meanwhile: the link would be old by then.)
            links[d.id] = nil
        }
    }

    /// Stops a running download, keeping what it has for later.
    private func stop(_ id: String) {
        guard let t = tasks[id] else { return }
        stopping.insert(id)
        tasks[id] = nil
        let file = resumeFile(id)
        settling.insert(id)
        t.cancel(byProducingResumeData: { data in
            if let data { try? data.write(to: file, options: .atomic) }
            Task { @MainActor in
                let c = DownloadCenter.shared
                c.settling.remove(id)
                if c.item(id) == nil { try? FileManager.default.removeItem(at: file) }
                c.pump()
            }
        })
    }

    fileprivate func progressed(_ id: String, written: Int64, total: Int64) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].state == .running else { return }
        items[i].done = written
        if total > 0 { items[i].size = total }
        save(force: false)
    }

    fileprivate func finished(_ id: String, file: String?, size: Int64, problem: String?) {
        tasks[id] = nil
        stopping.remove(id)
        guard let i = items.firstIndex(where: { $0.id == id }) else {
            if let file { try? FileManager.default.removeItem(at: folder.appendingPathComponent(file)) }
            return pump()
        }
        if let file {
            items[i].file = file
            items[i].size = size
            items[i].done = size
            items[i].state = .done
            items[i].note = ""
        } else {
            items[i].state = .failed
            items[i].note = problem ?? "The download stopped."
        }
        save(force: true)
        pump()
    }

    fileprivate func failed(_ id: String, error: Error, resumeData: Data?) {
        if stopping.remove(id) != nil { return } // paused on purpose (a new try may already be running)
        tasks[id] = nil
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].state == .running else { return }
        let code = (error as NSError).code
        if (error as NSError).domain != NSURLErrorDomain || [-1, -995, -996, -997].contains(code), plain.insert(id).inserted {
            try? FileManager.default.removeItem(at: resumeFile(id))
            items[i].state = .queued
            save(force: true)
            return pump()
        }
        if let resumeData { try? resumeData.write(to: resumeFile(id), options: .atomic) }
        items[i].state = .failed
        items[i].note = Self.words(error)
        #if DEBUG
        items[i].note += " [\((error as NSError).domain) \(code)]"
        #endif
        save(force: true)
        pump()
    }

    private static func words(_ error: Error) -> String {
        switch (error as? URLError)?.code {
        case .notConnectedToInternet?, .networkConnectionLost?: return "The internet connection dropped. Tap to carry on."
        case .timedOut?: return "Your provider's server took too long to answer. Tap to try again."
        case .cannotFindHost?, .cannotConnectToHost?: return "The server didn't answer. Try again in a few minutes."
        default: return "The download stopped. Tap to try again."
        }
    }

    func resumeFile(_ id: String) -> URL { folder.appendingPathComponent(Offline.safeName(id) + ".resume") }

    private func removeFiles(_ item: OfflineItem) {
        if !item.file.isEmpty { try? FileManager.default.removeItem(at: folder.appendingPathComponent(item.file)) }
        try? FileManager.default.removeItem(at: resumeFile(item.id))
    }

    private func save(force: Bool) {
        #if DEBUG
        if DemoData.on { return }
        #endif
        if !force && Date().timeIntervalSince(lastSave) < 2 { return }
        lastSave = Date()
        if let data = try? JSONEncoder().encode(items) { try? data.write(to: listFile, options: .atomic) }
    }
}

/// iOS's downloader reports here, off the main thread; the finished file is moved before returning.
private final class SessionWatcher: NSObject, URLSessionDownloadDelegate, @unchecked Sendable {
    weak var center: DownloadCenter?
    private var lastReport: [String: Date] = [:]
    private let lock = NSLock()

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let id = downloadTask.taskDescription else { return }
        lock.lock()
        let now = Date()
        let due = now.timeIntervalSince(lastReport[id] ?? .distantPast) > 0.5
        if due { lastReport[id] = now }
        lock.unlock()
        guard due else { return }
        Task { @MainActor in
            DownloadCenter.shared.progressed(id, written: totalBytesWritten, total: totalBytesExpectedToWrite)
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let id = downloadTask.taskDescription else { return }
        let http = downloadTask.response as? HTTPURLResponse
        let type = http?.value(forHTTPHeaderField: "Content-Type") ?? ""
        let status = http?.statusCode ?? 200
        let bytes: Int? = (try? location.resourceValues(forKeys: [.fileSizeKey]))?.fileSize
        let size = Int64(bytes ?? 0)
        var file: String?
        var problem: String?
        if !(200 ..< 300).contains(status) {
            problem = status == 401 || status == 403 || status == 404
                ? "Your provider refused it (error \(status)). It may not let films be saved."
                : "Your provider's server answered with error \(status). Tap to try again."
        } else if Offline.notAFile(contentType: type) || size < 100_000 {
            problem = "This one can't be saved: the provider sends it in parts, not as one file."
        } else {
            let name = Offline.safeName(id) + "." + Offline.extensionFor(url: downloadTask.originalRequest?.url?.absoluteString ?? "", contentType: type)
            let target = Self.folder.appendingPathComponent(name)
            try? FileManager.default.removeItem(at: target)
            do {
                try FileManager.default.moveItem(at: location, to: target)
                file = name
            } catch {
                problem = "There's no room left on this \(Device.word)."
            }
        }
        Task { @MainActor in DownloadCenter.shared.finished(id, file: file, size: size, problem: problem) }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let id = task.taskDescription else { return }
        let data = (error as NSError).userInfo[NSURLSessionDownloadTaskResumeData] as? Data
        Task { @MainActor in DownloadCenter.shared.failed(id, error: error, resumeData: data) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        Task { @MainActor in
            DownloadCenter.shared.backgroundDone?()
            DownloadCenter.shared.backgroundDone = nil
        }
    }

    /// The downloads folder (the same as DownloadCenter's, worked out without the main thread).
    static let folder: URL = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("ThePlayer/Downloads", isDirectory: true)
}
