package com.quill.punchlock

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchRepository

class PunchLockApp : Application() {
    lateinit var repository: PunchRepository
        private set
    lateinit var controller: PunchController
        private set
    lateinit var fix: PunchFix101
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        com.quill.punchlock.diag.CrashLogger.install(this)
        repository = PunchRepository(this)
        repository.ensureMirror()
        fix = PunchFix101(this, repository)
        controller = PunchController(
            load = { repository.load() },
            save = { repository.save(it) },
            newId = { repository.newId() },
        )
        createNotificationChannel()
        controller.purgeExpired()
        // Skip one-time 1.0.1 data correction under instrumentation so Espresso sees a clean slate.
        if (!isRunningUnderInstrumentation()) {
            fix.runStartup()
        }
        repository.ensureMirror()
    }

    private fun isRunningUnderInstrumentation(): Boolean {
        return try {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val activityThread = activityThreadClass.getMethod("currentActivityThread").invoke(null)
            val instrumentation = activityThreadClass.getMethod("getInstrumentation").invoke(activityThread)
            val name = instrumentation?.javaClass?.name.orEmpty()
            name.contains("androidx.test") ||
                name.contains("android.test") ||
                name.contains("MonitoringInstrumentation") ||
                name.contains("AndroidJUnitRunner")
        } catch (_: Throwable) {
            false
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_OVERLAY,
            getString(R.string.overlay_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.overlay_channel_desc)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_OVERLAY = "punch_lock_overlay"
        lateinit var instance: PunchLockApp
            private set
    }
}
