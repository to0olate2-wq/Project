package app.falak.player.gate

import org.junit.Assert.assertEquals
import org.junit.Test

/** Fails on purpose: does the release hold back? (test only, never merge) */
class GateFailsTest {
    @Test fun failsOnPurpose() = assertEquals(1, 2)
}
