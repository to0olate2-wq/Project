import SwiftUI

/// The welcome tour (Android's first-start guide, 8.27): once, after the first playlist is added, a few cards on
/// what each tab does and what the iPhone adds. Again from Settings → About.
struct WelcomeTour: View {
    @Environment(\.dismiss) private var dismiss
    @State private var page = 0

    struct Card: Identifiable {
        let icon: String
        let title: String
        let text: String
        var id: String { title }
    }

    static let cards: [Card] = [
        Card(icon: "house.fill", title: "Home",
             text: "What you were watching, the channels you usually watch at this hour, matches today, and what's new on your playlist, all in one place."),
        Card(icon: "tv.fill", title: "Live TV",
             text: "Every channel, by group, with what's on now. The arrows in the player change channel, and you can watch up to four at once."),
        Card(icon: "film.fill", title: "Films and Series",
             text: "Browse by group or by collection. Follow a series and you're told when a new episode arrives, even while the app is closed."),
        Card(icon: "magnifyingglass", title: "Search",
             text: "Channels, films, series and what's on, in one search. Or ask Siri to play a channel by its name."),
        Card(icon: "pip.enter", title: "Made for iPhone",
             text: "Picture in Picture keeps playing while you use other apps, AirPlay sends it to your TV, and Face ID opens locked groups."),
        Card(icon: "puzzlepiece.extension.fill", title: "Add-ons",
             text: "Stremio-style add-ons bring more films and series, with links that play in the app. Add them in Settings."),
        Card(icon: "gearshape.fill", title: "Settings",
             text: "Your playlists, profiles, the parental lock, prayer times, subtitles and backups. Tap the button at the top right of any tab."),
    ]

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Spacer()
                Button("Skip") { finish() }
                    .padding()
                    .opacity(page < Self.cards.count - 1 ? 1 : 0)
            }
            TabView(selection: $page) {
                ForEach(Array(Self.cards.enumerated()), id: \.offset) { i, card in
                    VStack(spacing: 22) {
                        Spacer()
                        Image(systemName: card.icon)
                            .font(.system(size: 64, weight: .semibold))
                            .foregroundStyle(Theme.accent)
                            .frame(width: 120, height: 120)
                            .background(Theme.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 32))
                        Text(card.title).font(.title.weight(.bold))
                        Text(card.text)
                            .font(.body)
                            .multilineTextAlignment(.center)
                            .foregroundStyle(.secondary)
                            .padding(.horizontal, 32)
                        Spacer()
                        Spacer()
                    }
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .indexViewStyle(.page(backgroundDisplayMode: .always))
            Button {
                if page < Self.cards.count - 1 {
                    withAnimation { page += 1 }
                } else {
                    finish()
                }
            } label: {
                Text(page < Self.cards.count - 1 ? "Next" : "Start watching").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .padding(.horizontal, 24)
            .padding(.bottom, 24)
        }
        .interactiveDismissDisabled()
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
