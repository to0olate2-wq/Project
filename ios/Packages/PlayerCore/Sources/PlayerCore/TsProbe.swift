import Foundation

/// What a piece of an MPEG-TS stream says about itself: its tables (to put in front of a part cut out of it), the kinds
/// of picture and sound, and the time a picture is for. Used to hand a live channel's buffer to Apple's player as HLS.
public enum TsProbe {
    public static let packet = 188

    public struct Tables: Equatable, Sendable {
        /// The two table packets (PAT, PMT), as they came.
        public var packets: Data
        public var videoPid: Int
        /// 0x1B H.264, 0x24 HEVC, 0x02 MPEG-2…
        public var videoType: UInt8
        public var audioTypes: [UInt8]

        /// Apple's player takes H.264 pictures with AAC, AC-3 or MP3 sound in this form.
        public var forApple: Bool {
            videoType == 0x1B && (audioTypes.isEmpty || audioTypes.contains { [0x0F, 0x11, 0x81, 0x87].contains($0) })
        }
    }

    private static func pid(_ d: Data, _ i: Int) -> Int { Int(d[i + 1] & 0x1F) << 8 | Int(d[i + 2]) }

    /// Where a packet's own bytes begin, or nil when it has none.
    private static func payload(_ d: Data, _ i: Int) -> Int? {
        let control = (d[i + 3] >> 4) & 3
        if control == 1 { return i + 4 }
        if control == 3 {
            let at = i + 5 + Int(d[i + 4])
            return at < i + packet ? at : nil
        }
        return nil
    }

    /// The first PAT and PMT in [data], which starts at a packet.
    public static func tables(_ data: Data) -> Tables? {
        let d = Data(data) // indices from 0
        var pat: Data?, pmtPid = -1
        var i = 0
        while i + packet <= d.count {
            defer { i += packet }
            guard d[i] == 0x47 else { return nil }
            let start = d[i + 1] & 0x40 != 0, id = pid(d, i)
            guard start, let p = payload(d, i) else { continue }
            let s = p + 1 + Int(d[p]) // after the pointer
            guard s + 12 < i + packet else { continue }
            if id == 0, pat == nil, d[s] == 0 {
                let end = min(s + 3 + (Int(d[s + 1] & 0x0F) << 8 | Int(d[s + 2])) - 4, i + packet)
                var k = s + 8
                while k + 4 <= end {
                    if Int(d[k]) << 8 | Int(d[k + 1]) != 0 { pmtPid = Int(d[k + 2] & 0x1F) << 8 | Int(d[k + 3]); break }
                    k += 4
                }
                if pmtPid >= 0 { pat = d.subdata(in: i..<(i + packet)) }
            } else if let pat, id == pmtPid, d[s] == 2 {
                let end = min(s + 3 + (Int(d[s + 1] & 0x0F) << 8 | Int(d[s + 2])) - 4, i + packet)
                var k = s + 12 + (Int(d[s + 10] & 0x0F) << 8 | Int(d[s + 11]))
                var video = -1, type: UInt8 = 0, audio: [UInt8] = []
                while k + 5 <= end {
                    let t = d[k], es = Int(d[k + 1] & 0x1F) << 8 | Int(d[k + 2])
                    if [0x01, 0x02, 0x10, 0x1B, 0x24].contains(t), video < 0 { video = es; type = t }
                    else if [0x03, 0x04, 0x0F, 0x11, 0x81, 0x87].contains(t) { audio.append(t) }
                    k += 5 + (Int(d[k + 3] & 0x0F) << 8 | Int(d[k + 4]))
                }
                return Tables(packets: pat + d.subdata(in: i..<(i + packet)), videoPid: video, videoType: type, audioTypes: audio)
            }
        }
        return nil
    }

    /// The time (in 90,000ths of a second) of the picture that starts in the packet at the front of [data], and whether a
    /// player can start from it.
    public static func picture(_ data: Data) -> (pts: Int64, key: Bool)? {
        let d = Data(data)
        guard d.count >= packet, d[0] == 0x47, d[1] & 0x40 != 0, let p = payload(d, 0), p + 14 <= packet,
              d[p] == 0, d[p + 1] == 0, d[p + 2] == 1, d[p + 3] & 0xF0 == 0xE0, d[p + 7] & 0x80 != 0 else { return nil }
        let control = (d[3] >> 4) & 3
        let key = control == 3 && d[4] > 0 && d[5] & 0x40 != 0
        let t = Int64(d[p + 9] & 0x0E) << 29 | Int64(d[p + 10]) << 22 | Int64(d[p + 11] & 0xFE) << 14
            | Int64(d[p + 12]) << 7 | Int64(d[p + 13] >> 1)
        return (t, key)
    }
}

/// A live channel's buffer as an HLS playlist: parts of a few seconds, each from a picture a player can start at.
public struct HlsWindow: Sendable {
    public struct Part: Equatable, Sendable {
        public var from: Int64
        public var to: Int64
        public var seconds: Double
        /// The clock jumped before it (the channel was opened again).
        public var broken: Bool
    }

    public private(set) var parts: [Part] = []
    public private(set) var dropped = 0
    private var open: (offset: Int64, pts: Int64)?
    private var broken = false
    private var longest = 4.0
    private let least: Double
    private let keep: Int

    public init(least: Double = 2, keep: Int = 30) { self.least = least; self.keep = keep }

    /// The last picture taken in.
    public var last: Int64 { open?.offset ?? -1 }

    /// A key picture at [offset] for [pts].
    public mutating func add(offset: Int64, pts: Int64) {
        guard let o = open else { open = (offset, pts); return }
        guard offset > o.offset else { return }
        let seconds = Double(pts - o.pts) / 90_000
        if seconds <= 0 || seconds > 30 {
            open = (offset, pts)
            broken = true
            return
        }
        guard seconds >= least else { return }
        parts.append(Part(from: o.offset, to: offset, seconds: seconds, broken: broken))
        longest = max(longest, seconds)
        broken = false
        open = (offset, pts)
        if parts.count > keep { parts.removeFirst(); dropped += 1 }
    }

    public func playlist(_ name: (Part) -> String) -> String {
        var s = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:\(Int(longest.rounded(.up)))\n#EXT-X-MEDIA-SEQUENCE:\(dropped)\n"
        for p in parts {
            if p.broken { s += "#EXT-X-DISCONTINUITY\n" }
            s += String(format: "#EXTINF:%.3f,\n", p.seconds) + name(p) + "\n"
        }
        return s
    }
}
