package com.quill.punchlock.diag

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Files that stay ONLY on this phone (nothing is uploaded anywhere).
 *
 * App-specific external folder (readable over USB/adb, or any file manager that can open Android/data):
 *   /sdcard/Android/data/com.quill.punchlock/files/punch-lock-store.json   mirror of the punch data
 *   /sdcard/Android/data/com.quill.punchlock/files/punch-lock-import.json  optional corrected punches (loaded on next app open)
 *   /sdcard/Android/data/com.quill.punchlock/files/logs/                  crash + event logs
 * Public copies written by the in-app Export / Save logs buttons:
 *   /sdcard/Download/PunchLock/
 */
object PhoneFiles {
    const val PUNCH_MIRROR = "punch-lock-store.json"
    const val PUNCH_IMPORT = "punch-lock-import.json"
    const val DOWNLOAD_SUBDIR = "PunchLock"

    fun baseDir(context: Context): File? = try {
        context.getExternalFilesDir(null) ?: context.filesDir
    } catch (_: Exception) {
        context.filesDir
    }

    fun logsDir(context: Context): File? = baseDir(context)?.let { File(it, "logs").apply { mkdirs() } }

    fun mirrorPunches(context: Context, rawJson: String) {
        try {
            val dir = baseDir(context) ?: return
            val tmp = File(dir, "$PUNCH_MIRROR.tmp")
            tmp.writeText(rawJson)
            val dst = File(dir, PUNCH_MIRROR)
            if (!tmp.renameTo(dst)) {
                dst.writeText(rawJson)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    /** Returns and consumes a pending import file, if one was pushed to the app folder. */
    fun takePendingImport(context: Context): String? {
        return try {
            val f = File(baseDir(context) ?: return null, PUNCH_IMPORT)
            if (!f.isFile) return null
            val text = f.readText()
            // Rename so it is applied once, but keep it around for inspection.
            f.renameTo(File(f.parentFile, "$PUNCH_IMPORT.applied-${System.currentTimeMillis()}"))
            text
        } catch (_: Exception) {
            null
        }
    }

    /** Saves text into Download/PunchLock (visible in the Files app). Returns a human path or null. */
    fun saveToDownloads(context: Context, name: String, mime: String, text: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                // Replace an older copy with the same name written by this app.
                try {
                    resolver.delete(
                        collection,
                        "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?",
                        arrayOf(name, "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOAD_SUBDIR/"),
                    )
                } catch (_: Exception) {
                }
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOAD_SUBDIR")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values) ?: return null
                resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: return null
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Download/$DOWNLOAD_SUBDIR/$name"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DOWNLOAD_SUBDIR)
                dir.mkdirs()
                File(dir, name).writeText(text)
                "Download/$DOWNLOAD_SUBDIR/$name"
            }
        } catch (_: Exception) {
            null
        }
    }
}
