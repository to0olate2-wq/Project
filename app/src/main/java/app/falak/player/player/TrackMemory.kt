package app.falak.player.player

import android.content.Context
import app.falak.player.data.languageNameOf
import app.falak.player.data.localeOf
import java.util.Locale

/**
 * The audio and subtitle tracks picked by hand in the player, remembered per channel, film or
 * series (an episode's choice carries to the next ones), so they come back by themselves next
 * time. Kept on this device; the 400 most recent.
 *
 * A choice is stored as "lang:ar" (the track's language), "name:Arabic 5.1" (its name, when it
 * has no language) or "off" (subtitles off).
 *
 * (11.7) What was picked last on any live channel, and on any film or series, is kept too ([ALL_LIVE], [ALL_VOD]): with
 * "Same subtitles and audio on all…" on (Sound & subtitles), that is used everywhere ([wanted]).
 */
class TrackMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tracks", Context.MODE_PRIVATE)

    class Choice(val audio: String?, val text: String?)

    fun get(key: String): Choice? {
        val raw = prefs.getString(key, null) ?: return null
        val parts = raw.split(SEP)
        if (parts.size < 3) return null
        return Choice(parts[1].ifEmpty { null }, parts[2].ifEmpty { null })
    }

    fun setAudio(key: String, value: String) = put(key, value, null)

    fun setText(key: String, value: String) = put(key, null, value)

    private fun put(key: String, audio: String?, text: String?) {
        val old = get(key)
        val a = audio ?: old?.audio.orEmpty()
        val t = text ?: old?.text.orEmpty()
        val edit = prefs.edit().putString(key, listOf(System.currentTimeMillis().toString(), a, t).joinToString(SEP))
        // Oldest ones out.
        val all = prefs.all.filterKeys { it != ALL_LIVE && it != ALL_VOD }
        if (all.size > MAX) {
            all.entries
                .sortedBy { (it.value as? String)?.substringBefore(SEP)?.toLongOrNull() ?: 0L }
                .take(all.size - MAX + 50)
                .forEach { edit.remove(it.key) }
        }
        edit.apply()
    }

    companion object {
        private const val SEP = "\u001F"
        private const val MAX = 400
        const val ALL_LIVE = "all|live"
        const val ALL_VOD = "all|vod"

        /** What to look for: [own] (this title's), or with [same] what was picked last anywhere. Auto captions stay a channel's own. */
        fun wanted(own: Choice?, all: Choice?, same: Boolean): Choice? {
            if (!same || all == null) return own
            return Choice(all.audio ?: own?.audio, if (own?.text == "auto") own.text else all.text ?: own?.text)
        }
    }
}

/** Finding the remembered track among what a stream offers. */
object TrackMatch {
    /** What to remember for a track: its language if it has one, else its name. */
    fun valueFor(language: String?, name: String): String {
        val lang = language?.trim()?.takeIf { it.isNotEmpty() && it != "und" && it != "zxx" }
        return if (lang != null) "lang:$lang" else "name:${name.trim()}"
    }

    /** "ar", "ara" and "arb" are all Arabic; "en", "eng" English… */
    fun sameLanguage(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val x = a.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        val y = b.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        if (x == y) return true
        return iso3(x) != null && iso3(x) == iso3(y)
    }

    private fun iso3(code: String): String? = try {
        // ISO 639-2 bibliographic codes some streams use, mapped to the terminology ones.
        val c = when (code) {
            "ger" -> "deu"
            "fre" -> "fra"
            "dut" -> "nld"
            "chi" -> "zho"
            "per" -> "fas"
            "arb" -> "ara"
            else -> code
        }
        if (c.length == 3) c else localeOf(c).isO3Language.ifEmpty { null }
    } catch (e: Exception) {
        null
    }

    /**
     * The index of the track to pick among [tracks] (language or null, name), or -1. A saved
     * language also matches a track whose name says it ("Arabic", "[ara]") when the stream gives
     * no language codes (VLC lists names).
     */
    fun pick(saved: String, tracks: List<Pair<String?, String>>): Int {
        when {
            saved.startsWith("lang:") -> {
                val lang = saved.removePrefix("lang:")
                tracks.indexOfFirst { sameLanguage(it.first, lang) }.let { if (it >= 0) return it }
                val words = languageWords(lang)
                if (words.isEmpty()) return -1
                return tracks.indexOfFirst { (_, name) ->
                    val n = name.lowercase(Locale.ROOT)
                    words.any { w -> Regex("(^|[^a-z])" + Regex.escape(w) + "([^a-z]|$)").containsMatchIn(n) }
                }
            }
            saved.startsWith("name:") -> {
                val name = saved.removePrefix("name:")
                return tracks.indexOfFirst { it.second.trim().equals(name, ignoreCase = true) }
            }
            else -> return -1
        }
    }

    /**
     * (11.7) What to remember of a pick for every title: its language. VLC gives names only ("Track 2 - [Arabic]"), and
     * the number in front is another one elsewhere.
     */
    fun valueForAll(value: String): String {
        val name = value.takeIf { it.startsWith("name:") }?.removePrefix("name:") ?: return value
        val inside = Regex("\\[([^\\]]+)]\\s*$").find(name)?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT) ?: return value
        val code = languages.entries.firstOrNull { it.value == inside || it.key == inside }?.key ?: twoLetters(inside) ?: return value
        return "lang:$code"
    }

    /**
     * (11.7) Subtitles picked for every title: the same ones ([pick]); when the pick had no language, the ones in
     * [lang]; else the first that don't say their language. Never ones in another language (a channel's closed
     * captions are English when they don't say).
     */
    fun pickForAll(saved: String, tracks: List<Pair<String?, String>>, lang: String): Int {
        pick(saved, tracks).let { if (it >= 0) return it }
        if (saved.startsWith("name:")) pick("lang:$lang", tracks).let { if (it >= 0) return it }
        val captions = !saved.startsWith("lang:") || sameLanguage(saved.removePrefix("lang:"), "en")
        return tracks.indexOfFirst { (code, name) ->
            (code.isNullOrBlank() || code == "und" || code == "zxx") && !saysLanguage(name) &&
                (captions || !name.trim().startsWith("closed captions", ignoreCase = true))
        }
    }

    /**
     * (11.7) Subtitles nobody picked, when they are needed: the ones in [lang], unless the sound ([audio]) is in it
     * already. A sound that doesn't say its language is taken for English (most of what comes untagged), and closed
     * captions for the sound's own words. -1: none.
     */
    fun needed(tracks: List<Pair<String?, String>>, audio: Pair<String?, String>?, lang: String): Int {
        val untold = audio == null || ((audio.first.isNullOrBlank() || audio.first == "und") && !saysLanguage(audio.second))
        if (if (untold) sameLanguage(lang, "en") else pick("lang:$lang", listOf(audio!!)) >= 0) return -1
        val at = pick("lang:$lang", tracks)
        return if (at >= 0 && untold && tracks[at].second.trim().startsWith("closed captions", ignoreCase = true)) -1 else at
    }

    /** Two-letter code → its English name in small letters. */
    private val languages: Map<String, String> by lazy {
        Locale.getISOLanguages().filter { it.length == 2 }.associateWith { languageNameOf(it, Locale.ENGLISH).lowercase(Locale.ROOT) }
    }

    /** "ara" → "ar"; null when it is no language's code. */
    private fun twoLetters(code: String): String? {
        val three = iso3(code) ?: return null
        return languages.keys.firstOrNull { l -> runCatching { localeOf(l).isO3Language }.getOrNull() == three }
    }

    private fun saysLanguage(name: String): Boolean {
        val words = name.lowercase(Locale.ROOT).split(Regex("[^\\p{L}]+")).toSet()
        return '[' in name || languages.values.any { it in words }
    }

    /** "Arabic", "Track 2" or null (nothing picked, or off) for a remembered value. */
    fun shown(value: String?): String? = when {
        value == null || value == "off" || value == "auto" -> null
        value.startsWith("lang:") -> value.removePrefix("lang:").substringBefore('-').let { languageNameOf(twoLetters(it) ?: it, Locale.ENGLISH) }
        else -> value.removePrefix("name:")
    }

    /** "ar" (or "ara") → ["arabic", "ara", "ar"]. */
    private fun languageWords(lang: String): List<String> {
        val code = lang.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        val three = iso3(code)
        // Names come from the two-letter code ("eng" alone isn't known everywhere).
        val two = if (code.length == 2) code else Locale.getISOLanguages().firstOrNull { l -> runCatching { localeOf(l).isO3Language }.getOrNull() == three }
        val name = two?.let { languageNameOf(it, Locale.ENGLISH).lowercase(Locale.ROOT) }?.takeIf { it.isNotBlank() && it != two }
        return listOfNotNull(name, three, two, code.takeIf { it.length >= 2 }).distinct()
    }
}
