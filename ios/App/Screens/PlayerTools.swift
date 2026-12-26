import PlayerCore
import SwiftUI

/// What opens over the picture's foot without taking its place (Ahmed, Dec 27: the lists covered the match): one small
/// strip of choices, or a short menu. It goes by itself once something is chosen, or a few seconds after the last touch.
enum PlayerTool: String {
    case subtitles, sound, picture, speed, more, about
}

extension PlayerScreen {
    func use(_ t: PlayerTool) {
        withAnimation(.easeOut(duration: 0.18)) {
            tool = tool == t ? nil : t
            panel = nil
            chrome = true
        }
    }

    /// Something was chosen: gone a moment later, once its mark was seen.
    private func chosen() {
        let open = tool
        Task {
            try? await Task.sleep(for: .milliseconds(450))
            guard tool == open else { return }
            withAnimation(.easeOut(duration: 0.2)) { tool = nil }
        }
    }

    @ViewBuilder func toolView(_ t: PlayerTool, _ m: PlayerModel, tall: Bool) -> some View {
        switch t {
        case .more, .about:
            VStack(spacing: 0) {
                if t == .more { moreRows(m, tall: tall) } else { aboutRows(m) }
            }
            .padding(.vertical, 5)
            .frame(width: t == .more ? 256 : 290)
            .background(Self.toolColor, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .frame(maxWidth: .infinity, alignment: .trailing)
            .transition(.opacity)
        default:
            HStack(spacing: 6) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) { choices(t, m) }.padding(.vertical, 8).padding(.leading, 8)
                }
                .scrollBounceBehavior(.basedOnSize, axes: .horizontal)
                .fixedSize(horizontal: false, vertical: true)
                ends(t, m)
            }
            .padding(.trailing, 6)
            .frame(height: 52)
            .background(Self.toolColor, in: Capsule())
            .clipShape(Capsule())
            .frame(maxWidth: tall ? .infinity : (t == .picture ? 290 : 470))
            .frame(maxWidth: .infinity, alignment: .leading)
            .transition(.opacity)
        }
    }

    private static let toolColor = Color(red: 0.11, green: 0.11, blue: 0.125).opacity(0.94)

    private func chip(_ text: String, on: Bool, symbol: String? = nil, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            HStack(spacing: 6) {
                if let symbol { Image(systemName: symbol).font(.footnote.weight(.bold)) }
                Text(text).font(.subheadline.weight(.bold)).lineLimit(1)
            }
            .foregroundStyle(on ? .black : .white)
            .padding(.horizontal, 14)
            .frame(minWidth: 44, minHeight: 36)
            .background(on ? Color.white : Color.white.opacity(0.14), in: Capsule())
            .contentShape(Capsule())
        }
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    @ViewBuilder private func choices(_ t: PlayerTool, _ m: PlayerModel) -> some View {
        switch t {
        case .subtitles:
            chip("Off", on: !subtitlesOn(m)) {
                m.pickSubtitle(-1)
                subs.off()
                LiveCaptions.shared.stop()
                chosen()
            }
            ForEach(m.subtitleTracks) { s in
                chip(s.short, on: s.id == m.subtitleTrack && !subs.on) {
                    subs.off()
                    m.pickSubtitle(s.id)
                    chosen()
                }
            }
            if m.subtitleTracks.isEmpty {
                Text(current.kind == .live ? "This channel sends none" : "None in this file").font(.footnote).foregroundStyle(PlayerStyle.quiet).padding(.horizontal, 6)
            }
            if current.kind != .live { chip(subs.on ? subs.label : "Online", on: subs.on, symbol: "magnifyingglass") { findingSubs = true } }
        case .sound:
            ForEach(m.audioTracks) { s in
                chip(s.short, on: s.id == m.audioTrack) { m.pickAudio(s.id); chosen() }
            }
            if m.audioTracks.isEmpty { Text("The sound shows here once it starts").font(.footnote).foregroundStyle(PlayerStyle.quiet).padding(.horizontal, 6) }
        case .picture:
            ForEach([(0, "Fit"), (1, "Stretch"), (2, "Zoom")], id: \.0) { v, name in
                chip(name, on: Prefs.shared.settings.aspect == v) {
                    Prefs.shared.settings.aspect = v
                    m.fitPicture()
                    chosen()
                }
            }
        case .speed:
            ForEach([Float(0.75), 1, 1.25, 1.5, 2], id: \.self) { r in
                chip(r == 1 ? "Normal" : "\(r.formatted())×", on: abs(m.rate - r) < 0.01) { m.setRate(r); chosen() }
            }
        default: EmptyView()
        }
    }

    /// At the strip's right end: letters smaller and larger, or the sound earlier and later.
    @ViewBuilder private func ends(_ t: PlayerTool, _ m: PlayerModel) -> some View {
        switch t {
        case .subtitles:
            let size = Prefs.shared.settings.subSize
            letter(15, "Smaller letters", off: size <= 0) { Prefs.shared.settings.subSize = max(size - 1, 0) }
            letter(22, "Larger letters", off: size >= 3) { Prefs.shared.settings.subSize = min(size + 1, 3) }
            Button { withAnimation(.easeOut(duration: 0.2)) { tool = nil; panel = .subtitles } } label: {
                Image(systemName: "ellipsis").font(.system(size: 17, weight: .bold)).frame(width: 38, height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel("Timing and more")
        case .sound where m.canMove:
            let ms = m.audioDelayMs
            nudge("minus", "Sound half a second earlier") { m.moveAudio(-500) }
            Text(ms == 0 ? "In step" : String(format: "%+.1f s", Double(ms) / 1000)).font(.footnote.weight(.semibold)).monospacedDigit()
                .foregroundStyle(.white.opacity(0.85)).fixedSize()
            nudge("plus", "Sound half a second later") { m.moveAudio(500) }
        default: EmptyView()
        }
    }

    private func letter(_ size: CGFloat, _ label: String, off: Bool, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { Text("A").font(.system(size: size, weight: .heavy)).frame(width: 36, height: 44).contentShape(Rectangle()) }
            .disabled(off).opacity(off ? 0.35 : 1).accessibilityLabel(label)
    }

    private func nudge(_ symbol: String, _ label: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { Image(systemName: symbol).font(.system(size: 15, weight: .bold)).frame(width: 38, height: 44).contentShape(Rectangle()) }
            .accessibilityLabel(label)
    }

    // MARK: More

    @ViewBuilder private func moreRows(_ m: PlayerModel, tall: Bool) -> some View {
        if tall { toolRow("Picture", "aspectratio", value: ["Fit", "Stretch", "Zoom"][min(max(Prefs.shared.settings.aspect, 0), 2)]) { use(.picture) } }
        if canMulti && !tall {
            toolRow("Multiview", "rectangle.split.2x1") { tool = nil; pickingSecond = true }
        }
        if current.kind == .live {
            Menu {
                ForEach([10, 15, 20, 30], id: \.self) { n in
                    Button("\(n) minutes") {
                        let ch = current
                        tool = nil
                        Task { if await ProgramReminders.backIn(ch, minutes: n) { dismiss() } }
                    }
                }
            } label: { toolLabel("Come back in…", "arrow.uturn.backward") }
        }
        Menu { SleepMenu(sleep: sleep) } label: {
            toolLabel("Sleep timer", sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill",
                      value: sleep.endsAt.map { $0.formatted(date: .omitted, time: .shortened) } ?? "Off")
        }
        toolRow("About this stream", "info.circle") { use(.about) }
    }

    @ViewBuilder private func aboutRows(_ m: PlayerModel) -> some View {
        if let ms = PlayState.startedIn { aboutRow("Started in", String(format: "%.1f s", Double(ms) / 1000)) }
        ForEach(m.streamInfo.prefix(4), id: \.0) { k, v in aboutRow(k, v) }
    }

    private func aboutRow(_ name: String, _ value: String) -> some View {
        HStack {
            Text(name)
            Spacer(minLength: 12)
            Text(value).foregroundStyle(PlayerStyle.quiet).lineLimit(1).minimumScaleFactor(0.7)
        }
        .font(.footnote.weight(.medium)).padding(.horizontal, 14).frame(height: 31)
        .accessibilityElement(children: .combine)
    }

    private func toolRow(_ title: String, _ symbol: String, value: String = "", _ act: @escaping () -> Void) -> some View {
        Button(action: act) { toolLabel(title, symbol, value: value) }
    }

    private func toolLabel(_ title: String, _ symbol: String, value: String = "") -> some View {
        HStack(spacing: 11) {
            Image(systemName: symbol).font(.system(size: 16, weight: .medium)).frame(width: 24).foregroundStyle(.white.opacity(0.8))
            Text(title).font(.subheadline.weight(.semibold))
            Spacer(minLength: 6)
            if !value.isEmpty { Text(value).font(.footnote).foregroundStyle(PlayerStyle.quiet) }
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 14)
        .frame(height: 42)
        .contentShape(Rectangle())
    }
}

extension PlayerTrack {
    /// A word or two for a small button: "Arabic", "English 5.1".
    var short: String {
        let l = label
        if let code = trackLanguage(name), let n = PLAYER_LANGUAGES.first(where: { $0.code == code })?.name, l.count > 14 { return n }
        return l.count > 18 ? String(l.prefix(17)) + "…" : l
    }
}
