package app.falak.player.data

import java.io.BufferedReader

class M3uResult(val channels: List<Channel>, val epgUrl: String)

/** Streaming M3U / M3U8 (extended) playlist parser. */
object M3uParser {
    private val attrRegex = Regex("([\\w-]+)\\s*=\\s*\"([^\"]*)\"")

    /** [reuse] keeps identical entries from a previous load (see [Reuse]); [progress] gets the count every 1,000. */
    fun parse(reader: BufferedReader, reuse: Reuse = Reuse.NONE, progress: ((Int) -> Unit)? = null): M3uResult {
        val out = ArrayList<Channel>()
        val ids = HashSet<String>()
        // Groups, user agents and catch-up types repeat on thousands of lines: keep one copy of each.
        val pool = HashMap<String, String>()
        fun shared(s: String): String = if (s.isEmpty()) "" else pool.getOrPut(s) { s }
        var epgUrl = ""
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
                        epgUrl = (a["url-tvg"] ?: a["x-tvg-url"] ?: a["tvg-url"] ?: "")
                            .split(',').first().trim()
                        headerCatchup = a.filterKeys { it.startsWith("catchup") || it == "timeshift" }
                    }
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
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
                        val name = title.ifBlank { attrs["tvg-name"].orEmpty() }
                            .ifBlank { line.substringAfterLast('/') }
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
                        val cuType = shared((cu["catchup"] ?: cu["catchup-type"]).orEmpty().lowercase())
                        val cuDays = (cu["catchup-days"] ?: cu["timeshift"] ?: cu["tvg-rec"])?.toIntOrNull()
                            ?: if (cuType.isNotEmpty()) 1 else 0
                        out += reuse.of(Channel(
                            id = id, name = name, group = group, url = line,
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
        return M3uResult(out, epgUrl)
    }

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
