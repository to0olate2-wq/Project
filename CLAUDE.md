# The Player: notes for Claude

Android IPTV player for phones and Android TV. Package `app.falak.player`, Kotlin + Compose.
The owner is not a developer: reply briefly, in plain words, answer first. This repo is **public**.

## Owner's standing rules (do not break)
- **Releases carry only the APK.** No screenshots, Play Store graphics or listings unless asked.
  Screenshots from CI are for your own checking; never send them to the owner.
- **Secrets:** never commit any keystore (the release keys are repository secrets since 8.66); never ask for Cloudflare tokens in chat; never
  print secrets in logs; never put the user-counter (stats) URL in release notes or anywhere public.
- **User count** is always on. Never add a Settings option for it.
- **Sync is Wi-Fi linking only** (owner's choice, 8.2): no Google sign-in or cloud. Everything syncs;
  playlist passwords are copied over Wi-Fi too. The TV gets playlists sent from the phone.
- **No change may cost speed or memory of old things** (the owner, 30 Dec 2026): not how fast the app opens, plays or moves, and
  nothing the person had set, saved, watched or picked. New fields get defaults that keep the old behaviour; a moved setting
  keeps its value; check both before a release (`[device]` runs against the last version, an old state file read by the new one).
- "Make no mistake": check the change, let CI's tests pass, confirm the release is published, and
  say plainly what has **not** been tried on a real phone or TV (nothing is device-tested here).

## Release flow
Builds and tests run only in CI (`.github/workflows/build.yml`); there is no Android SDK locally.
1. Work on a new branch from `main` (`dev`, named below, has been left behind since 13 Dec 2026). Bump `versionName` in `app/build.gradle.kts` (one step per release: 8.6 → 8.7).
   `versionCode` is CI's run number; releases are tagged `build-<run>`.
2. `tools/kcheck.sh $(find app/src -name "*.kt")` (syntax only), commit, push `dev`.
3. Wait for CI (background loop on `gh run list -R to0olate2-wq/Project --branch dev -L 1 --json status,conclusion,databaseId`).
   - `lint` (lintGithubRelease, 9.0) must pass: a new lint error stops the release (the `release` job needs it).
     Problems known when it started are in `app/lint-baseline.xml`; fix one and remove it from there. Findings:
     the run's `lint-results` download.
   - `build` (assembleGithubRelease) must pass. Compile errors: `gh api repos/to0olate2-wq/Project/check-runs/<job id>/annotations`.
   - `screens` (`testPlayDebugUnitTest`, all unit + screen tests, ~45 min; the step stops at 75) must pass. **A failed
     test holds the release back** (the owner, Dec 2026; before, 11.4 was out 33 minutes before main's own tests ended):
     the job fails for a failed, missing, cut off or uncompiled test (`tools/ci/tests_passed.py` reads the results), and
     the `release` job publishes only after `lint`, `build` and `screens`, never after an `[only …]` run. The same for
     `[trial]`. On a branch the `release` job only says "Release asked for: false" or what would hold it back. So a
     release is out ~45 min after the push to `main`. Never loosen this to get a version out; fix the test. Results go to
     branch `screenshots-dev` (PNGs, `log.txt`, `hang-*.txt`, `TEST-*.xml`): shallow-clone it to check.
     Look at the PNGs only when the change touches what's on screen.
4. Release: `git checkout main && git pull && git merge --squash dev && git commit -F notes.txt && git push`,
   then `git checkout dev && git merge main && git push`.
   **The main commit message is the release notes** (trailer lines are stripped): first line
   `8.7: <what changed>`, then plain-language bullets for the owner. Pushing `main` publishes the release.
5. Confirm: `gh release view build-<run> -R to0olate2-wq/Project` shows only `ThePlayer-<ver>-build<run>.apk`.
   A hiccup of the test machine, or only `release` failed: `gh api -X POST repos/to0olate2-wq/Project/actions/runs/<id>/rerun-failed-jobs`.
- Commits that shouldn't build (docs) get `[skip ci]` in the message.
- **Old test results delete themselves** (11.6, the owner; 197 had piled up): `.github/workflows/old-results.yml` runs
  `tools/ci/old_results.py` once a day: a branch that holds only results goes once it is 7 days old. Never one with code in it, one named
  in `KEEP`, or anything of `ios`. The sandbox itself can't delete branches (403).
- A change to the counter page only (stats/): main's commit message carries `[no release]` (the worker is deployed,
  no APK is published). Smoothness reports (type "smooth") have their own limit (20 a day per device; crashes 5)
  and each is its own line on the page (its time and version added to its title by the worker), since 8.79's
  counter fix: the owner's 4th report of a day was dropped silently (the app still said "Sent").

## Layout
- `app/src/main/java/app/falak/player/`
  - `data/` models (`Models.kt`), `Repository.kt`, Xtream/M3U, EPG, `LibraryIndex.kt` (groups, search,
    your own order), `Combined.kt` (combined playlists), `SyncMerge.kt` (Wi-Fi sync merge), `KidsTime.kt`.
  - `player/` engines (ExoPlayer/Media3 and libVLC), captions, `MatroskaSubtitles.kt`.
  - `sync/` Wi-Fi link, phone remote. `ui/` Compose screens; the player is `PlayerActivity.kt` (≈2,700 lines since
    9.1) plus its `Player*.kt` parts, see "The player's files" below.
- `app/src/test/` Robolectric unit tests; `screens/Screens.kt` draws phone and TV screens.
  Subtitle fixtures in `app/src/test/resources/subs/`.
- `stats/` Cloudflare worker for the user count (deployed by CI from `main` with repository secrets).
- Flavors: `github` (sideload, the released APK; one-tap updates, back in 8.63) and `play` (Google Play).

## How things work (short)
- **Sync:** per-playlist parts with time stamps (pl, fav, lists, hidden, guide, recents, locked, kidsg,
  followed, intros, arranged; fav/lists/recents per profile as `id@profile`) plus whole-app parts
  (`set|<field>`, `profiles|*`, `reminders|*`, `alerts|*`), always stamped. `DEVICE_SETTINGS` never sync.
  Tie rule: a never-stamped, empty part adopts the other device's.
- **Combined playlists:** `Playlist.sources`, type `M3U_FILE` with an empty url (older versions ignore it).
  Item ids are `id~tag`, tag = `stableId(type + username or url).take(5)`; see `Combined.sourceFor/untag/zoneFor`.
- **Your own order (Arrange):** `Arrangement.trimmed` keeps only the changed prefix;
  `LibraryIndex.rearranged()` applies an order instantly, without rebuilding the index.
- **D-pad wrap-around:** `ui/FocusLoop.kt` (`focusLoop` / `loopItem`).
- **Spotlight (8.14) is gone since 9.7** (the look and its code: `SpotlightPanel`, `isCinema`/`LocalCinema`, the
  `!cinema` branches; screen tests seed "cinema"). What it started stays: `vm.spotlight` (the card the remote is on)
  feeds `CinemaPanel`. The history: **One look, Spotlight (8.14; owner asked for a Netflix/Apple TV-like layout):** Classic and the Look setting are
  gone (`Settings.look` is left unread: older versions sync it; a second look gets a NEW field). Home and the Films
  and Series front pages are `MarqueePage` (MarqueeBrowse.kt) inside `MarqueeStage` (draws the picture behind the
  top bar; `ArtMode`). **TV:** `SpotlightPanel` (Spotlight.kt, fixed 138 dp, nothing to press) shows the card the
  remote is on: cards call `Modifier.spotlights(ch)` → `vm.spotlight[section]`; a channel shows now/next/time left,
  a film or series its rating, year and story (asked for after the remote rests 0.5 s, `loadHeroArt`). Before any
  card has the focus the featured titles take turns. Rows are a `LazyColumn` under it (`HomeScroller` pins rows).
  **Phone upright:** `PhoneHero` over the poster edge to edge (swipe or 7 s for the next). Tablets and phones on
  their side: `MarqueeHero` as before. Screen tests set `vm.spotlight[...]` and `railOpenForTest`.
  **Live TV in the same look (8.15; the owner asked to mix "Channels first" into Spotlight rather than keep it a
  separate look):** TV list view = three columns (`GroupColumn` | `ChannelList` | `LivePreviewPane`; grid view and
  phones keep the chips); Settings → Playlists → "Open on" Home / Live TV (`Settings.startOn`, this device's);
  phones upright get `ResumeBar` under the Live list (`state.lastLive`, hidden while the mini player is up).
  **Live TV for a big playlist (8.20; the owner saw three sketches and said "mix"), `ui/GroupsUi.kt`:**
  (1) Folders: `data/GroupFolders.kt` folds groups whose names start the same way before a mark ("UK | Sports",
  "AR: Kids", "[FR] Cinema"; never at & + . , or a dash without spaces) into a folder named as the provider wrote
  it (nothing guessed); only when that gives two folders or more; the groups' real names stay the keys
  everywhere. Off: Settings → Playlists → Group folders (`Settings.groupFolders`). TV: `GroupColumn` opens folders
  in place. (2) Find a group: `GroupFinderDialog` (`groupFinderOpen` / `groupFinderTyped`, any words of the name;
  nothing typed: the groups watched lately, then all, folders opening in place). With folders or more than
  `MANY_GROUPS` (12) groups the TV column gets "Find a group" and the chips row becomes `GroupBar` (Find a group,
  All, Favorites, the open group, the ones watched lately). (3) Your channels first: "All channels" in list view
  starts with `YourChannels` tiles (favorites, then `Habits.forNow`), the list's header item: `ChannelList(header)`,
  so `focusLoop(offset = 1)` and the scroll back to a channel count it. The heading names a group with its folder
  ("UK · Sports"). Films and Series keep their chips. Tests: `GroupFoldersTest` (runs on the sandbox with
  Gradle's Kotlin compiler), `LiveScreens.kt` (`groupPrefixes` gives the sample playlist such group names).
  The sketches are a Design artifact ("The Player: Live TV ideas for big playlists").
  **Live TV's front page is rows (8.21; the owner showed another app's page and asked for Live TV "matching movie
  and series way of showing content"), `ui/LiveRows.kt`:** Live now works like Films and Series: `vm.group == null`
  (nothing searched) = the front page, `ALL_FILTER` = "All channels" as the list (`selectGroup(null)` gives
  `ALL_FILTER`; Back from a group or the list returns to the rows; `liveFront` in LibraryScreen). The page is
  `MarqueePage(hero = false)`: chips ("All channels · N", "Find a group" when there are many, then the folders:
  one picked, `vm.liveFolder`, shows only its groups' rows, Back clears it), rows "Favorites" and "Often on at this
  time", then a row per group (the ones watched lately first; `Shelf(key, count)`, 24 channels, then a "See all N"
  tile; locked and adult groups show one tile, no logos). "See all" opens the group as the 8.20 list (three columns
  on a TV). `isDividerName` (GroupFolders.kt) keeps the provider's divider lines ("##### UK #####": the same sign
  three times at the start, or no letter or digit) out of the rows; the lists still have them. TV: the spotlight
  panel names the channel watched last, then favorites, until the remote is on a card. `YourChannels` tiles are
  now the header of the "All channels" list only. Tests: `LiveScreens.kt` (the sample groups start with a divider
  line when `groupPrefixes`), `GroupFoldersTest.tellsDividersFromChannels`.
  **A film's page and a series' page in the same style (8.19, `ui/TitlePage.kt`, both looks):** `TitleStage` draws
  the same picture as Home (`MarqueeBackdrop`: TV full screen and fixed, phone upright the poster edge to edge fading
  as the page scrolls, otherwise wide art or the poster standing on the right) with Back over the page; `TitleHead`
  = kicker, name, a line about it, story, buttons (TV: story before the buttons, six lines at most; phone: buttons
  first, the story whole). Both pages are a `LazyColumn`. Film (`DetailsScreen`): the old buttons, cast and
  director, then "More like this" (other films of its group; opening one stays on the page, back at the top).
  Series (`SeriesScreen`): Play / Resume / Next episode (the episode watched last by `Watch.at`, the one after it
  when that is 95% done; its name under the buttons and "Up next" on its row; the page opens on its season),
  Follow, My list, season chips, the season's downloads, episodes (600 dp wide on a TV, the picture beside them).
  Tests: `TitlePageScreens.kt`.
- **A second look, Cinema (8.18; the owner asked for an Apple TV-like one under our own name and OK'd the sketch):**
  Settings → Appearance → Look (`LookOption`), `Settings.appLook` "spotlight" / "cinema", this device's
  (`DEVICE_SETTINGS`); `LocalCinema` / `isCinema()` (FalakTheme). Only the menu and Home/Films/Series differ
  (`ui/Cinema.kt` has the list). **TV:** `ShellMode.TOP` = `TopMenu` over the page (no rail): sections as words,
  tools as icons that show their name on focus (Search, TV guide, Recordings, Add-ons, Downloads, What's new, Update
  playlist, Playlists, Settings, profile, clock). The lists leave `TOP_MENU_HEIGHT` themselves so the picture goes
  behind the menu; other pages are padded by `AppShell`. The page's own top bar is drawn only while searching
  (`cinemaSearchOpen`, or something typed). The picture fills the screen (`marqueeFraction` 1); `CinemaPanel`
  (Spotlight.kt, fixed 190 dp so a poster row still fits under it on a 540 dp screen) shows the card the remote is on
  with Play / Watch / Episodes, More info and My list (Up from the first row reaches them). **Everywhere:** Continue
  watching is "Up next" with bigger cards (`UP_NEXT`, `upNextWidth`), on Home with the live channel watched last as
  its third card. **Phone upright:** taller picture, a My list button; the bottom bar stays (thumb reach; the owner
  saw that in the sketch). Tablets and phones on their side keep the rail. Tests: `CinemaScreens.kt`.
  The sketch is a Design artifact ("The Player: Cinema look (sketch)").
- **The menu stays (8.8), `ui/Shell.kt`:** with a playlist open, `AppShell` (in `MainActivity`, around the pages)
  draws the rail (TV, ≥600 dp; on a TV it opens to 212 dp with names while the remote is on it, over the page, see
  `SideRail`/`RailIcon`: keep the button's modifiers the same kinds so it keeps the focus) or a bottom bar (phones
  upright: Home, Live, Films, Series, More) for `SHELL_SCREENS` (lists, More, Recordings, Downloads, What's new,
  Add-ons, Settings and its pages). `SidebarFrame` is the top bar + page. `LocalShell` tells pages which; Back from
  those pages is `vm.back()` (10.9: the page it was opened over). TV Settings:
  list of pages left, page right (`twoPane`; focus moves on OK, the page follows the remote after 160 ms).
- **Player controls (8.10; the owner didn't like 8.8/8.9's More, don't bring it back):** every button on screen.
  Bottom row with names (`pills()`): Back to live, Channels, Record, Two screens, Audio and subtitles (one button,
  `showTracksPanel`: both lists in one panel; the remote's Audio/Subtitles keys still open one list), Speed — each
  only when it applies. Setting icons (`settingIcons()`: Picture size, Sleep, Player): phones top right, TV at the end
  of the row after a thin line; no names except TV focus and Sleep's time left (`applyIconLabels`). Top bar
  (`buildTopBar`): ☆ Favorites, then the name and what's on now; the zap banner hides while the controls are up.
  Removed: Menu (Back does it; `showAppMenu` stays for the remote's Menu job), Rotation (player uses FULL_USER,
  `playerRotation` setting unused). Phone buttons are 48 dp. `LiveTimeline` sits where the seek bar is.
- **Start and updates (8.11):** `Theme.Falak.Launch` (MainActivity's manifest theme; `setTheme(Theme_Falak)` in
  onCreate) puts the logo on Android 7–11's launch screen (`launch_screen.xml`; 12+ uses its splash attributes). Then
  `StartScreen` (Brand.kt, logo + name) while `vm.startingUp` (app start with a saved copy, `repo.hasSavedCopy`); a
  download shows its in-page progress ("Downloading" vs `fromSaved` "Opening"). Above the lists (`UpdateLine` in
  LibraryScreen): "Updating playlist…" for asked-for and automatic updates (`refreshing`), then `vm.updateNote`
  ("Playlist updated · N new" 5 s, or a failed automatic update with the copy's age until the next one works).
  Logos: `LogoOr` (ChannelLogo.kt) shows `Initials` (Initials.kt, `initialsOf`) or the name when a logo is
  missing or its link fails.
- **Add-ons (8.12), GitHub version only:** Stremio-style add-ons (open format: manifest, catalog, meta, stream).
  `BuildConfig.ADDONS` (github true, play false; screen tests use `Addons.enabledForTest`). `data/Addons.kt`: link
  normalising, lenient parsing, `AddonClient` (OkHttp). http(s) stream links play; torrent links play too since
  8.16 (see Torrents below); other links are counted. No add-on ships with the app (Cinemeta, `STANDARD_LISTS`,
  is offered in one tap when the add-ons added are links-only, e.g. Torrentio: owner's OK, 8.16). Links in
  `Settings.addons` (sync with Wi-Fi linking). `ui/AddonsModel.kt` (state, in `vm.addons`; `known` = names read
  with `readNames`, manifests only) + `ui/AddonsUi.kt` (`Screen.ADDONS`: browse only — rows per catalog, search,
  details, a series' episode links in a dialog). Added and removed with the playlists
  (owner, 8.13): "Add-on" choice in the Add playlist window (`SourceKinds`, `AddAddonDialog`), "Your add-ons" on the
  Playlists page, an Add-ons part in Settings → Playlists. Browsing: More (phones), rail, Playlists page rows; hidden
  in Kids. Playing: `Channel` id `addon:<video id>`: not in the playlist's Recent or Watch Next (resume is the portal's own, below).
  **Like Stremio's Board and Discover (8.22; the owner: lists "stuck on same content", "make it like we are in
  the Stremio app"):** the lists were read once for as long as the app stayed open; now `load` reads them again
  when the page is opened or the app comes back and they are older than `FRESH_MS` (20 min), keeping what is
  shown until the answer is here. `AddonCatalog.genres` / `genreRequired` / `paged` (the "genre" and "skip"
  extras; years for Cinemeta's "New"): a list that needs a pick is a row with its first one ("New · Films · 2026");
  rows are named "Popular · Films" (`Row.name`). "See all" on a row = `AddonDiscover`: the picks as chips, a grid
  that asks for the next page (`skip` = titles so far) as its end comes near (`discover*` in the model).
  **(10.8 put every add-on into one "Stremio" with a page and a look of its own: see 10.8 below. What 8.23 says about a
  portal per add-on, `m.only`, `PortalTabs`, `PortalHero` and "LISTS" rows is gone.)**
  **A portal of its own (8.23; the owner: an add-on opens "in portal same as provider portal but of course no
  live"; only add-ons with links are clickable, the ones that only bring lists "only to be removed"):**
  `Screen.ADDONS` left `SHELL_SCREENS`: the page draws its own menu (`AddonsModel.Tab` Home / Films / Series /
  My list: `PortalBar` under the page on a phone upright, `PortalTabs` over it otherwise). Home = the first title
  large (`PortalHero`), Continue watching, My list, then the lists; Films and Series = the lists of that type.
  On the Playlists page an add-on with a "stream" resource (`Addons.hasLinks`) opens its portal (`m.only` = its
  link: links are asked from it alone; the menu's Add-ons entry opens all of them together); a lists-only add-on
  (Cinemeta) is a "LISTS" row that can't be clicked, only removed, and feeds every portal. **My list**
  (`Settings.addonSaved`) and **Continue watching** (`Settings.addonWatch`, one `AddonWatch` per title; both sync
  like any setting): `vm.noteAddonPlay` when a link starts, the player's `saveProgress` → `repo.noteAddonProgress`
  (`Addons.noteStart` / `noteProgress`: a finished film leaves, a series stays as "Watched S1 E2"), and the player
  resumes by the `addon:<video id>` id. The link itself is never kept (links change): a card opens the title's
  page (a series on its season) and a link is picked again. A long press on a card takes it out.
  **One tap, the next episode, subtitles (8.24, the owner picked them from a list of ideas):** `Addons.pickLink`
  chooses the link most like the kind picked last (`Settings.addonPick` = "add-on|quality|t or h", written by
  every pick): a "Play / Resume · 1080p · Torrentio" button over the links (`playItem`), and on a series' page
  "Play / Resume / Next episode · S1 E3" (`m.upNext(left)` → `m.playEpisode`: `playWhenReady`, the links are asked
  for and the best one plays). An add-on's film or episode that ends closes the player (its queue is one item),
  back on its page with that button; there is no in-player "Up next" for add-ons (a torrent can't be got ready
  ahead). Subtitles: the add-ons' "subtitles" resource (`AddonClient.subtitles`, asked with the links) and a
  link's own `subtitles` → `repo.addonSubs` (video id → list) → the player's subtitles list gets "Subtitles from
  your add-ons (N)…" (`pickAddonSubtitle`: your language first; the file is made UTF-8 by `Addons.subtitleText`,
  old Arabic/Russian… Windows files included, then `attachSubtitle`). Picked by hand, like "Find subtitles online".
- **Channels that don't work are hidden (8.24, the owner asked), `data/DeadChannels.kt`:** the player tells
  `repo.noteLiveFailed` at its last failure (with the internet there) and `noteLivePlayed` at `STATE_READY`. A
  failure counts once another channel plays within 10 min (or played in the 3 min before); more than five waiting
  at once = the provider, none count; a channel that played in the last 30 min only hiccupped. `AppState.dead`
  (playlist → channel → when; this device's, not synced): out of Live TV's rows (`LiveRows`) and lists
  (LibraryScreen's `result`) for 7 days, then shown again to be tried; playing one clears it. Favorites, Home and
  the search keep them. Under a list's heading "N that didn't work are hidden · Show" (`showDead`); Settings →
  Playlists → "Hide channels that don't work" (`Settings.hideDead`, on) with "Show them all again".
- **Skip buttons (8.25; the owner: "like Netflix, press to skip intro, press to skip outro, and if I didn't press
  the show will continue"):** one button (`SkipIntroButton(label)`, UpNext.kt; OK on a TV, a tap on a phone),
  never a skip by itself. **Add-on titles** (`data/SkipSegments.kt`): `loadSkips` asks introdb.app as the film or
  episode starts (`GET https://api.introdb.app/segments?imdb_id=tt…&season=…&episode=…`, or `&is_movie=true`; free,
  no key; answers `{"intro":{"start_ms","end_ms",…}|null,"recap":…,"outro":…}`; not reachable from the sandbox, but
  CI reaches it: `SkipSegmentsLiveTest` asks the real list and reads its answers, only in a `[only …]` run, which
  sets `LIVE_CHECKS`; checked 8.26, the answers were as expected. The list has slips, e.g. a film's "intro" inside
  its credits: `offer` takes intros and recaps in the first half only, credits in the second) and `addonSkipTick` shows "Skip intro / recap / credits" while that part plays
  (`offer`: from 1 s before to 4 s before its end; credits jump to the end, where the player closes and the
  series' page has "Next episode"). Settings → Playback → "Skip intro and credits buttons" (`Settings.skipLookup`,
  on; only the IMDb number, season and episode are sent). Tests: `previewSkip` runs the real check on a stand-in
  player (`PhoneSkipIntroScreens`, `TvSkipCreditsScreens`, `TvSkipNothingScreens`). Not in the list: the learned intro, now for add-on
  series too (`showKey` = "addon|tt…"). **The playlist's series** have no IMDb number: the intro is learned as
  before (a jump forward early in an episode, 20 s to 4 min, `AppState.intros`), and so is where the credits
  start (`learnOutro`: going on to the next episode yourself late in one, before the card; kept as the time left
  under the show's key + `OUTRO_KEY` in `intros`): the Up next card then comes at that point, offering only; its
  countdown (`autoNextEpisode`) still starts in the last 20 s. "Keep watching" on an early card forgets it.
  **The playlist's own films and series too (8.27, the owner asked):** introdb.app takes IMDb numbers only (a
  `tmdb_id` gets HTTP 400, checked) and providers send none, so `data/TitleMatch.kt` finds it: `clean` the name
  ("EN - The Matrix (1999) 4K" → "The Matrix", 1999), search Cinemeta's catalog (`searchUrl`, no key), `pick` only a
  sure match (same name once `norm`ed, year ±1; no year: the only one with that name, or for a series the search's
  first answer when it has that name). The year comes from the name or `repo.providerYears` (noted when the
  provider's film or series details are read). `repo.imdbFor` (cached for the session) → `providerVideoId` in the
  player. Films use the add-ons' check (`addonSkipTick`); a series' intro and recap get the button, its listed
  credits bring the Up next card at that point (or "Skip credits" after the last episode). Arabic or other
  non-Latin names find nothing sure on Cinemeta (its search answers with unrelated English titles): no button.
  `SkipSegmentsLiveTest.providerTitlesAreFound` checks real names against the real services.
- **Home button in the player (8.27, the owner asked; phones only since 8.28, the owner: "remove from TV"):**
  `homeButton` at the start of the player's top bar (a house), `goHome()`: the progress is kept, a live channel goes to the mini player as with
  Back, then MainActivity gets `Notifier.EXTRA_OPEN = "HOME"` → `vm.navigate("HOME")` (Library, Home, the add-on
  portal's page closed).
- **Welcome, the guide, what changed (8.27; the owner: "first time installing the app, a welcome screen and
  features on each button, like a guide, for the first time only"; after an update "show where the update is"),
  `ui/Guide.kt`, `data/AppChanges.kt`:** buttons register with `Modifier.guideAnchor(name)` (BarTab, RailIcon's
  square, the Cinema menu's words and tools, the search box, the top bar's TV guide button). `Guide.start(steps)`
  keeps the steps whose button is on screen (or that point at nothing); `GuideOverlay` (in MainActivity, over
  everything) dims the screen with a ring round the button and a card placed beside / under / over it (a `Layout`
  measures the card first). Tap or Next goes on, Skip or Back ends; on a TV Left/Right move between Skip and Next.
  A new install (no playlist, `Settings.seenVersion` "") shows `WelcomeScreen`; "Get started" sets `seenVersion`
  and `tourDue`, and `Guide.tour` runs when the lists are next on screen. After an update, `AppChanges.since(
  seenVersion or FIRST_NOTED, VERSION_NAME)` runs as a guide ("What's new in …" then each change, pointing at its
  button), then `seenVersion` = this version. **Add an `AppChanges.BIG` entry with a release only when a core
  feature changes how it works or where it is.** Settings → "Help and about": "Show the guide again" and "What
  changed in this version" (`vm.changesAgain`). `seenVersion` and `tourDue` are `DEVICE_SETTINGS`. Under
  Robolectric `Guide.auto` is false (nothing starts by itself); `GuideScreens.kt` turns it on.
- **8.28 (the owner picked five from a list):** (1) **Backup file**, `data/Backup.kt`: `BackupFile` = a
  `SyncSnapshot` of everything (stamped now, `deviceId` "" so no peer is added, no kids part) with app/kind/version;
  restore = `SyncMerge.merge` (what changed here since stays). Settings → Devices & phone remote: "Save a backup
  file" / "Restore from a backup file" (CreateDocument / OpenDocument; a TV without a file picker is told to link a
  phone). Passwords are in the file (the owner's sync rule: everything goes). (2) **Torrents on mobile data:**
  `onMobileData` (metered network) → asked first in AddonsUi's `play` unless `Settings.torrentOnData`; Settings →
  Playback "Ask before torrents use mobile data" (GitHub version). (3) **Stream info:** Player ("Play with") window
  → "Stream info": `player/StreamInfo.kt` lines, ticking each second; dropped frames from an `AnalyticsListener`.
  (4) **Screen lock (phones):** `lockButton` at the left edge, middle; `lockScreen()` puts a shield over everything
  (touches and Back only show "Tap to unlock" for 3 s). (5) **Chromecast (phones):** `cast/Cast.kt` (`CastSetup` in
  the manifest, kept by R8; `Cast.context` null without Google Play services, so no button), `CastLinks.castable`
  (no 127.0.0.1 links: torrents, live buffer; downloads stay; Xtream live .ts → .m3u8). Our own picker
  (`showCastPicker`, MediaRouter). While casting, `playCurrent` sends each next item to the Chromecast; ending the
  session plays here again. Provider headers/User-Agent are not sent: some providers refuse the Chromecast.
  Tests: `BackupTest`, `StreamInfoTest`, `CastLinksTest`, `PhoneLockScreens`.
- **8.29 (the owner picked them, plus actors):** (1) **Sound timing**, `player/SoundTiming.kt`: ExoPlayer's
  audio sink is wrapped so the clock the picture follows is moved (`Offset.us`, read live); VLC
  `setAudioDelay` (set again at each Playing). `Settings.audioDelayMs` (+ later, − earlier; this device's).
  Player ("Play with") window → "Sound timing" (−/+ 50 ms, heard at once), and Settings → Sound.
  (2) **Actors** from **Wikidata** (no key; the owner OK'd it after Trakt's change), `data/People.kt` (queries and
  reading, tested) + `data/PeopleClient.kt` (`repo.people`; User-Agent names the app, Wikimedia asks it; `testing`
  under Robolectric: nothing asked). Find = `wbsearchentities` (Arabic names asked in Arabic) + a SPARQL keeping
  humans who are cast (P161) or director (P57) of something, with a Commons photo (`Special:FilePath…?width=360`).
  Page = SPARQL (born, died, place, photo, en/ar Wikipedia) + Wikipedia's REST summary. Titles = SPARQL of what lists
  them with an IMDb number; names: en, else **mul** (since 2024 many items have no English label, only "mul"), Arabic
  as `altName`; series by kind (P31) or episode/season counts; posters `images.metahub.space/poster/small/tt…/img`.
  Checked live 8.29 (`PeopleLiveTest`, `[only …]`): Keanu Reeves 81 films, Adel Imam in Arabic, Nolan.
  **Quicker (8.30; the owner: "it took time to load"):** measured (`PeopleTimingLiveTest`): the network was 1.7–2.4 s
  from CI (5 requests, 3 in a row) and matching the playlist cleaned every film's name each time (1–2 s for 60,000
  on a desktop, more on a phone). Now: `TitleMatch.norm` does plain-English names by hand and `clean` checks a
  name ends with a tag before its slow pattern (same results as before on 300,000 made-up names, checked);
  `People.Names` = the playlist's cleaned names made once per `vm.index` (`repo.people.names`, ~0.3 s for 60,000
  on a desktop, then ~1 ms per actor); `PeopleClient.find` starts the likeliest one's films and page while the
  actor check runs (`once` keeps one request per thing); answers kept in `cacheDir/people` for 7 days (600 files;
  an old one is used when offline); `CastNames` → `warm` looks up a page's first 3 actors after 0.8 s (not on
  mobile data, not in kids mode); `PersonScreen` shows who first, then story and films, then "In your playlist".
  Live: first time ~0.8–1 s from CI, kept ~5 ms.
  `ui/PersonScreen.kt` (`Screen.PERSON`, `vm.openPerson/closePerson`): `CastNames` (chips; text
  in kids mode); photo, line, born, story, "In your playlist" (`People.inLibrary`: cleaned name or Arabic name +
  year ±1), Films, Series (others open with add-ons that bring links; Back from a title opened
  there comes back). Search: "People" row (`rememberPeopleFound`, after the
  titles, names must contain every typed word). Add-on pages read cast from `cast`/`director` or Cinemeta's `links`.
  (3) **Ratings**: `rememberScores` → "IMDb 8.7" (Cinemeta, `repo.imdbRating`) on film/series pages (provider titles
  via `imdbFor`) and add-on pages. Nothing asked in screen tests.
  (4) **Trakt was removed in 8.31** (the owner: "I will not rely on it"): no code, settings, secrets or tests left.
  Don't bring it back unless he asks. Old `Settings.trakt*` fields in saved files are ignored (`ignoreUnknownKeys`).
  Tests: `PeopleTest` (runs on the sandbox), `SoundTimingTest`, `AddonsTest`, `PersonScreens.kt` (`PersonForTest`),
  `PeopleLiveTest`.
- **8.31 (the owner picked 1, 2, 11 + remove Trakt + tidy Settings + look for faults):**
  (1) **Settings in eight groups** (`SettingsPage`, hub in SettingsScreen.kt): Look & start (APPEARANCE, ends with
  "When the app opens": open last playlist, last channel, Open on, Open when the TV starts), Player (PLAYBACK:
  Watching, then Connection), Sound & subtitles (SOUND; Subtitle style is its sub-page), Playlists & TV guide,
  Recordings & reminders (RECORDINGS; Reminders & alerts is its sub-page, Prayer times a row there; `parent`),
  Profiles & parental control (FAMILY), Devices & backup (DEVICES), Help and about. Hints elsewhere ("Settings → …")
  use these names. (2) **Frozen streams restart**, `player/FreezeRule.kt` (pure, `FreezeRuleTest`): the player ticks
  every 2 s (`freezeTick`, `checkFrozen`; off under Robolectric, `FREEZE_OFF`); stuck while it should play = live
  12 s, a film 20 s, nothing shown yet 20 s/30 s → "Reconnecting…" (live: `playCurrent`; films: prepare again at the
  same place), at most 3 in 3 min, then "keeps freezing". Not for torrents, casting or two screens.
  (3) **Check the connection**, `data/ConnectionCheck.kt` (`ConnectionCheckTest`) + `ui/ConnectionUi.kt`: Settings →
  Player → Connection: the internet (Cloudflare's speed file, 25 MB, 5 MB on mobile data), the provider (Xtream
  `player_api.php` or the M3U link) and a channel (the last one watched), each time-limited; a plain verdict.
  (4) **Watched**: `Watch.done` (pos ≥ dur) = finished; finished titles are now KEPT in progress (were removed,
  so a series' page forgot them) and left out of Continue watching / resume. Series page: long press an episode
  → `vm.setWatched` (✓ Watched on the row, toast).
- **The mini player moves (8.32, the owner: "free to move anywhere in the app"), `ui/MiniPlayer.kt`:** drawn over
  every page (MainActivity) placed by its own `Layout` (its size known on the first frame); `MiniSpot` keeps its place as fractions of the free room
  (SharedPreferences "mini_player", this device's; bottom right at first). Phones: drag (a tap still opens it).
  TVs: hold OK on it (key repeat) → arrows move it 48 dp, OK or Back = done; a short OK opens it, Back closes it
  (all in `onPreviewKeyEvent`, so `clickable` never sees OK). Test: `MiniSpotTest`.
- **8.33 (the owner picked 1 and 3 from a list of what paid apps have):** (1) **MAC portals** (Stalker/Ministra),
  `data/Portal.kt` (`Portal` = pieces without network, `PortalApi` = session: handshake with our own token,
  get_profile with MAG ids made from the MAC (`identity`), "Authorization failed" → one new session, then
  `Portal.REFUSED`; lists: itv get_all_channels (else paged get_ordered_list), vod/series categories paged 4 at a
  time (`PARALLEL`, `MAX_TITLES`), series in the films list (`is_series`, "v" + id) or the series part ("x" + id);
  seasons via get_ordered_list movie_id/season_id; create_link per play; get_epg_info (24 h) as "Your portal's
  guide"; get_main_info → `Account`). A playlist with `Playlist.mac` (`isPortal`) is stored as M3U_URL (older
  versions just fail to download it); its UA defaults to `Portal.MAG_UA`. Links: `data/PortalLinks.kt`, a
  127.0.0.1 server (port + token kept in SharedPreferences "portal_links", started by Repository when a portal
  exists) that asks the portal for a fresh link and answers 302 (20 s cache; "still here" watchdog every 2 min for
  3 h after a play), so every player, recording and download works unchanged; `fix` mends saved copies after a
  port change. Details the list leaves out: `PortalExtra` in `<id>.portal.json` (`repo.portalExtra`). Add window:
  "MAC portal" chip (`SourceKinds(type, portal)`), `vm.addPlaylist(portal = true, mac)` checks it first
  (`repo.portalLogin`). Not done: catch-up, Chromecast for portal links (127.0.0.1), serial/device-id portals.
  Never tried against a real portal: `PortalTest` runs a made-up portal on the CI machine.
  (2) **Up to four screens** (PlayerActivity): `panes` (the other pictures; `dual` = the first, so the old
  `dual != null` checks mean "several screens"), `heard` (0 = main), `rects`, `dualLabels`; two side by side as
  before, three or four in a 2×2 grid (`layoutDual`). TV: two = ◀ ▶ sound, ▲ ▼ channel; three or four = arrows
  choose, CH± channel; OK = channel list, OK held = add a screen (`dualOkHeld`; the held key's repeats are
  swallowed), Back = one screen (the heard one). Phones: "Add a screen" in `dualBar`, tap = sound, double tap =
  full screen. Tests: `TvFourScreens`, `PhoneThreeScreens` (`previewScreens`).
- **8.34 (the owner picked 1, 2, 3, 5, 6 of a list of what paid apps show), `data/Discover.kt` (pure, `DiscoverTest`) +
  `ui/DiscoverUi.kt`:** (1) **Sports hub**: `Sports.find` reads the guide of sports channels (group or name words)
  for matches ("X v Y", Grand Prix, "LIVE:"…; not highlights/talk), on now and the next 18 h, one per match with all
  its channels; `SportsShelf` (`MatchCard` in Cards.kt) on Home ("sports" row) and Live TV's front page: on now
  plays, later sets a reminder, long press picks the channel, "See all" = the day's list. (2) **One poster per
  title** (`Versions`): copies share the cleaned name + year (`Versions.title` drops tags in front: "MULTI-SUB |",
  "4K-AR -"); `LibraryIndex.titleKeys`, the lists of everything (`movies`, `series`, new, trending) show the first
  copy, groups keep theirs; `VersionChips` on film and series pages. (3) **Pin to Home**: GroupMenu "Pin to Home",
  `Settings.homePins` ("playlist|KIND|group", syncs), Home row "pinned". (5) **Popular now**: Cinemeta's `top`
  catalogs (3 pages, kept a day, `PeopleClient.popular`) matched to the playlist by name and year
  (`repo.popularIn`, People.inLibrary; English names). (6) **Collections** (`Collections`: names — sequel marks,
  " - " and ":" subtitles; ≥2 films, one marked; `index.collections` lazy): Films page row of `CollectionCard`s
  opening `COLLECTION_FILTER + name` as a list, and "<name> collection" on a film's page. **Because you watched**
  (`repo.becauseYouWatched` → `PeopleClient.similar`, Wikidata in three short questions: the film's people
  (`similarPeopleQuery`: film series ×8, director ×3, writers ×2, its 8 best-known actors by sitelinks ×1), what
  they made (`similarQuery`, VALUES, score ≥ 2), then those works' names (`titlesQuery`); ~0.5 s from CI. One
  question with the names in it took 13–60 s or timed out: Wikidata then scans every title with an IMDb number)
  on Home and the Films/Series pages, from the last film or series watched. Checked live 8.34 (`DiscoverLiveTest`):
  The Matrix, Heat, Breaking Bad; Cinemeta's popular lists ~0.7 s, 147 films / 150 series.
  HomeRows got "sports", "pinned", "popular", "because". Tests: `DiscoverScreens.kt` (`discoverSample`,
  `discoverForTest` = names for popular/because).
- **8.35 (the owner picked 1 2 3 4 7 8 9 10 of an all-over check):** PRIVACY.md brought up to date (every online
  service the app asks; keep it so when one is added). Search shows one copy per title (`Versions.oneEach`);
  `rememberExcluded` (DiscoverUi) keeps hidden/locked/kids-hidden copies out of `VersionChips` and collections;
  "Because you watched" asks nothing in kids mode. **Another player app** already existed (`Engine.EXTERNAL`);
  now `player/ExternalPlayer.kt` sends the provider's User-Agent/Referer as `headers` (MX, Just Player) and no
  chooser (Android's own list with "Always"). **Android TV home row** `data/TvHomeRow.kt`: a preview channel
  "The Player" (`publishDefaultChannel`, id in SharedPreferences "tv_home_row") of favorite then recent live
  channels (`pick`: no excluded/adult groups, 12 at most; empty in kids mode), written by `vm.writeTvRow()` when
  MainActivity or the player stops (`repo.tvRow`); a pick → `TvHomeRow.EXTRA_PLAY` → `playFromAlert`. Google TV's
  home doesn't show app rows (only Play next). **Smooth interlaced channels** (`Settings.deinterlace`, this
  device's, Settings → Player): live channels play with VLC (`desiredEngine`), `--deinterlace=-1
  --deinterlace-mode=yadif2x`, and `:no-mediacodec-dr` so VLC's filter sees the pictures (more power).
  **Portal catch-up:** `Portal.archiveDays` (tv_archive/_duration, hours vs days rule as QiTV), `catchupType "stb"`,
  `Catchup.portalArchive` → link module `tv_archive`, cmd "channel@start s" → `PortalApi.archiveLink`
  (`get_simple_data_table` of the day ±1, `archiveEntry` within 90 s, `mark_archive` 0 = not recorded, then
  create_link tv_archive "auto /media/<id>.mpg"). Needs past programmes in the guide. **Portal → Chromecast:**
  `PortalLinks.ours/real` ask the portal's own link before casting (`castNow` async, `castBypass` = play here
  when it fails). The portal may refuse a Chromecast (another IP, no MAG User-Agent). Tests: `PortalTest`, `TvHomeRowTest`.
- **Save to gallery (8.36, phones only; the owner: "save only to gallery, no need for share"), `record/GallerySave.kt`:**
  long press a saved recording (phones) → Save to gallery / Delete. The .ts is put in an MP4 as it is by Media3's
  Transformer (`media3-transformer`, same version as the player; nothing re-encoded unless the sound can't go in MP4) in
  `getExternalFilesDir/gallery-<id>.mp4`, then copied to Movies/The Player (Android 10+: MediaStore, IS_PENDING;
  7–9: the folder itself + `WRITE_EXTERNAL_STORAGE` maxSdk 28, asked by the page). Transformer fails → the .ts is
  copied. Progress in `GallerySave.state` (`GalleryLine` on the Recordings page, a toast when done). Needs ~2× the
  file's size free for a moment. Tests: `GallerySaveTest`, `PhoneGallerySaveScreens`.
- **8.37 (the owner sent a native crash, SIGABRT, Nothing A001, Android 16, minutes after 8.36):** the report named
  no crashing thread (loose words of every thread). Now `data/Tombstone.kt` reads Android 12+'s tombstone protobuf
  (`ExitReasons`): signal, abort message, causes, the crashing thread's frames, the process's last W/E/F log lines
  (`TombstoneTest` runs on the sandbox with JUnit from Gradle's lib). `FreezeWatch` keeps its steps in
  `filesDir/steps.txt` too; `previousSteps` (read at start) go under a native crash or memory report. Likely cause:
  Save to gallery's Transformer used Android's MediaMuxer, which aborts the process on samples it refuses: now
  `InAppMp4Muxer` (Media3's own writer, `InAppMuxer` before Media3 1.11; errors become `onError` → the .ts is copied). Not proven: the old report
  couldn't say.
- **8.38 (the owner: cartoon profile pictures; the side-on slideshow can't be moved; "make full use of the space on
  phones… push buttons… not necessarily the same way for both"; asked, he said both the playlist pages and the
  add-on portal):** (1) **Profile pictures** `data/Avatars.kt` + `res/drawable/avatar_*.xml` (13 original cartoons:
  fox, bear, cat, owl, frog, robot, alien, penguin, bunny, monster, lion, octopus, ghost; drawn from shapes by a
  script, never a known character). `Profile.avatar`, `Settings.mainAvatar` / `kidsAvatar` (Kids: octopus); a new
  profile gets a random unused one, an old one a steady one from its id (`Avatars.of`). `ProfileTile(avatar)`,
  `ProfileButton`, `AvatarDialog` (tap the picture in Settings → Profiles). (2) **Side-on slideshow:** `MarqueeHero`
  takes `onCurrent` (touch: swipe, and ‹ › `HeroArrow`s beside the dots) and `tight` (phones on their side: name
  and story one line); `marqueeFraction` 0.7 there (was 0.84). (3) **Room on phones** (`isPhone()` = not a TV,
  smallest width < 600): `ui/Chrome.kt` (`Chrome.hidden` from nested scrolling, 24 px of travel; `LocalChrome`):
  AppShell's bottom bar slides off and the page's top bar (SidebarFrame) folds away while scrolling down, back on
  the way up or while searching; reset on page/section/group change. Add-on portal on a phone: upright =
  `PortalTopBar` (back, name, search magnifier) + `PortalBar`, both hiding with the scroll, the hero `TALL` (poster
  across the width, 340 dp); on its side = `PortalRail` (back, the four pages, search) and the page beside it,
  hero `LOW` (156 dp). The search box shows only when asked for (`searchShown`). AppChanges entry "More room".
- **8.39 (the owner: "Froze in LibraryViewModel$watchAlerts", 9 times, 2 devices, 8.27–8.38, up to 221 s):**
  `watchAlerts`' "nothing changed" test read `old == new && it == 0`: the value test ran first for every part, so
  each new TV guide (or index, favorites…) was compared item by item on the main thread every few seconds. Now
  identity first, value only for the playlist id. **Never compare the guide by value on the main thread:** Compose
  keys use equals(), so keys holding the guide are `Same(epg)` (ui/Chrome.kt, identity). **And the report itself
  was mostly wrong:** one sample "after 219 s" (not at 4 s) means the watch thread didn't run either: Android's
  cached-apps freezer had paused the whole app in the background, and on waking the first main-thread job was
  watchAlerts' 3 s timer. `FreezeWatch` now skips a round whose own sleep overran by > `PAUSED_MS` (3 s).
- **8.40 (the owner picked 10 "app shortcuts" of a list, plus "change profile picture… best cartoon or fictional
  character or anything unique"):** known characters are someone's IP: never; instead 12 more originals (astronaut,
  pirate, wizard, ninja, viking, chef, dragon, unicorn, tiger, koala, shark, dino; the script is the one of 8.38) and
  **your own photo** (phones: `AvatarDialog` "Use a photo", PickVisualMedia → `saveAvatarPhoto`: EXIF turn, middle
  square, 320 px JPEG in filesDir/avatars, key `photo:<file>`; `Avatars.usable/photoFile`, `photoDir` set by FalakApp;
  the key syncs but the file doesn't: other devices show the cartoon). `AvatarImage` draws either. Hold a profile on
  "Who's watching?" to change it (`ProfileCard(onLongClick)`). **App shortcuts** `AppShortcuts.kt` (phones only,
  dynamic, set at start): Live TV / Last channel / Search → `EXTRA` → `vm.openShortcut` (waits in `shortcutWaiting`
  for the playlist or "Who's watching?"; Search bumps `vm.searchAsked`, which focuses the top bar's box).
  Icons `res/drawable/shortcut_*.xml`. **8.41:** 8.40 alone got Play Protect's "might be harmful" on the owner's
  phone (Thailand; 8.39 installed fine; same key, same permissions and components, checked with androguard). The
  only new behaviour Play Protect could weigh: shortcuts made by code at every start (adware trait) and the photo
  picker. Now the shortcuts are static (`res/xml/shortcuts.xml`, meta-data on MainActivity, same extra); no
  ShortcutManager code. **Confirmed by the owner: 8.41 installs without the warning.** Never create shortcuts (or
  icons) from code; keep them static in the manifest.
- **8.42 (the owner picked 2 3 4 5 7 of "things other apps don't have", plus: player buttons better organized
  especially on phones, TV menu on top, "just the logo" for the menu on TV and phone; he OK'd the sketch):**
  (1) **Menu as icons:** TV = `ShellMode.TOP` in both looks (`TopMenu`, sections are `MenuTool` icons with an
  underline when selected, the name shows on focus); phones' `BarTab` icons only (name in `contentDescription`).
  Tablets/phones on their side keep the rail. (2) **Player buttons:** phone top bar = home, the name with what's
  on under it (two lines, smaller, "N min left"), a plain star, then ONE rounded group (Cast, Picture size, Sleep,
  Lock, Player; lock left its spot at the left edge); the row under the seek bar = 40 dp pills (13 sp):
  `pills()` = Back to live, Channels, Audio and subtitles, Record, Two screens, Back in…, Speed, On TV. TV keeps
  actions left, icons right; `tvShortPills` (twoButton, handoffButton, hop when idle) go icon-only when crowded.
  (3) **Half-time hop** (`hop`, `Hop`, live only): "Back in…" → 5/10/15/20 min or when the next programme starts;
  the channel list opens; the button counts down; at the time `hopBack()` (rememberPrevious, then the hop's list);
  tap while running = Go back now / cancel; ends with the player (onStop). (4) **Still watching?**
  (`Settings.stillWatchingHours` 0/2/3/4, default 3, this device's; Settings → Player → Watching):
  `onUserInteraction` stamps `lastTouchMs`; paused/casting/PiP don't count; a 60 s dialog, then `stopForNow`
  (shared with the sleep timer: live lets go of the connection, OK/Play carries on). (5) **Hand-off and second
  screen** over Wi-Fi linking: `AutoSync` serves sealed `POST /link` (`data/Handoff.kt`: `LinkAsk` op now / play /
  key / stop, sent time ±5 min, `LinkAnswer`, `NowState`, `HandItem` = playlist SYNC id + the Channel + pos/dur +
  seriesId) answered by `sync/LinkCommands.kt`; `autoSync.nearby()` (names from `sync.peers` by id prefix),
  `ask()`. The player's "On TV" / "On phone" (`handoffButton`, only while a linked device is found; not for
  127.0.0.1 links except a MAC portal's) → the other side `RemoteHandler.handOff` → `vm.playHandedOff` (writes
  the progress 5 s back, then `autoPlay`); this side closes its player. `linkTick` keeps `repo.handNow`.
  **Second screen** (`ui/SecondScreen.kt`, phones: More → Second screen, only when linked): asks "now" every 3 s;
  live: now/next from the TV's guide; films/series: `repo.imdbMeta` (Cinemeta: rating, story, cast → actor page);
  `RemotePad` keys via `RemoteServer.pressKey` (now in its companion); "Play it on this phone" (asks "stop" there).
  Both apps must be open (sync runs only on screen). (6) **What can I finish?** (`data/Finish.kt`, `FinishTest`):
  last card of `ContinueRow` (2+ films/episodes) → `FinishDialog` (30 min–3 h): time left, next episodes guessed
  from the series' watched episodes; films not started have no length (said in the dialog).
  Tests: `HandoffScreens.kt` (`previewHop`, `askStillWatchingForTest`, `SecondScreenTest`). A Home screen test that opened the finish dialog by a
  test flag never saw ContinueRow compose (unexplained, 4 CI runs): the dialog has no picture test.
- **8.43 (the owner sent another app's picture, "Peek before you jump in", for the TV; phones unchanged):**
  **TV Live TV as a list** (`peek` in LibraryScreen: Live, TV, ≥720 dp, nothing searched, not grid) =
  `LivePeekHead` (LivePreview.kt, 170 dp: number + name, clock, programme, On now time + left, Up next, story; the
  picture on the right playing after `PREVIEW_DWELL_MS`) + `PeekBar` (the group · count → `GroupFinderDialog`;
  List | Grid | Guide; `SortMenu`; Search → `cinemaSearchOpen`) + `ChannelList(peek = true)` → `PeekRow` (40 dp:
  number, logo, name + quality badge, now + progress, next; under the remote white with "Full screen"; ☆ for
  favorites). No group column, chips or `YourChannels` there (the 8.20/8.21 front page rows still have them);
  search results keep the old list + `LivePreviewPane`. Test: `peekFocusedForTest`. **Player buttons are icons
  only** (`applyIconLabels`: a TV shows the name of the focused one; Sleep and "Back in…" show their time left;
  names are read out). **New icons** (our own line style, 24 vp, 1.8 stroke, round): `ic_pl_*`, `ic_nav_*`
  (incl. new home/favorites/search/guide), `ic_pl_live` (Back to live), and Media3's middle buttons overridden by
  name (`exo_styled_controls_play/pause/next/previous/rewind/fastforward`, still Media3 1.11.1's names). Made by a
  script (kept in the 8.43 chat): keep new icons in the same style.
- **8.44 (the owner picked, of a list of what premium apps have: "Films" of "On now by type", the in-player list's
  next programme on TV only; and asked to check the ambient screen):** (1) **Films on now** (`data/Discover.kt`
  `FilmsOnNow`, `FilmsOnNowTest`): a programme is a film when the XMLTV `<category>` says so (`Program.film`, read in
  `Epg.parse`; saved as a NEGATIVE length in the guide cache, so older copies still read: `StoreTest`) or the channel
  is a film channel by group/name ("Movies", "Cinema", "أفلام"…); trailers/promos out, < 10 min left out; one card
  per title (`Sports.Match`, `MatchCard(label = "1 h 20 min left")`). Live TV's front page row after sports
  (`FilmsShelf`, TV and phone; not in Kids, not hidden/locked/adult groups). Xtream's and portals' own guides
  carry no types: only film channels count there. (2) **TV player's channel list**: a "Next 21:00 Title" line
  (ChannelBrowser, `tv` only). (3) **Ambient screen** (`ui/Ambient.kt`, Settings `ambient`, 5 min idle on the lists)
  existed; it now waits while a channel plays small on the page (`repo.previewOpen`): it used to cover Live TV's
  peek picture and the channel went on playing under it.
- **8.45 (the owner picked 2 and 3 of a list of what premium IPTV apps have):** (1) **Colour** (`Settings.accent`,
  syncs like `themeMode`; Settings → Look & start → Colour, `AccentDot` swatches): `Accents` in Theme.kt (orange =
  the app's own, red, pink, purple, blue, teal, green; a dark- and a light-page shade each, ARGB too);
  `FalakTheme(accent)` → `Palette.withAccent` (remembered: a new palette each time would redraw everything).
  The player's own views use `accentInt` (banner number, sound level bar, loading dots, a lit icon) and
  `LiveTimeline.accent`. Not changed: the launcher icon and the phone-remote web pages (the brand's orange).
  (2) **What the player shows** (`data/PlayerInfo.kt`, `Settings.playerInfo`, syncs; Settings → Player →
  "What the player shows" chips): clock, channel number, what's on now, time left, what's next, picture quality
  and speed, sound and subtitles; the name always. `DEFAULT` = everything that showed before except the new
  clock, so nothing changed for anyone. Read by `renderBanner` and `updateTopBar` (the clock redraws when the
  minute turns, `clockShownAt` in `linkTick`). Tests: `PlayerInfoTest`, `AccentScreens.kt` (`previewBanner`).
- **8.46 (the owner asked my opinion of his layout against TiviMate, iMPlayer, Smarters, Sparkle and OTT Navigator;
  he OK'd "a shorter Home"):** `HomeRows.DEFAULT_ORDER` (Continue watching, Favorite channels, Recently watched,
  pinned groups, Top 10, new films, new series, sports, because, then the rows only filled by what you made) and
  `DEFAULT_HIDDEN` (Popular now, For this hour) apply while `untouched` (homeRows and homeHidden both empty).
  Someone who only hid rows before keeps the old order (`ALL`'s); any change in the dialog writes both lists
  (`toggled` / `movedSettings`), so the defaults stop applying without moving anything else. "Default rows" empties
  both. Test: `HomeRowsTest`. AppChanges entry "A shorter Home".
- **8.47 (the owner: "line by line review… fix it all"):** an all-over check of the CI pictures, the code and
  Android lint (since 9.0 its own CI job on every push, see Release flow; `[lint]` is gone). Fixed: the 3–4 screens' names went under the hint bar (now at the top of a bottom pane); the tour named
  the player's house on a TV (phones only); alert windows ignored the colour; the second screen's "stop" could be
  cut off as its page closed; `/link` read an oversized body before refusing it (`MAX_LINK` first); divider lines in
  the TV peek list looked like channels (now a quiet heading). Lint's remaining errors were checked: Media3
  opt-ins, `dispatchKeyEvent`, tvprovider builders (guarded by `WatchNext.supported`, API 26), a `Map.get` read as
  a regex group (false), BOM literals on purpose. Screen tests count as a TV with no touchscreen (`detectTv`), so
  pictures of a "phone" in the default layout show the TV top menu: not a real-phone fault.
- **8.48 (the owner: animations on TV when moving, without lag; up/down in the portal "better and faster";
  search "from anywhere"):** **Focus on a TV** (Theme.kt): `focusRing` fades its outline in (`FOCUS_IN_MS` 140 /
  `FOCUS_OUT_MS` 110) and grows the element at most 8 dp across (graphicsLayer, TV only; the chain's kinds never
  change); `cardFocus` springs quicker (StiffnessMedium) with outline and shadow fading with it; `focusOutline`
  draws the 2 dp outline in the draw phase. ChannelBrowser's `rowFocus` and the top menu's `MenuTool` (pill fade,
  tint, the name sliding out) fade too. Rule: animate only on a focus change, read animated values in
  graphicsLayer/draw lambdas, no endless animations. TV page change = fade + grow from 98% (220 ms, no sliding).
  **Rows glide** (`HomeScroller.pin`, `PIN_MS` 240, tween) and the **add-on portal on a TV** now uses the same
  `HomeScroller` (rows slide to the top whole; its search box, hero, Reload and the "no films" note `pinToTop`).
  **Search from any page:** `vm.openSearch()` = Home's search of everything with the box ready (TV menu box /
  phone cursor via `searchAsked`); `LocalOpenSearch` (MainActivity, only with a playlist) → `SearchAnywhereButton`
  at the right of `PageHeader` (not where the TV top menu is shown; `search = false` in the portal, which has its
  own; also the TV guide, Groups and Kids pages, which have their own search or filter box), top right of `TitleStage`, a "Search" row first on More; the TV menu's Search from another page; the
  remote's search key opens the box where there is no voice recognizer. AppChanges entry "Search from any page".
- **8.49 (the owner sent a freeze report from a Formuler Z11 Pro MAX, Android 11, "screen froze 8+ s" opening
  Series/Films; "after the last update the app only crashes"; the playlist slow to open):** the report showed
  `LibraryIndex.collections` (lazy) made **on the main thread** in `MarqueeBrowse` (Films page) → `Collections.find`
  → `Versions.title` → `TitleMatch.clean` for every film. Now `produceState` + `Dispatchers.Default` there, and a
  film page's `collectionFor` too; `allCount` as well. **Never touch `index.collections` (or anything that cleans
  every name) on the main thread.** Cleaning is quicker: `TitleMatch.clean` runs each pattern only where a quick
  look at the letters says it can match (`leadMark`, `oddSpaces`, `[`), stops checking trailing tags once none is
  left, and `Versions.withoutTags` runs `LEAD` only with a mark followed by a space (`markThenSpace`); the same
  results as before on 408,000 names (old vs new compared on the sandbox), plain names ~3.5× quicker on a desktop
  JVM. Opening a playlist notes "playlist ready: read … ms, lists made in … ms, N items" in the freeze report's
  steps. **Player:** a Search button (`searchButton`, `goHome("SEARCH")` → `vm.navigate("SEARCH")` → `openSearch`;
  phones after Home, TV after the star); no names on the player's buttons under the remote any more (the owner),
  only Sleep's and "Back in…"'s time left. **TV, open on rest** (`Modifier.openOnRest`, `OPEN_ON_REST_MS` 400): the
  top menu's sections and the add-on portal's tabs open when the remote rests on them; the sections row has
  `focusRestorer(current section)` so coming up from the page lands on the open one. **TV Settings:** `HubRow`
  on a TV = one 46 dp line (icon, name; the page shown: fill + accent mark; no summary, no arrow), tighter `HubGap`, list 300 dp, so
  all eight pages show without scrolling. AppChanges entry "Pages open as you move".
- **8.50 (the owner: a live channel "has subtitles" but the app said it sends none; some Settings went back to
  Home; picture-in-picture "has some issues"; "make the default view Cinema"):** (1) **The live buffer dropped a
  channel's own subtitles and other languages** (HLS `#EXT-X-MEDIA` SUBTITLES / several AUDIO: `Capture` saves one
  variant as one TS): `Hls.Master.extras` → `Capture.extras` → the player's `shiftTick` plays such a channel
  directly (`noShift`, "buffer left out" in the steps); recordings still work, without them. `HlsTest`. Teletext
  is still VLC only (ExoPlayer has no teletext). (2) **`openOnRest` (8.49) opened Home by itself** when a Settings
  page or window closed and the focus fell back to the menu: now only focus reached by Left/Right opens
  (`NavKeys`, set in MainActivity's `dispatchKeyEvent`). (3) **PiP window buttons** (`pipActions`: previous,
  play/pause, next; `pipReceiver` registered only while in PiP, `PIP_ACTION`); it had none. (4) **Cinema is the
  default look** (`Settings.appLook` default "cinema"; code tests `!= "spotlight"`); screen tests seed
  "spotlight" (`seed`), Cinema keeps its own tests. AppChanges entry "The Cinema look".
- **8.51 (the owner: "some videos are black screen only with sound and subtitles"; on the TV, after Search the
  remote went to "a weird position" and the results were hard to reach, worse since sections open on rest):**
  (1) **No picture → VLC** (PlayerActivity): `onTracksChanged` with a video group none of whose tracks the device
  can decode → `noPictureSwitch` at once; `checkPicture` (in `freezeTick`, so not under Robolectric) = ExoPlayer
  playing a selected video track for `NO_PICTURE_MS` (6 s) with no `onRenderedFirstFrame` → the same. `noPicture`
  (per title, this run) wins over the player setting in `desiredEngine` (only an engine picked by hand this session
  comes first); films keep their place. Steps note "no picture with … : VLC". (2) **TV search** (`SidebarTopBar`,
  `boxLeft`): with the menu along the top the box sits beside "Search" on the left (it was on the right, so Down
  reached "See all →"); the keyboard's Search key hides it and moves Down to the results. While searching, the
  menu's sections and the portal's tabs don't open on rest (`!searching`, `PortalTabs(rest)`).
- **8.52 (the owner: "you ruined it, the player is heavy at start and the fix didn't do it"; asked: a channel or
  film starting is slow; the black ones are films/series):** 8.51 waited 6 s of black, then restarted in VLC,
  which used the same hardware decoder (black again). Now `player/NoPicture.kt` (SharedPreferences "no_picture",
  this device's): a title that came up black (`note`) starts in VLC from the start next time (`desiredEngine`)
  and VLC decodes its picture itself (`load(hardware = false)`); the kind of picture (`kindOf` = mime | codec +
  profile | 4k; never H.264) is noted, and another title of a known kind switches as soon as its tracks are known
  (`onTracksChanged`, no wait). `NO_PICTURE_MS` 4 s. VLC with hardware decoding and no picture output for 4 s
  (`VlcPlayer.vouts` = Event.Vout's count, `hasVideo`) → `checkVlcPicture` plays it again decoding itself. Both
  checks only while the player is on screen (STARTED; in the background there is no picture to draw).
  `NoPictureTest`. Not proven on the owner's box: which films and codecs these are is not known.
- **8.53 (the owner: the black films are "some versions of 4K"; VLC shows them with wrong colours and some
  stutter; "make it work with the normal player"; and Play Protect calls the app harmful again):** Media3 1.5.1
  (read at its 1.5.1 tag) plays Dolby Vision profiles 4 / 8 / 9 / 10 through HEVC / AVC / AV1 decoders when the
  screen lacks Dolby Vision (`getAlternativeCodecMimeType`), but not profile 5 (web 4K) or 7 (disc 4K): no decoder
  → the video track isn't chosen → sound over black. `player/DolbyVision.kt`: the player's `MediaCodecSelector`
  (always set now; `software` only reorders) answers Dolby Vision with the HEVC decoders when the screen can't show
  it (`screenShowsIt`, as Exo asks) or there is no Dolby Vision decoder; the track then counts as "exceeds" and is
  played (the default selector allows that). Profile 7's base picture is HDR10 (right colours); profile 5 has
  none (`onlyDolby`): smooth, colours off, and the player says so once per title. `NoPicture` forgot what 8.51/8.52
  noted (`ROUND` 2) so those films get ExoPlayer again. **Play Protect:** the manifest of 8.52 equals 8.45's
  (androguard), so no permission or component changed; the only app-wide key hook (`NavKeys` in MainActivity's
  `dispatchKeyEvent`, 8.50) was replaced by `Modifier.notesSideways()` on the two tab rows. The real remedy is
  Google's appeal form (support.google.com/googleplay/android-developer/contact/protectappeals, needs the APK's
  SHA-256). PiP buttons stay a broadcast (an activity intent can bring the window back to full screen).
- **Device check (8.54; the owner asked for smoothness, symmetry and function tests on TV and phone):**
  `[device]` in a commit's first line runs the `device` job: the `bench` build type (= release, minified, plus
  x86 code and `src/bench/BenchSeedActivity`, which adds a test playlist and marks the version seen; never
  published, no counter) on an Android 14 phone emulator (pixel_6) and an Android 11 TV emulator (tv_1080p,
  like the owner's Formuler). `tools/device/server.py` is a made-up Xtream provider (1,012 channels incl. divider
  lines and folders, 1,080 films with tags/4K/MKV-HEVC, 120 series, a 4 MB guide with matches and films, real
  ffmpeg test videos, Pillow pictures); `walk.sh` walks Home / Live / Films / Series / a film / a channel and
  zapping / search / Settings (TV by remote keys; phone by swipes and `ui.py` taps through uiautomator), with a
  screenshot per step, `gfx-*.txt` (dumpsys gfxinfo per scrolled page), memory, logcat and crash logs and a
  `summary.txt` (crashes, not responding, frames drawn in 8 s at rest = endless animations), pushed to the
  branches `device-phone` / `device-tv` (shallow-clone them; the artifacts' storage isn't reachable from the
  sandbox; job logs are: `gh api …/actions/jobs/<id>/logs`). Emulators draw with the processor: frame times
  compare pages and versions, not a real box's feel (pages with the full-screen picture cost ~3× Live TV's
  there). The TV job sometimes fails on Maven Central's 429 or adb right after boot: rerun failed jobs.
  The phone emulator is in the light theme (Automatic follows the system); KEYCODE_SEARCH opens Google
  Assistant on the TV emulator. **Found by it (8.54):** a real TV (FEATURE_LEANBACK) gets Compose's
  `PivotBringIntoViewSpec`: what the remote is on is scrolled to 30% of the list (screen tests aren't a TV, so
  they never show it). It hid a film's/series' name under the top (TitleStage now provides `PlainScroll`,
  Cards.kt); rows keep the pivot (Google TV-like). Also: TV buttons' focus ring cut by `horizontalScroll`
  (`ButtonRow` padding), a finished film said "Resume 0:40" (`Watch.done` → Play), the phone player's name had
  a few letters beside the buttons (`fitTitle`: under them when < `TITLE_ROOM_DP`), divider-only groups made a
  row of a lone "See all" (`GroupRow`), Live TV's panel was empty on a new install (first channels), divider
  lines looked like channels in the phone list.
- **Glass, "C" (8.55; the owner saw four pictures, picked "C · Floating dock", and asked for the player in the same
  style):** TV only. `Modifier.glass(shape)` + `GLASS_FILL` / `GLASS_EDGE` / `GLASS_LIT_FILL` (Theme.kt): a tint of
  `Paper` and a hairline (no blur behind: Android can't on these TVs). `TopMenu` (Cinema.kt, both looks): logo
  left, sections + a thin line + tools as 40 dp icons in ONE glass capsule in the middle, clock right; `MenuTool`
  has no name any more (the owner: no descriptions), a glass circle under the remote, a 4 dp `Signal` dot under the
  open section. `GlassButton(text?, icon, label)` (Brand.kt): `CinemaPanel`'s Play/Watch/Episodes keeps its word,
  More info and My list are round icons. Player (`tvLayout`): `glassBackground(oval, rest)`; the bottom row's
  tools are one glass bar (`GLASS_REST*`, transparent buttons that light up), star/search and Media3's middle
  buttons are glass circles, icons stay white (`contentColors`), the name is Lora (`FontSpan`, ×1.3).
  Pictures: Design artifact "The Player: TV layout options (glass buttons, icon menu)".
  **Phones (8.56, the owner saw three pictures and said "Go"):** `FloatingBar` (Shell.kt; also the add-on portal's
  `PortalBar`): the bottom bar's `BarTab`s are 44 dp icons in one glass capsule; laid over the page it is
  `BAR_HEIGHT + BAR_FLOAT` tall with the page's foot fading under it (the page keeps its `BAR_HEIGHT` room); the page
  you're on = a lit glass circle (no orange line). `SidebarTopBar` with `brand` on a phone: the search box folds
  into a glass magnifier (`open`, opened by it, `focusSearch`/`searchAsked`; folds back when it loses the focus
  empty); the tools are 40 dp glass circles (`NoticeBell(buttonModifier)`). `PhoneHero`: `GlassButton`s. Player:
  glass everywhere as on the TV; the star moved into the top-right glass group; the actions row is a glass bar;
  the name in Lora ×1.2.
- **8.57 (the owner: a big playlist slow to open; phone Live TV "old"; the ambient screen came up while searching
  and showed hidden groups' titles; after adding a playlist offer to hide Live/Films/Series, with "Skip for now"):**
  (1) **Big playlists:** `[device] [big]` runs `tools/device/timing.sh` against `server.py` with `SCALE=8` (~8,000
  channels, 43,000 films, 4,800 series): the app logs `FalakTiming` lines (counts only) and the bench build logs
  main-thread stalls ≥ 1.5 s as `FalakStall` (FreezeWatch, `BENCH`). Measured: making the lists took 5–33 s, almost
  all `Versions.keys` (cleans every name, "copies") and the Top 10. Now `LibraryIndex.build(later = true)` (the
  VM's `show`) leaves both out (`waiting`); `finishCopies` works them out on `quietWork` (one background-priority
  thread) and swaps in `withCopies(keys)`; the keys are kept in `cacheDir/<id>.copies` with `copiesPrint` (ids,
  names, kinds, the year, `COPIES_VERSION`: bump it when `Versions.keys` changes). Screen tests wait for
  `!vm.index.waiting`. (2) **Ambient:** not while `vm.query`/`cinemaSearchOpen`/`searchFocused`, the keyboard is up
  (`keyboardUp`) or a window has the focus (typing and dialogs never reach `onUserInteraction`); slides never from
  grown-up groups or titles without a group. (3) **First playlist offer:** `vm.addPlaylist` sets `offerGroupsFor`;
  MainActivity opens `Screen.GROUPS` with `groupsFirstTime` once its lists are ready ("What do you want to see?",
  Done / Skip for now, "Hide all Live TV"…); the tour waits for it. A kind with every group hidden leaves the menu
  (`rememberSections`), and its open page goes to Home. (4) **Phone Live TV** (the owner OK'd the picture):
  `LiveOnNow` (LiveRows.kt) on top of the front page (the featured channel's programme, Watch / TV guide / star as
  `GlassButton`s); `TagChip` is glass everywhere; `ChannelRow` rounder with the last channel lit glass.
- **8.58 (the owner: 8.57 got Play Protect's "Harmful app blocked"; and "add a playlist where the DNS is blocked"):**
  (1) **No self-install:** 8.57's manifest and key equal 8.56's; another sideloaded app's maintainer showed with
  throwaway builds that `REQUEST_INSTALL_PACKAGES` alone gets the `generic_malware` verdict (Nov 2026). It, the
  `.updates` FileProvider and the in-app download are gone: `Updater.open` opens the release's APK link in the
  browser ("Download"; 8.62: downloaded in the app instead), no browser → `Updater.page` to type in Downloader. 8.63: the owner asked twice for the
  old one-tap back: REQUEST_INSTALL_PACKAGES and the installer are back (see 8.63). If Play Protect still blocks: Google's appeal form and Android developer verification
  (the owner's ID; mandatory in Brazil/Indonesia/Singapore/Thailand since 30 Sep 2026, everywhere in 2027).
  (2) **Blocked server names**, `data/SecureDns.kt` = `Repository.http`'s `Dns` (so lists, guides, ExoPlayer):
  `Settings.secureDns` (this device's) "auto" = system first, DNS over HTTPS (1.1.1.1 then 8.8.8.8 by IP,
  okhttp-dnsoverhttps 4.12.0, bump with okhttp) when it finds nothing or 0.0.0.0/loopback; "always" = DoH first;
  "off". Local names never go out. VLC resolves names itself (not covered). Settings → Player → Connection.
  Test: `SecureDnsTest`.
- **8.59 (the owner: edit everything of a playlist; phones' symmetry; phone Live TV and groups like the TV):**
  (1) **Edit a playlist:** the Playlists page's pencil opens `AddPlaylistDialog(existing = p)` (title "Edit …",
  fields filled, no Add-on/Combine chips, "Save") → `vm.editPlaylist`: same checks as adding, a new login is tried
  first (`xtreamLogin` / `portalLogin`), the id stays (favorites, history, hidden groups stay); a new source →
  `repo.forgetCopy` (copy, `.copies`, portal session; the guide too when the login or guide link changed) and the
  open playlist reopens (`open(refresh = true)`). Test: `PhoneEditPlaylistScreens` (`editPlaylistForTest`).
  (2) **Phone Live TV lists = the TV's peek** (`compact` in LibraryScreen: not a TV, < 720 dp): `LivePeekHead(compact)`
  (picture across the width on top, rounded 16 dp, what's on under it), `PeekBar(compact)` (the group as one glass
  button → `GroupFinderDialog`, Guide and Search `GlassButton`s), `PhonePeekRow` (two lines; the one in the picture
  lit glass, "Tap again for full screen"). First tap = in the picture (`focusedId`), second = full screen; before a
  tap the picture shows the channel watched last (`lastId`), not playing. (3) **Symmetry:** `PhoneHero` centred;
  the bottom bar slides away while the keyboard is up (`WindowInsets.isImeVisible`).
- **The Classic look (8.60; the owner: "remove spotlight… replace it" with TiviMate's way of working "but rename it";
  saw pictures A–F, said "Okay", named it "Classic"), `ui/Classic.kt`:** `Settings.appLook` "classic" (Look offers
  Cinema / Classic; a device with "spotlight" is moved to "classic" at start, not under Robolectric, so the old
  screen tests that seed "spotlight" still draw Spotlight's pages: its code stays, unreachable for users).
  `isClassic()` (`LocalClassic`); `isCinema()` is true in Classic too, so everything Classic doesn't replace is
  Cinema's. No Home (`rememberSections`; Home asked for → the first section). Live TV, Films and Series have no
  front page of rows: `group` null = `ALL_FILTER` (Back only clears a picked group). **TV:** `ShellMode.RAIL` (the
  8.8 rail); Live TV = `ClassicLive` (`ClassicHead`: the picture left, playing after 1.2 s rest, what's on right;
  then `ClassicGuideRow`s: channel + its programmes over two hours from the half hour, a `Signal` line at now;
  Left on a row → `ClassicGroupsPanel`, which is `GroupColumn` in a panel with a scrim; Right/Back close it);
  Films/Series = `ClassicCategories` (`GroupColumn(allLabel)`) beside `SectionHead` + the grid. **Phones:** bottom
  bar TV, TV guide (opens `Screen.GUIDE`), Films, Series, More; Live TV is the 8.59 list under the picture, its
  group button opens the same panel. **Player:** OK on a live channel (TV) opens the channel list, Right the
  controls (`appLook == "classic"`). Tests: `ClassicScreens.kt` (`classicFocusedForTest`, `classicGroupsForTest`).
- **8.61 (the owner, from his TV: the Classic rail's names covered the groups; sections should open without OK;
  slowness; Live TV "groups first, Left = guide"; the small picture reloads going full screen; Playlists and
  Add-ons into Settings; tidy menus):** (1) **The rail is icons only** (the owner picked it): `SideRail` never
  opens; on a TV the icon under the remote shows its name in a small `Popup` beside it; sections open on rest
  after Up/Down in the rail (`openOnRest(moved = NavKeys::upDown)`, `notesUpDown`), never when the focus only
  lands there. (2) **Classic Live TV = `ClassicGroupsPage`** (vm.group null): the groups (`GroupColumn`) and the
  channel watched last playing beside them (TV; phones: above, not playing); OK opens a group (`ClassicLive`),
  Left on the groups reaches the rail (8.62; 8.61 opened `Screen.GUIDE`), Left/Back on the channels come back to the groups. The 8.60 groups
  panel is gone. (3) **Small picture → full screen** (`PreviewHandoff`, GuidePreview.kt): the playing
  `PreviewPicture` registers itself; `MainActivity.play`/`openMini` copy its frame (PixelCopy), stop it (the
  provider's connection is free at once) and start the player with `makeScaleUpAnimation` from its place; the
  player shows that frame (`showHandoffFrame`, under the dots) until its own picture. Not an adopted player: the
  stream is still opened again (custom renderers, buffer, sound chain), but nothing goes black. (4) **Playlists
  and Add-ons are in Settings** (first rows of the hub); gone from the rail, the TV top menu and More. Settings' "Playlists & TV guide" page is now
  "Channels & TV guide" (hints say so). (5) **Speed:** `ClassicLive` rows get remembered lambdas (only changed
  rows redraw), programmes kept per `Same(programs)`; `app/src/main/baseline-prof.txt` = the app's code and
  coroutines/serialization/coil/okhttp/media3 compiled ahead of time at install. `[classic]` in a commit's first
  line runs the emulator walk in the Classic look (`LOOK`, BenchSeed `look`).
- **8.62 (the owner: Playlists and Add-ons with Profiles and Devices & backup above Help; "the update now sucks,
  bring back the old method and avoid the harmful/block message" — told that one-tap needs the install permission
  Play Protect blocks, he picked "in-app download"; remove "Left for the TV guide"):** Settings hub: … Recordings |
  Profiles, Devices & backup, Playlists, Add-ons | Help. **Updates:** `Updater.startDownload` (Android's
  DownloadManager: Downloads on Android 10+, the app's own external Download folder on 7–9, no permission;
  completed notification shown) → `vm.updateProgress` (polled every 0.5 s; "Hide" = `updateHidden`) →
  `vm.updateReady` → "Install" = `Updater.openDownloads` (ACTION_VIEW_DOWNLOADS, else the Files app's Downloads
  root; else told to use a file manager); the DownloadManager can't start → the 8.58 browser way. Still no
  REQUEST_INSTALL_PACKAGES. Classic: Left on the groups page no longer opens the guide (it reaches the rail).
- **8.63 (the owner: "In classic theme no home button!"; preview channels and groups "without pressing each time";
  "I need old update option, I don't like this file downloader… do it in a way not make the app blocked"):**
  (1) Classic has Home again (`rememberSections`; rail, phone bar). (2) Previews: `GroupColumn(onRest)` (focus on a
  group line, also All/Favorites) → `ClassicGroupsPage` shows that group's channel (the one watched last if it is in
  it, else its first; locked: none) and plays it after the rest; phones play the picture without a tap on Wi-Fi
  (`onMobileData`: on mobile data a tap first), in the Classic groups page and the phone channel lists.
  (3) **One-tap updates back** (the 8.57 code: `Updater.download` OkHttp → cacheDir/updates, `canInstall` /
  `openInstallPermission`, `install` via the `.updates` FileProvider; REQUEST_INSTALL_PACKAGES in the github
  manifest). Told plainly: no way to install without that permission, so a version may again get Play Protect's
  warning ("Install anyway" works); the lasting cure is Google's developer verification of the signing key (his ID).
  The 8.62 DownloadManager way is gone. (4) **TV search box = a button until OK** (`SidebarTopBar` `typing`, the
  field `canFocus` only then; searches asked for set it): the emulator showed Classic's Home opening with the
  remote in the box and the keyboard up.
- **8.64 (the owner: the new Settings rows needed a click; the playing channel's group "on top" when coming back;
  opening a group left the remote on the rail; no names beside the menu icons):** Settings → Playlists and Add-ons
  are pages (`SettingsPage.MY_PLAYLISTS` / `ADDONS`) shown on rest like the others (the playlists, open one; "Add,
  edit or remove" → `Screen.PLAYLISTS`; add-on names, Browse). `GroupColumn(takeFocus)` scrolls the `selected`
  group's line to the top and puts the remote on it (Classic: the last channel's group), else All. `ClassicLive`:
  the first channel takes the remote once (`startId`, `started`). The rail's name `Popup` is gone.
- **8.65 (the owner: a channel opened full screen must go on in the list it was opened from: Favorites, Recently
  watched or its group), `data/PlayFrom.kt` (`PlayFromTest`):** every place that plays hands over its row (the
  queue); the player names it from its channels (`PlayFrom.name` against `candidates`: Favorites, your lists,
  Recently watched (`RECENT_ROW` 20, as Home's row), the groups; exact, or holding all of it with at most a tenth
  left out; else "Now playing"). Faults fixed: the TV player's channel list opened on the first list holding the
  channel (Favorites before its group; Recently watched never), so a pick there switched lists (`ChannelBrowser(
  startIn)`, `browserStart`); the Cinema panel's Watch played a row's channel in its group (`LocalRowChannels`
  from `Shelf(channels)`, `vm.spotlightRow`); "Open the last channel" started in its group (`PlayFrom.keep` /
  `kept`, SharedPreferences "play_from", written at the player's onStop). TV launcher row, reminders and hand-off
  still start in the group (nothing tells them more).
- **8.66 (a reviewer pointed it out, the owner OK'd the plan): the released APK's key left the repo.** Until 8.65
  the github APK was signed with `app/debug.keystore`, committed in this public repo with the password "android":
  anyone could sign a fake that installs as an update over the real app (and reads its data). Now the keys are
  the repository's secrets `RELEASE_KEYS_B64` (a PKCS12 with alias `old` = that key, SHA-256 48:15:77:55…30:02,
  and `new` = the private key, RSA 4096, SHA-256 AD:58:FC:29…99:75) and `RELEASE_KEYS_PASSWORD`; the owner added
  them by hand (this sandbox can't reach the secrets API) and keeps a copy (sent to him in the 8.66 chat).
  **Never lose or replace `new`: without it no update installs over the app again.** Gradle signs github with
  `old` (`sideload` config; no keys → Android's default debug key, e.g. bench/test builds); the build job's
  "Sign with key rotation" signs again with apksigner: `rotate` (old → new, rollback off) + `sign --lineage
  --rotation-min-sdk-version 28` (the tool's default is 33): Android 7–8 check `old` (v2), Android 9+ `new` (v3
  with the hand-over). The step checks both fingerprints, the lineage and the alignment; on `main` a missing secret
  fails the build. Android 7–8 stay on the public key (the owner's choice "a": they update without reinstalling).
  `Updater.signedByUs` (8.66): the downloaded APK must hold the app's current signer in its proven history
  (Android 7–8: the same signatures), else `NotOurs` (a SecurityException), the file is deleted and the person is
  told to get the app from its page. The old key stays in git history (public for good): rotation is the fix.
- **8.67 (the owner's reports: his 297,000-item playlist took ~36 s to open on the Formuler, "saved copy read in
  6253 ms, lists made in 27038 ms"; an "Engine crash" on Android 11 with no details; two Chromecast "freezes" of
  5 and 12.7 h = the 8.39 false alarm on 8.5–8.31, nothing to do):** `[device] [huge]` = timing.sh with SCALE 34
  (238,000 items; the TV emulator has 2 cores and opens it in ~3 s, so the Formuler's 27 s "lists" is NOT
  reproduced: it's 6–10× slower hardware plus something not known yet). Quicker: `Store.readPlaylist` reads the
  saved copy in parts side by side (memory-mapped; a pass of lengths finds where each part starts; `PARALLEL_FROM`
  20,000; any failure → `readPlaylistPlain`, the old reader, so a copy is never thrown away by it); `show()` does
  unique ids, "what's new" and the build in ONE `Dispatchers.Default` block (each return to the main thread waited
  for it); `ensureUniqueIds` continues each id's suffix where it stopped (it was quadratic for an id repeated
  thousands of times; the same ids come out, `OpeningSpeedTest`); `LibraryIndex.newest` picks the 40 newest
  without sorting every film (same order as the stable sort). Emulators: read 1.5–4 s → 0.9–1.3 s, lists 1.3 →
  0.4–1.7 s. **To find the rest:** opening a saved copy slower than `SLOW_OPEN_MS` (15 s) sends a "Slow to open a
  playlist" report once per version (`CrashReports.slowOpening`, type "slow", also in the counter's worker):
  read/lists ms, each step, heap, counts, groups, Tidy/merge/own order/edits, cores, ABI, 32/64-bit. The bench
  build reports after 1 s (log tag FalakSlow; timing.sh puts it in summary.txt). "playlist ready" steps also carry
  `MemoryNote.heap()`. (ART's `Debug.getRuntimeStat("art.gc.*")` said 0 on the emulator: not used.)
  **Native crash details on Android 11:** Android 11 gives no tombstone to the app, but the app can read its own
  lines of the system log's crash part: `ExitReasons.fromLog` → `CrashLog.readBuffer("crash")` (`logcat -d -b
  crash`, 3 s at most; then "main") → `CrashLog.pick(log, pid)` (the "Fatal signal" line and the crash dump block
  for that pid: signal, abort message, cause, up to 40 frames, BuildIds dropped). Why nothing was found is said in
  the report. `CrashText` names the library that isn't libc/libart. Checked by `tools/device/crash.sh`, run after
  every device walk: `BenchSeedActivity --ei crash 6` kills the app with SIGABRT, the next start's report is read
  from the log (FalakCrash, bench only): both emulators said where (Android 11 from the log, Android 14 from the
  tombstone). Never `logcat -c` between the crash and the next start (that emptied the crash part once).
- **8.68 (the owner's "Slow to open a playlist" report from the Formuler, 8.67: read 2.7 s (was 6.3), lists 26.6 s
  of which "tidy 25553 ms"; 57,577 channels, 188,690 films, 50,734 series; Tidy clean names ON, own order ON; 4
  cores, armeabi-v7a, 32-bit app, heap 183 of 384 MB):** `Tidy.cleanName` (seven patterns per name, Android's
  regex is slow on that box) ran for every channel at every opening. Now `Tidy.clean(raw)` remembers each name's
  `Clean(display, quality)` (`memo`; quality only when the name changed, as before); `Tidy.loadMemo(file, playlistId)`
  / `saveMemo` keep them in `cacheDir/<id>.tidy` (DataOutput UTF, `MEMO_VERSION`: **bump it when cleanName or
  qualityLabel change**; a damaged file = cleaned again); `show()` loads before building and saves on `quietWork`
  when names were added (`memoGrew`). New names (≥ 2,000) are cleaned on up to 4 cores first. Same results
  (`OpeningSpeedTest.keptTidyNamesAreTheSame`). Bench: `--ez tidy true`; timing.sh turns clean names on.
  Phone emulator (2 cores, 34,000 channels): tidy ~1 s the first time, 0.1–0.9 s after (names kept read 0.1–0.3 s).
  The owner's next report (8.68, the first opening after the update): tidy 18.9 s (cleaning all 57,577 once, 4
  cores gave only ~1.35×: that box's regex work doesn't spread well); he said the openings after are much quicker.
- **8.69 (the owner: Classic's Live TV and search slow, "because of the live preview or other things"; check the
  whole app's smoothness, Classic first, Cinema too):** `[device] [smooth]` = `tools/device/smooth.sh` on the big
  playlist (SCALE 34, clean names on), Classic then Cinema: fast moves along groups / channels / "All channels",
  resting so previews play and moving on, typing two searches letter by letter; per step gfxinfo, "Skipped
  frames", FalakStall, search times (`FalakTiming: search: N letters, M found in X ms`, counts only) and
  **`BenchHot`** (bench build only: samples the main thread whenever it is busy > 100 ms, counts the top frame +
  the app's own frame, dumped as FalakHot on the broadcast `app.falak.player.BENCH_HOT --es label …`).
  **The emulators draw with the processor (no GPU): nearly all their busy main-thread time is
  `HardwareRenderer.nSyncAndDrawFrame`; they can't show a real box's drawing cost, and search times there include
  waiting for that busy main thread** (the same search took 25–50 ms on the sandbox JVM, 238,000 names). Fixed:
  (1) **`PreviewPlayers`** (GuidePreview.kt): one ExoPlayer kept between small pictures (stopped, emptied, no
  decoder held), released after 60 s unused or when the app goes to the background; building and releasing one
  on every move (release waits for the decoder) is gone (emulator: 0 new players across preview runs, codecs
  restarted on the kept one). (2) **Search** (`SearchIndex`): names prepared and searched on up to 4 cores
  (`PARALLEL_FROM` 20,000; `find(…, stop)` checked every 4,096 names, LibraryScreen passes `!isActive`, so a
  letter's search stops when the next letter comes; same results, `OpeningSpeedTest.searchInPartsIsTheSame`);
  the search list is made after opening on the VM's quiet thread (`LibraryIndex.warmSearch`, one core via
  `SearchIndex.quietly`, "search list ready in … ms"); `warmSounds` runs on `QuietWork` (background priority) and
  stops when the search closes; the search page's "On TV now" pass over the whole guide waits 300 ms after a
  letter and stops for the next (`searchGuide(stop)`). (3) Classic's groups page hands GroupColumn the same
  lambdas each time (`pickGroup`, `rest`): moving along the groups no longer redraws the whole column.
  (4) `detectTv` asks the system once (not under Robolectric). Not done: the first search still works out bare
  titles (`core()`) for its matches; light theme: the Classic picture's label is dark on dark.
- **8.70 (the owner: a fuller check of smoothness; take things out of Continue watching; films opened before the app
  closed missing there; search results changed with the section; no PiP on the TV; a new look and better player
  buttons, pictures first):** (1) **Progress kept while playing** (`keepProgress` in `freezeTick`, so not under
  Robolectric): a film or episode was saved only when the player closed normally (a crash, Android killing the app,
  the power going = nothing); now at 45 s, then every 2 min. (2) **Continue watching**: long press a card (films,
  episodes) → "Remove" → `vm.removeFromContinue` marks it watched (pos = dur, as `Watch.done`) and drops it from
  Android's Watch Next. (3) **Search's own page:** anything typed shows `SearchResults` (everything, grouped) whatever
  section is open (`everything` in LibraryScreen); "See all" = one section's matches (`searchFromHome`,
  `seeAllSection`, Back returns to the results over `seeAllFrom`); picking another section from the menu clears the
  search. The TV peek list's search no longer keeps the preview pane. (4) **No picture-in-picture on TVs**
  (`onUserLeaveHint`, `pipAuto`: `!isTvDevice`). AppChanges entry "Search has a page of its own".
- **8.71 (agreed in the 8.70 chat; the owner said "do them all together"):** (1) **TV guide:** guides download 2 at
  a time (`Repository.GUIDES_AT_ONCE`, Formuler memory) and are read again quietly while the app is open once 7 h old
  (`vm.keepGuideFresh`, MainActivity onResume/onStop); a channel opened or rested on with nothing in the guide asks
  Xtream's `get_short_epg` (`data/ShortEpg.kt`, `repo.shortGuide`, once per 30 min per channel); a guide's
  `<icon>` is the logo of a channel that has none (`GuideLogos`, `Channel.shownLogo`); "New" / S·E from `<new/>` and
  `<episode-num>` (`Program.tag` / `shownTitle`); the saved guide is `GUIDE_VERSION` 3 (tags + logos). Settings →
  Channels & TV guide → "Channels without a guide" (`NoGuideDialog`, by group). Not wanted: a longer guide.
  (2) **Replay group** (`REPLAY_GROUP`, first of Live TV's groups): every channel with `hasCatchup`.
  (3) **The new player** (the owner's 5 pictures of NuvioTV issue #4998, our 10 pictures OK'd; copies of his in
  the sandbox only, never in this public repo): bottom left `infoBlock` (kicker "● LIVE · n" / "⟲ REPLAY", the
  name in Lora, programme · left · next or S·E · length, badges: quality, Dolby Vision/HDR10/HLG, 7.1/5.1/Stereo,
  Replay); top right the clock pill ("time | ends at"); the time bar full width with "pos / dur" at its right
  (`timesBox`); one row of glass pills: left group (TV: the Pause pill with its word first; channels, subtitles,
  audio (two buttons now, `tracksButton` gone), start over (`ic_pl_restart`), episodes (`ic_pl_episodes`), next,
  record, two screens, back in…, back to live), right group (TV: star, search, hand-off, speed + setting icons).
  Every button stays on screen (no "…", his 8.10 rule). Media3's middle buttons are gone on a TV. When the
  controls come up on a TV the remote is on the time bar (films; else the Pause pill). **Every list opens in
  `PlayerDrawer`** (ui/PlayerDrawer.kt, View-based: a glass panel on the right, rows with a sub line, ›, ✓, back):
  subtitles (sources named: "Found online"…), audio (codec · channels, "Sound timing"), speed, sleep, picture size,
  "Play with"; it keeps the remote (`handleKey` first in `dispatchKeyEvent`). The in-player channel list (Compose
  `ChannelBrowser`) is a glass panel on the right OVER the full picture when on its side (`applyVideoArea` no longer
  shrinks it; upright it stays under the picture; several screens: the picture left of it). **Paused** 5 s
  (`PAUSE_PAGE_MS`) with no key or touch: `showPausePage` — a film/episode: name in Lora, S·E, year · length ·
  rating, story, cast chips (Xtream `loadVodInfo`, asked once), no buttons; a live channel: "PAUSED · n · name",
  time and left, the programme in Lora, story, Next, then Resume / From the start (`Catchup.canReplay`, through
  `startOver`) / Back to live (buffer on); ◀ ▶ OK there (`pauseKeys`), other keys bring the controls.
  Tests: `PlayerLookScreens.kt` (`previewPaused`, `previewDrawer`). Not wanted: the title's logo art, picture
  previews while seeking. On a phone the controls hide while the panel is open (little height).
- **Subtitle timing (8.72, the owner said "do it"), `player/SubtitleTiming.kt`:** Subtitles panel → "Subtitle
  timing" (only with subtitles on) → Later / Earlier 0.5 s, a little 0.1 s, In step (`showSubtitleTiming`, the
  panel shown again with the figure, `PlayerDrawer.show(focusAt)`). ExoPlayer: every text renderer is wrapped in
  `SubtitleTiming.Delayed` (Media3 1.5.1's `ForwardingRenderer`; `render(positionUs − offset)`), so + = later;
  a change shows from the next line. VLC: `setSpuDelay` (set again at each Playing, like the sound's). Per title,
  kept while the app is open (`SubtitleTiming.keep`, applied in `playCurrent`), not saved. Test: `SubtitleTimingTest`.
- **The Aura look (8.73) was removed in 9.7** (the owner: "from its roots"): `ui/Aura.kt`, `isAura`/`LocalAura`,
  `AuraPalette`, `Settings.auraTabs`/`auraMenu`, `vm.aura*`, its tests and `[aura]` are gone. What all looks used
  moved to `ui/TabBar.kt` (`BarTabs`, was `AuraTabs`; `barTabIcon`, `ArrangeBarDialog`, `openTab`, `openSports`).
  Older notes below that name Aura describe what was there.
- **Classic's TV menu is along the top (8.73, the owner: "the icons all on top" in Classic and Cinema):** `shellMode`
  gives TOP on every TV; Classic's groups page says "▲ Menu". **Pages that take the remote as they open leave it in
  the menu when they were opened by resting on a tab** (`NavKeys.restOpened()`, set by `openOnRest`: 2 s): Down
  brings it into the page.
  **Checked on the emulators (8.73, `[device] [smooth]`, 238,000 items):** no crash, no stall ≥ 1.5 s, no main-thread
  work of the app's own above 100 ms in any look; the busy time is drawing (emulators draw with the processor).
  Aura's Live TV draws ~110 ms frames there vs Cinema's peek list ~50 ms (a bigger page with a playing picture);
  its glow was cut to two layers. Online lookups (IMDb rating, the short guide) never ran on the main thread. The
  Classic steps of smooth.sh, run first on a fresh download, didn't reach Live TV (the remote started on Search).
  **On hold:** a third look as Classic + Cinema's glass top menu (superseded by Aura, 8.73).
- **8.74 (the owner OK'd the 8.73 audit's fix plan, "Docs: The Player 8.73 — تقرير فحص ما قبل الإصدار"):**
  (1) **The internet gone while playing** (`player/InternetWait.kt`, `InternetWaitTest`): an error of reading or
  reaching the stream (Media3 2xxx, time-out; VLC reports 2000) while `internetGone()` (no network, or the network
  lost VALIDATED after having it here: places that block Android's own check never have it, so they keep the old
  path), or a freeze (`checkFrozen`) then → `waitForInternet`: place kept, player stopped, "No internet
  connection…", no VLC (`needsVlc`), no dead-channel mark, no `noShift`; `internetTick` (in `freezeTick`, so not
  under Robolectric) plays it again once the connection is back two ticks (4 s) in a row. Not tried on a device.
  (2) **Always left to right:** `FalakTheme` provides `LocalLayoutDirection` Ltr and the manifest has
  `supportsRtl="false"` (the app is in English; Left/Right key jobs match the screen only that way; Arabic names
  still read right to left in their own text). `LeftToRightTest` (an Arabic device). (3) **TV menu, first focus:**
  at start Android put the remote on the icon nearest the screen's middle (Search). `Modifier.firstFocusOnSection`
  (Cinema.kt; TopMenu's capsule, which also got `focusRestorer(open section)`, and AuraTopMenu; `menuSections` on
  the sections row): until a key is pressed in the menu (`menuKeyPressed`, its `onPreviewKeyEvent`), the remote
  landing on a tool there goes to the open section (a one-shot on the first focus did NOT work on the TV emulator);
  off under Robolectric except `MenuFirstFocusTest`. (4) **Short guide:**
  `repo.shortGuides` + `GuideWithShort` (ShortEpg.kt): the guide shown = the full guide with the short answers on
  top, no copy (was a HashMap copy of the whole guide per answer on the main thread, and a race with
  `publishGuide`); `publishGuide` keeps answers until the full guide has "now" for that channel (`dropCovered`);
  `clearEpg` empties them. `GuideWithShortTest`. (5) **PIN tries:** `data/PinGuard.kt` (`PinGuard.app`, in memory):
  5 wrong in a row → each try waits 30 s; every `PinDialog` uses it. `PinGuardTest`. (6) `Epg.parseTime` reads
  "+04:00" and "+04" (`EpgTimeTest`); RecordingsUi follows `recordLate` / the guide (lint).
- **8.75, each look its own (the owner saw 12 pictures of "The Player: three looks, each its own" (Design artifact),
  said all fine except Classic's films, picked option A, and asked for the profile on the left everywhere):**
  `ProfileCorner` (Profiles.kt; on a TV not focusable, as Aura's since 8.73) replaces the P mark in `TopMenu` and the
  phone top bar (`SidebarTopBar(corner)`; the right-hand profile button is gone there). Each look's ground:
  `ClassicDarkPalette` / `ClassicLightPalette` (cool slate, no grain), `AuraPalette` (violet black), chosen in
  `FalakTheme`. `Serif` is a getter: Lora in Cinema, Inter in Classic and Aura (`typeFor`). **Classic:** `TopMenu`
  is a flat bar (`Ink2`, hairline, icons from the left, TV guide after Live TV, `ClassicDateTime`); `MenuTool` draws
  a rounded square under the remote and a bar under the open section (`flat`). `ClassicHome` (ClassicHome.kt):
  the channel watched last (small picture after 1.2 s, phones on Wi-Fi only), Watch / TV guide / All channels, then
  Favorite channels (else Recently watched) and Continue watching panels; phones one column; no big picture behind it
  (`landing` off for Classic Home). Phones: `FloatingBar`/`BarTab` flat with names in Classic. `ClassicVodPage`
  (ClassicVod.kt, TV): category buttons along the top, titles as a list (poster, year · genre · length from
  `heroInfo`, quality, rating) and `ClassicTitlePane` (details asked after 0.4 s rest via `loadHeroArt`; Play /
  More info, series: Episodes). Phones keep the grid. **Aura:** `AuraButton` is white at rest (focus ring);
  `TagChip` picked = white pill; `ContinueCard` rounder with the name in capitals and a white progress line;
  `PhoneHero` capitals + `AuraButton`; the series button says "Episodes" everywhere. AppChanges "Each look its own".
- **8.76 (the owner: Classic's Films/Series had no front page; no "Arrange tab bar" in Classic and Cinema; TV Settings
  sizes felt off; the Look boxes differed in size):** (1) Classic's Films and Series open on the same front page of
  rows as the other looks (`group` = `vm.group`, no ALL_FILTER default); "See all" / a category = `ClassicVodPage`
  (TV) or the grid (phones); Back = the rows. (2) **Every look's phone bar can be arranged:** `Settings.cinemaTabs` /
  `classicTabs` (with `auraTabs`, `DEVICE_SETTINGS`), `AuraTabs.of(saved, look)`, `defaultFor` (Cinema: Home, Live,
  Films, Series, More; Classic: + TV guide after Live, six at most, `maxFor`), `save`; `BottomBar` (Shell.kt) reads
  them; `ArrangeBarDialog` works on the look in use. (3) TV Settings: heading 20 sp, list 264 dp, rows 40 dp, so all ten
  pages fit under the menu. (4) The three Look boxes are one size (`IntrinsicSize.Max`, shorter texts, `minLines`).
- **8.77 (the owner: the TV menu arranged like the phone's bar; "a way to know if the app is smooth on the TV before
  users try it"):** (1) **TV menu** `ui/TvMenu.kt`: `TvMenu` keys (sections + tools), `defaultFor(look)` = each
  look's menu as before (Classic: guide after Live; Aura: Series before Movies, Sports), `Settings.cinemaMenu` /
  `classicMenu` / `auraMenu` (`DEVICE_SETTINGS`; empty = default), Settings always kept; `rememberTvMenu` filters
  what has nothing behind it; `TopMenu` and `AuraTopMenu` draw items in that order, up to the last section in the
  sections' row (menuSections / focusRestorer as before), the rest after the line. Settings → Look & start →
  "Arrange the menu" (TV) = `ArrangeMenuDialog` (OK shows/hides, ▲ ▼ move; no dragging). Tests: `TvMenuTest`,
  `arrangeMenuForTest` in AuraScreens/ClassicScreens. (2) **Smoothness check** (`ui/SmoothCheck.kt`,
  `data/SmoothScore.kt`, `SmoothScoreTest`): Settings → Help and about → "Check smoothness" (TV, a playlist open):
  ~75 s, the app presses the arrows itself (never OK) through Home, Live TV (resting so the small picture plays),
  Films, Series, TV guide, Settings while `Window.addOnFrameMetricsAvailableListener` gives each frame's
  TOTAL_DURATION; slow = over 1.5 screen frames, a jump = over 250 ms; per page Smooth (≤5%, no jump) / A little
  uneven (≤15%, ≤1 jump) / Not smooth; the whole app = its worst page. Any key of the person's stops it
  (MainActivity `dispatchKeyEvent`, `SmoothCheck.pressing`). "Send to the developer" = a report of type "smooth"
  (`CrashReports.smoothCheck`, never over a waiting crash report; the worker knows the type; PRIVACY.md says so).
  The TV device walk runs it at the end (BenchSeedActivity `--ez smoothcheck true` → `SmoothCheck.benchAsked`, log
  FalakSmooth, in summary.txt): on the emulator it only proves the check runs; **the verdict that counts is the
  owner's box's**. **8.78 (8.77 got Play Protect's "Harmful app blocked"; the owner: it's the new additions, fix
  without changing anything):** androguard showed 8.77's only new Android calls vs 8.76 were the frame-metrics
  listener; the check also made key presses and the released MainActivity read a test extra. Now it moves the
  focus with Compose's `FocusManager.moveFocus` (no KeyEvents), times frames by `Choreographer` frame callbacks
  (gaps between frames; Compose already uses it) and the trigger lives in the bench-only BenchSeedActivity. **Rule:
  before a release, diff its APK against the last one that installed fine (manifest, permissions, Android calls);
  avoid new Android-wide APIs, made-up input events and extras on exported activities.**
  **8.79 (the owner's first report, 8.77, Formuler, Cinema, 297,607 items: usual frame 46–53 ms on Home/Films/Series/
  guide (Settings 11 ms), and jumps of 2.3–3.4 s on every list page, Films opening 2.9 s):** the report now says where:
  `SmoothCheck.Sampler` (as BenchHot: a sign of life asked every 20 ms; busy > 120 ms → the main thread's stack,
  top frame + the app's nearest frame, "Class.method (line N)", not "File:N", which `CrashText.scrub` reads as a
  host) and the heap after each page (`MemoryNote`), as extra lines under the pages. Only while the check runs.
- **8.80 (the owner's 8.79 report, Formuler, 297,607 items, after an hour of use: usual frame 17 ms, 18–26% slow
  frames up to 117 ms, no jumps, the app's own main-thread work small; heap 237 of 384 MB; he says the first part
  after the app opens is the slow one):** the work the app starts by itself after opening ran at normal priority beside
  the screen: the guides' download and reading (`async(Dispatchers.IO)` inside `loadGuide`), the passes the pages
  start over the whole playlist or guide (sports / films on now, popular, "because you watched", collections, Aura's
  recently added; again at each new index or guide answer), and an automatic refresh's rebuild (`show` on
  Dispatchers.Default; Tidy's helper threads). Now: `Repository.guideWork` (GUIDES_AT_ONCE threads, background
  priority), `BackgroundPass` (QuietWork.kt: 2 threads at background priority + `settle()` 0.7 s so changes close
  together are worked out once; 0 under Robolectric), `show(quiet = true)` for the automatic refresh (VM's
  `quietWork`), Tidy's helpers take the caller's priority. What the person waits for (search, opening, a page they
  asked for) stays at normal priority. Not measured on the box yet: the check runs after an hour gave no jumps.
- **8.81 (the owner: "make it fast like the apps on the market"; his 8.80 report: heap 235–279 of 384 MB, 21–43% slow
  frames in the first minutes):** `[device] [huge]` now ends with a heap summary (`tools/device/heap.py` reads the
  dump, `heap.txt`): on the 238,000-item test playlist half the memory was the TV guide, its descriptions most of all.
  (1) **Guide descriptions stay in the file:** `Program` is no data class any more (same constructor; equal by time,
  title, tag, kind); `desc` reads a `GuideText` (`Plain` in memory, or `Mapped` = the saved guide file mapped
  read-only, `at` = place << 24 | length). `Store.readGuide` maps the file (titles kept once each); `loadGuide` saves
  a download, reads it back and shows that. The guide file is always written to `.tmp` and renamed (a mapping of the
  old file stays valid): **never write guide.bin in place**. (2) Repeated ratings kept once (`Store.shared`).
  (3) Cards: `initialsOf`, `qualityTag`, `ratingLabel` remembered per name; `comeBackHere` waits only on its own
  card; Coil decodes pictures on two threads just under the screen's priority (`pictureWork`).
- **8.82 (the owner's 8.81 check, Formuler, Classic: Home and Live TV smooth, heap 188–224 MB; Films 29%, Series 42%,
  TV guide 40% late frames, usual 17 ms, no jumps):** (1) The TV picture behind Films/Series follows the card only
  after the remote rests `ART_REST_MS` (350 ms, `rememberRested`, MarqueeBrowse.kt): every card passed over
  cross-faded two full-screen pictures (Classic Home has none and was smooth). (2) The TV guide's rows make boxes only
  for the programmes near the view (`shownPx`: a screen each side, in half-screen steps, plus one neighbour each side
  so Left/Right always find the next), not all 14 hours. (3) The check's sampler looks at busy spells over 45 ms (was
  120), lists five places, says how much was waiting for the drawing, and skips R8's merged lambdas
  (`$$ExternalSynthetic…`, which named Aura on Classic pages).
- **8.83 (the owner's 8.82 check: Films 28%, Series 32%, guide 33% late, the main thread busy > 45 ms only 0.1–1 s a
  page, little waiting for the drawing):** the late frames are mostly a little late (work of a frame just over 17 ms).
  (1) The TV panel over the rows (Cinema/Classic/Aura/Spotlight) shows a card once the remote rests `PANEL_REST_MS`
  (180 ms; `rememberRested(spot, …)`), the card itself while the panel's buttons have the remote (`heroFocused`).
  (2) The check's report: "Compiled ahead of time: yes / not yet / no" first (`ProfileVerifier`, profileinstaller named
  in Gradle; Android compiles the carried profile at idle maintenance, so after an update the code starts
  interpreted), and per page "N frames, X late by one screen frame, Y by more"; the sampler looks at spells > 30 ms.
- **8.84 (the owner's 8.83 check a minute after the box started: Home/Live TV/Settings fine; Films 31%, Series 29%,
  guide 36% late, of which 38–47 a page by more than one screen frame; busy spells 1.3–1.9 s a page, spread over
  Compose's layout, `Region.nativeOp`, `SemanticsNode…`, `Reference.getReferent`):** report only, to find the part:
  "Accessibility: on/off" (Compose works out the screen's semantics after each change while it is on; only on/off is
  read, never which service), and each busy place names the first library frame under Java/Android's own
  (`top <- library <- app`).
- **8.85 (the owner's 8.84 check: "Accessibility: on (a service that reads the screen)" on his Formuler; the busy
  places were Compose's accessibility work: `AndroidComposeViewAccessibilityDelegateCompat`, `SemanticsNode…`,
  `localBoundingBoxOf`, `recalculateWindowPosition`):** while any accessibility service is on, Compose works out every
  element's place and words after each change. `ui/LightSemantics.kt`: `Modifier.oneNode(label)` =
  `clearAndSetSemantics { contentDescription }` (after the card's own click) on PosterCard, ChannelCard, MatchCard,
  CollectionCard, ContinueCard and the TV guide's channel and programme boxes: one element each instead of five or
  six. Not while a screen reader is on (`ScreenReader.on` = touch exploration, checked in MainActivity.onResume).
  Tests find nodes by their own test tags only, never by a card's words.
- **8.86 (the owner's 8.85 check: Films 23%, Series 20%, guide 30% late (from 31/29/36), hitches 33/27/22 (from
  46/46/42); accessibility still on):** rows' `pinToTop` and the scrollers' `viewport` keep their coordinates with
  `onPlaced` (read when a row takes the focus), not `onGloballyPositioned`, which made Compose work out every row's
  place on the screen at every frame of a scroll (`recalculateWindowPosition`). The report's first extra line is
  "Version x.y". Asked the owner whether TV rows may drop the name/group/rating under each poster (the panel above
  shows them): the biggest saving left on Films/Series (text layout of new cards).
- **8.87 (the owner: "find out why the RAM is used like this", then phases 1 and 2 of the plan; and "a tap anywhere
  on the screen except the buttons pauses films and series"):** `tools/device/heap.py` now also says **who keeps
  what** (a walk from the roots, named by the app's fields: "FalakApp.repo > Repository.currentIndex >
  LibraryIndex.all"). On the 238,000-item test playlist (Java heap ~200 MB): the items ~87 MB, the guide ~71 MB
  (1.09 M programmes), `titleKeys` ~30 MB, the search list ~17 MB, `byId` ~12 MB, ~35 MB garbage (regex Matchers).
  (1) `data/Compact.kt`: `ChannelById` (byId: one array, open addressing, last wins as `associateBy`) and
  `TitleKeys` (id → key, each key text once, the items' own id strings, `copies(key)` in the order added = the
  playlist's; `Versions.keys` builds one; `withCopies` turns the saved file's map into one with `TitleKeys.of`).
  `Collections.stem` runs its two patterns only where they can match (`mayEndWithMark`, never false when MARK
  matches: 400,000 made-up names checked). `SmoothCheck.focus` is let go with its screen. Tests: `CompactTest`.
  (2) **`Program` is 32 bytes** (was ~50): `span` = length ms << 1 | film (12 days at most), the description's
  place an Int (`GuideText.Mapped.read(at)` reads the length stored at `at`), the rare tag in
  `GuideText.Tagged`; `Program.mapped(…)` for the saved file. Same constructor and `copy` for everyone else.
  The search list was left: its strings are mostly characters (ART keeps them inline), little to gain.
  (3) Tap to pause on phones was 8.87 only: 8.88 took it back (the owner meant the TV).
- **8.88 (the owner: on the TV pause a film/episode without reaching the Pause pill; phones as before 8.87):** OK on
  the time bar (where the remote lands when the controls come up) pauses / plays on (`barPlayPause`); within
  `BAR_JUMP_MS` (1.5 s) of ◀ ▶ on the bar OK still finishes that jump (Media3's). Live channels unchanged.
- **8.89 (the owner OK'd "3" of the memory plan after a report from the emulator; a trial pre-release, then a normal release at his word):**
  `Channel` is no data class any more (same `Channel(...)` parameters through `companion invoke`, same `copy`,
  equals/hashCode/toString; JSON through `ChannelSerializer` + `ChannelJson`, the same fields and defaults, so sync,
  backups and older versions read it as before). Links and logos keep their start (up to the last '/') once in
  `Links` (Compact.kt: lock-free reads, one lock to add, 60,000 starts at most, then kept whole) and the item only its
  end + the starts' numbers (`heads`). `urlEmpty` / `urlBlank` answer without building the link. `nameWords` runs
  COMBINING / SUPERSCRIPT / BRACKETS only where they can match. Emulator (238,000 items): the items 77 → 64 MB, Java
  heap 176 → 154 MB. Tests: `LinksTest`. **Trial releases:** a branch commit with `[trial]` in its message publishes
  a pre-release (`--prerelease`, not latest: the app's updates never offer it; the owner installs it by hand).
- **8.90 (the owner's 8.89 check, Formuler, Classic, accessibility off: Home 1%, Live TV 0%, guide 3%, Settings 4%,
  Films 15%, Series 11% late, no jumps, heap 158 MB on Home; he saw before/after pictures and OK'd both):** (1) TV
  Films and Series rows: posters only (`LocalPosterCaptions`, Cards.kt, provided by `MarqueePage`); the panel above
  names the card. (2) `cardFocus`: a 120 ms tween (`CARD_FOCUS_MS`), no bounce, the shadow on at once (was a bouncy
  spring of ~0.5 s with the shadow growing per frame), for every card on a TV.
- **8.91, one layout for the three looks (the owner: switching looks moved the buttons; he saw before/after pictures,
  Design artifact "The Player: one layout for the three looks", and asked Classic's menu in a box like the others):**
  TV: `HOME_HEAD` (212 dp, Spotlight.kt) is the top block of Home/Films/Series in every look (`CINEMA_PANEL`,
  `AURA_PANEL`, Classic Home's `head`), its buttons at its foot (`HOME_BUTTONS_BOTTOM` 6 dp), all 44 dp (`GlassButton`,
  `AuraButton`, `ClassicButton`). Aura: Play first, then ‹ dots ›; story 2 lines; the clock on the right (Library
  only, as Cinema), word tabs 12 dp padding. Classic: the menu is a rounded box (12 dp, `Ink2` + hairline) in the
  middle, no bar across; Classic Home's column starts where the panels do (no top padding, 4 dp in). Keep a new look
  on these lines.
- **8.92, several playlists (the owner saw 4 sketches and said "go"; phase 1 of 2):** `data/StartPlaylist.kt`
  (`StartPlaylistTest`): Settings → Look & start → When the app opens → Playlist: "Last watched" (each profile its
  own: `AppState.lastPlaylistFor`, written by `repo.setLast`, this device's), "Ask every time" (the "Which playlist?"
  page, `vm.choosingPlaylist`, after "Who's watching?"), "Always the same" (`openWithId`). `Settings.openWith` /
  `openWithId` are `DEVICE_SETTINGS`; "" = the old `openLast` (off = Ask). Picking a profile opens its own playlist
  (Last watched only). **Quick switcher** `ui/PlaylistSwitch.kt` (`vm.switcherOpen`, drawn in MainActivity): a panel on
  the right on a TV (`TvMenu.PLAYLISTS`, in every look's default after the sections; only with ≥ 2 playlists, not in
  Kids; a menu arranged before 8.92 doesn't have it until added in "Arrange the menu"), a sheet from the bottom on a
  phone (`ProfileCorner`: tap the picture; the open playlist's name beside it when the bar has no title). Rows: kind
  and the provider's end date as last read (`AccountStore`, nothing asked), ✓ the open one; Add a playlist
  (`vm.askAddPlaylist` → the Playlists page opens its Add window), Manage playlists, phones: Who's watching.
  Tests: `PlaylistSwitchScreens.kt`. Phase 2 (a manage page with counts and moving) waits for the owner.
- **8.93, several playlists phase 2 (the owner: "go"):** Settings → Playlists (`SettingsPage.MY_PLAYLISTS`) =
  "Add a playlist", then `ManagePlaylistRow` per playlist (PlaylistSwitch.kt): badge, name, OPENS FIRST (what
  `StartPlaylist.choose` would open) / OPEN NOW, kind · what it held when last open (`data/PlaylistNotes.kt`,
  SharedPreferences "playlist_notes", written after each `show`; `failed` on a failed opening/update; forgotten on
  remove), the end date (green / yellow / red; "No end date") and "Updated … ago" (`repo.savedCopyAt` = the saved
  copy's file time) or "Couldn't update". Buttons while the remote is in it (TV; OK on the line opens it) or after
  a tap (phones, wrapped): Open, Update (`open(refresh = true)`), Edit (`vm.askEdit` → the Playlists page's window,
  Back to Settings), Move up / down (`vm.movePlaylist`, the list's order everywhere; dimmed at the ends, never
  removed), Remove (`vm.removeAsked`, the same question). "Add-ons and combined playlists" → `Screen.PLAYLISTS`.
  The switcher's "Manage playlists" opens this page (`vm.managePlaylists`). Tests: `PlaylistNotesTest`,
  `manageOpenForTest` in `PlaylistSwitchScreens.kt`.
- **8.94 (the owner: remove the smoothness check and "Channels without a guide", everything of them):** gone from
  the app: `SmoothCheck.kt`, `SmoothScore.kt` (+ test), its Settings row, MainActivity's hooks, `CrashReports.smoothCheck`,
  `CrashText`'s "smooth" type, BenchSeed's `smoothcheck` extra, walk.sh's step, PRIVACY.md's paragraph; and
  `NoGuideDialog` + `vm.channelsWithoutGuide`. Kept: `LightSemantics`/`ScreenReader` (speed), profileinstaller (the
  baseline profile), the emulator scripts (`smooth.sh`, BenchHot), and the counter worker's "smooth" type (older
  versions may still send one). The 8.71 and 8.77–8.86 notes below describe what was there.
- **8.95, a guide that checks itself (the owner: add the free guides by themselves, "the best way to cut the
  mistakes", fix channels whose programmes are wrong), `data/GuideVerify.kt` (`GuideVerifyTest`):** (1) **Free guides
  by themselves** (`Settings.autoGuides`, on; Settings → Channels & TV guide): after the provider's and the added
  guides, `suggestGuides` for the live channels still empty → up to `AUTO_GUIDES` (3) epgshare01 files fill them
  (`GuideSourceStat.auto`; no Remove for them, the switch turns them off). (2) **Checked against the provider**
  (`Repository.checkGuide`, after each download, before the file is written; not under Robolectric): up to
  `CHECK_MAX` (30) keys (favourites/recent first, keys found wrong before again) with an Xtream link
  (`ShortEpg.urlFor`) are asked `get_short_epg` (3 at a time, `guideWork`); `GuideVerify.judge` (provider list with
  the playlist's own shift taken off): Agrees / Off(min) (`GuideCheck.channelOffset`) / Wrong (none of ≥2 distinct
  provider names anywhere) / Unknown (other alphabet, too little). A source with Off on ≥4 channels and ≥60% of
  those compared is moved (`GuideFixes.sourceShift`, this device's, `<id>.guidefix.json` in filesDir; added to the
  parse shift; `GuideSourceStat.autoShift`; Undo in Guide sources clears it); a Wrong key leaves `merged`, its guide
  channel is banned for it (`GuideFixes.banned`, last 6; `GuideMatcher(banned)`, `ParsedGuide.fedBy`) and the
  provider's programmes go into `shortGuides`. The status line says "checked with your provider: …".
  (3) **Device clock** (`GuideClock`): every guide download / provider answer's `Date` (`noteClock`); two hosts or
  more agreeing within a minute and > 2 min off → `skewMs` added to the guide in `publishGuide` and to short answers
  (`withClock`), taken off again in `Catchup.url` (real times for the provider). (4) **"+1"/"+2"/"+3" channels**
  (`GuideMatcher.delayed`, `SCORE_DELAYED` 0 so a guide of the +1 channel itself wins): the main channel's
  programmes moved by the hours (`Assignment.delays`). Not done: event/PPV times from names, now/next in the
  hand-pick window (would parse every programme of every guide). Nothing of it tried on a real provider or box.
- **8.96 (the owner asked why the check had a limit, then "go" for both ways round it):** (1) **By turns:**
  `GuideFixes.nextFrom`: after the favourites/recent half, `GuideVerify.sample(…, from)` takes the next keys in
  the list's order from where the last check stopped (wrapping), so every channel gets its turn over a few
  downloads; still `CHECK_MAX` a time (the limit stays: many requests at once can get an account blocked).
  (2) **The channel you open or rest on** (`repo.shortGuide`, player + small picture, once per 30 min per key) is
  now asked even when it has a guide: `judge(rawGuide[key], provider + rawShift)`; Wrong → `providerOnly` (its short
  answer stays over the guide: `GuideWithShort.dropCovered(keep)`) and `GuideFixes.suspects` (the guide channel is
  unknown then; the next download's check takes suspects first and bans). Tests in `GuideVerifyTest`.
- **8.97 (the owner, a day after 8.96: on every channel films were over while the guide gave them an hour more):**
  8.95's check moved a whole guide source to the provider's `get_short_epg` times, and those were an hour off (Xtream
  panels often get their timestamps wrong by their server's zone); the device-clock check (`GuideClock`, from
  servers' `Date` headers) could do the same. **The guide's times are never moved automatically any more**, and
  `GuideClock` is gone (Catchup as before 8.95). The check now keeps the provider's usual offset
  (`GuideFixes.providerShift`: Off on ≥4 and ≥60% of the channels compared; mostly Agrees = 0; too few answers keep
  the last) and takes it off the provider's answers (`fromProvider`: short guides, wrong channels' replacements).
  A guidefix file with the old `sourceShift` deletes the saved guide (it was saved moved) so it downloads again.
  Wrong-channel detection and "+1" stay. The manual per-source "Fix times" in Guide sources stays.
- **8.98, Settings easier to read (the owner picked 2 and 3 of a list):** (1) **One short line under each setting**:
  `SwitchRow` / `ClickRow(more = …)` and `ChoiceBlock(title, short, more) { chips }` (SettingsScreen.kt) show the
  details (`SettingWords`) only when asked: on a TV once the remote rests on the setting (`MORE_REST_MS` 350, focus
  within for chips), on a phone with "More" / "Less" under it. Keep new settings' words to one line + `more`.
  (2) **Connection & troubleshooting** (`SettingsPage.CONNECTION` "Connection", parent PLAYBACK, a row at the end of Player like
  Subtitle style under Sound): Check the connection, Blocked server names, Larger buffer, Smooth interlaced, Prefer
  HLS. Not in the list of pages: the TV's list has no room for an 11th without scrolling. Offered and not picked yet:
  a search of the settings (the hints were picked for 8.99).
- **8.99, "Settings → …" hints are buttons (the owner picked it from the 8.98 list):** `ui/SettingsLinks.kt` reads a
  hint (`SettingsLinks.find`: page names, a page opened from another only after it, then at most one setting from
  `ROWS`, which gives each its focus key in SettingsScreen) and `HintText` shows the text with an "Open …" button
  under it per place named. The button calls `vm.openSettingsAt(target)`: Settings on that page with
  `settingsFlash` = the key; SettingsScreen's first `LaunchedEffect` then scrolls the page until the row exists
  (`findSetting`), puts the remote on it (on a phone only brings it into view) and lights it twice (`settingGlow`).
  From the player: `leaveTo(target.encode())` ("SETTINGS:PAGE:key", a detour, Back returns to the player);
  `navigate` decodes it. Old names fixed (Settings → Profiles, Spotlight, Playlists & TV guide, Player → Ask…).
  Text, not buttons: Groups' first-time hint (it is that page), the Kids tile, the phone remote web page, the TV's
  own Settings. A new hint must read to its end: `SettingsLinksTest` reads every "Settings → " in the code, and
  every `ROWS` key needs its `focusAt`. Screens: `TvSettingsLinkScreens` / `PhoneSettingsLinkScreens`.
- **9.2, versions found in more names (the owner: the same film's copies weren't offered on its page):** `Versions.core`
  (Discover.kt) = the name copies share: `title`, then only what comes before the year when something follows it
  ("Joker 2019 4K HDR", "Joker (2019) Arabic Dubbed", "The.Matrix.1999.1080p"; `beforeYear`; a second cleaning only
  then), dubbed/subtitled marks at the end (`dropTrailing`, the language before them too), Arabic letters and digits
  one way (`oneWay`: أإآٱ→ا, ة→ه, ى→ي, ٠-٩). `keys` joins a copy without a year to the copies with one when they all
  have the same year ("Dune 4K" + "Dune (2021)"; not with "Dune (1984)" there too). `labels` use `core`, so a chip says
  "4K · HDR". `COPIES_VERSION` 2 (kept keys worked out again). Tests: `DiscoverTest.copiesNamedOtherWaysGoTogether`.
  This work was on the branch `versions` (dev on GitHub is old: other chats released 8.99–9.1 from other branches).
- **9.3, a small picture goes on full screen (the owner picked Haven 0.5.4's "seamless Live TV", way "a"), and new
  defaults:** `ui/ExoBuild.kt` builds the ExoPlayer the full player plays with (moved out of `createExo` unchanged:
  renderers, sound chain `Chain` = SoundTiming/SubtitleTiming offsets + NightSound, Dolby Vision selector, seek
  step, buffer, language choices) and opens streams the same way (`ExoBuild.source`: sniffing extractors, HLS
  subtitles). `PreviewPlayers.take` builds the small pictures' players with it (`small`: `ExoBuild.Load` holds the
  buffer to 10 s ahead), noting each one's `Made` (chain, load, `Recipe`). Opening the channel playing small
  (`PreviewHandoff.grab`, from MainActivity.play / openMini) no longer stops it: `handOver` puts it in `handed`
  (8 s, else `letGo` stops and releases it) and marks it `gone` (its PreviewPicture leaves it alone and takes a new
  player on ON_START). `playCurrent` claims it on the first play; `canTakeOver` (live, not catch-up/add-on, the
  same link, ExoPlayer wanted, no auto captions, one screen, not casting, the same `Recipe`) → `adoptExo` (its
  chain, sniffer and data-rate count become the player's; buffer grows) and `caughtUp` replays its state to the
  listener; else `letGo` at once (the provider's one connection) and the channel opens as before. A channel taken
  over plays **without the pause-live buffer** (the owner's choice "a"); the next channel uses it again. The copied
  frame (8.61) still covers the moment the picture moves to the new surface. Not tried on a device: whether a box
  shows a black moment when the surface changes. **Defaults:** `Settings.mergeDuplicates` true, `audioLang` ""
  = this device's language (`ExoBuild.audioLanguage`, ExoPlayer and VLC; Settings shows "This device's language").
  Saved settings leave defaults out, so this reaches everyone who never changed them. `cleanNames` stays off.
  Test: `ExoBuildTest`. **Look:** a new install on a TV starts in Classic (LibraryViewModel's init: `seenVersion` ""
  and the default "cinema" and `detectTv`); phones keep Cinema; nobody already using the app is moved. ExoBuild
  opts in to `ExperimentalApi` too (`experimentalSetLegacyDecodingEnabled`; lint stops the release otherwise).
- **9.4, updates when GitHub's API says 403 (the owner: "Couldn't check for update: Update server returned HTTP 403"):**
  the API answers 60 questions an hour per internet address without a key (a phone company's or VPN's shared
  address uses them up). On 403/429/5xx `Updater.check` reads the web pages instead (`data/ReleasePage.kt`,
  `ReleasePageTest` runs on the sandbox): `releases/latest` → its redirect's `tag/<tag>` + the notes
  (`markdown-body`), `releases/expanded_assets/<tag>` → the APK link (`ThePlayer-<ver>-build<n>.apk`). Keep the APK's
  name in that form. The download is still checked by `signedByUs`.
- **9.5 (the owner picked 1 3 4 5 of a design review with before/after pictures):** (1) **TV safe area**
  (Google's TV layouts: 48 dp sides, 27 dp top): `TV_SAFE_SIDE` / `TV_SAFE_TOP` (Cinema.kt); `TOP_MENU_HEIGHT` =
  56 dp + 22 dp (TopMenu and AuraTopMenu pad their top), SidebarFrame / TV Settings `TV_SAFE_SIDE - 4.dp`,
  `pageMargin()` on a TV = 48 dp. Pictures behind pages still fill the screen. (3) **Phone player:**
  `fitLoadingToControls` hides the loading page's logo and name while the controls are up (the middle buttons sat
  over the name); the dots stay. (4) **Phone TV guide** (`isPhone()`): `PhoneChannelColumn` 104 dp (smaller logo,
  name on two lines at 11 sp), `PhoneRowHeight` 56 dp, each programme one line + its times (`compactTimes`); TVs
  unchanged. (5) **Free guides for a playlist with no guide link** (an M3U without url-tvg): `loadGuide` used to stop
  at "No TV guide for this playlist yet" (`NO_GUIDE`) before 8.95's free guides were tried; now `freeOnly` goes on
  to them (not under Robolectric) and says `NO_GUIDE` only when none had the channels. Offered and not picked:
  the TV menu icon's name under the remote (2a), the phone tab's name (2b), "Update playlist" moved to More (6).
  The 40 dp the safe area took came out of: Aura's menu (tools 38 dp, words' padding 10 dp, capsule room 4 dp:
  Settings had gone out of view), Aura's Live TV (lists 216 dp, gaps 14 dp), Classic's film pane (poster 180 dp:
  "More" was cut) and Settings → Playlists' buttons (they wrap on a TV too). Phone guide times are "8:30–9:00".
- **9.6, a channel key held (the owner picked 1 of a comparison with TiviMate, OTT Navigator, Televizo, UHF and
  Channels):** in the player, ▲ ▼ on a live channel with the controls hidden, and CH + / − anywhere, change the
  channel when the key comes UP (`heldZap`); a key held (its first repeat) opens the channel list
  (`openBrowser`), whose next repeats move through it, and nothing more plays until OK there. Before, every
  repeat of a held key called `zap` (another channel opened on the provider ~20 times a second). Not picked: a
  year filter for films and series (years are in `titleKeys`' "name|year"). Test: `TvHoldChannelKeyScreens`
  (`holdUpForTest`).
- **9.7 (the owner, after a comparison with TiviMate, Chillio, IPTVX and iMPlayer: "do all three"):** Aura and
  Spotlight removed (above); a device still on either is moved at start to Classic on a TV, Cinema on a phone
  (LibraryViewModel's init). **TV menu by default** (`TvMenu.defaultFor`): Home, Live, (Classic: guide), Films,
  Series, Favorites, Playlists*, Search, (Cinema: guide), Downloads*, Settings (* only when there is something
  behind them); Recently watched, Recordings, What's new and Update playlist left out ("Arrange the menu" adds them;
  What's new got a row in Settings → Help and about). Menus arranged before keep theirs. APK ~82.5 MB: almost all of
  it is the players' and torrents' native code; the looks were ~0.1 MB.
- **The Grid look (9.8; the owner asked for TiviMate's way of working under another name, not the default, and OK'd
  the pictures), `ui/Grid.kt`:** `Settings.appLook` "grid"; `FalakTheme(grid)` → `LocalGrid`/`isGrid()`, and
  `LocalClassic` is true too (phones and every page Grid doesn't replace are Classic's; `BarTabs.lookOf` and the TV
  menu treat it as Classic). **TV only:** `shellMode(grid)` = no menu along the top on the lists (other pages keep it);
  SidebarFrame draws no bar there except while searching (`bare`). Live TV, Films and Series open on everything
  (`group` = ALL_FILTER while `vm.group` is null and nothing typed; Back then leaves the app); Home only shows search
  results (with nothing searched Live TV opens). Live TV = `ClassicLive(grid = true)`: what's on at the left and the
  picture at the right (`ClassicHead(grid)`, clock there), the programme under the remote a light box. Left on a
  channel → `GridGroupsPanel` (`gridPanel` in LibraryScreen), Left again → `GridMenuPanel` beside it (TV, TV guide,
  Films, Series, Favorites, Recordings, Search, Settings), Right/Back close. Films/Series = `ClassicCategories`
  (8.60's, `onLeft` = the menu) beside `PosterGrid`. The player: OK on a live channel = the channel list, as Classic.
  Tests: `GridScreens.kt` (`gridPanelForTest`). Not tried on a device. **9.9 (the owner: no use on a phone):** the Look
  setting offers Grid on a TV only (`tvLayout`); a phone already on "grid" is moved to "classic" at start.
- **10.0, a big playlist opens quicker (the audit, `AUDIT_ANDROID.md` on the branch `audit/android`, Phase 4):** on the
  emulators with ~300,000 items (`[device] [huge] [owner] [lowram]`: SCALE 43, 2 GB) "tidy" took 8-13 s of every
  opening since 9.3 turned "merge duplicates" on by default: `Tidy.mergeKey` works a key out of every live channel's
  name (`normName`, `sameChannelKey`, bracket words: several patterns each). Now the name-and-group part of the key is
  remembered (`Tidy.keys`, by name + \u0001 + group) and kept in the same file as the cleaned names
  (`cacheDir/<id>.tidy`, `MEMO_VERSION` 2: older files are read as nothing and written anew); new ones are worked out
  on up to 4 cores (`spread`, shared with the names). The memo is loaded and saved when names are cleaned OR channels
  merged (`LibraryViewModel.show`). The opening's steps say "tidy names … ms, tidy merge … ms". Same results:
  `OpeningSpeedTest.keptMergeKeysAreTheSame`. **Workflow flags (from the audit):** `[owner]` = SCALE 43 (~300,000
  items, the owner's size), `[lowram]` = 2 GB emulators; results of `[smooth]` / `[huge]` runs go to
  `device-<form>-smooth` / `device-<form>-huge`.
- **10.1 (the audit's fix plan, items 1, 4, 5; the owner OK'd them):** an M3U line with a quote never closed keeps
  its name (`M3uParser.titleComma`, `M3uBrokenLinesTest`); nothing of the app goes to Google's backup or to a new
  phone set up from this one (`res/xml/data_extraction_rules.xml`, Android 12+; the owner: "a new phone starts
  empty"); `QUICKBOOT_POWERON` counts only in the first 10 minutes after the device started (other apps can send
  it); dead code removed (`resetToday`, `listIds`, `clearGuideFixes`, `ruleFor`, `toggleLockedGroup`,
  `renamePlaylist`, `focusInk`, `FontSpan`, `focusBackground`, `Settings.playerRotation`, unused parameters).
- **10.2 (the audit's plan items 2, 3, 6; the owner OK'd the pictures):** (1) a 320 dp phone's top bar: the picture
  and playlist name take only the room the buttons leave (`cornerFills` in `SidebarTopBar`, the name `weight(fill =
  false)` in `ProfileCorner`); the Look boxes' words 11 sp under 360 dp. (2) **A reminder switches to its channel**
  (TiviMate's "reminder that plays the channel"): `ProgramAlertCard(autoSwitch)` counts `SWITCH_SECONDS` (10) from the
  start, then `onWatch`; "Stay here" / Back stops it; reminders set by hand only (not alert words), not in Kids, not
  with several screens; `Settings.reminderSwitch` (on, syncs; Settings → Recordings & reminders → Reminders & alerts).
  With the app closed: a notification only, as before. (3) Settings files the first page reads are asked for in
  `FalakApp.onCreate` (`EARLY_PREFS`) so Android loads them before the page waits on them. The emulator check
  (`timing.sh` now logs BenchHot after each opening, labels without spaces: `am` splits them) showed the stalls after
  opening are ~90% drawing (emulators draw with the processor); the app's own work was < 5%. Tests: `TenTwoScreens.kt`.
  Recording to a USB drive or memory card already existed (Settings → Recordings); only a network drive doesn't.
- **10.3, one bar for every look (the owner: "the same bar when I change the look", glass, icons only, no names):**
  TV: `TopMenu` is the glass capsule in every look (Classic's flat box, its `MenuTool` squares and bars and
  `ClassicDateTime` are gone), the same icons and order (`BarTabs.lookOf` / `menuLookOf` answered "cinema" for every
  look, so Cinema's `defaultFor`, `cinemaMenu` and `cinemaTabs` are read; `classicMenu` / `classicTabs` are left
  unread), the time (`Clock`) on the right on every page (`side` 110 dp; Classic's date line was cut off), so
  Settings and Recordings no longer show their own clock under the menu (`shell != ShellMode.TOP`). Phones:
  `FloatingBar` / `BarTab` are the glass icons in every look (Classic's flat bar with names is gone), five tabs.
- **10.4, the phone bar across the width (the owner: "the bar allows 5 and sits in the middle"; fewer tabs = bigger
  tabs, no empty room):** `FloatingBar(fill = true)` (AppShell's `BottomBar` only; the add-on portal's bar as before):
  the capsule spans the width (16 dp margins), each `BarTab(wide = true)` takes `weight(1f)` and the page you're on
  is a lit pill across its share; icons 24 dp with five tabs or fewer, 22 dp with more. Up to seven tabs on a phone
  (`BarTabs.maxForWidth`: 48 dp a tab, 5 at 320 dp, 6 from 360 dp, 7 from 411 dp; `MOST`); the default stays five
  ("Arrange tab bar" adds more; its names shrink to fit seven). Top bar circles (phones, `glassTool`): 8 dp apart,
  the same between all of them (the folded search circle included), 40 dp each (`LocalMinimumInteractiveComponentSize`
  off there, Material's 48 dp had made them touch). Captions under posters whose name starts in Arabic (any
  right-to-left letter first, `startsRightToLeft`, Cards.kt) stand at the right edge. Tests: `PhoneBarScreens`,
  `PhoneSmallBarScreens`, `BarTabsTest`.
- **10.5 (the owner OK'd the proposals with pictures):** (1) What's new forgets entries after 48 h (`Notices.KEEP_MS`,
  `repo.dropOldNotices` at MainActivity.onResume and on each new entry; a notice's id is its time). (2) **Android's back
  swipe rewound films** (phones): the player's sideways-drag seek took the edge swipe, and ACTION_CANCEL committed it.
  Now a drag starting in the system-gesture insets (at least 24 dp each side, `startsOnBackEdge`) is no seek, and a
  cancelled touch drops it (`dropSeek`). (3) **The player's channel list** (`ChannelBrowser`) is on the LEFT (TV 360 dp,
  groups 220; phone 300/150), comes in from the left, the picture of several screens on its right (`layoutDual`); rows
  smaller (programme + a short bar on one line, "Next" only for the row under the remote and the one playing); it
  opens with the remote on the channel playing in the middle (tried up to ~1 s, never the first row when it is in
  the group); CH + / − (Page down / up) a page, held a line; digits jump to that line (1.2 s); a key hint under it
  (TV). (4) **Grid's Films and Series** (TV): `CONTINUE_GROUP` ("▶ Continue watching", this profile's unfinished films
  or episodes) and `RECENT_GROUP` ("✦ Recently added", `index.newMovies/newSeries`) first in the categories; the page
  opens on Continue watching when it has something; `GridTitleHead` (Grid.kt, `GRID_HEAD` 112 dp) shows the title
  under the remote (via `LocalSpotlight`) with year · genre · length · rating · time left and its story (after 0.4 s);
  posters `minCell` 100 dp (five a row). (5) **TV Settings**: `twoPane` is off; a TV opens on `HubTiles` (4 a row,
  `HubEntry` list shared with the phone's rows); a page fills the screen ("Settings › Page" + Back). `ChoiceBlock` on a
  TV = one line (name left, the picked value right: `LocalChoiceMode` SUMMARY makes `TagChip` only its name when
  picked and `ChipFlow` a Row) and OK opens `ChoicePanel` (a Dialog on the right; PANEL mode: one `ChoiceLine` each,
  ✓ on the picked one, which takes the remote; Left/Back closes; `oneAnswer` false keeps it open for several picks or
  steps). The old "Column + title + ChipFlow" settings became ChoiceBlocks (not Theme, Colour, Look). Phones unchanged.
  Test hook `choicePanelForTest`. (6) **TV Back**: `MenuFocus` (Cinema.kt): Back on a page whose Back would go Home
  (LibraryScreen) or ask to leave (MainActivity's root callback), and the remote's Menu key, first bring the remote up
  to the open section's icon in the top menu (only while the menu is shown and the remote isn't in it). (7) Less
  crowded: phones' top bar has no refresh circle (More → "Update playlist"); a phone's film page = Play/Resume + round
  `GlassButton`s (Start over, My list, Download: `DownloadActions(round)`), the series page = Play + round Follow / My
  list, the season's download at the end of the seasons' row; the TV guide's days and groups are one row.
  Tests: `NoticesTest`, `TvSettingsTilesScreens` (TenFiveScreens.kt). AppChanges entry "Easier Settings and channel
  list on the TV". Nothing of it tried on a device.
- **10.6, the TV menu with names (the owner saw A/B/C pictures, picked "B: a name under every icon", not "C" where
  only the focused one shows its name):** `MenuTool` (Cinema.kt) = the icon (22 dp) with its name under it (11 sp),
  58 dp tall, a rounded box lit under the remote, a short orange line under the open section's name (was a dot);
  each button's width = what the screen leaves for that many (`LocalMenuItemWidth`, 56–76 dp); the divider 34 dp;
  `TOP_MENU_HEIGHT` = 72 dp + `TV_SAFE_TOP` (was 56). This replaces 8.55's "no names" for the TV menu.
- **10.7 (the owner OK'd points 2-7 with pictures):** (1) **Rotation follows the phone:** `Settings.turnWithPhone` and its
  row are gone; MainActivity uses `SCREEN_ORIENTATION_FULL_USER` on phones and tablets (as the player), UNSPECIFIED on
  TVs. (2) **A phone on its side has the same buttons as upright:** `PhoneRail` (Shell.kt; tablets keep `ShellRail`) =
  the profile's picture, then the bar's own tabs in their order (`rememberPhoneTabs`, shared with `BottomBar`; how many
  by the phone's narrow side, `barTabsRoom`); the top bar is the folded one with the circles (`phoneSide` in
  SidebarFrame). (3) **Classic Live TV on a phone's side:** `ClassicGroupsPage` wide = the picture left (no taller than
  its room), groups right; it filled the page before and nothing scrolled. (4) **Player buttons:**
  `data/PlayerButtons.kt`, `Settings.playerButtonsOff` (only the ones turned off; `DEVICE_SETTINGS`), Settings → Player →
  Player buttons (`SettingsPage.PLAYER_BUTTONS`). In the player each button sits in a holder (`addChosen`,
  `buttonHolders`), gone when turned off (`applyButtonChoice`, at build and onStart); the button's own showing/hiding is
  untouched. Pause always shows. A new player button: add it to `PlayerButtons`, `buttonKey` and `playerButtonIcon`.
  Not done: their order. (5) **`PlayerDrawer`** is always at the right, top to bottom, one width (TV 372 dp, phones
  340), nearly solid; under the heading what plays · the choice in use; a key hint (TV), ✕ (phones); the row under the
  remote is light. (Since 8.71 it opened with no row lit: `scroller.requestChildFocus(row, …)` for a row that isn't the
  scroller's own child makes Android drop the focus. Found by the TV emulator, whose walk now opens the panel.) (6) **A phone's Settings:** `ChoiceBlock` is one line on phones too, its choices in `ChoiceSheet`
  (from the bottom; tap beside, Back or pull down closes); Theme, Colour and Look = `PictureChoice` (one line on phones,
  as before on TVs); `value` = what the line says when several can be picked; "More" at the end of the short line; the
  search box (`SettingsSearch.kt`: names + English and Arabic words; opens the page and lights the row: key `"row:" +
  name`, `LocalSettingFinder`). **A new setting must be added to `SettingsSearch.ALL`** (SettingsSearchTest fails
  otherwise). Tests: `TenSevenScreens.kt` (`swipeUp()` in ScreenshotBase draws a finger up the page).
- **10.8, one Stremio (the owner: a subtitle add-on was refused; "from outside they are all under one name, Stremio",
  the helpers merged into it; one look "like Nuvio" for all of them):** one line "Stremio" with the playlists (Playlists page: pencil =
  its Add-ons page; the quick switcher, there with one playlist too: `switchable`; Settings), no add-on on its own anywhere. Add-ons that add themes to Stremio
  can't run here (they restyle its web page), and he was told so. **What an add-on does** = `Addons.jobs` (LISTS,
  SOURCES, SUBTITLES, DETAILS); `AddonsModel.check` takes any with a job. `Settings.addonsOff` (links switched off, still
  in `addons`), `Settings.addonsOn` = the ones in use; everything reads `addonsOn`. Add-ons he already had need no
  moving: the same `Settings.addons`. **Pages** (`ui/Stremio.kt`; the title's page, sources and add window in
  `AddonsUi.kt`): `StremioHome` (a large title over the rows; on a TV the card the remote is on, `m.spot`, on phones
  the first titles in turn, `m.heroAt`), `StremioSearch`, `StremioAddons` (the one place to add, switch off, remove),
  `AddonDetails` on `TitleStage` / `TitleHead` (sources with a chip per add-on, the subtitle languages, episodes with
  pictures). The look is `StremioTheme` (`StremioPalette`, Theme.kt): always dark, whatever the app's look and
  theme. It is our own design: nothing of Nuvio's or Stremio's (pictures, logos, code) is in the app. **Sources** come
  in as each add-on answers (`AddonClient.streams(onPart)`); one-tap Play waits for the rest `SLOW_ADDON_MS` at most.
  **Subtitles:** a language picked on the page (`m.subLang`) → `repo.addonSubPick` → the player puts that file on at
  `STATE_READY` (`takeChosenAddonSubtitle`); none picked = the player's list, as before. **Coming back** to Home puts
  the remote on the card it left (`m.lastCard` / `returnFocus`); pages and rows keep their place (`pageState`,
  `rowState`). Tests: `AddonsTest`, `StremioModelTest` (made-up add-ons), `StremioRemoteTest` (the remote on Home),
  `AddonScreens`; on emulators `[device] [stremio]` = `tools/device/stremio.sh` with the made-up add-ons of `server.py`
  (`/addon/lists|links|slow|subs/manifest.json`; `BenchSeedActivity --es addons "link link"`). Not tried: the real
  OpenSubtitles, Torrentio or Cinemeta (not reachable from the sandbox), a real phone or TV.
- CI: `[only A B C]` in a commit's first line runs several test patterns (separated by spaces). A run started by hand on
  a branch reads its last commit's line too, so a full run needs a commit without `[only …]`.
- **Top 10 = the best of what is new (8.22; the owner: "based on recent movies, not all time high", his row never
  changed), `data/Trending.kt`:** rating × 0.5^(days since added / 30), nothing older than 120 days; a film whose
  name carries a year before last year is out; a day that stamped 15% of the library (200+) is no date; without a
  date the year in the name decides. The provider's "Trending/Popular/Top N" groups came first until then, in the
  provider's order (the same every day): now their titles count ×1.25 and the groups only fill a short row.
- **The loading page in the player (8.22):** `buildLoadingView` (PlayerActivity): the channel's logo and name and
  three dots in `playerView.overlayFrameLayout` (over the picture of both engines, under the controls), shown by
  `playCurrent`, hidden at `STATE_READY` / the first frame / the last failure. The dots move with a handler tick
  (no endless animator: screen tests).
- **Torrents (8.16), GitHub version only, `torrent/`:** the owner asked for it (Torrentio and the like must play;
  he will make the repo private later; before that the rule was "no torrent engine"). libtorrent4j 2.1.0-39 (MIT):
  `githubImplementation` + android-arm/arm64 natives, `playCompileOnly`, tests use the `-linux` native.
  `BuildConfig.TORRENTS` (`Torrents.available`; tests: `availableForTest`). `TorrentSource` (hash, fileIdx, trackers,
  file name; from an add-on's `infoHash`/`sources` or a magnet) → `TorrentEngine` (no Android in it: magnet →
  metadata → `pickFile`; polling, no alert listeners) → `TorrentFile` (`GrowingFile`) → `TorrentServer` (127.0.0.1,
  random port + token, Range requests wait for pieces, drops the connection rather than ending short) → the player
  opens `http://127.0.0.1:…/video.mkv` like any film. **A stream, not a download (8.17; the owner: "like Stremio",
  8.16 refused films bigger than the free space and didn't start on his phone):** every piece is priority 0 except
  a stretch ahead of the player (192 MB, `want()` moves it; first pieces get deadlines) and the last two pieces;
  at most `maxBytes` kept (free space − 300 MB, 6 GB at most): when that is used up and the player needs more,
  `restart()` re-adds the torrent in a new folder (`g<generation>`, old one deleted, peers passed on) and carries
  on from there; the server re-opens the file when `generation` changes. `close_redundant_connections` is off (or
  the seeds are dropped whenever the stretch is complete). Starts once the first piece (≥2 MB) is here, the end is
  waited for 6 s at most. Files in `filesDir/torrents` (not the shared storage), deleted on stop, on leaving the
  film or the Add-ons page, and at app start. `Torrents` (object) = one at a time: `prepare` / `state` / `stop`;
  `state` keeps counting while it plays (people found/connected, speed, kept, what the player took): shown in
  `TorrentWindow` and in a line on the film's page (`TorrentNow`) so the owner can say where a film is stuck.
  Still not seen working on a real device. UI: torrent rows in `linkItems`. Upload capped at 96 kB/s. Tests:
  `TorrentServerTest` (runs anywhere), `TorrentEngineTest` (two engines on the CI machine, real transfer, also
  through a 3 MB room with restarts, and a small file).
  Local type-check without the SDK: compile `torrent/*.kt` (not Torrents.kt) with Gradle's Kotlin compiler against
  the library's Java sources (clone aldenml/libtorrent4j); Maven Central is not reachable from the sandbox.
  **What the library does (all met in 8.17; its C++ is arvidn/libtorrent at the commit of libtorrent4j's
  `swig/deps/libtorrent`):** (1) `prioritizeFiles` takes effect later (after its disk thread answers) and then puts
  every piece of the file back on the list: `begin()` waits for it (download held at 1 B/s) before giving the piece
  list; a restart adds the torrent with file and piece priorities inside `add_torrent_params` (pieces win).
  (2) `handle.torrentFile()` is borrowed and dies with the torrent: keep a copy (`torrent_info(it.swig())`).
  (3) Memory-mapped disk I/O (its default on 64-bit) and its torrent maker (`TorrentBuilder`) install their own
  SIGSEGV/SIGBUS handler for the whole process; a JVM then dies now and then (exit 139, no hs_err, `si_code` −6):
  sessions start with `TorrentEngine.plainDisk` (posix I/O) and the test writes its .torrent by hand.
  (4) A piece is checked against the torrent's SHA-1 in the file before the player gets it (`inFile`); a piece
  shared with a neighbouring file waits 1.5 s instead. (5) Public trackers are added to every link
  (`PUBLIC_TRACKERS`) and passed on at a restart. (6) The Android natives are built for API 28: Android 7–8.1 may
  fail to load them (shown as "This device can't play torrent links").
  CI helpers: `[only app.falak.player.torrent.*]` in a commit's first line runs just those tests (2 min, the engine
  test six times over); a native crash leaves `crash-gdb.txt` on the screenshots branch. The same steps can be
  tried on the sandbox with `pip download libtorrent` (the same core, Python).
- **Recording & pause live (8.7), `record/`:** `Capture` = one provider connection (plain TS or HLS, AES-128,
  fMP4) feeding a disk `Ring` (cacheDir/timeshift, marks = time→offset at key frames) and recording `Sink`s.
  `Captures` shares one capture per URL between the player and recordings. `LocalStream` serves the ring on
  127.0.0.1 (random token, chunked: a failed capture drops the connection, never "ends"). The player plays
  live through it when `liveBuffer == "on"`; any error → `noShift` and the channel plays directly.
  `RecordCenter` (recordings.json, device-only, not synced) + `RecordingService` (dataSync FGS, wake lock) +
  `RecordReceiver` (exact alarm; boot/update re-plan). Exact alarms: github flavor `USE_EXACT_ALARM`, play asks
  for `SCHEDULE_EXACT_ALARM`. Series rules plan from the guide when it loads (`planRules`).
- **Channel edits:** `AppState.channelEdits` (sync part `edits`), applied in `LibraryIndex.build` after Tidy;
  `Channel.edited` keeps the guide key. Home rows: `HomeRows`; remote button jobs: `KeyActions`
  (`MEDIA_RECORD` = Record by default); "Open when the TV starts": `StartWithTv` (needs the overlay permission).
- **Media3 is 1.11.1** (all `androidx.media3` artifacts share one version) with the Jellyfin ffmpeg decoder `1.9.0+1`,
  Jellyfin's newest (no 1.10/1.11 build as of Dec 2026). 1.11.1 still has every class, constructor and method that
  decoder calls (compared at the 1.9.0 and 1.11.1 tags), and `DefaultRenderersFactory` still loads it by the same
  constructor. When Jellyfin publishes a build matching Media3, move to it. Media3 needs minSdk 23 since 1.9.
  Subtitles: legacy text decoding is turned on in the renderers factory; HLS uses
  `experimentalParseSubtitlesDuringExtraction(true)`; MKV `S_TEXT/SSA`/`S_TEXT/ASCII` are renamed on read
  (Media3 reads `S_TEXT/SSA` itself since 1.8, `S_TEXT/ASCII` still not, as of 1.11.1).

- **9.0 (the owner picked "security gaps" and "small cleanups" from a review):**
  - **Linking is sealed from the first message:** `sync/Pairing.kt` = SPAKE2 (RFC 9382) on P-256 from the 6-digit code
    (`PairingTest` checks the curve against the JDK's). App to app: `POST /api/pair` (no code sent) then every request
    `POST /api/sealed` (AES-GCM, numbered, `X-Session`/`X-N`; ops link / get / send). Someone on the Wi-Fi who sees
    it learns nothing, and changing it costs them one code guess (after 20 wrong codes a new code is needed, as before). `/api/info` has
    `pairing` (2): a phone that finds 0 names the older device ("Update The Player there"); the old plain
    `/api/link` and `/api/bundle` answer 426 with `SyncServer.OLD_APP`. The browser page (SyncPage) stays plain
    http with the code (`X-Page: 1`): a page served over plain http can't be protected from someone who rewrites it.
    AutoSync (already sealed with the link key) is unchanged.
  - **Backup password:** `Backup.make(…, password)` → file v 2 with `lock` (PBKDF2-SHA256 200,000 rounds, written by
    hand as Android's needs API 26; AES-256-GCM). `Backup.outside` reads the header, `Backup.read(text, password)`
    opens it. Unlocked files (v 1) and Your devices' older JSON restore as before (`ui/BackupUi.kt`, shared by
    Settings and Your devices). 8.x reads a v 2 file as "made by a newer version".
  - **Update key check fails closed:** `data/UpdateKey.verdict`; a file whose key can't be read is deleted and
    refused (`Updater.CantCheck`), not left to the installer.
  - **Caught errors in the last steps:** `data/Caught.note(where, e)` (once a minute per kind, 6 a minute in all,
    addresses scrubbed) → `FreezeWatch.note`, so crash and problem reports show them. Used at the places where an
    error used to vanish (saving state, caches, guides, linked devices, recording start, updates, backup). Not
    added in the player's files yet.
  - **6 hours of background recording (Android 15+):** `record/BackgroundLimit` + `RecordCenter.overDailyLimit`;
    RecordingsUi's toasts add `BackgroundLimit.NOTE` when the planned recordings go over in some 24 hours.
    The player's own Record button says it too since 9.1 (`BackgroundLimit.withNote` in `startRecording`).

- **The player's files (9.1, split from one 7,700-line PlayerActivity.kt; the owner asked, from a review):** the
  code was moved, not rewritten. `PlayerActivity.kt` keeps the fields (all of them), the companion, lifecycle
  overrides (onCreate, onStop…), `dispatchKeyEvent` and `dualKey` (they call `super.dispatchKeyEvent`), the engines
  `createExo`/`createVlc` with the inner `ZapPlayer`, member extensions (`TextView.setColorFilterTint`), and the test
  hooks (`preview*`, `…ForTest`: screen tests call them on the activity without imports). Everything else is
  `internal fun PlayerActivity.x()` in: `PlayerPlayback` (engine choice, session, `playCurrent`, zap, progress),
  `PlayerControls` (bottom row, top bar, seeking, levels, speed, menu, favorites, remote key jobs), `PlayerPausePage`,
  `PlayerOverlays` (banner, loading page, messages), `PlayerChannels` (channel list in the player, typed numbers,
  previous channel, backup link), `PlayerTracks` (audio/subtitle tracks, online and add-on subtitles, timing, style,
  remembered tracks), `PlayerAutoCaptions`, `PlayerEpisodes` (skips, Up next, learned intros/credits),
  `PlayerRecording` (pause live, start over, Record), `PlayerMultiView` (2–4 screens), `PlayerCast`,
  `PlayerTimers` (kids time, still watching, sleep, prayer, ambient), `PlayerHandoff` (hop, hand to a device),
  `PlayerHealth` (internet, no picture, frozen, stalls, account refusal, service log), `PlayerExtras` (PiP, lock,
  sound timing, stream info, Home, Listen mode, alerts). (`PlayerDrawer`, `PlayerMenu`, `PlayerRestore` were
  already separate.) Rules for these files: each function carries `@androidx.annotation.OptIn(markerClass =
  [UnstableApi::class])` (the class's own opt-in doesn't reach them, and lint would stop the release); a field they
  use is `internal`, not `private`; `::view.isInitialized` only works inside the class, so they read `viewReady`
  (getters next to the companion); `this@PlayerActivity` is `this@<function name>` there; companion constants are
  imported (`import app.falak.player.ui.PlayerActivity.Companion.X`). A lint baseline entry names its file: when
  code moves, its entry has to move with it or lint counts it as new.

- **10.9, the app remembers your place (the owner: "it doesn't remember what I had open and doesn't go back to it on Back:
  in Settings, after watching a channel, anywhere").** `ui/Places.kt`. (1) **One trail of pages.** Every page opened
  over another goes on `vm`'s trail (`Place`: screen, title or person, settings page, section, group; `MAX_TRAIL` 30);
  `vm.screen = X` pushes, `vm.back()` is the one Back (pages must not say where Back goes: no `returnTo`, no
  "came from More" flag). `STACKED_SCREENS` (film, series, person, settings) may be on it several times; any other
  page already on the trail is gone back to, not opened twice. The lists are the bottom (`LISTS_UID`), except a list opened from a page or a
  row (`openListOver`: Favorites from More, "See all" of Home), which has its own way back. The menu, rail and
  bottom bar use `vm.openFromMenu` (the trail starts again from the lists). TV menu: the remote opens sections on
  its way along it, so `menuFocused(true)` keeps where it left from and Settings goes back there. (2) **What a page looked like.** `MainActivity`
  holds a `SaveableStateHolder` entry per page of the trail (`rememberSaveable` survives while another page is
  over it); the trail drops it with the page. Lists' scroll is in `ScrollPlaces` by key (`vm.listState(key)` /
  `gridState(key)`; `listKey(section, group)`), never in the page: a new list needs a key of its own. Data that a page
  reads again when it comes back starts from `keptState`, or the list is empty for a frame and the scroll is lost. TV:
  the card the remote was on is noted by `LocalCardSeen` (`noteCard`) and focused again (`LocalReturnFocus`). Going up
  to the menu passes over the cards above: the place is the last card it *stayed* on (`REST_MS`, `rested`, `resume`), with
  the scroll it had; on the way itself (the last key was Up, in Grid Left) a card needs `REST_ON_WAY_MS`. Notes from a page going away don't count (`listsPage`): it can get the remote for a moment.
  (3) **Sections.** `openSection(s)`: another section = as it was left; the open one again = its front page, then the
  top. `openGroup` = that group from its top. (4) **After the player** the list it was started from stays (Favorites,
  Recent, search included) and goes to the channel last watched. (5) **Closed by Android:** `onSaveInstanceState`
  writes `SavedPlaces` (names and numbers, never an address); used if younger than `FRESH_MS` (30 min) and the same
  playlist and profile, else the app starts as usual. `forgetPlaces()` on another playlist or profile. Tests: `PlacesScreens`.

- **11.0 (the owner's Formuler Z11 Pro MAX, Android 11, Hi3798CV200: a crash 6-8 s after going from a 4K channel to a
  1080p one, and one group of channels full of green lines, only with "Pause & rewind live TV" on):** (1) **The crash:** the reports
  pointed at a different place each time (SIGILL in the jit cache with 0xEB bytes, SIGABRT "Invalid monitor state"): the
  process's memory written over, most likely by the decoder ExoPlayer keeps from one channel to the next (inferred, not
  proven). `player/FreshDecoder.kt` (from `ExoBuild.buildVideoRenderers`, only where `PlayableVideo.hisilicon`): a new
  decoder when the picture's size changes and for every new 4K stream, and 250 ms after a 4K decoder closed. Same-size
  channels up to 1080p and every other device: as before. (2) **Green lines** (also inferred): `Hls.pick` took the heaviest
  version without asking the device; it now takes the best one the device can show (`PlayableVideo.canPlay`: Media3's
  `isFormatSupported`, and for HiSilicon no H.264 above 1080p over 30 pictures a second) and no bigger than the screen; one
  version = taken as it is. And `record/TsCounters.kt` numbers the packets of the HLS parts on from one to the next:
  ExoPlayer checks those numbers in one long stream (MODE_SINGLE_PMT) but not in HLS. Recordings go the same way.
  (3) The steps of a report and Stream info say the picture's size, kind (profile, 10-bit), rate and decoder, and which
  quality the buffer took of which ("quality: …"); a native crash's title no longer blames the video engine.
  `[device] [zap]` = `tools/device/zap.sh`: 14 channel changes between two sizes (the bench build plays as a HiSilicon box on
  the Android 11 TV emulator) and an HLS channel with two qualities and wrongly numbered packets (`server.py`, every 25th
  channel); steps are in the log as FalakStep. His provider refuses streams to the CI machines (HTTP 511): don't try
  again from there. Not tried on his box.

- **11.1 (the owner: check fonts, colours and design in every page and look; writing never over anything; smooth with very
  many channels and on weak devices):** found with 828 pictures (45 combinations: phone, small phone, phone on its side,
  tablet, TV, large text, light, the three looks, the player) with long and Arabic names, on the branch `ui-audit`
  (`AuditBase`/`AuditScreens`; every picture has a list of its texts; `[audit]`), never merged.
  - `ui/Words.kt`: **the app's own `Text`** (same name and arguments as Material's; `ui` files don't import Material's, except
    `SettingsLinks`, which needs an AnnotatedString). A long Arabic name cut with "…" was drawn at the wrong place (Compose
    shifts an ellipsized right-to-left line whose cut letter got wider): it is cut a little shorter until it fits, its dots
    kept on the left by a mark after them (`ArabicNamesTest`: every width settles in two tries at most). One line of Arabic takes the line height asked for (the device's font is taller), so rows with Arabic names line up.
    `Dp.withText()`: heights that hold writing grow with the device's text size; `sp.atMost()`: writing with no room to grow.
  - One look for the same thing: `thinProgress` (every "how far" line: accent, never amber; amber = ratings and quality),
    `OnSignal` for every word on the accent,
    `tint()` instead of white tints (gone by day), `OnBlack`/`AmberOnBlack` on black badges. Nothing under 11 sp but the
    bell's count (10).
  - Phones on their side: the picture on the left of the channels (it filled the screen). Narrow phones: a page's name keeps
    its room (`SectionHead` wraps), the search box takes the name's room.
  - Classic's Home makes only the lines in view (150 favourites were all made each time).
  - `barShade`: under the bar along the top, the page's own colour over the picture (by day the menu's dark names were on dark posters).
  - TV: every page starts at the same left edge (`pageMargin()`, 48 dp; Prayer times, Profiles, Phone remote, Your devices and
    Recordings each had their own). With large text the pictures keep their size (`PEEK_HEIGHT`, `HOME_HEAD`), the words get the room.

- **11.2 (the owner, after 11.1: "the broken blue dashes" in the guide; "do the Play button as you suggest"):**
  - `nowLine` (was 11.1's `nowMark`, short pieces at each row's foot, which looked like a fault): one line down the page, drawn
    before the programmes (it shows through the one on now), half see-through, so the names are written over it.
  - **One main button in every look: `PaperButton`, a white pill (dark by day)**, for Play / Watch / Resume and every other main
    action (it was glass in Cinema, square and in the accent in Classic, square on a title's page); `StremioButton` is the same.
    Beside it `GhostButton`/`OutlinePill`, the same pill outlined. The round glass icon buttons are unchanged. Under a remote the
    white one gets a ring in the accent colour outside it (`MainButtonTest` draws them).
  - The guide on a phone gives a channel's name three lines ("UK: SKY SPORT …" was the same on ten rows). Squeezed logos there come
    squeezed from the provider: the app always fits a logo whole.

- **11.3 (the owner: "a last review of every line; check every function; whatever comes in several versions must match, some
  looks lack features"):** the whole app read again, some 150 faults fixed. What a later change must keep:
  - **Every look has every feature.** One source for Continue watching in all looks (`unfinished()` in HomeScreen.kt), one for Home's
    rows (`rememberHomeData` + `homeRows`: Classic's Home draws them under its own first screen, which stays as it was). What Cinema
    has as rows, Classic and Grid have as the app's own groups (`OWN_GROUPS` in Sidebar.kt: Recently watched, Sports today, Films on
    now, Often on at this time; for films Top 10, Popular now, Because you watched, Collections). Grid's side menu comes from the same list as the menu
    along the top (`TvMenu.gridItems`), scrolls, and has "Profiles" ("Who's watching?"); Left at the edge, Back and the Menu key open it on every
    page of Grid (`MenuFocus.menuKey`). A new feature goes in all of them.
  - **Locked, hidden and adult groups**: rows, badges and lists of the app's own go through `excluded` (`rememberExcluded`), and through
    `ADULT_GROUP` where it is a row nobody asked for. Downloads and recordings too (`OfflineItem.shut`, `recordingLocked`), the service
    report, What's new and the TV's own Home rows. Kids has no actors' pages. A profile change locks again.
  - **What failed never costs what was saved**: a guide (`nothingCame`, `keepSavedGuide`, `GuideCut`), films or series a provider didn't
    send (`KeepMissed`), a web page instead of an M3U (`M3uParser.isPage`). A guide picked by hand always wins.
  - A download is known by its playlist and number (`OfflineItem.find`), a reminder by its playlist, channel and time (`isFor`), a
    Continue watching link goes through `Repository.watchUrl` (a MAC portal's changes with each run).
  - Player: `onScreen` (nothing starts otherwise), `pausedAway`, `playlistHere`/`seriesHere` + `PlayedItem.save` (whose progress it is),
    `castSent`/`castPlace` (what the Chromecast has and how far), `liveEnded` (a live stream the provider closed is opened again, 3 times
    in 3 minutes), `StreamEnd` + `VlcPlayer.lastMs` (VLC says "end" for a cut too), `SoundFocus` (VLC gives way to calls).
  - VLC's own Zoom divides by the picture's size, 0x0 on live TS drawn by GL (deinterlacing, software decoding): `VlcPlayer.shapeAgain`
    shows the whole picture until the size is known. A wide card's growth is capped at 8 dp (`cardFocus`): more is cut at its row's edge.
    The guide's quarter-hour cells have their name (`GuideScreen`, less padding under 74 dp).
  - Recordings: one that can't start is tried until its end (`waits`), a drive that is out is "Drive not connected", planned ones take
    the channel's address again as the guide loads (`RecordRules.refreshed`, `moveWithGuide`).
  - Alarms for reminders, Suhoor and the subscription go through `wakeAt` and are set again after a restart (`remindersAfterRestart`).
    `ExitReasons.withLog` reads a crash's log off the main thread. Prayer times: a city to choose where the time zone has several
    (`Settings.prayerCity`), Umm al-Qura's Isha two hours after Maghrib in Ramadan, Fajr and Isha bounded above 48 degrees.
  - **Android 9, 10 and early 13 refused the app's own updates from 9.0 to 11.2** (`Updater.keyOf` asked for the new key only): those
    devices need one install by hand from the release page; from 11.3 on they update themselves.
  - Not done, the owner's to decide: which profile list wins when linking (the newest does), hidden group names shared by channels and
    films, `tvg-shift`, the phone's own Play while casting. `DayScreens` draws the light theme's badges in every look.

- **11.4 (the owner asked how beautiful and how easy the app is, got 12 proposals and a list of small ones with pictures, and
  said "do all of them, the small ones too"):**
  - **`focusOutline` on something squeezed under 2 dp** (a TV's Add window as the keyboard comes up) stopped the app with "Width and
    height must be greater than or equal to zero" (from 11.2, found by a walk on an emulator): it isn't drawn there now
    (`FocusOutlineTest`). Any `inset` needs the same check.
  - **A TV's keyboard has no Next/Done of ours:** with `ImeAction.Next` the emulator's TV keyboard stopped listening to the remote.
  - **A crash on every new install since 10.9:** the first page had the lists' own number (`LISTS_UID`), so the first playlist's
    lists came up under the same key as the page still sliding away ("Key 0 was used multiple times"). `placeUid` starts at 1
    (`FirstPlaylistScreens`). Compose hands such a failure to the thread's handler, which Robolectric only writes down: since 11.4
    `ScreenshotBase.watched` fails the test for it.
  - **First run.** A TV adds from the phone: `AddFromPhonePage` (AddFromPhone.kt) serves the same page as Your devices → Start
    sharing (`PhoneAdd`: its QR code, address and 6-digit code), closed when the page is left, a minute after something came; what
    is sent opens by itself (`openArrived`). "Type it with the remote" opens the window phones have, in a provider's own words
    ("Username & password" first, "A link", "A file", "A MAC address", "An add-on"), the rest under "More options". A whole
    `get.php` link typed as the server is taken as a link. The welcome page on a TV is in two halves; the guide is three cards
    (`Guide.tour`); Android's question about notifications comes with the first reminder, never at the start.
  - **Colour.** The accent is for what is live, recording or new, the "now" line, switches, the small words over a title, and
    the one progress line at the top of a page; in the lists progress is quiet (`Along`, `thinProgress`'s default). "This is the one picked" has one form: lit glass with a
    bright edge (`pickedChip`, `pickedLine`, `TagChip`); no Material `FilterChip` any more. By day every accent, the faint grey and
    the amber read at 4.5:1 or more on cards too. Corners: 4, 8, 12, 16 dp or a pill, nothing else.
  - **TV.** `Text` (Words.kt) draws 10 to 13 sp one size larger. A category picked: the remote on its first film, series or channel
    (`openGroup(…, toFirst)`, `firstOf`). Cinema's Live TV: a shorter panel (`LIVE_PANEL`) with the channel's picture beside it
    (`CornerPicture`: plays after a moment, by the Live preview setting; not again after it was opened full screen). Classic's Live
    TV: `CLASSIC_HEAD` 138 dp, five channels in view. Classic's Home: no empty boxes, the rows come up instead. Grid's films and
    series: the title's picture behind (`GridArt`), four posters in a row. A series' page: the episodes before the cast and versions.
  - A reminder never leaves a film, an episode, a recording or a replay by itself (`PlayerActivity.onLive`): it only asks.
  - Clean channel names are on unless switched off (whoever never touched the setting gets them).
  - The guide breaks no word in two in a narrow cell (`cellTitle`); line icons, no emoji, on buttons (`TagChip(icon = …)`).

- **11.5 (the owner picked "a picture size for each channel" of a list, and a failed test holding the release back, see
  Release flow):** `player/PictureSizes.kt` (SharedPreferences "picture_sizes", this device's, 1,000 most recent): Fit / Fill /
  Zoom picked in the player (panel, pinch, the remote's Menu key) is kept under `sizeKey` (a channel, its replays with it; a film;
  a series with all its episodes), not in `Settings.aspect` as before (one zoom changed every channel). `Settings.aspect`
  (Settings → Player → Picture size) is the usual size, for whatever has none of its own; a size equal to it is not kept.
  `playCurrent` → `takeOwnAspect`. The panel's last row "Use … for everything" (`aspectForAll`) makes the size the usual one and
  forgets the others. Tests: `PictureSizesTest`, `ElevenFiveScreens.kt`; the phone walk zooms a channel, goes on and back.
  (On the phone emulator a 360p channel after a 720p one stands in a corner of the old picture: 11.4 does it too, without any
  zoom; the emulator's decoder kept from one to the next, not seen on a real device.)
  Offered with it and not wanted: Arabic menus, automatic backups, a warning for recordings at the same time, new episodes
  downloaded by themselves, 11.3's "Not done" list.

- **11.6 (the owner asked for a full check of what is missing, faults, design and dead code, and said "do them all" to the nine
  things found):**
  - **Downloads follow their playlist's login** (`OfflineItem.addressNow`, asked at each `fetch`; `inList` for an M3U's new
    links as its list loads; `OfflineCenter.loginChanged` tries what was refused again). A part file whose whole size isn't the one
    known before is started over, never carried on.
  - **New episodes** (`NewEpisodes.kt`): one look for the app (open) and `NewEpisodesWorker` (once a day, closed; phones and tablets;
    only while a series is followed and "Tell me what's new" is on; nothing is downloaded). Following a series asks for
    notifications as a first reminder does. One notification per series.
  - **No window of Android's in the player**: `openDrawer(note = …, gone = …)` holds questions and figures too (Record, Back in…,
    Cast, Stream info, Sound timing, auto captions, "Still watching?", subtitles found). `ElevenSixScreens` checks that none opens.
  - `ProgressLine` for every "how far" line (Material's has a gap and a dot at its end); `LockMark` / `TagChip(icon)` instead of
    🔒. `AppDates` for every time and date: English on a device in another language, never `getTimeFormat` or
    `Locale.getDefault()` in a format.
  - One bar and one menu: `BarTabs.DEFAULT`, `TvMenu.DEFAULT`; `classicTabs`, `classicMenu` and the "look" in them are gone.

- **11.7 (the owner's TV photos: two programmes written over each other; and "always choose the subtitles and language I
  picked"):** (1) `data/GuideOverlaps.kt`: a guide that lists a channel twice (two feeds under one name) comes apart into
  its runs; the fullest is the channel's, the others only fill what it says nothing about; end times that are simply too
  late are cut at the next start. Every way a guide comes in goes through it (`Epg.parse`, `ShortEpg.parse`, `Portal.guide`,
  `Store.readGuide`): keep it so for a new one, drawing and now/next count on one programme at a time. (2) Subtitles and
  audio picked were already remembered per channel, film and series (`TrackMemory`). New: `Settings.sameTracksLive` /
  `sameTracksVod` (this device's, on: the owner wants it so from the start): the last pick on any channel / any film or series is used on all of them
  (`ALL_LIVE` / `ALL_VOD`, always kept; `wantedTracks`, `TrackMatch.pickForAll`: never another language, but tracks that don't
  name theirs are taken). Switch in the player's Subtitles and Audio panels and in Settings → Sound & subtitles. Auto
  captions stay a channel's own; what the app remembers by itself passes `byHand = false`.
  Before any pick: the device's language (`subtitleLang` "" now, `audioLang` "" already). `Settings.subtitleShow` →
  `subtitleMode`: "needed" (the start; `TrackMatch.needed`: subtitles in that language when the sound isn't in it; untagged
  sound counts as English, closed captions as the sound's own words), "always" (the old `subtitlesOn` switch turned on; whoever
  had it keeps it), "off". A pick for all rules over "needed" (`pickRules`).

  (3) **The app is open once** (the owner: came back from the background, something else was open, Back led to what he had left).
  Reproduced on both emulators: an opening from outside (the TV's home row, a notification) put a second MainActivity over the
  player. `MainActivity.stepAside()`: a copy with another MainActivity at its task's root finishes; what it was asked for
  (`ASKED_FOR` extras) goes to the first one with CLEAR_TOP|SINGLE_TOP, nothing asked for = what was open shows. **A new extra that
  opens the app goes in `ASKED_FOR`.** Exit = `finishAffinity()`. `[device] [back]` = `tools/device/comeback.sh`; walk.sh's
  `reopened` checks it too. (Coming back by the icon alone was right on the emulators before too.)
  (4) **Sports is a page** (`Screen.SPORTS`, `ui/SportsScreen.kt`; the owner picked shape "A" from pictures; the window and
  `sportsAsked` are gone): matches until tomorrow's end at the left (Live now / Later today / Tomorrow, chips by sport and "My
  teams"), the one the remote is on at the right: `CornerPicture`, Watch, From the start, Record, Add a match (`repo.playBeside` →
  the player's `takeBeside` opens it as a second screen), every channel showing it. Phones upright: the match picked large
  (`MatchCardLarge`), a second tap plays, as in Live TV's lists. "My teams" = the alert words. `data/MatchWords.kt` reads teams,
  competition and sport from the guide's line (the sport is written only when said, "A v B" alone counts as football);
  `Sports.find` joins a match's channels (starts within 40 min of the first one's), those showing it now first, then the clearest
  (`clearness`); names once read are kept (`matchName`: patterns are slow on a TV box, MatchWords uses plain words), `again` = a repeat. In every
  look's default TV menu after Live TV; phones: More, or a tab. No scores (a guide has none; a paid service would be needed), no
  club badges. **The emulator scripts count the menu's buttons**: a new one in the default menu moves them (walk/smooth/timing.sh).

- **11.8 (the owner: "the last few channels at the bottom while I watch, press one and it opens", as TiviMate has; he picked
  shape "A" of the pictures, the row alone over a clear picture), TV only:** `ui/PlayerLastChannels.kt`
  (`LastChannelsRow`, views; `openLastChannels`, `pickLastChannel`), `data/LastChannels.kt` (which channels, ten at most, and the
  list ▲ ▼ go on in; `LastChannelsTest`). ▶ on a live channel opens it in every look, starting on the channel before this one (▶ OK =
  back to it); ▲ = the controls, Back / ▼ closes, 8 s without a key too; any other key closes it
  and does its job; no other channel yet = the controls, as before. **It must cost nothing while closed** (the owner): made at the
  first ▶, emptied on closing, no playing pictures, nothing asked of the provider, never Android's focus. A channel reached with the
  channel keys counts as watched after 10 s of playing (`noteRecent`; TV only; before, it never did). Tests: `LastChannelsScreens`.

- **11.9 (the owner: "why isn't every look the same: OK opens the player, Right the last channels"; and "Back from a live
  channel must not mix channels, or Home's channel with the one open"):** (1) **One remote in every look** (a TV's live channel, the
  controls hidden): OK = the controls, ◀ = the channel list, ▶ = the last channels, ▲ ▼ = the next channel. Classic and Grid had
  the list on OK since 8.60. (2) **One small picture at a time.** Classic's Home and groups page went on playing beside the channel
  just left (the mini player): `rememberSmallPicture` (GuidePreview.kt) is the one rule for every page's own picture (the mini
  player comes first; Home, Sports and Cinema's Live TV wait until it is closed, a list takes over once the remote moves on), and
  `SmallPictures` stops any other as one starts and all as the full player opens (another channel's kept the provider's
  connection until the page was out of sight). A closing player lets go in `onPause`, before the page under it starts its picture.
  A picture whose turn comes while its page isn't in front (RESUMED) is held until it is: Classic's Home follows the channel
  watched last, so its picture started under the full player, after the page's ON_STOP, and played on unseen (the owner saw it:
  the same channel on Home and full screen; the emulator counted two streams of it all the while).
  A new page with a picture uses `rememberSmallPicture`, never its own timer. Tests: `SmallPictureTest`, `LastChannelsScreens`;
  `tools/device/onepicture.sh` counts the streams open at the made-up provider (`server.py`: `/streams`, `PACE=1` = a channel sent
  at its own speed).

- **12.0 (the owner: "in the TV guide, once I open a channel of a group I can't pick the other groups"):** the small picture
  took the place of the days and groups. The guide's group is one button now (`GroupPill`), there with a channel playing small
  too; it opens `GroupFinderDialog`, as Left on a channel's name does on a TV (every look). `ui/TypeBox.kt`: a box to type in
  is a button for a TV's remote until OK (`rememberTypeBox`, `typeBox`, `typeField`): "Choose a group" opened with the keyboard over
  its groups. **Use it for any new text box on a TV page.** `[device] [pages]` = `tools/device/pages.py`: does things on each page
  and reads the answer off the screen, on the phone, TV and (new) 11-inch tablet emulators.
  Also in 12.0 (the owner saw pictures of each and said yes; the report button he took back: **no "report a channel"**):
  - **The remote stuck at the top of a film's and a series' page** (the owner; found by `[device] [remote]`): Up from Play lands on Back or
    Search, which stand over the page's list, and Down did nothing. **Compose's arrow search weighs whole focus groups (a list)
    by their own rectangle first**: a list that starts above the element isn't "below" it. `TitleStage` sends Down into the page by
    hand (its content is one `focusGroup` with a requester). Anything focusable drawn over a full-height list needs the same.
    `[device] [remote]` = `tools/device/remote.sh` + `BenchRemote` (bench build): real arrow keys through Films, Series, a group, a film,
    a series, Home and Live TV in each look; after each key it asks Compose where the remote is and says STUCK / LOST / MOVED BY ITSELF /
    SIDE JUMP, with a picture. Run it after any change to focus.
    Also found by it: **on a TV "See all" is the last thing in a row** (`Shelf`, `seeAllHeight`), not in its heading: Up from any card went to it,
    at the far right, first. **Any grid on a TV needs `gridRemote` / `gridCard`** (FocusLoop.kt): a lazy grid's row off the screen doesn't exist for
    Compose, and Down went from every column to the next row's first card. Left/Right never leave a page for the menu
    along the top (its `onEnter`) or a title page's buttons for Search (`onExit`); `HomeScroller.pin` looks again until the row is in place;
    Classic's films: Right = the title's Play, Left there = that title.
  - **Last channels under the player's buttons** (`LastChannelsStrip`, was 11.8's row over the picture): TV, tablet and a phone upright, live and
    one picture only; made when the buttons first come up, cards remade only for other channels (`set`), filled after the first frame. ▶ on a TV =
    the buttons with the remote on the first card (`stripWanted` → `focusLastStrip`). `placeControls(room)` lifts Media3's controls.
    Can be turned off with the other buttons (`PlayerButtons.LAST`).
  - **"Wrong TV guide?"** (`PlayerGuideFix.kt`, `data/GuideFix.kt`, `PlayerButtons.GUIDE`): `Repository.findGuides` asks the provider's table and
    reads the guides once for the channels with names like this one, at background priority, only when pressed; `pickGuide` keeps the choice as
    `Settings.guideOverrides` (as by hand before; `@provider` = the provider's own table) and its programmes in `<id>.guidepicks.json`
    until the next guide has them.
  - **Short programmes** (< 20 min, one after another) share a box of about an hour in the guide, Classic's Live TV and Grid: `ShortShows.cells`;
    a box of several opens `ShortShowsList`.
  - **Settings in five pages** (`SettingsPage.parent` / `door`): Playlists & channels, Look & start, Watching, Family & devices, Fix a problem & help;
    the others are opened from them. What few people need is under "More settings" (`MoreRow`, `moreFor`); a hint or a search that leads there
    opens it. **A new setting: under "More settings" unless most people need it.** "What's wrong?" lines lead to the setting that fixes it (`fix`).
  - **What's new / the guide** start only with the lists in front (RESUMED, no player on its way, window focus), keep the remote in the card, and
    put it back where it was (`vm.remoteBack`).
  - **Tablets** (`isTablet()`: smallest width ≥ 600 dp, not a TV; by itself, **no setting and not a look**), `ui/Tablet.kt`: `TabletRail` (names, on
    `TABLET_SCREENS` too; no top bar but while searching), `TabletLive` (groups | channels | the one picked and what's next; upright the
    picture on top), a category beside its posters, a series in two halves (`TITLE_SIDE`), Settings in two panes, a larger picture in the guide.
    The player has the TV's sizes and one row of buttons (`tablet`, `big = tvLayout || tablet`); what only a remote does stays `tvLayout`.

- **12.1, the Glass look (the owner saw pictures of "the picture is the screen, the lists come over it and go away" and asked for it "as a
  new look I pick myself"; once he is happy with it the other looks are to go, so new design work goes here first),
  `ui/Glass.kt`:** `Settings.appLook` "glass", `isGlass()` / `LocalGlass` (false on tablets: Cinema there); everything it doesn't
  replace is Cinema's. Nobody is moved to it. **TV is always dark in it** (FalakTheme).
  - **TV:** the menu along the top shows only while the remote is in it (AppShell; else `GlassTopHint`: "▲ Menu" and the time). Live TV =
    `GlassLive` over `GlassBackdrop` (drawn by `SidebarFrame(behind = …)`, full screen, `PreviewPicture(bare = true)`): `rememberStagePicture`
    keeps the last channel playing until the remote has rested 1 s on another one, and takes what the closing player left (there is no
    mini player on this page: `onStage` in MainActivity). Rows = `ClassicGuideRow(grid = true, times = …)`. Left = `GridGroupsPanel`. Groups are
    tabs (`GlassTabs`, `glassTabs`): resting on one opens it and the remote stays, OK goes to its first channel. It opens on the group of the
    channel watched last. Settings → Look & start → "See-through lists" (`Settings.glassLevel`, this device's).
  - **Phone:** `GlassPhoneLive`: picture edge to edge (swipe = next channel, sound off, full screen), what's on, tabs (swipe the list = next
    group), rows; `TileWords`: channels that share a logo (or have none) get a coloured tile with the words that tell them apart.
    `vm.glassOn` = the channel on the picture, whatever group is under it. No time left on the rows (the owner).
  - **Films and Series:** "For you" = Continue watching, New, Top 10, then the rest (his order; `MarqueeBrowse`), categories as tabs; a phone's
    category = `GlassCategory`. **Home** starts with what you were watching (`vm.homeHero`, "Resume · N min left"), its first row is "Yours".
  - Tests: `GlassScreens.kt`, `TileWordsTest`; emulators: `[device] [glass]` = `tools/device/glass.sh` (then the remote walk in Glass).
  Offered for later: Left/Right held in the guide = a day (TiviMate), search showing programmes about to start (iMPlayer).

- **12.2 (the owner: "the writing doesn't fit its buttons… windows come up over each other… check everything"; on a tablet the
  film's picture on Home wasn't whole):** every page drawn again with long and Arabic names on nine screen shapes, each text's and
  button's place measured (branches `audit12` / `audit13`, never merged). What a later change must keep:
  - **A line's height goes with its letters** (`Text`, Words.kt: `LINE` × the size when no `lineHeight` is given; it was the page's 24 sp for
    every small text) and no letters are stretched (`typeFor`: `letterSpacing` 0; Material's body text has 0.5 sp). Small buttons take
    `Modifier.tall()` (36 dp, the words in the middle), never a height that comes from the letters' line.
  - **Cards that come by themselves stand in `NoticeStack`**, one under the other (a prayer, a reminder, the subscription), on the
    lists and in the player; they wait for the guide's cards, the playlist panel, "Who's watching?" and any open window
    (`free` in MainActivity). An update the app found itself waits for `quietOnLists`; one asked for shows at once.
  - Player: `drawerShown` / `controlsUp` keep Skip, From the start, Up next and the cards beside the panel and the channel list, and
    out of the way of the buttons; panel, channel list and caption styles are one at a time.
  - **Pictures whole on tablets and phones on their side** (`WholeArt`; a poster alone ends over the fade and the words). A film's page
    on a tablet held upright has the picture on top, the words under it.
  - Rows run to the edges of the screen where there is touch (`toEdges(rowEdge())`): a new row uses it.
  - MainActivity handles a changed theme, text size, language or keyboard itself (manifest `configChanges`), as the player does.
  - `localeOf` / `languageNameOf` (data/Locales.kt) for language codes, not `Locale(code)`.

- **12.3, one glass for every window (the owner asked about the windows' transparency and the app's look; found six levels in four
  blacks; he saw two levels on pictures: "do both, let me pick, the calm one first"), `ui/WindowGlass.kt`:** `Settings.windowGlass`
  "calm" / "clear" (this device's; Settings → Look & start → Windows). **A new window uses `Modifier.windowGlass()` (always dark: notices,
  anything over the picture), `Modifier.pageWindow()` (over the app's pages, in the page's colours), the app's own `AlertDialog` (ui
  files don't import Material's) or, in the player's Views, `glassBox(corner)`; never a colour of its own.** Corners: `CARD` 16 dp,
  `PANEL` 24 dp (a list at a side). Over a picture more comes through than over pages (`LocalOverPicture`, set by the player's
  `FalakTheme`): words behind words can't be read. `WindowGlassTest` keeps the words readable over white. No blur: Android can't do it over
  a playing picture on these devices.
  - `PlayerDrawer` is see-through, so nothing may be drawn behind it: `controlsBesidePanel` ends the time bar, rows and name at its edge
    (`clipBounds`, run again as the panel gets its size). On phones and tablets it is as tall as its rows; on a TV the screen's height (10.7).
  - **Speed since 12.4: `[device] [both]` tries the last released version and this one in turns on the same machine.**
  - Speed: CI's machines differ by half (12.3 measured 45 % slower once, the same as 12.2 the next time): push the last version and the
    new one to two branches with `[device] [smooth]` at the same time, twice when they differ.
  - **`[device] [update]` = `tools/device/update.py`: this version installed over the last released one (main's), after a person's settings,
    stars, lists, reminders and half-watched films were saved by it: every value must still be there. Run it before each release.**
  - A tablet held upright: the title's words start at the whole picture's foot (`MarqueeStageInfo.whole`, `HERO_WORDS`).

- **12.4, a channel in the corner (the owner saw TiviMate 6 has it in a comparison of store apps, then pictures: "great, do it"),
  `player/ScreenLayouts.kt` (numbers only, tested), `player/ScreenSets.kt` (SharedPreferences "screens", this device's), `PlayerMultiView`:**
  Two screens: "Corner" (one full, the other small; how a TV starts) or "Side by side" (how phones and tablets start); three or four:
  "Same size" or "One big". `bigAt` = the picture that is big, `heard` as before. OK on a TV opens the "Screens" panel (swap, change the
  channel, layout, add, save, one screen); the remote's Menu key still goes straight to the channel list. Touch: drag the small one to any
  corner, double-tap it to swap. A phone upright has them one above the other whatever was picked.
  - **Which of two overlapping pictures is in front is settled as its surface is made** (`DualPane.putOver`: the SurfaceView out and in
    again with `setZOrderMediaOverlay`), and the big one's view has to come before the small one's (`stackPictures`). A decoder can fail as it
    loses its surface (the tablet emulator's did): both players start the same address again (`notTheStream`, `restackedAt`), never VLC.
    VLC's picture can't lie over another: swapping changes the channels instead. The small picture's corners are square (a surface's are).
  - Saved sets are per playlist and profile, named from a list (a remote is no keyboard); "Two screens" shows them when there are any, else
    the channel list straight away as before. Channels of locked or hidden groups don't open from a set.
  - `[device] [screens]` = `pages.py … screens`: two real channels over each other, swapped, moved, saved, four of them.
  The comparison itself (1 Jan 2027, PDF in the chat); proposed after it and waiting for his word: matches read from event channels' names,
  tidying recordings (several at once, sorting, old ones deleted), a PIN at the start, a day at a time in the guide, a replay's time moved.

- **12.5 (the owner: "start the next ones" of the store-apps report), matches from channels' names and tidying recordings:**
  - `data/EventNames.kt` (pure, `EventNamesTest`): channels named after what they show ("PPV 03: Arsenal vs Chelsea @ 20:00 UK"), which have no
    guide. `Sports.find(listAt, untimed)` adds them: to the same match in the guide, or as a match of their own (`fromName`). `mayBe` looks
    at the letters first (every channel comes through it), patterns only after. Tidy takes the "|" and ":" out of a name, so what the
    provider wrote is kept beside it (`EventNames.cleaned`).
  - **A time is never guessed** (8.97's lesson): it counts when the name says whose it is (UK, ET, GMT+3...), or when two matches or more that the
    guide has too show how far the names' clock is (`offset`). Otherwise `Match.written`: the Sports page's last part, "On event
    channels", with the time as the channel writes it; only Watch and Add a match, never in the rows of Home and Live TV. "8:00"
    without AM/PM, and a time with no date far from when the list was read (`vm.listAt`), count as not known.
  - Recordings: "Select" (pick several, Select all, Delete; it took the place of "Delete all saved"), the order (`RecSort`, `Settings.recordSort`), a hold
    opens what can be done with one (TV too). Settings → Recordings & reminders → "Delete old recordings" (`recordKeepDays`, 0 = never, **off
    until switched on**; what is that old already is said and asked first). `Recording.keep` = never by itself. `RecordCenter.dropOld` runs as the app starts
    and as the Recordings page opens, never while something plays; not ones on a drive that is out. Both settings are this device's.

- **12.6 (the owner: "it isn't as fast as before, and it hangs again and again… review the scenarios too"):** the lists' own work is the
  same from 11.4 to 12.5 (`[device] [load]` = `load.py`: several versions on one machine, processor seconds, not frames). What was wrong:
  - **The screen waited for the video decoder.** ExoPlayer stops on its own thread, but taking its surface away or releasing it blocks
    the main thread until that thread answers, and a TV box's decoder needs 0.3 to 0.7 s to close: at every Back from a channel, and as small
    pictures went. An emulator's closes at once, so nothing ever showed there: **`[device] [slowbox]` = `slowbox.py` + `BenchSlowDecoder` gives
    it a box's decoder and lists every wait of the main thread (`FalakSpell`). Run it after any change to players or pictures.**
    `ui/LetGo.kt`: a picture that goes: the surface first, then "stop", released 2.5 s later. The closing player only says
    "stop" (`letGo`, `offerMini`), its surface goes in onStop. **Never `release()` or take a surface away while a decoder is closing on a
    path the person waits for.** `FreshDecoder` waits for another one still closing, on the player's thread.
  - **A channel that wouldn't play** (a report: "froze for 9 s"): every live channel's name was cleaned on the main thread to find
    another copy, for each copy tried. `data/OtherCopies.kt`, off the main thread, once. The window to pick a guide by hand too.
  - **VLC's "stop" took 2 s on the main thread** at Back from a channel it played: on a thread of its own now (`closeQuietly`), and what plays
    next waits for it (`VlcClosing`: a provider with one connection). Not when another engine takes its place at once.
  - **11.0's fix never ran on the owner's box**: its decoder is Realtek's, not HiSilicon's (`PlayableVideo.freshDecoder`).
  - **What is loaded before a picture starts** is said by hand (`ExoBuild.startMs` 1.5 s, `againMs` 3.5 s): Media3 1.11 (8.99) had gone from
    2.5 / 5 to 1 / 2 by itself. `[device] [stalls]` = `stalls.py`, a line that hiccups. **After a new Media3, compare its defaults.**
    On a TV with 238,000 items, 18 times 2 minutes: 12.3 stopped 28 times (36 s), 12.5 26 (33 s), 12.6 20 (50 s): fewer stops, each longer, so not
    a proven cure. The owner sees it on his TV only, with pause-live off; whether "Larger buffer" (4 s / 8 s) helps him is not known yet.
    `FreezeRule`: a wait while more keeps coming isn't a freeze. Steps say "nothing left to play" / "goes on after N s".
  - TV, Recordings: a recording that ends took its card, and the remote, with it: the remote goes on to the saved ones (`HeldCard`).
  - **Stage 1 of the audit** (the owner, Jan 2 2027: "ابدأ الإصلاح"; the plan is one look, Glass, in 5 stages; the old looks go only after he has
    tried Glass everywhere; "ما تكمل على ١٢٫٦": it goes out as 12.6 too):
    - **A provider with one connection** (`data/StreamTurns.kt`, on `Repository.streams`: every live stream, film and download asks through it):
      the next channel was asked for before ours had closed and was refused; from there it lost pause and rewind for the session, or
      went on to VLC. Refused just after one of ours closed: asked again within moments, and it learns how long this provider needs.
      `[device] [one]`. New code that opens a stream uses `repo.streams`, never `repo.http`.
    - **VLC is for streams ExoPlayer can't read** (`ui/Refusal.kt`): a 401/403/404… isn't tried with VLC (it is refused too), and a channel is
      kept with VLC (`needsVlc`) only once VLC has really played it. A buffer that the provider refused isn't remembered (`playDirectly`).
    - **VLC let go quietly** also when ExoPlayer takes over, or another channel while its stream stands still (`VlcPlayer.stuck`).
    - Home's picture: the new one over the old (`ArtChange`), no cross-fade of two see-through layers, no off-screen layer on a TV; in Glass the
      featured title no longer changes by itself. `[device] [load]`.
    - Glass: Live TV could open on a logo and stay so (`rememberStagePicture` read the playlist too early); the provider's headings aren't tabs;
      why a channel doesn't play is said beside its name; the page's words go while the groups are open.
    - A group's name shown as a word about a title goes through `GroupFolders.plain`.
    - Left as the owner chose in 9.3: a channel opened from its playing small picture has no pause and rewind (it would open a second time).
  - `crash.sh` had proven nothing since 11.7 (it reused the open task): it starts the app afresh now.

- **The GitHub page (README, Dec 2026; the owner: pictures in the light theme, every feature covered):** its pictures
  (`docs/images/`) are real screens from the screen tests, drawn on the branch `readme-light` (never merge it: the theme is
  forced to light; the channels' logos, programmes, playing pictures and posters come from `tools/readme/art.py`: made-up
  names over free photos from the elementary OS and Pop!_OS wallpaper sets, credited in the README; the owner found the
  first ones, two letters for a logo and drawings for the video, "funny"), then put together by
  `tools/readme/pictures.py <out folder>` from that run's `screenshots-readme-light`. To make them again: merge main
  into that branch, push with its `[only …]` line, run the script. Stremio's pages are always dark. Torrent links are
  left out of the page on purpose. The repository's description and topics can't be changed from the sandbox (403).

## Pitfalls already met
- A `Runnable` lambda that posts itself → "recursive problem" compile error: use `object : Runnable`.
- Robolectric tests that don't need the app: `@Config(application = android.app.Application::class)`.
- `animateItem()` fades leave screenshots blank: `animateItem(fadeInSpec = null, fadeOutSpec = null)`.
- In touch mode rows can't take focus: focus tests need keyboard input mode.
- An endless animation on screen (an indeterminate progress indicator) hangs a screen test: use `BusyLine` /
  `stillForTest` (Brand.kt). When the `screens` job fails, its last step names the tests; `log.txt` (compile errors on
  top, last lines) and `hang-*.txt` on the screenshots branch say more.
- Screen tests: one `mainScreens` test per class. A second test in the same class stops redrawing (every picture
  is the first frame, no error, checks still pass).
- A picture asked for the first time is not in the frame drawn then (a page opened in a screen test shows
  without its artwork): `shoot` the page twice (`TitlePageScreens.kt`).
- `capture` draws an open dialog (`ShadowDialog.getLatestDialog()`) centred over the dimmed page.
- CI's Robolectric sometimes can't fetch `android-all-instrumented` ("Failed to fetch maven artifact"): a test
  infrastructure hiccup, not the app. Rerun the whole run; in 8.49 `[only …]` runs kept failing that way three
  times in a row while full runs passed. Since 8.52 the screens job keeps the jar (actions/cache) and fetches it
  first with retries and its SHA-512 checked; a new Robolectric version needs the version in those two steps.
- In `ScreenshotBase`, `app` is the FalakApp property: write imports, not `app.falak.player…` inside tests.

## Saving tokens
Read big files by section (Grep, then Read with offset/limit), not whole. Keep CI output short (tail, grep).
One feature or fix per chat; update this file when a rule or a design decision changes.
