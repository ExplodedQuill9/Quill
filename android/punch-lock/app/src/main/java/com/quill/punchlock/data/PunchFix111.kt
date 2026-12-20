package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/**
 * 1.0.11 one-time migration (owner request, Dec 19, 2026): Quill forgot to clock out on time on
 * Saturday Dec 19, 2026. The regular punch that started about 3:00 PM ET and ended about 11:45 PM ET
 * gets its clock-out moved to exactly 11:00 PM ET (23:00:00.000 America/New_York, the same way
 * Sun Dec 13's 11:00 PM is stored), so the day shows 3:00 PM -> 11:00 PM, 8.00 h.
 *
 * Only a closed REGULAR punch on 2026-12-19 that starts within 10 minutes of 3:00 PM and ends
 * within 20 minutes of 11:45 PM is changed. The new clock-out is the clock-in plus exactly 8 hours
 * when that falls in the 11:00 PM minute (so the day reads 8.00 h even if the clock-in has seconds),
 * otherwise exactly 11:00:00.000 PM. Winch punches, an open punch, a punch already ending at
 * 11:00 PM, other days, and all expenses are untouched. Own flag in its own prefs file: runs exactly
 * once; the pure [apply] is idempotent anyway (after the fix the punch ends at 11:00 PM and no
 * longer matches).
 */
class PunchFix111(context: Context, private val repository: PunchRepository) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun runStartup(): Boolean {
        if (prefs.getBoolean(KEY_DONE, false)) return false
        val store = repository.load()
        val updated = apply(store)
        if (updated != store) repository.save(updated)
        prefs.edit().putBoolean(KEY_DONE, true).commit()
        return updated != store
    }

    companion object {
        private const val PREFS = "punch_lock_fix_111"
        private const val KEY_DONE = "dec19_clockout_1100pm_done"
        const val SAT = "2026-12-19"
        private const val IN_TOLERANCE_MS = 10 * 60_000L
        private const val OUT_TOLERANCE_MS = 20 * 60_000L

        private fun eastern(day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                clear()
                set(2026, Calendar.DECEMBER, day, hour, minute, 0)
            }.timeInMillis

        fun satInMs(): Long = eastern(19, 15, 0)
        fun satOldOutMs(): Long = eastern(19, 23, 45)
        /** Saturday Dec 19, 2026, 11:00 PM ET exactly. */
        fun satNewOutMs(): Long = eastern(19, 23, 0)

        fun apply(store: PunchStore): PunchStore {
            val day = store.days[SAT] ?: return store
            val idx = day.segments.indexOfFirst { s ->
                val out = s.outAt
                s.kind == PunchKind.REGULAR &&
                    abs(s.inAt - satInMs()) <= IN_TOLERANCE_MS &&
                    out != null && out != satNewOutMs() &&
                    abs(out - satOldOutMs()) <= OUT_TOLERANCE_MS &&
                    out > s.inAt
            }
            if (idx < 0) return store
            // Exactly 8.00 h from the stored clock-in (keeps the clock-in's seconds, as a live punch
            // has them) when that still displays as 11:00 PM; otherwise exactly 11:00:00 PM.
            val s = day.segments[idx]
            val eightHours = s.inAt + 8 * 3_600_000L
            val newOut = if (eightHours / 60_000L == satNewOutMs() / 60_000L) eightHours else satNewOutMs()
            val newSegs = day.segments.mapIndexed { i, x -> if (i == idx) x.copy(outAt = newOut) else x }
            return store.copy(days = store.days + (SAT to day.copy(segments = newSegs)))
        }
    }
}
