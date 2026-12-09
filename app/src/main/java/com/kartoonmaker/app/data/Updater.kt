package com.kartoonmaker.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kartoonmaker.app.BuildConfig
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val build: Int,
    val title: String,
    val notes: String,
    val date: String,
    val apkUrl: String?,
    val apkSize: Long,
)

/**
 * Checks the app's GitHub Releases for newer builds, downloads the APK and hands it to Android's installer.
 * Release tags look like "build-42"; 42 is compared with this app's versionCode.
 */
object Updater {
    private const val APK_NAME = "KartoonMaker.apk"

    val currentBuild: Int get() = BuildConfig.VERSION_CODE

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "KartoonMaker/${BuildConfig.VERSION_NAME}")
        }

    /** Newest releases first. Throws on network problems. */
    fun releases(limit: Int = 15): List<ReleaseInfo> {
        val con = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=$limit")
        try {
            if (con.responseCode != 200) error("GitHub answered ${con.responseCode}")
            val arr = JSONArray(con.inputStream.bufferedReader().readText())
            val out = ArrayList<ReleaseInfo>()
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val build = r.optString("tag_name").substringAfterLast('-').toIntOrNull() ?: continue
                var url: String? = null
                var size = 0L
                val assets = r.optJSONArray("assets")
                if (assets != null) for (k in 0 until assets.length()) {
                    val a = assets.getJSONObject(k)
                    if (a.optString("name") == APK_NAME) { url = a.optString("browser_download_url"); size = a.optLong("size") }
                }
                out.add(ReleaseInfo(build, r.optString("name"), r.optString("body").trim(),
                    r.optString("published_at").take(10), url, size))
            }
            return out.sortedByDescending { it.build }
        } finally {
            con.disconnect()
        }
    }

    /** Downloads the APK, reporting progress 0..1. */
    fun download(context: Context, r: ReleaseInfo, progress: (Float) -> Unit): File {
        val url = r.apkUrl ?: error("This build has no APK attached")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "KartoonMaker-${r.build}.apk")
        val con = open(url)
        con.setRequestProperty("Accept", "application/octet-stream")
        try {
            if (con.responseCode != 200) error("Download failed (${con.responseCode})")
            val total = con.contentLengthLong.takeIf { it > 0 } ?: r.apkSize
            con.inputStream.use { input ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        done += n
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        } finally {
            con.disconnect()
        }
        return out
    }

    /** Android 8+ needs the user to allow this app to install updates. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", apk)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}
