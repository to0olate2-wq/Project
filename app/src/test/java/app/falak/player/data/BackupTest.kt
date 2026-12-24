package app.falak.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val t0 = 1_700_000_000_000L

    private fun phone(): AppState {
        val p = Playlist("p1", "Home TV", SourceType.XTREAM, "http://host:8080", username = "ahmed", password = "s3cret")
        return AppState(
            playlists = listOf(p),
            favorites = mapOf("p1" to listOf("c1", "c2")),
            settings = Settings(addons = listOf("https://torrentio.example/manifest.json"), audioLang = "ar"),
        )
    }

    @Test
    fun everythingComesBackOnANewPhone() {
        val text = Backup.make(phone(), "Pixel 8", "8.28", t0)
        val b = Backup.read(text)
        assertEquals("Pixel 8", b.device)
        assertEquals("1 playlist, 2 favorites, 1 add-on", Backup.summary(b))
        val (fresh, removed) = Backup.restore(AppState(), b, t0 + 60_000)
        assertTrue(removed.isEmpty())
        val p = fresh.playlists.single()
        assertEquals("Home TV", p.name)
        // The login comes back too (the file says so where it's made).
        assertEquals("s3cret", p.password)
        assertEquals(listOf("c1", "c2"), fresh.favorites[p.id])
        assertEquals(listOf("https://torrentio.example/manifest.json"), fresh.settings.addons)
        assertEquals("ar", fresh.settings.audioLang)
        // Not a linked device.
        assertTrue(fresh.sync.peers.isEmpty())
    }

    @Test
    fun whatChangedHereSinceStays() {
        val b = Backup.read(Backup.make(phone(), "Pixel 8", "8.28", t0))
        val (once, _) = Backup.restore(AppState(), b, t0 + 1_000)
        // A favorite added after the backup, then the backup restored again: the newer list stays.
        val later = once.copy(
            favorites = mapOf(once.playlists.single().id to listOf("c1", "c2", "c3")),
            sync = once.sync.copy(stamps = once.sync.stamps + ("${SyncMerge.FAV}|${once.playlists.single().id}" to t0 + 5_000)),
        )
        val (again, _) = Backup.restore(later, b, t0 + 6_000)
        assertEquals(listOf("c1", "c2", "c3"), again.favorites[again.playlists.single().id])
        assertEquals(1, again.playlists.size)
    }

    /** 11.3: only what comes back is counted, and the PIN isn't in a file anybody can read. */
    @Test
    fun filePlaylistsAndThePin() {
        val file = Playlist("f1", "From a file", SourceType.M3U_FILE, "/data/f1.m3u")
        val s = phone().let { it.copy(playlists = it.playlists + file, favorites = it.favorites + ("f1" to listOf("x")), settings = it.settings.copy(pin = "1234")) }
        val b = Backup.read(Backup.make(s, "Pixel 8", "11.3", t0))
        assertEquals("1 playlist, 2 favorites, 1 add-on", Backup.summary(b))
        assertTrue(Backup.leftOut(b).startsWith("1 playlist from a file"))
        val (fresh, _) = Backup.restore(AppState(), b, t0 + 1)
        assertEquals(1, fresh.playlists.size)
        assertEquals("", fresh.settings.pin)
        // Where the file playlist still is, it counts.
        assertEquals("2 playlists, 3 favorites, 1 add-on", Backup.summary(b, s))
        assertEquals("", Backup.leftOut(b, s))
        // Restoring here doesn't take the PIN away; a locked file has it.
        assertEquals("1234", Backup.restore(s, b, t0 + 1).first.settings.pin)
        val locked = Backup.read(Backup.make(s, "Pixel 8", "11.3", t0, password = "open sesame", rounds = 10), "open sesame")
        assertEquals("1234", Backup.restore(AppState(), locked, t0 + 1).first.settings.pin)
    }

    @Test
    fun notABackup() {
        for (text in listOf("", "{}", "hello", """{"app":"Other","kind":"backup"}""", """{"app":"The Player","kind":"backup","v":9}""")) {
            val failed = try {
                Backup.read(text)
                false
            } catch (e: IllegalArgumentException) {
                true
            }
            assertTrue(text, failed)
        }
        assertEquals("ThePlayer-backup-2023-11-14.json", Backup.fileName(t0))
    }

    /** 9.0: an optional password locks the file; files without one read as before. */
    @Test
    fun aPasswordLocksTheFile() {
        val text = Backup.make(phone(), "Pixel 8", "9.0", t0, password = "open sesame", rounds = 1_000)
        // Nothing of the playlists is readable in the file; when and where it was made still is.
        for (secret in listOf("s3cret", "ahmed", "Home TV", "host:8080", "torrentio")) assertFalse(secret, text.contains(secret))
        val outside = Backup.outside(text)
        assertTrue(Backup.isLocked(outside))
        assertEquals("Pixel 8", outside.device)
        assertEquals(t0, outside.made)
        // The Player before 9.0 reads v 2 as "made by a newer version" (it checked v > 1).
        assertEquals(Backup.LOCKED_V, outside.v)

        assertFailsWith(Backup.NeedsPassword().message!!) { Backup.read(text) }
        assertFailsWith(Backup.WRONG_PASSWORD) { Backup.read(text, "open sesame ") }
        val b = Backup.read(text, "open sesame")
        assertFalse(Backup.isLocked(b))
        assertEquals("1 playlist, 2 favorites, 1 add-on", Backup.summary(b))
        // Opened once, it restores from its unlocked text without the password.
        val again = Backup.read(Backup.text(b))
        val (fresh, _) = Backup.restore(AppState(), again, t0 + 60_000)
        assertEquals("s3cret", fresh.playlists.single().password)

        // A file changed on the way doesn't open, even with the password.
        val changed = text.replace(Backup.outside(text).lock!!.data.take(20), "A".repeat(20))
        assertFailsWith(Backup.WRONG_PASSWORD) { Backup.read(changed, "open sesame") }
        // No password: the old open file, readable by every version since 8.28.
        assertEquals(1, Backup.outside(Backup.make(phone(), "Pixel 8", "9.0", t0, password = "")).v)
    }

    @Test
    fun keyMakingMatchesTheJdk() {
        val salt = "salt and pepper".toByteArray()
        for ((pw, rounds) in listOf("password" to 1, "password" to 2, "pässwörd ✓" to 4096)) {
            val jdk = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(javax.crypto.spec.PBEKeySpec(pw.toCharArray(), salt, rounds, 256)).encoded
            assertTrue("$pw $rounds", jdk.contentEquals(Backup.pbkdf2(pw, salt, rounds)))
        }
        val r = java.util.Random(7)
        for (n in 0..40) {
            val bytes = ByteArray(n).also { r.nextBytes(it) }
            val std = java.util.Base64.getEncoder().encodeToString(bytes)
            assertEquals(std, B64.encode(bytes))
            assertTrue(B64.decode(std).contentEquals(bytes))
        }
    }

    private fun assertFailsWith(message: String, block: () -> Unit) {
        try {
            block()
            org.junit.Assert.fail("no error, wanted: $message")
        } catch (e: IllegalArgumentException) {
            assertEquals(message, e.message)
        }
    }
}
