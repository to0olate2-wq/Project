import PlayerCore
import SwiftUI

/// Opens a film's page.
struct FilmLink: Hashable {
    let film: Channel
}

/// A film's page, as Apple's TV app opens one: its picture large at the top, its name and facts, Play (or
/// Resume), Download and Favourite, the story, and who is in it. The details come from the provider when it
/// has them.
struct FilmView: View {
    let film: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var info: VodInfo?
    @State private var loaded = false
    @State private var showPlot = false
    /// Films that go with it: the rest of its collection, then the best of its group.
    @State private var alike: [Channel] = []
    @State private var downloads = DownloadCenter.shared
    @Environment(\.openURL) private var openURL

    private var picture: String {
        if let b = info?.backdrop, !b.isEmpty { return b }
        if let p = info?.poster, !p.isEmpty { return p }
        return film.logo
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                ZStack(alignment: .bottomLeading) {
                    Color.clear
                        .frame(height: 420)
                        .overlay {
                            RemoteImage(url: picture, points: 420) { DrawnPoster(name: "") }
                        }
                        .clipped()
                    LinearGradient(colors: [.clear, .clear, Color(.systemBackground)], startPoint: .top, endPoint: .bottom)
                    if NewLook.on {
                        Text(film.name).font(.system(size: 34, weight: .heavy)).multilineTextAlignment(.center)
                            .lineLimit(3).minimumScaleFactor(0.6)
                            .frame(maxWidth: .infinity)
                            .padding(.horizontal, 24)
                    } else {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(film.name).font(.largeTitle.bold()).lineLimit(3).minimumScaleFactor(0.7)
                            if !facts.isEmpty {
                                Text(facts).font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                        .padding(.horizontal)
                    }
                }
                if NewLook.on {
                    centredFacts
                    newButtons.padding(.horizontal, 20)
                } else {
                    buttons.padding(.horizontal)
                }
                if let plot = info?.plot, !plot.isEmpty {
                    Text(plot)
                        .font(.callout)
                        .lineLimit(showPlot ? nil : 4)
                        .onTapGesture { withAnimation { showPlot.toggle() } }
                        .padding(.horizontal)
                }
                if !alike.isEmpty {
                    NLShelf(title: "More like this", all: nil) {
                        ForEach(alike) { f in PosterTile(channel: f, playing: $playing) }
                    }
                }
                if let info, !info.cast.isEmpty || !info.director.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        if !info.cast.isEmpty { CastRow(line: info.cast) }
                        if !info.director.isEmpty { CastRow(line: info.director, label: "Director") }
                    }
                    .padding(.horizontal)
                }
                if !loaded {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .padding(.bottom, 30)
        }
        .ignoresSafeArea(edges: .top)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .task(id: film.id) {
            info = await library.filmInfo(film)
            loaded = true
            alike = await library.alike(film)
        }
    }

    private var facts: String {
        var parts: [String] = []
        if let y = info?.year, !y.isEmpty { parts.append(y) }
        if let g = info?.genre, !g.isEmpty { parts.append(g) }
        if let d = info?.duration, !d.isEmpty { parts.append(d) }
        let r = (info?.rating).flatMap { $0.isEmpty ? nil : $0 } ?? film.rating
        if !r.isEmpty { parts.append("★ " + r) }
        return parts.joined(separator: " · ")
    }

    /// The new look: the rating in a chip, the year and length, then the genre, centred under the name (UHF).
    private var centredFacts: some View {
        let r = (info?.rating).flatMap { $0.isEmpty ? nil : $0 } ?? film.rating
        let line = [info?.year ?? "", info?.duration ?? ""].filter { !$0.isEmpty }.joined(separator: "  ·  ")
        return VStack(spacing: 6) {
            HStack(spacing: 10) {
                if !r.isEmpty {
                    Text("★ \(r)").font(.subheadline.weight(.bold))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(NewLook.chip, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                }
                if !line.isEmpty { Text(line).font(.subheadline).foregroundStyle(.secondary) }
            }
            if let g = info?.genre, !g.isEmpty {
                Text(g).font(.subheadline).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 20)
    }

    /// A wide Play (or Resume, with what's left), then a row of round buttons with their names (the picture Ahmed
    /// approved on Dec 26).
    private var newButtons: some View {
        let w = library.watch(film)
        let resume = w.map { !$0.done && $0.pos > 0 } ?? false
        let left = w.map { max(1, Int(($0.dur - $0.pos) / 60_000)) } ?? 0
        let fav = library.isFavorite(film)
        let watched = w?.done == true
        return VStack(spacing: 18) {
            Button {
                playing = DownloadCenter.shared.playable(film)
            } label: {
                Label(resume ? "Resume · \(left) min left" : "Play", systemImage: "play.fill")
                    .font(.headline).foregroundStyle(.white)
                    .frame(maxWidth: .infinity).padding(.vertical, 15)
                    .background(Theme.accent, in: Capsule())
            }
            .buttonStyle(.plain)
            HStack(alignment: .top, spacing: 0) {
                RoundAction(symbol: "play.rectangle", title: "Trailer") { openTrailer() }
                RoundAction(symbol: fav ? "star.fill" : "star", title: "Favourite", on: fav, tint: .yellow) { library.toggleFavorite(film) }
                if downloads.canDownload(film) { downloadButton }
                RoundAction(symbol: watched ? "checkmark.circle.fill" : "checkmark", title: "Watched", on: watched, tint: Theme.accent) {
                    library.setWatched(film, !watched)
                }
                Menu {
                    WatchedMenuItem(channel: film)
                    DownloadMenuItem(channel: film)
                    VersionsMenu(channel: film, playing: $playing)
                    OtherAppsMenu(channel: film)
                } label: { RoundAction.face("ellipsis", "More") }
                .buttonStyle(.plain)
            }
        }
    }

    /// Download, how far it has come, or (once it's here) delete it.
    @ViewBuilder private var downloadButton: some View {
        let d = downloads.item(film.id)
        switch d?.state {
        case .none:
            RoundAction(symbol: "arrow.down.to.line", title: "Download") { downloads.download(film, playlist: library.current) }
        case .done:
            Menu {
                Button(role: .destructive) { downloads.delete(film.id) } label: { Label("Delete download", systemImage: "trash") }
            } label: { RoundAction.face("arrow.down.circle.fill", "Downloaded", on: true, tint: Theme.accent) }
            .buttonStyle(.plain)
        case .running, .queued:
            RoundAction(symbol: "pause", title: d.map { $0.size > 0 ? "\(Int($0.fraction * 100))%" : "Waiting" } ?? "Waiting") { downloads.pause(film.id) }
        case .paused, .failed:
            RoundAction(symbol: "arrow.clockwise", title: "Carry on") { downloads.resume(film.id) }
        }
    }

    /// The provider's trailer; with none sent, YouTube's own search for it.
    private func openTrailer() {
        let t = (info?.trailer ?? "").trimmed
        var link = t.hasPrefix("http") ? t : (t.isEmpty ? "" : "https://www.youtube.com/watch?v=" + t)
        if link.isEmpty {
            let (name, year) = Versions.title(film.name)
            let words = [name, info?.year.isEmpty == false ? info!.year : year.map(String.init) ?? "", "trailer"].filter { !$0.isEmpty }.joined(separator: " ")
            link = "https://www.youtube.com/results?search_query=" + (words.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "")
        }
        if let url = URL(string: link) { openURL(url) }
    }

    private var buttons: some View {
        let w = library.watch(film)
        let resume = w.map { !$0.done && $0.pos > 0 } ?? false
        let fav = library.isFavorite(film)
        return VStack(spacing: 10) {
            Button {
                playing = DownloadCenter.shared.playable(film)
            } label: {
                Label(resume ? "Resume" : "Play", systemImage: "play.fill").font(.headline).frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            if resume, let w {
                ProgressView(value: w.fraction).tint(Theme.accent)
            }
            HStack(spacing: 10) {
                Button { library.toggleFavorite(film) } label: {
                    Label(fav ? "In Favourites" : "Favourite", systemImage: fav ? "star.fill" : "star").frame(maxWidth: .infinity)
                }
                Menu {
                    DownloadMenuItem(channel: film)
                    VersionsMenu(channel: film, playing: $playing)
                } label: {
                    Label("More", systemImage: "ellipsis").frame(maxWidth: .infinity)
                }
            }
            .buttonStyle(.bordered)
            .controlSize(.large)
        }
    }

    private func fact(_ label: String, _ value: String) -> some View {
        (Text(label + "  ").foregroundStyle(.secondary) + Text(value))
            .font(.subheadline)
            .lineLimit(3)
    }
}

/// A round button with its name under it, as on a film's page.
struct RoundAction: View {
    let symbol: String
    let title: String
    var on = false
    var tint: Color = .primary
    let action: () -> Void

    var body: some View {
        Button(action: action) { Self.face(symbol, title, on: on, tint: tint) }.buttonStyle(.plain)
    }

    static func face(_ symbol: String, _ title: String, on: Bool = false, tint: Color = .primary) -> some View {
        VStack(spacing: 7) {
            Image(systemName: symbol).font(.system(size: 20, weight: .semibold))
                .foregroundStyle(on ? tint : Color.primary)
                .frame(width: 50, height: 50).background(NewLook.chip, in: Circle())
            Text(title).font(.caption.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }
}
