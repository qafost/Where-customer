package com.razmera.locator.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** A copy of the names in the phone's public storage, outside the app's private data. */
object Backup {
    private const val FILE_NAME = "razmera-locator-backup.json" // the name the WebView release wrote
    private const val NEW_NAME = "ayn-elsabona-backup.json"
    private const val RELATIVE = "Download/Razmera"

    fun save(context: Context, json: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cr = context.contentResolver
                val uri = find(context, FILE_NAME) ?: find(context, NEW_NAME)
                val target = uri ?: run {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, NEW_NAME)
                        put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE)
                    }
                    cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                } ?: return
                cr.openOutputStream(target, "wt")?.use { it.write(json.toByteArray()) }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                File(dir, NEW_NAME).writeText(json)
            }
        } catch (e: Exception) {
        }
    }

    fun exists(context: Context): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return find(context, FILE_NAME) != null || find(context, NEW_NAME) != null
            }
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            return File(dir, FILE_NAME).exists() || File(dir, NEW_NAME).exists()
        } catch (e: Exception) {
            return false
        }
    }

    fun load(context: Context): String? {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = find(context, FILE_NAME) ?: find(context, NEW_NAME)
                if (uri != null) {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                    if (!text.isNullOrBlank()) return text
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                listOf(File(dir, FILE_NAME), File(dir, NEW_NAME)).firstOrNull { it.exists() }?.let {
                    return it.readText()
                }
            }
        } catch (e: Exception) {
        }
        return null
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
