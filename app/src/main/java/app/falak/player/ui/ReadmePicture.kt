package app.falak.player.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/** Only on the branch that draws the project page's pictures: a drawing where a channel plays small. */
@Composable
internal fun ReadmePicture(name: String, modifier: Modifier) {
    val pick = when (name) {
        "Atlas News", "Civic Report" -> "port"
        "Meridian 24", "Pulse Sports 1", "Pulse Sports 2", "Arena Live" -> "pitch"
        "Harbor News" -> "harbour"
        "Little Comet", "Doodle TV", "Paper Planes" -> "kites"
        else -> "valley"
    }
    val b = remember(pick) {
        ReadmeRes::class.java.classLoader?.getResourceAsStream("readme/wide-$pick.png")?.use { android.graphics.BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }
    if (b != null) Image(b, null, modifier, contentScale = ContentScale.Crop)
}

internal class ReadmeRes
