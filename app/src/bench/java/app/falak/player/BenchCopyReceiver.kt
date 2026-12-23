package app.falak.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

/** func-check (never merged): copies the app's own state where adb can read it. */
class BenchCopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val to = context.getExternalFilesDir(null) ?: return
        for (name in listOf("state.json", "recordings.json")) {
            val from = File(context.filesDir, name)
            val out = File(to, name)
            if (from.exists()) from.copyTo(out, overwrite = true) else out.delete()
        }
    }
}
