package app.falak.player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.falak.player.data.Playlist
import app.falak.player.data.SourceType
import app.falak.player.ui.MainActivity

/**
 * Device checks in CI (the "bench" build only): adds the test server's Xtream playlist, marks this
 * version as seen (no welcome, guide or "what's new" over the pages being checked) and opens the app.
 *
 *   adb shell am start -n app.falak.player/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p
 */
class BenchSeedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // (8.67) `--ei crash 6`: the app dies by that signal, as in a native crash, so the next start's crash
        // report can be checked (tools/device/crash.sh).
        val signal = intent.getIntExtra("crash", 0)
        if (signal > 0) {
            android.os.Process.sendSignal(android.os.Process.myPid(), signal)
            return
        }
        // (12.6) `--ei startms 1000 --ei againms 2000`: another buffer before a picture starts / goes on (tools/device/stalls.py).
        if (intent.hasExtra("startms")) {
            app.falak.player.ui.ExoBuild.startMs = intent.getIntExtra("startms", 1_500)
            app.falak.player.ui.ExoBuild.againMs = intent.getIntExtra("againms", 3_500)
        }
        // (12.6) `--ez slowdecoder true`: a box's decoders (tools/device/slowbox.py).
        if (intent.getBooleanExtra("slowdecoder", false)) BenchSlowDecoder.start()
        app.falak.player.ui.glassAsReleased = intent.getBooleanExtra("released", false)
        val repo = (application as FalakApp).repo
        val server = intent.getStringExtra("server").orEmpty()
        val user = intent.getStringExtra("user").orEmpty()
        val pass = intent.getStringExtra("pass").orEmpty()
        val look = intent.getStringExtra("look")
        if (server.isNotBlank() && repo.state.value.playlists.none { it.url == server }) {
            repo.addPlaylist(Playlist("bench", "Test server", SourceType.XTREAM, server, user, pass, "", ""))
        }
        repo.updateSettings { s ->
            s.copy(seenVersion = if (intent.getBooleanExtra("news", false)) "11.9" else BuildConfig.VERSION_NAME).let { if (look != null) it.copy(appLook = look) else it }
                // (8.68) `--ez tidy true`: Tidy channel list's clean names on (the owner has it on).
                // (10.8) `--es addons "link link"`: Stremio-style add-ons, already added.
                .let { s2 -> intent.getStringExtra("addons")?.let { s2.copy(addons = it.split(' ').filter(String::isNotBlank)) } ?: s2 }
                .let { s3 -> intent.getStringExtra("theme")?.let { s3.copy(themeMode = it) } ?: s3 }
                // (12.6) `--ez merge false`: every copy of a channel listed on its own.
                .let { if (intent.hasExtra("merge")) it.copy(mergeDuplicates = intent.getBooleanExtra("merge", true)) else it }
                .let { if (intent.hasExtra("tidy")) it.copy(cleanNames = intent.getBooleanExtra("tidy", false)) else it }
        }
        // (12.0) `--es remote cinema`: (`--ez news true`: with What's new to show) the remote walked through Films and Series (BenchRemote).
        intent.getStringExtra("remote")?.let { BenchRemote.start(application, it, intent.getBooleanExtra("news", false)) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }
}
