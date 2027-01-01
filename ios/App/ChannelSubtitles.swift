#if canImport(MobileVLCKit)
import PlayerCore
import UIKit

/// A live channel's own subtitles, pictures (DVB), a teletext page or closed captions, read from the buffer the channel is in and drawn over
/// its picture, once each time they change. VLC gives the whole subtitle to the graphics chip again with every frame, 50 times a second:
/// the picture stuttered whenever they were on (Ahmed, Dec 28). What can't be read here VLC still draws.
@MainActor
final class ChannelSubtitles {
    let canvas = SubtitleCanvas()
    /// They couldn't be read: VLC draws them.
    var gaveUp: () -> Void = {}
    /// The channel's time now, in ms from where it was opened, as VLC counts it (with the delay set by hand taken off).
    var time: () -> Int64 = { 0 }
    /// Why not, for "About this stream".
    private(set) var why = ""
    private var failedOn: Int32?
    private let reading: Reading
    private var work: Task<Void, Never>?
    private var pages: [Reading.Page] = []
    private var on = false

    #if DEBUG
    /// For comparing: VLC draws them all.
    static var off = UserDefaults.standard.bool(forKey: "vlcSubtitles")
    #endif

    /// For what is played from [url]; nil when it isn't a channel's buffer.
    init?(url: String) {
        #if DEBUG
        if Self.off { return nil }
        #endif
        guard let (c, offset) = LocalStream.shared.place(url) else { return nil }
        reading = Reading(ring: c.ring, start: offset)
    }

    /// [id]: VLC's number for the track.
    func show(_ name: String, nth: Int, id: Int32) {
        on = true
        failedOn = id
        pages = []
        canvas.clear()
        reading.want(name, nth: nth, id: Int(id))
        guard work == nil else { return }
        work = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(80))
                guard let self, !Task.isCancelled else { return }
                self.tick()
            }
        }
    }

    /// Couldn't be read the last time.
    func lost(_ id: Int32) -> Bool { !why.isEmpty && failedOn == id }

    func hide() {
        on = false
        work?.cancel()
        work = nil
        pages = []
        canvas.clear()
        reading.rest()
    }

    func stop() {
        hide()
        reading.stop()
    }

    private func tick() {
        let now = time()
        if let reason = reading.lost {
            hide()
            why = reason
            gaveUp()
            return
        }
        pages += reading.take(now: now)
        guard let i = pages.lastIndex(where: { $0.at <= now }) else { return }
        if i > 0 { pages.removeFirst(i) }
        let p = pages[0]
        let old = p.page.timeout > 0 && now - p.at > Int64(p.page.timeout) * 1000
        if old || p.page.isEmpty { canvas.clear() } else { canvas.show(p.page, p.pictures) }
    }

    #if DEBUG
    var shownForTest: Int64? { canvas.page == nil ? nil : pages.first?.at }
    #endif
}

/// Reads the buffer beside the player, away from the screen.
private final class Reading: @unchecked Sendable {
    struct Page: @unchecked Sendable {
        let at: Int64, page: DvbPage
        /// Made here, away from the screen; none when it looks as the one before.
        let pictures: [CGImage]?
    }

    private let ring: TsRing
    private let start: Int64
    private let lock = NSLock()
    private var name: String?
    private var nth = 0
    private var id = 0
    private var turn = 0
    private var ready: [Page] = []
    private var now: Int64 = 0
    private var failed: String?
    private var stopped = false

    init(ring: TsRing, start: Int64) {
        self.ring = ring
        self.start = start
        Task.detached(priority: .userInitiated) { [self] in await run() }
    }

    var lost: String? { lock.withLock { failed } }
    func stop() { lock.withLock { stopped = true } }
    func rest() { lock.withLock { name = nil; turn += 1; ready = [] } }
    func want(_ n: String, nth k: Int, id i: Int) { lock.withLock { name = n; nth = k; id = i; turn += 1; ready = []; failed = nil } }
    func take(now t: Int64) -> [Page] { lock.withLock { now = t; defer { ready = [] }; return ready } }

    private func run() async {
        // The channel's list of subtitles and where its clock stood, from the first bytes the player got.
        var head = DvbReader(), at = start
        while !(head.known && head.first != nil) {
            if lock.withLock({ stopped }) { return }
            guard at - start < 12 << 20, let got = try? ring.read(at, max: 128 << 10, waitMs: 0) else {
                // (Told whenever one is asked for.)
                while !lock.withLock({ stopped }) {
                    lock.withLock { if name != nil { failed = head.known ? "no clock" : "no tables" } }
                    try? await Task.sleep(for: .milliseconds(200))
                }
                return
            }
            if got.isEmpty { try? await Task.sleep(for: .milliseconds(150)); continue }
            _ = head.feed(got)
            at += Int64(got.count)
        }
        let began = ring.timeAt(start) ?? nowMs()
        var reader = head, mine = -1, pos = at, waiting = 0
        var before: DvbPage?
        /// Not in the channel's tables as they were: looked for as far as they come now, and this much longer.
        var looking: Int64?
        /// Reads on from [p]: the clock there is found again (it can have begun anew in between).
        func go(to p: Int64) { pos = p; reader.moved(to: (ring.timeAt(p) ?? nowMs()) - began); before = nil }
        while true {
            let (stop, n, k, i, t, now) = lock.withLock { (stopped, name, nth, id, turn, self.now) }
            if stop { return }
            guard let n else { try? await Task.sleep(for: .milliseconds(200)); continue }
            if t != mine {
                mine = t
                reader.wanted = nil
                reader.wanted = reader.track(n, nth: k, id: i)
                looking = reader.wanted == nil ? nowMs() + 10_000 : nil
                // From a little before what is on the screen: the subtitle that is up now came then.
                go(to: max(ring.offsetAt(began + now - 12_000), start))
            }
            if let end = looking, nowMs() > end {
                // (By its name alone, at the last.)
                reader.wanted = reader.track(n, nth: k, id: nil)
                if reader.wanted != nil { looking = nil; continue }
                lock.withLock { if turn == t { failed = "not in its tables"; name = nil } }
                continue
            }
            let got: Data?
            do { got = try ring.read(pos, max: 256 << 10, waitMs: 0) } catch { go(to: ring.offsetAt(0)); continue }
            guard let got else { return }
            if got.isEmpty { try? await Task.sleep(for: .milliseconds(120)); continue }
            let arrived = (ring.timeAt(pos) ?? nowMs()) - began
            var pages: [Page] = []
            let came = reader.feed(got)
            if looking != nil {
                // (A channel lists its subtitles when a programme with some begins: they weren't there when it was opened.)
                reader.wanted = reader.track(n, nth: k, id: i)
                if reader.wanted != nil { looking = nil }
            }
            for p in came {
                guard let when = reader.since(p.pts) else { continue }
                // (Many channels send the one that is up again every second, for whoever just came.)
                let same = before.map { $0.looks(like: p) } ?? false
                pages.append(Page(at: when, page: p, pictures: same ? nil : p.regions.compactMap(SubtitleCanvas.image)))
                before = p
            }
            // Teletext in letters the app doesn't know: VLC's.
            if reader.foreign { lock.withLock { if turn == t { failed = "its letters"; name = nil } }; continue }
            pos += Int64(got.count)
            guard let last = pages.last else { continue }
            // Their time has nothing to do with when they came: the clock is looked for again there.
            if abs(last.at - arrived) > 45_000 { waiting += 1 } else { waiting = 0 }
            if waiting > 3 { waiting = 0; go(to: pos); continue }
            lock.withLock { if turn == t { ready += pages } }
            // Far behind live, only the next minute is kept ready.
            while lock.withLock({ !stopped && turn == t && last.at > self.now + 60_000 }) { try? await Task.sleep(for: .milliseconds(500)) }
        }
    }
}

/// Draws a page where the channel wants it on the picture.
final class SubtitleCanvas: UIView {
    private(set) var page: DvbPage?
    /// The picture's size, and how it fills the screen (0 fitted, 1 stretched, 2 zoomed).
    var picture: CGSize = .zero { didSet { if picture != oldValue { draw() } } }
    var fill = 0 { didSet { if fill != oldValue { draw() } } }
    private var made: [CGImage] = []
    private var parts: [CALayer] = []
    /// Teletext: words, in the letters picked in Settings.
    private let words = UILabel()

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .clear
        isUserInteractionEnabled = false
        clipsToBounds = true
        words.numberOfLines = 0
        words.isHidden = true
        addSubview(words)
    }

    required init?(coder: NSCoder) { nil }

    override func layoutSubviews() { super.layoutSubviews(); draw() }

    /// [pictures]: nil when it looks as the one before it.
    func show(_ p: DvbPage, _ pictures: [CGImage]?) {
        if let now = page, now.pts == p.pts || now.looks(like: p) { page = p; return }
        page = p
        made = pictures ?? p.regions.compactMap(Self.image)
        draw()
    }

    func clear() {
        guard page != nil else { return }
        page = nil
        made = []
        draw()
    }

    private func draw() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }
        let shape = picture.width > 0 && picture.height > 0 ? picture.width / picture.height : 16.0 / 9
        var r = bounds
        if fill != 1 {
            let w = fill == 2 ? max(bounds.width, bounds.height * shape) : min(bounds.width, bounds.height * shape)
            r = CGRect(x: (bounds.width - w) / 2, y: (bounds.height - w / shape) / 2, width: w, height: w / shape)
        }
        write(page?.lines ?? [], in: r.intersection(bounds))
        guard let page, !made.isEmpty, bounds.width > 0, bounds.height > 0 else {
            parts.forEach { $0.removeFromSuperlayer() }
            parts = []
            return
        }
        while parts.count > made.count { parts.removeLast().removeFromSuperlayer() }
        while parts.count < made.count { let l = CALayer(); l.contentsGravity = .resize; layer.addSublayer(l); parts.append(l) }
        let x = r.width / CGFloat(page.width), y = r.height / CGFloat(page.height)
        for (i, g) in page.regions.enumerated() where i < parts.count {
            parts[i].contents = made[i]
            parts[i].frame = CGRect(x: r.minX + CGFloat(g.x) * x, y: r.minY + CGFloat(g.y) * y, width: CGFloat(g.width) * x, height: CGFloat(g.height) * y)
        }
    }

    private static let colours: [UIColor] = [.white, .init(red: 1, green: 0.35, blue: 0.35, alpha: 1), .green, .yellow, .init(red: 0.45, green: 0.6, blue: 1, alpha: 1),
                                             .magenta, .cyan, .white]

    private func write(_ lines: [DvbPage.Line], in r: CGRect) {
        words.isHidden = lines.isEmpty || r.width < 40
        guard !words.isHidden else { return }
        let s = Prefs.shared.settings
        // (The small pictures get small letters.)
        let size = min([16, 20, 25, 31][min(max(s.subSize, 0), 3)], max(r.height * 0.1, 8))
        let middle = NSMutableParagraphStyle()
        middle.alignment = .center
        let all = NSMutableAttributedString()
        for (i, l) in lines.enumerated() {
            // (Who speaks is told by the colour; the channel's white is the colour picked in Settings.)
            let c = (l.colour == 7 || l.colour == 0) && s.subColor == "yellow" ? UIColor(red: 1, green: 0.9, blue: 0.25, alpha: 1) : Self.colours[l.colour & 7]
            var how: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: size, weight: .semibold), .foregroundColor: c, .paragraphStyle: middle]
            if s.subEdge == "box" { how[.backgroundColor] = UIColor.black.withAlphaComponent(0.63) } else {
                how[.strokeColor] = UIColor.black
                how[.strokeWidth] = -4
            }
            all.append(NSAttributedString(string: (i > 0 ? "\n" : "") + l.text, attributes: how))
        }
        words.attributedText = all
        let fit = words.sizeThatFits(CGSize(width: r.width * 0.92, height: r.height))
        // At the top when the channel puts them there, else at the foot.
        let top = lines.allSatisfy { $0.row < 11 }
        words.frame = CGRect(x: r.midX - fit.width / 2, y: top ? r.minY + r.height * 0.06 : r.maxY - r.height * 0.06 - fit.height, width: fit.width, height: fit.height)
    }

    /// As the graphics chip has it (blue first), so that nothing is turned over on the way there.
    nonisolated static func image(_ g: DvbPage.Region) -> CGImage? {
        var b = g.rgba
        for i in stride(from: 0, to: b.count - 3, by: 4) { b.swapAt(i, i + 2) }
        guard b.count == g.width * g.height * 4, let p = CGDataProvider(data: Data(b) as CFData) else { return nil }
        return CGImage(width: g.width, height: g.height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: g.width * 4, space: CGColorSpaceCreateDeviceRGB(),
                       bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue),
                       provider: p, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }
}
#endif
