package com.razmera.locator.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * A copy of the names in the phone's public storage, outside the app's private data.
 *
 * New copies go to Download/WhereCustomer. The copy the old WebView release wrote stays
 * readable (Download/Razmera/razmera-locator-backup.json) so a restore never loses data.
 */
object Backup {
    private const val NEW_NAME = "where-customer-backup.json"
    private const val NEW_RELATIVE = "Download/WhereCustomer"

    private const val LEGACY_NAME = "razmera-locator-backup.json"
    private const val LEGACY_ALT = "ayn-elsabona-backup.json"
    private const val LEGACY_RELATIVE = "Download/Razmera"

    /** Writes to the new folder; if an older copy exists it is left untouched. */
    fun save(context: Context, json: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cr = context.contentResolver
                val target = find(context, NEW_NAME) ?: run {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, NEW_NAME)
                        put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, NEW_RELATIVE)
                    }
                    cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                } ?: return
                cr.openOutputStream(target, "wt")?.use { it.write(json.toByteArray()) }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "WhereCustomer"
                )
                if (!dir.exists()) dir.mkdirs()
                File(dir, NEW_NAME).writeText(json)
            }
        } catch (e: Exception) {
        }
    }

    fun exists(context: Context): Boolean = locate(context) != null

    fun load(context: Context): String? {
        try {
            val uri = locate(context) ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                if (!text.isNullOrBlank()) return text
            } else {
                val path = uri.path ?: return null
                val file = File(path)
                if (file.exists()) return file.readText()
            }
        } catch (e: Exception) {
        }
        return null
    }

    /** New file first, then whatever the old release left behind. */
    private fun locate(context: Context): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                find(context, NEW_NAME) ?: find(context, LEGACY_NAME) ?: find(context, LEGACY_ALT)
            } else {
                @Suppress("DEPRECATION")
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val candidates = listOf(
                    File(File(downloads, "WhereCustomer"), NEW_NAME),
                    File(File(downloads, "Razmera"), LEGACY_NAME),
                    File(File(downloads, "Razmera"), LEGACY_ALT),
                    File(downloads, LEGACY_NAME),
                    File(downloads, LEGACY_ALT)
                )
                candidates.firstOrNull { it.exists() }?.let { Uri.fromFile(it) }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun find(context: Context, name: String): Uri? {
        val cr = context.contentResolver
        val cursor = cr.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(name),
            null
        )
        cursor?.use {
            if (it.moveToFirst()) {
                return android.content.ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, it.getLong(0)
                )
            }
        }
        return null
    }
}
