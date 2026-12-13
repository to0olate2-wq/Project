package app.falak.player.data

import app.falak.player.data.UpdateKey.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/** 9.0: an update is installed only when its key is read and is The Player's own (it used to pass when unreadable). */
class UpdateKeyTest {
    private val ours = setOf("aa11")
    private val old = setOf("0f0f")

    @Test
    fun ourKeyPasses() {
        assertEquals(Verdict.OURS, UpdateKey.verdict(ours, ours, exact = true))
        // Android 9+: the file may hold an older key in its proven history as well.
        assertEquals(Verdict.OURS, UpdateKey.verdict(ours, ours + old, exact = false))
    }

    @Test
    fun anotherKeyIsRefused() {
        assertEquals(Verdict.NOT_OURS, UpdateKey.verdict(ours, setOf("bb22"), exact = false))
        assertEquals(Verdict.NOT_OURS, UpdateKey.verdict(ours, ours + old, exact = true))
    }

    @Test
    fun aKeyThatCantBeReadIsRefusedToo() {
        assertEquals(Verdict.UNREADABLE, UpdateKey.verdict(ours, null, exact = false))
        assertEquals(Verdict.UNREADABLE, UpdateKey.verdict(ours, emptySet(), exact = true))
        assertEquals(Verdict.UNREADABLE, UpdateKey.verdict(null, ours, exact = false))
        assertEquals(Verdict.UNREADABLE, UpdateKey.verdict(emptySet(), ours, exact = true))
    }
}
