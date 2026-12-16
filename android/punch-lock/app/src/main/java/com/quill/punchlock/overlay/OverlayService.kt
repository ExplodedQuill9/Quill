package com.quill.punchlock.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.provider.Settings
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.quill.punchlock.PunchLockApp
import com.quill.punchlock.R
import com.quill.punchlock.ui.MainActivity
import com.quill.punchlock.util.TimeMath
import kotlin.math.abs

/**
 * Floating clock bubble drawn over other apps (SYSTEM_ALERT_WINDOW).
 * Pattern: TYPE_APPLICATION_OVERLAY + WindowManager, draggable bubble,
 * tap toggles IN/OUT — same interaction model as common Android overlay clocks
 * (Eve-style floating control; Eve source was not in accessible ExplodedQuill9 repos).
 */
class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastPunchAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            refreshBubble()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        com.quill.punchlock.diag.CrashLogger.event("overlay_service_create", com.quill.punchlock.diag.CrashLogger.deviceInfo(this))
        // Must go foreground promptly even if we stop right after, otherwise
        // Android throws ForegroundServiceDidNotStartInTimeException.
        if (!goForeground()) {
            stopSelf()
            return
        }
        if (!canShowBubble()) {
            // No "Display over other apps" permission (or bubble turned off):
            // never try to add the overlay window, it throws BadTokenException
            // and kills the whole app.
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        addBubble()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Also covers a system restart (null intent) of a service that was started
        // but never reached onCreate's foreground call.
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!canShowBubble()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubbleView == null) addBubble()
        when (intent?.action) {
            ACTION_REFRESH -> refreshBubble()
        }
        return START_STICKY
    }

    private fun canShowBubble(): Boolean {
        val enabled = try {
            PunchLockApp.instance.repository.load().overlayEnabled
        } catch (_: Exception) {
            true
        }
        if (!enabled) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
    }

    private fun goForeground(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIF_ID, buildNotification())
            }
            com.quill.punchlock.diag.CrashLogger.event("overlay_foreground_ok")
            true
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when restarted in background
            com.quill.punchlock.diag.CrashLogger.event("overlay_foreground_failed", e.toString())
            false
        }
    }

    override fun onDestroy() {
        com.quill.punchlock.diag.CrashLogger.event("overlay_service_destroy")
        handler.removeCallbacks(tick)
        removeBubble()
        super.onDestroy()
    }

    private fun addBubble() {
        if (bubbleView != null) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 48
            y = 240
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = p.x
                    startY = p.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    p.x = startX + dx
                    p.y = startY + dy
                    try {
                        windowManager.updateViewLayout(view, p)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performClick()
                        onBubbleTap()
                    }
                    true
                }
                else -> false
            }
        }
        try {
            windowManager.addView(view, p)
        } catch (e: Exception) {
            // Permission revoked between the check and addView, or OEM refusal.
            bubbleView = null
            params = null
            stopSelf()
            return
        }
        bubbleView = view
        params = p
        refreshBubble()
    }

    private fun removeBubble() {
        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        bubbleView = null
    }

    private fun onBubbleTap() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val app = PunchLockApp.instance
        app.fix.beforePunch()
        com.quill.punchlock.diag.CrashLogger.event("punch_tap", "overlay bubble")
        val result = app.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        refreshBubble()
        sendBroadcast(Intent(ACTION_STORE_CHANGED).setPackage(packageName))
        goForeground()
        if (app.fix.afterPunchCompleted()) {
            com.quill.punchlock.diag.CrashLogger.event("test_punch_removed", "first punch after 1.0.1 install undone")
            refreshBubble()
            sendBroadcast(Intent(ACTION_STORE_CHANGED).setPackage(packageName))
            goForeground()
        }
    }

    private fun refreshBubble() {
        val view = bubbleView ?: return
        val action = view.findViewById<TextView>(R.id.bubbleAction)
        val timer = view.findViewById<TextView>(R.id.bubbleTimer)
        val face = view.findViewById<LinearLayout>(R.id.bubbleFace)
        val open = PunchLockApp.instance.controller.openSegment()
        if (open != null) {
            val (_, seg) = open
            action.text = getString(R.string.action_out)
            timer.text = TimeMath.formatElapsed(TimeMath.segmentDurationMs(seg))
            face.setBackgroundResource(R.drawable.bg_overlay_face_out)
        } else {
            action.text = getString(R.string.action_in)
            timer.text = TimeMath.formatClock()
            face.setBackgroundResource(R.drawable.bg_overlay_face_in)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PunchLockApp.instance.controller.openSegment()
        val text = if (open != null) {
            getString(R.string.notif_on_duty, TimeMath.formatElapsed(TimeMath.segmentDurationMs(open.second)))
        } else {
            getString(R.string.notif_ready)
        }
        return NotificationCompat.Builder(this, PunchLockApp.CHANNEL_OVERLAY)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.quill.punchlock.STOP_OVERLAY"
        const val ACTION_REFRESH = "com.quill.punchlock.REFRESH_OVERLAY"
        const val ACTION_STORE_CHANGED = "com.quill.punchlock.STORE_CHANGED"
        private const val NOTIF_ID = 7101
    }
}
