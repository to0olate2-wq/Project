import Foundation
import PlayerCore
import SwiftUI

/// What's on now and next for a channel the guide file leaves out (Android 8.71's short guide): an Xtream
/// provider answers `player_api.php?action=get_short_epg` for one channel even when its guide file lacks it.
/// Asked only for the channels on screen, four at a time, once every 15 minutes each, and kept for this run.
@MainActor @Observable
final class ShortGuide {
    static let shared = ShortGuide()

    /// By channel id, in time order.
    private(set) var programs: [String: [Program]] = [:]
    @ObservationIgnored private var asked: [String: Int64] = [:]
    @ObservationIgnored private var running = 0
    @ObservationIgnored private var waiting: [Channel] = []

    /// A channel came on screen: ask for it when the guide file has nothing for it.
    func want(_ ch: Channel) {
        #if DEBUG
        if DemoData.on { return }
        #endif
        guard ch.kind == .live, Library.shared.pickedGuide(ch) != "", Library.shared.guide[ch.epgKey]?.isEmpty ?? true,
              nowMs() - (asked[ch.id] ?? 0) > 15 * 60_000, Self.url(for: ch.url) != nil else { return }
        asked[ch.id] = nowMs()
        waiting.append(ch)
        pump()
    }

    /// Picked by hand as the channel's guide ("Wrong TV guide?").
    func put(_ ch: Channel, _ list: [Program]) {
        programs[ch.id] = list
        asked[ch.id] = nowMs()
    }

    private func pump() {
        while running < 4, !waiting.isEmpty {
            let ch = waiting.removeLast() // the last to come on screen first
            running += 1
            Task {
                let got = await Self.fetch(ch)
                running -= 1
                if !got.isEmpty { came[ch.id] = got; showSoon() }
                pump()
            }
        }
        if waiting.count > 40 { waiting.removeFirst(waiting.count - 40) } // scrolled past long ago
    }

    /// Answers wait a moment and go on screen together: each one alone made every row on the page draw again while
    /// scrolling.
    @ObservationIgnored private var came: [String: [Program]] = [:]
    @ObservationIgnored private var showing: Task<Void, Never>?

    private func showSoon() {
        guard showing == nil else { return }
        showing = Task {
            try? await Task.sleep(for: .milliseconds(700))
            showing = nil
            let new = came
            came = [:]
            programs.merge(new) { _, b in b }
        }
    }

    static func fetch(_ ch: Channel) async -> [Program] {
        guard let url = url(for: ch.url) else { return [] }
        var req = URLRequest(url: url, timeoutInterval: 10)
        if !ch.userAgent.isEmpty { req.setValue(ch.userAgent, forHTTPHeaderField: "User-Agent") }
        guard let (data, _) = try? await URLSession.shared.data(for: req) else { return [] }
        return parse(data)
    }

    /// "http://host:port/live/user/pass/123.ts" (or "/user/pass/123") → its short-guide link; nil otherwise.
    nonisolated static func url(for stream: String) -> URL? {
        guard var c = URLComponents(string: stream), c.scheme?.hasPrefix("http") == true else { return nil }
        var seg = c.path.split(separator: "/").map(String.init)
        if seg.first == "live" { seg.removeFirst() }
        guard seg.count == 3 else { return nil }
        let sid = seg[2].split(separator: ".").first.map(String.init) ?? ""
        guard !sid.isEmpty, sid.allSatisfy(\.isNumber) else { return nil }
        c.path = "/player_api.php"
        c.queryItems = [URLQueryItem(name: "username", value: seg[0]), URLQueryItem(name: "password", value: seg[1]),
                        URLQueryItem(name: "action", value: "get_short_epg"), URLQueryItem(name: "stream_id", value: sid),
                        URLQueryItem(name: "limit", value: "6")]
        return c.url
    }

    /// The programmes of an answer (titles and stories come base64-encoded), in time order.
    nonisolated static func parse(_ data: Data) -> [Program] {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let list = root["epg_listings"] as? [[String: Any]] else { return [] }
        func str(_ o: [String: Any], _ k: String) -> String {
            if let s = o[k] as? String { return s }
            if let n = o[k] as? NSNumber { return n.stringValue }
            return ""
        }
        var out: [Program] = []
        for o in list {
            guard let start = Int64(str(o, "start_timestamp")) else { continue }
            let end = str(o, "stop_timestamp").isEmpty ? str(o, "end_timestamp") : str(o, "stop_timestamp")
            guard let stop = Int64(end), stop > start else { continue }
            let title = decode(str(o, "title")).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !title.isEmpty else { continue }
            out.append(Program(start: start * 1000, stop: stop * 1000, title: title,
                               desc: String(decode(str(o, "description")).prefix(240))))
        }
        return out.sorted { $0.start < $1.start }
    }

    /// Base64 to text; text that isn't base64 comes back as it is.
    nonisolated static func decode(_ s: String) -> String {
        var t = s.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while t.count % 4 != 0 { t += "=" }
        guard let d = Data(base64Encoded: t), let text = String(data: d, encoding: .utf8) else { return s }
        return text
    }
}

extension View {
    /// Asks the short guide for a live channel shown here when the guide file has nothing for it.
    func shortGuide(_ ch: Channel) -> some View {
        onAppear { ShortGuide.shared.want(ch) }
    }
}
