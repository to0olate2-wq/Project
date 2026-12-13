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

- Apple's player (AVPlayer) reads HLS and MP4. Xtream live channels are asked for as `.m3u8`
  (Android uses `.ts`); other formats (`.ts` links in M3U files, `.mkv` films) need the VLC player,
  which comes in a later stage.
- No iCloud and no Google sign-in: linking with Android is Wi-Fi only, as on Android.
