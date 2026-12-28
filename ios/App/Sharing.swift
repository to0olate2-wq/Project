import Darwin
import Foundation
import Network
import PlayerCore
import SwiftUI
import UIKit

/// A small web server on the Wi-Fi, for The Player's other devices, while the app is on the screen (iOS keeps none
/// open after that). It announces itself so they find it.
final class WiFiServer: @unchecked Sendable {
    typealias Answer = @Sendable (HTTPAsked) async -> (Int, String, Data)
    private let queue = DispatchQueue(label: "wifi-server")
    private var listener: NWListener?
    private let max: Int
    private let answer: Answer
    private var open: [ObjectIdentifier: NWConnection] = [:]

    init(max: Int, answer: @escaping Answer) { self.max = max; self.answer = answer }

    /// Listens on [port] (any free one when it's taken), as [name] of [kind]; [ready] gets the port, or nil when iOS
    /// doesn't let it.
    func start(port: UInt16?, name: String, kind: String, ready: @escaping @Sendable (UInt16?) -> Void) {
        let p = NWParameters.tcp
        p.allowLocalEndpointReuse = true
        let at = port.flatMap { NWEndpoint.Port(rawValue: $0) } ?? .any
        guard let l = try? NWListener(using: p, on: at) else {
            if port != nil { start(port: nil, name: name, kind: kind, ready: ready) } else { ready(nil) }
            return
        }
        l.service = NWListener.Service(name: name, type: kind)
        l.newConnectionHandler = { [weak self] c in self?.take(c) }
        l.stateUpdateHandler = { [weak self, weak l] state in
            switch state {
            case .ready: ready(l?.port?.rawValue)
            case .failed:
                l?.cancel()
                if port != nil { self?.start(port: nil, name: name, kind: kind, ready: ready) } else { ready(nil) }
            default: break
            }
        }
        queue.async { self.listener = l }
        l.start(queue: queue)
    }

    func stop() {
        queue.async { [self] in
            listener?.cancel()
            listener = nil
            open.values.forEach { $0.cancel() }
            open = [:]
        }
    }

    private func take(_ c: NWConnection) {
        guard open.count < 16 else { c.cancel(); return }
        let id = ObjectIdentifier(c)
        open[id] = c
        c.stateUpdateHandler = { [weak self] s in
            switch s {
            case .failed, .cancelled: self?.open[id] = nil
            default: break
            }
        }
        c.start(queue: queue)
        // One that says nothing doesn't stay.
        queue.asyncAfter(deadline: .now() + 60) { [weak c] in c?.cancel() }
        read(c, HTTPAsked())
    }

    private func read(_ c: NWConnection, _ so: HTTPAsked) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 1 << 18) { [self] data, _, end, error in
            var asked = so
            switch asked.feed(data ?? Data(), max: max) {
            case .more:
                if end || error != nil { c.cancel() } else { read(c, asked) }
            case .bad: reply(c, 400, "text/plain", Data())
            case .tooBig: reply(c, 413, "application/json", Data(#"{"error":"That's too big to send this way"}"#.utf8))
            case .whole:
                let whole = asked, answer = answer
                Task {
                    let a = await answer(whole)
                    self.reply(c, a.0, a.1, a.2)
                }
            }
        }
    }

    private func reply(_ c: NWConnection, _ status: Int, _ type: String, _ body: Data) {
        c.send(content: HTTPAsked.reply(status, type, body), contentContext: .finalMessage, isComplete: true,
               completion: .contentProcessed { _ in c.cancel() })
    }

    /// This iPhone's address on the Wi-Fi.
    static func address() -> String? {
        var first: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&first) == 0 else { return nil }
        defer { freeifaddrs(first) }
        var at = first
        while let i = at?.pointee {
            defer { at = i.ifa_next }
            guard let a = i.ifa_addr, a.pointee.sa_family == UInt8(AF_INET), String(cString: i.ifa_name) == "en0" else { continue }
            var text = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(a, socklen_t(a.pointee.sa_len), &text, socklen_t(text.count), nil, 0, NI_NUMERICHOST) == 0 { return String(cString: text) }
        }
        return nil
    }
}

/// "Share from this iPhone": it shows a 6-digit code, and another iPhone, Android phone or TV copies what is here, sends
/// what it has, or links with it.
@Observable
@MainActor
final class Sharing {
    private(set) var code = ""
    private(set) var port: UInt16?
    private(set) var problem: String?
    /// What was done, the newest first.
    private(set) var events: [String] = []
    @ObservationIgnored private var server: WiFiServer?

    func start() {
        #if DEBUG
        if DemoData.on { code = "482913"; port = UInt16(SyncClient.port); return }
        #endif
        guard server == nil else { return }
        let here = self
        let host = SyncHost(name: UIDevice.current.name, doing: SyncHost.Doing(
            give: { [weak here] in
                await MainActor.run { [here] in
                    here?.say("Your playlists were copied from here")
                    return Library.shared.exportBundle(device: UIDevice.current.name)
                }
            },
            take: { [weak here] b in
                await MainActor.run { [here] in
                    let words = Library.shared.importBundle(b).describe
                    here?.say("\(words), from \(b.from.isEmpty ? "another device" : b.from)")
                    return words
                }
            },
            link: { [weak here] id, name in
                await MainActor.run { [here] in
                    here?.say("Linked with \(name). Keep The Player open on both for a moment.")
                    return AutoSync.shared.guest(id: id, name: name)
                }
            }))
        code = host.code
        problem = nil
        let s = WiFiServer(max: SyncHost.maxBody) { await host.answer($0.method, $0.path, headers: $0.headers, body: $0.body) }
        server = s
        s.start(port: UInt16(SyncClient.port), name: UIDevice.current.name, kind: "_theplayer._tcp") { [weak self] p in
            Task { @MainActor in
                guard let self, self.server === s else { return }
                self.port = p
                if p == nil { self.problem = "The Player can't be reached on this Wi-Fi. Allow Local Network for The Player in the \(Device.word)'s Settings." }
            }
        }
        // The code stays on the screen while the other device is found.
        UIApplication.shared.isIdleTimerDisabled = true
    }

    func stop() {
        guard server != nil else { return }
        server?.stop()
        server = nil
        port = nil
        code = ""
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func say(_ s: String) { events.insert(s, at: 0) }
}

/// The page with the code. Sharing lasts as long as it is open.
struct SharingView: View {
    @State private var sharing = Sharing()
    @Environment(\.scenePhase) private var phase

    var body: some View {
        List {
            Section {
                VStack(spacing: 10) {
                    if let problem = sharing.problem {
                        Label(problem, systemImage: "wifi.exclamationmark").font(.callout)
                    } else if sharing.port == nil {
                        ProgressView().controlSize(.large).padding(.vertical, 18)
                    } else {
                        Text(spaced).font(.system(size: 46, weight: .bold, design: .rounded)).monospacedDigit()
                            .accessibilityLabel(sharing.code.map(String.init).joined(separator: " "))
                        Text("Type this code on the other device").font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
            } footer: {
                Text("Keep this page open. Whoever types the code gets your playlists with their logins, so give it only to your own devices.")
            }
            if !sharing.events.isEmpty {
                Section {
                    ForEach(Array(sharing.events.enumerated()), id: \.offset) { Label($0.element, systemImage: "checkmark.circle.fill").foregroundStyle(.green) }
                }
            }
            Section("On the other device") {
                Label("Another iPhone: Settings, Your devices, then touch this \(Device.word)'s name.", systemImage: "iphone")
                Label("Android phone or TV: Your devices, then Get playlists or Link next to this \(Device.word).", systemImage: "tv")
                if let a = address { Label("If it isn't found, type the address \(a)", systemImage: "keyboard") }
            }
            .font(.callout)
        }
        .navigationTitle("Share from this \(Device.word)")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { sharing.start() }
        .onDisappear { sharing.stop() }
        .onChange(of: phase) { _, now in
            if now == .background { sharing.stop() } else if now == .active { sharing.start() }
        }
    }

    private var spaced: String { sharing.code.count == 6 ? "\(sharing.code.prefix(3)) \(sharing.code.suffix(3))" : sharing.code }

    private var address: String? {
        guard let p = sharing.port, let a = WiFiServer.address() else { return nil }
        return p == UInt16(SyncClient.port) ? a : "\(a):\(p)"
    }
}
