package app.falak.player.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import android.provider.Settings
import android.os.Build
import app.falak.player.BuildConfig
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

    /**
     * 8.66 (the key moved out of the open repo): the update must carry the key this app is signed with now, or a
     * key that proves it took over from it (key rotation). Android refuses any other key anyway; this says so
     * plainly instead of the installer's "App not installed". A file Android can't read is left to the installer.
     */
    fun signedByUs(context: Context, apk: File): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            @Suppress("DEPRECATION")
            val mine = pm.getPackageInfo(context.packageName, flags).signingInfo
            @Suppress("DEPRECATION")
            val theirs = pm.getPackageArchiveInfo(apk.path, flags)?.signingInfo
            if (mine == null || theirs == null) {
                true
            } else {
                // The key this copy is signed with now; the file must hold it in its proven history.
                val current = mine.apkContentsSigners.orEmpty().toSet()
                val proven = theirs.apkContentsSigners.orEmpty().toSet() +
                    (if (theirs.hasMultipleSigners()) emptySet() else theirs.signingCertificateHistory.orEmpty().toSet())
                current.isEmpty() || proven.containsAll(current)
            }
        } else {
            @Suppress("DEPRECATION")
            val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures.orEmpty().toSet()
            @Suppress("DEPRECATION")
            val theirs = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)?.signatures?.toSet()
            theirs == null || mine.isEmpty() || theirs == mine
        }
    } catch (e: Exception) {
        true
    }

    fun install(context: Context, apk: File) {
        if (!signedByUs(context, apk)) {
            apk.delete()
            throw NotOurs()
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
