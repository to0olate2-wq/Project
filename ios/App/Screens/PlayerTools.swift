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
            ScrollView {
                VStack(spacing: 0) { if t == .more { moreRows(m, tall: tall) } else { aboutRows(m) } }.padding(.vertical, 5)
            }
            .scrollBounceBehavior(.basedOnSize)
            .frame(maxHeight: tall ? 206 : 246)
            .fixedSize(horizontal: false, vertical: true)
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
                chip(name, on: m.aspect == v) { m.setAspect(v); chosen() }
            }
            if m.aspect != Prefs.shared.settings.aspect {
                chip("\(PictureSize.names[m.aspect]) for everything", on: false, symbol: "checkmark.rectangle.stack") {
                    PictureSize.everywhere(m.aspect)
                    m.setAspect(m.aspect)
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
        let live = current.kind == .live
        let shown = tall ? PlayerButton.upright(barButtons, live: live, usable: usable) : barButtons
        ForEach(PlayerButton.all(live: live).filter { !shown.contains($0) && usable($0) && !(tall && $0 == .channels) }, id: \.self) { b in
            pressing(b) { toolLabel(name(b), symbol(b, m), value: value(b), tint: b == .record ? .red : nil) }
        }
        if !Prefs.shared.kidsActive {
            Button { tool = nil; arranging = true } label: { toolLabel("Arrange these buttons", "slider.horizontal.3") }
        }
    }

    @ViewBuilder private func aboutRows(_ m: PlayerModel) -> some View {
        if let ms = PlayState.startedIn { aboutRow("Started in", String(format: "%.1f s", Double(ms) / 1000)) }
        ForEach(m.streamInfo.prefix(5), id: \.0) { k, v in aboutRow(k, v) }
    }

    private func aboutRow(_ name: String, _ value: String) -> some View {
        HStack {
            Text(name)
            Spacer(minLength: 12)
            Text(value).foregroundStyle(PlayerStyle.quiet).lineLimit(2).minimumScaleFactor(0.7).multilineTextAlignment(.trailing)
        }
        .font(.footnote.weight(.medium)).padding(.horizontal, 14).frame(minHeight: 31)
        .accessibilityElement(children: .combine)
    }

    private func toolLabel(_ title: String, _ symbol: String, value: String = "", tint: Color? = nil) -> some View {
        HStack(spacing: 11) {
            Image(systemName: symbol).font(.system(size: 16, weight: .medium)).frame(width: 24).foregroundStyle(tint ?? .white.opacity(0.8))
            Text(title).font(.subheadline.weight(.semibold))
            Spacer(minLength: 6)
            if !value.isEmpty { Text(value).font(.footnote).foregroundStyle(PlayerStyle.quiet) }
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 14)
        .frame(height: 39)
        .contentShape(Rectangle())
    }
}

// MARK: The buttons, wherever they stand

extension PlayerScreen {
    static let liveKey = "playerButtonsLive", filmKey = "playerButtonsFilm"

    var barButtons: [PlayerButton] {
        let live = current.kind == .live
        _ = arranged
        return PlayerButton.bar(UserDefaults.standard.stringArray(forKey: live ? Self.liveKey : Self.filmKey), live: live)
    }

    /// What this channel or film can use now.
    func usable(_ b: PlayerButton) -> Bool {
        switch b {
        case .record: RecordCenter.canRecord(current)
        case .multiview: canMulti
        case .episodes: hasEpisodes
        default: true
        }
    }

    func isOpen(_ b: PlayerButton) -> Bool {
        switch b {
        case .subtitles: tool == .subtitles
        case .sound: tool == .sound
        case .picture: tool == .picture
        case .speed: tool == .speed
        case .about: tool == .about
        default: false
        }
    }

    func name(_ b: PlayerButton) -> String { b == .record && recording ? "Recording" : b.title }

    func symbol(_ b: PlayerButton, _ m: PlayerModel) -> String {
        switch b {
        case .subtitles: subtitlesOn(m) ? "captions.bubble.fill" : b.symbol
        case .record: recording ? "record.circle.fill" : b.symbol
        case .sleep: sleep.endsAt == nil ? b.symbol : "moon.zzz.fill"
        default: b.symbol
        }
    }

    func tint(_ b: PlayerButton) -> Color? { b == .record ? (recording ? .red : Theme.accent) : nil }

    private func value(_ b: PlayerButton) -> String {
        switch b {
        case .picture: PictureSize.names[holder.model.aspect]
        case .sleep: sleep.endsAt.map { $0.formatted(date: .omitted, time: .shortened) } ?? "Off"
        default: ""
        }
    }

    /// The button with what it does: some open a short menu of the iPhone's own.
    @ViewBuilder func pressing<L: View>(_ b: PlayerButton, @ViewBuilder _ label: () -> L) -> some View {
        switch b {
        case .record: Menu { RecordMenu(channel: current) } label: { label() }.accessibilityLabel(name(b))
        case .sleep: Menu { SleepMenu(sleep: sleep) } label: { label() }.accessibilityLabel(name(b))
        case .comeBack:
            Menu {
                ForEach([10, 15, 20, 30], id: \.self) { n in
                    Button("\(n) minutes") {
                        let ch = current
                        tool = nil
                        Task { if await ProgramReminders.backIn(ch, minutes: n) { dismiss() } }
                    }
                }
            } label: { label() }.accessibilityLabel(name(b))
        default: Button { press(b) } label: { label() }.accessibilityLabel(name(b)).accessibilityAddTraits(isOpen(b) ? .isSelected : [])
        }
    }

    private func press(_ b: PlayerButton) {
        switch b {
        case .subtitles: use(.subtitles)
        case .sound: use(.sound)
        case .picture: use(.picture)
        case .speed: use(.speed)
        case .about: use(.about)
        case .channels: tool = nil; panel = .channels
        case .episodes: tool = nil; panel = .episodes
        case .multiview: tool = nil; pickingSecond = true
        default: break
        }
    }
}

extension PlayerButton {
    var title: String {
        switch self {
        case .subtitles: "Subtitles"
        case .channels: "Channels"
        case .sound: "Sound"
        case .picture: "Picture"
        case .record: "Record"
        case .multiview: "Multiview"
        case .speed: "Speed"
        case .episodes: "Episodes"
        case .sleep: "Sleep timer"
        case .comeBack: "Come back in…"
        case .about: "About this stream"
        }
    }

    var symbol: String {
        switch self {
        case .subtitles: "captions.bubble"
        case .channels, .episodes: "list.bullet"
        case .sound: "speaker.wave.2"
        case .picture: "aspectratio"
        case .record: "record.circle"
        case .multiview: "rectangle.split.2x1"
        case .speed: "speedometer"
        case .sleep: "moon.zzz"
        case .comeBack: "arrow.uturn.backward"
        case .about: "info.circle"
        }
    }
}

/// Settings, and More in the player: which buttons stand on the picture, dragged into the order wanted.
struct PlayerButtonsPage: View {
    @State var live = true
    /// In the player: its row is drawn again.
    var changed: () -> Void = {}
    @State private var bar: [PlayerButton] = []

    var body: some View {
        List {
            Section {
                Picker("For", selection: $live) { Text("Channels").tag(true); Text("Films and series").tag(false) }.pickerStyle(.segmented)
            }
            .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            Section {
                ForEach(bar, id: \.self) { row($0, on: true) }
                    .onMove { from, to in
                        bar.move(fromOffsets: from, toOffset: to)
                        save()
                    }
                if bar.isEmpty { Text("Only More").foregroundStyle(.secondary) }
            } header: {
                Text("On the picture")
            } footer: {
                Text("Drag to change the order. Up to \(PlayerButton.most) fit beside More. Held upright, the first four show and the channels are already listed below.")
            }
            Section("Under More") {
                ForEach(PlayerButton.rest(bar, live: live), id: \.self) { row($0, on: false) }
            }
            if bar != PlayerButton.standard(live: live) {
                Section {
                    Button("Put them back as they came") {
                        UserDefaults.standard.removeObject(forKey: key)
                        withAnimation { read() }
                        changed()
                    }
                }
            }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("Player buttons")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: read)
        .onChange(of: live) { withAnimation { read() } }
    }

    private var key: String { live ? PlayerScreen.liveKey : PlayerScreen.filmKey }

    private func read() { bar = PlayerButton.bar(UserDefaults.standard.stringArray(forKey: key), live: live) }

    private func save() {
        UserDefaults.standard.set(bar.map(\.rawValue), forKey: key)
        changed()
    }

    private func row(_ b: PlayerButton, on: Bool) -> some View {
        let full = !on && bar.count >= PlayerButton.most
        return HStack(spacing: 12) {
            Button {
                withAnimation { if on { bar.removeAll { $0 == b } } else { bar.append(b) } }
                save()
            } label: {
                Image(systemName: on ? "minus.circle.fill" : "plus.circle.fill").font(.title3).foregroundStyle(on ? .red : .green)
                    .frame(width: 34, height: 40).contentShape(Rectangle())
            }
            .buttonStyle(.borderless)
            .disabled(full).opacity(full ? 0.35 : 1)
            .accessibilityLabel(on ? "Move \(b.title) under More" : "Put \(b.title) on the picture")
            Image(systemName: b.symbol).frame(width: 26).foregroundStyle(.secondary)
            Text(b.title)
        }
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
