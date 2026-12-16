package com.quill.punchlock.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.quill.punchlock.PunchLockApp
import com.quill.punchlock.R
import com.quill.punchlock.databinding.ActivityMainBinding
import com.quill.punchlock.overlay.OverlayService
import com.quill.punchlock.util.TimeMath

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var weekOffset = 0
    private var lastPunchAt = 0L
    private var suppressOverlaySwitchCallback = false

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* optional */ }

    private val storeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            renderAll()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            renderClockOnly()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.punchBtn.setOnClickListener { onPunch() }
        binding.lockTodayBtn.setOnClickListener { onLockToday() }
        binding.shareTodayBtn.setOnClickListener { shareToday() }
        binding.shareWeekBtn.setOnClickListener { shareWeek() }
        binding.prevWeekBtn.setOnClickListener {
            weekOffset -= 1
            renderWeek()
        }
        binding.nextWeekBtn.setOnClickListener {
            weekOffset += 1
            renderWeek()
        }
        binding.clearWeekBtn.setOnClickListener { clearWeek() }
        binding.overlayPermissionBtn.setOnClickListener { openOverlaySettings() }
        binding.workerName.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                PunchLockApp.instance.controller.setWorkerName(binding.workerName.text?.toString().orEmpty())
            }
        }
        binding.overlaySwitch.setOnCheckedChangeListener { _, checked ->
            if (suppressOverlaySwitchCallback) return@setOnCheckedChangeListener
            PunchLockApp.instance.controller.setOverlayEnabled(checked)
            if (checked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                    maybePromptOverlay()
                } else {
                    ensureOverlay()
                }
            } else {
                stopOverlay()
            }
        }

        binding.exportPunchesBtn.setOnClickListener { exportPunches() }
        binding.shareLogsBtn.setOnClickListener { shareLogs() }
        com.quill.punchlock.diag.CrashLogger.event(
            "main_open",
            com.quill.punchlock.diag.CrashLogger.deviceInfo(this),
        )

        requestNotifIfNeeded()
        renderAll()
    }

    /** Writes punches JSON + logs to Download/PunchLock and opens the share sheet. Stays on this phone unless the user shares it. */
    private fun exportPunches() {
        val json = PunchLockApp.instance.repository.exportJson()
        val saved = com.quill.punchlock.diag.PhoneFiles.saveToDownloads(this, "punch-lock-store.json", "application/json", json)
        com.quill.punchlock.diag.CrashLogger.event("export_punches", saved ?: "downloads write failed")
        shareFile("punch-lock-store.json", json, "application/json", "Punch Lock punch data")
        if (saved != null) Toast.makeText(this, "Saved to $saved", Toast.LENGTH_LONG).show()
    }

    private fun shareLogs() {
        val text = com.quill.punchlock.diag.CrashLogger.collectAll(this)
        val saved = com.quill.punchlock.diag.PhoneFiles.saveToDownloads(this, "punch-lock-logs.txt", "text/plain", text)
        shareFile("punch-lock-logs.txt", text, "text/plain", "Punch Lock crash / diagnostic log")
        if (saved != null) Toast.makeText(this, "Saved to $saved", Toast.LENGTH_LONG).show()
    }

    private fun shareFile(name: String, text: String, mime: String, title: String) {
        try {
            val dir = java.io.File(com.quill.punchlock.diag.PhoneFiles.baseDir(this), "share").apply { mkdirs() }
            val f = java.io.File(dir, name)
            f.writeText(text)
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, title))
        } catch (e: Exception) {
            com.quill.punchlock.diag.CrashLogger.event("share_failed", e.toString())
            Toast.makeText(this, "Could not open share. The file is still saved on this phone.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(OverlayService.ACTION_STORE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(storeReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(storeReceiver, filter)
        }
        handler.post(tick)
        val store = PunchLockApp.instance.repository.load()
        if (store.overlayEnabled) ensureOverlay()
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        try {
            unregisterReceiver(storeReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    private fun onPunch() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val app = PunchLockApp.instance
        app.fix.beforePunch()
        com.quill.punchlock.diag.CrashLogger.event("punch_tap", "main button")
        val result = app.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
        refreshOverlay()
        // Reaching here means the punch path did not crash.
        if (app.fix.afterPunchCompleted()) {
            com.quill.punchlock.diag.CrashLogger.event("test_punch_removed", "first punch after 1.0.1 install undone")
            renderAll()
            refreshOverlay()
            Toast.makeText(this, R.string.test_punch_removed, Toast.LENGTH_LONG).show()
        }
        com.quill.punchlock.diag.CrashLogger.event("punch_done", result.message)
    }

    private fun onLockToday() {
        val result = PunchLockApp.instance.controller.toggleLockToday()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun shareToday() {
        val ctrl = PunchLockApp.instance.controller
        val store = ctrl.purgeExpired()
        val open = ctrl.openSegment(store)
        val today = TimeMath.dateKey()
        if (store.days[today]?.segments.isNullOrEmpty()) {
            Toast.makeText(this, R.string.no_punches_today, Toast.LENGTH_SHORT).show()
            return
        }
        if (open?.first?.date == today) {
            Toast.makeText(this, "Punch out first so today’s total is complete.", Toast.LENGTH_SHORT).show()
            return
        }
        val text = ctrl.buildDaySummary(store, today)
        shareText("Punch Lock daily hours", text)
        ctrl.markDaysShared(listOf(today))
        renderAll()
    }

    private fun shareWeek() {
        val ctrl = PunchLockApp.instance.controller
        val store = ctrl.purgeExpired()
        val open = ctrl.openSegment(store)
        val weekKeys = TimeMath.weekDates(weekOffset).map { TimeMath.dateKey(it) }
        if (open != null && open.first.date in weekKeys) {
            Toast.makeText(this, "Punch out first so the week total is complete.", Toast.LENGTH_SHORT).show()
            return
        }
        if (ctrl.weekTotalMs(store, weekOffset) <= 0) {
            Toast.makeText(this, "No hours this week to share.", Toast.LENGTH_SHORT).show()
            return
        }
        val text = ctrl.buildWeekSummary(store, weekOffset)
        shareText("Punch Lock weekly hours", text)
        ctrl.markDaysShared(weekKeys)
        renderAll()
    }

    private fun clearWeek() {
        AlertDialog.Builder(this)
            .setMessage("Clear this Sunday–Saturday week from your phone? This cannot be undone.")
            .setPositiveButton(android.R.string.ok) { _, _ ->
                PunchLockApp.instance.controller.clearWeek(weekOffset)
                Toast.makeText(this, "That week is cleared from this phone.", Toast.LENGTH_SHORT).show()
                renderAll()
                refreshOverlay()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    private fun renderAll() {
        val ctrl = PunchLockApp.instance.controller
        val store = ctrl.purgeExpired()
        binding.workerName.setText(store.workerName)
        suppressOverlaySwitchCallback = true
        binding.overlaySwitch.isChecked = store.overlayEnabled
        suppressOverlaySwitchCallback = false
        renderClockOnly()
        renderToday(store)
        renderWeek()
    }

    private fun renderClockOnly() {
        val open = PunchLockApp.instance.controller.openSegment()
        if (open != null) {
            binding.clockAction.text = getString(R.string.action_out)
            binding.clockTime.text = TimeMath.formatElapsed(TimeMath.segmentDurationMs(open.second))
            binding.clockCaption.text = getString(R.string.tap_out)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_out)
            binding.punchBtn.contentDescription = getString(R.string.action_out)
        } else {
            binding.clockAction.text = getString(R.string.action_in)
            binding.clockTime.text = TimeMath.formatClock()
            binding.clockCaption.text = getString(R.string.tap_in)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_in)
            binding.punchBtn.contentDescription = getString(R.string.action_in)
        }
        val hours = TimeMath.msToHours(PunchLockApp.instance.controller.weekTotalMs(PunchLockApp.instance.repository.load(), 0))
        binding.fortyMeter.text = "This week: ${"%.2f".format(hours)} / ${TimeMath.HOUR_GOAL.toInt()} h"
    }

    private fun renderToday(store: com.quill.punchlock.data.PunchStore) {
        val todayKey = TimeMath.dateKey()
        val day = store.days[todayKey]
        val total = if (day != null) TimeMath.dayTotalMs(day) else 0L
        binding.todayTotal.text = "${"%.2f".format(TimeMath.msToHours(total))} h"
        binding.lockTodayBtn.text = getString(
            if (day?.locked == true) R.string.unlock_today else R.string.lock_today,
        )
        binding.todaySegments.removeAllViews()
        if (day == null || day.segments.isEmpty()) {
            binding.todaySegments.addView(metaLine(getString(R.string.no_punches_today)))
            return
        }
        day.segments.forEachIndexed { i, seg ->
            if (i > 0) {
                val prev = day.segments[i - 1]
                if (prev.outAt != null) {
                    val gap = seg.inAt - prev.outAt
                    if (gap > 0) {
                        binding.todaySegments.addView(
                            segmentLine(
                                "Between punches",
                                TimeMath.formatGap(gap),
                                "Off duty · not counted",
                            ),
                        )
                    }
                }
            }
            val label = when {
                day.segments.size == 1 -> "Punch"
                i == 0 -> "Punch 1"
                else -> "Punch ${i + 1} · call-in / split"
            }
            val open = seg.outAt == null
            binding.todaySegments.addView(
                segmentLine(
                    "$label: ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}",
                    "${"%.2f".format(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                    if (open) "On duty now" else "On-duty time" + if (day.locked) " · Locked" else "",
                ),
            )
        }
    }

    private fun renderWeek() {
        val ctrl = PunchLockApp.instance.controller
        val store = PunchLockApp.instance.repository.load()
        val dates = TimeMath.weekDates(weekOffset)
        binding.weekRange.text =
            "${TimeMath.formatDayLabel(dates.first())} – ${TimeMath.formatDayLabel(dates.last())} · Sun–Sat"
        val hours = TimeMath.msToHours(ctrl.weekTotalMs(store, weekOffset))
        binding.weekTotal.text = "${"%.2f".format(hours)} hours"
        binding.weekProgress.progress = ((hours / TimeMath.HOUR_GOAL) * 100).toInt().coerceIn(0, 100)
        binding.shareHint.text = when {
            weekOffset == 0 && hours >= TimeMath.HOUR_GOAL ->
                "You hit ~40. Share today or the full week — whichever your manager wants."
            weekOffset == 0 && hours >= TimeMath.HOUR_NEAR ->
                "Close to 40 — ${"%.2f".format(TimeMath.HOUR_GOAL - hours)} h left."
            else -> getString(R.string.share_hint)
        }
        binding.weekDays.removeAllViews()
        for (cal in dates) {
            val key = TimeMath.dateKey(cal)
            val day = store.days[key]
            val dayHours = if (day != null) TimeMath.msToHours(TimeMath.dayTotalMs(day)) else 0.0
            val punches = day?.segments?.size ?: 0
            val flags = buildList {
                if (day?.locked == true) add("Locked")
                if (day?.shared == true) add("Shared")
                add(if (punches > 0) "$punches punch${if (punches == 1) "" else "es"}" else "No punches")
            }.joinToString(" · ")
            binding.weekDays.addView(
                segmentLine(TimeMath.formatDayLabel(cal), "${"%.2f".format(dayHours)} h", flags),
            )
        }
        binding.shareWeekBtn.isEnabled = hours > 0
        binding.shareTodayBtn.isEnabled = (store.days[TimeMath.dateKey()]?.segments?.isNotEmpty() == true)
    }

    private fun segmentLine(title: String, value: String, meta: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 12)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        row.addView(
            TextView(this).apply {
                text = title
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink))
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        row.addView(
            TextView(this).apply {
                text = value
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink))
                textSize = 14f
            },
        )
        box.addView(row)
        box.addView(
            TextView(this).apply {
                text = meta
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink_muted))
                textSize = 12f
            },
        )
        return box
    }

    private fun metaLine(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink_muted))
            textSize = 14f
            setPadding(0, 8, 0, 8)
        }
    }

    private fun ensureOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return
        }
        val intent = Intent(this, OverlayService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
            // ForegroundServiceStartNotAllowedException etc. The bubble is optional.
        }
    }

    private fun stopOverlay() {
        stopService(Intent(this, OverlayService::class.java))
    }

    private fun refreshOverlay() {
        // startService() on a stopped OverlayService creates it, and its onCreate adds the
        // floating bubble. Without "Display over other apps" that used to crash the app on
        // every punch. Only talk to the service when the bubble is allowed to exist.
        if (!PunchLockApp.instance.repository.load().overlayEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) return
        try {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_REFRESH))
        } catch (_: Exception) {
            // Never let an overlay refresh take down the punch itself.
        }
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        startActivity(intent)
    }

    private fun maybePromptOverlay() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (Settings.canDrawOverlays(this)) return
        if (!PunchLockApp.instance.repository.load().overlayEnabled) return
        AlertDialog.Builder(this)
            .setMessage(R.string.overlay_needed)
            .setPositiveButton(R.string.grant_overlay) { _, _ -> openOverlaySettings() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun requestNotifIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
