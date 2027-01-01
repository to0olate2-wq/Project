package app.falak.player.data

/**
 * Big changes to core features, by version (8.27; the owner: "whenever there is a new update with
 * big changes in some core features, show where the update is"). After an update, the ones newer
 * than the version last opened are shown once as a short guide (Guide), each pointing at the
 * button it is about when that button is on screen. Add an entry here with a release only when
 * it changes how something the owner uses works or where it is; small fixes don't belong here.
 * [keys]: the buttons it may point at (Guide.tour's names: "Home", "Live", "Films", "Series",
 * "Search", "TV guide", "Add-ons", "More", "Settings"); none: a card in the middle.
 */
object AppChanges {
    /** [github]: only the GitHub version has it (add-ons, its own updates), so Google Play's isn't told (11.3). */
    class Change(val version: String, val title: String, val text: String, val keys: List<String> = emptyList(), val github: Boolean = false)

    val BIG = listOf(
        Change(
            "8.27",
            "A Home button while you watch",
            "On a phone, the house at the top of the player takes you straight back to Home, from live TV, films and series.",
        ),
        Change(
            "8.27",
            "Skip intro on your provider's films and series",
            "\"Skip intro\" and \"Skip credits\" now also show on your provider's titles, when the free intro list knows them. " +
                "During a series' credits, the Up next card comes instead.",
        ),
        Change(
            "8.27",
            "A guide to the app",
            "Settings → Fix a problem & help shows the guide to the main buttons again, and what changed in this version.",
            keys = listOf("Settings", "More"),
        ),
        Change(
            "8.28",
            "Keep everything in a backup file",
            "Settings → Family & devices: save your playlists, favorites, lists and settings to a file, " +
                "and restore them on a new phone. The file holds your playlists' passwords: keep it private.",
            keys = listOf("Settings", "More"),
        ),
        Change(
            "8.28",
            "Lock the screen, and Chromecast",
            "On a phone, the lock on the left of the player stops touches while you watch. " +
                "The cast button at the top sends a channel or film to a Chromecast on your Wi-Fi.",
        ),
        Change(
            "8.29",
            "Actors and ratings",
            "Tap an actor on a film's or series' page to see what they played in, with what your playlist has first; " +
                "search finds actors by name too. Film and series pages show their IMDb rating.",
            keys = listOf("Search"),
        ),
        Change(
            "8.29",
            "Sound timing",
            "Sound out of step with the picture? In the player, Player → Sound timing moves it earlier or later.",
        ),
        Change(
            "8.31",
            "Settings in fewer groups",
            "Settings now has eight groups: Look & start, Player, Sound & subtitles, Channels & TV guide, " +
                "Recordings & reminders, Profiles & parental control, Devices & backup, and Help and about.",
            keys = listOf("Settings", "More"),
        ),
        Change(
            "8.31",
            "Frozen streams restart by themselves",
            "When a channel or film stops moving, the app reconnects on its own. Settings → Fix a problem & help → Connection → Check the connection " +
                "measures your internet and your provider. On a series' page, press and hold an episode to mark it watched.",
        ),
        Change(
            "8.32",
            "Move the mini player anywhere",
            "On a phone, drag the small picture wherever you like. On a TV, hold OK on it, move it with the arrows, " +
                "then press OK. It stays where you put it.",
        ),
        Change(
            "8.33",
            "MAC portals",
            "Providers that give a portal and a MAC address work now: Playlists → Add → MAC portal. " +
                "Live TV, films, series and the portal's TV guide come from it.",
        ),
        Change(
            "8.33",
            "Up to four screens at once",
            "With two screens on, add a third and a fourth: tap Add on a phone, or hold OK on a TV remote. " +
                "Choose the picture you hear with a tap, or with the arrows on a TV.",
        ),
        Change(
            "8.34",
            "Sports, pinned groups and more on Home",
            "Home shows the matches on now and later today (from your TV guide), groups you pin (hold a group: Pin to Home), " +
                "what's popular now and \"Because you watched\". A film listed several times shows once, with its versions on its page; " +
                "Films has collections.",
            keys = listOf("Home"),
        ),
        Change(
            "8.38",
            "More room on your phone",
            "Scroll down and the bars at the top and bottom slide away; scroll up a little and they come back. " +
                "In the add-ons' portal the search is the magnifier at the top (on the left when the phone is on its side). " +
                "Profiles have cartoon pictures: tap one in Settings → Family & devices → Profiles & parental control → Profiles to change it.",
        ),
        Change(
            "8.40",
            "Pictures and shortcuts",
            "Hold a profile on \"Who's watching?\" to change its picture: 25 characters, or a photo of your own on a phone. " +
                "On a phone, hold the app's icon for Live TV, your last channel or Search.",
        ),
        Change(
            "8.42",
            "The menu as icons",
            "On a TV the menu is now along the top: icons, with the name of the one the remote is on. " +
                "On a phone the bar at the bottom shows icons only.",
            keys = listOf("Home"),
        ),
        Change(
            "8.42",
            "Tidier player buttons, and \"Back in…\"",
            "On a phone the tools you set once (Cast, Picture size, Sleep, Lock, Player) sit together at the top right; the rest are one row " +
                "under the progress bar. On a live channel, \"Back in…\" lets you watch something else and brings you back after " +
                "5 to 20 minutes, or when the next programme starts. After 3 hours without a button pressed, the player asks " +
                "\"Still watching?\" (Settings → Watching → Ask “Still watching?”).",
        ),
        Change(
            "8.42",
            "Phone and TV together",
            "With your phone and TV linked, \"On TV\" in the player moves what you watch to the TV, at the same place " +
                "(\"On phone\" the other way). More → Second screen shows what the TV plays, with a remote. " +
                "And Continue watching ends with \"What can I finish?\": pick the time you have.",
        ),
        Change(
            "8.43",
            "Live TV's list on a TV",
            "The channel the remote is on plays small at the top right, with what's on, what's next and the time left beside it. " +
                "OK opens it full screen. The bar above the list picks the group, List, Grid or the TV guide, and Search.",
        ),
        Change(
            "8.43",
            "New icons",
            "The player's buttons are icons now (on a TV the name shows on the one the remote is on), and every icon has a new, cleaner look.",
        ),
        Change(
            "8.46",
            "A shorter Home",
            "Home starts with what's yours: Continue watching, your favorite channels and what you watched lately. " +
                "\"Popular now\" and \"For this hour\" are off; turn them on in Settings → Look & start → Home rows. " +
                "If you had arranged Home yourself, it stays as you set it.",
            keys = listOf("Home"),
        ),
        Change(
            "8.48",
            "Search from any page",
            "The magnifier is on every page now (on a TV in the menu at the top, and at the top right of a film's or a series' page; " +
                "on a phone also under More). It searches every channel, film and series.",
            keys = listOf("Search"),
        ),
        Change(
            "8.49",
            "Pages open as you move",
            "On a TV, resting the remote on Home, Live TV, Films or Series in the menu opens it: no need to press OK. " +
                "The player has a Search button too.",
            keys = listOf("Home"),
        ),
        Change(
            "8.50",
            "The Cinema look",
            "The app now uses the Cinema look: big pictures and the menu along the top. " +
                "Settings → Look & start → Look has the others.",
            keys = listOf("Settings"),
        ),
        Change(
            "8.55",
            "A new look on the TV",
            "The menu is one bar of icons in the middle of the top, and the buttons are see-through, so more of the " +
                "picture shows. In the player, all its tools sit in one bar at the bottom.",
            keys = listOf("Home"),
        ),
        Change(
            "8.56",
            "The new look on your phone",
            "The menu at the bottom floats as one see-through bar, and the search box opens from the magnifier at the top. " +
                "The player's buttons are see-through too; the star is with the tools at the top.",
            keys = listOf("Home"),
        ),
        Change(
            "8.58",
            "Updates download in your browser",
            "When a new version is out, Download opens it in your browser; open the file and tap Install. The app no " +
                "longer installs updates itself, so Google Play Protect has nothing to block. Blocked server names: " +
                "Settings → Fix a problem & help → Connection.",
            keys = listOf("Settings"),
            github = true,
        ),
        Change(
            "8.60",
            "A Classic look",
            "Settings → Look & start → Look → Classic: Live TV opens on the channels and their programmes, with the " +
                "picture and what's on above them. Left (or the group button) opens the groups. Spotlight is gone.",
            keys = listOf("Settings"),
        ),
        Change(
            "8.61",
            "Playlists and add-ons are in Settings",
            "Settings → Playlists & channels → Your playlists to add, edit or remove them; Settings → Playlists & channels → Add-ons to browse your add-ons. In the " +
                "Classic look Live TV opens on its groups, and Left there opens the TV guide.",
            keys = listOf("Settings"),
            github = true,
        ),
        Change(
            "8.62",
            "Playlists and add-ons in Settings",
            "Settings → Playlists & channels → Your playlists and Settings → Playlists & channels → Add-ons sit with Profiles and Devices & backup, above the help.",
            keys = listOf("Settings"),
            github = true,
        ),
        Change(
            "8.63",
            "One-tap updates are back",
            "When a new version is out, Update downloads it here and opens Android's installer. In the Classic look " +
                "Home is back in the menu, and the picture shows the group or channel you're on without pressing.",
            keys = listOf("Settings"),
            github = true,
        ),
        Change(
            "8.70",
            "Search has a page of its own",
            "What you type finds channels, films and series together, whatever page was open, and the results stay " +
                "put; picking Live TV, Films or Series closes the search. Hold a card in Continue watching to take it out.",
            keys = listOf("Search"),
        ),
        Change(
            "8.71",
            "A new player, and Replay",
            "The player's buttons sit in two glass groups with the time on one line; subtitles, sound, speed, picture " +
                "size and the channel list open in a panel on the right. Paused, the player shows what you're watching. " +
                "Live TV has a Replay group with every channel you can watch again.",
            keys = listOf("Live TV"),
        ),
        Change(
            "8.73",
            "Classic's menu along the top",
            "In the Classic look the TV menu is along the top now, as in Cinema.",
            keys = listOf("Settings"),
        ),
        Change(
            "8.75",
            "Each look its own",
            "Classic has its own Home (the channel you watched last, your channels, Continue watching), a flat menu " +
                "with the date, and Films and Series as a list with the title's story beside it." +
                " Your profile picture is on the left in every look.",
            keys = listOf("Settings"),
        ),
        Change(
            "8.76",
            "Films and Series front pages in Classic",
            "In the Classic look, Films and Series open on their page of rows like the other looks; a row's \"See all\" " +
                "or a category shows the list. On a phone, Settings → Look & start → Arrange tab bar works in every look.",
            keys = listOf("Films"),
        ),
        Change(
            "8.88",
            "Pause with OK",
            "On a TV, while a film or an episode plays, press OK to bring up the controls and OK again on the time bar to " +
                "pause; OK once more plays it on.",
        ),
        Change(
            "8.91",
            "One layout for every look",
            "On a TV, Cinema and Classic now put the menu, the buttons and the first row in the same places, so " +
                "switching looks changes only how they look. Classic's menu sits in a box in the middle.",
        ),
        Change(
            "8.92",
            "Switch playlists quickly",
            "With two playlists or more, the Playlists icon in the TV menu (on a phone: tap your picture) switches " +
                "between them. Each profile opens the one it watched last, or choose \"Ask every time\" in Settings → " +
                "Look & start → When the app opens.",
        ),
        Change(
            "8.95",
            "A TV guide that checks itself",
            "Channels without a guide get one from free guides by themselves, and the guide is checked against " +
                "your provider: a channel showing another channel's programmes gets its own. Turn it off in Settings → Playlists & channels → Add free guides by themselves.",
        ),
        Change(
            "9.7",
            "A shorter menu, two looks",
            "On a TV the menu keeps Home, Live TV, Films, Series, Favorites, Search, the TV guide and Settings. Recently " +
                "watched is a row on Home; Recordings are in Settings → Watching → Recordings & reminders, What's new in Settings → " +
                "Fix a problem & help, updating a playlist in Settings → Playlists & channels → Your playlists. Put any of them back with Settings → Look & " +
                "start → Arrange the menu. The Aura look is gone: if you used it, this device is now in Classic (TV) or " +
                "Cinema (phone).",
            keys = listOf("Settings"),
        ),
        Change(
            "9.8",
            "A new look: Grid",
            "Settings → Look & start → Look: on a TV, Grid opens Live TV on the guide, with what's on and the picture " +
                "above the channels and their programmes. Press Left for the groups, Left again for the menu; Films and " +
                "Series are categories beside the posters. It is offered on TVs only.",
            keys = listOf("Settings"),
        ),
        Change(
            "10.5",
            "Easier Settings and channel list on the TV",
            "Settings opens on tiles; a page fills the screen, one line per setting, and OK shows its choices on the " +
                "right. In the player, the channel list is on the left and opens on the channel playing: CH + and − " +
                "move a page, numbers jump to a channel. Back on a page first brings you up to the menu.",
            keys = listOf("Settings"),
        ),
        Change(
            "10.7",
            "Your own player buttons",
            "Settings → Watching → Player buttons: turn off the player's buttons you don't use. On a phone, Settings has a " +
                "search and one line per setting, and turning the phone keeps the same buttons at the side.",
            keys = listOf("Settings", "More"),
        ),
        Change(
            "10.8",
            "All your add-ons in one Stremio",
            "Stremio is one line with your playlists, and every add-on works inside it: lists are its rows, sources show " +
                "on a film's page, subtitles go to the player. Subtitle add-ons can be added now. Its Add-ons page adds, " +
                "switches off and removes them; the ones you had are already there.",
            keys = listOf("Settings"),
            github = true,
        ),
        Change(
            "10.9",
            "Back to where you were",
            "Back takes you to the page you came from, on the same row: after a channel or film, in Settings, the guide " +
                "and search. Live TV, Films and Series each keep their place; press the one you are in to go to its top.",
        ),
        Change(
            "11.3",
            "The same features in every look",
            "Classic's Home has the rows of Cinema's under it, and Classic's and Grid's groups have Recently watched, Sports today, " +
                "Films on now, Top 10 and Collections. Hold OK, or press and hold, works in all of them.",
        ),
        Change(
            "11.4",
            "Channel names without the codes",
            "“AR: MBC 1 FHD” shows as “MBC 1”, with a small FHD mark beside it. To see the names as your provider writes them: " +
                "Settings → Playlists & channels → Clean channel names.",
        ),
        Change(
            "11.4",
            "A TV adds a playlist from your phone",
            "Add playlist on a TV shows a code: point your phone's camera at it and enter what your provider sent you there. " +
                "The channels open on the TV by themselves.",
        ),
        Change(
            "11.7",
            "Sports has a page of its own",
            "Matches on now, later today and tomorrow, from your TV guide, each with every channel showing it. Follow a team to be told " +
                "before its matches. On a phone it is in More, or a tab: Settings → Look & start → Arrange tab bar.",
            keys = listOf("Sports", "More"),
        ),
        Change(
            "11.8",
            "Your last channels, one press away",
            "On a TV, press Right while you watch a live channel: the channels you watched last come up at the bottom, starting on " +
                "the one before this. OK plays it, and Up from there opens the player's buttons.",
        ),
        Change(
            "11.9",
            "The same remote in every look",
            "Watching a live channel on a TV, whatever the look: OK opens the player's buttons, Left the channel list, Right your " +
                "last channels, and Up and Down change the channel.",
        ),
        Change(
            "12.0",
            "Your last channels, under the buttons",
            "Watching a live channel, the player's buttons come with the channels you watched last under them. On a TV, Right still " +
                "goes straight there: Right, then OK, plays the channel before this one.",
        ),
        Change(
            "12.0",
            "The TV guide says something else?",
            "While you watch a live channel, the calendar button in the player shows what the other guides say is on now. Pick what " +
                "you see on the screen: the channel keeps that guide.",
        ),
        Change(
            "12.0",
            "Settings, in five parts",
            "Each page starts with what most people need, and \"More settings\" at its end has the rest. Nothing you had set has changed.",
            keys = listOf("Settings"),
        ),
        Change(
            "12.1",
            "A new look: Glass",
            "The channel fills the screen and the lists are see-through over it; on a phone, Live TV is one page with the channel on top. " +
                "Your look stays as it is: pick Glass in Settings → Look & start → Look.",
            keys = listOf("Settings", "More"),
        ),
        Change(
            "12.4",
            "A second channel in the corner",
            "With two channels on, one can fill the screen with the other small in its corner. On a TV, OK now opens what you can do with them: " +
                "swap the two, change a channel, pick the layout, or save them to open together next time from \"Two screens\". " +
                "On a phone or tablet, tap Layout and drag the small one to any corner.",
        ),
    )

    /** Versions before 8.27 didn't note which one was opened last: taken as this one. */
    const val FIRST_NOTED = "8.26"

    /** The big changes after [seen] up to [current]. */
    fun since(seen: String, current: String, github: Boolean = Addons.enabled): List<Change> =
        BIG.filter { newer(it.version, seen) && !newer(it.version, current) && (github || !it.github) }

    /** "8.10" is newer than "8.9". */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
