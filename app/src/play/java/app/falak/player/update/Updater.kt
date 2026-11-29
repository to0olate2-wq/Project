package app.falak.player.update

import android.content.Context
import okhttp3.OkHttpClient

class UpdateInfo(
    val build: Int,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
)

/**
 * Google Play build: updates come from Google Play only, so there is no update code here at all
 * (Play doesn't allow apps to download or install their own updates). Same API as the GitHub
 * build's Updater so the rest of the app compiles unchanged.
 */
object Updater {
    val enabled: Boolean get() = false

    fun check(http: OkHttpClient): UpdateInfo? = null

    val page: String get() = ""

    fun open(context: Context, info: UpdateInfo): Boolean = false

    enum class Got { RUNNING, DONE, FAILED }

    fun fileName(info: UpdateInfo): String = ""

    fun startDownload(context: Context, info: UpdateInfo): Long? = null

    fun progress(context: Context, id: Long): Pair<Got, Float?> = Got.FAILED to null

    fun openDownloads(context: Context): Boolean = false
}
