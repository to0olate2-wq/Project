import SwiftUI

/// The first screen, before there's a playlist: what The Player is, then Add your playlist (or copy them from
/// The Player on another device).
struct WelcomeView: View {
    @State private var adding = false
    @State private var copying = false

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(spacing: 30) {
                    AppLogo(size: 92).padding(.top, 48)
                    VStack(spacing: 14) {
                        Text("Welcome to").font(.title3).foregroundStyle(.secondary)
                        Wordmark(size: 46)
                        Capsule().fill(Theme.accent).frame(width: 56, height: 3)
                    }
                    VStack(alignment: .leading, spacing: 26) {
                        FeatureRow(symbol: "play.tv.fill", title: "Your TV, films and series",
                                   text: "Live channels with the TV guide, and films and series from the playlist your provider gave you.")
                        FeatureRow(symbol: "pip.fill", title: "Made for iPhone",
                                   text: "Picture in Picture, AirPlay and Chromecast, Face ID for locked groups, and downloads to watch offline.")
                        FeatureRow(symbol: "lock.shield.fill", title: "Stays on your iPhone",
                                   text: "No account and no sign-up. Your playlist and what you watch stay on this iPhone.")
                    }
                }
                .padding(.horizontal, 32)
                .padding(.bottom, 24)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
            VStack(spacing: 6) {
                Button {
                    adding = true
                } label: {
                    Text("Add your playlist").font(.headline).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                Button("Copy from another device") { copying = true }
                    .font(.subheadline.weight(.medium))
                    .padding(.vertical, 8)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 12)
            .frame(maxWidth: 560)
        }
        .background { Backdrop().ignoresSafeArea() }
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(isPresented: $adding) { AddPlaylistView(firstRun: true) }
        .navigationDestination(isPresented: $copying) { DevicesView() }
        .onAppear {
            #if DEBUG
            if UserDefaults.standard.string(forKey: "addStep") != nil { adding = true }
            #endif
        }
    }
}

/// The welcome tour (Android's first-start guide, 8.27): once, after the first playlist is added, what each tab does
/// and what the iPhone adds, on one page as Apple's own apps show what's in them. Again from Settings → About.
struct WelcomeTour: View {
    @Environment(\.dismiss) private var dismiss

    struct Card: Identifiable {
        let icon: String
        let title: String
        let text: String
        var id: String { title }
    }

    static let cards: [Card] = [
        Card(icon: "house.fill", title: "Home",
             text: "What you were watching, the channels you usually watch at this hour, matches today and what's new."),
        Card(icon: "play.tv.fill", title: "Live TV",
             text: "Every channel by group, with what's on now. The arrows in the player change channel, or watch four at once."),
        Card(icon: "film.stack.fill", title: "Films and Series",
             text: "Browse by group or collection. Follow a series to hear when a new episode arrives."),
        Card(icon: "magnifyingglass", title: "Search",
             text: "Channels, films, series and what's on, in one search. Or ask Siri to play a channel."),
        Card(icon: "pip.fill", title: "Made for iPhone",
             text: "Picture in Picture, AirPlay and Chromecast, and Face ID for locked groups."),
        Card(icon: "puzzlepiece.extension.fill", title: "Add-ons",
             text: "Stremio-style add-ons bring more films and series. Add them in Settings."),
        Card(icon: "gearshape.fill", title: "Settings",
             text: "Playlists, profiles, the parental lock, prayer times and backups, from the button at the top of any tab."),
    ]

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(spacing: 30) {
                    VStack(spacing: 14) {
                        AppLogo(size: 72)
                        Text("What's in\nThe Player")
                            .brandHeading(34, relativeTo: .largeTitle)
                            .multilineTextAlignment(.center)
                    }
                    .padding(.top, 44)
                    VStack(alignment: .leading, spacing: 24) {
                        ForEach(Self.cards) { card in
                            FeatureRow(symbol: card.icon, title: card.title, text: card.text)
                        }
                    }
                }
                .padding(.horizontal, 32)
                .padding(.bottom, 24)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            Button {
                finish()
            } label: {
                Text("Continue").font(.headline).frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .padding(.horizontal, 24)
            .padding(.vertical, 16)
            .frame(maxWidth: 560)
        }
    }

    private func finish() {
        WelcomeTour.seen = true
        dismiss()
    }

    /// This iPhone has shown the tour (Android keeps the same on each device).
    static var seen: Bool {
        get { UserDefaults.standard.bool(forKey: "tourSeen") }
        set { UserDefaults.standard.set(newValue, forKey: "tourSeen") }
    }
}
