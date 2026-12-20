package com.quill.punchlock.util

import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.Segment
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeMath {
    const val HOUR_GOAL = 40.0
    const val HOUR_NEAR = 36.0

    fun pad(n: Int): String = n.toString().padStart(2, '0')

    fun dateKey(cal: Calendar = Calendar.getInstance()): String {
        return "${cal.get(Calendar.YEAR)}-${pad(cal.get(Calendar.MONTH) + 1)}-${pad(cal.get(Calendar.DAY_OF_MONTH))}"
    }

    fun calendarAt(nowMs: Long): Calendar = Calendar.getInstance().apply { timeInMillis = nowMs }

    fun dateKey(nowMs: Long): String = dateKey(calendarAt(nowMs))

    fun parseDateKey(key: String): Calendar {
        val parts = key.split("-").map { it.toInt() }
        return Calendar.getInstance().apply {
            set(parts[0], parts[1] - 1, parts[2], 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }


    fun startOfWeek(cal: Calendar = Calendar.getInstance()): Calendar {
        val d = cal.clone() as Calendar
        d.set(Calendar.HOUR_OF_DAY, 0)
        d.set(Calendar.MINUTE, 0)
        d.set(Calendar.SECOND, 0)
        d.set(Calendar.MILLISECOND, 0)
        val dow = d.get(Calendar.DAY_OF_WEEK) // Sun=1
        d.add(Calendar.DAY_OF_MONTH, -(dow - Calendar.SUNDAY))
        return d
    }

    fun weekDates(offset: Int = 0, now: Calendar = Calendar.getInstance()): List<Calendar> {
        val start = startOfWeek(now)
        start.add(Calendar.DAY_OF_MONTH, offset * 7)
        return (0 until 7).map { i ->
            (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }
        }
    }

    fun segmentDurationMs(seg: Segment, now: Long = System.currentTimeMillis()): Long {
        val end = seg.outAt ?: now
        return maxOf(0L, end - seg.inAt)
    }

    fun dayTotalMs(day: DayRecord, now: Long = System.currentTimeMillis()): Long {
        return day.segments.sumOf { segmentDurationMs(it, now) }
    }

    fun msToHours(ms: Long): Double = ms / 3_600_000.0

    fun formatElapsed(ms: Long): String {
        val totalSec = maxOf(0L, ms / 1000)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return "$h:${pad(m.toInt())}:${pad(s.toInt())}"
    }

    fun formatClock(now: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        var h = cal.get(Calendar.HOUR)
        if (h == 0) h = 12
        val m = pad(cal.get(Calendar.MINUTE))
        val s = pad(cal.get(Calendar.SECOND))
        return "$h:$m:$s"
    }

    fun formatTime(ts: Long?): String {
        if (ts == null) return "—"
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        var h = cal.get(Calendar.HOUR)
        if (h == 0) h = 12
        val m = pad(cal.get(Calendar.MINUTE))
        val ampm = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
        return "$h:$m $ampm"
    }

    fun formatDayLabel(cal: Calendar): String {
        val fmt = java.text.SimpleDateFormat("EEE, MMM d", Locale.US)
        return fmt.format(cal.time)
    }
}
