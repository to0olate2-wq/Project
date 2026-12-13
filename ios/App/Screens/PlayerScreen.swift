import AVKit
import PlayerCore
import SwiftUI

/// Full-screen playback. Apple's player (picture in picture, AirPlay, its own controls) for what it can open;
/// VLC for the rest (.ts links, .mkv films, rtmp/udp), and also when Apple's player gives up on a link.
/// Live channels switch up and down within their group, or from the channel list.
struct PlayerScreen: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(Library.self) private var library
    @State private var current: Channel
    /// [current] as the player opens it (a MAC portal's link is asked for first).
    @State private var resolved: Channel?
    @State private var problem: String?
    @State private var useVLC: Bool
    @State private var showList = false
    @State private var sleep = SleepTimer()

    init(channel: Channel) {
        _current = State(initialValue: channel)
        _resolved = State(initialValue: Portal.parseLink(channel.url) == nil ? channel : nil)
        _useVLC = State(initialValue: Sources.vlcAvailable && Sources.prefersVLC(channel))
    }

    /// The channels to switch through: the live channel's group.
    private var siblings: [Channel] {
        guard current.kind == .live else { return [] }
        return library.items(.live).filter { $0.group == current.group }
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let resolved {
                Group {
                    if useVLC {
                        vlc(resolved)
                    } else {
                        system(resolved)
                    }
                }
                .id(current.id + (useVLC ? "~vlc" : ""))
            } else {
                VStack(spacing: 12) {
                    if let problem {
                        Image(systemName: "exclamationmark.triangle").font(.largeTitle)
                        Text(problem).multilineTextAlignment(.center)
                    } else {
                        ProgressView().controlSize(.large).tint(.white)
                        Text("Asking the portal for the stream…").foregroundStyle(.secondary)
                    }
                }
                .foregroundStyle(.white)
                .padding(30)
                closeButton.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
            if current.kind == .live && siblings.count > 1 { zapper }
        }
        .statusBarHidden()
        .onAppear { library.started(current) }
        .task(id: current.id) { await resolve() }
        .sheet(isPresented: $showList) {
            PlayerChannelList(channels: siblings, current: current) { switchTo($0) }
                .presentationDetents([.medium, .large])
        }
        .onChange(of: sleep.fired) { _, fired in if fired { dismiss() } }
    }

    private func switchTo(_ ch: Channel) {
        guard ch.id != current.id else { return }
        current = ch
        problem = nil
        if Portal.parseLink(ch.url) == nil {
            resolved = ch
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(ch)
        } else {
            resolved = nil
        }
        library.started(ch)
    }

    private func resolve() async {
        guard resolved == nil else { return }
        do {
            let r = try await library.playable(current)
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(r)
            resolved = r
        } catch {
            problem = error.localizedDescription
        }
    }

    private var closeButton: some View {
        Button {
            dismiss()
        } label: {
            Image(systemName: "xmark")
                .font(.headline)
                .padding(12)
                .background(.ultraThinMaterial, in: Circle())
        }
        .accessibilityLabel("Close")
        .padding()
    }

    private func step(_ by: Int) {
        let list = siblings
        guard let i = list.firstIndex(where: { $0.id == current.id }), !list.isEmpty else { return }
        switchTo(list[(i + by + list.count) % list.count])
    }

    /// Up, list and down, on the right edge.
    private var zapper: some View {
        HStack {
            Spacer()
            VStack(spacing: 18) {
                Button { step(-1) } label: { Image(systemName: "chevron.up") }
                    .accessibilityLabel("Previous channel")
                Button { showList = true } label: { Image(systemName: "list.bullet") }
                    .accessibilityLabel("Channels")
                Menu {
                    SleepMenu(sleep: sleep)
                } label: {
                    Image(systemName: sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill")
                }
                .accessibilityLabel("Sleep timer")
                Button { step(1) } label: { Image(systemName: "chevron.down") }
                    .accessibilityLabel("Next channel")
            }
            .font(.title3)
            .foregroundStyle(.white)
            .padding(.vertical, 16)
            .padding(.horizontal, 12)
            .background(.ultraThinMaterial, in: Capsule())
            .padding(.trailing, 12)
        }
    }

    private func stopped(_ pos: Int64, _ dur: Int64, _ ended: Bool) {
        library.stopped(current, at: pos, of: dur, ended: ended)
    }

    @ViewBuilder private func vlc(_ ch: Channel) -> some View {
        #if canImport(MobileVLCKit)
        VLCPlayerView(channel: ch, title: title, startAt: library.resumeAt(current),
                      stopped: stopped) { dismiss() }
        #else
        EmptyView()
        #endif
    }

    private var title: String {
        if current.kind == .live, let now = library.nowPlaying(current) { return "\(current.name) · \(now.title)" }
        return current.name
    }

    private func system(_ ch: Channel) -> some View {
        ZStack(alignment: .topLeading) {
            SystemPlayer(channel: ch, title: current.name, subtitle: library.nowPlaying(current)?.title,
                         startAt: library.resumeAt(current), stopped: stopped) {
                if Sources.vlcAvailable { useVLC = true }
            }
            .ignoresSafeArea()
            closeButton
        }
    }
}

/// The live channels of the group, with what's on, to jump to one.
struct PlayerChannelList: View {
    let channels: [Channel]
    let current: Channel
    let pick: (Channel) -> Void
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollViewReader { reader in
                List(channels) { ch in
                    Button {
                        pick(ch)
                        dismiss()
                    } label: {
                        HStack(spacing: 12) {
                            Logo(url: ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo, name: ch.name)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(ch.name).lineLimit(1)
                                if let now = library.nowPlaying(ch) {
                                    Text(now.title).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                                }
                            }
                            Spacer()
                            if ch.id == current.id {
                                Image(systemName: "speaker.wave.2.fill").foregroundStyle(Theme.accent)
                                    .accessibilityLabel("Playing")
                            }
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .id(ch.id)
                }
                .listStyle(.plain)
                .onAppear { reader.scrollTo(current.id, anchor: .center) }
            }
            .navigationTitle(current.group)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

/// Stops playback after a while, for falling asleep to the TV.
@Observable
@MainActor
final class SleepTimer {
    private(set) var endsAt: Date?
    private(set) var fired = false
    @ObservationIgnored private var task: Task<Void, Never>?

    func set(minutes: Int?) {
        task?.cancel()
        guard let minutes else { endsAt = nil; return }
        let end = Date().addingTimeInterval(Double(minutes) * 60)
        endsAt = end
        task = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(minutes) * 60 * 1_000_000_000)
            guard !Task.isCancelled else { return }
            self?.fired = true
        }
    }
}

struct SleepMenu: View {
    let sleep: SleepTimer

    private func label(_ m: Int) -> String {
        switch m {
        case ..<60: "\(m) minutes"
        case 60: "1 hour"
        case 90: "1 hour 30 minutes"
        default: "\(m / 60) hours"
        }
    }

    var body: some View {
        if let end = sleep.endsAt {
            Text("Stops at \(end.formatted(date: .omitted, time: .shortened))")
            Button("Turn off the sleep timer", role: .destructive) { sleep.set(minutes: nil) }
        }
        ForEach([15, 30, 45, 60, 90, 120], id: \.self) { m in
            Button(label(m)) {
                sleep.set(minutes: m)
            }
        }
    }
}

struct SystemPlayer: UIViewControllerRepresentable {
    let channel: Channel
    let title: String
    let subtitle: String?
    /// Where to start, in ms (a film stopped part-way).
    var startAt: Int64 = 0
    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    /// Called once if Apple's player can't open the link.
    var failed: () -> Void = {}

    final class Coordinator {
        var watch: NSKeyValueObservation?
        var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
        var ended = false
        var endWatch: NSObjectProtocol?
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        vc.updatesNowPlayingInfoCenter = true
        let item = AVPlayerItem(asset: Sources.asset(for: channel))
        var meta: [AVMetadataItem] = [Sources.metadata(.commonIdentifierTitle, title)]
        if let subtitle { meta.append(Sources.metadata(.iTunesMetadataTrackSubTitle, subtitle)) }
        item.externalMetadata = meta
        let failed = self.failed
        context.coordinator.watch = item.observe(\.status) { item, _ in
            if item.status == .failed {
                DispatchQueue.main.async { failed() }
            }
        }
        let player = AVPlayer(playerItem: item)
        player.allowsExternalPlayback = true
        vc.player = player
        let c = context.coordinator
        c.stopped = stopped
        c.endWatch = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { _ in
            c.ended = true
        }
        if startAt > 0 {
            player.seek(to: CMTime(value: startAt, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .positiveInfinity)
        }
        player.play()
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: Coordinator) {
        coordinator.watch = nil
        if let o = coordinator.endWatch { NotificationCenter.default.removeObserver(o) }
        if let p = vc.player, let item = p.currentItem {
            let pos = p.currentTime().seconds
            let dur = item.duration.seconds
            if pos.isFinite, dur.isFinite, dur > 0 {
                coordinator.stopped(Int64(pos * 1000), Int64(dur * 1000), coordinator.ended)
            }
        }
        vc.player?.pause()
        vc.player = nil
    }
}

enum Sources {
    #if canImport(MobileVLCKit)
    static let vlcAvailable = true
    #else
    static let vlcAvailable = false
    #endif

    /// Links Apple's player can't open go straight to VLC: raw MPEG-TS, Matroska and the like, stream
    /// protocols other than http, and provider links with no file ending (nearly always MPEG-TS).
    static func prefersVLC(_ ch: Channel) -> Bool {
        let raw = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: raw), let scheme = u.scheme?.lowercased() else { return true }
        if scheme != "http" && scheme != "https" { return scheme != "file" }
        let ext = u.pathExtension.lowercased()
        if ch.kind == .live, ext == "ts", u.path.contains("/live/") { return false } // asked for as .m3u8
        if ["m3u8", "m3u", "mp4", "m4v", "mov", "mp3", "aac", "m4a", "wav"].contains(ext) { return false }
        return true
    }

    /// What Apple's player is asked to open. Xtream live channels are asked for as HLS (".m3u8"), which
    /// Apple's player reads; the ".ts" form Android uses needs the second player (coming with VLC).
    static func url(for ch: Channel) -> URL? {
        var s = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        if ch.kind == .live, s.hasSuffix(".ts"), s.contains("/live/") {
            s = String(s.dropLast(3)) + ".m3u8"
        }
        return URL(string: s)
    }

    static func asset(for ch: Channel) -> AVURLAsset {
        var headers: [String: String] = [:]
        if !ch.referrer.isEmpty { headers["Referer"] = ch.referrer }
        var options: [String: Any] = [
            AVURLAssetHTTPUserAgentKey: ch.userAgent.isEmpty ? defaultUserAgent : ch.userAgent,
        ]
        if !headers.isEmpty { options["AVURLAssetHTTPHeaderFieldsKey"] = headers }
        return AVURLAsset(url: url(for: ch) ?? URL(string: "about:blank")!, options: options)
    }

    static func metadata(_ id: AVMetadataIdentifier, _ value: String) -> AVMetadataItem {
        let m = AVMutableMetadataItem()
        m.identifier = id
        m.value = value as NSString
        m.extendedLanguageTag = "und"
        return m.copy() as! AVMetadataItem
    }
}
