package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone

/**
 * One-time correction shipped in 1.0.6 (owner request, Dec 17, 2026): Quill left for the
 * Thu Dec 17 winch-out around 1:45 PM ET but punched in at 1:53 PM. Moves ONLY a
 * Thu Dec 17, 2026 punch-in that is between 1:45:00 PM and 2:05:00 PM ET to 1:45:00 PM ET.
 * The punch keeps whatever OUT it has (an open shift stays open). Dec 16, other days,
 * other Dec 17 punches outside that window, and all expenses are untouched. If there is
 * no matching Dec 17 punch-in, nothing changes. Own flag in its own prefs file: runs once.
 */
class PunchFix106b(context: Context, private val repository: PunchRepository) {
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
        private const val PREFS = "punch_lock_fix_106_dec17"
        private const val KEY_DONE = "dec17_in_145pm_done"
        const val DAY = "2026-12-17"

        private fun eastern(hour: Int, minute: Int, second: Int = 0): Long =
            Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                clear()
                set(2026, Calendar.DECEMBER, 17, hour, minute, second)
            }.timeInMillis

        /** 1:45:00 PM ET, Thu Dec 17, 2026. */
        fun targetInMs(): Long = eastern(13, 45)

        /** 2:05:00 PM ET, Thu Dec 17, 2026. */
        fun windowEndMs(): Long = eastern(14, 5)

        fun apply(store: PunchStore): PunchStore {
            val day = store.days[DAY] ?: return store
            val target = targetInMs()
            val end = windowEndMs()
            var changed = false
            val segs = day.segments.map { seg ->
                if (!changed && seg.inAt in target..end && seg.inAt != target) {
                    changed = true
                    seg.copy(inAt = target)
                } else seg
            }
            return if (changed) store.copy(days = store.days + (DAY to day.copy(segments = segs))) else store
        }
    }
}
