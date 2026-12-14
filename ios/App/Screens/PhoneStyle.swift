import PlayerCore
import SwiftUI

/// A coloured rounded square with a symbol, as the iPhone's own Settings shows beside each row.
struct IconTile: View {
    let symbol: String
    let color: Color
    var size: CGFloat = 29

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: size * 0.52, weight: .semibold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(color.gradient, in: RoundedRectangle(cornerRadius: size * 0.24, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// One line of a "what's in it" list, as Apple's own apps show the first time they open.
struct FeatureRow: View {
    let symbol: String
    let title: String
    let text: String

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            Image(systemName: symbol)
                .font(.system(size: 28, weight: .medium))
                .foregroundStyle(Theme.accent)
                .frame(width: 44)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline)
                Text(text)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
    }
}

/// The app's picture, rounded as on the Home Screen.
struct AppLogo: View {
    var size: CGFloat = 88

    var body: some View {
        Image("AppLogo")
            .resizable()
            .aspectRatio(contentMode: .fit)
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.225, style: .continuous))
            .shadow(color: .black.opacity(0.35), radius: 14, y: 6)
            .accessibilityHidden(true)
    }
}

/// A label on the left and what's typed on the right, as the iPhone's Mail asks for an account's details.
struct FormField: View {
    let label: String
    @Binding var text: String
    var prompt = ""
    var secure = false
    @State private var showing = false

    var body: some View {
        HStack(spacing: 12) {
            Text(label)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .frame(width: 92, alignment: .leading)
            if secure && !showing {
                SecureField(label, text: $text, prompt: Text(prompt))
            } else {
                TextField(label, text: $text, prompt: Text(prompt))
            }
            if secure {
                Button {
                    showing.toggle()
                } label: {
                    Image(systemName: showing ? "eye.slash" : "eye").foregroundStyle(.secondary)
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(showing ? "Hide password" : "Show password")
            }
        }
    }
}

extension Playlist {
    /// What kind of playlist it is, in a word or two.
    var kindTitle: String {
        if isCombined { return "Combined" }
        if isPortal { return "MAC portal" }
        switch type {
        case .xtream: return "Xtream login"
        case .m3uURL: return "M3U link"
        case .m3uFile: return "M3U file"
        }
    }

    var tileSymbol: String {
        if isCombined { return "square.stack.3d.up.fill" }
        if isPortal { return "tv.and.mediabox.fill" }
        switch type {
        case .xtream: return "person.badge.key.fill"
        case .m3uURL: return "link"
        case .m3uFile: return "doc.fill"
        }
    }

    var tileColor: Color {
        if isCombined { return .indigo }
        if isPortal { return .teal }
        switch type {
        case .xtream: return .blue
        case .m3uURL: return .green
        case .m3uFile: return .orange
        }
    }
}
