package app.falak.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

/** func-check (never merged): the app's own state written to the log in pieces, where adb can read it (a made-up playlist's). */
class BenchCopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra("name") ?: return
        val tag = intent.getStringExtra("tag") ?: "x"
        val file = File(context.filesDir, name)
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { z -> if (file.exists()) z.write(file.readBytes()) }
        val parts = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP).chunked(3000)
        parts.forEachIndexed { i, s -> Log.i("FalakCopy", "$tag $i/${parts.size} $s") }
    }
}
