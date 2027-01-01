import XCTest
@testable import PlayerCore

final class SubtitleChoiceTests: XCTestCase {
    let two = ["Track 1 - [Arabic]", "Track 2 - [English]"]

    func testLanguages() {
        XCTAssertEqual(trackLanguage("DVB subtitles - [Arabic]"), "ar")
        XCTAssertEqual(trackLanguage("eng"), "en")
        XCTAssertNil(trackLanguage("Track 1"))
    }

    func testPickedOnThisChannel() {
        XCTAssertEqual(subtitleToShow(two, kept: "Track 2 - [English]", lately: "ar", wanted: "ar", live: true), 1)
        // Renumbered since: the language counts.
        XCTAssertEqual(subtitleToShow(["Track 5 - [English]", "Track 6 - [Arabic]"], kept: "Track 1 - [Arabic]", lately: nil, wanted: "", live: true), 1)
        XCTAssertEqual(subtitleToShow(two, kept: "-", lately: "ar", wanted: "ar", live: true), -1)
        XCTAssertEqual(subtitleToShow(["Track 9"], kept: "Track 3", lately: nil, wanted: "", live: true), 0)
        XCTAssertEqual(subtitleToShow(two, kept: "lang:en-US", lately: nil, wanted: "", live: false), 1)
    }

    func testAPickElsewhereNeverBringsAnotherLanguage() {
        XCTAssertEqual(subtitleToShow(["Track 1 - [French]"], kept: "Track 1 - [Arabic]", lately: nil, wanted: "ar", live: true), nil)
        XCTAssertEqual(subtitleToShow(["Track 1"], kept: "Track 1 - [Arabic]", lately: nil, wanted: "", live: true), 0)
        XCTAssertEqual(subtitleToShow(two, kept: "lang:ar", lately: nil, wanted: "en", live: false), 0)
    }

    func testAReminderNeverCutsAFilm() {
        let film = Channel(id: "f", name: "F", group: "", url: "u", kind: .movie), a = Channel(id: "a", name: "A", group: "", url: "u", kind: .live)
        XCTAssertEqual(ReminderRule.of(channel: "b", playing: nil, recording: false, several: false), .count)
        XCTAssertEqual(ReminderRule.of(channel: "b", playing: a, recording: false, several: false), .count)
        XCTAssertEqual(ReminderRule.of(channel: "a", playing: a, recording: false, several: false), .nothing)
        XCTAssertEqual(ReminderRule.of(channel: "b", playing: film, recording: false, several: false), .ask)
        XCTAssertEqual(ReminderRule.of(channel: "b", playing: a, recording: true, several: false), .ask)
        XCTAssertEqual(ReminderRule.of(channel: "b", playing: a, recording: false, several: true), .ask)
    }

    func testAnotherChannelFollowsTheLastPick() {
        XCTAssertEqual(subtitleToShow(two, kept: nil, lately: "ar", wanted: "", live: true), 0)
        XCTAssertEqual(subtitleToShow(["Track 1"], kept: nil, lately: "ar", wanted: "", live: true), 0)
        XCTAssertEqual(subtitleToShow(["Track 1 - [French]"], kept: nil, lately: "ar", wanted: "", live: true), -1)
        // Films don't follow the channels.
        XCTAssertEqual(subtitleToShow(two, kept: nil, lately: "ar", wanted: "", live: false), -1)
    }

    func testSettings() {
        XCTAssertEqual(subtitleToShow(two, kept: nil, lately: nil, wanted: "en", live: true), 1)
        XCTAssertEqual(subtitleToShow(["Track 1"], kept: nil, lately: nil, wanted: "ar", live: true), 0)
        XCTAssertEqual(subtitleToShow(["Track 1"], kept: nil, lately: nil, wanted: "ar", live: false), 0)
        XCTAssertNil(subtitleToShow(["Track 1", "Track 2"], kept: nil, lately: nil, wanted: "ar", live: false))
        // None in the language asked for: English rather than nothing.
        XCTAssertEqual(subtitleToShow(["Track 1 - [French]", "Track 2 - [English]"], kept: nil, lately: nil, wanted: "ar", live: false), 1)
        XCTAssertNil(subtitleToShow(["Track 1 - [French]", "Track 2 - [German]"], kept: nil, lately: nil, wanted: "ar", live: false))
        XCTAssertEqual(subtitleToShow(two, kept: nil, lately: nil, wanted: "", live: true), -1)
        XCTAssertNil(subtitleToShow([], kept: "x", lately: "ar", wanted: "ar", live: true))
    }

    func testTheLanguageSubtitlesBeginIn() {
        XCTAssertEqual(firstSubtitleLanguage(["en-GB", "ar-EG"], region: "GB"), "ar")
        XCTAssertEqual(firstSubtitleLanguage(["en-US"], region: "AE"), "ar")
        XCTAssertEqual(firstSubtitleLanguage(["en-US"], region: "US"), "en")
        XCTAssertEqual(firstSubtitleLanguage(["fr-FR"], region: "MA"), "fr")
        XCTAssertEqual(firstSubtitleLanguage(["sv-SE"], region: "SE"), "en")
        XCTAssertTrue(AppSettings().subtitlesOn)
    }
}
