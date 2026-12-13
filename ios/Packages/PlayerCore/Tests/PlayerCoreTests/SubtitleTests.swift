import XCTest
@testable import PlayerCore

final class SubtitleTests: XCTestCase {
    let srt = """
    1
    00:00:01,000 --> 00:00:03,500
    Hello <i>there</i>

    2
    00:00:03,000 --> 00:00:05,000
    Second line
    and more

    3
    00:01:00,250 --> 00:01:02,000
    {\\an8}Later
    """

    func testReadsSrt() {
        let cues = SubtitleFile.parse(srt)
        XCTAssertEqual(cues.count, 3)
        XCTAssertEqual(cues[0], Cue(start: 1_000, end: 3_500, text: "Hello there"))
        XCTAssertEqual(cues[1].text, "Second line\nand more")
        XCTAssertEqual(cues[2], Cue(start: 60_250, end: 62_000, text: "Later"))
    }

    func testReadsVttAndWindowsLineEnds() {
        let vtt = "WEBVTT\r\n\r\n00:05.000 --> 00:07.250 align:start\r\n<v Ann>Hi &amp; bye\r\n"
        XCTAssertEqual(SubtitleFile.parse(vtt), [Cue(start: 5_000, end: 7_250, text: "Hi & bye")])
    }

    func testWhatShowsWhen() {
        let cues = SubtitleFile.parse(srt)
        XCTAssertNil(SubtitleFile.text(cues, at: 500))
        XCTAssertEqual(SubtitleFile.text(cues, at: 2_000), "Hello there")
        XCTAssertEqual(SubtitleFile.text(cues, at: 3_200), "Hello there\nSecond line\nand more")
        XCTAssertEqual(SubtitleFile.text(cues, at: 4_000), "Second line\nand more")
        XCTAssertNil(SubtitleFile.text(cues, at: 30_000))
        XCTAssertEqual(SubtitleFile.text(cues, at: 61_000), "Later")
        XCTAssertNil(SubtitleFile.text([], at: 1))
    }

    func testDecodesOldArabicFiles() {
        // "مرحبا" in Windows-1256.
        let bytes = Data([0xE3, 0xD1, 0xCD, 0xC8, 0xC7])
        XCTAssertEqual(SubtitleFile.decode(bytes, language: "ar"), "مرحبا")
        XCTAssertEqual(SubtitleFile.decode(Data("مرحبا".utf8), language: "ar"), "مرحبا")
        XCTAssertEqual(SubtitleFile.decode(Data([0xEF, 0xBB, 0xBF]) + Data("hi".utf8), language: "en"), "hi")
    }

    func testCleansTitles() {
        let (t, y) = OpenSubtitles.cleanTitle("EN - The Matrix (1999) [4K]")
        XCTAssertEqual(t, "The Matrix")
        XCTAssertEqual(y, "1999")
        XCTAssertEqual(OpenSubtitles.cleanTitle("Dune.Part.Two.2024.1080p").0, "Dune Part Two")
        XCTAssertNil(OpenSubtitles.cleanTitle("Planet Earth").1)
    }

    func testSearchAddressIsInOrder() {
        let film = OpenSubtitles.searchURL(title: "The Matrix", year: "1999", season: nil, episode: nil, languages: ["AR", "en"])
        XCTAssertEqual(film?.absoluteString,
                       "https://api.opensubtitles.com/api/v1/subtitles?languages=ar,en&order_by=download_count&query=the%20matrix&year=1999")
        let ep = OpenSubtitles.searchURL(title: "Dark", year: "2017", season: 1, episode: 2, languages: ["en"])
        XCTAssertEqual(ep?.absoluteString,
                       "https://api.opensubtitles.com/api/v1/subtitles?episode_number=2&languages=en&order_by=download_count&query=dark&season_number=1")
    }

    func testReadsResults() {
        let json = """
        {"data":[{"attributes":{"language":"ar","release":"Dark.S01E02.WEB","download_count":120,
          "files":[{"file_id":555,"file_name":"x.srt"}]}},
          {"attributes":{"language":"en","release":"","download_count":3,"files":[{"file_id":7,"file_name":"y.srt"}]}},
          {"attributes":{"language":"en","files":[]}}]}
        """
        let r = OpenSubtitles.results(Data(json.utf8))
        XCTAssertEqual(r, [SubtitleResult(fileId: 555, language: "ar", release: "Dark.S01E02.WEB", downloads: 120),
                           SubtitleResult(fileId: 7, language: "en", release: "y.srt", downloads: 3)])
    }

    func testSettingsAndBackup() throws {
        let android = #"{"osApiKey":"k1","osUser":"ahmed","osPass":"secret","subSize":7,"subColor":"yellow","subEdge":"glow"}"#
        let s = try JSONDecoder().decode(AppSettings.self, from: Data(android.utf8))
        XCTAssertEqual(s.osApiKey, "k1")
        XCTAssertEqual(s.subSize, 3)
        XCTAssertEqual(s.subColor, "yellow")
        XCTAssertEqual(s.subEdge, "box")
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "pw")
        let b = try Backup.read(Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone", version: "0.1", now: 1))
        XCTAssertEqual(Backup.setting(b, "osApiKey"), .string("k1"))
        XCTAssertEqual(Backup.setting(b, "osUser"), .string("ahmed"))
        XCTAssertNil(Backup.setting(b, "osPass"))
    }
}
