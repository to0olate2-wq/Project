package app.falak.player.data

/**
 * Whether a downloaded update carries The Player's own key (9.0: decided here so it can be tested).
 * Before 9.0 an update whose key couldn't be read was let through to Android's installer; now it is
 * refused too ([UNREADABLE]), with its own message, so nothing unchecked is ever installed.
 */
object UpdateKey {
    enum class Verdict { OURS, NOT_OURS, UNREADABLE }

    /**
     * [mine]: the key(s) this copy is signed with now. [theirs]: the keys the file proves it holds
     * (with Android 9+ key rotation, its history too). [exact]: older Android, where the file must
     * carry exactly the same keys. A side that couldn't be read is null or empty.
     */
    fun verdict(mine: Set<String>?, theirs: Set<String>?, exact: Boolean): Verdict = when {
        mine.isNullOrEmpty() || theirs.isNullOrEmpty() -> Verdict.UNREADABLE
        if (exact) theirs == mine else theirs.containsAll(mine) -> Verdict.OURS
        else -> Verdict.NOT_OURS
    }
}
