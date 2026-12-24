package app.falak.player.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyAgreement

/** 9.0: the first link between two devices, sealed with a key both work out from the code (SPAKE2). */
class PairingTest {
    private fun pair() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    @Test
    fun curveMatchesTheJdksP256() {
        repeat(5) {
            val a = pair()
            val b = pair()
            val sa = (a.private as ECPrivateKey).s
            val sb = (b.private as ECPrivateKey).s
            val pa = (a.public as ECPublicKey).w
            val pb = (b.public as ECPublicKey).w
            // Public key = private × G.
            val mine = Pairing.multiply(Pairing.G, sa)!!
            assertEquals(pa.affineX, mine.x)
            assertEquals(pa.affineY, mine.y)
            // ECDH: the JDK's shared secret = our a × B.
            val shared = KeyAgreement.getInstance("ECDH").run { init(a.private); doPhase(b.public, true); generateSecret() }
            val ours = Pairing.multiply(Pairing.Point(pb.affineX, pb.affineY), sa)!!
            assertEquals(BigInteger(1, shared), ours.x)
            // Adding: aG + bG = (a + b)G.
            val sum = Pairing.add(mine, Pairing.multiply(Pairing.G, sb))!!
            assertEquals(Pairing.multiply(Pairing.G, sa.add(sb))!!, sum)
        }
        assertEquals(null, Pairing.multiply(Pairing.G, Pairing.N))
    }

    @Test
    fun fixedPointsAreOnTheCurveAndDiffer() {
        assertTrue(Pairing.onCurve(Pairing.M))
        assertTrue(Pairing.onCurve(Pairing.NP))
        assertNotEquals(Pairing.M, Pairing.NP)
        assertEquals(Pairing.M, Pairing.fixedPoint("The Player SPAKE2 P-256 M"))
    }

    @Test
    fun bothSidesAgreeWithTheSameCode() {
        val start = Pairing.start("048213")
        val answer = Pairing.answer("048213", start.message)
        val keys = start.finish(answer.message, answer.proof)
        assertArrayEquals(answer.keys.ke, keys.ke)
        assertTrue(Pairing.clientProofOk(answer.keys, Pairing.clientProof(keys)))
        // Sealed one way, opened the other; a fresh exchange gives another key.
        val label = Pairing.requestLabel("s1", 1)
        assertEquals("hello", String(answer.keys.open(keys.seal("hello".toByteArray(), label), label)))
        val again = Pairing.start("048213")
        assertFalse(Pairing.answer("048213", again.message).keys.ke.contentEquals(keys.ke))
        // A space typed around the code doesn't matter.
        val spaced = Pairing.start(" 048213 ")
        val a2 = Pairing.answer("048213", spaced.message)
        spaced.finish(a2.message, a2.proof)
    }

    /** 11.3: a keyboard with Arabic (or Persian) digits. */
    @Test
    fun theCodeInArabicDigitsIsTheSameCode() {
        assertEquals("048213", Pairing.plainDigits(" ٠٤٨٢١٣ "))
        assertEquals("048213", Pairing.plainDigits("۰۴۸۲۱۳"))
        assertEquals("nope", Pairing.plainDigits("nope"))
        val typed = Pairing.start("٠٤٨٢١٣")
        val answer = Pairing.answer("048213", typed.message)
        typed.finish(answer.message, answer.proof)
    }

    @Test
    fun aWrongCodeIsCaughtOnBothSides() {
        val start = Pairing.start("111111")
        val answer = Pairing.answer("222222", start.message)
        try {
            start.finish(answer.message, answer.proof)
            fail("a wrong code was accepted")
        } catch (e: Pairing.WrongCode) {
            // the device typing the code says so
        }
        // A device that ignores the proof still can't read or write what the other side seals.
        val sneaky = Pairing.start("111111")
        val a = Pairing.answer("222222", sneaky.message)
        val label = Pairing.requestLabel("s", 1)
        val sealed = a.keys.seal("secret".toByteArray(), label)
        assertFalse(Pairing.clientProofOk(a.keys, "00".repeat(32)))
        try {
            Pairing.answer("111111", sneaky.message).keys.open(sealed, label)
            fail("opened with another code's key")
        } catch (e: IOException) {
            // refused
        }
    }

    @Test
    fun changedOrReplayedMessagesAreRefused() {
        val start = Pairing.start("123456")
        val answer = Pairing.answer("123456", start.message)
        val keys = start.finish(answer.message, answer.proof)
        val sealed = keys.seal("{}".toByteArray(), Pairing.requestLabel("abc", 1))
        val changed = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        for ((bytes, label) in listOf(
            changed to Pairing.requestLabel("abc", 1),
            sealed to Pairing.requestLabel("abc", 2), // played again under another number
            sealed to Pairing.answerLabel("abc", 1), // turned round
            sealed to Pairing.requestLabel("abd", 1), // another session
        )) {
            try {
                answer.keys.open(bytes, label)
                fail("accepted $label")
            } catch (e: IOException) {
                // refused
            }
        }
    }

    @Test
    fun garbledPointsAreRefused() {
        val good = Pairing.start("000000").message
        val offCurve = good.substring(0, good.length - 2) + (if (good.endsWith("00")) "01" else "00")
        for (bad in listOf("", "04", good.substring(2), "05" + good.substring(2), offCurve, "zz" + good.substring(2), "04" + "00".repeat(64))) {
            try {
                Pairing.answer("000000", bad)
                fail("accepted $bad")
            } catch (e: IllegalArgumentException) {
                // refused
            }
        }
    }

    @Test
    fun hkdfMatchesRfc5869() {
        // RFC 5869 test case 3 (no salt, no info).
        val okm = Pairing.hkdf(Pairing.unhex("0b".repeat(22)), ByteArray(0), 42)
        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8", Pairing.hex(okm))
    }
}
