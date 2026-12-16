package com.quill.punchlock.diag

import android.content.Context
import java.io.File

/**
 * Files that stay ONLY on this phone (nothing is uploaded anywhere).
 *
 * App-specific external folder (readable over USB/adb, or any file manager that can open Android/data):
 *   /sdcard/Android/data/com.quill.punchlock/files/punch-lock-store.json   mirror of the punch data
 *   /sdcard/Android/data/com.quill.punchlock/files/punch-lock-import.json  optional corrected punches (loaded on next app open)
 *   /sdcard/Android/data/com.quill.punchlock/files/logs/                  crash + event logs
 */
object PhoneFiles {
    const val PUNCH_MIRROR = "punch-lock-store.json"
    const val PUNCH_IMPORT = "punch-lock-import.json"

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
}
