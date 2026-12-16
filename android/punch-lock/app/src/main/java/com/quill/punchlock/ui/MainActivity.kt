package com.quill.punchlock.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.quill.punchlock.PunchLockApp
import com.quill.punchlock.R
import com.quill.punchlock.data.Expense
import com.quill.punchlock.data.PunchStore
import com.quill.punchlock.databinding.ActivityMainBinding
import com.quill.punchlock.util.TimeMath

/**
 * Punch Lock 1.0.4 main screen: the IN/OUT button, today, and a History view that browses
 * every stored week (Sun-Sat) with each day's punches, day and week totals, and expenses.
 * Nothing is ever deleted; there is no clear, share, export or overlay UI.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var weekOffset = 0
    private var lastPunchAt = 0L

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
        binding.prevWeekBtn.setOnClickListener {
            weekOffset -= 1
            renderHistory()
        }
        binding.nextWeekBtn.setOnClickListener {
            weekOffset += 1
            renderHistory()
        }

        com.quill.punchlock.diag.CrashLogger.event(
            "main_open",
            com.quill.punchlock.diag.CrashLogger.deviceInfo(this),
        )
        renderAll()
    }

    override fun onStart() {
        super.onStart()
        handler.post(tick)
        renderAll()
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        super.onStop()
    }

    private fun onPunch() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val app = PunchLockApp.instance
        com.quill.punchlock.diag.CrashLogger.event("punch_tap", "main button")
        val result = app.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
        com.quill.punchlock.diag.CrashLogger.event("punch_done", result.message)
    }

    private fun onLockToday() {
        val result = PunchLockApp.instance.controller.toggleLockToday()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun renderAll() {
        val store = PunchLockApp.instance.repository.load()
        renderClockOnly()
        renderToday(store)
        renderHistory()
    }

    private fun renderClockOnly() {
        val ctrl = PunchLockApp.instance.controller
        val open = ctrl.openSegment()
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
        val hours = TimeMath.msToHours(ctrl.weekTotalMs(PunchLockApp.instance.repository.load(), 0))
        binding.fortyMeter.text = "This week: ${"%.2f".format(hours)} / ${TimeMath.HOUR_GOAL.toInt()} h"
    }

    private fun renderToday(store: PunchStore) {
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
        } else {
            day.segments.forEachIndexed { i, seg ->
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
                        if (open) "On duty now" else if (day.locked) "Locked" else "",
                    ),
                )
            }
        }
        for (e in store.expenses.filter { it.date == todayKey }) {
            binding.todaySegments.addView(expenseLine(e))
        }
    }

    /** History: the selected Sun-Sat week, every day with its punches, totals, and that week's expenses. */
    private fun renderHistory() {
        val ctrl = PunchLockApp.instance.controller
        val store = PunchLockApp.instance.repository.load()
        val dates = TimeMath.weekDates(weekOffset)
        binding.weekRange.text =
            "${TimeMath.formatDayLabel(dates.first())} – ${TimeMath.formatDayLabel(dates.last())} · Sun–Sat" +
                if (weekOffset == 0) " · this week" else ""
        val hours = TimeMath.msToHours(ctrl.weekTotalMs(store, weekOffset))
        binding.weekTotal.text = "${"%.2f".format(hours)} hours"
        binding.weekProgress.progress = ((hours / TimeMath.HOUR_GOAL) * 100).toInt().coerceIn(0, 100)
        binding.weekDays.removeAllViews()
        val weekKeys = dates.map { TimeMath.dateKey(it) }
        for (cal in dates) {
            val key = TimeMath.dateKey(cal)
            val day = store.days[key]
            val dayHours = if (day != null) TimeMath.msToHours(TimeMath.dayTotalMs(day)) else 0.0
            val punches = day?.segments?.size ?: 0
            val flags = buildList {
                if (day?.locked == true) add("Locked")
                add(if (punches > 0) "$punches punch${if (punches == 1) "" else "es"}" else "No punches")
            }.joinToString(" · ")
            binding.weekDays.addView(
                segmentLine(TimeMath.formatDayLabel(cal), "${"%.2f".format(dayHours)} h", flags),
            )
            day?.segments?.forEachIndexed { i, seg ->
                val n = if (day.segments.size == 1) "" else " ${i + 1}"
                binding.weekDays.addView(
                    detailLine(
                        "    Punch$n: ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}" +
                            "   ${"%.2f".format(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                    ),
                )
            }
        }
        val weekExpenses = store.expenses.filter { it.date in weekKeys }.sortedBy { it.date }
        binding.expensesList.removeAllViews()
        if (weekExpenses.isEmpty()) {
            binding.expensesList.addView(metaLine(getString(R.string.no_expenses_week)))
        } else {
            val sum = weekExpenses.sumOf { it.amount }
            for (e in weekExpenses) binding.expensesList.addView(expenseLine(e))
            binding.expensesList.addView(
                detailLine(String.format(java.util.Locale.US, "Week expenses total: $%.2f", sum)),
            )
        }
    }

    private fun expenseLine(e: Expense): View {
        val miles = String.format(java.util.Locale.US, "%.1f mi", e.miles)
        val rate = String.format(java.util.Locale.US, "$%.2f/mi", e.rate)
        val amount = String.format(java.util.Locale.US, "$%.2f", e.amount)
        val meta = listOfNotNull("Expense · $miles x $rate", e.note).joinToString("\n")
        return segmentLine("${TimeMath.formatDayLabel(TimeMath.parseDateKey(e.date))}: ${e.description}", amount, meta)
    }

    private fun detailLine(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink_soft))
            textSize = 13f
            setPadding(0, 0, 0, 6)
        }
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
        if (meta.isNotEmpty()) box.addView(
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
}
