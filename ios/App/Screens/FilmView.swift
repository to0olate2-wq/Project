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

    /// The new look: a wide Play (or Resume), then round Favourite and Download and a pill for the rest (UHF).
    private var newButtons: some View {
        let w = library.watch(film)
        let resume = w.map { !$0.done && $0.pos > 0 } ?? false
        let fav = library.isFavorite(film)
        return VStack(spacing: 12) {
            Button {
                playing = DownloadCenter.shared.playable(film)
            } label: {
                Label(resume ? "Resume" : "Play", systemImage: "play.fill")
                    .font(.headline).foregroundStyle(.white)
                    .frame(maxWidth: .infinity).padding(.vertical, 15)
                    .background(Theme.accent, in: Capsule())
            }
            .buttonStyle(.plain)
            if resume, let w {
                ProgressView(value: w.fraction).tint(Theme.accent).padding(.horizontal, 8)
            }
            HStack(spacing: 12) {
                Button { library.toggleFavorite(film) } label: {
                    Image(systemName: fav ? "star.fill" : "star")
                        .font(.headline).foregroundStyle(fav ? Color.yellow : Color.primary)
                        .frame(width: 50, height: 50).background(NewLook.chip, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(fav ? "Remove from Favourites" : "Add to Favourites")
                Menu {
                    WatchedMenuItem(channel: film)
                    DownloadMenuItem(channel: film)
                    VersionsMenu(channel: film, playing: $playing)
                    OtherAppsMenu(channel: film)
                } label: {
                    Label("Download and versions", systemImage: "arrow.down.circle")
                        .font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                        .frame(maxWidth: .infinity).frame(height: 50)
                        .background(NewLook.chip, in: Capsule())
                }
            }
        }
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
