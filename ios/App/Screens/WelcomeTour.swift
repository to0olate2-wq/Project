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
                if NewLook.on {
                    Button {
                        adding = true
                    } label: {
                        Text("Add your playlist").font(.headline).foregroundStyle(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 16)
                            .background(Theme.accent, in: Capsule())
                    }
                    .buttonStyle(.plain)
                } else {
                    Button {
                        adding = true
                    } label: {
                        Text("Add your playlist").font(.headline).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                }
                Button("Copy from another device") { copying = true }
                    .font(.subheadline.weight(.medium))
                    .padding(.vertical, 8)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 12)
            .frame(maxWidth: 560)
        }
        .background(alignment: .top) {
            if NewLook.on {
                // A soft glow of the app's colour behind the logo, and the channel colours faintly under it.
                ZStack {
                    RadialGradient(colors: [Theme.accent.opacity(0.45), .clear], center: .top, startRadius: 10, endRadius: 420)
                    HStack(spacing: 10) {
                        ForEach(["News", "Sports", "Films", "Kids", "Music"], id: \.self) { n in
                            RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .fill(Artwork.hue(n).0.opacity(0.35))
                                .frame(width: 84, height: 84)
                                .rotationEffect(.degrees(-8))
                        }
                    }
                    .offset(y: -150)
                    .blur(radius: 2)
                }
                .frame(height: 520)
                .ignoresSafeArea()
            }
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
