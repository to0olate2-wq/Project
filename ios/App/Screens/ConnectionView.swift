import PlayerCore
import SwiftUI

/// Settings → Player and Subtitles → Check the connection, as on Android (8.31): how fast this iPhone's internet
/// is, whether the provider answers and how quickly, and how fast a channel comes. Then one line on which part
/// is the slow one.
struct ConnectionView: View {
    @Environment(Library.self) private var library
    @State private var net: Measure?
    @State private var provider: Measure?
    @State private var stream: Measure?
    @State private var running = false

    struct Measure {
        var bytes: Int64 = 0
        var ms: Int64 = 0
        var firstByteMs: Int64 = 0
        var failed: String?
        var mbps: Double { ms <= 0 || bytes < 50_000 ? 0 : Double(bytes) * 8 / 1000 / Double(ms) }
    }

    var body: some View {
        List {
            Section {
                line("Your internet", "wifi", net.map { m in m.failed ?? "\(rate(m.mbps)) · \(goodFor(m.mbps))" })
                line("Your provider", "server.rack", provider.map { m in
                    m.failed ?? String(format: "Answered in %.1f s", Double(m.firstByteMs) / 1000)
                })
                line("A channel", "play.tv", stream.map { m in
                    if let f = m.failed { return f }
                    if m.mbps < 0.3 && m.ms >= 5_000 { return "Opened, but almost nothing arrived" }
                    return m.mbps > 0 ? "Arriving at \(rate(m.mbps))" : String(format: "Opened in %.1f s", Double(m.firstByteMs) / 1000)
                })
            } footer: {
                if let v = verdict { Text(v).font(.subheadline) }
            }
            Section {
                Button(running ? "Checking…" : (net == nil ? "Check the Connection" : "Check Again")) {
                    Task { await run() }
                }
                .disabled(running)
            } footer: {
                Text("The internet is measured with Cloudflare's speed test. A channel from your playlist is read for a few seconds.")
            }
        }
        .navigationTitle("Connection")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func line(_ title: String, _ symbol: String, _ value: String?) -> some View {
        HStack {
            Label(title, systemImage: symbol)
            Spacer()
            if let value { Text(value).foregroundStyle(.secondary).multilineTextAlignment(.trailing) }
            else if running { ProgressView() }
        }
    }

    private func rate(_ mbps: Double) -> String {
        mbps <= 0 ? "—" : mbps < 10 ? String(format: "%.1f Mb/s", mbps) : "\(Int(mbps.rounded())) Mb/s"
    }

    private func goodFor(_ mbps: Double) -> String {
        mbps >= 25 ? "enough for 4K" : mbps >= 8 ? "enough for full HD" : mbps >= 4 ? "enough for HD"
            : mbps >= 2 ? "enough for SD only" : "too slow for smooth video"
    }

    private var verdict: String? {
        guard let net, !running else { return nil }
        if net.failed != nil { return "This iPhone isn't reaching the internet right now." }
        if net.mbps > 0 && net.mbps < 4 { return "Your internet is the slow part. Channels may stop to load." }
        if let p = provider, p.failed != nil { return "Your provider didn't answer. It may be down for now." }
        if let p = provider, p.firstByteMs > 3_000 { return "Your provider is slow to answer. Channels may take a while to open." }
        if let s = stream, s.failed == nil, s.mbps < 0.3, s.ms >= 5_000 { return "The channel hardly arrived: the provider may be busy." }
        return "Everything answered well."
    }

    private func run() async {
        running = true
        net = nil; provider = nil; stream = nil
        net = await Self.measure("https://speed.cloudflare.com/__down?bytes=25000000", maxBytes: 25_000_000, maxMs: 8_000)
        if let p = library.current, let u = URL(string: p.url), u.scheme?.hasPrefix("http") == true {
            provider = await Self.measure(p.url, maxBytes: 200_000, maxMs: 8_000, userAgent: p.userAgent)
            if provider?.failed?.hasPrefix("HTTP") == true { provider?.failed = nil } // it answered
        }
        if let ch = library.items(.live).first(where: { $0.url.hasPrefix("http") }) {
            stream = await Self.measure(ch.url, maxBytes: 20_000_000, maxMs: 6_000, userAgent: ch.userAgent)
        }
        running = false
    }

    /// Reads [url] for at most [maxBytes] or [maxMs], timing it (the rate counts from the first byte).
    static func measure(_ url: String, maxBytes: Int64, maxMs: Int64, userAgent: String = "") async -> Measure {
        guard let u = URL(string: url) else { return Measure(failed: "No address") }
        var req = URLRequest(url: u, timeoutInterval: 15)
        req.setValue(userAgent.isEmpty ? defaultUserAgent : userAgent, forHTTPHeaderField: "User-Agent")
        let t0 = Date()
        func since() -> Int64 { Int64(Date().timeIntervalSince(t0) * 1000) }
        do {
            let (bytes, resp) = try await URLSession.shared.bytes(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 200
            let first = since()
            if code >= 400 { return Measure(ms: since(), firstByteMs: first, failed: "HTTP \(code)") }
            var total: Int64 = 0
            let start = Date()
            var it = bytes.makeAsyncIterator()
            while total < maxBytes, since() < maxMs, try await it.next() != nil { total += 1 }
            return Measure(bytes: total, ms: max(Int64(Date().timeIntervalSince(start) * 1000), 1), firstByteMs: first)
        } catch {
            return Measure(ms: since(), firstByteMs: since(), failed: "No answer")
        }
    }
}
