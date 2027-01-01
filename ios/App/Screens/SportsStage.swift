import PlayerCore
import SwiftUI

// Sports today (Ahmed picked 10B and 11 from pictures, Dec 30): the day's matches from the TV guide as a group of Live TV's
// page. The picture on top plays the match touched, the matches are the rows (the two sides facing each other), and
// every channel showing it is a button under the picture. A later one is touched for a reminder, as on Android.

/// The day's matches, worked out away from the screen, for Home and Live TV.
@Observable @MainActor
final class SportsBoard {
    static let shared = SportsBoard()
    private(set) var matches: [OnNow] = []
    /// Looked for at least once with the guide that is here now.
    private(set) var ready = false
    /// The reminders set (`ProgramReminders`).
    private(set) var reminded: Set<String> = []
    /// iOS doesn't let the app send notifications.
    var refused = false
    @ObservationIgnored private var made = ""

    static func key(_ library: Library) -> String {
        "\(library.currentId ?? "")|\(library.guide.count)|\(library.items(.live).count)|\(library.minute / 5)"
    }

    func refresh(_ library: Library) async {
        let key = Self.key(library)
        reminded = await ProgramReminders.pending()
        guard key != made else { return }
        let live = library.items(.live)
        let guide = library.guide
        let now = nowMs()
        // Until tomorrow ends.
        let day = Calendar.current.startOfDay(for: Date())
        let ahead = Int64(((Calendar.current.date(byAdding: .day, value: 2, to: day) ?? Date()).timeIntervalSinceNow) * 1000)
        let found = await Task.detached(priority: .utility) { Sports.find(live, guide, now: now, ahead: ahead, limit: 200) }.value
        guard key == Self.key(library) else { return }
        made = key
        matches = found
        ready = !guide.isEmpty
        #if DEBUG
        if DemoData.on, let m = found.first(where: { !$0.live(now) }), let ch = m.channels.first {
            reminded.insert(ProgramReminders.id(ch, Self.program(m)))
        }
        #endif
    }

    /// The next 18 hours' (Home's row), on now first.
    func today(_ library: Library) -> [OnNow] { all(library).filter { $0.start < nowMs() + 18 * 3_600_000 } }

    /// What isn't over yet, until tomorrow ends, on now first.
    func all(_ library: Library) -> [OnNow] {
        _ = library.minute
        let now = nowMs()
        let left = matches.filter { $0.stop > now }
        return left.filter { $0.live(now) } + left.filter { !$0.live(now) }
    }

    /// The channel at the top before one is touched: the one watched last when it shows a match, else the first match on.
    static func first(_ matches: [OnNow], _ library: Library) -> Channel? {
        let now = nowMs()
        let on = matches.filter { $0.live(now) }
        if let last = library.recents(.live).first, showing(last, on) != nil { return last }
        return (on.first ?? matches.first).map { best($0, library) }
    }

    static func showing(_ ch: Channel, _ matches: [OnNow]) -> OnNow? {
        let now = nowMs()
        return matches.first { m in m.live(now) && m.channels.contains { $0.id == ch.id } }
    }

    /// Of the channels showing a match, a favourite one, else the first.
    static func best(_ m: OnNow, _ library: Library) -> Channel {
        m.channels.first { library.isFavorite($0) } ?? m.channels[0]
    }

    static func program(_ m: OnNow) -> Program { Program(start: m.start, stop: m.stop, title: m.title) }

    func isReminded(_ m: OnNow) -> Bool {
        let p = Self.program(m)
        return m.channels.contains { reminded.contains(ProgramReminders.id($0, p)) }
    }

    func remind(_ m: OnNow, _ library: Library) {
        let p = Self.program(m)
        if isReminded(m) {
            for ch in m.channels {
                ProgramReminders.cancel(ch, p)
                reminded.remove(ProgramReminders.id(ch, p))
            }
            return
        }
        let ch = Self.best(m, library)
        Task {
            if await ProgramReminders.set(ch, p, early: 5) {
                reminded.insert(ProgramReminders.id(ch, p))
            } else if p.start > nowMs() + 6_000 {
                refused = true
            }
        }
    }
}

/// Keeps the matches fresh while a page shows them, and says so when iOS holds the reminders back.
struct SportsKept: ViewModifier {
    var on = true
    @Environment(Library.self) private var library
    @Environment(\.openURL) private var openURL

    func body(content: Content) -> some View {
        content
            .task(id: on ? SportsBoard.key(library) : "") { if on { await SportsBoard.shared.refresh(library) } }
            .alert("Notifications are off", isPresented: Binding(get: { on && SportsBoard.shared.refused }, set: { SportsBoard.shared.refused = $0 })) {
                Button("Open Settings") { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } }
                Button("Not now", role: .cancel) {}
            } message: {
                Text("Turn them on for The Player in your \(Device.word)'s Settings to be reminded of a match.")
            }
    }
}

/// How a match is drawn: its two sides with a colour each, or what kind of event it is.
struct MatchLook {
    let home: (name: String, letters: String, color: UIColor)
    let away: (name: String, letters: String, color: UIColor)?
    let symbol: String

    init(_ title: String) {
        if let s = Sports.sides(title) {
            let a = Self.hue(s.0)
            var b = Self.hue(s.1)
            if a == b { b += 3 }
            home = (s.0, Sports.initials(s.0), StageColor.row(a))
            away = (s.1, Sports.initials(s.1), StageColor.row(b))
            symbol = ""
        } else {
            home = (title, "", StageColor.row(Self.hue(title)))
            away = nil
            let t = title.lowercased()
            symbol = ["grand prix", " gp", "race", "qualifying", "moto", "formula", "rally"].contains { t.contains($0) } ? "flag.checkered" : "trophy.fill"
        }
    }

    /// The same colour for a side every day.
    private static func hue(_ s: String) -> Int { s.lowercased().unicodeScalars.reduce(7) { ($0 * 31 + Int($1.value)) % 9_973 } % 9 }
}

/// A side's circle: two letters on its colour (a playlist sends no badges).
struct SideMark: View {
    var letters = ""
    var symbol = ""
    let color: Color
    var size: CGFloat = 34

    var body: some View {
        Group {
            if symbol.isEmpty { Text(letters).font(.system(size: size * 0.36, weight: .heavy)) } else { Image(systemName: symbol).font(.system(size: size * 0.44, weight: .bold)) }
        }
        .foregroundStyle(.white)
        .frame(width: size, height: size)
        .background(color, in: Circle())
        .overlay { Circle().strokeBorder(.white.opacity(0.22), lineWidth: size * 0.055) }
        .accessibilityHidden(true)
    }
}

struct LiveMark: View {
    var body: some View {
        Text("LIVE").font(.system(size: 11, weight: .heavy)).foregroundStyle(.white).fixedSize()
            .padding(.horizontal, 7).padding(.vertical, 3)
            .background(Color(red: 1, green: 0.23, blue: 0.19), in: RoundedRectangle(cornerRadius: 6))
    }
}

/// Every channel showing the match on top, a touch apart.
struct MatchChannels: View {
    let match: OnNow
    let on: Channel
    let pick: (Channel) -> Void

    var body: some View {
        let names = Self.names(match.channels)
        ScrollViewReader { r in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(match.channels.enumerated()), id: \.element.id) { n, ch in
                        Button { pick(ch) } label: {
                            Text(names[n])
                                .font(.system(size: 14, weight: .semibold)).lineLimit(1)
                                .foregroundStyle(ch.id == on.id ? Color(.systemBackground) : .primary)
                                .padding(.horizontal, 14).frame(height: 34)
                                .background(ch.id == on.id ? Color.primary : Color(.tertiarySystemFill), in: Capsule())
                                .padding(.vertical, 5)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(ch.id == on.id ? .isSelected : [])
                        .id(ch.id)
                    }
                }
                .padding(.horizontal, 16)
            }
            .onChange(of: on.id, initial: true) { _, id in withAnimation(.snappy) { r.scrollTo(id, anchor: .center) } }
        }
    }
}

extension MatchChannels {
    /// The channels' names, with the quality when two are called the same.
    static func names(_ list: [Channel]) -> [String] {
        let plain = list.map { $0.name.capitalizedIfShouting }
        return zip(list, plain).map { ch, name in
            guard plain.filter({ $0 == name }).count > 1, let q = ch.tidyQuality else { return name }
            return name + " " + q
        }
    }
}

/// The rows: on now, then later today.
struct MatchList: View {
    let all: [OnNow]
    let top: OnNow?
    /// "all", "teams" or a sport.
    let filter: String
    /// Opens a match's own page.
    let open: (OnNow) -> Void
    /// The channel at the top.
    let playing: Channel?
    /// Plays a channel on top; the one already there opens full screen.
    let watch: (Channel) -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let now = nowMs()
        let matches = SportsFilter.shown(all, filter)
        let on = matches.filter { $0.live(now) }, later = matches.filter { !$0.live(now) }
        let midnight = Int64((Calendar.current.startOfDay(for: Date()).timeIntervalSince1970 + 86_400) * 1000)
        if matches.isEmpty {
            if filter == SportsFilter.teams {
                ContentUnavailableView("No team of yours plays", systemImage: "star",
                                       description: Text("Open a match with ⋯, or hold your finger on one in the list, and touch Follow beside a team. Its matches show here, and you're told when they start."))
            } else if !all.isEmpty {
                ContentUnavailableView("None of this sport", systemImage: "soccerball", description: Text("Your TV guide has no more of it until tomorrow ends."))
            } else if SportsBoard.shared.ready {
                ContentUnavailableView("No matches today or tomorrow", systemImage: "soccerball",
                                       description: Text("Your TV guide has none on the sports channels you can see."))
            } else {
                WaitingView(text: "Looking through the TV guide…").padding(.top, 40)
            }
        }
        if !on.isEmpty {
            heading("On now", first: true)
            ForEach(on) { m in
                MatchRow(match: m, on: m.id == top?.id, open: { open(m) }) {
                    // The match already on top goes full screen on the channel it's being watched on.
                    if m.id == top?.id, let ch = watched(m) { watch(ch) } else { watch(SportsBoard.best(m, library)) }
                }
            }
        }
        let today = later.filter { $0.start < midnight }, tomorrow = later.filter { $0.start >= midnight }
        if !today.isEmpty {
            heading("Later", first: on.isEmpty)
            ForEach(today) { m in coming(m) }
        }
        if !tomorrow.isEmpty {
            heading("Tomorrow", first: on.isEmpty && today.isEmpty)
            ForEach(tomorrow) { m in coming(m) }
        }
    }

    private func coming(_ m: OnNow) -> some View { MatchRow(match: m, on: false, open: { open(m) }) { SportsBoard.shared.remind(m, library) } }

    private func watched(_ m: OnNow) -> Channel? { playing.flatMap { p in m.channels.first { $0.id == p.id } } }

    private func heading(_ t: String, first: Bool) -> some View {
        Text(t).font(.system(size: 17, weight: .bold)).padding(.horizontal, 4).padding(.top, first ? 0 : 9).padding(.bottom, 3)
            .accessibilityAddTraits(.isHeader)
    }
}

@MainActor
enum MatchTime {
    static func words(_ m: OnNow) -> String {
        Date(timeIntervalSince1970: Double(m.start) / 1000).formatted(date: .omitted, time: .shortened)
    }

    static func channels(_ m: OnNow, _ library: Library) -> String {
        SportsBoard.best(m, library).name.capitalizedIfShouting + (m.channels.count > 1 ? " +\(m.channels.count - 1)" : "")
    }

    static func left(_ m: OnNow) -> String { TimeLeft.words(m.stop - nowMs()) + " left" }

    /// What VoiceOver says of a match.
    static func said(_ m: OnNow, _ library: Library, above: Bool = false, reminded: Bool) -> String {
        var out = [m.title, m.live(nowMs()) ? "on now, " + left(m) : "at " + words(m), channels(m, library)]
        if above { out.append("playing above") }
        if reminded { out.append("reminder on") }
        return out.joined(separator: ", ")
    }

    static func hint(live: Bool, above: Bool = false, reminded: Bool) -> String {
        if above { return "Opens it full screen" }
        if live { return "Plays it" }
        return reminded ? "Takes the reminder off" : "Reminds you before it starts"
    }

    static func part(_ m: OnNow) -> Double {
        let len = Double(m.stop - m.start)
        return len > 0 ? min(max(Double(nowMs() - m.start) / len, 0), 1) : 0
    }
}

private struct MatchRow: View {
    let match: OnNow
    let on: Bool
    /// The match's own page: a finger held on the row.
    let open: () -> Void
    let tap: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.colorScheme) private var scheme
    @ScaledMetric(relativeTo: .body) private var textScale: CGFloat = 1
    private var k: CGFloat { min(max(textScale, 0.9), 1.35) }

    var body: some View {
        let live = match.live(nowMs())
        let reminded = !live && SportsBoard.shared.isReminded(match)
        Button(action: tap) {
            VStack(spacing: 8) {
                sides(live)
                foot(live, reminded)
                if live { progress }
            }
            .padding(.horizontal, 14).padding(.vertical, 11)
            .background(ground, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay { if on { RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Theme.accent.opacity(0.55), lineWidth: 1) } }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: reminded)
        .contextMenu {
            Button(action: open) { Label("More about this match", systemImage: "info.circle") }
            if !live { Button { SportsBoard.shared.remind(match, library) } label: { Label(reminded ? "Take the reminder off" : "Remind me", systemImage: reminded ? "bell.slash" : "bell") } }
        }
        .accessibilityAction(named: "More about this match", open)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(MatchTime.said(match, library, above: on, reminded: reminded))
        .accessibilityHint(MatchTime.hint(live: live, above: on, reminded: reminded))
        .accessibilityAddTraits(.isButton)
    }

    private var ground: Color {
        on ? Color(.tertiarySystemFill) : Color(.secondarySystemGroupedBackground).opacity(scheme == .dark ? 0.72 : 1)
    }

    private func sides(_ live: Bool) -> some View {
        let look = MatchLook(match.title)
        return HStack(spacing: 8) {
            if let away = look.away {
                side(look.home, mark: true)
                middle(live)
                side(away, mark: false)
            } else {
                SideMark(symbol: look.symbol, color: Color(look.home.color), size: 34 * k)
                Text(match.title).font(.system(size: 15 * k, weight: .bold)).lineLimit(2).multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                middle(live)
            }
        }
    }

    private func foot(_ live: Bool, _ reminded: Bool) -> some View {
        HStack(spacing: 8) {
            Text(MatchTime.channels(match, library)).lineLimit(1)
            Spacer(minLength: 0)
            if on {
                HStack(spacing: 5) {
                    PlayingBars()
                    Text("On top").fontWeight(.bold).foregroundStyle(Theme.accent)
                }
                .fixedSize()
            } else if live {
                Text(MatchTime.left(match)).monospacedDigit().fixedSize()
            } else if reminded {
                Label("Reminder on", systemImage: "bell.fill").fontWeight(.bold).foregroundStyle(Theme.accent).fixedSize()
            } else {
                Label("Remind me", systemImage: "bell").fixedSize()
            }
        }
        .font(.system(size: 13 * k))
        .foregroundStyle(.secondary)
    }

    private var progress: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color(.systemFill))
                Capsule().fill(on ? Theme.accent : Color.secondary).frame(width: g.size.width * MatchTime.part(match))
            }
        }
        .frame(height: 3)
    }

    @ViewBuilder private func middle(_ live: Bool) -> some View {
        if live { LiveMark() } else {
            Text(MatchTime.words(match)).font(.system(size: 16 * k, weight: .heavy)).monospacedDigit().fixedSize()
        }
    }

    private func side(_ s: (name: String, letters: String, color: UIColor), mark first: Bool) -> some View {
        HStack(spacing: 9) {
            if first { SideMark(letters: s.letters, color: Color(s.color), size: 34 * k) }
            Text(s.name).font(.system(size: 15 * k, weight: .bold)).lineLimit(2).minimumScaleFactor(0.8)
                .multilineTextAlignment(first ? .leading : .trailing)
            if MatchWords.follows(s.name, Prefs.shared.settings.alertWords) { Image(systemName: "star.fill").font(.system(size: 11 * k)).foregroundStyle(.yellow) }
            if !first { SideMark(letters: s.letters, color: Color(s.color), size: 34 * k) }
        }
        .frame(maxWidth: .infinity, alignment: first ? .leading : .trailing)
    }
}

/// Home's card of a match: the two sides' colours, on now plays it, later sets a reminder.
struct MatchCard: View {
    let match: OnNow
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let live = match.live(nowMs())
        let reminded = !live && SportsBoard.shared.isReminded(match)
        Button {
            if live { playing = SportsBoard.best(match, library) } else { SportsBoard.shared.remind(match, library) }
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                face
                    .frame(width: 232, height: 130)
                    .overlay(alignment: .topLeading) { badge(live).padding(10) }
                    .overlay(alignment: .topTrailing) { if !live { bell(reminded) } }
                    .overlay(alignment: .bottomLeading) { if live { progress } }
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                Text(name).font(.subheadline.weight(.bold)).lineLimit(1).padding(.top, 8)
                Text(under(live, reminded)).font(.footnote).foregroundStyle(.secondary).lineLimit(1).padding(.top, 2)
            }
            .frame(width: 232, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: reminded)
        .contextMenu {
            if live {
                ForEach(match.channels) { ch in
                    Button { playing = ch } label: { Label("Watch on \(ch.name)", systemImage: "play") }
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(MatchTime.said(match, library, reminded: reminded))
        .accessibilityHint(MatchTime.hint(live: live, reminded: reminded))
        .accessibilityAddTraits(.isButton)
    }

    private var name: String {
        guard let s = Sports.sides(match.title) else { return match.title }
        return s.0 + " v " + s.1
    }

    private func under(_ live: Bool, _ reminded: Bool) -> String {
        let on = MatchTime.channels(match, library)
        if live { return on + " · " + MatchTime.left(match) }
        return reminded ? on + " · reminder on" : on
    }

    @ViewBuilder private var face: some View {
        let look = MatchLook(match.title)
        if let away = look.away {
            ZStack {
                Color(away.color)
                Slant().fill(Color(look.home.color))
                LinearGradient(colors: [.black.opacity(0.18), .black.opacity(0.32)], startPoint: .top, endPoint: .bottom)
                HStack(spacing: 34) {
                    SideMark(letters: look.home.letters, color: .black.opacity(0.35), size: 52)
                    SideMark(letters: away.letters, color: .black.opacity(0.35), size: 52)
                }
            }
        } else {
            ZStack {
                Color(look.home.color)
                Color.black.opacity(0.28)
                SideMark(symbol: look.symbol, color: .black.opacity(0.35), size: 56)
            }
        }
    }

    @ViewBuilder private func badge(_ live: Bool) -> some View {
        if live { LiveMark() } else {
            Text(MatchTime.words(match)).font(.system(size: 13, weight: .heavy)).monospacedDigit().foregroundStyle(.white)
                .padding(.horizontal, 8).padding(.vertical, 4)
                .background(.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 7))
        }
    }

    private func bell(_ on: Bool) -> some View {
        Image(systemName: on ? "bell.fill" : "bell").font(.system(size: 15, weight: .semibold))
            .foregroundStyle(on ? Theme.accent : Color.white)
            .frame(width: 32, height: 32).background(.black.opacity(0.55), in: Circle()).padding(8)
    }

    private var progress: some View {
        ZStack(alignment: .leading) {
            Rectangle().fill(.black.opacity(0.4))
            Rectangle().fill(Theme.accent).frame(width: 232 * MatchTime.part(match))
        }
        .frame(height: 4)
    }

    /// The left side's half, its edge leaning.
    private struct Slant: Shape {
        func path(in r: CGRect) -> Path {
            Path { p in
                p.move(to: r.origin)
                p.addLine(to: CGPoint(x: r.midX + r.height * 0.1, y: r.minY))
                p.addLine(to: CGPoint(x: r.midX - r.height * 0.1, y: r.maxY))
                p.addLine(to: CGPoint(x: r.minX, y: r.maxY))
                p.closeSubpath()
            }
        }
    }
}

/// Sports today among the groups to pick from.
struct SportsTile: View {
    let on: Bool
    let tap: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let now = nowMs()
        let all = SportsBoard.shared.today(library)
        let live = all.filter { $0.live(now) }.count
        Button(action: tap) {
            HStack(spacing: 13) {
                Image(systemName: "soccerball").font(.system(size: 26)).foregroundStyle(Theme.accent)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Sports").font(.system(size: 17, weight: .bold))
                    Text(all.isEmpty ? "Matches from your TV guide" : "\(live) on now · \(all.count - live) later").font(.system(size: 13)).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Image(systemName: on ? "checkmark" : "chevron.right").font(.system(size: 15, weight: .semibold)).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 16).frame(minHeight: 64)
            .background(Color(.secondarySystemFill), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .modifier(SportsKept())
    }
}
