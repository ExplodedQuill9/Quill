package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone

/**
 * One-time correction shipped in 1.0.1 (owner request, Dec 16, 2026).
 *
 * 1. On first run of 1.0.1, make Dec 16, 2026 show exactly one punch: IN at 4:05 PM
 *    America/New_York, still open. Any later test punches recorded that day (including an
 *    OUT that closed the 4:05 punch) are removed. Other days are not touched.
 * 2. The first punch the user makes after installing 1.0.1 is a test punch: it is recorded
 *    normally, and once the punch UI has updated without crashing it is removed again and a
 *    persisted flag is set so this never happens again. If the app dies before that, the
 *    next launch removes the leftover test punch.
 */
class PunchFix101(context: Context, private val repository: PunchRepository) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun runStartup()
    {
        if (!prefs.getBoolean(KEY_STARTUP_DONE, false)) {
            val store = repository.load()
            repository.save(normalizeToday(store))
            prefs.edit().putBoolean(KEY_STARTUP_DONE, true).commit()
        } else if (!prefs.getBoolean(KEY_TEST_DONE, false) && prefs.contains(KEY_SNAPSHOT)) {
            // App died during the test punch: undo it.
            restoreSnapshot()
        }
    }

    /** Call right before a user punch is recorded. */
    fun beforePunch() {
        if (prefs.getBoolean(KEY_TEST_DONE, false)) return
        if (prefs.contains(KEY_SNAPSHOT)) return
        prefs.edit().putString(KEY_SNAPSHOT, repository.rawJson()).commit()
    }

    /** Call after the punch has been recorded and the screen updated without crashing. */
    fun afterPunchCompleted(): Boolean {
        if (prefs.getBoolean(KEY_TEST_DONE, false)) return false
        if (!prefs.contains(KEY_SNAPSHOT)) return false
        restoreSnapshot()
        prefs.edit().putBoolean(KEY_TEST_DONE, true).remove(KEY_SNAPSHOT).commit()
        return true
    }

    private fun restoreSnapshot() {
        val snap = prefs.getString(KEY_SNAPSHOT, null) ?: return
        if (repository.importJson(snap)) {
            prefs.edit().remove(KEY_SNAPSHOT).commit()
        }
    }

    companion object {
        private const val PREFS = "punch_lock_fix_101"
        private const val KEY_STARTUP_DONE = "startup_done"
        private const val KEY_TEST_DONE = "test_punch_done"
        private const val KEY_SNAPSHOT = "test_snapshot"
        const val DAY = "2026-12-16"

        fun anchorMs(): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 16, 16, 5, 0)
        }.timeInMillis

        /** Pure function: returns the store with Dec 16 fixed to a single open 4:05 PM IN. */
        fun normalizeToday(store: PunchStore, newId: () -> String = { "fix101-1605" }): PunchStore {
            val anchor = anchorMs()
            val minuteEnd = anchor + 60_000L
            val day = store.days[DAY]
            val existing = day?.segments?.firstOrNull { it.inAt in anchor until minuteEnd }
            // Keep the original segment id if the real 4:05 punch was saved, but pin the time to exactly 4:05:00 PM.
            val keep = (existing ?: Segment(id = newId(), inAt = anchor)).copy(inAt = anchor, outAt = null)
            val newDay = (day ?: DayRecord(date = DAY)).copy(segments = listOf(keep))
            return store.copy(days = store.days + (DAY to newDay))
        }
    }
}
