package app.falak.player.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * (12.0, the owner: "a button for when the channel's guide is wrong: press it while I watch, it finds the right one and
 * keeps it") What the player's guide button offers: what is on right now on the guide channels whose names are like this
 * channel's, and what the provider itself says. The person sees which one is on the screen and picks it. The choice is
 * `Settings.guideOverrides`, as a guide picked by hand always was, so it outlives updates and new guides.
 *
 * Nothing here runs until the button is pressed.
 */
object GuideFix {
    /** The choice "what my provider says" (no guide channel has this id; before 12.0 it reads as "no guide"). */
    const val PROVIDER = "@provider"

    /** One offer: a guide channel and its programmes ([programs] in real time, the playlist's own correction not in them). */
    class Offer(val guideId: String, val name: String, val source: String, val programs: List<Program>) {
        fun now(at: Long): Program? = programs.firstOrNull { at >= it.start && at < it.stop }
    }

    /** The guide channels whose names are most like [ch]'s, best first. */
    fun rank(ch: Channel, all: List<GuideChannel>, most: Int): List<GuideChannel> {
        val words = nameWords(ch.name)
        if (words.isEmpty()) return emptyList()
        // A quick look first: names that can't match aren't cleaned (a guide has tens of thousands).
        val key = words.filter { w -> w.any { it.isLetter() } }.maxByOrNull { it.length } ?: words.first()
        val whole = words.joinToString("")
        val numbers = words.filter { w -> w.all { it.isDigit() } }
        val country = countryOf(ch.name, ch.group)
        val scored = ArrayList<Pair<GuideChannel, Int>>()
        for (g in all) {
            if (!g.name.contains(key, ignoreCase = true) && !g.id.contains(key, ignoreCase = true)) continue
            val theirs = nameWords(g.name).ifEmpty { nameWords(g.id.substringBeforeLast('.').replace('.', ' ')) }
            val common = words.count { it in theirs }
            var score = common * 10 - (theirs.size - common).coerceAtLeast(0) * 3
            if (theirs.joinToString("") == whole) score += 12
            if (numbers.isNotEmpty() && numbers.none { it in theirs }) score -= 9
            score += countryAgreement(country, guideCountry(g.id)) * 4
            if (score > 0) scored += g to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }.distinctBy { it.source + "|" + it.id }.take(most)
    }

    /** The offers worth showing: something on now, each programme once, and not the one the guide shows already. */
    fun worth(found: List<Offer>, shown: Program?, now: Long, most: Int = 6): List<Offer> {
        val seen = HashSet<String>()
        shown?.let { seen += plain(it.title) }
        return found.filter { o -> o.now(now)?.let { seen.add(plain(it.title)) } == true }.take(most)
    }

    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    // ---- the programmes of a choice, kept until the next guide has them ----

    /** Choices just made: the channel's guide key → its programmes. [reload]: a choice was undone, the guide is to be read again. */
    class Kept(val byKey: Map<String, List<Program>> = emptyMap(), val reload: Boolean = false)

    fun write(k: Kept): String = buildJsonObject {
        put("reload", JsonPrimitive(k.reload))
        put(
            "keys",
            JsonObject(
                k.byKey.mapValues { (_, list) ->
                    buildJsonArray {
                        for (p in list) add(buildJsonArray { add(JsonPrimitive(p.start)); add(JsonPrimitive(p.stop)); add(JsonPrimitive(p.title)); add(JsonPrimitive(p.desc)) })
                    }
                },
            ),
        )
    }.toString()

    fun read(text: String): Kept = runCatching {
        val o = Json.parseToJsonElement(text) as JsonObject
        Kept(
            (o["keys"] as? JsonObject).orEmpty().mapValues { (_, v) ->
                (v as JsonArray).map { e -> e.jsonArray.let { Program(it[0].jsonPrimitive.long, it[1].jsonPrimitive.long, it[2].jsonPrimitive.content, it[3].jsonPrimitive.content) } }
            },
            (o["reload"] as? JsonPrimitive)?.content == "true",
        )
    }.getOrDefault(Kept())
}
