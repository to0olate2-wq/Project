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
    val pick = name.lowercase().replace(Regex("[^a-z0-9]+"), ".").trim('.')
    val b = remember(pick) {
        ReadmeRes::class.java.classLoader?.getResourceAsStream("readme/live-$pick.jpg")?.use { android.graphics.BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }
    if (b != null) Image(b, null, modifier, contentScale = ContentScale.Crop)
}

internal class ReadmeRes
