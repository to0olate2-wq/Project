package app.falak.player.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import android.provider.Settings
import android.os.Build
import app.falak.player.BuildConfig
import app.falak.player.data.ReleasePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

class UpdateInfo(
    val build: Int,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
)

/**
 * One-tap updates for sideloaded builds: reads the latest GitHub release of this app's repo
 * (tag "build-N", N = versionCode); its APK is downloaded by the browser and installed by the person. GitHub build only (the Play build has a stub).
 */
object Updater {
    val enabled: Boolean get() = BuildConfig.SELF_UPDATE

    private val agent = "ThePlayer/${BuildConfig.VERSION_NAME}"

    /** Returns the newer release, or null if this build is already the latest. */
    fun check(http: OkHttpClient): UpdateInfo? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", agent)
            .build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return null // no releases yet
            // 9.4: GitHub's API answers 60 questions an hour per internet address without a key; behind a phone
            // company's or a VPN's shared address it says 403 (or 429). Its web pages have no such limit.
            if (res.code == 403 || res.code == 429 || res.code >= 500) return fromPages(http, res.code)
            if (!res.isSuccessful) throw IOException("Update server returned HTTP ${res.code}")
            val root = Json.parseToJsonElement(res.body?.string().orEmpty()) as? JsonObject ?: return null
            val tag = root.text("tag_name")
            val build = Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            if (build <= BuildConfig.VERSION_CODE) return null
            val asset = (root["assets"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { it.text("name").endsWith(".apk") }
                ?: return null
            return UpdateInfo(
                build = build,
                title = root.text("name").ifBlank { tag },
                notes = root.text("body"),
                apkUrl = asset.text("browser_download_url"),
                sizeBytes = asset.text("size").toLongOrNull() ?: 0L,
            )
        }
    }

    /** The newest release read from GitHub's web pages ([ReleasePage]), when its API refused (HTTP [apiCode]). */
    private fun fromPages(http: OkHttpClient, apiCode: Int): UpdateInfo? {
        val repo = BuildConfig.UPDATE_REPO
        fun get(url: String) = Request.Builder().url(url).header("User-Agent", agent).build()
        val (tag, notes) = http.newCall(get(ReleasePage.latestUrl(repo))).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) throw IOException("Update server returned HTTP $apiCode, its page HTTP ${res.code}")
            val tag = ReleasePage.tagOf(res.request.url.toString())
                ?: throw IOException("Update server returned HTTP $apiCode, its page had no release")
            tag to ReleasePage.notesOf(res.body?.string().orEmpty())
        }
        val build = ReleasePage.buildOf(tag) ?: return null
        if (build <= BuildConfig.VERSION_CODE) return null
        val apk = http.newCall(get(ReleasePage.assetsUrl(repo, tag))).execute().use { res ->
            if (!res.isSuccessful) throw IOException("Update server returned HTTP $apiCode, its files HTTP ${res.code}")
            ReleasePage.apkOf(res.body?.string().orEmpty())
        } ?: return null
        return UpdateInfo(
            build = build,
            title = "The Player ${apk.version} (build $build)",
            notes = notes,
            apkUrl = "https://github.com" + apk.path,
            sizeBytes = 0L,
        )
    }

    /** Where the newest release is, for a device with no browser (typed into a Downloader app). */
    val page: String get() = "github.com/${BuildConfig.UPDATE_REPO}/releases/latest"

    /**
     * Opens the new APK in the browser, which downloads it; the person then taps it to install. 8.58: the app no
     * longer installs its own updates (no REQUEST_INSTALL_PACKAGES): Google Play Protect blocks sideloaded apps
     * that can install packages as harmful. False: there is no browser (some TV boxes).
     */
    fun open(context: Context, info: UpdateInfo): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: Exception) {
        false
    }

    // 8.63 (the owner: "I need old update option… do it in a way not make the app blocked"): the old one-tap
    // update is back: the app downloads the APK itself and opens Android's installer. It needs the install
    // permission again (REQUEST_INSTALL_PACKAGES): Play Protect may warn about some versions (8.57 was blocked
    // with it; most versions before passed). The lasting cure is Google's developer verification of the key.
    /** Downloads the APK into the app's cache, reporting progress from 0 to 1. */
    fun download(context: Context, http: OkHttpClient, info: UpdateInfo, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "falak-${info.build}.apk")
        val req = Request.Builder().url(info.apkUrl).header("User-Agent", agent).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("Download failed (HTTP ${res.code})")
            val body = res.body ?: throw IOException("Empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -1
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent / 100f)
                            }
                        }
                    }
                }
            }
        }
        return file
    }

    /** Android 8+ asks the user once to allow this app to install updates. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Returns false when the device has no such settings screen (some TV boxes). */
    fun openInstallPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The downloaded file isn't signed by The Player's own key (8.66): it is deleted, never installed. */
    class NotOurs : SecurityException("it isn't signed with The Player's own key")

    /** 9.0: the file's key couldn't be read on this device, so it isn't installed either. */
    class CantCheck : SecurityException("its key couldn't be checked on this device")

    /**
     * 8.66 (the key moved out of the open repo): the update must carry the key this app is signed with now, or a
     * key that proves it took over from it (key rotation). Android refuses any other key anyway; this says so
     * plainly instead of the installer's "App not installed". 9.0: a file whose key can't be read is refused too
     * (it used to be left to the installer), see [app.falak.player.data.UpdateKey].
     */
    fun keyOf(context: Context, apk: File): app.falak.player.data.UpdateKey.Verdict = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val mine = pm.getPackageInfo(context.packageName, flags).signingInfo
            // (11.3) With the old flag too: Android 9, 10 and early 13 read a file's certificates only when that one
            // is asked for, so every update was refused there as unreadable. What is compared stays the same.
            @Suppress("DEPRECATION")
            val theirs = pm.getPackageArchiveInfo(apk.path, flags or PackageManager.GET_SIGNATURES)?.signingInfo
            // The key this copy is signed with now; the file must hold it in its proven history.
            val current = mine?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
            val proven = theirs?.let { t ->
                (t.apkContentsSigners.orEmpty().toList() +
                    (if (t.hasMultipleSigners()) emptyList() else t.signingCertificateHistory.orEmpty().toList()))
                    .map { it.toCharsString() }.toSet()
            }
            app.falak.player.data.UpdateKey.verdict(current, proven, exact = false)
        } else {
            @Suppress("DEPRECATION")
            val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            @Suppress("DEPRECATION")
            val theirs = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)?.signatures
            app.falak.player.data.UpdateKey.verdict(
                mine?.map { it.toCharsString() }?.toSet(),
                theirs?.map { it.toCharsString() }?.toSet(),
                exact = true,
            )
        }
    } catch (e: Exception) {
        app.falak.player.data.Caught.note("checking an update's key", e)
        app.falak.player.data.UpdateKey.Verdict.UNREADABLE
    }

    /** Checks the file's key (11.3: off the main thread, it reads the whole file), then opens Android's installer. */
    suspend fun install(context: Context, apk: File) {
        when (withContext(Dispatchers.IO) { keyOf(context, apk) }) {
            app.falak.player.data.UpdateKey.Verdict.OURS -> Unit
            app.falak.player.data.UpdateKey.Verdict.NOT_OURS -> { apk.delete(); throw NotOurs() }
            app.falak.player.data.UpdateKey.Verdict.UNREADABLE -> { apk.delete(); throw CantCheck() }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun JsonObject.text(key: String): String {
        val p = this[key] as? JsonPrimitive ?: return ""
        return if (p.isString || p.content != "null") p.content else ""
    }
}
