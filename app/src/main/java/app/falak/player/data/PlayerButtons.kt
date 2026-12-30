package app.falak.player.data

/**
 * Which of the player's buttons show (10.7, the owner: "control the player's buttons, remove or add one"; he OK'd the
 * picture): Settings → Watching → Player buttons. `Settings.playerButtonsOff` keeps only the ones turned off, this
 * device's (a TV and a phone have different buttons), so a button a later version brings shows by itself. Every button
 * still appears only where it works (Record on live channels, Episodes on a series). Pause can't be turned off.
 */
object PlayerButtons {
    const val CHANNELS = "channels"
    const val SUBTITLES = "subtitles"
    const val AUDIO = "audio"
    const val RESTART = "restart"
    const val EPISODES = "episodes"
    const val NEXT = "next"
    const val RECORD = "record"
    const val TWO = "two"
    /** (12.0) "Wrong TV guide?". */
    const val GUIDE = "guide"
    /** (12.0) The channels watched last, under the buttons. */
    const val LAST = "last"
    const val HOP = "hop"
    const val LIVE = "live"
    const val FAVORITE = "favorite"
    const val SEARCH = "search"
    const val HANDOFF = "handoff"
    const val SPEED = "speed"
    const val SIZE = "size"
    const val SLEEP = "sleep"
    const val PLAYER = "player"
    const val HOME = "home"
    const val CAST = "cast"
    const val LOCK = "lock"

    /** [key], its name, and where it shows ("" = everywhere). */
    class Button(val key: String, val name: String, val where: String)

    private val ROW = listOf(
        Button(CHANNELS, "Channels", "Live channels"),
        Button(SUBTITLES, "Subtitles", "When there are some to choose"),
        Button(AUDIO, "Audio", "When there is more than one to choose"),
        Button(RESTART, "From the start", "Films, episodes and replays"),
        Button(EPISODES, "Episodes", "Series"),
        Button(NEXT, "Next episode", "Series"),
        Button(RECORD, "Record", "Live channels"),
        Button(TWO, "Two screens", "Live channels"),
        Button(HOP, "Back in…", "Live channels"),
        Button(LIVE, "Back to live", "After pausing or going back on a live channel"),
    )
    private val GUIDE_B = Button(GUIDE, "Wrong TV guide", "Live channels")
    private val LAST_B = Button(LAST, "Last channels", "Live channels")
    private val HANDOFF_TV = Button(HANDOFF, "Play on the phone", "With a linked phone nearby")
    private val HANDOFF_PHONE = Button(HANDOFF, "Play on the TV", "With a linked TV nearby")
    private val SPEED_B = Button(SPEED, "Speed", "Films and episodes")
    private val FAVORITE_B = Button(FAVORITE, "Favorite", "")
    private val SEARCH_B = Button(SEARCH, "Search", "")
    private val SIZE_B = Button(SIZE, "Picture size", "")
    private val SLEEP_B = Button(SLEEP, "Sleep", "")
    private val HOME_B = Button(HOME, "Home", "")
    private val CAST_B = Button(CAST, "Cast", "With a Chromecast")
    private val LOCK_B = Button(LOCK, "Lock the screen", "")
    private val LAST_B_PHONE = Button(LAST, "Last channels", "Live channels, with the phone upright")
    private val PLAYER_B = Button(PLAYER, "Player", "The player used, stream info")

    /** The device's buttons in the order the player shows them, under their headings. */
    fun groups(tv: Boolean, tablet: Boolean = false): List<Pair<String, List<Button>>> = if (tv) {
        listOf(
            "On the left" to ROW,
            "On the right" to listOf(GUIDE_B, FAVORITE_B, SEARCH_B, HANDOFF_TV, SPEED_B, SIZE_B, SLEEP_B, PLAYER_B),
            "Under the buttons" to listOf(LAST_B),
        )
    } else if (tablet) {
        // (12.0) A tablet: the TV's row, with the phone's own tools in it.
        listOf(
            "On the left" to ROW,
            "On the right" to listOf(
                GUIDE_B, FAVORITE_B, SEARCH_B, CAST_B, HANDOFF_PHONE, SPEED_B, LOCK_B, SIZE_B, SLEEP_B, PLAYER_B,
            ),
            "At the top" to listOf(HOME_B),
            "Under the buttons" to listOf(LAST_B),
        )
    } else {
        listOf(
            "Under the seek bar" to ROW + listOf(GUIDE_B, HANDOFF_PHONE, SPEED_B),
            "At the top" to listOf(
                HOME_B, SEARCH_B, FAVORITE_B, CAST_B, SIZE_B, SLEEP_B, LOCK_B, PLAYER_B,
            ),
            "Under the buttons" to listOf(LAST_B_PHONE),
        )
    }

    /** [off] with [key] shown or hidden. */
    fun toggled(off: List<String>, key: String): List<String> = if (key in off) off - key else off + key

    /** "All shown", "3 hidden". */
    fun summary(off: List<String>, tv: Boolean, tablet: Boolean = false): String {
        val n = groups(tv, tablet).sumOf { g -> g.second.count { it.key in off } }
        return if (n == 0) "All shown" else "$n hidden"
    }
}
