package com.quill.punchlock

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchRepository

class PunchLockApp : Application() {
    lateinit var repository: PunchRepository
        private set
    lateinit var controller: PunchController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        repository = PunchRepository(this)
        controller = PunchController(
            load = { repository.load() },
            save = { repository.save(it) },
            newId = { repository.newId() },
        )
        createNotificationChannel()
        controller.purgeExpired()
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
