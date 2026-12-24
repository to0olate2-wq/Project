package app.falak.player.sync

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Linking two devices with the 6-digit code (9.0). Until 8.99 the first exchange went as plain
 * http: playlists with their passwords and the linked devices' key crossed the home network as
 * they were, and anyone there who saw the code could join. Now both sides prove they know the code
 * without sending it, and agree a key nobody else can work out (SPAKE2, RFC 9382, on P-256 with
 * SHA-256), even someone who sees or changes every message: each try lets an attacker test one
 * code at most, and the device showing the code stops after [MAX_TRIES]. Everything after that is
 * sealed with AES-GCM under the agreed key.
 *
 * Pure Kotlin on java.math (Android has no point arithmetic in its public API): `PairingTest`
 * checks the curve against the JDK's own P-256 (keys and ECDH) and both sides against each other.
 */
object Pairing {
    /** What `/api/info` says (`"pairing": 2`); devices before 9.0 say nothing and get a plain answer. */
    const val VERSION = 2

    /** Wrong tries before the code stops working (same as before 9.0). */
    const val MAX_TRIES = 20

    // ---------- P-256 ----------

    class Point(val x: BigInteger, val y: BigInteger) {
        override fun equals(other: Any?) = other is Point && other.x == x && other.y == y
        override fun hashCode() = x.hashCode() * 31 + y.hashCode()
    }

    internal val P = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
    private val A = P.subtract(BigInteger.valueOf(3))
    private val B = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)
    internal val N = BigInteger("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551", 16)
    internal val G = Point(
        BigInteger("6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296", 16),
        BigInteger("4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5", 16),
    )
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)

    fun onCurve(q: Point): Boolean =
        q.x.signum() >= 0 && q.y.signum() >= 0 && q.x < P && q.y < P &&
            q.y.multiply(q.y).mod(P) == q.x.pow(3).add(A.multiply(q.x)).add(B).mod(P)

    /** null is the point at infinity. */
    internal fun add(a: Point?, b: Point?): Point? {
        if (a == null) return b
        if (b == null) return a
        val l = if (a.x == b.x) {
            if (a.y.add(b.y).mod(P).signum() == 0) return null
            a.x.multiply(a.x).multiply(THREE).add(A).multiply(a.y.multiply(TWO).modInverse(P)).mod(P)
        } else {
            b.y.subtract(a.y).multiply(b.x.subtract(a.x).modInverse(P)).mod(P)
        }
        val x = l.multiply(l).subtract(a.x).subtract(b.x).mod(P)
        return Point(x, l.multiply(a.x.subtract(x)).subtract(a.y).mod(P))
    }

    internal fun negate(a: Point?): Point? = a?.let { Point(it.x, P.subtract(it.y).mod(P)) }

    internal fun multiply(q: Point?, k: BigInteger): Point? {
        var r: Point? = null
        val e = k.mod(N)
        for (i in e.bitLength() - 1 downTo 0) {
            r = add(r, r)
            if (e.testBit(i)) r = add(r, q)
        }
        return r
    }

    fun encode(q: Point): ByteArray = byteArrayOf(4) + fixed(q.x) + fixed(q.y)

    /** A point the other side sent: refused unless whole, on the curve and not infinity. */
    fun decode(bytes: ByteArray): Point {
        if (bytes.size != 65 || bytes[0] != 4.toByte()) throw IllegalArgumentException("not a point")
        val q = Point(BigInteger(1, bytes.copyOfRange(1, 33)), BigInteger(1, bytes.copyOfRange(33, 65)))
        if (!onCurve(q)) throw IllegalArgumentException("not on the curve")
        return q
    }

    private fun fixed(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }

    /**
     * SPAKE2's M and N: points nobody knows the discrete log of, found from a fixed label
     * (try-and-increment on SHA-256; P ≡ 3 mod 4, so the square root is one power).
     */
    internal fun fixedPoint(label: String): Point {
        var i = 0
        while (true) {
            val x = BigInteger(1, sha256((label + "#" + i).toByteArray()))
            i++
            if (x >= P) continue
            val rhs = x.pow(3).add(A.multiply(x)).add(B).mod(P)
            val y = rhs.modPow(P.add(BigInteger.ONE).shiftRight(2), P)
            if (y.multiply(y).mod(P) != rhs) continue
            return Point(x, if (y.testBit(0)) P.subtract(y) else y)
        }
    }

    internal val M: Point by lazy { fixedPoint("The Player SPAKE2 P-256 M") }
    internal val NP: Point by lazy { fixedPoint("The Player SPAKE2 P-256 N") }

    /** (11.3) [code] as typed, in the digits it's shown in: some keyboards type ١٢٣٤٥٦. */
    fun plainDigits(code: String): String =
        code.trim().map { c -> Character.digit(c, 10).let { d -> if (d >= 0) '0' + d else c } }.joinToString("")

    /** The code as a number on the curve's scale (never 0). */
    internal fun w(code: String): BigInteger =
        BigInteger(1, sha256(("The Player pairing code\u0000" + plainDigits(code)).toByteArray())).mod(N).max(BigInteger.ONE)

    private val random = SecureRandom()

    private fun scalar(): BigInteger {
        while (true) {
            val k = BigInteger(1, ByteArray(32).also { random.nextBytes(it) })
            if (k.signum() > 0 && k < N) return k
        }
    }

    // ---------- the exchange ----------

    /** What both sides end with: the key for the messages that follow, and the proofs of the code. */
    class Keys internal constructor(val ke: ByteArray, internal val clientProof: ByteArray, internal val serverProof: ByteArray) {
        /** [plain] sealed for the other side; [label] binds it to its session, direction and number. */
        fun seal(plain: ByteArray, label: String): ByteArray {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(ke, "AES"), GCMParameterSpec(128, iv))
            c.updateAAD(label.toByteArray())
            return iv + c.doFinal(plain)
        }

        /** Throws IOException when it wasn't sealed with this key and [label] (wrong code, or changed on the way). */
        fun open(sealed: ByteArray, label: String): ByteArray {
            if (sealed.size < 12 + 16) throw IOException("Too short")
            return try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(ke, "AES"), GCMParameterSpec(128, sealed, 0, 12))
                c.updateAAD(label.toByteArray())
                c.doFinal(sealed, 12, sealed.size - 12)
            } catch (e: java.security.GeneralSecurityException) {
                throw IOException("Not sealed with this key")
            }
        }
    }

    /** The device typing the code starts: send [message] (hex), keep this for [finish]. */
    class Start internal constructor(private val code: String, private val x: BigInteger, val message: String) {
        /**
         * The other side's answer: its point and proof (hex). Throws [WrongCode] when the proof doesn't
         * match (the code typed isn't the one shown), IllegalArgumentException when the answer is garbled.
         */
        fun finish(theirs: String, theirProof: String): Keys {
            val w = w(code)
            val s = decode(unhex(theirs))
            val k = multiply(add(s, negate(multiply(NP, w))), x) ?: throw IllegalArgumentException("bad point")
            val keys = keys(unhex(message), unhex(theirs), k, w)
            if (!MessageDigest.isEqual(keys.serverProof, unhex(theirProof))) throw WrongCode()
            return keys
        }
    }

    class WrongCode : IOException("Wrong code")

    fun start(code: String): Start {
        val x = scalar()
        val t = add(multiply(G, x), multiply(M, w(code))) ?: throw IllegalStateException()
        return Start(code, x, hex(encode(t)))
    }

    /** The device showing the code answers [theirs]: its point, its proof, and the keys. */
    class Answer(val message: String, val proof: String, val keys: Keys)

    fun answer(code: String, theirs: String): Answer {
        val w = w(code)
        val t = decode(unhex(theirs))
        val y = scalar()
        val s = add(multiply(G, y), multiply(NP, w)) ?: throw IllegalStateException()
        val k = multiply(add(t, negate(multiply(M, w))), y) ?: throw IllegalArgumentException("bad point")
        val sBytes = encode(s)
        val keys = keys(unhex(theirs), sBytes, k, w)
        return Answer(hex(sBytes), hex(keys.serverProof), keys)
    }

    /** The client's proof, sent inside its first sealed message: checked by the side showing the code. */
    fun clientProof(keys: Keys): String = hex(keys.clientProof)

    fun clientProofOk(keys: Keys, proof: String): Boolean =
        runCatching { MessageDigest.isEqual(keys.clientProof, unhex(proof)) }.getOrDefault(false)

    private fun keys(t: ByteArray, s: ByteArray, k: Point, w: BigInteger): Keys {
        // RFC 9382's transcript: each part with its length (8 bytes, little-endian).
        val tt = ByteArrayOutputStream()
        for (part in listOf("client".toByteArray(), "server".toByteArray(), t, s, encode(k), fixed(w))) {
            var n = part.size.toLong()
            repeat(8) { tt.write((n and 0xff).toInt()); n = n shr 8 }
            tt.write(part)
        }
        val transcript = tt.toByteArray()
        val h = sha256(transcript)
        val ke = h.copyOfRange(0, 16)
        val kc = hkdf(h.copyOfRange(16, 32), "ConfirmationKeys".toByteArray(), 32)
        return Keys(ke, hmac(kc.copyOfRange(0, 16), transcript), hmac(kc.copyOfRange(16, 32), transcript))
    }

    // ---------- helpers ----------

    internal fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    internal fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    /** HKDF-SHA256 with no salt (RFC 5869). */
    internal fun hkdf(ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(ByteArray(32), ikm)
        val out = ByteArrayOutputStream()
        var last = ByteArray(0)
        var i = 1
        while (out.size() < length) {
            last = hmac(prk, last + info + byteArrayOf(i.toByte()))
            out.write(last)
            i++
        }
        return out.toByteArray().copyOf(length)
    }

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun unhex(s: String): ByteArray {
        if (s.length % 2 != 0 || s.length > 4096) throw IllegalArgumentException("not hex")
        return ByteArray(s.length / 2) { i ->
            val hi = Character.digit(s[2 * i], 16)
            val lo = Character.digit(s[2 * i + 1], 16)
            if (hi < 0 || lo < 0) throw IllegalArgumentException("not hex")
            ((hi shl 4) or lo).toByte()
        }
    }

    /** A sealed request's label (`n` counts up per session, so an old message can't be played again). */
    fun requestLabel(session: String, n: Long) = "the-player|$session|ask|$n"

    fun answerLabel(session: String, n: Long) = "the-player|$session|answer|$n"
}
