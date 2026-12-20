package com.quill.punchlock.data

import java.util.Calendar

/**
 * 1.0.11: helpers for the hidden Adjust Punches editor (5 quick taps on the "PUNCH LOCK" title).
 * Pure functions so they can be unit-tested. Edits work on locked days too.
 */
object PunchAdjust {
    data class Entry(val dayKey: String, val locked: Boolean, val seg: Segment)

    /** Every recorded punch and winch-out, newest first. */
    fun allPunches(store: PunchStore): List<Entry> =
        store.days.flatMap { (key, day) -> day.segments.map { Entry(key, day.locked, it) } }
            .sortedByDescending { it.seg.inAt }

    fun find(store: PunchStore, id: String): Entry? = allPunches(store).firstOrNull { it.seg.id == id }

    private fun withTime(base: Long, hour: Int, minute: Int, keepSecondsFrom: Long?): Calendar {
        val c = Calendar.getInstance().apply { timeInMillis = base }
        val sameMinute = keepSecondsFrom != null && Calendar.getInstance().let { o ->
            o.timeInMillis = keepSecondsFrom
            o.get(Calendar.HOUR_OF_DAY) == hour && o.get(Calendar.MINUTE) == minute
        }
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        if (sameMinute) {
            val o = Calendar.getInstance().apply { timeInMillis = keepSecondsFrom!! }
            c.set(Calendar.SECOND, o.get(Calendar.SECOND))
            c.set(Calendar.MILLISECOND, o.get(Calendar.MILLISECOND))
        } else {
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
        }
        return c
    }

    /** New clock-in on the punch's own day ([dayStartMs] = that day's inAt or any time that day). */
    fun clockInAt(dayBaseMs: Long, hour: Int, minute: Int, originalInAt: Long?): Long =
        withTime(dayBaseMs, hour, minute, originalInAt).timeInMillis

    /**
     * New clock-out on the punch's day, or the next day when the chosen time is at or before the
     * clock-in (midnight crossover, e.g. 3:00 PM -> 12:00 AM).
     */
    fun clockOutAt(inAt: Long, hour: Int, minute: Int, originalOutAt: Long?): Long {
        val c = withTime(inAt, hour, minute, originalOutAt)
        if (c.timeInMillis <= inAt) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    /** Replaces the punch with [id]; keeps its day, kind and id. Returns null if not found or invalid. */
    fun update(store: PunchStore, id: String, inAt: Long, outAt: Long?): PunchStore? {
        if (outAt != null && outAt <= inAt) return null
        for ((key, day) in store.days) {
            val i = day.segments.indexOfFirst { it.id == id }
            if (i >= 0) {
                val segs = day.segments.toMutableList()
                segs[i] = segs[i].copy(inAt = inAt, outAt = outAt)
                return store.copy(days = store.days + (key to day.copy(segments = segs)))
            }
        }
        return null
    }

    /** Removes the punch with [id]; the day record (and its locked flag) stays. */
    fun delete(store: PunchStore, id: String): PunchStore? {
        for ((key, day) in store.days) {
            if (day.segments.any { it.id == id }) {
                val segs = day.segments.filter { it.id != id }
                return store.copy(days = store.days + (key to day.copy(segments = segs)))
            }
        }
        return null
    }
}
