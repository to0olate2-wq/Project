<p align="center">
  <img src="docs/images/hero.jpg" alt="The Player on a TV and a phone" width="100%">
</p>

<p align="center">
  <a href="https://github.com/to0olate2-wq/Project/releases/latest"><b>⬇ Download the latest version</b></a>
  &nbsp;·&nbsp; Android 7.0 and newer &nbsp;·&nbsp; Android TV, phones and tablets
</p>

---

**The Player** is an IPTV player for Android TV and Android phones. Add your provider's playlist and you get
Live TV with a full TV guide, films and series with posters and "continue watching", recordings, and a
player built for the remote as much as for touch. It is free, with no ads and no account.

> **No channels are included.** The Player plays only the playlists you add from your own provider.

## Three looks, your choice

<p align="center"><img src="docs/images/looks.jpg" alt="The Cinema, Classic and Grid looks" width="100%"></p>

Pick the look that suits you in **Settings → Look & start**:

- **Cinema**: big artwork and rows, like the streaming apps. This is how it starts on a phone.
- **Classic**: a familiar IPTV layout, with groups and channels first and a guide row for each channel. This is
  how it starts on a TV.
- **Grid** (TV only): Live TV opens on the guide; press Left for the groups and Left again for the menu.

There are seven accent colours, and light and dark themes. The menu stays in the same place in every look, and you
choose what is in it: the menu on the TV and the tab bar on the phone can both be rearranged.

## Made for the TV remote

<p align="center"><img src="docs/images/tv.jpg" alt="Live TV, the channel list, a series page and the player on a TV" width="100%"></p>

- **Live TV** with a small picture that plays when you stop on a channel, and goes full screen without opening
  the channel again.
- **The channel list while you watch**: hold ▲ or ▼, or press OK in Classic and Grid. It opens on the channel
  you are watching.
- **TV guide**: a timeline of every channel, from your provider or from XMLTV links you add. Free guides fill in
  channels that have none, and the app checks for programmes that belong to another channel.
- **Player**: audio and subtitle tracks, subtitle and sound timing, speed, picture size and a sleep timer open in
  one side panel, with start over and catch-up where the provider has them. Turn off the buttons you don't use.
- **Pause and rewind live TV**, record a programme now or from the guide, and set series recordings.
- **Reminders** that switch to the channel when the programme starts.
- **Up to four channels at once** on one screen.

<p align="center"><img src="docs/images/more.jpg" alt="Settings on a TV and four channels at once" width="100%"></p>

## On your phone too

<p align="center"><img src="docs/images/phone.jpg" alt="The Player on a phone: Home, Live TV, a series, the Classic look and Settings" width="100%"></p>

- A tab bar with up to seven tabs of your choice, a mini player you can drag anywhere, and picture-in-picture.
- The same buttons upright and on its side.
- **Chromecast** support, a screen lock while watching, and downloads to watch offline.
- **Hand-off**: send what you are watching from the phone to the TV and back, or use the phone as a remote and
  second screen.

## Everything else

| | |
|---|---|
| **Playlists** | Xtream Codes logins, M3U links and files, MAC portals (Stalker), combined playlists, several playlists with a quick switcher |
| **Films & series** | Posters, ratings, cast pages, "more like this", collections, one poster for several copies of a film with its versions to choose from, next episode, skip intro and credits |
| **Home** | Continue watching, favourites, recently watched, Top 10 of what is new, sports on now, rows you pin |
| **Search** | Searches channels, films, series and people from any page; Settings has a search of its own |
| **Your place** | Back returns to the page, list and channel you left |
| **Big playlists** | Tested with about 300,000 channels, films and series |
| **Family** | Profiles with their own favourites and history, a Kids mode with time limits, and a PIN for adult groups |
| **Tidy lists** | Hide or rearrange groups and channels, clean channel names, hide channels that stopped working |
| **Devices** | Sync over Wi-Fi between your phone and TV (no account, no cloud), and backup files you can lock with a password |
| **Add-ons** | Stremio-style add-ons for films, series and subtitles, together on pages of their own |

## Install

1. Open **[Releases](https://github.com/to0olate2-wq/Project/releases/latest)** and download `ThePlayer-….apk`.
2. **Phone:** open the file and allow installing from your browser or Files app when Android asks.
   **Android TV / box:** use the *Downloader* app (or a USB stick), open the file, and allow unknown apps.
3. Add your playlist: an Xtream login (`http://host:port`, user name and password), an M3U link, or a MAC portal.

After that, the app tells you when a new version is out and updates in one tap.
Because the app is not installed from Google Play, Android may show a warning while installing.

## If a channel doesn't play well

- **Settings → Player → Connection** measures your internet, your provider and a channel, and says which one is slow.
- In the player, **Player → Stream info** shows the picture size, the kind of video and the decoder in use.
- The app can play with ExoPlayer, VLC or another player app: **Settings → Player → Video player**.

Still stuck? [Open an issue](https://github.com/to0olate2-wq/Project/issues) with a photo of Stream info. This page is
public, so leave out your playlist link, user name and password.

## Privacy

The app has no accounts and no ads. Your playlists and passwords stay on your devices. They are copied only
between your own phone and TV over your Wi-Fi when you link them. [PRIVACY.md](PRIVACY.md) lists every
online service the app contacts and what it sends.

## For developers

Kotlin, Jetpack Compose, Media3 (ExoPlayer) and libVLC. Minimum Android 7.0 (API 24).

- `github` flavor: the APK published in Releases, with one-tap updates and add-ons.
- `play` flavor: for Google Play, with no self-update.
- Builds, unit tests and screen tests run in GitHub Actions (`.github/workflows/build.yml`). To build locally
  with JDK 17: `./gradlew assembleGithubDebug`.
- The logo and other artwork are in `branding/`. Fonts are Lora and Inter (SIL Open Font License).

The screenshots on this page come from the app's own screen tests, using made-up channels and titles.
