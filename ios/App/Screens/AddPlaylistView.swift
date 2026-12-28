import PlayerCore
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Adds a playlist on one page: paste what the provider sent and it fills in by itself, or type it. It is loaded before it
/// is saved, so a wrong address or login is said straight away, and while it loads the page shows what is coming in.
struct AddPlaylistView: View {
    var firstRun = false
    /// A file opened with The Player from another app.
    var initialFile: URL?
    @Environment(\.dismiss) private var dismiss
    @Environment(Library.self) private var library

    enum Way: String, CaseIterable, Identifiable, Hashable {
        case xtream, m3u, file, portal
        var id: String { rawValue }

        var title: String {
            switch self {
            case .xtream: return "Login"
            case .m3u: return "Link"
            case .file: return "File"
            case .portal: return "Portal"
            }
        }

        var help: String {
            switch self {
            case .xtream: return "The server, username and password from your provider. Most send these."
            case .m3u: return "One long link, usually ending in .m3u or with get.php in it."
            case .file: return "An .m3u or .m3u8 file from Files, iCloud Drive or a download. A copy is kept in The Player."
            case .portal: return "The portal address and the MAC address your provider activated."
            }
        }
    }

    @State private var way = Way.xtream
    @State private var name = ""
    @State private var server = ""
    @State private var username = ""
    @State private var password = ""
    @State private var link = ""
    @State private var mac = ""
    @State private var epg = ""
    @State private var guideShown = false
    @State private var problem: String?
    /// What the pasted message gave ("Filled in from what you pasted").
    @State private var pasted: String?
    @State private var picking = false
    @State private var file: URL?
    @State private var work: Task<Void, Never>?
    /// It is in: what to show of it.
    @State private var chooses = false

    var body: some View {
        Group {
            if chooses {
                ChooseGroupsView(firstTime: true) { dismiss() }
            } else if work != nil {
                LoadingPlaylistPage(name: title) { stop() }
            } else {
                form
            }
        }
        .animation(.easeOut(duration: 0.2), value: work != nil)
        .navigationBarBackButtonHidden(work != nil || chooses)
        .interactiveDismissDisabled(work != nil)
        .onAppear {
            if let initialFile, file == nil {
                way = .file
                file = initialFile
                if name.isBlank { name = initialFile.deletingPathExtension().lastPathComponent }
            }
            #if DEBUG
            if let step = UserDefaults.standard.string(forKey: "addStep") {
                if let w = Way(rawValue: step) { way = w }
                if step == "loading" {
                    name = "Sample TV"
                    var s = LoadStory()
                    s.take(.connected(ends: 1_830_000_000_000))
                    s.take(.done(.live, count: 34_812, groups: 612))
                    s.take(.coming(.movie, 21_460))
                    library.story = s
                    work = Task { try? await Task.sleep(for: .seconds(60)) }
                }
            }
            #endif
        }
    }

    private var form: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Add your playlist").font(.largeTitle.bold())
                    Text("Paste the message or link your provider sent and it fills in by itself.").foregroundStyle(.secondary)
                }
                PasteBox { take($0) }.frame(height: 58)
                if let pasted {
                    Label(pasted, systemImage: "checkmark.circle.fill").font(.callout.weight(.medium)).foregroundStyle(.green)
                }
                HStack(spacing: 12) {
                    line
                    Text("or type it").font(.footnote).foregroundStyle(.secondary).fixedSize()
                    line
                }
                Picker("What your provider sent", selection: $way) {
                    ForEach(Way.allCases) { w in Text(w.title).tag(w) }
                }
                .pickerStyle(.segmented)
                VStack(alignment: .leading, spacing: 8) {
                    box { details }
                    Text(way.help).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 16)
                }
                box {
                    row { FormField(label: "Name", text: $name, prompt: "My TV").textInputAutocapitalization(.words) }
                    if guideShown {
                        Divider().padding(.leading, 16)
                        row {
                            FormField(label: "TV guide", text: $epg, prompt: "Your provider's").keyboardType(.URL).textInputAutocapitalization(.never)
                        }
                    }
                }
                if !guideShown {
                    Button("Use another TV guide") { withAnimation { guideShown = true } }
                        .font(.subheadline.weight(.medium)).padding(.horizontal, 16).frame(minHeight: 36)
                }
                if let problem {
                    Label(problem, systemImage: "exclamationmark.triangle.fill").font(.callout).foregroundStyle(.red)
                        .padding(14).frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.red.opacity(0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 6)
            .padding(.bottom, 24)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
        .background(Color(.systemGroupedBackground))
        .autocorrectionDisabled()
        .scrollDismissesKeyboard(.interactively)
        .onSubmit { if ready { add() } }
        .safeAreaInset(edge: .bottom) {
            Button(action: add) { WideButton(text: "Add playlist").opacity(ready ? 1 : 0.45) }
                .buttonStyle(.plain)
                .disabled(!ready)
                .padding(.horizontal, 16).padding(.vertical, 10)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
                .background(Color(.systemGroupedBackground).opacity(0.94))
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !firstRun {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: Self.playlistTypes) { result in
            switch result {
            case .success(let url):
                file = url
                if name.isBlank { name = url.deletingPathExtension().lastPathComponent }
            case .failure(let e):
                problem = e.localizedDescription
            }
        }
    }

    private var line: some View { Rectangle().fill(Color(.separator)).frame(height: 1) }

    private func box<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        VStack(spacing: 0) { content() }
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func row<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        content().padding(.horizontal, 16).frame(minHeight: 54)
    }

    @ViewBuilder private var details: some View {
        switch way {
        case .xtream:
            row {
                FormField(label: "Server", text: $server, prompt: "http://example.com:8080")
                    .keyboardType(.URL).textContentType(.URL).textInputAutocapitalization(.never)
            }
            Divider().padding(.leading, 16)
            row {
                FormField(label: "Username", text: $username, prompt: "Required").textContentType(.username).textInputAutocapitalization(.never)
            }
            Divider().padding(.leading, 16)
            row {
                FormField(label: "Password", text: $password, prompt: "Required", secure: true)
                    .textContentType(.password).textInputAutocapitalization(.never)
            }
        case .m3u:
            TextField("http://…", text: $link, axis: .vertical)
                .keyboardType(.URL).textInputAutocapitalization(.never).lineLimit(2...5)
                .padding(16)
        case .file:
            Button {
                picking = true
            } label: {
                row {
                    HStack {
                        Label(file?.lastPathComponent ?? "Choose a file", systemImage: file == nil ? "folder" : "doc.fill")
                        Spacer()
                        if file != nil { Text("Change").foregroundStyle(.secondary) }
                    }
                }
                .contentShape(Rectangle())
            }
        case .portal:
            row {
                FormField(label: "Portal", text: $server, prompt: "http://example.com/c/").keyboardType(.URL).textInputAutocapitalization(.never)
            }
            Divider().padding(.leading, 16)
            row {
                FormField(label: "MAC", text: $mac, prompt: "00:1A:79:…").font(.body.monospaced()).textInputAutocapitalization(.characters)
            }
        }
    }

    private func take(_ text: String) {
        problem = nil
        pasted = nil
        switch FoundLogin.find(in: text) {
        case let .xtream(s, u, p):
            way = .xtream
            (server, username, password) = (s, u, p)
            pasted = "Your login is filled in"
        case let .link(l):
            way = .m3u
            link = l
            pasted = "Your link is filled in"
        case let .portal(u, m):
            way = .portal
            (server, mac) = (u, m)
            pasted = "Your portal is filled in"
        case nil:
            problem = "There was no login or link in what you copied. Copy the whole message from your provider and paste again, or type it below."
        }
    }

    private var ready: Bool {
        switch way {
        case .xtream: return !server.isBlank && !username.isBlank && !password.isEmpty
        case .m3u: return !link.isBlank
        case .file: return file != nil
        case .portal: return !server.isBlank && Portal.normalizeMac(mac) != nil
        }
    }

    private var title: String { name.isBlank ? "My TV" : name.trimmed }

    private func stop() {
        work?.cancel()
        work = nil
    }

    private func add() {
        guard work == nil, ready else { return }
        problem = nil
        let id = UUID().uuidString.lowercased()
        let given: Playlist
        switch way {
        case .xtream:
            given = Playlist(id: id, name: title, type: .xtream, url: server.trimmed,
                         username: username.trimmed, password: password, epgUrl: epg.trimmed)
        case .m3u:
            given = Playlist(id: id, name: title, type: .m3uURL, url: link.trimmed, epgUrl: epg.trimmed)
        case .file:
            guard file != nil else { return }
            given = Playlist(id: id, name: title, type: .m3uFile, url: "", epgUrl: epg.trimmed)
        case .portal:
            given = Playlist(id: id, name: title, type: .m3uURL, url: server.trimmed,
                         epgUrl: epg.trimmed, userAgent: Portal.magUA, mac: Portal.normalizeMac(mac) ?? mac.trimmed)
        }
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        let picked = given.type == .m3uFile ? file : nil, dir = library.dir
        work = Task {
            var p = given
            if let picked {
                do {
                    p.url = try await Library.keepFile(picked, id: id, in: dir)
                } catch {
                    if Task.isCancelled { return }
                    work = nil
                    problem = "Couldn't read that file: \(error.localizedDescription)"
                    return
                }
            }
            do {
                try Task.checkCancellation()
                try await library.add(p)
                let many = Kind.allCases.reduce(0) { $0 + library.allGroups($1).count } >= 5
                if firstRun {
                    library.choosing = many
                } else if many {
                    chooses = true
                } else {
                    dismiss()
                }
                work = nil
            } catch {
                if p.type == .m3uFile { library.dropFile(p) }
                if Task.isCancelled { return }
                work = nil
                problem = error.localizedDescription
            }
        }
    }

    /// .m3u and .m3u8 files (iOS knows .m3u8 as a playlist type; .m3u by its extension), and plain text.
    static let playlistTypes: [UTType] = {
        var t: [UTType] = [.m3uPlaylist, .plainText]
        for ext in ["m3u", "m3u8"] { if let u = UTType(filenameExtension: ext) { t.append(u) } }
        return t
    }()
}

/// The iPhone's own Paste button, as wide as the page (it pastes without asking for permission).
private struct PasteBox: UIViewRepresentable {
    let got: (String) -> Void

    func makeUIView(context: Context) -> Holder {
        let v = Holder()
        v.got = got
        return v
    }

    func updateUIView(_ v: Holder, context: Context) { v.got = got }

    final class Holder: UIView {
        var got: (String) -> Void = { _ in }
        private let button: UIPasteControl

        override init(frame: CGRect) {
            let c = UIPasteControl.Configuration()
            c.displayMode = .iconAndLabel
            c.cornerStyle = .fixed
            c.cornerRadius = 18
            c.baseBackgroundColor = UIColor(Theme.accent).withAlphaComponent(1)
            c.baseForegroundColor = .white
            button = UIPasteControl(configuration: c)
            super.init(frame: frame)
            pasteConfiguration = UIPasteConfiguration(acceptableTypeIdentifiers: [UTType.plainText.identifier, UTType.url.identifier])
            button.target = self
            addSubview(button)
        }

        required init?(coder: NSCoder) { nil }

        override func layoutSubviews() {
            super.layoutSubviews()
            button.frame = bounds
        }

        override func paste(itemProviders: [NSItemProvider]) {
            guard let p = itemProviders.first(where: { $0.canLoadObject(ofClass: String.self) }) else { return }
            _ = p.loadObject(ofClass: String.self) { [weak self] s, _ in
                guard let s else { return }
                DispatchQueue.main.async { self?.got(s) }
            }
        }
    }
}

// MARK: While it comes in

/// The page while a playlist is being added: what is here, what is coming and how many so far, until it opens.
struct LoadingPlaylistPage: View {
    let name: String
    let cancel: () -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                AppLogo(size: 84).padding(.top, 44)
                Text("Getting \(name) ready").font(.title.bold()).multilineTextAlignment(.center).padding(.top, 26)
                LoadingRows().padding(.top, 8)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 20)
            .frame(maxWidth: 520)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Color(.systemGroupedBackground))
        .safeAreaInset(edge: .bottom) {
            Button("Cancel", action: cancel).font(.headline).foregroundStyle(Theme.accent).frame(maxWidth: .infinity, minHeight: 50)
                .background(Color(.systemGroupedBackground))
        }
    }
}

/// The bar and the rows: connected, live channels, films, series, the TV guide.
struct LoadingRows: View {
    @Environment(Library.self) private var library

    var body: some View {
        let s = library.story ?? LoadStory()
        VStack(spacing: 0) {
            Text(now(s)).foregroundStyle(.secondary).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(Color(.tertiarySystemFill))
                    Capsule().fill(Theme.accent).frame(width: max(8, g.size.width * s.fraction))
                }
            }
            .frame(height: 8)
            .animation(.easeOut(duration: 0.4), value: s.fraction)
            .padding(.top, 24)
            .accessibilityElement()
            .accessibilityLabel("Loading")
            .accessibilityValue("\(Int(s.fraction * 100)) percent")
            VStack(spacing: 0) {
                row(s.connected ? .done : .now, s.connected ? "Connected" : "Connecting", line: connectedLine(s), count: nil)
                ForEach(LoadStory.order, id: \.self) { k in
                    Divider().padding(.leading, 60)
                    let r = s.rows[k] ?? LoadStory.Row()
                    row(r.state == .waiting && s.together != nil ? .now : r.state, Self.title(k), line: Self.line(r, one: s.together != nil),
                        count: r.count > 0 || r.state == .done ? r.count : nil)
                }
                Divider().padding(.leading, 60)
                row(.waiting, "TV guide", line: "Comes after it opens", count: nil)
            }
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(.top, 24)
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
    }

    private func now(_ s: LoadStory) -> String {
        if s.opening { return "Putting it in order…" }
        if let n = s.together { return n > 0 ? "\(n.formatted()) read so far" : "Reading the playlist…" }
        if !s.connected { return "Asking your provider…" }
        for k in LoadStory.order where s.rows[k]?.state == .now {
            let n = s.rows[k]?.count ?? 0
            return n > 0 ? "\(Self.title(k)), \(n.formatted()) so far" : "\(Self.title(k))…"
        }
        return "Almost there…"
    }

    private func connectedLine(_ s: LoadStory) -> String {
        if let e = s.ends, e > 0 { return "Active until " + Date(timeIntervalSince1970: Double(e) / 1000).formatted(.dateTime.day().month(.abbreviated).year()) }
        return s.connected ? "Your provider answered" : "Asking your provider"
    }

    static func title(_ k: Kind) -> String { k == .live ? "Live channels" : k == .movie ? "Films" : "Series" }

    private static func line(_ r: LoadStory.Row, one: Bool) -> String {
        switch r.state {
        case .done: r.count == 0 ? "None in this playlist" : r.groups == 1 ? "1 group" : "\(r.groups) groups"
        case .now: "Coming in…"
        case .waiting: one ? "Coming in…" : "Next"
        }
    }

    private func row(_ state: LoadStory.State, _ title: String, line: String, count: Int?) -> some View {
        HStack(spacing: 14) {
            LoadMark(state: state)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline)
                Text(line).font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if let count { Text(count.formatted()).font(.headline).monospacedDigit().contentTransition(.numericText()).lineLimit(1).fixedSize() }
        }
        .foregroundStyle(state == .waiting ? .secondary : .primary)
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .frame(minHeight: 66)
        .accessibilityElement(children: .combine)
    }
}

private struct LoadMark: View {
    let state: LoadStory.State
    @State private var turning = false

    var body: some View {
        ZStack {
            switch state {
            case .done:
                Circle().fill(.green)
                Image(systemName: "checkmark").font(.system(size: 14, weight: .black)).foregroundStyle(.white)
            case .now:
                Circle().stroke(Color(.tertiarySystemFill), lineWidth: 4)
                Circle().trim(from: 0, to: 0.35).stroke(Theme.accent, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                    .rotationEffect(.degrees(turning ? 360 : 0))
                    .animation(.linear(duration: 0.9).repeatForever(autoreverses: false), value: turning)
                    .onAppear { turning = true }
            case .waiting:
                Circle().stroke(Color(.tertiarySystemFill), lineWidth: 3)
            }
        }
        .frame(width: state == .done ? 30 : 26, height: state == .done ? 30 : 26)
        .frame(width: 30, height: 30)
    }
}

/// On a page that is still empty because its playlist is coming in.
struct WaitingView: View {
    let text: String
    @Environment(Library.self) private var library

    var body: some View {
        if library.story != nil {
            LoadingRows().padding(.horizontal, 16).frame(maxWidth: 520).frame(maxWidth: .infinity)
        } else {
            ProgressView(text).frame(maxWidth: .infinity)
        }
    }
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    var isBlank: Bool { trimmed.isEmpty }
}
