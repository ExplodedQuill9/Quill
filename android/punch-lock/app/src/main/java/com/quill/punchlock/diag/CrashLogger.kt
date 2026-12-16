package com.quill.punchlock.diag

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-phone crash + breadcrumb logger. Nothing leaves the phone.
 * logs/events.log (rotates to events.1.log at ~256 KB) holds breadcrumbs.
 * logs/crash-<time>.log holds each crash; the newest 10 are kept.
 */
object CrashLogger {
    private const val MAX_EVENTS_BYTES = 256 * 1024L
    private const val KEEP_CRASHES = 10
    private val lock = Any()
    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                writeCrash(thread, error)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
        event("app_start", deviceInfo(context))
    }

    fun deviceInfo(context: Context): String {
        val overlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context).toString() else "n/a"
        val version = try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName} (${if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode})"
        } catch (_: Exception) {
            "?"
        }
        return "punchLock=$version android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER} ${Build.MODEL} canDrawOverlays=$overlay"
    }

    fun event(name: String, detail: String = "") {
        val ctx = appContext ?: return
        synchronized(lock) {
            try {
                val dir = PhoneFiles.logsDir(ctx) ?: return
                val f = File(dir, "events.log")
                if (f.length() > MAX_EVENTS_BYTES) {
                    val old = File(dir, "events.1.log")
                    old.delete()
                    f.renameTo(old)
                }
                f.appendText("${now()} [$name] $detail\n")
            } catch (_: Throwable) {
            }
        }
    }

    private fun writeCrash(thread: Thread, error: Throwable) {
        val ctx = appContext ?: return
        synchronized(lock) {
            val dir = PhoneFiles.logsDir(ctx) ?: return
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            File(dir, "crash-$stamp.log").writeText(
                buildString {
                    appendLine("Punch Lock crash at ${now()}")
                    appendLine(deviceInfo(ctx))
                    appendLine("thread=${thread.name}")
                    appendLine(sw.toString())
                    appendLine("--- last events ---")
                    append(tailEvents(dir, 80))
                },
            )
            File(dir, "events.log").appendText("${now()} [crash] ${error.javaClass.name}: ${error.message}\n")
            val crashes = dir.listFiles { f -> f.name.startsWith("crash-") }?.sortedBy { it.name } ?: emptyList()
            if (crashes.size > KEEP_CRASHES) crashes.take(crashes.size - KEEP_CRASHES).forEach { it.delete() }
        }
    }

    private fun tailEvents(dir: File, lines: Int): String = try {
        File(dir, "events.log").readLines().takeLast(lines).joinToString("\n")
    } catch (_: Exception) {
        ""
    }

    /** All logs (device info, crashes newest first, recent events) as one text blob. */
    fun collectAll(context: Context): String {
        val dir = PhoneFiles.logsDir(context)
        return buildString {
            appendLine("Punch Lock diagnostics, exported ${now()}")
            appendLine(deviceInfo(context))
            appendLine()
            val crashes = dir?.listFiles { f -> f.name.startsWith("crash-") }?.sortedByDescending { it.name } ?: emptyList()
            appendLine("=== crash files: ${crashes.size} ===")
            for (c in crashes) {
                appendLine("--- ${c.name} ---")
                try { appendLine(c.readText()) } catch (_: Exception) {}
            }
            appendLine("=== events (older rotation first) ===")
            for (n in listOf("events.1.log", "events.log")) {
                val f = File(dir, n)
                if (f.isFile) try { appendLine(f.readText()) } catch (_: Exception) {}
            }
        }
    }

    fun hasCrash(context: Context): Boolean =
        PhoneFiles.logsDir(context)?.listFiles { f -> f.name.startsWith("crash-") }?.isNotEmpty() == true

    private fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
}
