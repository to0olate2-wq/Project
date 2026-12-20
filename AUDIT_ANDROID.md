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

## Phase 2: build and static analysis (not started)
## Phase 3: function tests (not started)
## Phase 4: interface tests (not started)
## Phase 5: market comparison (not started)
## Fix plan (after all phases)
