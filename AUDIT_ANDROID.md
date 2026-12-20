# The Player: Android audit

Branch `audit/android`, from `main` at 9.9 (da6ed84). Nothing is deleted or changed in the app's code before the
owner's OK. Each finding is labelled **Confirmed** (seen in code or in the output of a command that was run),
**Likely** or **Suspected**. Anything that could not be run is marked as such.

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

## Phase 3: function tests (not started)
## Phase 4: interface tests (not started)
## Phase 5: market comparison (not started)
## Fix plan (after all phases)
