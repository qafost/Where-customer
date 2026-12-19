package com.razmera.locator.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One available release, read from version.json in the repo. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val size: Long,
    val notes: String
)

/**
 * In-app updates.
 *
 * The app is offline-first, so a failed check is silent: no network, no message, nothing happens.
 * The only place an APK may come from is this repo's releases, and the URL is checked for it
 * before anything is downloaded.
 */
object Updater {
    private const val MANIFEST_URL =
        "https://raw.githubusercontent.com/qafost/Where-customer/main/version.json"
    /**
     * The APK is published inside the repo (releases/<tag>/app-release.apk), so the download
     * link is the raw file. Release-asset links are also accepted in case one exists.
     */
    private val ALLOWED_APK_PREFIXES = listOf(
        "https://github.com/qafost/Where-customer/raw/main/releases/",
        "https://raw.githubusercontent.com/qafost/Where-customer/main/releases/",
        "https://github.com/qafost/Where-customer/releases/download/"
    )

    fun currentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
    } catch (t: Throwable) {
        "—"
    }

    fun currentVersionCode(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
    } catch (t: Throwable) {
        0
    }

    /** Returns the newer release, or null when the app is current or the check failed. */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val connection = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            connection.disconnect()
            val json = JSONObject(body)
            val code = json.optInt("versionCode", 0)
            if (code <= currentVersionCode(context)) return@withContext null
            val apk = json.optString("apk")
            // Only this repo's own files are trusted, whatever the host path looks like.
            if (ALLOWED_APK_PREFIXES.none { apk.startsWith(it) }) return@withContext null
            UpdateInfo(
                versionCode = code,
                versionName = json.optString("versionName", code.toString()),
                apkUrl = apk,
                size = json.optLong("size", 0L),
                notes = json.optString("notes", "")
            )
        } catch (t: Throwable) {
            null
        }
    }

    fun download(context: Context, info: UpdateInfo): Long? = try {
        clearOldDownloads(context)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
            setTitle("أين الزبونة؟ ${info.versionName}")
            setDescription("بيحمّل التحديث")
            setMimeType("application/vnd.android.package-archive")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            setDestinationInExternalFilesDir(context, null, fileName(info.versionCode))
        }
        manager.enqueue(request)
    } catch (t: Throwable) {
        null
    }

    private fun fileName(versionCode: Int) = "update-$versionCode.apk"

    /** Percent downloaded, whether it finished, and whether it failed. */
    fun progress(context: Context, downloadId: Long): Triple<Int, Boolean, Boolean> {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(downloadId))
            ?: return Triple(0, false, false)
        cursor.use {
            if (!it.moveToFirst()) return Triple(0, false, false)
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val failed = status == DownloadManager.STATUS_FAILED
            val done = status == DownloadManager.STATUS_SUCCESSFUL
            val soFar = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val percent = if (total > 0) ((soFar * 100) / total).toInt() else 0
            return Triple(percent.coerceIn(0, 100), done, failed)
        }
    }

    fun cancel(context: Context, downloadId: Long) {
        try {
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(downloadId)
        } catch (t: Throwable) {
            // nothing to cancel
        }
    }

    /** The fallback when the in-app download cannot finish. */
    fun openInBrowser(context: Context, url: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            // nothing else to try
        }
    }

    fun canInstall(context: Context): Boolean = try {
        context.packageManager.canRequestPackageInstalls()
    } catch (t: Throwable) {
        true
    }

    fun openInstallPermission(context: Context) {
        try {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                .setData(Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (t: Throwable) {
            try {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (ignored: Throwable) {
                // the phone has no such settings screen; the installer will ask instead
            }
        }
    }

    /** Opens the Android installer for the downloaded APK. */
    fun install(context: Context, versionCode: Int): Boolean {
      try {
        val file = File(context.getExternalFilesDir(null), fileName(versionCode))
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        return true
      } catch (t: Throwable) {
        return false
      }
    }

    /** Old update files are removed once the version they carry is installed (or before a new one). */
    fun clearOldDownloads(context: Context) {
        try {
            val dir = context.getExternalFilesDir(null) ?: return
            val current = currentVersionCode(context)
            dir.listFiles()?.forEach { file ->
                val match = Regex("update-(\\d+)\\.apk").find(file.name) ?: return@forEach
                val code = match.groupValues[1].toIntOrNull() ?: return@forEach
                if (code <= current) file.delete()
            }
        } catch (t: Throwable) {
            // cleanup is best effort
        }
    }
}
