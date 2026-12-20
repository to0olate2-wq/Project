# The Player: Android audit

Branch `audit/android`, from `main` at 9.9 (da6ed84). Nothing is deleted or changed in the app's code before the
owner's OK. Each finding is labelled **Confirmed** (seen in code or in the output of a command that was run),
**Likely** or **Suspected**. Anything that could not be run is marked as such.

## Summary (5 lines)
1. Builds, lint and 540 tests pass; no crash or "not responding" on the emulators, even with 300,000 items on 2 GB.
2. The one big fault was slow opening of big playlists ("tidy", 8-13 s every time): fixed in 10.0 (4-6 s).
3. No serious security fault; two small ones (phone-to-phone transfer, the "device started" signal) and some dead code.
4. The interface works on TV and phone; small phones (320 dp) cut the top bar's last buttons.
5. The app already has everything on the brief's market list; the best new idea is a reminder that switches to the channel.

The test playlist the owner gave is never written in this file or anywhere in this public repository.

---

## Phase 1: what the project is (done)

### Platform and libraries (Confirmed, `app/build.gradle.kts` unless named)

| Item | Value | Evidence |
|---|---|---|
| minSdk / targetSdk / compileSdk | 24 / 36 / 36 (Android 7.0 to 16) | lines 17, 21, 22 |
| Language and UI | Kotlin 2.1.0; **Jetpack Compose** (BOM 2025.10.01) for the pages, Android Views only for the player's controls | `build.gradle.kts` (root) 3-5; line 172 |
| Build tools | Android Gradle Plugin 8.9.2, Gradle 8.11.1 | root `build.gradle.kts` 2; `gradle-wrapper.properties` 3 |
| Player engines | **Media3/ExoPlayer 1.11.1** (HLS, DASH, OkHttp source, UI, session, transformer) + Jellyfin FFmpeg audio decoder 1.9.0+1 + **libVLC 3.6.5** | lines 186-206 |
| Database | **No Room.** State is a JSON file (`filesDir/state.json`, `Repository.kt` 48) read with kotlinx.serialization (`ignoreUnknownKeys`, line 47), saved copies of playlists and guides in binary files (`data/Store.kt`), small things in SharedPreferences | |
| Network | **No Retrofit.** OkHttp 4.12.0 called directly, plus DNS over HTTPS | lines 214-215 |
| Dependency injection | **No Hilt or Dagger.** One `Repository` made by `FalakApp` | `FalakApp.kt` |
| Crash reports | **No Crashlytics/Firebase.** The app's own `CrashReports.kt` sends to the project's Cloudflare worker (`stats/`) | |
| Other | Coil 2.7.0 (pictures), WorkManager, tvprovider (Android TV home row), Cast framework 21.5.0 + MediaRouter (Chromecast), ZXing (QR codes), sherpa-onnx 2.0.0 (automatic captions), libtorrent4j 2.1.0-39 (GitHub version only) | lines 199-233 |
| Release build | R8 on (`isMinifyEnabled`, `proguard-rules.pro`), line 68-69 | |
| Versions of the app | two flavors: `github` (the APK people install) and `play` (Google Play); build types debug, release, `bench` (emulator checks only) | lines 75-94 |
| Tests | 100 unit test files + 19 screen-test files (Robolectric, JUnit 4) | `app/src/test` |

### Map of the parts

| Part | Where | Notes |
|---|---|---|
| M3U | `data/M3uParser.kt` (`parse`, line 12) | streams the file line by line |
| Xtream Codes | `data/XtreamApi.kt` (`login` 33, `player_api.php` 268) | large lists streamed |
| MAC portals (Stalker) | `data/Portal.kt`, `data/PortalLinks.kt` | |
| Combined playlists | `data/Combined.kt` | |
| TV guide (EPG) | `data/Epg.kt` (`parse` 177, `parseTime` 388), `data/GuideSources.kt`, `data/ShortEpg.kt`, `data/GuideVerify.kt` | |
| Lists, groups, search | `data/LibraryIndex.kt`, `data/Search.kt`, `data/Tidy.kt`, `data/Discover.kt` | |
| Favorites, history, settings | `data/Repository.kt` (`toggleFavorite` 493), `data/Models.kt` (`Settings` 610), saved in `state.json` | |
| Player | `ui/PlayerActivity.kt` (+ 16 `Player*.kt` files), engines in `ui/ExoBuild.kt` and `player/VlcPlayer.kt`, 21 files in `player/` | |
| Recording, pause live | `record/` (11 files) | |
| Wi-Fi linking, phone remote | `sync/` (9 files) | |
| Torrents | `torrent/` (4 files) | |
| Pages | `ui/` (89 files, ~40,600 lines) | |

Size: 215 Kotlin files, ~65,900 lines in `app/src/main`.

### Where the audit brief doesn't match this project

- No Room, Retrofit, Hilt, Crashlytics, XML layouts or navigation graph, so the checks for them don't apply.
  Dead-code checks will look at Compose functions, Kotlin classes, `res/` and the manifest instead.
- "RTL for Arabic" (Phase 4): the app is left-to-right on purpose since 8.74 (`supportsRtl="false"`,
  `LeftToRightTest`). It will be checked as Arabic text inside a left-to-right app, not as a mirrored layout.
- There is no Android SDK on this machine: building, lint and tests run only in GitHub's CI (Phase 2).

### The owner's test playlist

- **Not reachable from here** (Confirmed: the request got no answer, code 000; this machine only reaches a short
  list of sites).
- GitHub's CI machines can reach it, but this repository is public and its CI logs are public. The safe way is a
  repository secret that the owner adds by hand (the name to use will be given in Phase 3), read by a test that
  prints only counts and times, never names or links.

---

## Phase 2: build and static analysis (done)

How it was run: no Android SDK here, so everything ran on GitHub's CI from this branch. The workflow
`.github/workflows/audit.yml` (this branch only, nothing published) ran lint without its baseline, every build
kind and detekt 1.23.7; its output is on the branch `audit-results`. The normal CI ran the tests on the same commit
(run 50580356294). Checks without a tool were done by searching the code here.

### Builds and tests (Confirmed, `audit-results/steps.txt`)

| Command | Result | APK |
|---|---|---|
| assembleGithubDebug | passed | 104.6 MB |
| assemblePlayDebug | passed | 91.6 MB |
| assembleGithubRelease (R8 on) | passed, no R8 warnings | 82.4 MB |
| assemblePlayRelease (R8 on) | passed | 70.5 MB (unsigned: no Play key on branches) |
| lintGithubRelease, with the baseline (the release rule) | passed | |
| testPlayDebugUnitTest (all unit + screen tests) | **519 tests, 0 failed, 0 errors**, 8 skipped | |

The 8 skipped are the tests that ask real online services (`DiscoverLiveTest`, `PeopleLiveTest`,
`PeopleTimingLiveTest`, `SkipSegmentsLiveTest`): they run only when asked (`[only …]`). Release builds are the
ones R8 can break: both release builds built, but **R8 problems only show when the app runs**, so they are covered
only by the next phases and by a real device.

### Problems found, by severity

No crash-level problem was found by the tools. What they reported, checked by hand:

| # | Finding | Label | Evidence | Fix |
|---|---|---|---|---|
| 1 | Plain http is allowed for the whole app | Confirmed (by design) | `AndroidManifest.xml:47` `usesCleartextTraffic="true"` | Needed: most IPTV providers are http only. The app's own online services are all https (search of every link in the code: only `127.0.0.1`, examples and one torrent tracker are http). Keep, and keep new services on https. |
| 2 | A new phone set up from an old one may copy the app's data (playlists with passwords) | Likely | `AndroidManifest.xml:48` `allowBackup="false"` without `dataExtractionRules` (lint DataExtractionRules). From Android 12, `allowBackup=false` stops the cloud backup but not a phone-to-phone transfer | If the owner wants none: add `dataExtractionRules` that exclude everything. The cloud backup is off already. |
| 3 | Any app on the device can send "device started" to the recording receiver | Likely, low | `AndroidManifest.xml:116-123`: `RecordReceiver` exported with `QUICKBOOT_POWERON`, which Android doesn't protect; `RecordingService.kt:221-224` then re-plans alarms and may open the app if "Open when the TV starts" is on | Check the action came from the system (or drop `QUICKBOOT_POWERON` if no target box needs it). |
| 4 | Other apps can open the app on a page or play one of the user's own channels | Suspected, low | `MainActivity.kt:442-469` reads `EXTRA_PLAY`, `EXTRA_RESUME`, `EXTRA_OPEN`… from any intent (it must be exported to be launched) | Nothing from outside is played as a link: only keys of the user's own channels. Acceptable; noted only. |
| 5 | The saved state is read on the main thread when the app starts | Likely, low | `FalakApp.kt:56` → `Repository.kt:52` `MutableStateFlow(readState())` → `SafeFile.read(state.json)` | Fine while the file is small; measure its size on the owner's box in Phase 4 before changing anything. |
| 6 | A value read in a way that doesn't update | Confirmed, minor | lint StateFlowValueCalledInComposition, `PlaylistSwitch.kt:517` (`vm.state.value` inside the Remove window) | Use `collectAsState`; the window is short-lived, so the effect is small. |
| 7 | Phone Home redraws as the list scrolls | Likely, minor | lint FrequentlyChangingValue, `MarqueeBrowse.kt:629` (`listState.firstVisibleItemIndex` read while drawing; TVs skip it) | Read it in `derivedStateOf`. |
| 8 | Checks that can never change the result | Confirmed, no effect | Kotlin warnings "Condition is always true/false": `PlayerEpisodes.kt:97`, `PlayerRecording.kt:187`, `RamadanUi.kt:129` | Remove the extra check. |
| 9 | Old Android functions still used | Confirmed, no effect today | 18 "deprecated" warnings (e.g. `Locale(String)` in `Addons.kt:455`, `TrackMemory.kt:80`; Media3 audio buffer settings `ExoBuild.kt:177-186`) | Replace when touching those files. |

Reported by the tools and **checked to be wrong** (no change needed):
- lint NewApi ×7 (`CrashLog.kt:37`, `Repository.kt:107`, `TvHomeRow.kt:56`, `WatchNext.kt:44-60`): `CrashLog` is only
  called on Android 11 (`ExitReasons.kt:81`, `@RequiresApi(R)`), `TvHomeRow`/`WatchNext` only after
  `WatchNext.supported` (`WatchNext.kt:30-32`, Android 8+), `Repository.kt:107` is a map lookup, not a regex group.
- lint StaticFieldLeak ×8 (`OfflineCenter`, `RecordCenter`, `Stats`, `GallerySave`): all keep the application's
  context (`OfflineCenter.kt:94`, `RecordCenter.kt:56`, `Stats.kt:60`, `GallerySave.kt:89`), which can't leak a page.
- lint RestrictedApi ×44 and UnsafeOptInUsageError ×292: tvprovider builders (guarded as above) and Media3's
  marked functions; known and listed in `app/lint-baseline.xml`.
- lint ByteOrderMark `Hls.kt:33`: a byte-order mark the code looks for on purpose.

### The audit brief's checklist

| Check | Result | Label |
|---|---|---|
| ExoPlayer released in onStop/onDestroy | Yes: the player in `onStop` (`PlayerActivity.kt:1144` → `PlayerPlayback.kt:80-95`, VLC too), small pictures (`GuidePreview.kt:349-455`), two screens (`DualPane.kt:160`, `PlayerMultiView.kt:235`), Listen mode (`ListenService.kt:316`) | Confirmed |
| Context or Activity leaks | None found: long-lived objects keep the application context; the one Activity kept is a `WeakReference` (`RemoteServer.kt:48`) | Confirmed for what was searched |
| Network or file work on the main thread | The network calls in the pages and player run in `Dispatchers.IO` (`PlayerTracks.kt:547`, `PlayerEpisodes.kt:45`, `BackupUi.kt:98`); `runBlocking` once, on the sync server's own thread (`SyncServer.kt:58,466`); the start-up read in finding 5 | Likely (a search, not a run) |
| GlobalScope / coroutines without a lifecycle | GlobalScope: 0. Four long-lived scopes for app-wide work: `Torrents.kt:58`, `AutoSync.kt:121`, `SpeechModel.kt:52`, Repository's | Confirmed |
| Empty catch | None in Kotlin; 5 in the JavaScript of the phone-remote pages (`RemotePage.kt`, `SyncPage.kt`) | Confirmed |
| Swallowed errors | detekt: 157 SwallowedException, 172 TooGenericExceptionCaught, mostly `runCatching` on purpose; since 9.0 the important ones are noted (`Caught.note`), **but not yet in the player's files** (CLAUDE.md, 9.0) | Confirmed |
| `!!` | 20 uses, each after a null check or on a value set just before (e.g. `ConnectionUi.kt:94-116`, `Compact.kt:90`) | Likely safe |
| Cleartext | See finding 1 | Confirmed |
| Links or keys in the code | No keys or passwords. OpenSubtitles' key is the user's own (`Subtitles.kt:25`). The counter's address comes from CI, not the code (`build.gradle.kts:28-30`) | Confirmed |
| TV manifest | `LEANBACK_LAUNCHER` (66), `banner` (45), touchscreen not required (34), leanback not required (33) | Confirmed |

### Dead code

Found by searching every name declared in `app/src/main` across all sources (main, github, play, bench, tests,
manifest, resources) and by detekt. R8's own list of what it removed (`audit-results/r8-usage.txt`) was also
made, but it mixes in code that was only moved or merged, so it wasn't used as proof.

**Not used anywhere** (Confirmed by search; nothing in the app looks names up at run time):

| Code | Where |
|---|---|
| `resetToday` | `data/KidsTime.kt:179` |
| `Settings.playerRotation` (unused since 8.10; older versions' files carry it, which is harmless to drop) | `data/Models.kt:699` |
| `listIds` | `data/Repository.kt:503` |
| `clearGuideFixes` | `data/Repository.kt:1426` |
| `ruleFor` | `record/RecordCenter.kt:226` |
| `toggleLockedGroup` | `ui/LibraryViewModel.kt:2251` |
| `renamePlaylist` | `ui/LibraryViewModel.kt:2317` |
| `focusInk` | `ui/PlayerActivity.kt:2077` |
| `FontSpan` (the class) | `ui/PlayerActivity.kt:2633` |
| `focusBackground` | `ui/PlayerControls.kt:189` |
| Parameters never read: `state` (`ArrangeUi.kt:136`), `sections` and `onPlay` (`Sidebar.kt:154,159`), `onGuide` (`Classic.kt:106`); a loop counter never read, `round` (`TitleMatch.kt:134`, harmless) | |

**Used only by tests** (kept on purpose): about 30 `…ForTest` / `preview…` hooks, plus `Hls.durationMs`
(`record/Hls.kt:24`) and `Ring.newestTime` (`record/Ring.kt:122`).

**Resources:** lint found 2 "unused" (`exo_styled_controls_fastforward/rewind`), both **wrong**: they replace
Media3's own pictures, which its style uses by name (Media3 1.11.1 `res/values/styles.xml:67`,
`drawables.xml:47`). No unused resources.

**Not checked:** ktlint isn't set up in the project (style only, skipped). detekt's 6,724 findings are mostly
style (3,022 numbers written in place, 2,017 long lines, 314 Compose function names); its 3 "large class" findings
(`Repository`, `LibraryViewModel`, `PlayerActivity`) are known; they aren't faults.

## Phase 3: function tests (done)

How it was run: new tests in `app/src/test/java/app/falak/player/audit/` (this branch only), run by the
`functions` job of `.github/workflows/audit.yml` on GitHub's CI. The owner's playlist is the repository secret
`TEST_PLAYLIST_URL`; the test prints only counts and times, and the job publishes only those lines (branch
`audit-results-3`, file `summary.txt`) after checking no part of the secret is in them. **15 of 15 tests passed**
(run 50588482242). The existing 519 tests also passed on this branch (Phase 2).

### Made-up inputs (no network)

| Test | Result | Label |
|---|---|---|
| M3U, a healthy file | 3 of 3 read; name, group, tvg-id, logo, link and the guide link right | Confirmed |
| M3U, 60,000 channels | read in 427 ms on the CI machine (8 MB) | Confirmed (a TV box is several times slower) |
| M3U, Arabic names, UTF-8 with a byte-order mark | names and groups unchanged | Confirmed |
| M3U, broken lines (info without a link, a link without info, a blank line, Windows line ends, an unclosed quote, an empty name, a last line without a link) | no crash; the 2 good channels right; the 3 links without usable info are kept, **named after the file** ("4.ts") in "Uncategorized"; **the channel with the unclosed quote loses its name** | Confirmed, minor |
| M3U, no tvg-id | gets a guide key from its name (`name::plainname`) and is fed by a guide that names it the same | Confirmed |
| Xtream, wrong login | refused: "Login failed: check username and password" | Confirmed |
| Xtream, expired account | refused: "Account status: Expired"; the end date is read | Confirmed |
| Xtream, no answer | gives up at the time limit (1 s in the test) with a timeout | Confirmed |
| Xtream, broken answers | not JSON, cut-off JSON, empty: all refused clearly. **A channel list cut off half-way fails the whole list** (EOFException) instead of keeping what came; the app then keeps its saved copy (`Downloads.withRetries` tries again first) | Confirmed, low |
| TV guide, 150,000 programmes (27 MB, gzipped) | read in 495 ms; 1,000 of 1,000 channels fed; only the next 48 h kept (99,000) | Confirmed |
| TV guide, time zones | the same programme written in +0000, +0300 and −0500 lands at the same time | Confirmed |
| TV guide, a channel it doesn't have | no crash; that channel has no programmes | Confirmed |
| Favorites and settings after a restart | read back from `state.json` as a new start does: favorite and 2 settings kept | Confirmed |
| A save file cut off by a power cut | the last good copy (`.bak`) is used, the app doesn't start empty | Confirmed |

### The owner's playlist (from GitHub's machines, not from the owner's box)

| Check | Result | Label |
|---|---|---|
| The M3U link (`get.php`) | **refused with HTTP 884.** The app already knows this provider habit: it loads such links through Xtream instead (`Repository.kt:1139-1141`, `XtreamApi.kt:324-331`) | Confirmed |
| Xtream login and account | login in 777 ms; Active, 168 days left, 0 of 1 connections in use; the server gives no time zone | Confirmed |
| Xtream lists | **299,146 items in 15.4 s** (57,647 live, 190,173 films, 51,326 series); download and reading together, on a fast machine | Confirmed |
| The provider's TV guide | 78.4 MB read in 4.5 s; it lists 4,430 channels; **only 4,860 of 47,528 live channels (10%) get programmes from it**, 4,705 have one on now | Confirmed |
| The provider's short guide (`get_short_epg`) | HTTP 500 | Confirmed from CI; it may answer from a home connection |
| 5 live streams | all HTTP 511 | Confirmed from CI. Providers often block data centres; **not a verdict on playback** |

What follows from it:
1. **Size:** this is the owner's ~297,000-item playlist from his Formuler reports (CLAUDE.md, 8.67-8.68). 15 s on
   a fast machine means much longer on the box: opening speed and memory on it stay the main risks (Phase 4).
2. **Guide coverage:** the provider's guide feeds about 1 live channel in 10. The free guides the app adds by
   itself (8.95) fill more on the device; how many wasn't measured here (they come from another site).
3. **Short guide answering 500:** if it does that at home too, the app's guide check against the provider
   (8.95-8.97) does nothing for this provider. Suspected, needs a check from the owner's network.

### Not tested here (needs a phone or TV)

| Brief item | Status |
|---|---|
| Fast channel changes | not run; the held key (9.6) has a screen test (`HoldChannelKeyScreens.kt`) |
| Network lost and back | not run; the rule is unit-tested (`InternetWaitTest`, `FreezeRuleTest`) |
| Several audio and subtitle tracks | not run; timing and memory are unit-tested (`SubtitleTimingTest`, `SoundTimingTest`) |
| Back from the background, picture-in-picture | not run (no unit test for PiP) |
| Real streams playing | not run: the provider refuses GitHub's machines (HTTP 511) |
| Crash reports | they go to the owner's counter page (`stats/`), which this audit doesn't read. **The owner reports none in the last 14 days, with the latest versions** (reported by the owner, 20 Dec 2026). The app only sends a report when it can (crash, freeze, slow opening), so a quiet page is a good sign, not proof |

## Phase 4: the interface (done)

How it was run:
- **Emulators** (GitHub CI, the `device` job): an Android 11 TV (1080p, like the owner's Formuler) and an Android 14
  phone, both with **2 GB of memory** (flag `[lowram]`, this branch only), against the made-up Xtream provider in
  `tools/device/server.py` at **~300,000 items** (`[owner]` = SCALE 43: 10,081 channels, 232,200 films, 25,800
  series). Three runs: the walk (`[device] [lowram]`, run 587), smoothness (`[smooth]`, run 588), opening time and
  memory (`[huge]`, run 589). Results: branches `device-tv`, `device-phone`, `device-*-smooth`, `device-*-huge`.
- **Screen tests** (Robolectric, `app/src/test/.../audit/AuditUiScreens.kt`, 6 classes, all passed): Back on every
  page, the main tasks, and four phone shapes, with an Arabic playlist served from the test machine. Pictures:
  branch `audit-results-3`, folder `pics/`. With them the whole suite is **540 tests, 0 failed** (run 591; 9
  skipped: the 8 online ones and the owner's playlist, which runs only when asked).
- **Emulators draw with the processor** (CLAUDE.md, 8.69): their frame times compare pages, not a real box's feel.
  Their 2 cores are x86, not the Formuler's ARM: opening times there are a guide, not the box's.

### What was found

| # | Finding | Label | Evidence | Fix |
|---|---|---|---|---|
| 1 | **Opening a big playlist spends most of its time in one step, "tidy": 8–10 s on the TV emulator and 12–13 s on the phone, at every opening**, even from the saved copy. Before 9.3 the same step took 0.1–0.9 s after the first opening (8.68's measurement). What changed in 9.3: "merge duplicate channels" became on by default. The channel-name cleaning is remembered between openings (`Tidy.kt:55-70`); the duplicate check isn't: it works out a key for every live channel with several patterns at each opening (`Tidy.kt:27-32`, `mergeKey` 163-172). The owner's box has ~57,600 live channels (5.7× the emulator's) on slower cores | **Likely** (strong: the times are measured; which half of "tidy" is slow is inferred) | `device-tv-huge/summary.txt`: "tidy 9357 / 8578 / 7882 ms"; `device-phone-huge`: "tidy 12723 / 12916 ms"; "Tidy names true, merge true" | First a run with merging off to prove it (one emulator run), then remember the merge keys like the cleaned names |
| 2 | Opening is "ready" after 11.6–13.7 s on the TV emulator and 17–18 s on the phone emulator from the saved copy; the first opening (download included) 36 s / 76 s | Confirmed (emulator) | same files, "ready after … ms" | Mostly finding 1 |
| 3 | The screen freezes 0.5–1.0 s once or twice in the first 15 s of each opening | Confirmed (emulator) | "stalls in the first 15 s: 1-2 stalls, biggest 31-49 frames (~517-818 ms)" | Look at it after finding 1 |
| 4 | Memory with ~300,000 items on a 2 GB TV: the app used 393 MB in all (Java 142 MB, native 193 MB) and **stayed running, no crash, no "not responding"**; the first opening ran the garbage collector 60 times (27 s in all, 3 times it stopped the app) | Confirmed (emulator) | `device-tv-huge/summary.txt` (memory, garbage collection) | — |
| 5 | On a small phone (320 dp wide) the top bar's last buttons go off the screen: the bell is cut and the refresh button is missing; "Automatic" in Look & start is cut to "Automati" | Confirmed (picture) | `pics/audit-phone-small-home.png`, `…-live.png`, `…-settings.png` vs the 411 dp phone | Let the tools fold into a "more" or drop the refresh button below a width |
| 6 | An Arabic name with a year shows "(1976)" on the other side under the poster than on the poster itself | Suspected, minor | `pics/audit-phone-arabic-films.png` | Give the caption the text's own direction (as the poster does) |
| 7 | One 4.3 s freeze when the phone's keyboard first opened for the search | Suspected: the emulator's keyboard starting | `device-phone-smooth/summary.txt` "classic-search … biggest 256 frames"; the busy places are Android's own, plus waiting in the search box's focus request | Check on a real phone |

### What works (Confirmed)

| Check | Result | Evidence |
|---|---|---|
| Back on every page (TV) | Settings, Recordings, Downloads, What's new, TV guide, Groups, Playlists, Arrange → back to the lists; Profiles, Devices, Phone remote, Locks → back to Settings; a film's page → back; a Live TV group → the groups; Home → asks "Leave The Player?" (Stay / Exit). Nothing stuck, the app never closed by itself | `summary.txt` "tv back…", `pics/audit-tv-back-on-home.png` |
| Add a playlist | an M3U with Arabic names added through the app's own Add path; the first-time "What do you want to see?" page shows the Arabic groups | `pics/audit-tv-added.png` |
| Search | "العربية" and "news" each find 2 | `summary.txt` "tv search" |
| Favorites | added, saved, and listed on the Favorites page (Arabic name shown right) | `pics/audit-tv-favorites.png` |
| Open a channel | the player starts | `summary.txt` "tv open a channel: player started: true" |
| D-pad focus (TV emulator) | the remote's place is visible on cards, the menu, buttons and the player's pills; the walk reached every page and came back | `device-tv/*.png` (03-home, 04-menu, 11-film-page, 15-film-controls) |
| Crashes and "not responding" | 0 in every emulator run (walk, smoothness, opening ×4 each) | each `summary.txt` |
| Search speed with ~300,000 items | 65–650 ms per letter on the phone emulator | `device-phone-smooth/summary.txt` |
| Phone on its side, tablet | laid out without anything cut | `pics/audit-phone-land-*.png`, `pics/audit-tablet-*.png` |
| Arabic phone (Egypt) | the app stays left to right on purpose (8.74); Arabic names and groups read correctly | `pics/audit-phone-arabic-*.png` |

### Not done

- **A real TV box with 1–2 GB.** The emulator had 2 GB but different cores; the owner's own "Slow to open" reports
  from the Formuler are the real measure. None arrived in the last 14 days (owner), but they are sent once per
  version only.
- The saved state's size on the owner's box (Phase 2, finding 5): not measured.
- Typing into the Add window by hand (the tests use the app's own Add path with the address filled in).

## Phase 5: market comparison (done)

How it was done: web searches (20 Dec 2026) for TiviMate, OTT Navigator, IPTV Smarters Pro, Sparkle TV and XCIPTV.
Most search results about these apps are IPTV sellers' advertising pages (many PDFs on unrelated sites); they were
not used as proof. Used instead:
- the developers' own words: APKMirror copies of their release notes and store descriptions, Sparkle's own subreddit;
- the Samsung store listing (Smarters);
- TROYPOINT's app pages (a known review site).

Google Play pages could not be opened from here (they need the owner's OK for each address).
**Reported** = what one of those sources says; not tried in the apps.
The Player's column was checked in the code (file named).

### The brief's list: The Player has all of it

| Feature | The Player | Who offers it | Label |
|---|---|---|---|
| TV guide grid | Yes (`ui/GuideScreen`, Classic/Grid rows) | all five | Confirmed (code) |
| Catch-up / pause live | Yes (`Catchup`, `record/Capture` ring, 8.7) | TiviMate Premium, Sparkle Plus, XCIPTV, Smarters | Confirmed / Reported |
| Recording, scheduled | Yes (`record/RecordCenter`, series rules) | TiviMate Premium, Sparkle Plus, XCIPTV | Confirmed / Reported |
| Several screens | Yes, up to 4 (`PlayerMultiView`, `MAX_SCREENS`) | TiviMate, Sparkle, Smarters (4), XCIPTV | Confirmed / Reported |
| Parental PIN | Yes, with a wait after 5 wrong tries (`PinGuard`, 8.74) | all five | Confirmed / Reported |
| Auto frame rate | Yes, TVs (`player/FrameRateMatch.kt`, Settings "Match frame rate") | TiviMate Premium, Sparkle, OTT Navigator | Confirmed / Reported |
| Continue watching | Yes (films, series, add-ons) | Smarters ("progress"), OTT Navigator | Confirmed / Reported |
| One search for everything | Yes (8.70 search page, people, "On TV now") | Smarters, Sparkle (channels, programmes, films, series) | Confirmed / Reported |
| Several playlists | Yes, with a quick switcher (8.92-8.93) | TiviMate Premium, Sparkle Plus, Smarters | Confirmed / Reported |
| Arrange and hide groups | Yes (Arrange, Groups page, pins) | TiviMate, Sparkle (custom categories, 1.9.6) | Confirmed / Reported |
| Backup and restore | Yes, password option (9.0) | Sparkle (with sort order, 2.0.2), XCIPTV, Smarters | Confirmed / Reported |
| Last channel on start | Yes (Settings "When the app opens") | TiviMate Premium | Confirmed / Reported |
| Typing a channel number | Yes (`PlayerChannels`, typed numbers) | Sparkle ("index as channel number") | Confirmed / Reported |
| Another player app | Yes, with headers (`player/ExternalPlayer.kt`, 8.35) | XCIPTV, Smarters | Confirmed / Reported |

Also present and offered by others: profiles (OTT Navigator), pin to Home (OTT Navigator), Chromecast (OTT
Navigator), MAC portals (OTT Navigator, Sparkle, XCIPTV), sleep timer (Sparkle 2.1.0), remote key jobs
(TiviMate, Sparkle), account end date (Smarters), connection check (Smarters' speed test), cleaning names
(TiviMate's prefixes and suffixes).

### What others have and The Player doesn't

| Feature | The Player | Who offers it (source) | Impact | Difficulty |
|---|---|---|---|---|
| A reminder that switches to the channel by itself when the programme starts | No: a notification and a banner with "Watch" (`ProgramAlerts.kt:169-206`) | TiviMate Premium, "reminder to automatically play the channel" (TROYPOINT) | Medium-high (sports, the start of a match) | S |
| Recordings into a folder the person picks: a USB drive, or a network drive (NAS) | **Correction (10.2): a USB drive or memory card can already be picked** (Settings → Recordings, `RecordCenter.places`, `getExternalFilesDirs`); only a network drive is missing | TiviMate, to a NAS (Reported only by sellers' pages: weak) | Medium (boxes have 8-16 GB) | M for a picked folder (Android's folder picker); L for network drives |
| A smaller download | 82.5 MB (one APK for every processor) | TiviMate 5.3.2: 9 MB (TV build) / 20 MB; Sparkle 2.4.1: 14 MB (APKMirror, APKCombo) | Medium (each update on a slow box) | M: one APK per processor type (armeabi-v7a for the Formuler) needs the updater to pick the right one and the release to carry 2-3 APKs (an exception to "only the APK" to agree first) |
| Home TV servers: Tvheadend, Enigma2, HDHomeRun, Jellyfin, DVBLink, DVBViewer | No (only M3U, Xtream, MAC portals, add-ons) | Sparkle (its store text names them) | Low for the owner's users (IPTV providers) | L |
| Files on the home network (DLNA/UPnP) | No | OTT Navigator (alternatives site, weak) | Low | M |
| More than 4 screens | 4 | TiviMate up to 9 (Reported, sellers' pages: weak) | Low: **the owner's account allows 1 connection at a time** (Phase 3), so even 2 screens need a second account | S |

Not recommended:
- **Cloud sync** (OTT Navigator Premium): the owner chose Wi-Fi linking only (CLAUDE.md, 8.2).
- **A built-in VPN**: XCIPTV dropped its own in 6.0.

**Not a feature but worth knowing (Reported, free-codecs.com):** TiviMate left Google Play again in 2026. A push by
sports rights holders also took down 36 IPTV players, among them XCIPTV, IPTV Smarters Pro and Televizo.
The Player's GitHub copy doesn't depend on the Play Store.

### Top 5

1. **The reminder that switches to the channel** (S). The others: a notification only, or a switch only while
   the player is open. Proposed: when the programme starts and the app is open (lists or player), a 10 s
   countdown "Switching to … · Stay" then the channel. The app closed: a notification only, as now. A setting to
   turn it off.
2. ~~Recordings into a folder you pick, USB included~~: already there (USB drive or memory card); a network drive (NAS) is L and only weakly reported.
3. **A smaller download** (M), with the owner's OK on the release carrying more than one APK.
4. **Home TV servers** (L): only if the owner's users ask.
5. **DLNA** (M): only if asked.

Sources (pages read for this phase):
- [TROYPOINT: TiviMate](https://troypoint.com/tivimate-iptv-player/)
- [r/SparklePlayer: release 2.1.0 and features](https://axebps-redlib.hf.space/r/SparklePlayer)
- [APKMirror: Sparkle TV 1.9.6](https://www.apkmirror.com/apk/hede-konsulttjanst-ab/sparkle-tv-iptv-player/sparkle-tv-iptv-player-1-9-6-release/), [2.0.2](https://www.apkmirror.com/apk/hede-konsulttjanst-ab/sparkle-tv-iptv-player/sparkle-tv-iptv-player-2-0-2-release/), [2.0.0](https://apkmirror.com/apk/hede-konsulttjanst-ab/sparkle-tv-iptv-player/sparkle-tv-iptv-player-2-0-0-release/sparkle-tv-iptv-player-2-0-0-android-apk-download)
- [APKCombo: Sparkle TV 2.4.1](https://apkcombo.com/sparkle/se.hedekonsult.sparkle/)
- [APKMirror: OTT Navigator 1.6.7.7](https://www.apkmirror.com/apk/sia-scillarium-studio/ott-navigator-iptv/ott-navigator-iptv-1-6-7-7-release/), [1.6.9.4](https://apkmirror.com/apk/sia-scillarium-studio/ott-navigator-iptv)
- [APKMirror: XCIPTV 2.0.0 description](https://www.apkmirror.com/?p=5487703), [XCIPTV 6.0](https://www.apkmirror.com/apk/ottrun/xciptv-player/xciptv-player-6-0-release/)
- [Samsung store: IPTV Smarters Pro](https://www.samsung.com/us/appstore/app/G20264015560)
- [TROYPOINT: IPTV players](https://troypoint.com/iptv-players/)
- [APKMirror: TiviMate 5.3.2 (TV)](https://www.apkmirror.com/?p=14174376)
- [free-codecs.com: TiviMate left the Play Store](https://free-codecs.com/news/tivimate-has-vanished-from-the-play-store-again.htm)

## Fix plan (after all phases)

Nothing below is started without the owner's OK. Ordered by value for the effort; each is one release.

| # | What | From | Size | Notes |
|---|---|---|---|---|
| ✓ | Big playlists open quicker | Phase 4 #1-2 | done | 10.0, below |
| ✓ 1 | (10.1) Small safe fixes, one release: the M3U channel with an unclosed quote keeps its name; the Remove window reads the state properly (`PlaylistSwitch.kt:517`); phone Home reads the scroll in `derivedStateOf` (`MarqueeBrowse.kt:629`); the 3 checks that never change anything | Phase 2 #6-8, Phase 3 | S | nothing the owner sees changes, except the M3U name |
| ✓ 2 | (10.2) Small phones (320 dp): the top bar's tools fit (the refresh button moves to More below a width); "Automatic" not cut | Phase 4 #5 | S | pictures before/after first |
| ✓ 3 | (10.2) The reminder that switches to the channel | Phase 5 top 1 | S | pictures first |
| ✓ 4 | (10.1, the owner: "a new phone starts empty") Security: phone-to-phone transfer copies nothing (`dataExtractionRules`), and "device started" accepted from the system only | Phase 2 #2-3 | S | the owner decides on #2: a new phone would then start empty (his backup file or Wi-Fi linking bring things over) |
| ✓ 5 | (10.1) Remove the dead code (the list in Phase 2) | Phase 2 | S | only with the owner's OK; nothing the owner sees changes |
| ✓ 6 | (10.2) Measured: ~90% drawing (the emulators draw with the processor), the app's own work < 5%; settings files now read early. Measure the freezes of 0.5-1 s after opening, then fix what they show | Phase 4 #3 | M | emulator run first |
| 7 | ~~Recordings to USB~~: already in the app (Settings → Recordings); a network drive only if the owner wants it | Phase 5 top 2 | — | correction |
| 8 | A smaller download (one APK per processor) | Phase 5 top 3 | M | changes the release rule "only the APK": owner's OK |
| — | Not proposed: keeping half of a cut-off Xtream list (Phase 3); it would replace a good saved copy with fewer channels. The Arabic caption's direction (Phase 4 #6, Suspected) and the keyboard freeze (Phase 4 #7) wait for a real phone | | | |

### Phase 4, finding 1: fixed in 10.0 (build-594, approved by the owner)
- Cause confirmed: `Tidy.mergeKey` (merge duplicates, on by default since 9.3) was worked out for every live channel at every opening, and `qualityRank` (three regexes) ran inside the sort's comparator.
- Fix: merge keys are remembered and kept in `cacheDir/<id>.tidy` (MEMO_VERSION 2); each copy's quality is worked out once.
- Evidence, from emulators with 301,348 items and 2 GB (runs 50601529430 and 50603473662, branches device-*-huge):
  - Reopening, "tidy": TV 8–10 s → 1.3–1.5 s; phone 12.7–12.9 s → 2.3–3.4 s.
  - Ready after reopening: TV 11.6–13.7 s → 4.2–5.2 s; phone 17–18 s → 5.8–6.4 s.
  - The first opening after the update is unchanged (keys are worked out once).
  - 520 tests passed, 0 failures.
- Not tried on the owner's Formuler.
