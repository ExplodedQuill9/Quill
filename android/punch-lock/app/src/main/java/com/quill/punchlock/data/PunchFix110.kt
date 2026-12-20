package com.quill.punchlock.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/**
 * 1.0.10 one-time migration (owner request, Dec 19, 2026): separate winch-out punches.
 *
 * 1. Wed Dec 16, 2026: the 4:05 PM - 6:40 PM ET punch (winch-out in the personal vehicle) is
 *    reclassified as WINCH_PERSONAL_OT (guaranteed OT). If Dec 16 has no punch at all, that
 *    winch-out is inserted. The day's locked flag is kept.
 * 2. Thu Dec 17, 2026: the winch-out was 1:45 PM - 3:00 PM ET, followed by the regular shift.
 *    - A punch that starts about 1:45 PM and ends about 3:00 PM is reclassified as WINCH_PERSONAL_OT.
 *    - A punch that starts about 1:45 PM and ends after 3:00 PM (the continuous 1:45 PM - 11:38 PM
 *      punch) is split into 1:45 PM - 3:00 PM WINCH_PERSONAL_OT and 3:00 PM - <original end, exact
 *      timestamp kept> REGULAR.
 *    - If no punch covers 1:45 PM - 3:00 PM, that winch-out is inserted; other Dec 17 punches stay.
 *    An open (still running) punch is never split or closed.
 * Other days, Sat Dec 19's on-duty punch, and all expenses are untouched.
 * Own flag in its own prefs file: runs exactly once, and the pure [apply] is idempotent anyway
 * (already-separated winch-outs are recognised and never split or inserted twice).
 */
class PunchFix110(context: Context, private val repository: PunchRepository) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun runStartup(): Boolean {
        if (prefs.getBoolean(KEY_DONE, false)) return false
        val store = repository.load()
        val updated = apply(store) { repository.newId() }
        if (updated != store) repository.save(updated)
        prefs.edit().putBoolean(KEY_DONE, true).commit()
        return updated != store
    }

    companion object {
        private const val PREFS = "punch_lock_fix_110"
        private const val KEY_DONE = "winch_out_separation_done"
        const val WED = "2026-12-16"
        const val THU = "2026-12-17"
        const val WED_ID = "fix110-dec16-winch"
        const val THU_ID = "fix110-dec17-winch"
        const val THU_REGULAR_ID = "fix110-dec17-regular"
        private const val TOLERANCE_MS = 10 * 60_000L

        private fun eastern(day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                clear()
                set(2026, Calendar.DECEMBER, day, hour, minute, 0)
            }.timeInMillis

        fun wedInMs(): Long = eastern(16, 16, 5)
        fun wedOutMs(): Long = eastern(16, 18, 40)
        fun thuInMs(): Long = eastern(17, 13, 45)
        fun thuSplitMs(): Long = eastern(17, 15, 0)

        private fun near(a: Long, b: Long) = abs(a - b) <= TOLERANCE_MS

        private fun covers(seg: Segment, from: Long, to: Long): Boolean {
            val end = seg.outAt ?: Long.MAX_VALUE
            return seg.inAt < to && end > from
        }

        private fun fixWednesday(days: Map<String, DayRecord>): Map<String, DayRecord> {
            val day = days[WED]
            val segs = day?.segments ?: emptyList()
            if (segs.any { it.kind == PunchKind.WINCH_PERSONAL_OT }) return days
            val idx = segs.indexOfFirst { s ->
                s.kind == PunchKind.REGULAR && near(s.inAt, wedInMs()) && s.outAt != null && near(s.outAt!!, wedOutMs())
            }.let { if (it >= 0) it else if (segs.size == 1 && segs[0].kind == PunchKind.REGULAR && segs[0].outAt != null &&
                    covers(segs[0], wedInMs(), wedOutMs())) 0 else -1 }
            val newSegs = when {
                idx >= 0 -> segs.mapIndexed { i, s -> if (i == idx) s.copy(kind = PunchKind.WINCH_PERSONAL_OT) else s }
                segs.none { covers(it, wedInMs(), wedOutMs()) } ->
                    listOf(Segment(WED_ID, wedInMs(), wedOutMs(), PunchKind.WINCH_PERSONAL_OT))
                else -> return days
            }
            return days + (WED to (day ?: DayRecord(date = WED)).copy(segments = newSegs))
        }

        private fun fixThursday(days: Map<String, DayRecord>, newId: () -> String): Map<String, DayRecord> {
            val day = days[THU]
            val segs = day?.segments ?: emptyList()
            val start = thuInMs()
            val split = thuSplitMs()
            // Already separated (by an earlier run or punched as a winch-out): nothing to do.
            if (segs.any { it.kind == PunchKind.WINCH_PERSONAL_OT && near(it.inAt, start) }) return days
            val idx = segs.indexOfFirst { it.kind == PunchKind.REGULAR && it.outAt != null && near(it.inAt, start) }
            if (idx >= 0) {
                val s = segs[idx]
                val end = s.outAt!!
                val newSegs = when {
                    near(end, split) -> segs.mapIndexed { i, x -> if (i == idx) x.copy(kind = PunchKind.WINCH_PERSONAL_OT) else x }
                    end > split + TOLERANCE_MS -> segs.toMutableList().apply {
                        this[idx] = s.copy(outAt = split, kind = PunchKind.WINCH_PERSONAL_OT)
                        add(idx + 1, Segment(newId(), split, end, PunchKind.REGULAR))
                    }
                    else -> return days // ended before 3:00 PM: not the winch-out, leave it
                }
                return days + (THU to day!!.copy(segments = newSegs))
            }
            if (segs.none { covers(it, start, split) }) {
                val inserted = segs + Segment(THU_ID, start, split, PunchKind.WINCH_PERSONAL_OT)
                return days + (THU to (day ?: DayRecord(date = THU)).copy(segments = inserted.sortedBy { it.inAt }))
            }
            return days
        }

        fun apply(store: PunchStore, newId: () -> String = { THU_REGULAR_ID }): PunchStore {
            var days = store.days
            days = fixWednesday(days)
            days = fixThursday(days, newId)
            return if (days == store.days) store else store.copy(days = days)
        }
    }
}
