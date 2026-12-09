package app.falak.player.data

/**
 * (8.92) Which playlist the app opens with: Settings → Look & start → "When the app opens".
 * "last" = the one this profile watched last (each profile its own), "ask" = the "Which playlist?" page,
 * "this" = always [Settings.openWithId]. Older versions only had [Settings.openLast] (off = nothing opened).
 */
object StartPlaylist {
    const val LAST = "last"
    const val ASK = "ask"
    const val THIS = "this"

    fun mode(s: Settings): String = when (s.openWith) {
        LAST, ASK, THIS -> s.openWith
        else -> if (s.openLast) LAST else ASK
    }

    /** The playlist [profile] watched last ("" = the main profile), else the one watched last on this device. */
    fun lastFor(s: AppState, profile: String): Playlist? =
        s.lastPlaylistFor[profile]?.let { id -> s.playlists.firstOrNull { it.id == id } }
            ?: s.playlists.firstOrNull { it.id == s.lastPlaylistId }

    sealed interface Start
    data class Open(val playlist: Playlist) : Start
    object Ask : Start
    object Nothing : Start

    /** What to do as the app opens (or a profile is picked) for [profile]. */
    fun choose(s: AppState, profile: String): Start {
        if (s.playlists.isEmpty()) return Nothing
        return when (mode(s.settings)) {
            ASK -> Ask
            THIS -> (s.playlists.firstOrNull { it.id == s.settings.openWithId } ?: lastFor(s, profile))?.let { Open(it) } ?: Ask
            else -> lastFor(s, profile)?.let { Open(it) } ?: if (s.playlists.size > 1) Ask else Open(s.playlists.first())
        }
    }
}
