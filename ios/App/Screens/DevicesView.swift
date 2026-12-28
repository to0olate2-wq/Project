import Network
import PlayerCore
import SwiftUI
import UIKit

/// Copy playlists, favourites and hidden groups to or from The Player on another device (iPhone, Android phone or TV)
/// over the home Wi-Fi. One of the two shows a 6-digit code; it never travels, and everything after it is sealed.
struct DevicesView: View {
    @State private var finder = DeviceFinder()
    @State private var target: LinkTarget?

    @State private var link = AutoSync.shared
    @State private var unlinking = false

    var body: some View {
        List {
            if link.linked {
                Section {
                    Label(link.status, systemImage: "arrow.triangle.2.circlepath")
                    Button("Sync now") { link.now() }.disabled(link.nearby == 0)
                    Button("Unlink this \(Device.word)", role: .destructive) { unlinking = true }
                } header: {
                    Text("Kept in step")
                } footer: {
                    Text(link.nearby == 0 ? "No linked device is on this Wi-Fi with The Player open right now." : "Changes go across in a few seconds while both apps are open.")
                }
            }
            Section {
                NavigationLink { SharingView() } label: { Label("Share from this \(Device.word)", systemImage: "iphone.radiowaves.left.and.right") }
            } footer: {
                Text("Shows a code to type on your other iPhone, Android phone or TV.")
            }
            Section {
                Text("Or the other way round: on the other device open The Player, go to **Your devices** and start sharing there. It shows a 6-digit code.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }
            Section {
                if finder.found.isEmpty {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text(finder.problem ?? "Looking for devices that are sharing…").foregroundStyle(.secondary)
                    }
                }
                ForEach(finder.found) { d in
                    Button {
                        target = LinkTarget(name: d.name, endpoint: d.endpoint)
                    } label: {
                        Label(d.name, systemImage: d.name.hasPrefix("iPhone") ? "iphone" : "tv.and.mediabox")
                    }
                    .tint(.primary)
                }
            } header: {
                Text("Sharing on this Wi-Fi")
            }
            Section {
                Button {
                    target = LinkTarget(name: nil, endpoint: nil)
                } label: {
                    Label("Type the address instead", systemImage: "keyboard")
                }
            } footer: {
                Text("Works with The Player on another iPhone, and 9.0 or later on Android phones and TVs. Both need to be on the same Wi-Fi.")
            }
        }
        .navigationTitle("Your devices")
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Unlink this \(Device.word)?", isPresented: $unlinking, titleVisibility: .visible) {
            Button("Unlink", role: .destructive) { link.unlink() }
        } message: {
            Text("Both devices keep everything they have; they only stop following each other.")
        }
        .onAppear { finder.start() }
        .onDisappear { finder.stop() }
        .sheet(item: $target) { t in
            NavigationStack { LinkSheet(target: t) }
        }
    }
}

struct LinkTarget: Identifiable {
    let id = UUID()
    let name: String?
    let endpoint: NWEndpoint?
}

/// Enter the code, then copy that device's playlists here or send this iPhone's there.
struct LinkSheet: View {
    let target: LinkTarget
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var address = ""
    @State private var code = ""
    @State private var busy: String?
    @State private var problem: String?
    @State private var connection: SyncClient.Connection?
    @State private var theirs: SyncBundle?
    @State private var done: String?
    @FocusState private var codeFocused: Bool

    var body: some View {
        Form {
            if let connection, let theirs {
                Section {
                    Text("\(connection.device) has \(theirs.summary).")
                    Button {
                        let r = library.importBundle(theirs)
                        done = r.describe
                    } label: {
                        Label("Copy to this \(Device.word)", systemImage: "square.and.arrow.down")
                    }
                    .disabled(busy != nil || theirs.playlists.isEmpty)
                    Button {
                        Task { await send(connection) }
                    } label: {
                        Label("Send this \(Device.word)'s playlists there", systemImage: "square.and.arrow.up")
                    }
                    .disabled(busy != nil || library.playlists.isEmpty)
                } footer: {
                    Text("Playlists come with their logins. Nothing on either device is removed: what's new is added.")
                }
                Section {
                    Button {
                        Task { await link(connection) }
                    } label: {
                        Label("Keep the two in step", systemImage: "arrow.triangle.2.circlepath")
                    }
                    .disabled(busy != nil)
                } footer: {
                    Text("From now on favourites, Continue watching, playlists and profiles follow by themselves while both apps are open on this Wi-Fi.")
                }
            } else {
                Section {
                    if target.name == nil {
                        TextField("Address, like 192.168.1.20", text: $address)
                            .keyboardType(.numbersAndPunctuation)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                    TextField("6-digit code", text: $code)
                        .keyboardType(.numberPad)
                        .textContentType(.oneTimeCode)
                        .focused($codeFocused)
                        .onChange(of: code) { _, v in
                            let digits = String(v.filter(\.isNumber).prefix(6))
                            if digits != v { code = digits }
                        }
                    Button("Connect") { Task { await connect() } }
                        .disabled(busy != nil || code.count != 6 || (target.name == nil && address.trimmingCharacters(in: .whitespaces).isEmpty))
                } footer: {
                    Text(target.name.map { "Enter the code shown on \($0)." } ?? "Enter the address and code shown on the other device.")
                }
            }
            if let busy {
                Section { HStack(spacing: 10) { ProgressView(); Text(busy) } }
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
            if let done {
                Section { Label(done, systemImage: "checkmark.circle.fill").foregroundStyle(.green) }
            }
        }
        .navigationTitle(target.name ?? "Another device")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
        }
        .onAppear {
            codeFocused = true
            #if DEBUG
            if let c = UserDefaults.standard.string(forKey: "demoCode") { code = c }
            #endif
        }
    }

    private func connect() async {
        problem = nil
        done = nil
        busy = "Connecting…"
        defer { busy = nil }
        do {
            var where_ = address
            if let endpoint = target.endpoint {
                guard let a = await DeviceFinder.address(of: endpoint) else {
                    throw SyncError("Couldn't reach \(target.name ?? "the other device"). Check that both are on the same Wi-Fi.")
                }
                where_ = a
            }
            let c = try await SyncClient.connect(where_, code: code)
            busy = "Reading what \(c.device) has…"
            theirs = try await SyncClient.fetch(c)
            connection = c
        } catch let e as URLError {
            problem = e.code == .timedOut || e.code == .cannotConnectToHost || e.code == .cannotFindHost
                ? "Couldn't reach the other device. Check the address, that sharing is still on there, and that both are on the same Wi-Fi."
                : e.localizedDescription
        } catch {
            problem = error.localizedDescription
        }
    }

    private func link(_ c: SyncClient.Connection) async {
        problem = nil
        done = nil
        busy = "Linking…"
        defer { busy = nil }
        do {
            let (key, id) = try await SyncClient.link(c, id: AutoSync.shared.deviceId, name: UIDevice.current.name)
            AutoSync.shared.link(key: key, peer: id, name: c.device)
            done = "Linked with \(c.device). Keep The Player open on both for a moment."
        } catch {
            problem = error.localizedDescription + " If it has been a few minutes, close this and connect again."
        }
    }

    private func send(_ c: SyncClient.Connection) async {
        problem = nil
        done = nil
        busy = "Sending…"
        defer { busy = nil }
        do {
            done = try await SyncClient.send(c, library.exportBundle(device: UIDevice.current.name))
        } catch {
            problem = error.localizedDescription + " If it has been a few minutes, close this and connect again."
        }
    }
}

/// Finds devices sharing on this Wi-Fi (Android announces "_theplayer._tcp" while sharing is on).
@Observable
@MainActor
final class DeviceFinder {
    struct Found: Identifiable, Hashable {
        let name: String
        let endpoint: NWEndpoint?
        var id: String { name }
    }

    private(set) var found: [Found] = []
    /// Words for why nothing can be found, when the phone says.
    private(set) var problem: String?
    @ObservationIgnored private var browser: NWBrowser?

    func start() {
        #if DEBUG
        if DemoData.on {
            found = [Found(name: "Living room TV", endpoint: nil), Found(name: "Pixel 8", endpoint: nil)]
            return
        }
        #endif
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjour(type: "_theplayer._tcp", domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            let list = results.compactMap { r -> Found? in
                if case let .service(name, _, _, _) = r.endpoint { return Found(name: name, endpoint: r.endpoint) }
                return nil
            }.sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
            Task { @MainActor in self?.found = list }
        }
        b.stateUpdateHandler = { [weak self] state in
            var words: String?
            switch state {
            case .waiting, .failed:
                words = "The Player can't look on this Wi-Fi. Allow Local Network for The Player in the \(Device.word)'s Settings, or type the address."
            default:
                break
            }
            Task { @MainActor in self?.problem = words }
        }
        b.start(queue: .main)
        browser = b
    }

    func stop() {
        browser?.cancel()
        browser = nil
    }

    /// "192.168.1.20:8765" for a found device, or nil when it can't be reached.
    nonisolated static func address(of endpoint: NWEndpoint) async -> String? {
        await withCheckedContinuation { (cont: CheckedContinuation<String?, Never>) in
            let params = NWParameters.tcp
            if let ip = params.defaultProtocolStack.internetProtocol as? NWProtocolIP.Options { ip.version = .v4 }
            let conn = NWConnection(to: endpoint, using: params)
            let once = Once()
            conn.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    var out: String?
                    if case let .hostPort(host, port)? = conn.currentPath?.remoteEndpoint {
                        out = hostText(host) + ":\(port.rawValue)"
                    }
                    conn.cancel()
                    once.run { cont.resume(returning: out) }
                case .failed, .cancelled:
                    once.run { cont.resume(returning: nil) }
                default:
                    break
                }
            }
            conn.start(queue: .global())
            DispatchQueue.global().asyncAfter(deadline: .now() + 8) {
                conn.cancel()
                once.run { cont.resume(returning: nil) }
            }
        }
    }

    nonisolated static func hostText(_ host: NWEndpoint.Host) -> String {
        switch host {
        case .ipv4(let a): return "\(a)".split(separator: "%").first.map(String.init) ?? "\(a)"
        case .ipv6(let a): return "[\("\(a)".split(separator: "%").first.map(String.init) ?? "\(a)")]"
        case .name(let n, _): return n
        @unknown default: return "\(host)"
        }
    }
}

/// Runs its block once, whichever answer comes first.
private final class Once: @unchecked Sendable {
    private let lock = NSLock()
    private var done = false

    func run(_ block: () -> Void) {
        lock.lock()
        let first = !done
        done = true
        lock.unlock()
        if first { block() }
    }
}
