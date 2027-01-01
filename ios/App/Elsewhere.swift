import PlayerCore
import SwiftUI

/// Search in the playlists that aren't open: their copies saved on this iPhone, read when something is typed and let go
/// when the search is left (a big list takes a lot of memory).
@MainActor
final class Elsewhere {
    static let shared = Elsewhere()

    struct Found: Identifiable, Sendable {
        let playlist: Playlist
        let items: [Channel]
        var id: String { playlist.id }
    }

    private struct Ready: Sendable {
        let list: [Channel]
        let names: NameIndex
    }

    private var made: [String: (String, Task<Ready?, Never>)] = [:]
    static let limit = 200

    private init() {
        NotificationCenter.default.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { Elsewhere.shared.forget() }
        }
    }

    func forget() {
        for m in made.values { m.1.cancel() }
        made = [:]
    }

    /// One playlist after another, [each] as its answer comes.
    func find(_ query: String, in library: Library, each: (Found) -> Void) async {
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "demoElsewhere") {
            each(Found(playlist: Playlist(id: "other", name: "Holiday TV", type: .xtream, url: ""), items: [
                Channel(id: "a", name: "Road Trip TV", group: "UK | Lifestyle", url: "x"),
                Channel(id: "b", name: "The Long Road (2023)", group: "Films | Drama", url: "x", kind: .movie),
                Channel(id: "c", name: "Desert Road", group: "Series | Arabic", url: "", kind: .series, seriesId: "1"),
            ]))
            return
        }
        #endif
        for p in library.others {
            let (stamp, read) = library.savedCopy(p)
            let work: Task<Ready?, Never>
            if let m = made[p.id], m.0 == stamp {
                work = m.1
            } else {
                work = Task.detached(priority: .userInitiated) {
                    guard let list = read(), !Task.isCancelled else { return nil }
                    return Ready(list: list, names: NameIndex(list.map(\.name), cores: 2))
                }
                made[p.id] = (stamp, work)
            }
            guard let ready = await work.value else { made[p.id] = nil; continue }
            if Task.isCancelled { return }
            let stop = StopFlag()
            // More than is shown: some may be in groups hidden or locked there.
            let hits = await withTaskCancellationHandler {
                await Task.detached(priority: .userInitiated) {
                    ready.names.find(query, limit: 2_000, stop: { stop.on }).map { ready.list[$0] }
                }.value
            } onCancel: { stop.set() }
            if Task.isCancelled { return }
            let shown = hits.filter { !$0.isSeparator && library.isShown($0, in: p) }
            if !shown.isEmpty { each(Found(playlist: p, items: Array(shown.prefix(Self.limit)))) }
        }
    }
}

/// A channel, film or series of another playlist, in Search.
struct ElsewhereRow: View {
    let channel: Channel
    let open: () -> Void

    var body: some View {
        Button(action: open) {
            HStack(spacing: 12) {
                Logo(url: channel.logo, name: channel.name, wide: channel.kind == .live)
                VStack(alignment: .leading, spacing: 2) {
                    Text(channel.shownName).lineLimit(1)
                    Text([what, channel.group].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var what: String {
        switch channel.kind {
        case .live: "Live"
        case .movie: "Film"
        case .series: "Series"
        }
    }
}

struct ElsewhereMore: Hashable {
    let playlist: Playlist
    let items: [Channel]
}

/// Asks before a saved film or episode is deleted, from wherever that was tapped (menus on many pages, over the player's
/// own page too), and says how much room it gives back.
@MainActor
enum AskDelete {
    static func download(_ id: String) {
        guard let d = DownloadCenter.shared.item(id) else { return }
        // Nothing much is lost yet.
        guard d.state == .done || d.done > 50_000_000 else { DownloadCenter.shared.delete(id); return }
        let room = ByteCountFormatter.string(fromByteCount: max(d.state == .done ? d.size : 0, d.done), countStyle: .file)
        let a = UIAlertController(title: d.state == .done ? "Delete this download?" : "Cancel this download?",
                                  message: "\(d.title)\n\(room) saved on this \(Device.word). You would have to download it again.", preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "Keep it", style: .cancel))
        a.addAction(UIAlertAction(title: d.state == .done ? "Delete" : "Cancel download", style: .destructive) { _ in
            DownloadCenter.shared.delete(id)
        })
        top?.present(a, animated: true)
    }

    #if DEBUG
    /// The question is on the screen; it is taken away.
    static func answerForTest() async -> Bool {
        try? await Task.sleep(for: .seconds(1))
        guard let a = top as? UIAlertController else { return false }
        a.dismiss(animated: false)
        return true
    }
    #endif

    private static var top: UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = (scenes.first { $0.activationState == .foregroundActive } ?? scenes.first)?.keyWindow
        var v = window?.rootViewController
        while let next = v?.presentedViewController, !next.isBeingDismissed { v = next }
        return v
    }
}
