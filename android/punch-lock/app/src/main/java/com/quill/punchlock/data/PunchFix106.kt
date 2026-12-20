package com.quill.punchlock.data

import android.content.Context

/**
 * 1.0.6: shortens the seeded Dec 16 winch-out expense description to
 * "Winch-out in personal vehicle (2009 F-150)". Only that expense's description changes,
 * and only if it still has the old 1.0.4 text. Miles, rate, amount, note, dates, and every
 * punch (including an open Dec 17 punch) are left exactly as they are. Runs once
 * (own flag), and is idempotent even if re-run.
 */
class PunchFix106(context: Context, private val repository: PunchRepository) {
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
        private const val PREFS = "punch_lock_fix_106"
        private const val KEY_DONE = "dec16_expense_desc_short_done"
        const val OLD_DESCRIPTION =
            "Winch-out in personal vehicle (2009 F-150), incl. 20 min standby patrol + drive home"
        const val NEW_DESCRIPTION = "Winch-out in personal vehicle (2009 F-150)"

        fun apply(store: PunchStore): PunchStore {
            var changed = false
            val expenses = store.expenses.map { e ->
                if (e.id == PunchFix104.EXPENSE_ID && e.description == OLD_DESCRIPTION) {
                    changed = true
                    e.copy(description = NEW_DESCRIPTION)
                } else e
            }
            return if (changed) store.copy(expenses = expenses) else store
        }
    }
}
