package app.falak.player.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A backup file (8.28; the owner picked it from a list of what was missing): everything Wi-Fi
 * linking copies to another device (playlists with their passwords, favorites, lists, recently
 * watched, where films were left, followed series, reminders, add-ons, profiles, the settings
 * that sync), written to a file the person keeps. Restoring merges it in as a linked device's
 * data would be (SyncMerge.merge): what the file has comes back, and anything changed on this
 * device after the file was made stays as it is now. This device's own settings (picture size,
 * the look…) aren't in it, as they don't sync either.
 */
@Serializable
data class BackupFile(
    // No default that passes: a file without them ("{}") isn't a backup.
    val app: String = "",
    val kind: String = "",
    val v: Int = 1,
    /** When it was made (epoch ms). */
    val made: Long = 0,
    /** The app's version that made it. */
    val version: String = "",
    /** The device it was made on ("Pixel 8"). */
    val device: String = "",
    val snapshot: SyncSnapshot = SyncSnapshot(),
    /** 9.0: a file locked with a password (v 2) carries [snapshot] sealed in here instead. */
    val lock: BackupLock? = null,
) {
    companion object {
        const val APP = "The Player"
        const val KIND = "backup"
    }
}

/**
 * How a locked backup is sealed (9.0, the review: the file held the playlists' passwords as they are). The key
 * comes from the password (PBKDF2-HMAC-SHA256, [rounds] rounds, [salt]); [data] is AES-256-GCM of the whole
 * unlocked file's text (12-byte IV first). Base64.
 */
@Serializable
data class BackupLock(
    val kdf: String = "",
    val rounds: Int = 0,
    val salt: String = "",
    val data: String = "",
)

object Backup {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    /** A file locked with a password: The Player before 9.0 reads "made by a newer version", never the data. */
    const val LOCKED_V = 2
    const val KDF = "pbkdf2-sha256"
    /** Slow on purpose (a few seconds at most on a slow TV box), so guessing passwords from a lost file is slow too. */
    const val ROUNDS = 200_000
    /** The shortest password offered. */
    const val MIN_PASSWORD = 6
    private const val AAD = "The Player backup v2"

    const val NOT_A_BACKUP = "This isn't a backup file of The Player."
    const val WRONG_PASSWORD = "That password doesn't open this backup."

    /** A locked file was read without its password. */
    class NeedsPassword : IllegalArgumentException("This backup is locked with a password.")

    /**
     * The file's text: everything that syncs, each part counted as of [now] (so it wins over older data where it is
     * restored). With a [password] (9.0) it's locked: only the date, version and device stay readable.
     */
    fun make(s: AppState, device: String, version: String, now: Long, password: String? = null, rounds: Int = ROUNDS): String {
        val snap = SyncMerge.snapshot(SyncMerge.touchAll(s, now), device)
            // (Not a device: restoring it doesn't add one to the linked devices.)
            .copy(deviceId = "", kids = null)
            // (11.3) The PIN isn't left readable in a file anybody can open: only a locked one has it.
            .let { if (password.isNullOrEmpty()) it.copy(parts = it.parts - "${SyncMerge.SET}|pin") else it }
        val open = BackupFile(app = BackupFile.APP, kind = BackupFile.KIND, made = now, version = version, device = device, snapshot = snap)
        val text = json.encodeToString(BackupFile.serializer(), open)
        if (password.isNullOrEmpty()) return text
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(pbkdf2(password, salt, rounds), "AES"), javax.crypto.spec.GCMParameterSpec(128, iv))
        c.updateAAD(AAD.toByteArray())
        val sealed = iv + c.doFinal(text.toByteArray())
        val lock = BackupLock(KDF, rounds, B64.encode(salt), B64.encode(sealed))
        return json.encodeToString(BackupFile.serializer(), open.copy(v = LOCKED_V, snapshot = SyncSnapshot(), lock = lock))
    }

    /** The file's outside (when and where it was made, whether it's locked), without its password. */
    fun outside(text: String): BackupFile {
        val b = try {
            json.decodeFromString(BackupFile.serializer(), text.trim().removePrefix("\uFEFF"))
        } catch (e: Exception) {
            throw IllegalArgumentException(NOT_A_BACKUP)
        }
        if (b.app != BackupFile.APP || b.kind != BackupFile.KIND) throw IllegalArgumentException(NOT_A_BACKUP)
        if (b.v > LOCKED_V || (b.v == LOCKED_V && b.lock?.kdf != KDF)) {
            throw IllegalArgumentException("This backup was made by a newer version of The Player: update the app first.")
        }
        return b
    }

    fun isLocked(b: BackupFile) = b.v == LOCKED_V && b.lock != null

    /**
     * Reads a backup file; throws IllegalArgumentException with a plain reason when it isn't one, [NeedsPassword]
     * when it's locked and no [password] is given, and [WRONG_PASSWORD] when the password doesn't open it. A
     * locked file comes back unlocked (as the file was before it was locked).
     */
    fun read(text: String, password: String? = null): BackupFile {
        val b = outside(text)
        if (!isLocked(b)) return b
        if (password.isNullOrEmpty()) throw NeedsPassword()
        val lock = b.lock!!
        val plain = try {
            val sealed = B64.decode(lock.data)
            val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            c.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(pbkdf2(password, B64.decode(lock.salt), lock.rounds.coerceIn(1, 10_000_000)), "AES"),
                javax.crypto.spec.GCMParameterSpec(128, sealed, 0, 12),
            )
            c.updateAAD(AAD.toByteArray())
            String(c.doFinal(sealed, 12, sealed.size - 12))
        } catch (e: Exception) {
            throw IllegalArgumentException(WRONG_PASSWORD)
        }
        val inner = outside(plain)
        if (isLocked(inner)) throw IllegalArgumentException(NOT_A_BACKUP)
        return inner
    }

    /** The unlocked file's text (what [read] opened), to restore without asking for the password again. */
    fun text(b: BackupFile): String = json.encodeToString(BackupFile.serializer(), b)

    private val random = java.security.SecureRandom()

    /** PBKDF2-HMAC-SHA256, 32 bytes (by hand: Android's own needs API 26, the app runs from 24). */
    internal fun pbkdf2(password: String, salt: ByteArray, rounds: Int): ByteArray {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(password.toByteArray(Charsets.UTF_8).let { if (it.isEmpty()) ByteArray(1) else it }, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val t = u.copyOf()
        for (i in 1 until rounds) {
            u = mac.doFinal(u)
            for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
        }
        return t
    }

    /** [s] with the backup merged in, and the playlists it removed here (their saved copies can go). */
    fun restore(s: AppState, b: BackupFile, now: Long): Pair<AppState, List<String>> = SyncMerge.merge(s, b.snapshot, now)

    /**
     * "3 playlists, 2 add-ons" for the message after a restore, and before it: what comes back into [s] (11.3; playlists
     * from a file were counted too, though only their names are in the backup).
     */
    fun summary(b: BackupFile, s: AppState = AppState()): String {
        val come = SyncMerge.arriving(s, b.snapshot)
        val n = come.size
        val addons = b.snapshot.parts["${SyncMerge.SET}|addons"]?.json?.let { (it as? kotlinx.serialization.json.JsonArray)?.size } ?: 0
        val favorites = b.snapshot.parts.filterKeys { it.startsWith("${SyncMerge.FAV}|") && it.substringAfter('|').substringBefore('@') in come }.values.sumOf { it.ids?.size ?: 0 }
        return listOfNotNull(
            "$n playlist${if (n == 1) "" else "s"}",
            if (favorites > 0) "$favorites favorite${if (favorites == 1) "" else "s"}" else null,
            if (addons > 0) "$addons add-on${if (addons == 1) "" else "s"}" else null,
        ).joinToString(", ")
    }

    /** (11.3) Said with the summary when some playlists of [b] don't come back into [s]; "" when all do. */
    fun leftOut(b: BackupFile, s: AppState = AppState()): String {
        val come = SyncMerge.arriving(s, b.snapshot)
        val files = b.snapshot.playlists.count { it.playlist.id !in come && it.playlist.type == SourceType.M3U_FILE && !it.playlist.isCombined }
        return when (files) {
            0 -> ""
            1 -> "1 playlist from a file isn't in the backup: add the file again, or copy it with Your devices."
            else -> "$files playlists from a file aren't in the backup: add the files again, or copy them with Your devices."
        }
    }

    /** "ThePlayer-backup-2026-11-15.json" */
    fun fileName(now: Long): String = "ThePlayer-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now)) + ".json"
}

/** Plain Base64 (RFC 4648), as java.util.Base64 needs API 26 and android.util's isn't there in plain tests. */
internal object B64 {
    private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val back = IntArray(128) { -1 }.also { t -> ABC.forEachIndexed { i, c -> t[c.code] = i } }

    fun encode(b: ByteArray): String {
        val sb = StringBuilder((b.size + 2) / 3 * 4)
        var i = 0
        while (i < b.size) {
            val n = (b[i].toInt() and 0xff shl 16) or
                ((if (i + 1 < b.size) b[i + 1].toInt() and 0xff else 0) shl 8) or
                (if (i + 2 < b.size) b[i + 2].toInt() and 0xff else 0)
            sb.append(ABC[n shr 18 and 63]).append(ABC[n shr 12 and 63])
            sb.append(if (i + 1 < b.size) ABC[n shr 6 and 63] else '=')
            sb.append(if (i + 2 < b.size) ABC[n and 63] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(s: String): ByteArray {
        val clean = s.filterNot { it == '=' || it.isWhitespace() }
        val out = java.io.ByteArrayOutputStream(clean.length * 3 / 4)
        var buf = 0
        var bits = 0
        for (c in clean) {
            val v = if (c.code < 128) back[c.code] else -1
            if (v < 0) throw IllegalArgumentException("not Base64")
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write(buf shr bits and 0xff)
            }
        }
        return out.toByteArray()
    }
}
