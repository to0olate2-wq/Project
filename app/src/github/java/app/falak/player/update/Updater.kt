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

    private fun JsonObject.text(key: String): String {
        val p = this[key] as? JsonPrimitive ?: return ""
        return if (p.isString || p.content != "null") p.content else ""
    }
}
