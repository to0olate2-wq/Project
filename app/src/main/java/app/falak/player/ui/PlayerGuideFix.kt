package app.falak.player.ui

import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import app.falak.player.data.Channel
import app.falak.player.data.Epg
import app.falak.player.data.GuideFix
import app.falak.player.data.Kind
import app.falak.player.repo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * (12.0) The player's "Wrong TV guide?" button, on a live channel: what is on now on the guides that could be this
 * channel's, to compare with the picture; the one picked is this channel's from then on (GuideFix, Repository.findGuides).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.showGuideFix() {
    val ch = queue.getOrNull(index) ?: return
    val at = System.currentTimeMillis()
    val shown = Epg.current(repo.epg.value[ch.epgKey], at)
    var offers: List<GuideFix.Offer> = emptyList()
    var search: Job? = null
    /** How many offers the panel shows. */
    var drawn = 0
    val stop: () -> Unit = { search?.cancel() }
    fun draw(looking: Boolean) {
        val rows = offers.map { o ->
            val on = o.now(at)
            PlayerDrawer.Row(on?.title.orEmpty(), (on?.let { "until ${time(it.stop)} · " } ?: "") + if (o.guideId == GuideFix.PROVIDER) o.source else "${o.name} · ${o.source}") {
                keepGuide(ch, o, undo = false)
            }
        }
        val rest = buildList {
            add(PlayerDrawer.Row("Look for it by name", "Every channel of your guides", more = true) { leaveTo("FIXGUIDE:${ch.id}") })
            if (repo.guidePickOf(ch) != "") add(PlayerDrawer.Row("No guide for this channel", "Better none than a wrong one") { keepGuide(ch, null, undo = false) })
            if (repo.guidePickOf(ch) != null) add(PlayerDrawer.Row("Undo my choice", "The app picks its guide by itself again") { keepGuide(ch, null, undo = true) })
        }
        val said = listOfNotNull(
            if (shown != null) "The guide says “${shown.title}”." else "The guide says nothing about now.",
            when {
                offers.isNotEmpty() -> "Which of these is on the screen?"
                looking -> null
                else -> "Nothing better was found in your guides."
            },
            if (looking) "Looking…" else null,
        ).joinToString(" ")
        // (More came in over the rows the remote may be on: it stays on its own.)
        val focus = when {
            !drawer.isOpen || drawer.focusedRow == 0 -> 0
            else -> drawer.focusedRow + (offers.size - drawn)
        }
        drawn = offers.size
        openDrawer("Wrong TV guide?", rows + rest, focusAt = focus, note = said, gone = stop)
    }
    draw(looking = true)
    search = lifecycleScope.launch {
        runCatching {
            repo.findGuides(ch) { found ->
                val worth = GuideFix.worth(found, shown, at)
                runOnUiThread {
                    if (search?.isActive == true && drawer.isOpen && worth.size != offers.size) {
                        offers = worth
                        draw(looking = true)
                    }
                }
            }
        }
        if (drawer.isOpen) draw(looking = false)
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun PlayerActivity.keepGuide(ch: Channel, offer: GuideFix.Offer?, undo: Boolean) {
    lifecycleScope.launch {
        repo.pickGuide(ch, offer, undo)
        if (undo) repo.shortGuide(ch, ch.userAgent.ifBlank { playlistHere?.userAgent.orEmpty() })
        updateTopBar()
        toast(
            when {
                undo -> "The guide of ${ch.name} is picked by the app again"
                offer == null -> "${ch.name} shows no guide now"
                else -> "Fixed: this is the guide of ${ch.name} from now on"
            },
        )
    }
}

/** On a live channel, one picture. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun PlayerActivity.canFixGuide(ch: Channel): Boolean =
    ch.kind == Kind.LIVE && !ch.id.startsWith("cu:") && !ch.id.startsWith("addon:") && dual == null && playlistHere != null
