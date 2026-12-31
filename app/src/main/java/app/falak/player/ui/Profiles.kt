package app.falak.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.falak.player.data.AppState
import app.falak.player.data.KIDS_PROFILE
import kotlinx.coroutines.delay

/** Profile colours, by [Profile.color]. */
internal val ProfileTints = listOf(
    Color(0xFFFF6A4D), Color(0xFF3DB8A8), Color(0xFF5B8DEF), Color(0xFFB07CE8), Color(0xFF7BC86C), Color(0xFFE86FA6),
)

/** One choice in "Who's watching?". */
private class Choice(val id: String, val name: String, val tint: Color, val kids: Boolean, val avatar: String)

/** The drawing of a profile picture ([app.falak.player.data.Avatars.KEYS]). */
internal fun avatarRes(key: String): Int = when (key) {
    "fox" -> app.falak.player.R.drawable.avatar_fox
    "bear" -> app.falak.player.R.drawable.avatar_bear
    "cat" -> app.falak.player.R.drawable.avatar_cat
    "owl" -> app.falak.player.R.drawable.avatar_owl
    "frog" -> app.falak.player.R.drawable.avatar_frog
    "robot" -> app.falak.player.R.drawable.avatar_robot
    "alien" -> app.falak.player.R.drawable.avatar_alien
    "penguin" -> app.falak.player.R.drawable.avatar_penguin
    "bunny" -> app.falak.player.R.drawable.avatar_bunny
    "monster" -> app.falak.player.R.drawable.avatar_monster
    "lion" -> app.falak.player.R.drawable.avatar_lion
    "ghost" -> app.falak.player.R.drawable.avatar_ghost
    "astronaut" -> app.falak.player.R.drawable.avatar_astronaut
    "pirate" -> app.falak.player.R.drawable.avatar_pirate
    "wizard" -> app.falak.player.R.drawable.avatar_wizard
    "ninja" -> app.falak.player.R.drawable.avatar_ninja
    "viking" -> app.falak.player.R.drawable.avatar_viking
    "chef" -> app.falak.player.R.drawable.avatar_chef
    "dragon" -> app.falak.player.R.drawable.avatar_dragon
    "unicorn" -> app.falak.player.R.drawable.avatar_unicorn
    "tiger" -> app.falak.player.R.drawable.avatar_tiger
    "koala" -> app.falak.player.R.drawable.avatar_koala
    "shark" -> app.falak.player.R.drawable.avatar_shark
    "dino" -> app.falak.player.R.drawable.avatar_dino
    else -> app.falak.player.R.drawable.avatar_octopus
}

/** The picture of profile [id] ("" = main, [KIDS_PROFILE] = Kids). */
internal fun avatarOf(state: AppState, id: String): String =
    app.falak.player.data.Avatars.all(state)[id] ?: app.falak.player.data.Avatars.of(id, "")

/** A profile picture: one of the cartoons, or (8.40) a photo picked on this phone. */
@Composable
internal fun AvatarImage(key: String, description: String, modifier: Modifier) {
    val photo = remember(key) {
        app.falak.player.data.Avatars.photoFile(key)?.let { f ->
            runCatching { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull()
        }
    }
    if (photo != null) {
        androidx.compose.foundation.Image(photo, contentDescription = description, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = modifier)
    } else {
        val cartoon = if (key in app.falak.player.data.Avatars.KEYS) key else app.falak.player.data.Avatars.of(key, "")
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(avatarRes(cartoon)), contentDescription = description, modifier = modifier)
    }
}

/**
 * Pick a picture (8.38): the cartoons in a grid, the one in use ringed; on a phone (8.40) also
 * "Use a photo" from the gallery (cut to a square, kept in the app's own files).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AvatarDialog(current: String, onDismiss: () -> Unit, profileId: String = "", onPick: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val phone = !isTv()
    var busy by remember { mutableStateOf(false) }
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        val app = context.applicationContext
        Thread({
            val key = runCatching { saveAvatarPhoto(app, uri, profileId) }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                busy = false
                if (key != null) onPick(key) else android.widget.Toast.makeText(app, "Couldn't use that photo", android.widget.Toast.LENGTH_SHORT).show()
            }
        }, "avatar-photo").start()
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a picture") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (phone) {
                    TagChip(if (busy) "Getting the photo…" else "Use a photo", current.startsWith(app.falak.player.data.Avatars.PHOTO)) {
                        if (!busy) {
                            pickPhoto.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    app.falak.player.data.Avatars.KEYS.forEach { key ->
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier
                                .size(64.dp)
                                .focusRing(shape)
                                .clip(shape)
                                .then(if (key == current) Modifier.border(3.dp, Signal, shape) else Modifier)
                                .clickable { onPick(key) },
                        ) {
                            AvatarImage(key, key, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/**
 * A photo from the gallery made into a profile picture (8.40): the middle square, 320 px, as a
 * JPEG in filesDir/avatars; the profile's older photos go. Returns its key ("photo:<file>").
 */
private fun saveAvatarPhoto(context: android.content.Context, uri: android.net.Uri, profileId: String): String {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 320) sample *= 2
    val raw = context.contentResolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: throw java.io.IOException("not a picture")
    // The photo's own turn (taken sideways), from its EXIF.
    val turn = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f
                3 -> 180f
                8 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)
    val side = minOf(raw.width, raw.height)
    val m = android.graphics.Matrix().apply {
        postRotate(turn)
        val scale = 320f / side
        postScale(scale, scale)
    }
    val square = android.graphics.Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side, m, true)
    val dir = java.io.File(context.filesDir, "avatars").apply { mkdirs() }
    val tag = (profileId.ifEmpty { "main" }).replace(Regex("[^A-Za-z0-9_-]"), "_")
    dir.listFiles()?.filter { it.name.startsWith("$tag-") }?.forEach { it.delete() }
    val file = java.io.File(dir, "$tag-${System.currentTimeMillis()}.jpg")
    file.outputStream().use { square.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
    app.falak.player.data.Avatars.photoDir = dir
    return app.falak.player.data.Avatars.PHOTO + file.name
}

/**
 * "Who's watching?": each time the app opens while kids mode is on or there are extra profiles.
 * With kids mode on, the grown-up profiles need the PIN (otherwise the Kids profile would be one
 * click away from everything).
 */
@Composable
fun ProfilePicker(vm: LibraryViewModel, state: AppState, onBack: () -> Unit) {
    val tv = isTv()
    var askPin by remember { mutableStateOf<String?>(null) }
    var picturing by remember { mutableStateOf<String?>(null) } // 8.40: a held profile's picture
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(8) {
            delay(50)
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    BackHandler { onBack() }
    val s = state.settings
    val choices = buildList {
        add(Choice("", s.mainProfileName.ifBlank { "Me" }, ProfileTints[0], kids = false, avatarOf(state, "")))
        if (s.profilesOn) state.profiles.forEach { add(Choice(it.id, it.name, ProfileTints[(it.color + 1) % ProfileTints.size], kids = false, avatarOf(state, it.id))) }
        if (s.kidsMode) add(Choice(KIDS_PROFILE, "Kids", Amber, kids = true, avatarOf(state, KIDS_PROFILE)))
    }
    val needsPin = s.kidsMode && s.pin.isNotEmpty()
    // Opaque, and swallows taps, so nothing behind it can be reached.
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 24.dp)) {
            BrandMark(if (tv) 44.dp else 38.dp)
            Spacer(Modifier.height(18.dp))
            Text("Who's watching?", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = if (tv) 34.sp else 28.sp, color = Paper)
            Spacer(Modifier.height(if (tv) 36.dp else 28.dp))
            // Bigger cards when there are few; a row you can scroll when there are many.
            val tile = when {
                choices.size <= 3 -> if (tv) 150.dp else 104.dp
                choices.size <= 5 -> if (tv) 124.dp else 92.dp
                else -> if (tv) 104.dp else 84.dp
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(if (tv) 28.dp else 12.dp),
            ) {
                choices.forEachIndexed { i, c ->
                    val locked = needsPin && !c.kids
                    ProfileCard(
                        label = c.name,
                        tint = c.tint,
                        kids = c.kids,
                        locked = locked,
                        tile = tile,
                        avatar = c.avatar,
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                        // (11.3: a locked one's picture isn't the child's to change.)
                        onLongClick = if (locked) null else ({ picturing = c.id }),
                    ) {
                        if (locked) askPin = c.id else vm.chooseProfile(c.id)
                    }
                }
            }
        }
    }
    picturing?.let { id ->
        AvatarDialog(avatarOf(state, id), onDismiss = { picturing = null }, profileId = id) { key ->
            (vm.getApplication<app.falak.player.FalakApp>()).repo.setAvatar(id, key)
            picturing = null
        }
    }
    askPin?.let { id ->
        PinDialog(
            title = "Enter the PIN",
            onDismiss = { askPin = null },
            onSubmit = { pin ->
                val ok = pin == s.pin
                if (ok) {
                    askPin = null
                    vm.chooseProfile(id)
                }
                ok
            },
        )
    }
}

@Composable
private fun ProfileCard(
    label: String,
    tint: Color,
    kids: Boolean,
    locked: Boolean,
    tile: androidx.compose.ui.unit.Dp,
    avatar: String? = null,
    modifier: Modifier = Modifier,
    /** 8.40: hold a profile (long press, or OK held on a TV) to change its picture. */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val tv = isTv()
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .width(tile + 24.dp)
            .cardFocus(shape)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProfileTile(label, tint, kids, tile, avatar)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontFamily = Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (tv) 20.sp else 16.sp,
                color = Paper,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = tile),
            )
            if (locked) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.Lock, contentDescription = "Needs the PIN", tint = Faint, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A profile's square: its cartoon (8.38), else the Kids face or the name's first letter in the profile's colour. */
@Composable
internal fun ProfileTile(label: String, tint: Color, kids: Boolean, size: androidx.compose.ui.unit.Dp, avatar: String? = null) {
    val shape = RoundedCornerShape(size * 0.14f)
    if (avatar != null) {
        AvatarImage(avatar, label, Modifier.size(size).clip(shape))
        return
    }
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (kids) {
            Icon(Icons.Outlined.Face, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.46f))
        } else {
            Text(
                label.trim().take(1).uppercase().ifEmpty { "?" },
                fontFamily = Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.42f).sp,
                color = tint,
            )
        }
    }
}

/**
 * (8.75, the owner: the profile "on the left in every look") Who's watching: the profile's picture in the top left
 * corner of every look, TV and phone. A touch opens the profile switch (Settings when there are no profiles). On a
 * TV it is only a picture for the remote: Up from the page landed on it, the nearest thing to the left edge (8.73);
 * the menu's last button switches profiles there.
 */
@Composable
fun ProfileCorner(vm: LibraryViewModel, state: AppState, size: androidx.compose.ui.unit.Dp, named: Boolean = false) {
    val p = state.profiles.firstOrNull { it.id == state.activeProfile }
    // (11.3) In the Kids profile its own picture and name (it was the main profile's).
    val kids = vm.kidsActive
    val name = if (kids) "Kids" else p?.name ?: state.settings.mainProfileName.ifBlank { "Me" }
    // (8.92) Two playlists or more (or Stremio beside one, 10.8): the picture opens the quick switcher (playlists, then who's watching).
    val switcher = !vm.kidsActive && switchable(state)
    val onClick = {
        when {
            switcher -> vm.switcherOpen = true
            vm.profilesWanted(state) -> vm.choosingProfile = true
            else -> vm.screen = Screen.SETTINGS
        }
    }
    val picture = @Composable {
        AvatarImage(
            avatarOf(state, if (kids) KIDS_PROFILE else p?.id ?: ""),
            name,
            Modifier
                .size(size)
                .focusProperties { canFocus = false }
                .clip(CircleShape)
                .clickable(onClick = onClick),
        )
    }
    val playlistName = vm.playlist?.name
    if (!named || !switcher || playlistName == null || isTv()) {
        picture()
        return
    }
    // Phones (8.92): the open playlist's name beside the picture, so you know which one you're in.
    Row(
        Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Spacer(Modifier.width(8.dp))
        Text(
            playlistName,
            fontFamily = Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = Paper,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            // (10.2) Shrinks on a narrow phone so the top bar's buttons keep their room.
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 130.dp),
        )
        Text(" ▾", fontFamily = Sans, fontSize = 12.sp, color = Muted)
    }
}

/** In the top bar when there are profiles: who's watching (tap to switch). */
@Composable
fun ProfileButton(state: AppState, kids: Boolean, onClick: () -> Unit) {
    if (kids) {
        val shape = CircleShape
        Text(
            "Kids",
            fontFamily = Sans,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = OnSignal,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .focusRing(shape)
                .clip(shape)
                .background(Signal)
                .clickable(onClick = onClick)
                .tall(32.dp)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
        return
    }
    val p = state.profiles.firstOrNull { it.id == state.activeProfile }
    val name = p?.name ?: state.settings.mainProfileName.ifBlank { "Me" }
    val shape = CircleShape
    AvatarImage(
        avatarOf(state, p?.id ?: ""),
        name,
        Modifier
            .padding(horizontal = 6.dp)
            .size(32.dp)
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onClick),
    )
}

/**
 * Settings → Profiles: on or off (off by default), the profiles, add, rename, delete. Each profile
 * keeps its own favorites, lists, recently watched and Continue watching; hidden groups, locks and
 * playlists are shared.
 */
@Composable
fun ProfilesScreen(vm: LibraryViewModel, state: AppState) {
    val back: () -> Unit = { vm.back() }
    BackHandler { back() }
    val s = state.settings
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { (context.applicationContext as app.falak.player.FalakApp).repo }
    var naming by remember { mutableStateOf<String?>(null) } // profile id being renamed; "+" = new; "" = main
    var deleting by remember { mutableStateOf<app.falak.player.data.Profile?>(null) }
    var picturing by remember { mutableStateOf<String?>(null) } // profile id whose picture is being picked
    val tv = isTv()
    // (11.1) TV: from the same left edge as every other page.
    Box(Modifier.fillMaxSize(), contentAlignment = if (tv) Alignment.TopStart else Alignment.TopCenter) {
        Column(
            Modifier
                .then(if (tv) Modifier.widthIn(max = 760.dp + TV_SAFE_SIDE * 2) else Modifier)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = pageMargin()),
        ) {
            PageHeader("Profiles", onBack = back)
            Text(
                "Each person gets their own favorites, lists, recently watched and Continue watching. " +
                    "The app asks who's watching when it opens. Playlists, hidden groups" +
                    (if (app.falak.player.data.Addons.enabled) ", locks and Stremio's lists are shared." else " and locks are shared."),
                fontFamily = Sans,
                fontSize = 13.sp, lineHeight = 19.sp,
                color = Muted,
            )
            Spacer(Modifier.height(12.dp))
            ToggleRow("Profiles", if (s.profilesOn) "On" else "Off", s.profilesOn) { vm.setProfilesOn(!s.profilesOn) }
            if (s.profilesOn) {
                Spacer(Modifier.height(18.dp))
                Kicker("Who's watching", color = Muted)
                Text("Tap a picture to change it", fontFamily = Sans, fontSize = 12.sp, color = Faint)
                Spacer(Modifier.height(8.dp))
                ProfileRow(s.mainProfileName.ifBlank { "Me" }, ProfileTints[0], "Main profile", avatar = avatarOf(state, ""), onPicture = { picturing = "" }, onRename = { naming = "" })
                state.profiles.forEach { pr ->
                    ProfileRow(
                        pr.name,
                        ProfileTints[(pr.color + 1) % ProfileTints.size],
                        "Extra profile",
                        avatar = avatarOf(state, pr.id),
                        onPicture = { picturing = pr.id },
                        onRename = { naming = pr.id },
                        onDelete = { deleting = pr },
                    )
                }
                if (s.kidsMode) {
                    ProfileRow(
                        "Kids", Amber, "Kids mode (Settings → Family & devices → Profiles & parental control)", kids = true,
                        avatar = avatarOf(state, KIDS_PROFILE), onPicture = { picturing = KIDS_PROFILE },
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (state.profiles.size < MAX_PROFILES) PaperButton("Add a profile") { naming = "+" }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    naming?.let { id ->
        val current = when (id) {
            "+" -> ""
            "" -> s.mainProfileName
            else -> state.profiles.firstOrNull { it.id == id }?.name.orEmpty()
        }
        NameDialog(if (id == "+") "New profile" else "Rename", current, onDismiss = { naming = null }) { name ->
            when (id) {
                "+" -> repo.addProfile(name)
                "" -> vm.updateSettings { it.copy(mainProfileName = name.trim().ifEmpty { "Me" }) }
                else -> repo.renameProfile(id, name)
            }
            naming = null
        }
    }
    picturing?.let { id ->
        AvatarDialog(avatarOf(state, id), onDismiss = { picturing = null }, profileId = id) { key ->
            repo.setAvatar(id, key)
            picturing = null
        }
    }
    deleting?.let { pr ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${pr.name}?") },
            text = { Text("Their favorites, lists and Continue watching go too.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    repo.deleteProfile(pr.id)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

private const val MAX_PROFILES = 5

@Composable
private fun ToggleRow(title: String, subtitle: String, on: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .panel(shape)
            .focusRing(shape)
            .clip(shape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Sans, fontSize = 15.sp, color = Paper)
            Text(subtitle, fontFamily = Sans, fontSize = 12.sp, color = Muted)
        }
        androidx.compose.material3.Switch(
            checked = on,
            onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Signal,
                checkedBorderColor = Signal,
                uncheckedThumbColor = Muted,
                uncheckedTrackColor = Ink3,
                uncheckedBorderColor = Faint,
            ),
        )
    }
}

@Composable
private fun ProfileRow(
    name: String,
    tint: Color,
    note: String,
    kids: Boolean = false,
    avatar: String? = null,
    onPicture: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .focusRing(RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .then(if (onPicture != null) Modifier.clickable(onClick = onPicture) else Modifier),
        ) { ProfileTile(name, tint, kids, 44.dp, avatar) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Paper)
            Text(note, fontFamily = Sans, fontSize = 12.sp, color = Faint)
        }
        if (onRename != null) GhostButton("Rename", onClick = onRename)
        if (onDelete != null) {
            Spacer(Modifier.width(8.dp))
            GhostButton("Delete", onClick = onDelete)
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(20) },
                label = { Text("Name") },
                singleLine = true,
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text("Save") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Back on the first page: leave the app, or stay. Drawn like the rest of the app. */
@Composable
fun ExitDialog(onStay: () -> Unit, onExit: () -> Unit) {
    Dialog(onDismissRequest = onStay) {
        val stay = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(8) {
                delay(50)
                if (runCatching { stay.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Ink2)
                .border(1.dp, Hairline, shape)
                .padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(30.dp)
                Spacer(Modifier.width(12.dp))
                Text("Leave The Player?", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Paper)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Your playlists, favorites and place in films stay as they are for next time.",
                fontFamily = Sans,
                fontSize = 14.sp, lineHeight = 20.sp,
                color = Muted,
                textAlign = TextAlign.Start,
            )
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GhostButton("Stay", modifier = Modifier.focusRequester(stay), onClick = onStay)
                Spacer(Modifier.width(10.dp))
                PaperButton("Exit", onClick = onExit)
            }
        }
    }
}
