import SwiftUI
import UIKit
import VisionKit

/// This iPhone as the remote of The Player on an Android TV (its phone remote, Android 8.x and later):
/// the TV shows a QR code and a 6-digit code in Settings → Devices & backup → Phone remote; once paired,
/// the arrows, OK, Back, play and pause, channel up and down, and search typed here work on the TV.
/// Everything stays on the home Wi-Fi (http://<tv>:8766); the pairing's token is kept in the Keychain.
@MainActor
@Observable
final class TVRemoteLink {
    static let shared = TVRemoteLink()

    struct State: Equatable {
        var device = ""
        var playlist = ""
        var playing = ""
        var sub = ""
    }

    private(set) var address = UserDefaults.standard.string(forKey: "tvRemoteAddress") ?? ""
    private(set) var state = State()
    var problem: String?
    var paired: Bool { !address.isEmpty && !Keychain.get("tvRemoteToken").isEmpty }

    static let port = 8766

    /// "192.168.1.20", "192.168.1.20:8766" or the QR code's "http://192.168.1.20:8766/?pair=123456".
    static func parse(_ text: String) -> (address: String, code: String?) {
        var t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        var code: String?
        if let r = t.range(of: "pair=") {
            code = String(t[r.upperBound...].prefix { $0.isNumber })
            t = String(t[..<r.lowerBound])
        }
        if t.lowercased().hasPrefix("http://") { t = String(t.dropFirst(7)) }
        t = t.trimmingCharacters(in: CharacterSet(charactersIn: "/?& "))
        if !t.isEmpty && !t.contains(":") { t += ":\(port)" }
        return (t, code)
    }

    func pair(address raw: String, code: String) async -> Bool {
        let a = Self.parse(raw).address
        let digits = code.filter(\.isNumber)
        guard !a.isEmpty, digits.count == 6 else {
            problem = "Type the TV's address and the 6-digit code it shows."
            return false
        }
        do {
            let j = try await call(a, "/api/pair", body: ["code": digits], token: nil)
            guard let token = j["token"] as? String, !token.isEmpty else { throw Fail.message("The TV didn't answer as expected.") }
            Keychain.set("tvRemoteToken", token)
            UserDefaults.standard.set(a, forKey: "tvRemoteAddress")
            address = a
            problem = nil
            await refresh()
            return true
        } catch {
            problem = Self.say(error)
            return false
        }
    }

    func forget() {
        Keychain.set("tvRemoteToken", "")
        UserDefaults.standard.removeObject(forKey: "tvRemoteAddress")
        address = ""
        state = State()
    }

    func refresh() async {
        guard paired else { return }
        do {
            let j = try await call(address, "/api/state", body: nil, token: Keychain.get("tvRemoteToken"))
            state = State(device: j["device"] as? String ?? "", playlist: j["playlist"] as? String ?? "",
                          playing: j["playing"] as? String ?? "", sub: j["sub"] as? String ?? "")
            problem = nil
        } catch {
            note(error)
        }
    }

    func key(_ k: String) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        send("/api/key", ["key": k])
    }

    func home() { send("/api/home", [:]) }

    func search(_ text: String) { send("/api/text", ["text": String(text.prefix(80))]) }

    private func send(_ path: String, _ body: [String: String]) {
        guard paired else { return }
        let a = address, token = Keychain.get("tvRemoteToken")
        Task {
            do {
                _ = try await call(a, path, body: body, token: token)
                if problem != nil { problem = nil }
            } catch {
                note(error)
            }
        }
    }

    private func note(_ error: Error) {
        if case Fail.status(403, _) = error {
            // The TV no longer knows this phone (unpaired there): pair again.
            forget()
            problem = "The TV asks to pair this \(Device.word) again."
        } else {
            problem = Self.say(error)
        }
    }

    enum Fail: Error {
        case status(Int, String)
        case message(String)
    }

    static func say(_ error: Error) -> String {
        switch error {
        case Fail.status(_, let m): return m.isEmpty ? "The TV said no." : m
        case Fail.message(let m): return m
        default:
            return "Can't reach the TV. Check that The Player is open on it and both are on the same Wi-Fi."
        }
    }

    private func call(_ address: String, _ path: String, body: [String: String]?, token: String?) async throws -> [String: Any] {
        guard let url = URL(string: "http://\(address)\(path)") else { throw Fail.message("That address doesn't look right.") }
        var req = URLRequest(url: url, timeoutInterval: 6)
        if let body {
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        if let token { req.setValue(token, forHTTPHeaderField: "X-Remote") }
        // The TV's phone list names this as "iPhone · The Player".
        req.setValue("The Player (iPhone)", forHTTPHeaderField: "User-Agent")
        let (data, resp) = try await URLSession.shared.data(for: req)
        let j = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else { throw Fail.status(code, j["error"] as? String ?? "") }
        return j
    }
}

struct TVRemoteView: View {
    @State private var link = TVRemoteLink.shared

    var body: some View {
        Group {
            if link.paired { TVRemotePad(link: link) } else { TVRemotePairing(link: link) }
        }
        .navigationTitle("TV Remote")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct TVRemotePairing: View {
    let link: TVRemoteLink
    @State private var address = ""
    @State private var code = ""
    @State private var scanning = false
    @State private var busy = false

    var body: some View {
        Form {
            Section {
                Label("On the TV, open The Player, then Settings → Devices & backup → Phone remote.", systemImage: "tv")
                Label("Scan its QR code, or type the address and the 6-digit code it shows.", systemImage: "qrcode")
            } footer: {
                Text("Works with The Player on an Android TV, on the same Wi-Fi. Nothing leaves your home network.")
            }
            if DataScannerViewController.isSupported {
                Section {
                    Button { scanning = true } label: { Label("Scan the TV's QR code", systemImage: "qrcode.viewfinder") }
                }
            }
            Section("Or type it") {
                TextField("Address, like 192.168.1.20", text: $address)
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("6-digit code", text: $code).keyboardType(.numberPad)
                Button {
                    Task { busy = true; _ = await link.pair(address: address, code: code); busy = false }
                } label: {
                    HStack { Text("Pair"); if busy { Spacer(); ProgressView() } }
                }
                .disabled(busy || address.isBlank || code.filter(\.isNumber).count != 6)
            }
            if let p = link.problem {
                Section { Label(p, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.orange) }
            }
        }
        .sheet(isPresented: $scanning) {
            QRScanner { text in
                scanning = false
                let found = TVRemoteLink.parse(text)
                address = found.address
                if let c = found.code {
                    code = c
                    Task { busy = true; _ = await link.pair(address: found.address, code: c); busy = false }
                }
            }
            .ignoresSafeArea()
        }
    }
}

private struct TVRemotePad: View {
    let link: TVRemoteLink
    @State private var text = ""
    @Environment(\.scenePhase) private var phase

    var body: some View {
        ScrollView {
            VStack(spacing: 22) {
                VStack(spacing: 4) {
                    Text(link.state.device.isEmpty ? "TV" : link.state.device).font(.headline)
                    if !link.state.playing.isEmpty {
                        Text(link.state.playing).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    } else if !link.state.playlist.isEmpty {
                        Text(link.state.playlist).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                .padding(.top, 8)
                if let p = link.problem {
                    Label(p, systemImage: "wifi.exclamationmark").font(.footnote).foregroundStyle(.orange)
                        .multilineTextAlignment(.center).padding(.horizontal)
                }
                pad
                HStack(spacing: 14) {
                    round("arrow.uturn.backward", "Back") { link.key("back") }
                    round("house.fill", "Home") { link.home() }
                    round("playpause.fill", "Play or pause") { link.key("playpause") }
                    round("info.circle", "Info") { link.key("info") }
                }
                HStack(spacing: 14) {
                    VStack(spacing: 0) {
                        Button { link.key("chup") } label: { Image(systemName: "chevron.up").frame(width: 64, height: 52) }
                            .accessibilityLabel("Channel up")
                        Text("CH").font(.caption.weight(.bold)).foregroundStyle(.secondary)
                        Button { link.key("chdown") } label: { Image(systemName: "chevron.down").frame(width: 64, height: 52) }
                            .accessibilityLabel("Channel down")
                    }
                    .font(.title3.weight(.semibold))
                    .background(Color(.secondarySystemFill), in: Capsule())
                    round("arrow.left.arrow.right", "Last channel") { link.key("last") }
                }
                .buttonStyle(.plain)
                HStack {
                    TextField("Search on the TV", text: $text).submitLabel(.search)
                        .onSubmit { if !text.isBlank { link.search(text); text = "" } }
                    Button { if !text.isBlank { link.search(text); text = "" } } label: { Image(systemName: "magnifyingglass") }
                        .disabled(text.isBlank)
                }
                .padding(.horizontal, 16).frame(height: 48)
                .background(Color(.secondarySystemFill), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .padding(.horizontal, 20)
                Button("Forget this TV", role: .destructive) { link.forget() }.font(.footnote).padding(.top, 4)
            }
            .padding(.bottom, 30)
        }
        .task(id: phase) {
            while !Task.isCancelled && phase == .active {
                await link.refresh()
                try? await Task.sleep(for: .seconds(4))
            }
        }
    }

    private var pad: some View {
        ZStack {
            Circle().fill(Color(.secondarySystemFill)).frame(width: 250, height: 250)
            VStack(spacing: 0) {
                arrow("chevron.up", "Up", "up")
                HStack(spacing: 0) {
                    arrow("chevron.left", "Left", "left")
                    Button { link.key("ok") } label: {
                        Text("OK").font(.title3.weight(.bold)).frame(width: 96, height: 96)
                            .background(Color(.tertiarySystemFill), in: Circle())
                    }
                    .buttonStyle(.plain).accessibilityLabel("OK")
                    arrow("chevron.right", "Right", "right")
                }
                arrow("chevron.down", "Down", "down")
            }
        }
    }

    private func arrow(_ symbol: String, _ label: String, _ key: String) -> some View {
        Button { link.key(key) } label: {
            Image(systemName: symbol).font(.title2.weight(.semibold)).frame(width: 76, height: 76).contentShape(Rectangle())
        }
        .buttonStyle(.plain).accessibilityLabel(label)
    }

    private func round(_ symbol: String, _ label: String, _ tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            Image(systemName: symbol).font(.title3).frame(width: 62, height: 62)
                .background(Color(.secondarySystemFill), in: Circle())
        }
        .buttonStyle(.plain).accessibilityLabel(label)
    }
}

/// The camera, reading one QR code.
private struct QRScanner: UIViewControllerRepresentable {
    let found: (String) -> Void

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let vc = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.qr])], qualityLevel: .fast,
                                           isHighlightingEnabled: true)
        vc.delegate = context.coordinator
        try? vc.startScanning()
        return vc
    }

    func updateUIViewController(_ vc: DataScannerViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(found: found) }

    final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let found: (String) -> Void
        private var done = false
        init(found: @escaping (String) -> Void) { self.found = found }

        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
            for item in addedItems {
                if case .barcode(let b) = item, let s = b.payloadStringValue, s.contains("pair="), !done {
                    done = true
                    dataScanner.stopScanning()
                    found(s)
                }
            }
        }
    }
}
