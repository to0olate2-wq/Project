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
                    Text("Welcome to\nThe Player")
                        .font(.largeTitle.bold())
                        .multilineTextAlignment(.center)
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
