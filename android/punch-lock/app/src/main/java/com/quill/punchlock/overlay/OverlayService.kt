package com.quill.punchlock.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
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
        startForeground(NOTIF_ID, buildNotification())
        addBubble()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> refreshBubble()
        }
        return START_STICKY
    }

    override fun onDestroy() {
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
        view.setOnTouchListener { _, event ->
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
                    windowManager.updateViewLayout(view, p)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onBubbleTap()
                    true
                }
                else -> false
            }
        }
        bubbleView = view
        params = p
        windowManager.addView(view, p)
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
        val result = PunchLockApp.instance.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        refreshBubble()
        sendBroadcast(Intent(ACTION_STORE_CHANGED).setPackage(packageName))
        startForeground(NOTIF_ID, buildNotification())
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
