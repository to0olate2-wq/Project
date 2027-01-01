package app.falak.player.player

import android.content.Context
import app.falak.player.data.Caught
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Channels watched together, kept to open in one go: the big one first. */
@Serializable
data class ScreenSet(
    val name: String,
    /** The playlist and profile it is of. */
    val of: String,
    val channels: List<Item>,
    val layout: String = "",
    val corner: Int = 0,
) {
    /** The name finds the channel again when the provider gave it another number. */
    @Serializable
    data class Item(val id: String, val name: String)
}

/** How several screens stand on this device, and the sets saved from them (12.4). */
class ScreenSets(context: Context, private val tv: Boolean) {
    private val prefs = context.applicationContext.getSharedPreferences("screens", Context.MODE_PRIVATE)

    /** Two screens: a TV starts with one in the corner, a phone side by side. */
    var two: String
        get() = prefs.getString("two", null)?.takeIf { it == ScreenLayouts.SIDE || it == ScreenLayouts.CORNER }
            ?: if (tv) ScreenLayouts.CORNER else ScreenLayouts.SIDE
        set(v) = prefs.edit().putString("two", v).apply()

    /** Three or four. */
    var more: String
        get() = prefs.getString("more", null)?.takeIf { it == ScreenLayouts.BIG } ?: ScreenLayouts.GRID
        set(v) = prefs.edit().putString("more", v).apply()

    var corner: Int
        // (On a phone the buttons are at the bottom.)
        get() = prefs.getInt("corner", if (tv) ScreenLayouts.BOTTOM_RIGHT else ScreenLayouts.TOP_RIGHT).coerceIn(0, 3)
        set(v) = prefs.edit().putInt("corner", v).apply()

    private fun all(): List<ScreenSet> {
        val text = prefs.getString("sets", null) ?: return emptyList()
        return try {
            json.decodeFromString(serializer, text)
        } catch (e: Exception) {
            Caught.note("saved screens", e)
            emptyList()
        }
    }

    fun of(scope: String): List<ScreenSet> = all().filter { it.of == scope }

    /** Saved under a name of its own; the same channels saved before make way for it. */
    fun save(set: ScreenSet) {
        val same = set.channels.mapTo(HashSet()) { it.id }
        val rest = all().filterNot { it.of == set.of && (it.name == set.name || it.channels.mapTo(HashSet()) { c -> c.id } == same) }
        write(rest + set)
    }

    fun remove(set: ScreenSet) = write(all().filterNot { it.of == set.of && it.name == set.name })

    /** [name], or "[name] 2"… when one of [scope]'s sets has it. */
    fun freeName(scope: String, name: String): String {
        val taken = of(scope).mapTo(HashSet()) { it.name }
        return generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name $it" }.first { it !in taken }
    }

    private fun write(sets: List<ScreenSet>) = prefs.edit().putString("sets", json.encodeToString(serializer, sets)).apply()

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val serializer = ListSerializer(ScreenSet.serializer())
    }
}
