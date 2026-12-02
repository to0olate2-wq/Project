# The Player — handoff (after 8.65)

Start of a new chat: read `CLAUDE.md` in the repo (to0olate2-wq/Project). It holds every rule, design decision and version note up to 8.65. This file only says where things stand.

## Where things are
- **Latest release:** 8.65 (tag `build-393`, only `ThePlayer-8.65-build393.apk`). `dev` and `main` are in step.
- **Look in use by the owner:** Classic (TiviMate-like) on a Formuler Z11 Pro MAX (Android 11), plus a phone.
- **Updates:** one-tap in the app (8.63, needs the install permission; Play Protect may warn: "Install anyway").
  The Formuler had 8.62 (downloader version, no file visible): told to install 8.63 once by hand with
  Downloader from `github.com/to0olate2-wq/Project/releases/latest`; after that one tap.

## Done in the last chat (8.57 → 8.65)
- 8.57 big playlists faster, phone Live TV, ambient fixes, "What do you want to see?" after adding a playlist.
- 8.58 DNS over HTTPS for blocked server names.
- 8.59 edit everything of a playlist; phone Live TV like the TV.
- 8.60 Classic look (replaces Spotlight).
- 8.61 icon-only rail, groups first in Classic Live TV, no reload going full screen, Playlists/Add-ons in Settings.
- 8.62 Settings order; Left no longer opens the guide.
- 8.63 Home back in Classic, previews without pressing, one-tap updates back.
- 8.64 Settings → Playlists / Add-ons show on rest; the group you came from is on top with the remote on it;
  opening a group puts the remote on its first channel; no names beside rail icons; the rail keeps the remote
  while going up and down it.
- 8.65 a channel goes on in the list it was opened from (Favorites, Recently watched, your lists, its group):
  Up/Down, the in-player channel list (OK), the Cinema panel's Watch, and "open last channel at start".

## Not tried on a real TV or phone (say so when asked)
- Everything from 8.57 on was checked only by CI tests and the emulator walks (`[device] [classic]`).
- 8.65: playing from Favorites / Recently watched and pressing OK in the player.
- Still starting in the channel's group: Android TV home row, reminders, hand-off from the phone.

## Owner's way of working
- Not a developer: short, plain answers, answer first. He tests on his Formuler and phone and reports back.
- Releases carry only the APK; CI screenshots are for checking, never sent to him.
- Design changes: show him pictures (JPG) first and wait for his OK.
