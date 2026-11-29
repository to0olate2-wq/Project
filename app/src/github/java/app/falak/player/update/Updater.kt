package app.falak.player.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.falak.player.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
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

    /** What a download is doing ([progress]). */
    enum class Got { RUNNING, DONE, FAILED }

    /** The APK's file name (as released: ThePlayer-<version>-build<run>.apk). */
    fun fileName(info: UpdateInfo): String =
        Uri.parse(info.apkUrl).lastPathSegment?.takeIf { it.endsWith(".apk") } ?: "ThePlayer-build${info.build}.apk"

    /**
     * 8.62 (the owner: "bring back the old update method… avoid harmful or block message"; he picked "in-app
     * download"): Android's own download service fetches the APK, with its progress shown in the app, into Downloads
     * (Android 10+; 7–9: the app's own Download folder, which needs no permission). The app still holds no
     * permission to install (that is what Play Protect blocks): [openDownloads] shows the file, one tap installs it.
     * Null: the download service isn't there (fall back to [open]).
     */
    fun startDownload(context: Context, info: UpdateInfo): Long? = try {
        val dm = context.getSystemService(android.app.DownloadManager::class.java)
        val name = fileName(info)
        val req = android.app.DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("The Player update")
            .setDescription(info.title)
            .setMimeType("application/vnd.android.package-archive")
            .addRequestHeader("User-Agent", agent)
            .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), name).delete()
            req.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
        } else {
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)?.let { java.io.File(it, name).delete() }
            req.setDestinationInExternalFilesDir(context, android.os.Environment.DIRECTORY_DOWNLOADS, name)
        }
        dm?.enqueue(req)
    } catch (e: Exception) {
        null
    }

    /** The download [id]: running (with how far, when the size is known), done or failed. */
    fun progress(context: Context, id: Long): Pair<Got, Float?> {
        val dm = context.getSystemService(android.app.DownloadManager::class.java) ?: return Got.FAILED to null
        dm.query(android.app.DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return Got.FAILED to null
            val status = c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                android.app.DownloadManager.STATUS_SUCCESSFUL -> Got.DONE to 1f
                android.app.DownloadManager.STATUS_FAILED -> Got.FAILED to null
                else -> Got.RUNNING to (if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
            }
        }
        return Got.FAILED to null
    }

    /** Opens the list of downloads (the new APK on top): a tap on it installs. False: no such list on this device. */
    fun openDownloads(context: Context): Boolean {
        val tries = listOf(
            Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS),
            Intent(Intent.ACTION_VIEW).setDataAndType(
                android.provider.DocumentsContract.buildRootUri("com.android.providers.downloads.documents", "downloads"),
                "vnd.android.document/root",
            ),
        )
        for (intent in tries) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                // the next way
            }
        }
        return false
    }

    private fun JsonObject.text(key: String): String {
        val p = this[key] as? JsonPrimitive ?: return ""
        return if (p.isString || p.content != "null") p.content else ""
    }
}
