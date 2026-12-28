import AVKit
import PlayerCore
import SwiftUI
#if canImport(MobileVLCKit)
import MobileVLCKit
#endif

/// Two to four live channels at once. Only the one being heard makes a sound, and it has a white frame.
/// Tap a picture to hear it, double-tap it to watch it alone. Turned sideways the pictures sit side by
/// side (three or four in a grid); held upright they stack.
struct MultiView: View {
    static let maxScreens = 4
    @Binding var channels: [Channel]
    /// The parts of the screen the camera and the home bar need.
    var safe = EdgeInsets()
    /// Back to one screen, with the channel to keep watching.
    let end: (Channel) -> Void
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var heard = 0
    @State private var picking: Picking?
    @State private var hint = true

    enum Picking: Identifiable {
        case add, change(Int)
        var id: String {
            switch self {
            case .add: return "add"
            case let .change(i): return "change\(i)"
            }
        }
    }

    var body: some View {
        GeometryReader { geo in
            // Held upright the pictures stand clear of the clock and of the buttons under them.
            let up = geo.size.height > geo.size.width
            let above = up ? safe.top : 0, below = up ? max(safe.bottom, 12) + 62 : 0
            let rects = Self.layout(count: channels.count, in: CGSize(width: geo.size.width, height: geo.size.height - above - below))
            ZStack(alignment: .topLeading) {
                Color.black
                ForEach(Array(channels.enumerated()), id: \.element.id) { i, ch in
                    if i < rects.count {
                        pane(i, ch)
                            .frame(width: rects[i].width, height: rects[i].height)
                            .offset(x: rects[i].minX, y: rects[i].minY + above)
                    }
                }
            }
        }
        .ignoresSafeArea()
        .overlay(alignment: .bottom) { bar }
        .overlay(alignment: .topLeading) {
            Button { dismiss() } label: {
                Image(systemName: "xmark")
                    .font(.headline)
                    .foregroundStyle(.white)
                    .padding(12)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .accessibilityLabel("Close")
            .padding(.top, max(safe.top, 12)).padding(.leading, max(safe.leading, 14))
        }
        .overlay(alignment: .top) {
            if hint {
                Text(channels.count < Self.maxScreens
                     ? "Tap a picture to hear it. Double-tap to watch it alone."
                     : "Tap a picture to hear it. Double-tap to watch it alone. Four is the most.")
                    .font(.footnote.weight(.medium))
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 9)
                    .background(.ultraThinMaterial, in: Capsule())
                    .padding(.top, max(safe.top, 12)).padding(.horizontal, 74)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
        }
        .task {
            try? await Task.sleep(for: .seconds(5))
            withAnimation { hint = false }
        }
        .sheet(item: $picking) { p in
            MultiPicker(startGroup: group(for: p), taken: Set(channels.map(\.id))) { ch in pick(ch, for: p) }
                .presentationDetents([.medium, .large])
        }
        .onChange(of: channels.count) { _, n in if heard >= n { heard = 0 } }
    }

    private func group(for p: Picking) -> String {
        switch p {
        case .add: return channels[safe: heard]?.group ?? ""
        case let .change(i): return channels[safe: i]?.group ?? ""
        }
    }

    private func pick(_ ch: Channel, for p: Picking) {
        switch p {
        case .add:
            guard channels.count < Self.maxScreens else { return }
            channels.append(ch)
            heard = channels.count - 1
        case let .change(i):
            guard channels.indices.contains(i) else { return }
            channels[i] = ch
        }
        library.started(ch)
    }

    private func pane(_ i: Int, _ ch: Channel) -> some View {
        ZStack(alignment: .bottomLeading) {
            PanePlayer(channel: ch, muted: i != heard)
            label(ch, heard: i == heard).padding(8)
        }
        .overlay {
            if i == heard && channels.count > 1 {
                RoundedRectangle(cornerRadius: 4).strokeBorder(.white, lineWidth: 3)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture(count: 2) { end(ch) }
        .onTapGesture { heard = i }
        .contextMenu {
            Button { heard = i } label: { Label("Hear this one", systemImage: "speaker.wave.2") }
            Button { picking = .change(i) } label: { Label("Change channel", systemImage: "list.bullet") }
            Button { end(ch) } label: { Label("Watch it alone", systemImage: "arrow.up.left.and.arrow.down.right") }
            if channels.count > 1 {
                Button(role: .destructive) { remove(i) } label: { Label("Close this picture", systemImage: "xmark") }
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(ch.name + (i == heard ? ", heard" : ""))
        .accessibilityAction(named: "Hear this one") { heard = i }
        .accessibilityAction(named: "Watch it alone") { end(ch) }
    }

    private func remove(_ i: Int) {
        guard channels.count > 1, channels.indices.contains(i) else { return }
        if channels.count == 2 {
            end(channels[1 - i])
            return
        }
        channels.remove(at: i)
        if heard == i { heard = 0 } else if heard > i { heard -= 1 }
    }

    private func label(_ ch: Channel, heard isHeard: Bool) -> some View {
        HStack(spacing: 6) {
            if isHeard { Image(systemName: "speaker.wave.2.fill").font(.caption) }
            Text(library.nowPlaying(ch).map { "\(ch.name) · \($0.title)" } ?? ch.name)
                .font(.caption.weight(.medium))
                .lineLimit(1)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 10).padding(.vertical, 6)
        .background(Color.black.opacity(0.7), in: RoundedRectangle(cornerRadius: 8))
        .opacity(isHeard ? 1 : 0.75)
    }

    private var bar: some View {
        HStack(spacing: 10) {
            pill("Channels", "list.bullet") { picking = .change(heard) }
            if channels.count < Self.maxScreens {
                pill("Add", "plus.rectangle.on.rectangle") { picking = .add }
            }
            if channels.count > 1 {
                let kept = MultiSets.shared.has(channels)
                pill(kept ? "Saved" : "Save", kept ? "bookmark.fill" : "bookmark") { MultiSets.shared.toggle(channels) }
            }
            pill("One screen", "xmark") { end(channels[safe: heard] ?? channels[0]) }
        }
        .padding(.bottom, max(safe.bottom, 12))
        .padding(.horizontal, 12)
    }

    private func pill(_ title: String, _ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 18, weight: .semibold)).frame(height: 22)
                Text(title).font(.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
            }
            .foregroundStyle(.white)
            .frame(maxWidth: 86).frame(height: 54)
            .background(.black.opacity(0.62), in: RoundedRectangle(cornerRadius: 15, style: .continuous))
        }
    }

    /// Where each picture goes: 16:9, as big as fits. Sideways two sit side by side and three or four make
    /// a 2×2 grid; upright they stack (four as a 2×2 grid when there's no room to stack them).
    static func layout(count n: Int, in size: CGSize) -> [CGRect] {
        guard n > 0, size.width > 0, size.height > 0 else { return [] }
        let gap: CGFloat = 4
        let dims: (Int, Int)
        if size.width > size.height {
            dims = n == 1 ? (1, 1) : n == 2 ? (2, 1) : (2, 2)
        } else {
            let stackedHeight = size.width * 9 / 16 * CGFloat(n) + gap * CGFloat(n - 1)
            dims = n == 4 && stackedHeight > size.height ? (2, 2) : (1, n)
        }
        let (cols, rows) = dims
        let cellW = (size.width - gap * CGFloat(cols - 1)) / CGFloat(cols)
        let cellH = (size.height - gap * CGFloat(rows - 1)) / CGFloat(rows)
        var w = cellW
        var h = w * 9 / 16
        if h > cellH {
            h = cellH
            w = h * 16 / 9
        }
        let totalW = w * CGFloat(cols) + gap * CGFloat(cols - 1)
        let totalH = h * CGFloat(rows) + gap * CGFloat(rows - 1)
        let x0 = (size.width - totalW) / 2
        let y0 = (size.height - totalH) / 2
        var out: [CGRect] = []
        for i in 0 ..< n {
            let r = i / cols
            // An odd last row (three in a 2×2 grid) sits in the middle.
            var x = x0 + CGFloat(i % cols) * (w + gap)
            if r == rows - 1, n % cols != 0, cols > 1 { x = (size.width - w) / 2 }
            out.append(CGRect(x: x, y: y0 + CGFloat(r) * (h + gap), width: w, height: h))
        }
        return out
    }
}

/// One picture: asks a MAC portal for its link first, then plays with Apple's player, or VLC for links
/// Apple's can't open (and when Apple's gives up).
struct PanePlayer: View {
    let channel: Channel
    let muted: Bool
    @Environment(Library.self) private var library
    @State private var ready: Channel?
    @State private var useVLC = false
    @State private var problem = false

    var body: some View {
        ZStack {
            Color.black
            if let ready {
                PaneVideo(channel: ready, muted: muted, vlc: useVLC) {
                    if Sources.vlcAvailable && !useVLC { useVLC = true } else { problem = true }
                }
                .id(ready.id + (useVLC ? "~vlc" : ""))
            }
            if problem {
                VStack(spacing: 5) {
                    Label("Can't play this channel", systemImage: "exclamationmark.triangle")
                    Text("Your subscription may allow one at a time.").font(.caption2).foregroundStyle(.white.opacity(0.7))
                }
                    .font(.footnote).multilineTextAlignment(.center).padding(.horizontal, 10)
                    .foregroundStyle(.white)
            } else if ready == nil {
                ProgressView().tint(.white)
            }
        }
        .clipped()
        .task(id: channel.id) {
            ready = nil
            problem = false
            do {
                let r = try await library.playable(channel)
                useVLC = Sources.vlcAvailable && Sources.prefersVLC(r)
                ready = r
            } catch {
                problem = true
            }
        }
    }
}

/// The picture itself, with no controls of its own.
struct PaneVideo: UIViewRepresentable {
    let channel: Channel
    let muted: Bool
    let vlc: Bool
    let failed: () -> Void

    final class AVSurface: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }

    @MainActor
    final class Coordinator: NSObject {
        var av: AVPlayer?
        var watch: NSKeyValueObservation?
        var failed: () -> Void = {}
        var muted = true
        #if canImport(MobileVLCKit)
        var vlc: VLCMediaPlayer?
        #endif

        func setMuted(_ m: Bool) {
            muted = m
            av?.isMuted = m
            #if canImport(MobileVLCKit)
            vlc?.audio?.volume = m ? 0 : 100
            #endif
        }

        func stop() {
            watch = nil
            av?.pause()
            av?.replaceCurrentItem(with: nil)
            av = nil
            #if canImport(MobileVLCKit)
            vlc?.delegate = nil
            vlc?.stop()
            vlc?.drawable = nil
            vlc = nil
            #endif
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> UIView {
        let c = context.coordinator
        c.failed = failed
        c.muted = muted
        #if canImport(MobileVLCKit)
        if vlc, let url = URL(string: channel.url.trimmingCharacters(in: .whitespacesAndNewlines)) {
            let v = UIView()
            v.backgroundColor = .black
            let media = VLCMedia(url: url)
            media.addOption(":http-user-agent=\(channel.userAgent.isEmpty ? defaultUserAgent : channel.userAgent)")
            if !channel.referrer.isEmpty { media.addOption(":http-referrer=\(channel.referrer)") }
            media.addOption(":network-caching=\(Prefs.shared.settings.bigBuffer ? 8000 : 3000)")
            let p = VLCMediaPlayer()
            p.media = media
            p.drawable = v
            p.delegate = c
            c.vlc = p
            p.play()
            c.setMuted(muted)
            return v
        }
        #endif
        let v = AVSurface()
        v.backgroundColor = .black
        let item = AVPlayerItem(asset: Sources.asset(for: channel))
        item.preferredForwardBufferDuration = Prefs.shared.settings.bigBuffer ? 8 : 0
        let p = AVPlayer(playerItem: item)
        p.isMuted = muted
        // A grid of pictures shouldn't take over the lock screen.
        p.allowsExternalPlayback = false
        c.watch = item.observe(\.status) { [weak c] it, _ in
            if it.status == .failed { Task { @MainActor in c?.failed() } }
        }
        v.playerLayer.player = p
        v.playerLayer.videoGravity = .resizeAspect
        c.av = p
        p.play()
        return v
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        context.coordinator.failed = failed
        if context.coordinator.muted != muted { context.coordinator.setMuted(muted) }
    }

    static func dismantleUIView(_ uiView: UIView, coordinator: Coordinator) {
        coordinator.stop()
    }
}

#if canImport(MobileVLCKit)
extension PaneVideo.Coordinator: VLCMediaPlayerDelegate {
    nonisolated func mediaPlayerStateChanged(_ aNotification: Notification) {
        Task { @MainActor in
            guard let p = self.vlc else { return }
            // VLC sets its own volume as it starts; the silent ones are put back to silent.
            if p.isPlaying { self.setMuted(self.muted) }
            if p.state == .error { self.failed() }
        }
    }
}
#endif

/// Picks a live channel for a picture: the group first, and a search over every live channel.
struct MultiPicker: View {
    let startGroup: String
    let taken: Set<String>
    /// Opens channels saved together, where that makes sense (when the first two are being picked).
    var saved: (([Channel]) -> Void)?
    let pick: (Channel) -> Void
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    @State private var found: [Channel] = []

    private var shown: [Channel] {
        query.isBlank ? library.items(.live).filter { $0.group == startGroup && !$0.isSeparator } : found
    }

    var body: some View {
        NavigationStack {
            List {
                if let saved, query.isEmpty {
                    let sets = MultiSets.shared.sets(library)
                    if !sets.isEmpty {
                        Section("Saved together") {
                            ForEach(sets, id: \.id) { set in
                                Button {
                                    saved(set.channels)
                                    dismiss()
                                } label: {
                                    Label(set.channels.map(\.name).joined(separator: " + "), systemImage: "rectangle.split.2x2")
                                        .lineLimit(2)
                                        .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .swipeActions {
                                    Button("Remove", role: .destructive) { MultiSets.shared.toggle(set.channels) }
                                }
                            }
                        }
                    }
                }
                ForEach(shown) { ch in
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
                        if taken.contains(ch.id) {
                            Image(systemName: "checkmark").foregroundStyle(Theme.accent).accessibilityLabel("On screen")
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(taken.contains(ch.id))
                }
            }
            .listStyle(.plain)
            .overlay {
                if shown.isEmpty {
                    ContentUnavailableView(query.isEmpty ? "No channels here" : "No channel called “\(query)”",
                                           systemImage: "tv")
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search all live channels")
            .navigationTitle(query.isEmpty && !startGroup.isEmpty ? startGroup : "Live channels")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .task(id: query) {
                guard !query.isBlank else { return }
                let got = await library.find(.live, query, limit: 300).filter { !$0.isSeparator }
                if !Task.isCancelled { found = got }
            }
        }
    }
}

/// Channels watched together that were saved, to open them again in one tap. Kept on this iPhone, for each playlist.
@Observable
@MainActor
final class MultiSets {
    static let shared = MultiSets()
    private static let key = "multiSets"

    /// Channel ids, one line for each set, by playlist.
    private var all: [String: [[String]]]

    private init() {
        all = UserDefaults.standard.dictionary(forKey: Self.key) as? [String: [[String]]] ?? [:]
    }

    private var playlist: String { Library.shared.currentId ?? "" }

    func has(_ channels: [Channel]) -> Bool {
        (all[playlist] ?? []).contains { Set($0) == Set(channels.map(\.id)) }
    }

    func toggle(_ channels: [Channel]) {
        let ids = channels.map(\.id)
        var mine = all[playlist] ?? []
        if has(channels) { mine.removeAll { Set($0) == Set(ids) } } else { mine.insert(ids, at: 0) }
        all[playlist] = Array(mine.prefix(12))
        UserDefaults.standard.set(all, forKey: Self.key)
    }

    /// The sets whose channels are still in the playlist (and shown).
    func sets(_ library: Library) -> [(id: String, channels: [Channel])] {
        (all[playlist] ?? []).compactMap { ids in
            let found = ids.compactMap { library.channel(id: $0) }.filter { library.isShown($0) }
            return found.count == ids.count && found.count > 1 ? (ids.joined(separator: "|"), found) : nil
        }
    }
}

extension Array {
    subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil }
}
