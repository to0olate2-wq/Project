package app.falak.player.data

/**
 * 9.4: reads the newest release from GitHub's own web pages, for when GitHub's API refuses the app (HTTP 403/429:
 * it answers 60 questions an hour per internet address without a key, and a phone company or a VPN puts many
 * people behind one address). The pages have no such limit. Pure text work, so it is tested on its own.
 *
 * 1. `github.com/<repo>/releases/latest` redirects to `…/releases/tag/<tag>`: [tagOf] reads the tag from that link,
 *    and [notesOf] the release notes from the page itself.
 * 2. `github.com/<repo>/releases/expanded_assets/<tag>` lists the files: [apkOf] finds the APK's link.
 */
object ReleasePage {
    class Apk(val path: String, val name: String, val version: String)

    fun latestUrl(repo: String) = "https://github.com/$repo/releases/latest"
    fun assetsUrl(repo: String, tag: String) = "https://github.com/$repo/releases/expanded_assets/$tag"

    /** "build-569" from ".../releases/tag/build-569" (null when the link isn't a release's page). */
    fun tagOf(url: String): String? =
        Regex("/releases/tag/([^/?#]+)").find(url)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    /** The build number at the end of the tag ("build-569" → 569). */
    fun buildOf(tag: String): Int? = Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull()

    private val APK = Regex("href=\"(/[^\"]+/releases/download/[^\"/]+/(ThePlayer-([^\"/]+?)-build\\d+\\.apk))\"")

    /** The APK's link in the files list. */
    fun apkOf(html: String): Apk? = APK.find(html)?.let { m ->
        Apk(path = m.groupValues[1], name = m.groupValues[2], version = m.groupValues[3])
    }

    /** The release notes as plain text: list items become "- …" lines, tags and entities are taken out. */
    fun notesOf(html: String): String {
        val start = html.indexOf("markdown-body")
        if (start < 0) return ""
        val open = html.indexOf('>', start)
        if (open < 0) return ""
        // The notes are paragraphs and lists only (no nested divs), so the first </div> closes them.
        val end = html.indexOf("</div>", open).takeIf { it > 0 } ?: return ""
        return html.substring(open + 1, end)
            .replace(Regex("<li[^>]*>"), "\n- ")
            .replace(Regex("</p>|<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .let(::unescape)
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun unescape(s: String): String = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&amp;", "&")
}
