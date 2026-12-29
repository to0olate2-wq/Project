package app.falak.player.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Compact binary caches for the playlist and the guide. Reading them is several times faster
 * than JSON and needs far less memory, so a big playlist opens almost instantly.
 * Repeated strings (groups, user agents, catch-up types) are stored once in a string table.
 */
object Store {
    private const val PLAYLIST_MAGIC = 0x54504C31 // "TPL1"
    private const val GUIDE_MAGIC = 0x54504731 // "TPG1"
    private const val VERSION = 1
    /** 2: the guide also records which channels it was matched for ([GuideCache.scope]). */
    private const val GUIDE_VERSION = 3 // 3 (8.71): programme tags, channel logos

    // ---- playlist ----

    fun writePlaylist(file: File, cache: PlaylistCache) {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 256 * 1024)).use { out ->
            out.writeInt(PLAYLIST_MAGIC)
            out.writeInt(VERSION)
            out.writeLong(cache.savedAt)
            str(out, cache.epgUrl)
            str(out, cache.serverTz)
            val table = Pool()
            for (ch in cache.channels) {
                table.add(ch.group); table.add(ch.userAgent); table.add(ch.referrer); table.add(ch.catchupType)
            }
            out.writeInt(table.list.size)
            for (s in table.list) str(out, s)
            out.writeInt(cache.channels.size)
            for (ch in cache.channels) {
                str(out, ch.id)
                str(out, ch.name)
                out.writeInt(table.idOf(ch.group))
                str(out, ch.url)
                str(out, ch.logo)
                str(out, ch.tvgId)
                out.writeByte(ch.kind.ordinal)
                out.writeInt(table.idOf(ch.userAgent))
                out.writeInt(table.idOf(ch.referrer))
                str(out, ch.seriesId)
                str(out, ch.info)
                out.writeLong(ch.added)
                str(out, ch.rating)
                out.writeShort(ch.catchupDays)
                out.writeInt(table.idOf(ch.catchupType))
                str(out, ch.catchupSource)
            }
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) throw IOException("Can't save the playlist cache")
        }
    }

    /**
     * (8.67) Reads the saved copy with all the processor's cores: one quick pass finds where each part of the
     * list starts, then the parts are read side by side (on a TV box with four slow cores, reading 300,000
     * entries one by one took over 6 s). Anything unexpected falls back to the plain reader, so a saved copy
     * is never thrown away because of this.
     */
    fun readPlaylist(file: File, parts: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)): PlaylistCache =
        try {
            readPlaylistParallel(file, parts)
        } catch (e: Throwable) {
            if (e is OutOfMemoryError) throw e
            app.falak.player.data.Caught.note("reading a saved playlist", e)
            readPlaylistPlain(file)
        }

    internal fun readPlaylistParallel(file: File, parts: Int, parallelFrom: Int = PARALLEL_FROM): PlaylistCache =
        java.io.RandomAccessFile(file, "r").use { raf ->
            val size = raf.length()
            if (size > Int.MAX_VALUE) return readPlaylistPlain(file)
            val buf = raf.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, size)
            if (buf.getInt() != PLAYLIST_MAGIC || buf.getInt() != VERSION) throw IOException("Old cache format")
            val savedAt = buf.getLong()
            val epgUrl = str(buf)
            val serverTz = str(buf)
            val table = Array(buf.getInt()) { str(buf) }
            val n = buf.getInt()
            if (n < 0) throw IOException("Corrupt cache")
            val count = if (n < parallelFrom) 1 else parts
            // Where each part starts: entries are skipped over (lengths only), nothing is built.
            val per = (n + count - 1) / maxOf(count, 1)
            val starts = IntArray(count)
            val scan = buf.duplicate()
            for (i in 0 until n) {
                if (per > 0 && i % per == 0) starts[i / per] = scan.position()
                skipEntry(scan)
            }
            if (scan.position().toLong() != size) throw IOException("Corrupt cache")
            val out = arrayOfNulls<List<Channel>>(count)
            val errors = arrayOfNulls<Throwable>(count)
            val threads = (0 until count).map { part ->
                Thread {
                    try {
                        val b = buf.duplicate()
                        b.position(starts[part])
                        val from = part * per
                        val until = minOf(n, from + per)
                        out[part] = List(maxOf(0, until - from)) { entry(b, table) }
                    } catch (e: Throwable) {
                        errors[part] = e
                    }
                }.apply { start() }
            }
            threads.forEach { it.join() }
            errors.firstOrNull { it != null }?.let { throw it }
            val list = ArrayList<Channel>(n)
            for (l in out) list.addAll(l ?: throw IOException("Corrupt cache"))
            PlaylistCache(list, epgUrl, serverTz, savedAt)
        }

    /** Below this many entries the list is read in one go (starting threads would cost more than it saves). */
    private const val PARALLEL_FROM = 20_000

    private fun entry(b: java.nio.ByteBuffer, table: Array<String>): Channel {
        val kinds = KINDS
        return Channel(
            id = str(b),
            name = str(b),
            group = table[b.getInt()],
            url = str(b),
            logo = str(b),
            tvgId = str(b),
            kind = kinds[b.get().toInt()],
            userAgent = table[b.getInt()],
            referrer = table[b.getInt()],
            seriesId = str(b),
            info = str(b),
            added = b.getLong(),
            rating = shared(str(b)),
            catchupDays = b.getShort().toInt(),
            catchupType = table[b.getInt()],
            catchupSource = str(b),
        )
    }

    private val KINDS = Kind.entries.toTypedArray()

    /**
     * (8.81) Short texts that repeat across a big playlist (ratings: "7.5" on thousands of titles), kept once: 8.8 MB
     * of the 238,000-item test playlist's memory were copies of the same few hundred ratings.
     */
    private val sharedTexts = java.util.concurrent.ConcurrentHashMap<String, String>()

    internal fun shared(s: String): String {
        if (s.isEmpty() || s.length > 8) return s
        sharedTexts[s]?.let { return it }
        if (sharedTexts.size > 10_000) return s
        return sharedTexts.putIfAbsent(s, s) ?: s
    }

    /** Moves past one entry (see [writePlaylist]: 9 strings and 27 bytes of numbers). */
    private fun skipEntry(b: java.nio.ByteBuffer) {
        skipStr(b); skipStr(b) // id, name
        b.position(b.position() + 4) // group
        skipStr(b); skipStr(b); skipStr(b) // url, logo, tvg-id
        b.position(b.position() + 1 + 4 + 4) // kind, user agent, referrer
        skipStr(b); skipStr(b) // series id, info
        b.position(b.position() + 8) // added
        skipStr(b) // rating
        b.position(b.position() + 2 + 4) // catch-up days, type
        skipStr(b) // catch-up source
    }

    private fun skipStr(b: java.nio.ByteBuffer) {
        val n = b.getInt()
        if (n < 0 || n > 8_000_000) throw IOException("Corrupt cache")
        b.position(b.position() + n)
    }

    private fun str(b: java.nio.ByteBuffer): String {
        val n = b.getInt()
        if (n == 0) return ""
        if (n < 0 || n > 8_000_000) throw IOException("Corrupt cache")
        var a = buffers.get()
        if (a == null || a.size < n) {
            a = ByteArray(maxOf(n, 1024))
            if (n <= 64 * 1024) buffers.set(a)
        }
        b.get(a, 0, n)
        return String(a, 0, n, Charsets.UTF_8)
    }

    /** The saved copy read entry by entry (the way before 8.67, and the fallback). */
    fun readPlaylistPlain(file: File): PlaylistCache =
        DataInputStream(BufferedInputStream(file.inputStream(), 256 * 1024)).use { inp ->
            if (inp.readInt() != PLAYLIST_MAGIC || inp.readInt() != VERSION) throw IOException("Old cache format")
            val savedAt = inp.readLong()
            val epgUrl = str(inp)
            val serverTz = str(inp)
            val table = Array(inp.readInt()) { str(inp) }
            val kinds = Kind.entries
            val n = inp.readInt()
            val list = ArrayList<Channel>(n)
            repeat(n) {
                list += Channel(
                    id = str(inp),
                    name = str(inp),
                    group = table[inp.readInt()],
                    url = str(inp),
                    logo = str(inp),
                    tvgId = str(inp),
                    kind = kinds[inp.readByte().toInt()],
                    userAgent = table[inp.readInt()],
                    referrer = table[inp.readInt()],
                    seriesId = str(inp),
                    info = str(inp),
                    added = inp.readLong(),
                    rating = shared(str(inp)),
                    catchupDays = inp.readShort().toInt(),
                    catchupType = table[inp.readInt()],
                    catchupSource = str(inp),
                )
            }
            PlaylistCache(list, epgUrl, serverTz, savedAt)
        }

    /**
     * Only the groups of a saved playlist and how many items each has, per kind, in playlist
     * order. Streams through the file without building the entries, so it is cheap even for
     * very big playlists (used by the phone page that shows and hides groups).
     */
    fun readGroups(file: File): Map<Kind, LinkedHashMap<String, Int>> =
        DataInputStream(BufferedInputStream(file.inputStream(), 256 * 1024)).use { inp ->
            if (inp.readInt() != PLAYLIST_MAGIC || inp.readInt() != VERSION) throw IOException("Old cache format")
            inp.readLong()
            skipStr(inp) // guide link
            skipStr(inp) // server time zone
            val table = Array(inp.readInt()) { str(inp) }
            val kinds = Kind.entries
            val out = kinds.associateWith { LinkedHashMap<String, Int>() }
            repeat(inp.readInt()) {
                skipStr(inp) // id
                skipStr(inp) // name
                val group = table[inp.readInt()]
                skipStr(inp) // url
                skipStr(inp) // logo
                skipStr(inp) // tvg-id
                val kind = kinds[inp.readByte().toInt()]
                skip(inp, 8) // user agent, referrer
                skipStr(inp) // series id
                skipStr(inp) // info
                skip(inp, 8) // added
                skipStr(inp) // rating
                skip(inp, 2 + 4) // catch-up days, type
                skipStr(inp) // catch-up source
                val m = out.getValue(kind)
                m[group] = (m[group] ?: 0) + 1
            }
            out
        }

    // ---- guide ----

    fun writeGuide(file: File, cache: GuideCache) {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 256 * 1024)).use { out ->
            out.writeInt(GUIDE_MAGIC)
            out.writeInt(GUIDE_VERSION)
            out.writeLong(cache.savedAt)
            out.writeInt(cache.matched)
            out.writeInt(cache.total)
            out.writeInt(cache.programs.size)
            for ((key, list) in cache.programs) {
                str(out, key)
                out.writeInt(list.size)
                for (p in list) {
                    out.writeLong(p.start)
                    // The length in seconds; negative = a film (8.44), so copies saved before still read.
                    val secs = ((p.stop - p.start) / 1000).toInt().coerceAtLeast(1)
                    out.writeInt(if (p.film) -secs else secs)
                    str(out, p.title)
                    str(out, p.desc)
                    str(out, p.tag)
                }
            }
            out.writeInt(cache.channels.size)
            for (c in cache.channels) {
                str(out, c.id)
                str(out, c.name)
                str(out, c.source)
                str(out, c.icon)
            }
            out.writeInt(cache.scope.size)
            for (k in cache.scope) str(out, k)
            out.writeInt(cache.logos.size)
            for ((k, v) in cache.logos) {
                str(out, k)
                str(out, v)
            }
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) throw IOException("Can't save the guide cache")
        }
    }

    /**
     * Reads the saved guide. With [only], programmes of other channels (hidden groups) are
     * skipped without being loaded, so they cost no memory.
     */
    /**
     * (8.81) Read through a read-only mapping of the file: the programmes' descriptions stay in it ([GuideText.Mapped],
     * read when shown; they were half of the app's memory on a big playlist), and each title is kept once however
     * many programmes and channels share it.
     */
    fun readGuide(file: File, only: Set<String>? = null): GuideCache {
        val map = java.io.RandomAccessFile(file, "r").use { raf ->
            raf.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, raf.length())
        }
        val text = GuideText.Mapped(map)
        val b = map.duplicate()
        fun s(): String = str(b)
        fun skipS() {
            val n = b.int
            if (n < 0 || n > 8_000_000) throw IOException("Corrupt cache")
            b.position(b.position() + n)
        }
        if (b.int != GUIDE_MAGIC || b.int != GUIDE_VERSION) throw IOException("Old guide format")
        val savedAt = b.long
        b.int // matched: worked out again below, for the channels actually read
        val total = b.int
        val keys = b.int
        val programs = HashMap<String, List<Program>>(keys * 2)
        val tags = HashMap<String, String>()
        val titles = HashMap<String, String>()
        repeat(keys) {
            val key = s()
            val n = b.int
            if (only != null && key !in only) {
                repeat(n) {
                    b.position(b.position() + 12)
                    skipS()
                    skipS()
                    skipS()
                }
                return@repeat
            }
            val list = ArrayList<Program>(n)
            repeat(n) {
                val start = b.long
                val secs = b.int
                val stop = start + kotlin.math.abs(secs) * 1000L
                val title = s().let { t -> if (t.isEmpty()) "" else titles.getOrPut(t) { t } }
                val at = b.position()
                val len = b.int
                if (len < 0 || len > 8_000_000) throw IOException("Corrupt cache")
                b.position(at + 4 + len)
                val tag = s().let { t -> if (t.isEmpty()) "" else tags.getOrPut(t) { t } }
                list += Program.mapped(start, stop, title, if (len == 0) GuideText.EMPTY else text, if (len == 0) -1 else at, secs < 0, tag)
            }
            // (11.7) A guide saved before 11.7 may still have programmes over each other.
            programs[key] = GuideOverlaps.clear(list)
        }
        val chans = b.int
        val channels = ArrayList<GuideChannel>(chans)
        repeat(chans) { channels += GuideChannel(s(), s(), s(), s()) }
        val scopeSize = b.int
        val scope = HashSet<String>(scopeSize * 2)
        repeat(scopeSize) { scope += s() }
        val logoCount = b.int
        val logos = HashMap<String, String>(logoCount * 2)
        repeat(logoCount) {
            val k = s()
            val v = s()
            if (only == null || k in only) logos[k] = v
        }
        return GuideCache(savedAt, programs, programs.count { it.value.isNotEmpty() }, if (only != null) only.size else total, channels, scope, logos)
    }

    // ---- helpers ----

    /** Length-prefixed UTF-8 (writeUTF is limited to 64 KB and uses modified UTF-8). */
    private fun str(out: DataOutputStream, s: String) {
        if (s.isEmpty()) {
            out.writeInt(0)
            return
        }
        val b = s.toByteArray(Charsets.UTF_8)
        out.writeInt(b.size)
        out.write(b)
    }

    private fun skip(inp: DataInputStream, n: Int) {
        var left = n
        while (left > 0) {
            val k = inp.skipBytes(left)
            if (k <= 0) {
                inp.readByte() // at least one byte, or EOFException on a cut-off file
                left--
            } else {
                left -= k
            }
        }
    }

    private fun skipStr(inp: DataInputStream) {
        val n = inp.readInt()
        if (n < 0 || n > 8_000_000) throw IOException("Corrupt cache")
        skip(inp, n)
    }

    /** One reusable read buffer per thread: a big playlist has over a million strings to read. */
    private val buffers = ThreadLocal<ByteArray>()

    private fun str(inp: DataInputStream): String {
        val n = inp.readInt()
        if (n == 0) return ""
        if (n < 0 || n > 8_000_000) throw IOException("Corrupt cache")
        var b = buffers.get()
        if (b == null || b.size < n) {
            b = ByteArray(maxOf(n, 1024))
            if (n <= 64 * 1024) buffers.set(b) // don't keep a rare huge one
        }
        inp.readFully(b, 0, n)
        return String(b, 0, n, Charsets.UTF_8)
    }

    private class Pool {
        val list = ArrayList<String>()
        private val ids = HashMap<String, Int>()
        fun add(s: String) {
            if (s !in ids) {
                ids[s] = list.size
                list += s
            }
        }
        fun idOf(s: String): Int = ids[s] ?: 0
    }
}
