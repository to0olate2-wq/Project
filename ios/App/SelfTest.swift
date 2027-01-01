#if DEBUG
import PlayerCore
import SwiftUI

/// "-selfTest YES", for the checks on GitHub: goes through what the app does, with the app's own functions and pages,
/// against the made-up provider (scripts/test-provider.py, which allows one connection as many subscriptions do), and
/// writes what worked and what didn't (Documents/selftest.txt).
@MainActor
enum SelfTest {
    /// The player's page that is open.
    static var screen: PlayerScreen?
    private static var lines: [String] = []
    private static let base = "http://127.0.0.1:8090"

    private static func say(_ ok: Bool, _ what: String, _ more: String = "") {
        lines.append((ok ? "PASS  " : "FAIL  ") + what + (more.isEmpty ? "" : "  (\(more))"))
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("selftest.txt")
        try? lines.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }

    /// "-raceForTest YES": two threads count in the same place without a lock, to see that the thread checker tells of it.
    nonisolated static func race() {
        guard UserDefaults.standard.bool(forKey: "raceForTest") else { return }
        final class Box: @unchecked Sendable { var n = 0 }
        let same = Box()
        for _ in 0 ..< 2 { Thread.detachNewThread { for _ in 0 ..< 2_000_000 { same.n += 1 } } }
        Thread.sleep(forTimeInterval: 3)
        FileHandle.standardError.write(Data("two threads counted to \(same.n) of 4000000\n".utf8))
    }

    /// Waits for [ok], [seconds] at most; how long it took, or nil.
    private static func wait(_ seconds: Double, _ ok: () -> Bool) async -> Int? {
        let t = Date()
        while Date().timeIntervalSince(t) < seconds {
            if ok() { return Int(Date().timeIntervalSince(t) * 1000) }
            try? await Task.sleep(for: .milliseconds(50))
        }
        return nil
    }

    private static func ask(_ path: String) async -> String {
        guard let u = URL(string: base + path), let (d, _) = try? await URLSession.shared.data(from: u) else { return "" }
        return String(decoding: d, as: UTF8.self)
    }

    private static func pause(_ s: Double) async { try? await Task.sleep(for: .seconds(s)) }

    /// The picture is moving.
    private static func moving() -> Bool { screen.map { $0.started && $0.holder.model.positionMs > 0 } ?? false }

    static func run(_ library: Library) async {
        if UserDefaults.standard.bool(forKey: "zapTest") { await zaps(library); return }
        if UserDefaults.standard.bool(forKey: "stageTest") { await stages(library); return }
        if UserDefaults.standard.bool(forKey: "syncTest") { await syncs(library); return }
        guard UserDefaults.standard.bool(forKey: "selfTest") else { return }
        // MARK: A playlist
        say(true, "it began")
        let p = Playlist(id: "selftest", name: "Self test", type: .xtream, url: base, username: "u", password: "p")
        do { try await library.add(p) } catch { say(false, "add an Xtream playlist", error.localizedDescription); return }
        say(library.items(.live).count == 8 && library.items(.movie).count == 30 && library.items(.series).count == 3, "add an Xtream playlist",
            "\(library.items(.live).count) channels, \(library.items(.movie).count) films, \(library.items(.series).count) series")
        guard let one = library.items(.live).first, let film = library.items(.movie).first, let show = library.items(.series).first else {
            say(false, "the lists have something"); return
        }
        var t = await wait(20) { library.nowPlaying(one) != nil }
        say(t != nil, "TV guide from the provider", "\(t ?? -1) ms, on now: \(library.nowPlaying(one)?.title ?? "nothing")")
        await pause(2)
        let asked = await ask("/admin/count?guide")
        library.open(p)
        t = await wait(10) { !library.opening && library.nowPlaying(one) != nil && !library.channels.isEmpty }
        await pause(2)
        let askedAfter = await ask("/admin/count?guide")
        say(t != nil && asked == askedAfter, "open again: lists and guide from this iPhone", "\(t ?? -1) ms, guide downloads \(asked) then \(askedAfter)")
        library.open(p)
        await library.ready()
        // The provider answers for everything but the films: the ones here must stay.
        _ = await ask("/admin/nofilms?on")
        library.open(p, refresh: true)
        await pause(1)
        t = await wait(40) { library.loading == nil && !library.opening }
        say(t != nil && library.items(.movie).count == 30 && library.items(.live).count == 8, "a refresh the provider answers only half of keeps the films",
            "\(t ?? -1) ms, \(library.items(.movie).count) films")
        _ = await ask("/admin/nofilms?off")

        // MARK: Live TV
        ZapTimes.begin()
        library.request(one)
        t = await wait(25) { moving() }
        say(t != nil, "a live channel plays", "\(t ?? -1) ms to the picture, \(PlayState.startedIn ?? -1) by the app's own clock. \(ZapTimes.line())")
        await pause(3)
        let refusedBefore = await ask("/admin/count?refused")
        let r = RecordCenter.shared.recordNow(p, one, nil, until: nowMs() + 10 * 60_000)
        t = await wait(15) { RecordCenter.shared.recording(r?.id ?? "")?.size ?? 0 > 0 || fileSize(r) > 200_000 }
        let refusedAfter = await ask("/admin/count?refused")
        say(t != nil && refusedBefore == refusedAfter, "record the channel being watched, on its one connection",
            "\(fileSize(r)) bytes, refusals \(refusedBefore) then \(refusedAfter)")
        say(moving(), "the channel goes on playing while it records")

        if let s = screen {
            s.goSmall()
            t = await wait(20) { s.holder.model is AppleModel && s.holder.model.positionMs > 0 && s.holder.model.playing }
            let at = s.holder.model.positionMs
            await pause(4)
            let on = s.holder.model.positionMs
            say(t != nil && s.holder.model is AppleModel && on - at > 2_000, "the channel in Apple's player, for the small window",
                "\(t ?? -1) ms, moved \(on - at) ms in 4 s")
            s.backFromSmall(nil)
            t = await wait(15) { !(s.holder.model is AppleModel) && moving() }
            say(t != nil, "and back in the big one", "\(t ?? -1) ms")
            s.jump(-10)
            t = await wait(10) { moving() && s.shift.map { $0.behind(s.holder.model.positionMs) > 7_000 } == true }
            say(t != nil, "ten seconds back in live TV")
            s.goLive()
            t = await wait(10) { moving() && s.shift.map { $0.behind(s.holder.model.positionMs) < 6_000 } == true }
            say(t != nil, "and live again")
        }

        // MARK: The connection lost
        _ = await ask("/admin/cut?seconds=25")
        let before = screen?.holder.model.positionMs ?? 0
        // Longer than the cut: what the buffer still held would look like coming back.
        await pause(27)
        t = await wait(60) { moving() && (screen?.holder.model.playing ?? false) && (screen?.holder.model.positionMs ?? 0) != before && screen?.gaveUp == false && screen?.shift?.receiving == true }
        let a = screen?.holder.model.positionMs ?? 0
        await pause(3)
        let b = screen?.holder.model.positionMs ?? 0
        say(t != nil && b != a, "the provider cut the channel off for 25 s: it comes back by itself", "\((t ?? -27_001) + 27_000) ms, then moved \(b - a) ms in 3 s")

        if let r {
            RecordCenter.shared.stop(r.id)
            t = await wait(10) { RecordCenter.shared.recording(r.id)?.state != .recording }
            let done = RecordCenter.shared.recording(r.id)
            say(done?.state == .done && RecordCenter.shared.playable(done!) != nil, "the recording is kept", "\(done?.size ?? 0) bytes. \(done?.note ?? "")")
        }

        // MARK: Changing channel
        screen?.step(1)
        await pause(1)
        t = await wait(25) { screen?.current.id != one.id && moving() }
        say(t != nil, "the next channel", "\((t ?? -1_001) + 1_000) ms")
        let third = library.items(.live)[2]
        library.play(id: third.id)
        t = await wait(25) { screen?.current.id == third.id && moving() }
        say(t != nil, "a reminder's channel opens in the player that is open")

        let place = await januarys(library)
        await channelSubtitles(library)

        // MARK: What the iPhone does to the sound, and to an app put to sleep
        if let m = screen?.holder.model {
            SoundWatch.shared.interruption(.began, resumes: false)
            t = await wait(5) { !m.playing }
            SoundWatch.shared.interruption(.ended, resumes: true)
            let t2 = await wait(8) { m.playing }
            say(t != nil && t2 != nil, "a call pauses it, and it goes on afterwards", "\(t ?? -1) and \(t2 ?? -1) ms")
            SoundWatch.shared.unplugged()
            t = await wait(5) { !m.playing }
            await pause(3)
            say(t != nil && !m.playing, "headphones pulled out: paused, and it stays so")
            m.resume()
            _ = await wait(5) { m.playing }
        }
        LocalStream.shared.breakForTest()
        let before2 = screen?.current.id
        screen?.step(1)
        await pause(0.5)
        t = await wait(25) { screen?.current.id != before2 && moving() }
        say(t != nil && (t ?? 99_999) < 9_000 && screen?.shift != nil, "the first channel after iOS put the app to sleep", "\((t ?? -501) + 500) ms, through the buffer: \(screen?.shift != nil)")

        // MARK: Closed, it goes on in the bar
        let refusedThen = await ask("/admin/count?refused")
        let same = screen?.holder.model
        screen?.close()
        screen = nil
        await pause(3)
        let small = MiniPlayer.shared
        let was = small.carry?.model.positionMs ?? 0
        await pause(3)
        let goesOn = (small.carry?.model.positionMs ?? 0) - was
        say(small.on && small.carry?.model === same && goesOn > 1_500, "closed, the channel goes on in the bar with the same player", "moved \(goesOn) ms in 3 s")
        small.open(library)
        t = await wait(10) { screen != nil && screen?.holder.model === same && moving() }
        let refusedNow = await ask("/admin/count?refused")
        say(t != nil && !small.on && refusedNow == refusedThen, "the bar tapped: full screen again, never opened anew", "\(t ?? -1) ms, refusals \(refusedThen) then \(refusedNow)")
        screen?.close()
        screen = nil
        await pause(2)
        small.close()
        say(!small.on, "the bar closed")
        await pause(3)
        if let place {
            await LastPlace.restore(place, library)
            t = await wait(25) { screen?.current.id == place.playing?.id && moving() }
            say(t != nil, "opened again after iOS closed it: the channel that was on", "\(t ?? -1) ms")
            screen?.close()
            screen = nil
            await pause(2)
            small.close()
            await pause(3)
        }

        // MARK: Films and series
        library.request(film)
        t = await wait(25) { moving() }
        say(t != nil, "a film plays", "\(t ?? -1) ms")
        await pause(3)
        let cardShown = ReminderCard.shared.came(channel: library.items(.live)[0].id, playlist: nil, title: "Test match", startsIn: 0)
        say(cardShown && ReminderCard.shared.ask?.counts == false, "a reminder during a film only asks")
        ReminderCard.shared.stay()
        if let m = screen?.holder.model {
            say(m.subtitleTracks.count >= 2 && !m.audioTracks.isEmpty, "its subtitles and sound are listed", m.subtitleTracks.map(\.label).joined(separator: ", "))
            m.seek(ms: 60_000)
            t = await wait(10) { m.positionMs > 60_500 && m.positionMs < 75_000 }
            say(t != nil, "jump to a minute in")
            if let s2 = m.subtitleTracks.last {
                m.pickSubtitle(s2.id)
                t = await wait(5) { m.subtitleTrack == s2.id }
                say(t != nil, "choose subtitles")
            }
            m.pause()
            t = await wait(5) { !m.playing }
            m.resume()
            let t2 = await wait(5) { m.playing }
            say(t != nil && t2 != nil, "pause and carry on")
        }
        if let m = screen?.holder.model {
            m.resume()
            _ = await wait(5) { m.playing }
            screen?.hurry(true)
            await pause(1)
            let fast = m.rate, a = m.positionMs
            await pause(4)
            let moved = m.positionMs - a
            screen?.hurry(false)
            await pause(0.5)
            say(fast == 2 && moved > 5_500 && m.rate == 1, "a finger held on a film: double speed, then as before", "\(moved) ms in 4 s, then \(m.rate)×")
        }

        // MARK: Played to its end, and cut off in the middle
        if let m = screen?.holder.model, m.clock.length > 0 {
            let open = LivePreviewGate.shared.playersOpen
            m.seek(ms: m.clock.length - 4_000)
            t = await wait(25) { LivePreviewGate.shared.playersOpen < open }
            await pause(1)
            say(t != nil && library.watch(film)?.done == true, "at the film's end the player closes and it counts as watched", "\(t ?? -1) ms")
            if t == nil { screen?.dismiss() }
        }
        screen = nil
        await pause(2)
        let second = library.items(.movie)[1]
        _ = await ask("/admin/cutfilm?on")
        library.request(second)
        t = await wait(25) { moving() }
        if t != nil, let m = screen?.holder.model {
            let cut = await wait(90) { m.failed || m.ended }
            let said = "\(m.failed ? "cut" : "ended") at \(m.positionMs)"
            // (The test's film is two minutes long: with two minutes left or less a film counts as watched, once the player lets go of it.)
            let marked = m.ended || library.watch(second)?.done == true && m.clock.length > 130_000
            _ = await ask("/admin/cutfilm?off")
            t = await wait(60) { moving() && screen?.holder.model !== m }
            let place = screen?.holder.model.positionMs ?? 0
            say(cut != nil && !marked && t != nil && place > 15_000, "a film the server cuts in the middle: not taken for watched, and it goes on there",
                "\(said) after \(cut ?? -1) ms, back in \(t ?? -1) ms at \(place) ms, taken for watched: \(marked)")
        } else {
            say(false, "the film to be cut opens")
            _ = await ask("/admin/cutfilm?off")
        }
        screen?.dismiss()
        screen = nil
        await pause(2)
        library.stopped(film, at: 600_000, of: 3_600_000, ended: false)
        say(library.continueWatching(.movie).contains { $0.0.id == film.id } && library.resumeAt(film) == 600_000, "Continue watching keeps a film's place")
        library.setWatched(film, true)
        say(!library.continueWatching(.movie).contains { $0.0.id == film.id } && library.watch(film)?.done == true, "marked as watched, it leaves the row")

        var info = try? await library.seriesInfo(show)
        info?.belong(to: show.seriesId)
        let eps = info?.seasons.flatMap(\.episodes) ?? []
        say(eps.count == 6, "a series' episodes", "\(eps.count)")
        if eps.count > 1 {
            library.stopped(eps[0], at: 600_000, of: 3_600_000, ended: false)
            library.episodes = []
            if let (ep, _) = library.continueWatching(.series).first {
                await library.loadEpisodes(for: ep)
                say(library.nextEpisode(after: ep)?.id == eps[1].id, "the next episode, when opened from Continue watching")
            } else {
                say(false, "an episode in Continue watching")
            }
        }
        let details = await library.filmInfo(film)
        say(details?.plot.isEmpty == false, "a film's story and cast")

        // MARK: Lists
        library.toggleFavorite(one)
        Disk.flush()
        say(library.favorites(.live).map(\.id) == [one.id], "favourites")
        let found = await library.find(.live, "test two", limit: 5)
        say(found.count == 1, "search", found.first?.name ?? "nothing")
        let group = library.groups(.live)[0], all = library.items(.live).count
        library.setHidden(.live, group, true)
        let fewer = library.items(.live).count
        library.setHidden(.live, group, false)
        say(fewer < all && library.items(.live).count == all, "hide a group and show it again", "\(all), \(fewer)")
        // "What do you want to see?", as its page does it: films off, series and live as they were, then on again.
        let pick = GroupChoice(), sizes = Kind.allCases.map { library.items($0).count }
        pick.read(library)
        if let films = pick.kinds.first(where: { $0.kind == .movie }) {
            pick.set(.movie, films.groups, on: false)
            pick.save(library)
            let off = Kind.allCases.map { library.items($0).count }
            say(off == [sizes[0], 0, sizes[2]] && library.isOff(.movie) && !library.isOff(.series), "films off, series and live untouched", "\(sizes) then \(off)")
            pick.set(.movie, films.groups, on: true)
            pick.save(library)
            say(Kind.allCases.map { library.items($0).count } == sizes && Prefs.shared.settings.hiddenGroups[library.currentId ?? ""] == nil, "films back as they were")
        } else { say(false, "films off, series and live untouched", "no film groups") }
        Prefs.shared.settings.pin = "1234"
        library.setLocked(group, true)
        say(library.openItems(.live, group).isEmpty && ChannelSource.group(group).channels(library).isEmpty && !library.isShown(one) || library.groupItems(.live, group).first?.group != one.group,
            "a locked group shows nowhere without the PIN")
        library.setLocked(group, false)
        Prefs.shared.settings.pin = ""
        let v = Prefs.shared.settingsVersion
        Prefs.shared.settings.subSize = Prefs.shared.settings.subSize == 1 ? 2 : 1
        say(Prefs.shared.settingsVersion == v, "a subtitle size doesn't make the lists again")
        library.setEdit(one, ChannelEdit(name: "Renamed", logo: ""))
        say(library.channel(id: one.id)?.name == "Renamed", "rename a channel")
        library.setEdit(one, ChannelEdit(name: "", logo: ""))
        if let data = try? library.backupWork(device: "Test", password: "secret")(), let back = try? Backup.read(data, password: "secret") {
            say(back.snapshot.playlists.count == 1, "a backup with a password, read back")
        } else {
            say(false, "a backup with a password, read back")
        }

        // MARK: The other playlists
        let other = Playlist(id: "selftest2", name: "Second", type: .xtream, url: base, username: "u", password: "p")
        do {
            try await library.add(other)
            var elsewhere: [Elsewhere.Found] = []
            let from = Date()
            await Elsewhere.shared.find("test two", in: library) { elsewhere.append($0) }
            let took = Int(Date().timeIntervalSince(from) * 1000)
            say(library.currentId == other.id && elsewhere.count == 1 && elsewhere.first?.playlist.id == p.id && elsewhere.first?.items.count == 1,
                "a search finds what another playlist has", "\(took) ms, \(elsewhere.first?.items.first?.name ?? "nothing")")
            if let hit = elsewhere.first?.items.first {
                let there = await library.go(to: p, for: hit)
                say(there?.id == hit.id && library.currentId == p.id, "and opens it in its own playlist")
            }
            library.remove(other)
            if library.currentId != p.id { library.open(p); await library.ready() }
        } catch { say(false, "a second playlist", error.localizedDescription) }

        // MARK: Downloads
        DownloadCenter.shared.streaming(false)
        Prefs.shared.settings.downloadWifiOnly = false
        DownloadCenter.shared.download(film, playlist: p)
        t = await wait(60) { DownloadCenter.shared.fileFor(film.id) != nil }
        say(t != nil, "a film saved on this iPhone", "\(t ?? -1) ms. \(DownloadCenter.shared.item(film.id)?.note ?? "")")

        AskDelete.download(film.id)
        let asks = await AskDelete.answerForTest()
        say(asks && DownloadCenter.shared.item(film.id) != nil, "deleting a download asks first")

        await sports(library)
        await portals(library, back: p)
        await shares(library, p)
        await clouds(library, p)

        // MARK: What the provider refuses
        _ = await ask("/admin/full?on")
        library.request(one)
        t = await wait(90) { screen?.gaveUp == true && screen?.why != nil }
        say(t != nil && screen?.why?.contains("in use") == true, "a subscription in use elsewhere is said in plain words", "\(t ?? -1) ms: \(screen?.why ?? "nothing")")
        _ = await ask("/admin/full?off")
        lines.append("END")
        say(true, "the whole test ran")
    }

    #if canImport(MobileVLCKit)
    /// The pictures shown and lost in ten seconds, and how busy the processor was.
    private static func pictures() async -> (lost: Int, words: String) {
        func count(_ what: String) -> Int {
            guard let m = (screen?.holder.model as? VLCModel)?.player.media, m.responds(to: NSSelectorFromString(what)) else { return -1 }
            return (m.value(forKey: what) as? NSNumber)?.intValue ?? -1
        }
        func busy() -> Double {
            var u = rusage()
            getrusage(RUSAGE_SELF, &u)
            return Double(u.ru_utime.tv_sec + u.ru_stime.tv_sec) + Double(u.ru_utime.tv_usec + u.ru_stime.tv_usec) / 1e6
        }
        let a = (count("numberOfDisplayedPictures"), count("numberOfLostPictures"), busy())
        await pause(10)
        let b = (count("numberOfDisplayedPictures"), count("numberOfLostPictures"), busy())
        return (b.1 - a.1, "\(b.0 - a.0) shown, \(b.1 - a.1) lost, processor \(Int((b.2 - a.2) * 10)) %")
    }
    #endif

    /// The picture's size kept for one channel, the reminder that changes channel, and where the app was left.
    private static func januarys(_ library: Library) async -> LastPlace.Place? {
        let live = library.items(.live)
        guard let m = screen?.holder.model, let first = live.first, let here = screen?.current.id else { return nil }
        m.setAspect(2)
        say(m.aspect == 2 && Prefs.shared.settings.aspect == 0 && PictureSize.of(TrackMemory.key(first)) == 0, "Zoom on one channel leaves the others as they were")
        PictureSize.everywhere(0)
        m.setAspect(0)
        let same = ReminderCard.shared.came(channel: here, playlist: nil, title: "Test match", startsIn: 0)
        let shown = ReminderCard.shared.came(channel: first.id, playlist: nil, title: "Test match", startsIn: 0)
        say(!same && shown && ReminderCard.shared.ask?.counts == true, "a reminder shows its card, and none for the channel that is on")
        ReminderCard.shared.stay()
        await pause(1)
        say(ReminderCard.shared.ask == nil && screen?.current.id == here, "Stay here stays")
        _ = ReminderCard.shared.came(channel: first.id, playlist: nil, title: "Test match", startsIn: 0)
        await pause(8)
        let early = screen?.current.id == here
        let t = await wait(25) { screen?.current.id == first.id && moving() }
        say(early && t != nil, "left alone, it changes to its channel after ten seconds", "\((t ?? -8_001) + 8_000) ms")
        LastPlace.save(library)
        let place = LastPlace.read()
        say(place?.playing?.id == first.id && place?.tab == LastPlace.tab && LastPlace.read() == nil, "where the app was left is kept, once")
        return place
    }

    /// Subtitles inside a live channel: listed, picked, there again on coming back, and by themselves on the next one.
    private static func channelSubtitles(_ library: Library) async {
        let live = library.items(.live)
        func arabic() -> Bool { screen?.holder.model.subtitleTracks.first { $0.id == screen?.holder.model.subtitleTrack }.map { trackLanguage($0.name) == "ar" } ?? false }
        func said() -> String { (screen?.holder.model.subtitleTracks.map(\.name).joined(separator: ", ") ?? "") + " · in use \(screen?.holder.model.subtitleTrack ?? -9)" }
        TrackMemory.settingsChanged()
        library.play(id: live[1].id)
        _ = await wait(25) { screen?.current.id == live[1].id && moving() }
        var t = await wait(10) { (screen?.holder.model.subtitleTracks.count ?? 0) >= 2 }
        say(t != nil, "a channel's own subtitles are listed", said())
        guard let m = screen?.holder.model, let ar = m.subtitleTracks.first(where: { trackLanguage($0.name) == "ar" }) else { return }
        m.pickSubtitle(ar.id)
        t = await wait(5) { arabic() }
        await pause(4)
        say(arabic(), "and stay on once picked", said())
        #if canImport(MobileVLCKit)
        // Drawn by the app, each at its time; and what that spares the picture against VLC drawing them.
        func now() -> VLCModel? { screen?.holder.model as? VLCModel }
        t = await wait(8) { now()?.own?.shownForTest != nil }
        var late: [Int64] = []
        for _ in 0 ..< 20 {
            await pause(0.4)
            if let v = now(), let at = v.own?.shownForTest { late.append(Int64(v.player.time.intValue) - at) }
        }
        say(t != nil && now()?.player.currentVideoSubTitleIndex == -1 && late.count > 15 && late.allSatisfy { $0 > -400 && $0 < 2_400 },
            "a channel's subtitles are drawn by the app, each at its time", "\(t ?? -1) ms; ms after each began: \(late.map(String.init).joined(separator: " "))")
        let mine = await pictures()
        ChannelSubtitles.off = true
        library.play(id: live[2].id)
        _ = await wait(25) { screen?.current.id == live[2].id && moving() }
        library.play(id: live[1].id)
        _ = await wait(25) { screen?.current.id == live[1].id && moving() }
        _ = await wait(8) { arabic() && (now()?.player.currentVideoSubTitleIndex ?? -1) != -1 }
        await pause(3)
        let vlcs = await pictures()
        ChannelSubtitles.off = false
        now()?.pickSubtitle(-1)
        await pause(2)
        let none = await pictures()
        now()?.pickSubtitle(ar.id)
        // The provider drops the channel and sends it from its beginning again, as many do: its clock begins anew.
        library.play(id: live[2].id)
        _ = await wait(25) { screen?.current.id == live[2].id && moving() }
        library.play(id: live[1].id)
        _ = await wait(25) { screen?.current.id == live[1].id && moving() }
        _ = await wait(12) { now()?.own?.shownForTest != nil }
        let then = now()?.player.time.intValue ?? -1
        _ = await ask("/admin/cut?s=1")
        await pause(14)
        var ages: [Int64] = []
        for _ in 0 ..< 12 { await pause(0.5); if let a = now()?.subtitleAge { ages.append(a) } }
        say(now()?.own?.why == "" && now()?.player.currentVideoSubTitleIndex == -1 && ages.count > 9 && ages.allSatisfy { $0 > -400 && $0 < 2_600 },
            "a channel whose clock begins anew keeps its subtitles drawn by the app",
            "VLC's clock \(then), 20 s later \(now()?.player.time.intValue ?? -1); ms after each began: \(ages.map(String.init).joined(separator: " "))")
        // Teletext subtitles.
        library.play(id: live[5].id)
        _ = await wait(25) { screen?.current.id == live[5].id && moving() }
        _ = await wait(10) { screen?.holder.model.subtitleTracks.contains { $0.name.hasPrefix("Teletext subtitles") } ?? false }
        let names = said()
        if let x = screen?.holder.model.subtitleTracks.first(where: { $0.name.hasPrefix("Teletext subtitles") }) { screen?.holder.model.pickSubtitle(x.id) }
        t = await wait(10) { now()?.own?.canvas.page?.lines.isEmpty == false }
        ages = []
        for _ in 0 ..< 12 { await pause(0.5); if let a = now()?.subtitleAge { ages.append(a) } }
        say(t != nil && now()?.player.currentVideoSubTitleIndex == -1 && ages.count > 9 && ages.allSatisfy { $0 > -400 && $0 < 2_600 },
            "teletext subtitles are drawn by the app too", "\(names); \(now()?.own?.canvas.page?.lines.map(\.text).joined(separator: " / ") ?? "nothing"); \(ages.map(String.init).joined(separator: " "))")
        // Closed captions, hidden in the picture.
        func drawnByApp(_ i: Int, _ prefix: String, _ what: String, maybe: Bool = false) async {
            library.play(id: live[i].id)
            _ = await wait(25) { screen?.current.id == live[i].id && moving() }
            let listed = await wait(35) { screen?.holder.model.subtitleTracks.contains { $0.name.hasPrefix(prefix) } ?? false }
            let names = said()
            if let x = screen?.holder.model.subtitleTracks.first(where: { $0.name.hasPrefix(prefix) }) { screen?.holder.model.pickSubtitle(x.id) }
            let up = await wait(12) { now()?.own?.canvas.page?.isEmpty == false }
            var ages: [Int64] = []
            for _ in 0 ..< 12 { await pause(0.5); if let a = now()?.subtitleAge { ages.append(a) } }
            let words = now()?.own?.canvas.page?.lines.map(\.text).joined(separator: " / ") ?? "nothing"
            let who = now()?.streamInfo.last { $0.0 == "Subtitles" }?.1 ?? "none"
            let good = up != nil && now()?.player.currentVideoSubTitleIndex == -1 && ages.count > 9 && ages.allSatisfy { $0 > -400 && $0 < 2_600 }
            say(good || (maybe && listed == nil), what,
                "listed in \(listed ?? -1) ms: \(names); \(words); \(who); \(ages.map(String.init).joined(separator: " "))")
        }
        await drawnByApp(4, "Closed captions 1", "closed captions are drawn by the app too")
        // (VLC 3.0.20 doesn't list these at all: nothing to pick, nothing to stutter.)
        await drawnByApp(6, "Track", "subtitles of a kind VLC has no name for, if it lists them, are the app's too", maybe: true)
        await drawnByApp(7, "DVB subtitles - [Arabic]", "and ones a channel lists only later")
        // With pause and rewind off, they still are.
        Prefs.shared.settings.liveBuffer = "off"
        await drawnByApp(3, "DVB subtitles", "with pause and rewind off, subtitles are still drawn by the app")
        say(screen?.shift != nil && screen?.shift?.rewinds == false, "and going back isn't offered then")
        Prefs.shared.settings.liveBuffer = "on"
        TrackMemory.settingsChanged()
        library.play(id: live[1].id)
        _ = await wait(25) { screen?.current.id == live[1].id && moving() }
        now()?.pickSubtitle(ar.id)
        say(mine.lost <= max(vlcs.lost, none.lost) + 10, "pictures lost in 10 s with subtitles", "drawn by the app: \(mine.words); by VLC: \(vlcs.words); none: \(none.words)")
        #endif
        library.play(id: live[2].id)
        _ = await wait(25) { screen?.current.id == live[2].id && moving() }
        library.play(id: live[1].id)
        _ = await wait(25) { screen?.current.id == live[1].id && moving() }
        t = await wait(8) { arabic() }
        say(t != nil, "back on that channel they come by themselves", said())
        library.play(id: live[3].id)
        _ = await wait(25) { screen?.current.id == live[3].id && moving() }
        t = await wait(8) { arabic() }
        say(t != nil, "another channel starts with the same language", said())
        screen?.holder.model.pickSubtitle(-1)
        await pause(3)
        say(screen?.holder.model.subtitleTrack == -1, "off stays off", said())
        TrackMemory.settingsChanged()
        library.play(id: live[2].id)
        _ = await wait(25) { screen?.current.id == live[2].id && moving() }
    }

    /// Live TV's page, for the test below: stops on a channel as a tap on its row does.
    static var stage: (preview: LivePreview, focus: (Channel) -> Void)?

    /// "-stageTest YES": Live TV's small picture goes from channel to channel, and how long each takes to move.
    private static func stages(_ library: Library) async {
        let p = Playlist(id: "zap", name: "Zap", type: .xtream, url: base, username: "u", password: "p")
        try? await library.add(p)
        _ = await wait(30) { stage != nil }
        await pause(5)
        let live = library.items(.live)
        var out: [String] = [], times: [Int] = []
        guard let stage else { return }
        for n in 0 ..< 9 {
            ZapTimes.begin()
            let from = Date(), ch = live[n % 6]
            stage.focus(ch)
            for _ in 0 ..< 1500 where !(stage.preview.live && stage.preview.carry?.channel.id == ch.id) { try? await Task.sleep(for: .milliseconds(10)) }
            let ms = Int(Date().timeIntervalSince(from) * 1000)
            if n > 0 { times.append(ms) }
            await pause(0.3)
            out.append("small: \(ms) | " + ZapTimes.line())
            await pause(3)
        }
        out.append("small picture, the middle one: \(times.sorted().dropFirst(times.count / 2).first ?? -1) ms")
        out.append("END")
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("zap.txt")
        try? out.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }

    /// The day's matches on Live TV's page: found, playing at the top, and the same match on its other channel.
    private static func sports(_ library: Library) async {
        screen?.dismiss()
        screen = nil
        await pause(2)
        await SportsBoard.shared.refresh(library)
        let day = SportsBoard.shared.today(library)
        say(day.first?.title == "Harbour v Riverside" && day.first?.channels.count == 2 && day.contains { $0.title == "Westbrook v Lakeside" && !$0.live(nowMs()) },
            "the day's matches from the TV guide", day.map { "\($0.title) on \($0.channels.count)" }.joined(separator: ", "))
        library.wantedSports = true
        library.wantedTab = 0
        let ids = day.first?.channels.map(\.id) ?? []
        var t = await wait(40) { stage?.preview.live == true && ids.contains(stage?.preview.carry?.channel.id ?? "") }
        say(t != nil, "Sports today plays the match on now at the top", "\(t ?? -1) ms")
        if let on = stage?.preview.carry?.channel.id, let other = day.first?.channels.first(where: { $0.id != on }) {
            stage?.focus(other)
            t = await wait(40) { stage?.preview.live == true && stage?.preview.carry?.channel.id == other.id }
            say(t != nil, "and goes on on the match's other channel", "\(t ?? -1) ms")
        }
        // Followed, a team's matches are My teams'; beside each other, two play at once.
        let words = Prefs.shared.settings.alertWords
        MyTeams.toggle("Harbour", library, tells: false)
        let mine = SportsFilter.shown(SportsBoard.shared.all(library), SportsFilter.teams)
        say(MyTeams.has("Harbour") && !mine.isEmpty && mine.allSatisfy { $0.title.contains("Harbour") }, "a team followed has its matches under My teams", "\(mine.count)")
        MyTeams.toggle("Harbour", library, tells: false)
        say(Prefs.shared.settings.alertWords == words, "and not any more once it isn't")
        library.wantedTab = 5
        UserDefaults.standard.removeObject(forKey: "liveGroup")
        await pause(3)
    }

    /// A MAC portal, whose links open once: watched and recorded on one connection, and a film saved.
    private static func portals(_ library: Library, back p: Playlist) async {
        screen?.dismiss()
        screen = nil
        await pause(2)
        let mac = Playlist(id: "selftest3", name: "Box", type: .m3uURL, url: base + "/c/", userAgent: Portal.magUA, mac: "00:1A:79:12:34:56")
        do { try await library.add(mac) } catch { say(false, "add a MAC portal", error.localizedDescription); return }
        guard let ch = library.items(.live).first, let film = library.items(.movie).first else {
            say(false, "add a MAC portal", "\(library.items(.live).count) channels, \(library.items(.movie).count) films"); return
        }
        say(RecordCenter.canRecord(ch), "a MAC portal, its channels can be recorded", "\(library.items(.live).count) channels")
        let ends = await library.account(mac)?.expires
        say(ends.map { $0 > nowMs() + 30 * 86_400_000 } ?? false, "a portal's subscription has its end", ends.map { "\($0)" } ?? "none")
        library.request(ch)
        var t = await wait(30) { moving() }
        say(t != nil, "a portal's channel plays", "\(t ?? -1) ms")
        let before = await ask("/admin/count?refused")
        let r = RecordCenter.shared.recordNow(library.current, ch, nil, until: nowMs() + 10 * 60_000)
        t = await wait(15) { fileSize(r) > 200_000 }
        let after = await ask("/admin/count?refused")
        say(t != nil && before == after && moving(), "it records while it plays, on its one connection", "\(fileSize(r)) bytes, refusals \(before) then \(after)")
        _ = await ask("/admin/cut?seconds=12")
        await pause(14)
        let had = fileSize(r)
        t = await wait(75) { fileSize(r) > had + 300_000 && moving() && screen?.gaveUp == false }
        say(t != nil, "cut off for 12 s: a new link is asked for, the recording and the picture go on", "\(t ?? -1) ms, \(had) then \(fileSize(r)) bytes")
        screen?.dismiss()
        screen = nil
        await pause(3)
        let left = fileSize(r)
        await pause(5)
        say(fileSize(r) > left, "the player is closed: it goes on recording", "\(left) then \(fileSize(r)) bytes")
        if let r {
            RecordCenter.shared.stop(r.id)
            t = await wait(10) { RecordCenter.shared.recording(r.id)?.state != .recording }
            let done = RecordCenter.shared.recording(r.id)
            say(done?.state == .done && RecordCenter.shared.playable(done!) != nil, "the portal's recording is kept", "\(done?.size ?? 0) bytes. \(done?.note ?? "")")
        }
        DownloadCenter.shared.streaming(false)
        DownloadCenter.shared.download(film, playlist: library.current)
        t = await wait(60) { DownloadCenter.shared.fileFor(film.id) != nil }
        say(t != nil, "a portal's film saved on this iPhone", "\(t ?? -1) ms. \(DownloadCenter.shared.item(film.id)?.note ?? "")")
        library.remove(mac)
        library.open(p)
        await library.ready()
        await pause(1)
    }

    /// Another iPhone, played by this one through its own Wi-Fi pages: the code, the copy, the link and a swap.
    private static func shares(_ library: Library, _ p: Playlist) async {
        let sharing = Sharing()
        sharing.start()
        let t = await wait(15) { sharing.port != nil }
        guard let port = sharing.port else { say(false, "share from this iPhone", sharing.problem ?? "nothing"); return }
        say(t != nil && sharing.code.count == 6, "share from this iPhone", "\(t ?? -1) ms")
        do {
            let c = try await SyncClient.connect("127.0.0.1:\(port)", code: sharing.code)
            let b = try await SyncClient.fetch(c)
            say(b.playlists.contains { $0.playlist.name == p.name }, "the other iPhone gets the playlists with the code", b.summary)
            let wrong = sharing.code == "111111" ? "222222" : "111111"
            var kept = false
            do { _ = try await SyncClient.connect("127.0.0.1:\(port)", code: wrong) } catch { kept = true }
            say(kept, "a wrong code gets nothing")
            let l = try await SyncClient.link(c, id: "iphone-2", name: "Second iPhone")
            _ = await wait(15) { AutoSync.shared.port != nil }
            guard let at = AutoSync.shared.port, let seal = LinkSeal(l.key) else { say(false, "the two are linked"); return }
            say(AutoSync.shared.linked, "the two are linked")
            // The other one has the same playlist under another name of its own, and one favourite.
            let live = library.items(.live)
            var theirs = p
            theirs.id = "theirs"
            var meta = SyncMeta(deviceId: "iphone-2"), watching = Watching()
            watching.favorites["theirs"] = [live[4].id]
            library.toggleFavorite(live[5])
            var state = SyncState(playlists: [theirs], watching: watching, settings: AppSettings())
            SyncMerge.note(&meta, state, now: nowMs())
            func swap(_ tag: String) async throws -> (Int, Data) {
                var r = URLRequest(url: URL(string: "http://127.0.0.1:\(at)/sync")!, timeoutInterval: 20)
                r.httpMethod = "POST"
                r.setValue(tag, forHTTPHeaderField: "X-Group")
                r.httpBody = try seal.pack(SyncMerge.snapshot(meta, state, device: "Second iPhone"))
                let (d, a) = try await URLSession.shared.data(for: r)
                return ((a as? HTTPURLResponse)?.statusCode ?? 0, d)
            }
            let stranger = try await swap("00000000")
            say(stranger.0 == 403, "a device that isn't linked is turned away", "\(stranger.0)")
            let got = try await swap(seal.tag)
            state = SyncMerge.merge(&meta, state, try seal.unpack(got.1), now: nowMs())
            let here = Set(library.favorites(.live).map(\.id)), there = Set(state.watching.favorites["theirs"] ?? [])
            say(here.contains(live[4].id) && here.contains(live[5].id) && there.isSuperset(of: [live[4].id, live[5].id]),
                "the two iPhones have each other's favourites", "\(here.sorted()) and \(there.sorted())")
            say(library.playlists.count == 1 && state.playlists.count == 1, "and no playlist twice", "\(library.playlists.count), \(state.playlists.count)")
            await pause(3)
            say(AutoSync.shared.nearby == 0, "this iPhone doesn't take itself for another", AutoSync.shared.status)
            library.toggleFavorite(live[4])
            library.toggleFavorite(live[5])
        } catch { say(false, "share from this iPhone", error.localizedDescription) }
        AutoSync.shared.unlink()
        sharing.stop()
    }

    /// iCloud, with a folder of this simulator in its place and this test as the other device.
    private static func clouds(_ library: Library, _ p: Playlist) async {
        let cloud = CloudSync.shared, files = FileManager.default
        let root = files.temporaryDirectory.appendingPathComponent("Drive-\(UUID().uuidString)")
        let dir = root.appendingPathComponent("The Player"), mine = AutoSync.shared.deviceId + CloudGroup.ending
        let live = library.items(.live)
        func own() -> Data? { try? Data(contentsOf: dir.appendingPathComponent(mine)) }
        do {
            // A folder with other things in it: ours goes in one of its own.
            try files.createDirectory(at: root, withIntermediateDirectories: true)
            try Data("x".utf8).write(to: root.appendingPathComponent("Holiday.txt"))
            if !library.isFavorite(live[5]) { library.toggleFavorite(live[5]) }
            try await cloud.turnOn(root)
            var t = await wait(20) { own() != nil }
            say(cloud.on && t != nil && CloudGroup.clean(cloud.code).count == 12, "iCloud turned on, this device's file is there", "\(t ?? -1) ms")
            guard let data = own(), let g = try? JSONDecoder().decode(CloudGroup.self, from: Data(contentsOf: dir.appendingPathComponent(CloudGroup.file))) else { return }
            say(data.range(of: Data("127.0.0.1".utf8)) == nil && g.key("AAAA-AAAA-AAAA") == nil, "nothing in it can be read without the code")
            do { try await cloud.join(root, code: "AAAA-AAAA-AAAA"); say(false, "a wrong code is refused") } catch { say(cloud.on, "a wrong code is refused", error.localizedDescription) }

            // The other device joins with the code; it has a favourite of its own.
            let codeKept = cloud.code
            guard let seal = LinkSeal(g.key(codeKept) ?? "") else { say(false, "the code opens it"); return }
            var theirs = p
            theirs.id = "theirs"
            var meta = SyncMeta(deviceId: "ipad-2"), watching = Watching()
            watching.favorites["theirs"] = [live[4].id]
            var state = SyncState(playlists: [theirs], watching: watching, settings: AppSettings())
            func theirsNow() -> Set<String> { Set(state.watching.favorites["theirs"] ?? []) }
            func read() throws {
                SyncMerge.note(&meta, state, now: nowMs())
                if let d = own() { state = SyncMerge.merge(&meta, state, try seal.note(d).snapshot, now: nowMs()) }
            }
            func write() throws {
                SyncMerge.note(&meta, state, now: nowMs())
                try seal.pack(CloudNote(at: nowMs(), snapshot: SyncMerge.snapshot(meta, state, device: "iPad"))).write(to: dir.appendingPathComponent("ipad-2" + CloudGroup.ending), options: .atomic)
            }
            try read()
            say(theirsNow().isSuperset(of: [live[4].id, live[5].id]) && state.playlists.count == 1, "the other device gets what is here and keeps its own", "\(theirsNow().sorted())")
            try write()
            t = await wait(30) { library.isFavorite(live[4]) }
            say(t != nil && library.isFavorite(live[5]) && library.playlists.count == 1, "and what it had comes here by itself", "\(t ?? -1) ms, \(cloud.status), \(cloud.peers.map(\.name))")

            // One taken out here goes there; one taken out there goes here.
            library.toggleFavorite(live[5])
            cloud.now()
            await pause(4)
            try read()
            say(!theirsNow().contains(live[5].id) && theirsNow().contains(live[4].id), "a favourite taken out here goes there too", "\(theirsNow().sorted())")
            state.watching.favorites["theirs"] = []
            try write()
            t = await wait(30) { !library.isFavorite(live[4]) }
            say(t != nil, "and the other way", "\(t ?? -1) ms")

            // A playlist that doesn't follow.
            cloud.follow(p, false)
            await pause(4)
            let some = try own().map { try seal.note($0).snapshot }
            say(some?.playlists.isEmpty == true && some?.removed.isEmpty == true, "a playlist turned off isn't sent, nor taken for removed")
            cloud.follow(p, true)
            await pause(4)

            await cloud.turnOff()
            say(!cloud.on && own() == nil && library.playlists.count == 1, "turned off: its file is gone, everything here stays")
            // Back with the code, as a new device would.
            state.watching.favorites["theirs"] = [live[4].id]
            try write()
            try await cloud.join(dir, code: codeKept)
            t = await wait(20) { library.isFavorite(live[4]) }
            say(t != nil, "joined with the code: the other device's favourite is here", "\(t ?? -1) ms")
            if library.isFavorite(live[4]) { library.toggleFavorite(live[4]) }
        } catch { say(false, "iCloud", error.localizedDescription) }
        await cloud.turnOff()
        try? files.removeItem(at: root)
    }

    /// "-syncTest YES": linked with scripts/test-peer.py; a favourite goes there and another comes back.
    private static func syncs(_ library: Library) async {
        let p = Playlist(id: "sync", name: "Sync", type: .xtream, url: base, username: "u", password: "p")
        try? await library.add(p)
        await pause(3)
        let live = library.items(.live)
        guard live.count > 3 else { say(false, "sync: the playlist"); say(true, "END"); return }
        library.toggleFavorite(live[0])
        let key = Data((0 ..< 32).map { UInt8($0) }).base64EncodedString()
        AutoSync.shared.link(key: key, peer: "peer-1", name: "Test TV")
        for _ in 0 ..< 120 where library.favorites(.live).count < 2 { await pause(0.5) }
        say(AutoSync.shared.nearby == 1, "sync: the other device is found")
        say(library.favorites(.live).map(\.id).sorted() == [live[0].id, live[2].id].sorted(), "sync: its favourite came and mine stayed",
            library.favorites(.live).map(\.id).joined(separator: " "))
        await pause(6)
        library.toggleFavorite(live[1])
        let from = Date()
        await pause(12)
        say(library.favorites(.live).count == 3, "sync: a later favourite stays", "\(library.favorites(.live).map(\.id)) after \(Int(Date().timeIntervalSince(from))) s")
        say(library.playlists.filter { $0.name == "Sync" }.count == 1, "sync: no playlist twice", "\(library.playlists.count)")
        say(true, AutoSync.shared.status, AutoSync.shared.trouble)
        AutoSync.shared.unlink()
        say(true, "END")
    }

    /// "-zapTest YES": opens a channel and goes to the next eight times, and writes how long each step took.
    private static func zaps(_ library: Library) async {
        let p = Playlist(id: "zap", name: "Zap", type: .xtream, url: base, username: "u", password: "p")
        try? await library.add(p)
        await pause(4)
        guard let one = library.items(.live).first else { return }
        var out: [String] = [], times: [Int] = []
        for n in 0 ..< 9 {
            ZapTimes.begin()
            if n == 0 { library.request(one) } else { screen?.step(1) }
            for _ in 0 ..< 1500 where ZapTimes.at("moves") == nil {
                if let v = screen?.holder.model as? VLCModel, v.player.hasVideoOut { ZapTimes.mark("picture") }
                try? await Task.sleep(for: .milliseconds(10))
            }
            await pause(0.3)
            out.append((n == 0 ? "opened: " : "next:   ") + ZapTimes.line())
            if n > 0, let t = ZapTimes.at("moves") { times.append(t) }
            await pause(3)
        }
        out.append("changing channel, the middle one: \(times.sorted().dropFirst(times.count / 2).first ?? -1) ms")
        out.append("END")
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("zap.txt")
        try? out.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }

    private static func fileSize(_ r: Recording?) -> Int64 {
        guard let r, let now = RecordCenter.shared.recording(r.id), !now.file.isEmpty else { return 0 }
        let path = RecordCenter.shared.folder.appendingPathComponent(now.file).path
        return ((try? FileManager.default.attributesOfItem(atPath: path)[.size] as? NSNumber) ?? 0)?.int64Value ?? 0
    }
}
#endif
