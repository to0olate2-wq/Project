package app.falak.player.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.falak.player.BuildConfig
import app.falak.player.data.Backup
import app.falak.player.data.BackupFile
import app.falak.player.data.SourceType
import app.falak.player.data.SyncBundle
import app.falak.player.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** What [rememberBackup] gives a page: its two buttons' jobs. */
class BackupControl(val save: () -> Unit, val restore: () -> Unit)

/**
 * Saving and restoring a backup file (8.28), one way for Devices & backup in Settings and for Your devices.
 * 9.0 (the review: the file held the playlists' passwords as they are): before saving, a password can lock it
 * ([Backup.make]); a locked file asks for it before anything is shown. Files without one, and the older
 * "the-player-backup.json" of Your devices, restore as before. [onNote] shows a line under the buttons.
 */
@Composable
fun rememberBackup(onNote: (String?) -> Unit): BackupControl {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }
    var choosing by remember { mutableStateOf(false) }
    var lockWith by remember { mutableStateOf<String?>(null) }
    // (11.3) A password was chosen, kept if Android rebuilds the screen behind the file picker (the password itself isn't:
    // then nothing is saved, rather than an open file).
    var locking by rememberSaveable { mutableStateOf(false) }
    var locked by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf<BackupFile?>(null) }
    var older by remember { mutableStateOf<SyncBundle?>(null) }
    // (A TV often has no file picker: linking a phone is its way.)
    val noPicker = "This device can't open a file picker. On a TV, link your phone in Your devices instead."

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val password = lockWith
        val lost = locking && password == null
        lockWith = null
        locking = false
        if (uri == null) return@rememberLauncherForActivityResult
        if (lost) {
            onNote("Not saved: the app was restarted meanwhile and forgot the password. Choose “Save” again.")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            onNote(if (password != null) "Locking the file…" else null)
            onNote(
                try {
                    withContext(Dispatchers.IO) {
                        val text = ctx.repo.backupText(app.falak.player.sync.deviceName(ctx), BuildConfig.VERSION_NAME, password)
                        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw java.io.IOException("can't write there")
                    }
                    if (password != null) {
                        "Saved and locked. You'll need the password to restore it: without it nobody can open the file, you included."
                    } else {
                        "Saved. Keep the file private: it holds your playlists' passwords." +
                            (if (ctx.repo.state.value.settings.pin.isNotEmpty()) " Your PIN isn't in it: set it again after restoring on a new device." else "")
                    }
                } catch (e: Exception) {
                    app.falak.player.data.Caught.note("backup save", e)
                    "Couldn't save it (${e.message ?: "no answer"})."
                },
            )
        }
    }

    fun take(text: String) {
        try {
            val outside = Backup.outside(text)
            if (Backup.isLocked(outside)) locked = text else ready = Backup.read(text)
        } catch (e: IllegalArgumentException) {
            // Your devices' older backup file (a copy of the playlists, before 8.28's backup file).
            val bundle = runCatching { json.decodeFromString(SyncBundle.serializer(), text) }.getOrNull()
            if (bundle != null && bundle.app == "The Player" && bundle.playlists.isNotEmpty()) older = bundle else onNote(e.message)
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: throw java.io.IOException("can't read it")
                }
            } catch (e: Exception) {
                onNote("Couldn't read it (${e.message ?: "no answer"}).")
                return@launch
            }
            onNote(null)
            take(text)
        }
    }

    if (choosing) {
        var password by remember { mutableStateOf("") }
        var again by remember { mutableStateOf("") }
        val good = password.length >= Backup.MIN_PASSWORD && password == again
        fun pick(chosen: String?) {
            choosing = false
            lockWith = chosen
            locking = chosen != null
            try {
                save.launch(Backup.fileName(System.currentTimeMillis()))
            } catch (e: ActivityNotFoundException) {
                lockWith = null
                locking = false
                onNote(noPicker)
            }
        }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Lock the file with a password?") },
            text = {
                Column {
                    Text("The file holds your playlists' logins. With a password, nobody can read it without the password, and you'll need it to restore the file.")
                    // (11.3) Said before saving, not found out after restoring.
                    val files = remember { ctx.repo.state.value.playlists.filter { it.type == SourceType.M3U_FILE && !it.isCombined } }
                    if (files.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            (if (files.size == 1) "“${files[0].name}” was added from a file, so it isn't in the backup" else "${files.size} playlists were added from a file, so they aren't in the backup") +
                                ": copy ${if (files.size == 1) "it" else "them"} with Your devices.",
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    PasswordField(password, { password = it }, "Password (${Backup.MIN_PASSWORD} or more letters or numbers)")
                    PasswordField(again, { again = it }, "Password again")
                    if (again.isNotEmpty() && again != password) Text("The two don't match yet.")
                }
            },
            confirmButton = { TextButton(onClick = { pick(password) }, enabled = good) { Text("Lock and save") } },
            dismissButton = { TextButton(onClick = { pick(null) }) { Text("Save without a password") } },
        )
    }

    locked?.let { text ->
        val outside = remember(text) { runCatching { Backup.outside(text) }.getOrNull() }
        var password by remember(text) { mutableStateOf("") }
        var problem by remember(text) { mutableStateOf<String?>(null) }
        var opening by remember(text) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { locked = null },
            title = { Text("This backup is locked") },
            text = {
                Column {
                    Text((outside?.let { savedOn(it) + " " } ?: "") + "Enter the password it was saved with.")
                    Spacer(Modifier.height(10.dp))
                    PasswordField(password, { password = it; problem = null }, "Password")
                    when {
                        opening -> Text("Opening…")
                        problem != null -> Text(problem!!)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = password.isNotEmpty() && !opening, onClick = {
                    opening = true
                    scope.launch {
                        val r = withContext(Dispatchers.Default) { runCatching { Backup.read(text, password) } }
                        opening = false
                        r.onSuccess { locked = null; ready = it }
                            .onFailure { problem = it.message ?: Backup.WRONG_PASSWORD }
                    }
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { locked = null }) { Text("Cancel") } },
        )
    }

    ready?.let { b ->
        AlertDialog(
            onDismissRequest = { ready = null },
            title = { Text("Restore this backup?") },
            text = {
                val here = remember(b) { ctx.repo.state.value }
                val leftOut = Backup.leftOut(b, here)
                Text("${Backup.summary(b, here)}, ${savedOn(b).replaceFirstChar { it.lowercase() }}" + (if (leftOut.isNotEmpty()) " $leftOut" else ""))
            },
            confirmButton = {
                TextButton(onClick = {
                    ready = null
                    onNote(
                        try {
                            "Restored: " + ctx.repo.restoreBackup(Backup.text(b)) + "."
                        } catch (e: IllegalArgumentException) {
                            e.message
                        },
                    )
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { ready = null }) { Text("Cancel") } },
        )
    }

    older?.let { bundle ->
        AlertDialog(
            onDismissRequest = { older = null },
            title = { Text("Restore this backup?") },
            text = { Text("${bundle.playlists.size} playlist${if (bundle.playlists.size == 1) "" else "s"}" + (if (bundle.from.isNotBlank()) " from ${bundle.from}." else ".")) },
            confirmButton = {
                TextButton(onClick = {
                    older = null
                    scope.launch { onNote(withContext(Dispatchers.IO) { ctx.repo.importBundle(bundle) }.describe()) }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { older = null }) { Text("Cancel") } },
        )
    }

    return BackupControl(
        save = { choosing = true },
        restore = {
            try {
                open.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
            } catch (e: ActivityNotFoundException) {
                onNote(noPicker)
            }
        },
    )
}

/** "Saved on 14 Nov 2026 on Pixel 8." */
private fun savedOn(b: BackupFile): String {
    val day = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, app.falak.player.data.AppDates.locale).format(java.util.Date(b.made))
    return "Saved on $day" + (if (b.device.isNotBlank()) " on ${b.device}" else "") + "."
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}
