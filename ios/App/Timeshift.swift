import Darwin
import Foundation
import PlayerCore

// Pause and rewind live TV, as on Android (record/Ring.kt, Capture.kt, LocalStream.kt, Timeshift.kt): one
// connection reads the channel from the provider into a buffer on this iPhone, and the player reads the buffer
// through a small web server on the iPhone itself (127.0.0.1, which nothing outside can reach), a moment
// behind. Pausing just stops reading (the buffer keeps filling); rewinding or catching up opens the buffer
// again at another point. The oldest part is dropped after the minutes set in Settings.

/// The stream kept on disk in files of a few MB, read again from any point still kept. Positions count from
/// the stream's first byte and are never reused. Each mark remembers where the picture can start well.
final class TsRing: @unchecked Sendable {
    struct Trimmed: Error {}

    private final class Chunk {
        let start: Int64
        let url: URL
        var length: Int64 = 0
        init(start: Int64, url: URL) { self.start = start; self.url = url }
    }

    private let dir: URL
    private let chunkBytes: Int64
    private let cond = NSCondition()
    private var chunks: [Chunk] = []
    private var writer: FileHandle?
    private var times: [Int64] = []
    private var offsets: [Int64] = []
    private var serial = 0
    private(set) var start: Int64 = 0
    private(set) var end: Int64 = 0
    private(set) var closed = false

    init(dir: URL, chunkBytes: Int64 = 4 << 20) {
        self.dir = dir
        self.chunkBytes = chunkBytes
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    func append(_ data: Data) {
        cond.lock()
        defer { cond.broadcast(); cond.unlock() }
        guard !closed, !data.isEmpty else { return }
        var at = data.startIndex
        while at < data.endIndex {
            let cur: Chunk
            if let last = chunks.last, last.length < chunkBytes, writer != nil { cur = last } else { cur = newChunk() }
            let n = Int(min(Int64(data.endIndex - at), chunkBytes - cur.length))
            writer?.write(data[at..<(at + n)])
            cur.length += Int64(n)
            at += n
            end += Int64(n)
        }
    }

    private func newChunk() -> Chunk {
        try? writer?.close()
        let c = Chunk(start: end, url: dir.appendingPathComponent("c\(serial).bin"))
        serial += 1
        FileManager.default.createFile(atPath: c.url.path, contents: nil)
        writer = try? FileHandle(forWritingTo: c.url)
        chunks.append(c)
        return c
    }

    /// [offset] was live at [time] and the picture can start there.
    func mark(_ time: Int64, _ offset: Int64) {
        cond.lock(); defer { cond.unlock() }
        guard offset >= start, offset <= end else { return }
        if let last = offsets.last, offset <= last { return }
        times.append(max(time, times.last ?? time))
        offsets.append(offset)
    }

    /// Up to [max] bytes from [pos]: empty when nothing came within [waitMs]; nil at the end of a stream that
    /// stopped. Throws Trimmed for a position already dropped.
    func read(_ pos: Int64, max: Int, waitMs: Int) throws -> Data? {
        cond.lock()
        if pos < start { cond.unlock(); throw Trimmed() }
        if pos >= end {
            if closed { cond.unlock(); return nil }
            if waitMs > 0 { _ = cond.wait(until: Date().addingTimeInterval(Double(waitMs) / 1000)) }
            if pos < start { cond.unlock(); throw Trimmed() }
            if pos >= end { let c = closed; cond.unlock(); return c ? nil : Data() }
        }
        guard let chunk = chunks.last(where: { $0.start <= pos }) else { cond.unlock(); throw Trimmed() }
        let avail = Swift.min(chunk.start + chunk.length, end) - pos
        cond.unlock()
        let n = Int(Swift.min(Int64(max), avail))
        guard n > 0 else { return Data() }
        guard let f = try? FileHandle(forReadingFrom: chunk.url) else { throw Trimmed() }
        defer { try? f.close() }
        try f.seek(toOffset: UInt64(pos - chunk.start))
        return try f.read(upToCount: n) ?? Data()
    }

    private static func floorIndex(_ a: [Int64], _ v: Int64) -> Int {
        var lo = 0, hi = a.count - 1, ans = -1
        while lo <= hi {
            let mid = (lo + hi) / 2
            if a[mid] <= v { ans = mid; lo = mid + 1 } else { hi = mid - 1 }
        }
        return ans
    }

    /// The newest good starting point at or before [time] (the oldest one if [time] is older).
    func offsetAt(_ time: Int64) -> Int64 {
        cond.lock(); defer { cond.unlock() }
        guard !offsets.isEmpty else { return start }
        return offsets[Swift.min(Swift.max(Self.floorIndex(times, time), 0), offsets.count - 1)]
    }

    /// When [offset] was live, or nil before any mark.
    func timeAt(_ offset: Int64) -> Int64? {
        cond.lock(); defer { cond.unlock() }
        let i = Self.floorIndex(offsets, offset)
        return i < 0 ? nil : times[i]
    }

    func oldestTime() -> Int64? { cond.lock(); defer { cond.unlock() }; return times.first }

    /// A good starting point about [backMs] behind live.
    func nearLive(_ backMs: Int64) -> Int64 {
        cond.lock()
        guard let last = times.last else { let e = end; cond.unlock(); return e }
        cond.unlock()
        return offsetAt(last - backMs)
    }

    /// Drops what's older than [keepMs] and anything over [maxBytes] (whole files, oldest first).
    func trim(keepMs: Int64, maxBytes: Int64, now: Int64) {
        cond.lock(); defer { cond.unlock() }
        while chunks.count > 1 {
            let first = chunks[0]
            let firstEnd = first.start + first.length
            let i = Self.floorIndex(offsets, firstEnd - 1)
            let newest = i < 0 ? nil : times[i]
            let tooOld = newest.map { now - $0 > keepMs } ?? false
            let tooBig = end - first.start > maxBytes
            if !tooOld && !tooBig { break }
            chunks.removeFirst()
            try? FileManager.default.removeItem(at: first.url)
            start = chunks[0].start
        }
        var drop = 0
        while drop < offsets.count && offsets[drop] < start { drop += 1 }
        if drop > 0 { times.removeFirst(drop); offsets.removeFirst(drop) }
        if offsets.isEmpty && end > start { offsets = [start]; times = [now] }
    }

    func close() {
        cond.lock()
        closed = true
        try? writer?.close()
        writer = nil
        cond.broadcast()
        cond.unlock()
    }

    func delete() {
        close()
        cond.lock()
        chunks.removeAll()
        cond.unlock()
        try? FileManager.default.removeItem(at: dir)
    }
}

/// Finds MPEG-TS packets in a stream fed in pieces, and the ones a decoder can start from (a key frame).
struct TsScan {
    static let packet = 188
    private var pending = Data()
    private var synced = false
    private(set) var lastPacket: Int64 = -1
    private(set) var lastKey: Int64 = -1

    mutating func reset() { pending = Data(); synced = false }

    mutating func feed(_ data: Data, at: Int64) {
        let buf = [UInt8](pending + data)
        let origin = at - Int64(pending.count)
        let n = buf.count
        let P = Self.packet
        var i = 0
        while true {
            if !synced {
                var found = -1
                var j = i
                while j + 2 * P < n {
                    if buf[j] == 0x47 && buf[j + P] == 0x47 && buf[j + 2 * P] == 0x47 { found = j; break }
                    j += 1
                }
                if found < 0 { i = max(i, n - 2 * P); break }
                i = found
                synced = true
            }
            if i + P > n { break }
            if buf[i] != 0x47 { synced = false; i += 1; continue }
            let pos = origin + Int64(i)
            lastPacket = pos
            let control = (buf[i + 3] >> 4) & 3
            if (control == 2 || control == 3) && buf[i + 4] > 0 && (buf[i + 5] & 0x40) != 0 { lastKey = pos }
            i += P
        }
        let keep = max(n - max(i, 0), 0)
        pending = keep == 0 ? Data() : Data(buf[(n - keep)...])
    }
}

/// Reads one live channel from the provider into a ring, reconnecting after a drop.
final class LiveCapture: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    enum State { case starting, running, failed }

    let id: String
    let url: String
    let ring: TsRing
    private let userAgent: String
    private let referrer: String
    private let lock = NSLock()
    private var session: URLSession?
    private var task: URLSessionDataTask?
    private var scan = TsScan()
    private var lastMarked: Int64 = -1
    private var lastMarkAt: Int64 = 0
    private var receivedThisTry: Int64 = 0
    private var everReceived: Int64 = 0
    private var attempts = 0
    private var stopped = false
    /// The provider answered no: often it still counts the channel just left, for a moment.
    private var refused = false
    private(set) var state = State.starting
    var keepMs: Int64 = 30 * 60_000
    var maxBytes: Int64 = 2 << 30

    init(id: String, url: String, userAgent: String, referrer: String, dir: URL) {
        self.id = id
        self.url = url
        self.userAgent = userAgent
        self.referrer = referrer
        ring = TsRing(dir: dir)
        super.init()
    }

    func start() {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 24 * 3600
        config.httpMaximumConnectionsPerHost = 1
        session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        connect()
    }

    private func connect() {
        lock.lock(); defer { lock.unlock() }
        guard !stopped, let u = URL(string: url), let session else { return }
        var r = URLRequest(url: u)
        r.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        if !referrer.isEmpty { r.setValue(referrer, forHTTPHeaderField: "Referer") }
        scan.reset()
        receivedThisTry = 0
        attempts += 1
        task = session.dataTask(with: r)
        task?.resume()
    }

    func stop() {
        lock.lock()
        stopped = true
        let t = task
        lock.unlock()
        t?.cancel()
        session?.invalidateAndCancel()
        ring.close()
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let code = (response as? HTTPURLResponse)?.statusCode ?? 200
        if code >= 400 { lock.lock(); refused = true; lock.unlock() }
        completionHandler(code < 400 ? .allow : .cancel)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let now = nowMs()
        lock.lock()
        let at = ring.end
        ring.append(data)
        scan.feed(data, at: at)
        if now - lastMarkAt >= 1_000 && scan.lastKey > lastMarked {
            ring.mark(now, scan.lastKey); lastMarked = scan.lastKey; lastMarkAt = now
        } else if now - lastMarkAt >= 3_000 && scan.lastPacket > lastMarked {
            ring.mark(now, scan.lastPacket); lastMarked = scan.lastPacket; lastMarkAt = now
        }
        receivedThisTry += Int64(data.count)
        everReceived += Int64(data.count)
        if receivedThisTry > 256 * 1024 { attempts = 0 }
        state = .running
        let keep = keepMs, maxB = maxBytes
        lock.unlock()
        ring.trim(keepMs: keep, maxBytes: maxB, now: now)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lock.lock()
        let done = stopped
        let tries = attempts
        let nothing = everReceived == 0
        let no = refused
        refused = false
        lock.unlock()
        if done { return }
        // A live stream that ended or dropped: connect again, a few times, then give up.
        if (nothing && tries >= (no ? 5 : 2)) || tries >= 6 {
            lock.lock(); state = .failed; lock.unlock()
            ring.close()
            return
        }
        DispatchQueue.global().asyncAfter(deadline: .now() + (nothing && no ? 0.4 : 1)) { [weak self] in self?.connect() }
    }
}

/// The small web server on 127.0.0.1 the player reads the buffer through, with a random key in every address.
final class LocalStream: @unchecked Sendable {
    static let shared = LocalStream()
    private let token = (0..<12).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined()
    private let lock = NSLock()
    private var fd: Int32 = -1
    private var port: UInt16 = 0
    private var captures: [String: LiveCapture] = [:]

    func register(_ c: LiveCapture) { lock.lock(); captures[c.id] = c; lock.unlock() }
    func unregister(_ c: LiveCapture) { lock.lock(); if captures[c.id] === c { captures[c.id] = nil }; lock.unlock() }

    func url(_ c: LiveCapture, offset: Int64) -> String? {
        register(c)
        guard let p = listening() else { return nil }
        return "http://127.0.0.1:\(p)/b/\(token)/\(c.id)/\(offset)"
    }

    private func listening() -> UInt16? {
        lock.lock(); defer { lock.unlock() }
        if fd >= 0 { return port }
        let s = socket(AF_INET, SOCK_STREAM, 0)
        guard s >= 0 else { return nil }
        var yes: Int32 = 1
        setsockopt(s, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
        setsockopt(s, SOL_SOCKET, SO_NOSIGPIPE, &yes, socklen_t(MemoryLayout<Int32>.size))
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = 0
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        let bound = withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { bind(s, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) }
        }
        guard bound == 0, listen(s, 16) == 0 else { close(s); return nil }
        var got = sockaddr_in()
        var len = socklen_t(MemoryLayout<sockaddr_in>.size)
        _ = withUnsafeMutablePointer(to: &got) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { getsockname(s, $0, &len) }
        }
        fd = s
        port = UInt16(bigEndian: got.sin_port)
        let t = Thread { [weak self] in self?.accept(s) }
        t.name = "local-stream"
        t.start()
        return port
    }

    private func accept(_ s: Int32) {
        while true {
            let c = Darwin.accept(s, nil, nil)
            if c < 0 { break }
            var yes: Int32 = 1
            setsockopt(c, SOL_SOCKET, SO_NOSIGPIPE, &yes, socklen_t(MemoryLayout<Int32>.size))
            let t = Thread { [weak self] in self?.serve(c); close(c) }
            t.start()
        }
    }

    private func sendAll(_ c: Int32, _ data: Data) -> Bool {
        data.withUnsafeBytes { raw in
            var off = 0
            while off < raw.count {
                let n = send(c, raw.baseAddress! + off, raw.count - off, 0)
                if n <= 0 { return false }
                off += n
            }
            return true
        }
    }

    private func sendText(_ c: Int32, _ s: String) -> Bool { sendAll(c, Data(s.utf8)) }

    private func serve(_ c: Int32) {
        // The request's head.
        var head = Data()
        var buf = [UInt8](repeating: 0, count: 4096)
        while head.count < 16_384 {
            let n = recv(c, &buf, buf.count, 0)
            if n <= 0 { return }
            head.append(buf, count: n)
            if head.range(of: Data("\r\n\r\n".utf8)) != nil { break }
        }
        let text = String(decoding: head, as: UTF8.self)
        let lines = text.components(separatedBy: "\r\n")
        let first = lines.first?.split(separator: " ") ?? []
        guard first.count >= 2 else { return }
        let method = String(first[0])
        let parts = first[1].split(separator: "/").map(String.init)
        var skip: Int64 = 0
        for l in lines.dropFirst() where l.lowercased().hasPrefix("range:") {
            let v = l.dropFirst(6).trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "bytes=", with: "")
            skip = Int64(v.split(separator: "-").first.map(String.init) ?? "") ?? 0
        }
        lock.lock()
        let capture = parts.count >= 4 && parts[0] == "b" && parts[1] == token ? captures[parts[2]] : nil
        lock.unlock()
        guard let capture, let offset = Int64(parts[3]), capture.state != .failed else {
            _ = sendText(c, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
            return
        }
        let status = skip > 0 ? "206 Partial Content" : "200 OK"
        guard sendText(c, "HTTP/1.1 \(status)\r\nContent-Type: video/mp2t\r\nTransfer-Encoding: chunked\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n") else { return }
        if method == "HEAD" { _ = sendText(c, "0\r\n\r\n"); return }
        var pos = offset + skip
        var idle = 0
        let ring = capture.ring
        while true {
            let got: Data?
            do {
                got = try ring.read(pos, max: 64 * 1024, waitMs: 1_000)
            } catch {
                // Paused so long that this part was dropped: on from the oldest part kept.
                pos = ring.offsetAt(0)
                continue
            }
            guard let got else { return } // the capture stopped: the player sees the connection drop
            if got.isEmpty {
                idle += 1
                if idle > 40 { return }
                continue
            }
            idle = 0
            var piece = Data(String(got.count, radix: 16).utf8)
            piece.append(Data("\r\n".utf8))
            piece.append(got)
            piece.append(Data("\r\n".utf8))
            if !sendAll(c, piece) { return }
            pos += Int64(got.count)
        }
    }
}

/// The player's side of pause and rewind for one live channel.
@MainActor
final class Timeshift {
    let capture: LiveCapture
    /// When the part the player opened at was live (what's showing = this + the player's position).
    private(set) var openedAt = nowMs()

    private init(capture: LiveCapture) { self.capture = capture }

    /// Starts reading [ch] into a buffer (Settings: pause and rewind on, a direct web stream that isn't HLS).
    static func open(_ ch: Channel) -> Timeshift? {
        let s = Prefs.shared.settings
        guard s.liveBuffer == "on", ch.kind == .live else { return nil }
        let raw = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: raw), ["http", "https"].contains(u.scheme?.lowercased() ?? ""),
              !["m3u8", "m3u", "mpd"].contains(u.pathExtension.lowercased()) else { return nil }
        let root = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("timeshift")
        let id = "c\(UInt32.random(in: 1...UInt32.max))"
        let c = LiveCapture(id: id, url: raw, userAgent: ch.userAgent.isEmpty ? defaultUserAgent : ch.userAgent,
                            referrer: ch.referrer, dir: root.appendingPathComponent(id))
        c.keepMs = Int64(s.liveBufferMinutes) * 60_000
        let free = (try? root.deletingLastPathComponent().resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]))?
            .volumeAvailableCapacityForImportantUsage ?? 0
        c.maxBytes = min(max((free - (300 << 20)) / 2, 64 << 20), 4 << 30)
        c.start()
        return Timeshift(capture: c)
    }

    /// Buffers left by a run that was closed suddenly go.
    static func clearLeftovers() {
        let root = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("timeshift")
        DispatchQueue.global(qos: .utility).async { try? FileManager.default.removeItem(at: root) }
    }

    /// The buffer at about live: the address to play.
    func live() -> String? {
        let ring = capture.ring
        let off = ring.nearLive(2_000)
        openedAt = ring.timeAt(off) ?? nowMs()
        return LocalStream.shared.url(capture, offset: off)
    }

    /// The buffer from about [time] (clamped to what's kept).
    func at(_ time: Int64) -> String? {
        let ring = capture.ring
        let off = ring.offsetAt(time)
        openedAt = ring.timeAt(off) ?? time
        return LocalStream.shared.url(capture, offset: off)
    }

    func behind(_ positionMs: Int64) -> Int64 { max(nowMs() - (openedAt + max(positionMs, 0)), 0) }
    func oldest() -> Int64? { capture.ring.oldestTime() }
    var failed: Bool { capture.state == .failed }
    /// The channel is coming in.
    var receiving: Bool { capture.state == .running && capture.ring.end > 0 }

    func close() {
        let c = capture
        c.stop()
        LocalStream.shared.unregister(c)
        DispatchQueue.global().asyncAfter(deadline: .now() + 1.5) { c.ring.delete() }
    }
}
