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
- A playlist's saved copy is `<id>.tplist` (`ChannelPack`, PlayerCore), with what tidying decided. It is read, and the
  lists are made (`PreparedList`), away from the screen; the app must never read a playlist on the main thread.
- Checks with real streams: `scripts/test-provider.py` is a made-up provider that allows one connection. A commit
  marked `[play]` runs only those (pictures p1-p8; "Played" and "What the provider was asked for" in the log).
  Dec 25: build 87 started a channel there in 16.5-16.9 s, build 89 in 2.2-3.9 s (simulator).
- No iCloud and no Google sign-in: linking with Android is Wi-Fi only, as on Android.
