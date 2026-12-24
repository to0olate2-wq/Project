package app.falak.player.data

import java.io.BufferedReader

class M3uResult(
    val channels: List<Channel>,
    /** The guides its first line names, one a line. */
    val epgUrl: String,
    /** (11.3) It has the marks of a playlist (#EXTM3U or #EXTINF); a web page hasn't. */
    val marked: Boolean = true,
)

/** Streaming M3U / M3U8 (extended) playlist parser. */
object M3uParser {
    private val attrRegex = Regex("([\\w-]+)\\s*=\\s*\"([^\"]*)\"")

    /** A comma between two guide links ("http://a.xml,http://b.xml"). */
    private val nextLink = Regex(",(?=\\s*https?://)", RegexOption.IGNORE_CASE)

    /** [reuse] keeps identical entries from a previous load (see [Reuse]); [progress] gets the count every 1,000. */
    fun parse(reader: BufferedReader, reuse: Reuse = Reuse.NONE, progress: ((Int) -> Unit)? = null): M3uResult {
        val out = ArrayList<Channel>()
        val ids = HashSet<String>()
        // Groups, user agents and catch-up types repeat on thousands of lines: keep one copy of each.
        val pool = HashMap<String, String>()
        fun shared(s: String): String = if (s.isEmpty()) "" else pool.getOrPut(s) { s }
        var epgUrl = ""
        var marked = false
        var headerCatchup: Map<String, String> = emptyMap()
        var attrs: Map<String, String> = emptyMap()
        var title = ""
        var extGroup = ""
        var ua = ""
        var ref = ""

        reader.useLines { lines ->
            for (raw in lines) {
                val line = raw.trim().removePrefix("\uFEFF").trim() // some files start with a BOM
                when {
                    line.isEmpty() -> Unit
                    line.startsWith("#EXTM3U", ignoreCase = true) -> {
                        val a = attributes(line)
                        marked = true
                        // (11.3) Every guide named there (only the first was used), and an empty one doesn't hide the next.
                        epgUrl = listOf("url-tvg", "x-tvg-url", "tvg-url").firstNotNullOfOrNull { k -> a[k]?.ifBlank { null } }.orEmpty()
                            .split(nextLink).map { it.trim().trim(',') }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
                        headerCatchup = a.filterKeys { it.startsWith("catchup") || it == "timeshift" }
                    }
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        marked = true
                        val comma = titleComma(line)
                        attrs = attributes(if (comma >= 0) line.substring(0, comma) else line)
                        title = if (comma >= 0) line.substring(comma + 1).trim() else ""
                        extGroup = ""; ua = ""; ref = ""
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> extGroup = line.substring(8).trim()
                    line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                        val opt = line.substring(11).trim()
                        when {
                            opt.startsWith("http-user-agent=", true) -> ua = opt.substringAfter('=').trim()
                            opt.startsWith("http-referrer=", true) ||
                                opt.startsWith("http-referer=", true) -> ref = opt.substringAfter('=').trim()
                        }
                    }
                    line.startsWith("#") -> Unit
                    else -> {
                        // (11.3) Kodi's way of giving a link its own headers: "http://…/a.m3u8|User-Agent=X&Referer=Y".
                        val bar = line.indexOf('|')
                        val told = if (bar > 0 && line.indexOf('=', bar) > 0 && line.startsWith("http", true)) linkHeaders(line.substring(bar + 1)) else emptyMap()
                        val link = if (told.isEmpty()) line else line.substring(0, bar).trim()
                        told["user-agent"]?.let { ua = it }
                        (told["referer"] ?: told["referrer"])?.let { ref = it }
                        val name = title.ifBlank { attrs["tvg-name"].orEmpty() }
                            .ifBlank { link.substringAfterLast('/') }
                        val group = shared(attrs["group-title"].orEmpty().ifBlank { extGroup }.ifBlank { "Uncategorized" })
                        val kind = when {
                            line.contains("/movie/", true) -> Kind.MOVIE
                            line.contains("/series/", true) -> Kind.SERIES
                            else -> Kind.LIVE
                        }
                        val baseId = stableId("$name|$line")
                        var id = baseId
                        var n = 1
                        while (!ids.add(id)) id = baseId + "_" + n++
                        val cu = headerCatchup + attrs.filterKeys { it.startsWith("catchup") || it == "timeshift" || it == "tvg-rec" }
                        // (11.3) The channel's own "0 days" means no replay, whatever the first line says for all of them.
                        val none = (attrs["catchup-days"] ?: attrs["timeshift"] ?: attrs["tvg-rec"])?.trim()?.toIntOrNull() == 0
                        val cuType = if (none) "" else shared((cu["catchup"] ?: cu["catchup-type"]).orEmpty().lowercase())
                        val cuDays = if (none) 0 else (cu["catchup-days"] ?: cu["timeshift"] ?: cu["tvg-rec"])?.toIntOrNull()
                            ?: if (cuType.isNotEmpty()) 1 else 0
                        out += reuse.of(Channel(
                            id = id, name = name, group = group, url = link,
                            logo = attrs["tvg-logo"].orEmpty(), tvgId = attrs["tvg-id"].orEmpty(),
                            kind = kind, userAgent = shared(ua), referrer = shared(ref),
                            catchupDays = if (kind == Kind.LIVE && (cuType.isNotEmpty() || cuDays > 0)) cuDays.coerceAtLeast(1) else 0,
                            catchupType = cuType,
                            catchupSource = cu["catchup-source"].orEmpty(),
                        ))
                        if (progress != null && out.size % 1000 == 0) progress(out.size)
                        attrs = emptyMap(); title = ""; extGroup = ""; ua = ""; ref = ""
                    }
                }
            }
        }
        return M3uResult(out, epgUrl, marked)
    }

    /** (11.3) The text is a web page or an error answer (it starts with "<" or "{"), not a playlist. [reader] stays at its start. */
    fun isPage(reader: BufferedReader): Boolean {
        reader.mark(4_096)
        var c = reader.read()
        var seen = 1
        while (seen < 4_000 && c >= 0 && (c.toChar().isWhitespace() || c == 0xFEFF)) {
            c = reader.read()
            seen++
        }
        reader.reset()
        return c == '<'.code || c == '{'.code
    }

    /** "User-Agent=X&Referer=Y" after a link → its headers by lowercase name (values may be percent-encoded). */
    internal fun linkHeaders(tail: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (part in tail.split('&')) {
            val at = part.indexOf('=')
            if (at <= 0) continue
            val raw = part.substring(at + 1).trim()
            val value = if ('%' !in raw) raw else runCatching { java.net.URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)
            if (value.isNotEmpty()) out[part.substring(0, at).trim().lowercase()] = value
        }
        // Nothing a player sends: the "|" belongs to the link itself.
        return if (out.keys.any { it in LINK_HEADERS }) out else emptyMap()
    }

    private val LINK_HEADERS = setOf("user-agent", "referer", "referrer", "origin", "cookie", "authorization", "accept")

    /**
     * The title starts after the first comma that is not inside a quoted attribute. (10.1) A quote never closed
     * (`group-title="A,Name`) left no such comma and the channel lost its name: then the first comma after the
     * last quote is taken.
     */
    internal fun titleComma(line: String): Int {
        var inQuotes = false
        var lastQuote = -1
        for (i in line.indices) {
            when (line[i]) {
                '"' -> { inQuotes = !inQuotes; lastQuote = i }
                ',' -> if (!inQuotes) return i
            }
        }
        return if (inQuotes) line.indexOf(',', lastQuote + 1) else -1
    }

    private fun attributes(s: String): Map<String, String> =
        attrRegex.findAll(s).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
}
