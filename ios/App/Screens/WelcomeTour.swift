import SwiftUI

/// The first screen, before there's a playlist: what The Player is, then Add your playlist (or copy them from
/// The Player on another device).
struct WelcomeView: View {
    @State private var adding = false
    @State private var copying = false

    var body: some View {
        GeometryReader { g in
            // The whole screen, under the clock too.
            let height = g.size.height + g.safeAreaInsets.top + g.safeAreaInsets.bottom
            ZStack(alignment: .bottom) {
                Color(white: 0.043)
                wall.frame(width: g.size.width, height: height, alignment: .top).clipped()
                LinearGradient(stops: [.init(color: Color(white: 0.043).opacity(0.25), location: 0), .init(color: Color(white: 0.043).opacity(0.35), location: 0.26),
                                       .init(color: Color(white: 0.043), location: 0.55)], startPoint: .top, endPoint: .bottom)
                VStack(spacing: 0) {
                    AppLogo(size: 84)
                    Text("All your TV\nin one place").font(.system(size: 34, weight: .heavy)).multilineTextAlignment(.center).padding(.top, 24)
                    Text("Live channels, films and series from the playlist your provider gave you.")
                        .font(.body).foregroundStyle(.white.opacity(0.78)).multilineTextAlignment(.center)
                        .frame(maxWidth: 310).padding(.top, 12)
                    VStack(spacing: 12) {
                        Button { adding = true } label: { WideButton(text: "Add your playlist") }
                        Button { copying = true } label: { WideButton(text: "Copy from another device", quiet: true) }
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 34)
                    Label("No account. Everything stays on this \(Device.word).", systemImage: "lock")
                        .font(.footnote).foregroundStyle(.white.opacity(0.66)).padding(.top, 18)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 24)
                .padding(.bottom, max(g.safeAreaInsets.bottom, 20))
                .frame(maxWidth: 520)
            }
            .ignoresSafeArea()
        }
        .environment(\.colorScheme, .dark)
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(isPresented: $adding) { AddPlaylistView(firstRun: true) }
        .navigationDestination(isPresented: $copying) { DevicesView() }
        .onAppear {
            #if DEBUG
            if UserDefaults.standard.string(forKey: "addStep") != nil { adding = true }
            #endif
        }
    }

    /// Rows of small pictures, leaning a little, fading under the words.
    private var wall: some View {
        let rows: [[SceneArt.Kind]] = [[.dune, .sea, .city, .wood, .night, .snow, .dune], [.snow, .night, .dune, .sea, .city, .wood, .sea],
                                       [.wood, .city, .snow, .night, .sea, .dune, .city], [.dune, .sea, .night, .wood, .city, .snow, .sea]]
        return VStack(spacing: 12) {
            ForEach(rows.indices, id: \.self) { i in
                HStack(spacing: 12) {
                    ForEach(rows[i].indices, id: \.self) { n in
                        SceneArt(kind: rows[i][n]).frame(width: 104, height: 152).clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
                .offset(x: i % 2 == 0 ? 0 : -52)
            }
        }
        .fixedSize()
        .rotationEffect(.degrees(-7))
        .offset(y: -64)
    }
}

/// The app's wide buttons: the main one in its colour, a second one quiet.
struct WideButton: View {
    let text: String
    var quiet = false
    var busy = false

    var body: some View {
        HStack(spacing: 10) {
            if busy { ProgressView() }
            Text(text).font(.headline).lineLimit(1).minimumScaleFactor(0.8)
        }
        .foregroundStyle(quiet ? Color.primary : .white)
        .padding(.horizontal, 16)
        .frame(maxWidth: .infinity, minHeight: 56)
        .background(quiet ? AnyShapeStyle(Color(.secondarySystemFill)) : AnyShapeStyle(Theme.accent), in: Capsule())
        .contentShape(Capsule())
    }
}
