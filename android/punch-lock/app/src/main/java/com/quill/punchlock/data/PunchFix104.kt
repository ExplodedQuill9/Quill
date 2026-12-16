package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone

/**
 * One-time correction shipped in 1.0.4 (owner request, Dec 16, 2026). Replaces 1.0.3's
 * PunchFix101 correction, which left Dec 16 open.
 *
 * 1. Wednesday Dec 16, 2026 becomes a CLOSED shift: IN 4:05:00 PM, OUT 6:40:00 PM
 *    America/New_York (6:22 PM would-have-punched-out + 18 min drive home). Every other
 *    punch dated Dec 16 (test punches) is removed. Other days are not touched.
 * 2. Seeds one expense record for the Dec 16 winch-out in the personal vehicle.
 * 3. Guarded by its own flag in its own prefs file, so it runs exactly once (fresh install
 *    or upgrade) and never again, and never reopens Dec 16. Punches after it behave normally.
 *
 * Everything stays on the phone.
 */
class PunchFix104(context: Context, private val repository: PunchRepository) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Returns true if the correction ran on this call. */
    fun runStartup(): Boolean {
        if (prefs.getBoolean(KEY_DONE, false)) return false
        repository.save(apply(repository.load()) { repository.newId() })
        prefs.edit().putBoolean(KEY_DONE, true).commit()
        return true
    }

    /**
     * Retires the 1.0.1/1.0.3 first-punch-is-a-test logic so it can never undo a real punch
     * made after 1.0.4, and drops any leftover test snapshot so it can never be restored.
     */
    fun retireLegacyTestPunch() {
        appContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(LEGACY_KEY_STARTUP_DONE, true)
            .putBoolean(LEGACY_KEY_TEST_DONE, true)
            .remove(LEGACY_KEY_SNAPSHOT)
            .commit()
    }

    companion object {
        private const val PREFS = "punch_lock_fix_104"
        private const val KEY_DONE = "dec16_closed_shift_done"
        private const val LEGACY_PREFS = "punch_lock_fix_101"
        private const val LEGACY_KEY_STARTUP_DONE = "startup_done"
        private const val LEGACY_KEY_TEST_DONE = "test_punch_done"
        private const val LEGACY_KEY_SNAPSHOT = "test_snapshot"

        const val DAY = "2026-12-16"
        const val SEGMENT_ID = "fix104-dec16"
        const val EXPENSE_ID = "expense-dec16-winchout"
        const val EXPENSE_DESCRIPTION =
            "Winch-out in personal vehicle (2009 F-150), incl. 20 min standby patrol + drive home"
        const val EXPENSE_MILES = 61.2
        const val EXPENSE_RATE = 0.76
        const val EXPENSE_AMOUNT = 46.51
        const val EXPENSE_NOTE =
            "For reference only (not added): fuel alone at 9.4 mpg x $3.42/gal NH avg was about $22.30."

        private fun eastern(hour: Int, minute: Int): Long =
            Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                clear()
                set(2026, Calendar.DECEMBER, 16, hour, minute, 0)
            }.timeInMillis

        /** 4:05:00 PM America/New_York on Dec 16, 2026. */
        fun inMs(): Long = eastern(16, 5)

        /** 6:40:00 PM America/New_York on Dec 16, 2026. */
        fun outMs(): Long = eastern(18, 40)

        fun seededExpense(): Expense = Expense(
            id = EXPENSE_ID,
            date = DAY,
            description = EXPENSE_DESCRIPTION,
            miles = EXPENSE_MILES,
            rate = EXPENSE_RATE,
            amount = EXPENSE_AMOUNT,
            note = EXPENSE_NOTE,
        )

        /** Pure function: Dec 16 becomes the single closed 4:05 PM - 6:40 PM shift; expense seeded once. */
        fun apply(store: PunchStore, newId: () -> String = { SEGMENT_ID }): PunchStore {
            val day = store.days[DAY]
            val closed = Segment(id = newId(), inAt = inMs(), outAt = outMs())
            val newDay = (day ?: DayRecord(date = DAY)).copy(segments = listOf(closed))
            val expenses = if (store.expenses.any { it.id == EXPENSE_ID }) {
                store.expenses
            } else {
                store.expenses + seededExpense()
            }
            return store.copy(days = store.days + (DAY to newDay), expenses = expenses)
        }
    }
}
