# The Player for iPhone

The iPhone version of The Player, written in Swift and SwiftUI for iOS 17 and later. It is a
rewrite, not a copy: the same features and the same rules as the Android app, built the iPhone way.

## Layout

- `Packages/PlayerCore`: the logic with no screens (playlists, Xtream, M3U, TV guide, matching).
  It follows Android's `data/` code rule for rule, so both phones read a playlist the same way and
  give every channel the same id (favourites and progress can be linked between them).
  Tested with `swift test` on a Mac.
- `App`: the SwiftUI screens and the player.
- `project.yml`: the Xcode project, made with XcodeGen (`xcodegen generate`). The `.xcodeproj` is
  not kept in git.

## Build

`.github/workflows/ios.yml` runs on a Mac at GitHub for every push that changes `ios/`: it runs the
logic's tests, then builds the app for the iPhone simulator. The Android build (`build.yml`)
ignores changes that are only here, and this build never touches Android releases.

Signing, TestFlight and the App Store need the owner's Apple Developer account and the owner's yes.

## Notes

- Two players. VLC (VideoLAN's MobileVLCKit, fetched by `scripts/fetch-vlckit.sh`) plays what Apple's can't: Xtream's
  `.ts` channels, `.mkv` films. Apple's (AVPlayer) plays HLS and MP4, and takes over when VLC gives up on a link.
- One connection for each channel: live channels are read once, into a buffer (`Timeshift.swift`), and VLC plays the
  buffer. VLC is made only after that is decided (`PlayerScreen.routed`), never on the provider's link first.
- The player's page (Ahmed picked it from pictures, Dec 26): `PlayerScreen` (state and logic), `PlayerControls` (buttons
  over the picture, the bars), `PlayerPanels` (lists, channel rows, the strip), `PlayerModel` (what the page needs from
  either player: `VLCModel`, `AppleModel`), `PlayerSwipes`. Sideways: named buttons, the channels and episodes open beside the picture
  (it gets narrower, nothing covers it), a strip of channels on a swipe up. Upright: picture on top, channels (or story,
  episodes) under it. The picture's view keeps its place in the page when the iPhone turns: turning must never open the
  channel again (the test provider's log shows it). No blur over the moving picture. `MultiSets` keeps channels watched
  together. Small window and AirPlay only with Apple's player.
- Live TV's small picture and the full screen are one player (`LiveCarry`): tapped, the open channel (its VLC, its buffer,
  its view) moves to `PlayerScreen` and back when that closes (`close()`); nothing is opened twice. The small one is muted
  by VLC's own mute, which lets the sound in at once. `PictureFrame` is where a player's view is shown; the last one asked
  has it. Check: pictures p18-p20 and one "LIVE 200" each in the provider's log.
- No add-ons, Stremio or torrents on the iPhone (Ahmed, Dec 26: "from the roots"). Android keeps its own.
- The sound is never changed by a swipe (Ahmed, Dec 26: it happened by mistake). Brightness is, on the left half.
- Settings → Update (`AppUpdate`): reads `source.json` of the pre-release tag `ios` on the releases page and hands the
  file to Feather (`feather://install/<url>`). The workflow puts a file there only for a commit marked `[publish]`, and
  only with Ahmed's yes. Versions are `0.<run number>`; what's new is `WHATS_NEW.txt` (plain words, for him).
- A playlist's saved copy is `<id>.tplist` (`ChannelPack`, PlayerCore), with what tidying decided. It is read, and the
  lists are made (`PreparedList`), away from the screen; the app must never read a playlist on the main thread.
- Checks with real streams: `scripts/test-provider.py` is a made-up provider that allows one connection. A commit
  marked `[play]` runs only those (pictures p1-p8; "Played" and "What the provider was asked for" in the log).
  Dec 25: build 87 started a channel there in 16.5-16.9 s, build 89 in 2.2-3.9 s (simulator).
- No iCloud and no Google sign-in: linking with Android is Wi-Fi only, as on Android.
- **Closed, a live channel goes on** (Ahmed, Dec 26: both ways, the bar by default): `MiniPlayer` holds the `LiveCarry`
  of the player that closed; `MiniBar` (over the tabs) or `MiniWindow` (dragged about); Settings → Player → "When you
  close a channel" (`miniLook`: bar / window / off). Opened again (or by Live TV's page) it is the same player. Live TV's
  picture keeps its sound after the full screen, and goes to the bar when that page is left with its sound on. Not in Kids.
- **It comes back by itself:** `PlayerScreen.keepAlive` (still for 12 s live, 20 s film: opened again, three times in three
  minutes, then the "isn't playing" page, which tries again every half minute if it had played), `SharedRecorder` (the
  same file goes on after a cut). `findWhy` says what the provider's account says.
- **One connection while recording:** `LiveShare` counts who reads a channel's capture; `SharedRecorder` copies from it.
- **Small window for channels VLC plays:** `Timeshift.forApple` gives Apple's player the buffer as local HLS
  (`TsProbe`, only H.264/HEVC with sound Apple plays); back to VLC when it closes.
- The saved TV guide is `<id>.tpguide` (`GuidePack`); searches use `NameIndex` (names folded once, off the main thread).
- **Changing channel (Dec 26, Ahmed: slower than on Android):** measured with `[zap]` (`-zapTest YES`, `ZapTimes`). The new
  channel was asked for before the provider had let go of the old one, refused, and only asked again 0.4 s later; now
  after 0.1, 0.15, 0.2… s (`LiveCapture.again`). VLC read 1 s ahead; now 0.6 s, 1.2 s for a host that stood still.
- **In step with linked devices:** `AutoSync` + `SyncMerge`/`LinkSeal` (Android's `sync/AutoSync.kt`). The iPhone only asks
  (iOS lets nothing listen in the background): on opening, ~4 s after a change, once a minute. Linked from Your devices
  after the code. Since Dec 28 iPhone to iPhone too: `Sharing.swift`
  (`SharingView`: this iPhone shows the code; `SyncHost` in the core is Android's sealed answers, `WiFiServer` the web
  server) and `AutoSync.answer` (`/sync` while the app is on the screen, announced as "tpi-…": Android looks for "tp-" and
  would offer hand-off to an iPhone). Test: `-syncTest YES` with `scripts/test-peer.py`.
- **Blocked server names:** `SecureDns` (auto / on / off, `secureDns` in UserDefaults): the system first; when it finds
  nothing and Cloudflare or Google know the name, iOS's own private DNS is turned on for the whole app (VLC too).
- **Popular now, Because you watched:** `ForYou` (core) and `ForYouRows` (app): Wikipedia's most read pages and Wikidata.
  Not Cinemeta (Android's source): Ahmed wanted nothing of Stremio's on the iPhone. Nothing is asked for Kids.
- **Settings are tiles** (Ahmed picked them from pictures, Dec 26): `SettingsPage` (ten pages, the search's index of
  every setting by name), `SettingsPages.swift` (what the pages are built from). A new setting goes on the page it belongs
  to, one short line under it, and in `SettingsPage.index`. All ten tiles must fit one screen.
- **Live TV's page** (Ahmed picked 4A and 8A from pictures, Dec 27): the whole picture under the status bar, never cropped,
  nothing written on it but the programme's red line; its name and two buttons under it; it keeps its size while the list
  scrolls (no small bar any more). `StageHero`, `StageRow` in `LiveStage.swift`.
- **The player's tools are strips** (`PlayerTools.swift`): subtitles, sound, picture, speed as one row of chips over the
  buttons, More a small menu; they close after a choice, on a tap, or with the buttons. Only "…" on Subtitles opens the full
  page. Never a panel over the picture for these.
- **The player's buttons** (`PlayerButton` in the core): what stands on the picture and what waits under More, for channels
  and for films, arranged in Settings → Player → Player buttons (`playerButtonsLive` / `playerButtonsFilm` in
  UserDefaults, this iPhone's). A new button goes in `PlayerButton.all`, so it shows under More for everyone.
- **A channel's picture subtitles are drawn by the app** (`ChannelSubtitles` over VLC's picture, `DvbReader`/`DvbDecoder` in the
  core, read from the channel's buffer). VLC (`vout_display_opengl_Prepare`) uploads the whole subtitle to the graphics chip
  again for every frame: the picture stuttered while they were on (Ahmed, Dec 28). VLC's own track is off meanwhile
  (`ownTrack`). It stuttered still (Jan 1 2027): VLC took over on teletext, on a channel whose clock began anew (the provider
  opened it again: `DvbReader.clock` and `VLCModel.hear` now both go on from where they were) and on languages without a
  name (now found by VLC's track number, which has the stream's in it). Teletext is read by `TeletextDecoder` (western
  letters and Polish) and written in Settings' letters. (Captions are never picked by themselves.)
  **It stuttered still on Ahmed's iPhone with 167, "Drawn by VLC" (Jan 1 2027).** So now: closed captions are read too
  (`CaptionDecoder`: CEA-608 out of H.264/H.265/MPEG-2 pictures, put in the order they are seen); any track VLC lists is
  looked for by its number, whatever its name (a kind VLC has no word for is only "Track 3 - [Arabic]"); one the channel's tables
  didn't have when it was opened is looked for 10 s more (`looking`), and a failure is for that track, not the channel; the
  tables may move, and the clock may be on another stream than they say; with pause and rewind off the channel still goes
  through the buffer, a minute of it (`Timeshift.rewinds` false: nothing offered). Left to VLC: HLS, a channel the buffer
  couldn't open, teletext in other alphabets and its pages that aren't subtitles. "About this stream" says why in brackets.
  Test channels: 5 captions (`scripts/captions_ts.py`), 7 Arabic of a kind without a name (VLC 3.0.20 leaves it out of its list), 8 Arabic listed after 20 s. A second
  language in one stream has a small number from VLC that isn't its stream's: found by its name.
  Test: channel 6 (`scripts/teletext_ts.py`). The test channel is made by
  `scripts/make-subs-ts.py` (each subtitle names its second, the picture has the time on it).
- **A channel's subtitles:** `subtitleToShow` (core) decides: this channel's own choice, else the language picked last on
  any channel (`TrackMemory.lately`), else the languages in Settings. Switched on again when a channel sends its tracks
  anew (`keepSubtitle`). Test channel: `live-subs.ts` (channels 2 and 4 of the made-up provider).
- **Adding a playlist:** `LoadStep`s from the loaders → `Library.story` → `LoadingRows` (also while one opens). Then
  `ChooseGroupsView` when it has five groups or more; the same page is Settings → Live TV → Choose what to see. Hidden, never
  deleted; a kind with every group hidden leaves the tabs.
- **The check of Dec 27** (rules that came out of it; each has a line in the self test):
  - A refresh never loses a kind the provider didn't answer for: `LoadedPlaylist.missing` / `keeping`, `Library.whole`; an
    empty list never replaces a saved one. `Disk.read` keeps a `.last` copy of playlists, settings and favourites.
  - iOS takes the local server's socket away from a suspended app: `LocalStream.listening` calls itself first and opens again
    on the same port (`wake()` on coming back).
  - `Watching.cutShort`: VLC says "ended" when a film's connection is cut; that is a failure, opened again where it was.
  - `SoundWatch`: calls, Siri, headphones. `PlayerModel.takeCommands`: lock screen (also for the bar).
  - Chromecast: `away` closes the player here before the Chromecast opens the link (one connection), `backHere` goes on.
  - `Library.openItems` for a group shown on a page of its own: never `groupItems`, which has locked groups too.
  - Downloads wait for whoever holds the connection: `DownloadCenter.streaming(_:by:)`.
- **iCloud** (`CloudSync.swift`, `CloudView`, `CloudGroup` in the core; Ahmed asked for it on Dec 28, "like Snappier": the Android
  rule "Wi-Fi linking only" stays for Android). An app's own iCloud storage needs a paid Apple Developer account, so it goes
  through a folder of iCloud Drive picked once on each device (security-scoped bookmark, `NSFileCoordinator`,
  `NSFilePresenter`): one file per device, closed (AES-GCM) with a key made from a 12-letter code (PBKDF2), joined by
  `SyncMerge` with the same dates as Wi-Fi linking, so a change can go iPhone → iCloud → iPhone → Wi-Fi → TV. Written 4 s after
  a change, once a minute at most, and on leaving; the others are read every 20 s and when iOS says the folder changed.
  Per playlist it can be off (`SyncSnapshot.without`). Recordings aren't shared: two devices would record on one login.
  Not tried with real iCloud: the simulator has no account, the self test uses a plain folder.
- **Search in every playlist** (`Elsewhere.swift`): the ones not open are searched in their saved copies, read when typing
  rests and let go when Search is left or memory runs low; combined ones are skipped (their parts are there). Hidden, locked:
  that playlist's own rules. A tap opens the playlist, then the thing (`Library.go`). Not the other playlists' TV guides.
- **MAC portals** give links that last a short while, often for one opening: `Library.playable(_:in:)` asks, `LiveShare.linked`
  finds the one being read so a recording and the player share it, `PortalRecorder` / `SharedRecorder.renew` ask again after
  a drop, downloads ask as they start, Try Again asks for a new one, `PortalKeeper` says "still here" every 2 min.
- **Held at 2×** (`PlayerScreen.hurry`, the press is in `PlayerSwipes`; the middle buttons don't fire: `resting`), films only. **Deletes ask** (`AskDelete`).
- **GitHub's Macs:** the quick ones (`macos-15`) can be taken for hours; `[intel]` in the message uses the Intel ones,
  where the simulator is 2-3 times slower (don't compare times). The iPhone's file is always built on Intel.
  `[pics]` takes four pictures only (edit the pattern).
- **Self test:** `-selfTest YES` (`SelfTest.swift`, DEBUG) goes through the app's functions against the full made-up
  provider and writes PASS / FAIL; run by every checked build, alone with `[self]` in the commit's message (~20 min).
- **Opening a page never holds the screen** (Dec 26: Films' first opening was 0.5-0.7 s on the simulator with 120,000
  titles, now about 0.2 s; Series and Live TV about 0.12-0.18 s). It was SwiftUI building the whole page at once, not
  the lists: Home, Films, Series and Live TV come in steps (`step`, `rows`), a frame each, and nothing is built that
  never shows. A commit marked `[stall]` runs only that measurement (an optimised build, four rounds, and
  what the main thread was busy with: `scripts/stall-report.py`).
- **The whole app looked over (`[audit]`, Dec 28-29, `ios-audit.yml`):** code nothing uses (Periphery), warnings, the thread
  checker over the self test (`[threads]`: that alone), and every screen of `AuditUI/audit-screens.txt` dark, light, with large
  text, on a small iPhone and an iPad, in the log (`pics.py`-style `=====BEGIN`). With `[self]` too the app is built as well.
  - **A default in a protocol's extension isn't overridden unless the protocol names it:** `HTTPClient.get(_:headers:)` was only
    in the extension, so MAC portals were asked without MAC, cookie or token until Dec 29. `testSaysWhoItIs`, and the made-up
    portal refuses a box it doesn't know.
  - There is one look: the earlier one (`-oldLook`) is gone. Words that name the device use `Device.word` (iPhone or iPad).
  - Large text: the player, the TV guide's grid and the round buttons stop growing at a size that still fits.
  - `PrivacyInfo.xcprivacy`: add a line when another of iOS's "reasons needed" functions is used.
  - The thread checker is only in the app when it is built for one simulator, and its words come by `simctl launch --console`;
    each run first makes a clash on purpose, which must be told of. Dec 29: 81 of 81 in the self test, no clash told of.
- **Choose what to see (Dec 29, the owner: films and series didn't open a page of their own, not everything could be controlled):**
  `ChooseGroupsView` = a line per kind (tap: its groups, by country when the names say one; the switch: all of them, and back as
  they were) and "Whole countries" over the three. A group is hidden under its own kind: `hiddenGroups` holds the bare name when
  every kind that has it is hidden (as Android writes it), else `"\u{1}MOVIE|name"`, which Android keeps and ignores
  (`AppSettings.setHidden(_:all:in:)`). Saved as each page goes (`SavesChoice`), so closing Settings from an inner page keeps it.
- **Collections (Dec 29, the owner: "it hangs for seconds, then opens"):** the page was a `List` with a `Section` per collection and
  every film in it: a list lays out all its sections as it opens. Timed on the Intel simulator with 30,000 films (2,001 collections):
  96 s held, against 1 s for `CollectionsPage` (a lazy grid, a poster per collection, each opening `CollectionPage`). Never a `List`
  with thousands of sections. `[stall] [pages] [intel]` = only the pages' times, about 30 minutes.
- **The file for the owner has no zip around it (Dec 29):** twice the artifact's zip came down cut short on his iPhone and Files said only
  "Bad message". The `ipa` job now keeps `ThePlayer-iPhone-<run number>.ipa` itself (`upload-artifact@v7`, `archive: false`; the link is the
  same kind). `[file <run id>]` in a commit does the same for an older run's zip, in a minute, and builds nothing.
- **Light or Dark is asked of the window** (`LightOrDark` in Prefs.swift, Dec 29), the player's own page by `DarkPage`; no
  `preferredColorScheme` anywhere. The owner's app stayed white at night on Automatic with his iPhone dark (Dark picked by hand worked). Not
  reproduced on the simulator by turning the phone dark with the app open, playing, behind another app, or Dark then Automatic; the same
  thing does come of a copy whose Info.plist says `UIUserInterfaceStyle` Light, which a signing tool can add: then the screen, the scene and
  the window all say light, so the app can't tell. Settings → Look says what Automatic goes by, and names that mark.
- **Subtitles are on from the start** (Ahmed, Dec 29; `subtitlesOnOnce` turned them on once for copies already installed), in
  `firstSubtitleLanguage` (the phone's first language besides English, Arabic by the region, else English); English when there are none in it.
- **Sports today** (Ahmed picked 10B and 11 from pictures, Dec 30; Android's "Sports today", with Live TV's page): `SportsStage.swift`. It is a
  group of Live TV's page (`LiveGroups.sports`): `LiveStage` with the matches as rows (`MatchList`), the match's name under the picture and
  its channels as buttons (`MatchChannels`). `SportsBoard` works the matches out for Home and Live TV; `Sports.sides` / `initials` in the
  core cut a title into its two sides. No badges or scores: a playlist and its guide send none, and nothing is asked online.
- **The mark** (`Opening.swift`; he picked 12A, 13, 14): a drawing of the logo, never a picture. `OpeningCover` at each start (under a second,
  over the page that gets ready beneath it, moved by Core Animation so a busy main thread doesn't show), `WelcomeView` plays the
  same with SwiftUI, `FillingMark` is the loading page. He said drawn landscapes look made by AI: don't bring such pictures back.
- **Ten things Android had** (Ahmed picked them from a list, Jan 1 2027; Sports and the last channels below):
  `TrackMemory.same` ("*live" / "*vod" hold the last pick; a change in Settings' own languages clears them), `PictureSize` (per channel, film or
  series, by `TrackMemory.key`; the rest follow `settings.aspect`), `Channel.shownName` (films and series cleaned as they are written, `Versions.shown`;
  `name` stays as sent, so copies, searches and what's remembered don't change), `GuideFix` + `WrongGuideView` (`settings.guideOverrides`, this
  iPhone's own, given to the next guide's `GuideMatcher`; "@provider" = the short guide), `ReminderCard` (a window of its own over the player;
  `ReminderRule`: counts ten seconds, only asks over a film, a recording or several screens), `LastPlace` (written on going to the background, read
  once at the next start, half an hour at most), `HomeRows` + `HomeRowsPage`, `Offline.moved` (a waiting download takes the playlist's login of
  today and starts over). Each build keeps its dSYM for 90 days (`dSYM-<run>`), to read that build's crash reports with.
- **Sports complete and the last channels** (he picked 15B and 16 from pictures, Jan 1 2027): `MatchPage.swift` (`SportsFilter`, `SportsChips`, `MyTeams`: a
  followed team is one of `settings.alertWords`, as on Android; `MatchPage` with `MatchAsk`, done once the sheet has closed; `PlayerScreen.beside` opens two
  at once), `MatchWords` in the core (which sport), `SportsBoard.all` (until tomorrow ends; `today` = Home's 18 hours). Player: `LastChannelsRow` over the
  upright list, `ChannelStrip` sideways with "Last channels | the list's own", `SourceTitle` / `SourceSheet` instead of the chips upright. A channel passed over
  with a swipe counts as watched after 10 s (`switchTo(passing:)`).
