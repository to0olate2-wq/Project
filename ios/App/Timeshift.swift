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
    /// The waits between tries while the provider still says no.
    private static let again = [0.1, 0.15, 0.2, 0.3, 0.4, 0.5, 0.6]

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
        ZapTimes.mark("asked")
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
        ZapTimes.mark(code < 400 ? "answered" : "refused")
        if code >= 400 { lock.lock(); refused = true; lock.unlock() }
        completionHandler(code < 400 ? .allow : .cancel)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let now = nowMs()
        lock.lock()
        let at = ring.end
        ring.append(data)
        scan.feed(data, at: at)
        ZapTimes.mark("data")
        if scan.lastKey >= 0 { ZapTimes.mark("key") }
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
        if (nothing && tries >= (no ? Self.again.count + 1 : 2)) || (!nothing && tries >= 6) {
            lock.lock(); state = .failed; lock.unlock()
            ring.close()
            return
        }
        // Refused because the channel just left still counts: it's let go within a moment, so the first tries come fast.
        var wait = nothing && no ? Self.again[min(max(tries, 1), Self.again.count) - 1] : 1
        #if DEBUG
        if nothing && no && UserDefaults.standard.bool(forKey: "zapSlow") { wait = 0.4 }
        #endif
        let pause = wait
        DispatchQueue.global(qos: .userInitiated).asyncAfter(deadline: .now() + pause) { [weak self] in self?.connect() }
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
    func unregister(_ c: LiveCapture) {
        lock.lock()
        if captures[c.id] === c { captures[c.id] = nil }
        windows = windows.filter { !$0.key.hasPrefix(c.id + "-") }
        lock.unlock()
    }

    func url(_ c: LiveCapture, offset: Int64) -> String? {
        register(c)
        guard let p = listening() else { return nil }
        return "http://127.0.0.1:\(p)/b/\(token)/\(c.id)/\(offset)"
    }

    /// The buffer one of this server's addresses reads, and from where.
    func place(_ url: String) -> (LiveCapture, Int64)? {
        guard let u = URL(string: url), u.host == "127.0.0.1" else { return nil }
        let p = u.path.split(separator: "/").map(String.init)
        guard p.count >= 4, p[0] == "b", p[1] == token, let at = Int64(p[3]) else { return nil }
        lock.lock(); defer { lock.unlock() }
        return captures[p[2]].map { ($0, at) }
    }

    /// Channels handed to Apple's player: their parts so far.
    private var windows: [String: (tables: TsProbe.Tables, window: HlsWindow, scanned: Int64)] = [:]

    /// [c]'s buffer from [from] as an HLS address.
    func hls(_ c: LiveCapture, tables: TsProbe.Tables, from: Int64) -> String? {
        register(c)
        guard let p = listening() else { return nil }
        let name = "\(c.id)-\(from)"
        lock.lock()
        windows[name] = (tables, HlsWindow(), from)
        lock.unlock()
        return "http://127.0.0.1:\(p)/h/\(token)/\(name)/live.m3u8"
    }

    /// The playlist of parts, brought up to date with what came in.
    private func playlist(_ name: String) -> String? {
        lock.lock()
        let w = windows[name], c = captures[String(name.split(separator: "-").first ?? "")]
        lock.unlock()
        guard let w, let ring = c?.ring else { return nil }
        let tables = w.0
        var (window, at) = (w.1, w.2)
        // Every picture a player can start at, from where the last look ended.
        while let data = try? ring.read(at, max: 700 * TsProbe.packet, waitMs: 0), data.count >= TsProbe.packet {
            let bytes = Data(data)
            var i = 0
            while i + TsProbe.packet <= bytes.count {
                if bytes[i] != 0x47 {
                    // (A new connection's first packet can begin anywhere.)
                    i += 1
                    continue
                }
                if bytes[i + 1] & 0x40 != 0, Int(bytes[i + 1] & 0x1F) << 8 | Int(bytes[i + 2]) == tables.videoPid,
                   let p = TsProbe.picture(bytes[i..<(i + TsProbe.packet)]), p.key {
                    window.add(offset: at + Int64(i), pts: p.pts)
                }
                i += TsProbe.packet
            }
            at += Int64(i)
        }
        lock.lock()
        windows[name] = (tables, window, at)
        lock.unlock()
        return window.playlist { "\($0.from)-\($0.to).ts" }
    }

    private func serveHls(_ c: Int32, _ parts: [String]) {
        let none = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        guard parts.count >= 4, parts[1] == token else { _ = sendText(c, none); return }
        let name = parts[2]
        if parts[3].hasPrefix("live.m3u8") {
            // The first ask waits until there are two parts to play.
            var text = playlist(name)
            for _ in 0..<40 where text != nil && !(text!.components(separatedBy: "#EXTINF").count > 2) {
                Thread.sleep(forTimeInterval: 0.25)
                text = playlist(name)
            }
            guard let text else { _ = sendText(c, none); return }
            _ = sendText(c, "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: \(text.utf8.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n" + text)
            return
        }
        let ends = parts[3].replacingOccurrences(of: ".ts", with: "").split(separator: "-").compactMap { Int64($0) }
        lock.lock()
        let tables = windows[name]?.tables, ring = captures[String(name.split(separator: "-").first ?? "")]?.ring
        lock.unlock()
        guard ends.count == 2, ends[1] > ends[0], let tables, let ring else { _ = sendText(c, none); return }
        var pos = ends[0]
        guard let first = try? ring.read(pos, max: Int(min(ends[1] - pos, 65_536)), waitMs: 0), !first.isEmpty else { _ = sendText(c, none); return }
        guard sendText(c, "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: \(Int64(tables.packets.count) + ends[1] - ends[0])\r\nConnection: close\r\n\r\n"),
              sendAll(c, tables.packets), sendAll(c, first) else { return }
        pos += Int64(first.count)
        while pos < ends[1] {
            guard let more = try? ring.read(pos, max: Int(min(ends[1] - pos, 65_536)), waitMs: 0), !more.isEmpty, sendAll(c, more) else { return }
            pos += Int64(more.count)
        }
    }

    private func listening() -> UInt16? {
        lock.lock(); defer { lock.unlock() }
        // iOS takes an app's waiting sockets away while it is suspended: after that nothing answered here, and every
        // channel lost its first seconds finding out.
        if fd >= 0 {
            if answers(port) { return port }
            close(fd)
            fd = -1
        }
        let s = socket(AF_INET, SOCK_STREAM, 0)
        guard s >= 0 else { return nil }
        var yes: Int32 = 1
        setsockopt(s, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
        setsockopt(s, SOL_SOCKET, SO_NOSIGPIPE, &yes, socklen_t(MemoryLayout<Int32>.size))
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        // The same place as before when it's still free: addresses handed out go on working.
        addr.sin_port = port.bigEndian
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        func tryBind() -> Int32 {
            withUnsafePointer(to: &addr) {
                $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { bind(s, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) }
            }
        }
        var bound = tryBind()
        if bound != 0 && addr.sin_port != 0 { addr.sin_port = 0; bound = tryBind() }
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

    /// Something takes calls at [p] on this iPhone (a call to itself takes a fraction of a millisecond).
    private func answers(_ p: UInt16) -> Bool {
        let s = socket(AF_INET, SOCK_STREAM, 0)
        guard s >= 0 else { return false }
        defer { close(s) }
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = p.bigEndian
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        return withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { connect(s, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) }
        } == 0
    }

    /// Back on the screen: made sure of before anything is played.
    func wake() {
        DispatchQueue.global(qos: .userInitiated).async { [self] in
            lock.lock(); let used = fd >= 0; lock.unlock()
            if used { _ = listening() }
        }
    }

    #if DEBUG
    /// As iOS does to a suspended app.
    func breakForTest() { lock.lock(); let s = fd; lock.unlock(); if s >= 0 { shutdown(s, SHUT_RDWR) } }
    #endif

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
        if parts.first == "h" { serveHls(c, parts); return }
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
        ZapTimes.mark("vlc asks")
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
            ZapTimes.mark("vlc fed")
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

    /// Going back in it is offered. With that off in Settings the channel still comes through here, a minute of it kept:
    /// its subtitles are read from the buffer, and drawn by VLC its picture stutters.
    let rewinds: Bool

    private init(capture: LiveCapture, rewinds: Bool) { self.capture = capture; self.rewinds = rewinds }

    /// Starts reading [ch] into a buffer (a direct web stream that isn't HLS). A channel being recorded is watched from
    /// the recording's own connection.
    static func open(_ ch: Channel) -> Timeshift? {
        let s = Prefs.shared.settings
        guard ch.kind == .live, LiveShare.takes(ch.url) else { return nil }
        let rewinds = s.liveBuffer == "on" || LiveShare.has(ch.url), recorded = LiveShare.has(ch.url)
        let c = LiveShare.open(ch.url, userAgent: ch.userAgent, referrer: ch.referrer)
        if s.liveBuffer == "on" { c.keepMs = Int64(max(s.liveBufferMinutes, 1)) * 60_000 } else if !recorded { c.keepMs = 60_000 }
        return Timeshift(capture: c, rewinds: rewinds)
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

    #if DEBUG
    func behind(_ positionMs: Int64) -> Int64 { max(nowMs() - (openedAt + max(positionMs, 0)), 0) }
    #endif
    func oldest() -> Int64? { capture.ring.oldestTime() }
    var failed: Bool { capture.state == .failed }
    /// The channel is coming in.
    var receiving: Bool { capture.state == .running && capture.ring.end > 0 }

    func close() { LiveShare.close(capture) }

    /// The buffer as Apple's player takes it, from a little before now: for the small window. nil when the channel's
    /// picture or sound isn't a kind Apple's player knows.
    func forApple(_ positionMs: Int64) async -> String? {
        let c = capture, ring = c.ring
        let from = ring.offsetAt(openedAt + max(positionMs, 0) - 8_000)
        let url = await Task.detached(priority: .userInitiated) { () -> String? in
            guard let head = try? ring.read(from, max: 400 * TsProbe.packet, waitMs: 0), let t = TsProbe.tables(head), t.forApple else { return nil }
            return LocalStream.shared.hls(c, tables: t, from: from)
        }.value
        if url != nil { openedAt = ring.timeAt(from) ?? openedAt }
        return url
    }
}

/// Channels being read from the provider, one connection each, shared by whoever needs them: the player, the small
/// picture and a recording. A subscription often allows one connection only: recording what you watch opened a second
/// one, which the provider refused.
@MainActor
enum LiveShare {
    private static var reading: [String: (capture: LiveCapture, users: Int)] = [:]

    private static func key(_ url: String) -> String { url.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// A plain web stream (not a playlist of parts).
    static func takes(_ url: String) -> Bool {
        guard Sources.vlcAvailable, let u = URL(string: key(url)), ["http", "https"].contains(u.scheme?.lowercased() ?? "") else { return false }
        return !["m3u8", "m3u", "mpd"].contains(u.pathExtension.lowercased())
    }

    static func has(_ url: String) -> Bool { reading[key(url)].map { $0.capture.state != .failed } ?? false }

    /// Anything is being read for a recording now, other than [url].
    static func busyBeside(_ url: String) -> Bool { reading.contains { $0.key != key(url) && $0.value.capture.state != .failed } }

    /// The links MAC portals gave for their channels: each asking makes another one, so what is being read now (by the
    /// player, or a recording) is found by the channel, and both use its one connection.
    private static var links: [String: (channel: Channel, at: Date, used: Bool)] = [:]
    private static var asking: [String: Task<Channel, Error>] = [:]

    static func linked(_ ch: Channel, of playlist: String, ask: @escaping @Sendable () async throws -> Channel) async throws -> Channel {
        let k = playlist + "|" + ch.url
        // (Just given: the other one that asked at the same moment opens it too.)
        if let l = links[k], has(l.channel.url) || (!l.used && Date().timeIntervalSince(l.at) < 3) {
            var out = ch
            out.url = l.channel.url
            out.userAgent = l.channel.userAgent
            return out
        }
        if let t = asking[k] { return try await t.value }
        let t = Task { try await ask() }
        asking[k] = t
        defer { asking[k] = nil }
        let got = try await t.value
        links = links.filter { has($0.value.channel.url) }
        links[k] = (got, Date(), false)
        return got
    }

    static func open(_ url: String, userAgent: String, referrer: String) -> LiveCapture {
        let k = key(url)
        for (n, l) in links where key(l.channel.url) == k { links[n]?.used = true }
        if let o = reading[k], o.capture.state != .failed {
            reading[k] = (o.capture, o.users + 1)
            return o.capture
        }
        let root = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("timeshift")
        let id = "c\(UInt32.random(in: 1...UInt32.max))"
        let c = LiveCapture(id: id, url: k, userAgent: userAgent.isEmpty ? defaultUserAgent : userAgent,
                            referrer: referrer, dir: root.appendingPathComponent(id))
        let free = (try? root.deletingLastPathComponent().resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]))?
            .volumeAvailableCapacityForImportantUsage ?? 0
        c.maxBytes = min(max((free - (300 << 20)) / 2, 64 << 20), 4 << 30)
        reading[k] = (c, 1)
        c.start()
        return c
    }

    static func close(_ c: LiveCapture) {
        let k = key(c.url)
        if let o = reading[k], o.capture === c {
            if o.users > 1 { reading[k] = (c, o.users - 1); return }
            reading[k] = nil
        }
        c.stop()
        LocalStream.shared.unregister(c)
        DispatchQueue.global().asyncAfter(deadline: .now() + 1.5) { c.ring.delete() }
    }
}
