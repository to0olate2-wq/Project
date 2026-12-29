import SwiftUI

/// The first screen, before there's a playlist: what The Player is, then Add your playlist (or copy them from
/// The Player on another device).
struct WelcomeView: View {
    @State private var adding = false
    @State private var copying = false
    @Environment(\.accessibilityReduceMotion) private var still
    /// The opening's steps: the triangle, the P round it, the mark in its place, the words.
    @State private var seen = !OpeningCover.due
    @State private var formed = !OpeningCover.due
    @State private var placed = !OpeningCover.due
    @State private var words = !OpeningCover.due

    var body: some View {
        GeometryReader { g in
            let whole = CGSize(width: g.size.width, height: g.size.height + g.safeAreaInsets.top + g.safeAreaInsets.bottom)
            VStack(alignment: .leading, spacing: 0) {
                mark(whole).padding(.top, g.safeAreaInsets.top + 14).padding(.bottom, 36)
                VStack(alignment: .leading, spacing: 0) {
                    Text("All your TV\nin one place").font(.system(size: 42, weight: .heavy)).tracking(-1).fixedSize(horizontal: false, vertical: true)
                    Text("Live channels, films and series from the playlist your provider gave you.")
                        .font(.body).foregroundStyle(.white.opacity(0.74)).fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: 330, alignment: .leading).padding(.top, 12)
                    VStack(spacing: 12) {
                        Button { adding = true } label: { WideButton(text: "Add your playlist") }
                        Button { copying = true } label: { WideButton(text: "Copy from another device", quiet: true) }
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 28)
                    Label("No account. Everything stays on this \(Device.word).", systemImage: "lock")
                        .font(.footnote).foregroundStyle(.white.opacity(0.66)).padding(.top, 18)
                }
                // The words come first: the mark takes the room they leave (a small iPhone, larger text).
                .fixedSize(horizontal: false, vertical: true)
                .layoutPriority(1)
                .opacity(words ? 1 : 0)
                .offset(y: words || still ? 0 : 26)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 24)
            .padding(.bottom, max(g.safeAreaInsets.bottom, 20))
            .frame(maxWidth: 520)
            .frame(width: whole.width, height: whole.height, alignment: .bottom)
            .background(Mark.ground)
            .coordinateSpace(.named("welcome"))
            .ignoresSafeArea()
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .environment(\.colorScheme, .dark)
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(isPresented: $adding) { AddPlaylistView(firstRun: true) }
        .navigationDestination(isPresented: $copying) { DevicesView() }
        .task { await open() }
        .onAppear {
            #if DEBUG
            if UserDefaults.standard.string(forKey: "addStep") != nil { adding = true }
            #endif
        }
    }

    /// The mark, as large as the room over the words lets it; it comes from the screen's middle, small.
    private func mark(_ whole: CGSize) -> some View {
        GeometryReader { m in
            let f = m.frame(in: .named("welcome"))
            MarkView(seen: seen ? 1 : 0, formed: formed ? 1 : 0)
                .scaleEffect(placed || f.height < 1 ? 1 : 155 / f.height, anchor: Mark.heart)
                .offset(x: placed ? 0 : whole.width / 2 + 6 - (f.minX + f.width * Mark.heart.x),
                        y: placed ? 0 : whole.height * 0.474 - (f.minY + f.height * Mark.heart.y))
        }
        .aspectRatio(Mark.aspect, contentMode: .fit)
        .frame(maxWidth: .infinity, maxHeight: 360, alignment: .topLeading)
    }

    private func open() async {
        guard OpeningCover.due else { return }
        OpeningCover.due = false
        if still {
            placed = true
            formed = true
            withAnimation(.easeOut(duration: 0.3)) { seen = true; words = true }
            return
        }
        withAnimation(.easeOut(duration: 0.22)) { seen = true }
        try? await Task.sleep(for: .milliseconds(180))
        withAnimation(.easeOut(duration: 0.4)) { formed = true }
        try? await Task.sleep(for: .milliseconds(720))
        withAnimation(.smooth(duration: 0.55)) { placed = true }
        try? await Task.sleep(for: .milliseconds(200))
        withAnimation(.easeOut(duration: 0.45)) { words = true }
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
