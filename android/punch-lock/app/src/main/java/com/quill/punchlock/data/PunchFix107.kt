package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone

/**
 * One-time backfill shipped in 1.0.7 (owner request, Dec 17, 2026): adds this week's earlier shifts
 *   Sunday Dec 13, 2026: 3:00 PM - 11:00 PM ET (8.00 h)
 *   Monday Dec 14, 2026: 3:00 PM - 12:00 AM ET (midnight ending Monday, 9.00 h; stored on Monday)
 * Each shift is added only if that day has no punches. Days are kept in date order. Wed Dec 16,
 * Thu Dec 17 (open or closed), other days, and all expenses are untouched. Own flag in its own
 * prefs file, so it runs exactly once.
 */
class PunchFix107(context: Context, private val repository: PunchRepository) {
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
        private const val PREFS = "punch_lock_fix_107"
        private const val KEY_DONE = "dec13_dec14_shifts_done"
        const val SUN = "2026-12-13"
        const val MON = "2026-12-14"
        const val SUN_ID = "fix107-dec13"
        const val MON_ID = "fix107-dec14"

        private fun eastern(day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                clear()
                set(2026, Calendar.DECEMBER, day, hour, minute, 0)
            }.timeInMillis

        fun sundayShift(): Segment = Segment(SUN_ID, eastern(13, 15, 0), eastern(13, 23, 0))

        /** Monday 3:00 PM to midnight at the end of Monday (Tue Dec 15, 12:00 AM ET). */
        fun mondayShift(): Segment = Segment(MON_ID, eastern(14, 15, 0), eastern(15, 0, 0))

        private fun addIfEmpty(days: Map<String, DayRecord>, key: String, seg: Segment): Map<String, DayRecord> {
            val day = days[key]
            if (day != null && day.segments.isNotEmpty()) return days
            val newDay = (day ?: DayRecord(date = key)).copy(segments = listOf(seg))
            return days + (key to newDay)
        }

        fun apply(store: PunchStore): PunchStore {
            var days = store.days
            days = addIfEmpty(days, SUN, sundayShift())
            days = addIfEmpty(days, MON, mondayShift())
            if (days == store.days) return store
            return store.copy(days = days.toSortedMap())
        }
    }
}
