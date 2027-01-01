import PlayerCore
import SwiftUI
import UserNotifications

// Sports complete (Ahmed picked 15B from pictures, Jan 1 2027): which sport, my teams and tomorrow in the list; the page of a
// match, opened with the three dots beside its name, has everything that can be done with it.

/// Which matches the list shows.
@MainActor
enum SportsFilter {
    static let all = "all", teams = "teams"

    static func shown(_ matches: [OnNow], _ filter: String) -> [OnNow] {
        switch filter {
        case all: matches
        case teams: matches.filter { MatchWords.follows($0.title, Prefs.shared.settings.alertWords) }
        default: matches.filter { $0.sport.rawValue == filter }
        }
    }
}

/// All, My teams, then each sport there is a match of.
struct SportsChips: View {
    let matches: [OnNow]
    @Binding var filter: String

    var body: some View {
        let kinds = SportKind.allCases.filter { k in matches.contains { $0.sport == k } }
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("All", SportsFilter.all)
                chip("My teams", SportsFilter.teams, star: true)
                // (One sport only: nothing to choose between.)
                if kinds.count > 1 || kinds.contains(where: { $0.rawValue == filter }) { ForEach(kinds, id: \.self) { chip($0.rawValue, $0.rawValue) } }
            }
            .padding(.horizontal, 16)
        }
        .padding(.bottom, 6)
    }

    private func chip(_ name: String, _ value: String, star: Bool = false) -> some View {
        let on = filter == value
        return Button { filter = value } label: {
            HStack(spacing: 6) {
                if star { Image(systemName: "star.fill").font(.system(size: 12)).foregroundStyle(.yellow) }
                Text(name)
            }
            .font(.system(size: 14, weight: .semibold)).lineLimit(1)
            .foregroundStyle(on ? Color(.systemBackground) : .primary)
            .padding(.horizontal, 14).frame(height: 34)
            .background(on ? Color.primary : Color(.tertiarySystemFill), in: Capsule())
            .padding(.vertical, 5)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// Following a team: its name is one of the alert words, so its matches are under My teams and announce themselves.
@MainActor
enum MyTeams {
    static func has(_ side: String) -> Bool { MatchWords.follows(side, Prefs.shared.settings.alertWords) }

    static func toggle(_ side: String, _ library: Library, tells: Bool = true) {
        let prefs = Prefs.shared
        if has(side) { prefs.settings.alertWords = MatchWords.without(side, prefs.settings.alertWords) } else { prefs.settings.alertWords.append(MatchWords.team(side)) }
        let words = prefs.settings.alertWords
        guard tells else { return }
        Task {
            _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
            await ProgramAlerts.schedule(library, words: words)
        }
    }
}

/// What was asked for on a match's page, done once it has closed.
enum MatchAsk {
    /// Full screen on this channel.
    case watch(Channel)
    /// On this channel, small, at the top.
    case top(Channel)
    case fromStart(Channel)
    case both(Channel, Channel)
}

struct MatchPage: View {
    let match: OnNow
    /// The channel it's being watched on, if it is.
    let on: Channel?
    let others: [OnNow]
    let ask: (MatchAsk) -> Void
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var second = false

    private var channel: Channel { on ?? SportsBoard.best(match, library) }

    var body: some View {
        let live = match.live(nowMs())
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    sides(live)
                    VStack(spacing: 0) { if live { liveRows } else { laterRows } }
                        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    channels(live)
                    if Sports.sides(match.title) != nil {
                        Text("Teams you follow are under My teams, and you get a notification as their matches start.")
                            .font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 4)
                    }
                }
                .padding(.horizontal, 16).padding(.top, 26).padding(.bottom, 24)
            }
            .background(Color(.systemGroupedBackground))
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(isPresented: $second) { SecondMatch(others: others) { done(.both(channel, SportsBoard.best($0, library))) } }
        }
        .presentationDetents([.fraction(0.72), .large])
        .presentationDragIndicator(.visible)
    }

    private func done(_ a: MatchAsk) { ask(a); dismiss() }

    // MARK: Who plays

    @ViewBuilder private func sides(_ live: Bool) -> some View {
        let look = MatchLook(match.title)
        if let away = look.away {
            HStack(alignment: .top, spacing: 8) {
                side(look.home)
                when(live).padding(.top, 22)
                side(away)
            }
        } else {
            VStack(spacing: 10) {
                SideMark(symbol: look.symbol, color: Color(look.home.color), size: 70)
                Text(match.title).font(.title3.bold()).multilineTextAlignment(.center)
                when(live)
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func side(_ s: (name: String, letters: String, color: UIColor)) -> some View {
        let mine = MatchWords.follows(s.name, prefs.settings.alertWords)
        return VStack(spacing: 10) {
            SideMark(letters: s.letters, color: Color(s.color), size: 70)
            Text(s.name).font(.headline).multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.8)
            Button { MyTeams.toggle(s.name, library) } label: {
                Label(mine ? "Following" : "Follow", systemImage: mine ? "star.fill" : "star").font(.subheadline.weight(.semibold)).lineLimit(1)
                    .foregroundStyle(mine ? Color.black : .primary)
                    .padding(.horizontal, 14).frame(height: 34)
                    .background(mine ? Color(red: 1, green: 0.79, blue: 0.29) : Color(.tertiarySystemFill), in: Capsule())
                    .padding(.vertical, 5).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .sensoryFeedback(.selection, trigger: mine)
            .accessibilityLabel("\(mine ? "Following" : "Follow") \(s.name)")
        }
        .frame(maxWidth: .infinity)
    }

    private func when(_ live: Bool) -> some View {
        VStack(spacing: 6) {
            if live {
                LiveMark()
                Text(MatchTime.left(match)).font(.footnote).foregroundStyle(.secondary)
            } else {
                Text(MatchTime.words(match)).font(.title3.bold()).monospacedDigit()
                Text(Calendar.current.isDateInToday(Date(timeIntervalSince1970: Double(match.start) / 1000)) ? "Today" : "Tomorrow")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .fixedSize()
    }

    // MARK: What can be done

    @ViewBuilder private var liveRows: some View {
        row("Watch", "play.fill", value: channel.name.capitalizedIfShouting) { done(.watch(channel)) }
        if let again = replay {
            line
            row("Watch from the start", "arrow.counterclockwise") { done(.fromStart(again)) }
        }
        recordRow(live: true)
        if !others.isEmpty, !prefs.kidsActive {
            line
            row("Add a second match", "rectangle.split.2x1", more: true) { second = true }
        }
    }

    @ViewBuilder private var laterRows: some View {
        let reminded = SportsBoard.shared.isReminded(match)
        row(reminded ? "Reminder on" : "Remind me", reminded ? "bell.fill" : "bell", tint: reminded ? Theme.accent : .primary) { SportsBoard.shared.remind(match, library) }
        recordRow(live: false)
    }

    /// The programme as the guide of [ch] has it (its times can differ a little between channels).
    private func program(_ ch: Channel) -> Program {
        library.schedule(ch).first { abs($0.start - match.start) < 20 * 60_000 && Sports.display($0.title) == match.title } ?? SportsBoard.program(match)
    }

    /// From the start, on the first of its channels that keeps what it showed: the one being watched first.
    private var replay: Channel? {
        ([channel] + match.channels).lazy.compactMap { library.replay($0, program($0)) }.first
    }

    @ViewBuilder private func recordRow(live: Bool) -> some View {
        if let ch = ([channel] + match.channels).first(where: { RecordCenter.canRecord($0) }) {
            let p = program(ch)
            let now = match.channels.compactMap { RecordCenter.shared.planned($0.id, program($0)) }.first
            line
            row(now == nil ? "Record" : live ? "Stop recording" : "Don't record", now == nil ? "record.circle" : "stop.circle.fill", tint: now == nil ? .primary : .red,
                value: now == nil ? "" : live ? "Recording" : "Will be recorded") {
                if let now { if now.state == .recording { RecordCenter.shared.stop(now.id) } else { RecordCenter.shared.cancel(now.id) } } else {
                    RecordCenter.shared.schedule(library.current, ch, p)
                }
            }
        }
    }

    private var line: some View { Divider().padding(.leading, 53) }

    private func row(_ title: String, _ symbol: String, tint: Color = .primary, value: String = "", more: Bool = false, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            HStack(spacing: 14) {
                Image(systemName: symbol).font(.system(size: 19, weight: .semibold)).foregroundStyle(tint).frame(width: 25)
                Text(title).font(.body.weight(.semibold))
                Spacer(minLength: 8)
                if !value.isEmpty { Text(value).font(.subheadline).foregroundStyle(.secondary).lineLimit(1) }
                if more { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.secondary) }
            }
            .padding(.horizontal, 14).frame(minHeight: 54).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func channels(_ live: Bool) -> some View {
        let names = MatchChannels.names(match.channels)
        return VStack(alignment: .leading, spacing: 4) {
            Text("On these channels").font(.subheadline.bold()).padding(.horizontal, 4).accessibilityAddTraits(.isHeader)
            Flow(spacing: 8) {
                ForEach(Array(match.channels.enumerated()), id: \.element.id) { n, ch in
                    let sel = live && ch.id == on?.id
                    Button { if live { done(.top(ch)) } } label: {
                        Text(names[n]).font(.system(size: 14, weight: .semibold)).lineLimit(1)
                            .foregroundStyle(sel ? Color(.systemBackground) : Color(.label))
                            .padding(.horizontal, 14).frame(height: 34)
                            .background { Capsule().fill(sel ? Color(.label) : Color(.tertiarySystemFill)) }
                            .padding(.vertical, 5).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).allowsHitTesting(live)
                    .accessibilityAddTraits(sel ? .isSelected : [])
                }
            }
        }
    }
}

/// The other matches on now, to put one beside the first.
private struct SecondMatch: View {
    let others: [OnNow]
    let pick: (OnNow) -> Void
    @Environment(Library.self) private var library

    var body: some View {
        List {
            Section {
                ForEach(others) { m in
                    Button { pick(m) } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(m.title).font(.headline).foregroundStyle(Color.primary).lineLimit(2)
                            Text(MatchTime.channels(m, library) + " · " + MatchTime.left(m)).font(.subheadline).foregroundStyle(Color.secondary)
                        }
                    }
                }
            } footer: {
                Text("Both play side by side. Your subscription has to allow two channels at once.")
            }
        }
        .navigationTitle("Second match")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
    }
}

/// Buttons one after another, on as many lines as they need.
struct Flow: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let w = proposal.width ?? 320
        return CGSize(width: w, height: places(w, subviews).height)
    }

    func placeSubviews(in b: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (i, p) in places(b.width, subviews).at.enumerated() {
            subviews[i].place(at: CGPoint(x: b.minX + p.x, y: b.minY + p.y), proposal: ProposedViewSize(width: min(subviews[i].sizeThatFits(.unspecified).width, b.width), height: nil))
        }
    }

    private func places(_ width: CGFloat, _ subviews: Subviews) -> (at: [CGPoint], height: CGFloat) {
        var at: [CGPoint] = [], x: CGFloat = 0, y: CGFloat = 0, line: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified), w = min(s.width, width)
            if x > 0, x + w > width { x = 0; y += line; line = 0 }
            at.append(CGPoint(x: x, y: y))
            x += w + spacing
            line = max(line, s.height)
        }
        return (at, y + line)
    }
}
