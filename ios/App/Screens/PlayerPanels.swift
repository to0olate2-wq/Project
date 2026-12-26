import PlayerCore
import SwiftUI

/// The lists that open beside the picture (held sideways) or under it (held upright). They stay until they're closed.
enum PlayerPanel: String {
    case subtitles, sound, speed, channels, episodes, more

    var title: String {
        switch self {
        case .subtitles: "Subtitles"
        case .sound: "Sound"
        case .speed: "Speed"
        case .channels: "Channels"
        case .episodes: "Episodes"
        case .more: "More"
        }
    }
}

/// Which channels the player's lists show.
enum ChannelSource: Hashable {
    case group(String), favourites, lately

    @MainActor func channels(_ library: Library) -> [Channel] {
        switch self {
        case let .group(g): library.groupItems(.live, g)
        case .favourites: library.favorites(.live)
        case .lately: library.recents(.live)
        }
    }

    var name: String {
        switch self {
        case let .group(g): g.isEmpty ? "All" : g
        case .favourites: "Favourites"
        case .lately: "Lately"
        }
    }
}

// MARK: Under the picture, and the open list

extension PlayerScreen {
    /// Held upright: what's on, four buttons, then the channels (a film's story, a series' episodes).
    @ViewBuilder func underPicture(_ ins: EdgeInsets) -> some View {
        if let panel {
            openPanel(panel, tall: true)
                .padding(.top, 12)
                .background(PlayerStyle.sheet)
        } else {
            VStack(alignment: .leading, spacing: 14) {
                WithPlayer(model: holder.model) { m in
                    HStack(spacing: 8) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(headline).font(.title2.bold()).lineLimit(2).minimumScaleFactor(0.8)
                            Text(underHeadline(m)).font(.subheadline).foregroundStyle(PlayerStyle.quiet).lineLimit(1)
                        }
                        .accessibilityElement(children: .combine)
                        Spacer(minLength: 8)
                        if current.kind == .live {
                            let fav = library.isFavorite(current)
                            Button { library.toggleFavorite(current) } label: {
                                Image(systemName: fav ? "star.fill" : "star").font(.system(size: 19, weight: .semibold))
                                    .foregroundStyle(fav ? Color.yellow : .white)
                                    .frame(width: 44, height: 44)
                                    .background(PlayerStyle.tile, in: Circle())
                            }
                            .accessibilityLabel(fav ? "Remove from Favourites" : "Add to Favourites")
                        }
                    }
                }
                .padding(.horizontal, 16)
                fourButtons.padding(.horizontal, 10)
                if current.kind == .live {
                    ChannelRows(source: $source, startGroup: startGroup, current: current) { pick($0, from: $1) }
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            if let plot = film?.plot, !plot.isEmpty {
                                Text(plot).font(.body).foregroundStyle(.white.opacity(0.85)).fixedSize(horizontal: false, vertical: true)
                            }
                            if hasEpisodes { EpisodeRows(current: current) { switchTo($0) } }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 30)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
            .padding(.top, 14)
            .foregroundStyle(.white)
            .buttonStyle(.plain)
            .frame(maxHeight: .infinity, alignment: .top)
        }
    }

    private var fourButtons: some View {
        HStack(alignment: .top, spacing: 4) {
            WithPlayer(model: holder.model) { m in
                round("Subtitles", subtitlesOn(m) ? "captions.bubble.fill" : "captions.bubble", on: tool == .subtitles) { use(.subtitles) }
            }
            round("Sound", "speaker.wave.2", on: tool == .sound) { use(.sound) }
            if current.kind != .live {
                round("Speed", "speedometer", on: tool == .speed) { use(.speed) }
            } else if RecordCenter.canRecord(current) {
                Menu { RecordMenu(channel: current) } label: {
                    roundLabel(recording ? "Recording" : "Record", recording ? "record.circle.fill" : "record.circle", tint: recording ? .red : Theme.accent)
                }
            }
            if canMulti { round("Multiview", "rectangle.split.2x1") { pickingSecond = true } }
            round("More", "ellipsis", on: tool == .more || tool == .about || tool == .picture) { use(.more) }
        }
    }

    private func round(_ name: String, _ symbol: String, on: Bool = false, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { roundLabel(name, symbol, on: on) }.accessibilityAddTraits(on ? .isSelected : [])
    }

    private func roundLabel(_ name: String, _ symbol: String, on: Bool = false, tint: Color = .white) -> some View {
        VStack(spacing: 7) {
            Image(systemName: symbol).font(.system(size: 20, weight: .medium)).foregroundStyle(on ? .black : tint)
                .frame(width: 50, height: 50).background(on ? Color.white : PlayerStyle.tile, in: Circle())
            Text(name).font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.88)).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }

    func openPanel(_ which: PlayerPanel, tall: Bool) -> some View {
        let tabs: [PlayerPanel] = current.kind == .live ? [.subtitles, .sound] : [.subtitles, .sound, .speed]
        return VStack(spacing: 8) {
            HStack(spacing: 10) {
                if tabs.contains(which) {
                    HStack(spacing: 4) {
                        ForEach(tabs, id: \.self) { t in
                            Button { panel = t } label: {
                                Text(t.title).font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
                                    .foregroundStyle(t == which ? .white : .white.opacity(0.7))
                                    .frame(maxWidth: .infinity).frame(height: 38)
                                    .background(t == which ? Color.white.opacity(0.26) : .clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .contentShape(Rectangle())
                            }
                            .accessibilityAddTraits(t == which ? .isSelected : [])
                        }
                    }
                    .padding(3)
                    .background(PlayerStyle.tile, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
                } else {
                    Text(which.title).font(.title3.bold())
                    Spacer()
                }
                Button { panel = nil } label: {
                    Image(systemName: "xmark").font(.system(size: 17, weight: .bold)).frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .accessibilityLabel("Close the list")
            }
            .padding(.horizontal, 14)
            if which == .channels {
                ChannelRows(source: $source, startGroup: startGroup, current: current, small: true) { pick($0, from: $1) }
            } else {
                ScrollView {
                    WithPlayer(model: holder.model) { m in
                        VStack(alignment: .leading, spacing: 0) {
                            switch which {
                            case .subtitles: SubtitleOptions(model: m, channel: current, subs: subs, done: picked) { findingSubs = true }
                            case .sound: SoundOptions(model: m, live: current.kind == .live, done: picked)
                            case .speed: SpeedOptions(model: m, done: picked)
                            case .episodes: EpisodeRows(current: current) { switchTo($0); picked() }
                            default: moreOptions(m, tall: tall)
                            }
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 30)
                }
            }
        }
        .foregroundStyle(.white)
        .buttonStyle(.plain)
        .frame(maxHeight: .infinity, alignment: .top)
    }

    /// Something was chosen: the list closes by itself a moment later, once its tick was seen, and the buttons stay
    /// up to open it again. (Timing, size and the switches keep it open: they are tried a few times.)
    private func picked() {
        let open = panel
        Task {
            try? await Task.sleep(for: .milliseconds(350))
            guard panel == open else { return }
            withAnimation(.easeOut(duration: 0.2)) {
                panel = nil
                chrome = true
            }
        }
    }

    @ViewBuilder private func moreOptions(_ m: PlayerModel, tall: Bool) -> some View {
        if current.kind == .live {
            if !tall {
                let fav = library.isFavorite(current)
                OptionRow(fav ? "Remove from Favourites" : "Add to Favourites", fav ? "star.fill" : "star") { library.toggleFavorite(current) }
            }
            Menu {
                ForEach([10, 15, 20, 30], id: \.self) { n in
                    Button("\(n) minutes") {
                        let ch = current
                        Task { if await ProgramReminders.backIn(ch, minutes: n) { dismiss() } }
                    }
                }
            } label: { OptionLabel("Come back in…", "arrow.uturn.backward.circle") }
        }
        if !tall && current.kind != .live && hasEpisodes {
            OptionRow("Episodes", "list.bullet") { panel = .episodes }
        }
        Menu { SleepMenu(sleep: sleep) } label: {
            OptionLabel("Sleep timer", sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill",
                        value: sleep.endsAt.map { "Stops at \($0.formatted(date: .omitted, time: .shortened))" } ?? "Off")
        }
        OptionTitle("Picture")
        OptionPick(["Fit", "Stretch", "Zoom"], Prefs.shared.settings.aspect) { i in
            Prefs.shared.settings.aspect = i
            m.fitPicture()
        }
        OptionTitle("About this stream")
        if let ms = PlayState.startedIn { OptionValue("Started in", String(format: "%.1f s", Double(ms) / 1000)) }
        ForEach(m.streamInfo, id: \.0) { k, v in OptionValue(k, v) }
    }
}

// MARK: Subtitles, sound and speed

struct SubtitleOptions: View {
    @ObservedObject var model: PlayerModel
    let channel: Channel
    let subs: SubtitleState
    /// A track was chosen.
    let done: () -> Void
    let findOnline: () -> Void
    @State private var captions = LiveCaptions.shared
    @State private var prefs = Prefs.shared

    var body: some View {
        OptionChoice("Off", on: model.subtitleTrack == -1 && !subs.on && !captions.on) {
            model.pickSubtitle(-1)
            subs.off()
            captions.stop()
            done()
        }
        ForEach(model.subtitleTracks) { t in
            OptionChoice(t.label, note: channel.kind == .live ? "From the channel" : "In the file", on: t.id == model.subtitleTrack && !subs.on) {
                subs.off()
                model.pickSubtitle(t.id)
                done()
            }
        }
        if model.subtitleTracks.isEmpty {
            Text(model.playing || model.clock.ms > 0
                 ? (channel.kind == .live ? "This channel sends no subtitles." : "This file has no subtitles inside it.")
                 : "The subtitles show here once it starts.")
                .font(.subheadline).foregroundStyle(PlayerStyle.quiet).padding(.vertical, 8)
        }
        if channel.kind != .live {
            if subs.on { OptionChoice(subs.label, note: "Online", on: true) {} }
            Button(action: findOnline) {
                Label("Find more online", systemImage: "magnifyingglass").foregroundStyle(Theme.accent)
                    .frame(maxWidth: .infinity, minHeight: 46, alignment: .leading).contentShape(Rectangle())
            }
        }
        Divider().overlay(.white.opacity(0.2)).padding(.vertical, 8)
        if subs.on {
            OptionTiming(ms: Int(subs.delayMs)) { subs.delayMs += Int64($0) }
        } else if model.canMove && model.subtitleTrack != -1 {
            OptionTiming(ms: model.subtitleDelayMs) { model.moveSubtitle($0) }
        }
        HStack(spacing: 6) {
            Text("Size")
            Spacer()
            ForEach(0..<4, id: \.self) { i in
                Button { prefs.settings.subSize = i } label: {
                    Text("A").font(.system(size: [14, 18, 23, 28][i], weight: .bold))
                        .frame(width: 44, height: 44)
                        .background(prefs.settings.subSize == i ? Color.white.opacity(0.26) : .clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .contentShape(Rectangle())
                }
                .accessibilityLabel(["Small", "Medium", "Large", "Very large"][i])
                .accessibilityAddTraits(prefs.settings.subSize == i ? .isSelected : [])
            }
        }
        .frame(minHeight: 50)
        Toggle(isOn: Binding(get: { prefs.settings.subtitlesOn }, set: { on in
            prefs.settings.subtitlesOn = on
            if on { useWanted() }
        })) { Text("Always start with subtitles") }
            .tint(Theme.accent).frame(minHeight: 50)
        if prefs.settings.subtitlesOn {
            HStack {
                Text("Language")
                Spacer()
                Picker("Language", selection: Binding(get: { prefs.settings.subtitleLang }, set: { prefs.settings.subtitleLang = $0; useWanted() })) {
                    ForEach(PLAYER_LANGUAGES, id: \.code) { l in Text(l.name).tag(l.code) }
                }
                .tint(.white)
            }
            .frame(minHeight: 50)
        }
        HStack {
            Text("Live captions, made on this iPhone").fixedSize(horizontal: false, vertical: true)
            Spacer()
            Picker("Live captions", selection: Binding(get: { captions.language ?? "" }, set: { code in
                if code.isEmpty { captions.stop() } else { Task { await captions.start(code) } }
            })) {
                Text("Off").tag("")
                ForEach(LiveCaptions.languages, id: \.0) { code, name in Text(name).tag(code) }
            }
            .tint(.white)
        }
        .frame(minHeight: 50)
    }

    /// Just switched on, or another language: used at once, when what's playing has it.
    private func useWanted() {
        guard !subs.on, let t = model.subtitleTracks.first(where: { trackMatches($0.name, language: prefs.settings.subtitleLang) }) else { return }
        model.pickSubtitle(t.id)
    }
}

struct SoundOptions: View {
    @ObservedObject var model: PlayerModel
    let live: Bool
    let done: () -> Void

    var body: some View {
        ForEach(model.audioTracks) { t in
            OptionChoice(t.label, on: t.id == model.audioTrack) { model.pickAudio(t.id); done() }
        }
        if model.audioTracks.isEmpty {
            Text("The sound's languages show here once it starts.").font(.subheadline).foregroundStyle(PlayerStyle.quiet).padding(.vertical, 8)
        }
        if model.canMove {
            Divider().overlay(.white.opacity(0.2)).padding(.vertical, 8)
            OptionTiming(ms: model.audioDelayMs) { model.moveAudio($0) }
            Text("When the voices don't match the lips: + makes the sound later.").font(.footnote).foregroundStyle(PlayerStyle.quiet)
        }
    }
}

struct SpeedOptions: View {
    @ObservedObject var model: PlayerModel
    let done: () -> Void

    var body: some View {
        ForEach([Float(0.5), 0.75, 1, 1.25, 1.5, 2], id: \.self) { r in
            OptionChoice(r == 1 ? "Normal" : "\(r.formatted())×", on: abs(model.rate - r) < 0.01) { model.setRate(r); done() }
        }
    }
}

// MARK: The rows the lists are made of

struct OptionChoice: View {
    let title: String
    let note: String
    let on: Bool
    let pick: () -> Void

    init(_ title: String, note: String = "", on: Bool, pick: @escaping () -> Void) {
        self.title = title
        self.note = note
        self.on = on
        self.pick = pick
    }

    var body: some View {
        Button(action: pick) {
            HStack(spacing: 10) {
                Text(title).fontWeight(on ? .semibold : .regular).lineLimit(2)
                Spacer(minLength: 8)
                if !note.isEmpty { Text(note).font(.footnote).foregroundStyle(PlayerStyle.quiet).lineLimit(1) }
                Image(systemName: "checkmark").fontWeight(.bold).foregroundStyle(Theme.accent).opacity(on ? 1 : 0)
            }
            .frame(maxWidth: .infinity, minHeight: 46, alignment: .leading)
            .contentShape(Rectangle())
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(note.isEmpty ? title : "\(title), \(note)")
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }
}

struct OptionTiming: View {
    let ms: Int
    let move: (Int) -> Void

    init(ms: Int, move: @escaping (Int) -> Void) {
        self.ms = ms
        self.move = move
    }

    var body: some View {
        HStack {
            Text("Timing")
            Spacer()
            HStack(spacing: 0) {
                step("minus", "Half a second earlier") { move(-500) }
                Text(ms == 0 ? "0 s" : String(format: "%+.1f s", Double(ms) / 1000)).font(.subheadline.weight(.medium)).monospacedDigit().frame(width: 68)
                step("plus", "Half a second later") { move(500) }
            }
            .background(PlayerStyle.tile, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .frame(minHeight: 50)
    }

    private func step(_ symbol: String, _ label: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { Image(systemName: symbol).fontWeight(.bold).frame(width: 46, height: 40).contentShape(Rectangle()) }
            .accessibilityLabel(label)
    }
}

struct OptionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(.footnote.weight(.semibold)).foregroundStyle(PlayerStyle.quiet).padding(.top, 16).padding(.bottom, 6)
            .accessibilityAddTraits(.isHeader)
    }
}

struct OptionValue: View {
    let name: String, value: String
    init(_ name: String, _ value: String) { self.name = name; self.value = value }
    var body: some View {
        HStack {
            Text(name)
            Spacer(minLength: 12)
            Text(value).foregroundStyle(PlayerStyle.quiet).multilineTextAlignment(.trailing)
        }
        .font(.subheadline)
        .frame(minHeight: 34)
        .accessibilityElement(children: .combine)
    }
}

struct OptionLabel: View {
    let title: String, symbol: String, value: String
    init(_ title: String, _ symbol: String, value: String = "") { self.title = title; self.symbol = symbol; self.value = value }
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: symbol).frame(width: 26)
            Text(title).lineLimit(1).minimumScaleFactor(0.8)
            Spacer(minLength: 8)
            if !value.isEmpty { Text(value).font(.footnote).foregroundStyle(PlayerStyle.quiet) }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
        .contentShape(Rectangle())
    }
}

struct OptionRow: View {
    let title: String, symbol: String
    let act: () -> Void
    init(_ title: String, _ symbol: String, act: @escaping () -> Void) { self.title = title; self.symbol = symbol; self.act = act }
    var body: some View { Button(action: act) { OptionLabel(title, symbol) } }
}

/// One of a few, side by side.
struct OptionPick: View {
    let names: [String]
    let on: Int
    let pick: (Int) -> Void
    init(_ names: [String], _ on: Int, pick: @escaping (Int) -> Void) { self.names = names; self.on = on; self.pick = pick }
    var body: some View {
        HStack(spacing: 4) {
            ForEach(names.indices, id: \.self) { i in
                Button { pick(i) } label: {
                    Text(names[i]).font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity).frame(height: 38)
                        .background(i == on ? Color.white.opacity(0.26) : .clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .contentShape(Rectangle())
                }
                .accessibilityAddTraits(i == on ? .isSelected : [])
            }
        }
        .padding(3)
        .background(PlayerStyle.tile, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
    }
}

/// The episodes of the series being watched.
struct EpisodeRows: View {
    let current: Channel
    let pick: (Channel) -> Void
    @Environment(Library.self) private var library

    var body: some View {
        LazyVStack(spacing: 0) {
            ForEach(library.episodes) { e in
                OptionChoice(e.name, on: e.id == current.id) { pick(e) }
            }
        }
    }
}

// MARK: The channels

/// What a list's channels have in common, so each tile shows what is its own (the Live TV page's way).
struct ChannelsLook: Equatable {
    var shared: [String] = []
    var repeated: Set<String> = []
    static let none = ChannelsLook()

    static func of(_ list: [Channel]) -> ChannelsLook {
        let some = list.prefix(400)
        return ChannelsLook(shared: Artwork.sharedWords(some.map(\.name)), repeated: Artwork.repeatedLogos(some.map(\.logo)))
    }
}

/// A channel's logo on its row's colour, or its name.
struct ChannelTile: View {
    let channel: Channel
    let index: Int
    let look: ChannelsLook
    @Environment(Library.self) private var library

    var body: some View {
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let color = StageColor.row(index)
        ZStack {
            LinearGradient(colors: [StageColor.shade(color, 0.1), StageColor.shade(color, -0.14)], startPoint: .topLeading, endPoint: .bottomTrailing)
            if !logo.isEmpty && !look.repeated.contains(logo) {
                RemoteImage(url: logo, points: 90, fit: true) { words }.padding(6)
            } else {
                words
            }
        }
        .accessibilityHidden(true)
    }

    private var words: some View {
        Text(Artwork.mark(channel.name, shared: look.shared).uppercased())
            .font(.system(size: 14, weight: .heavy)).foregroundStyle(.white)
            .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.5)
            .padding(.horizontal, 5)
    }
}

/// Group buttons: the group the player opened in, Favourites, Lately, then the others.
struct SourceChips: View {
    @Binding var source: ChannelSource
    let startGroup: String
    @Environment(Library.self) private var library

    var body: some View {
        let groups = library.groups(.live)
        let first: [ChannelSource] = (startGroup.isEmpty ? [] : [.group(startGroup)])
            + (library.favorites(.live).isEmpty ? [] : [.favourites]) + (library.recents(.live).isEmpty ? [] : [.lately])
        let all = first + groups.filter { $0 != startGroup }.map { ChannelSource.group($0) }
        ScrollViewReader { reader in
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 8) {
                    ForEach(all, id: \.self) { s in
                        Button { source = s } label: {
                            Text(s.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                                .foregroundStyle(s == source ? .black : .white)
                                .padding(.horizontal, 16).frame(height: 38)
                                .background(s == source ? Color.white : Color.white.opacity(0.16), in: Capsule())
                                .contentShape(Rectangle())
                        }
                        .id(s)
                        .accessibilityAddTraits(s == source ? .isSelected : [])
                    }
                }
                .padding(.horizontal, 16)
            }
            .frame(height: 40)
            .onAppear { reader.scrollTo(source, anchor: .center) }
        }
    }
}

/// The channels under the picture (or beside it): tap one and it plays above, the list stays where it is.
struct ChannelRows: View {
    @Binding var source: ChannelSource
    let startGroup: String
    let current: Channel
    var small = false
    let pick: (Channel, [Channel]) -> Void
    @Environment(Library.self) private var library
    @State private var look = ChannelsLook.none

    var body: some View {
        let list = source.channels(library)
        VStack(spacing: 10) {
            SourceChips(source: $source, startGroup: startGroup)
            ScrollViewReader { reader in
                ScrollView {
                    LazyVStack(spacing: 6) {
                        ForEach(Array(list.enumerated()), id: \.element.id) { i, ch in
                            row(ch, i, list)
                        }
                    }
                    .padding(.horizontal, 8)
                    .padding(.bottom, 30)
                }
                .overlay {
                    if list.isEmpty { Text("No channels here").foregroundStyle(PlayerStyle.quiet) }
                }
                .onAppear { reader.scrollTo(current.id, anchor: .center) }
                .onChange(of: source) { _, _ in reader.scrollTo(list.contains { $0.id == current.id } ? current.id : (list.first?.id ?? ""), anchor: .top) }
            }
        }
        .onChange(of: source, initial: true) { _, s in look = ChannelsLook.of(s.channels(library)) }
    }

    private func row(_ ch: Channel, _ i: Int, _ list: [Channel]) -> some View {
        let on = ch.id == current.id
        let now = library.nowPlaying(ch)
        return Button { pick(ch, list) } label: {
            HStack(spacing: 12) {
                ChannelTile(channel: ch, index: i, look: look)
                    .frame(width: small ? 70 : 88, height: small ? 46 : 56)
                    .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text(ch.name).font(small ? .subheadline.weight(.semibold) : .headline).lineLimit(1)
                    if let now {
                        Text(now.title).font(small ? .footnote : .subheadline).foregroundStyle(PlayerStyle.quiet).lineLimit(1)
                        ProgressLine(from: now.start, to: now.stop)
                    }
                }
                Spacer(minLength: 0)
                if on { Text("On now").font(.footnote.weight(.semibold)).foregroundStyle(Theme.accent) }
            }
            .padding(8)
            .background(on ? Color.white.opacity(0.14) : .clear, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .id(ch.id)
        .shortGuide(ch)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(ch.name + (now.map { ", now \($0.title)" } ?? "") + (on ? ", playing" : ""))
        .accessibilityAddTraits(.isButton)
    }
}

private struct ProgressLine: View {
    let from: Int64, to: Int64
    var body: some View {
        let part = min(max(Double(nowMs() - from) / Double(max(to - from, 1)), 0), 1)
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.22))
                Capsule().fill(Theme.accent).frame(width: g.size.width * part)
            }
        }
        .frame(height: 3)
    }
}

/// The channels in cards along the picture's foot, after a swipe up.
struct ChannelStrip: View {
    @Binding var source: ChannelSource
    let startGroup: String
    let current: Channel
    let pick: (Channel, [Channel]) -> Void
    @Environment(Library.self) private var library
    @State private var look = ChannelsLook.none

    var body: some View {
        let list = source.channels(library)
        VStack(spacing: 12) {
            SourceChips(source: $source, startGroup: startGroup).padding(.leading, -16)
            ScrollViewReader { reader in
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.element.id) { i, ch in
                            card(ch, i, list)
                        }
                    }
                }
                .onAppear { reader.scrollTo(current.id, anchor: .center) }
                .onChange(of: source) { _, _ in reader.scrollTo(list.contains { $0.id == current.id } ? current.id : (list.first?.id ?? ""), anchor: .leading) }
                .onChange(of: current.id) { _, id in withAnimation { reader.scrollTo(id, anchor: .center) } }
            }
            .frame(height: 98)
        }
        .onChange(of: source, initial: true) { _, s in look = ChannelsLook.of(s.channels(library)) }
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }

    private func card(_ ch: Channel, _ i: Int, _ list: [Channel]) -> some View {
        let on = ch.id == current.id
        let now = library.nowPlaying(ch)
        return Button { pick(ch, list) } label: {
            VStack(spacing: 0) {
                ChannelTile(channel: ch, index: i, look: look).frame(height: 50)
                VStack(alignment: .leading, spacing: 6) {
                    Text(now?.title ?? ch.name).font(.footnote.weight(.semibold)).lineLimit(1)
                        .foregroundStyle(on ? .black : .white)
                    if let now { ProgressLine(from: now.start, to: now.stop) }
                }
                .padding(.horizontal, 10)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                .background(on ? Color.white : PlayerStyle.sheet)
            }
            .frame(width: 158, height: 98)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .id(ch.id)
        .shortGuide(ch)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(ch.name + (now.map { ", now \($0.title)" } ?? "") + (on ? ", playing" : ""))
        .accessibilityAddTraits(.isButton)
    }
}
