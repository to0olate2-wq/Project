package app.falak.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.falak.player.R
import app.falak.player.data.Channel
import coil.compose.AsyncImage

/* Drawn proposals for the look check (test branch only). */
internal var protoPage by mutableStateOf("")

@Composable
internal fun ProtoLivePicture(ch: Channel, modifier: Modifier) {
    Box(
        modifier.padding(top = 4.dp).height(172.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Ink3),
        contentAlignment = Alignment.Center,
    ) {
        LogoOr(ch.shownLogo, null, ContentScale.Fit, Modifier.fillMaxSize(0.4f)) { Initials(ch.name, 26.sp) }
        ReadmePicture(ch.name, Modifier.fillMaxSize())
    }
}

@Composable
internal fun ProtoArt(vm: LibraryViewModel, ch: Channel, modifier: Modifier) {
    val art = vm.heroArt[ch.id]?.takeIf { it.isNotBlank() } ?: ch.logo
    AsyncImage(
        model = art, contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.6f,
        modifier = modifier.fillMaxWidth(0.8f).height(250.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Color.Black, 0.62f to Color.Black, 1f to Color.Black.copy(alpha = 0.35f)), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0.1f to Color.Black, 0.75f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    )
}

@Composable
private fun QrTile(size: Int) {
    val qr = remember { qrBitmap("http://192.168.1.20:8080/", 400) }
    if (qr != null) Image(
        qr, null, filterQuality = FilterQuality.None,
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp),
    )
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(Ink3, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Text("$n", fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Paper)
        }
        Spacer(Modifier.width(16.dp))
        Text(text, fontFamily = Sans, fontSize = 18.sp, lineHeight = 25.sp, color = Paper)
    }
}

@Composable
internal fun ProtoAddTv() {
    Row(Modifier.fillMaxSize().background(Ink).padding(horizontal = 72.dp, vertical = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Add your playlist", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 38.sp, color = Paper)
            Spacer(Modifier.height(18.dp))
            Step(1, "Point your phone's camera at the code")
            Step(2, "Paste what your provider sent you")
            Step(3, "Your channels open here by themselves")
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton("Type it with the remote") {}
                GhostButton("Copy from another device") {}
            }
            Spacer(Modifier.height(18.dp))
            Text("The phone and the TV need to be on the same Wi-Fi.", fontFamily = Sans, fontSize = 15.sp, color = Muted)
        }
        Spacer(Modifier.width(48.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            QrTile(264)
            Spacer(Modifier.height(16.dp))
            Text("or open 192.168.1.20:8080", fontFamily = Sans, fontSize = 15.sp, color = Muted)
            Text("482 913", fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = 3.sp, color = Paper)
        }
    }
}

@Composable
private fun Line(icon: Painter, title: String, text: String) {
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).background(Ink2, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Signal, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Paper)
            Text(text, fontFamily = Sans, fontSize = 15.sp, lineHeight = 21.sp, color = Muted)
        }
    }
}

@Composable
internal fun ProtoWelcome() {
    Row(Modifier.fillMaxSize().background(Ink).padding(horizontal = 72.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            BrandMark(76.dp)
            Spacer(Modifier.height(22.dp))
            Text("Welcome to\nThe Player", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 42.sp, lineHeight = 50.sp, color = Paper)
            Spacer(Modifier.height(12.dp))
            Text("Your provider's live TV, films and series, in one place.", fontFamily = Sans, fontSize = 17.sp, lineHeight = 24.sp, color = Muted)
            Spacer(Modifier.height(28.dp))
            Box(Modifier.border(2.5.dp, Paper, RoundedCornerShape(50)).padding(5.dp)) { PaperButton("Get started") {} }
        }
        Spacer(Modifier.width(56.dp))
        Column(Modifier.weight(1f)) {
            Line(navIcon(Section.LIVE), "Live TV with a TV guide", "What's on now and later, reminders and recording.")
            Line(navIcon(Section.MOVIES), "Films and series", "Pick up where you stopped, skip the intro.")
            Line(painterResource(R.drawable.ic_nav_addons), "Add-ons", "Stremio add-ons for even more.")
            Line(rememberVectorPainter(Icons.Outlined.Phone), "Phone and TV together", "Your playlists and favourites on both.")
        }
    }
}
