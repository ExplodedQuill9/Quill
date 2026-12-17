package com.quill.punchlock.data

import com.quill.punchlock.util.TimeMath
import java.util.Calendar

/**
 * Pure punch logic — unit-testable without Android framework where possible.
 * Repository persistence is injected.
 */
class PunchController(
    private val load: () -> PunchStore,
    private val save: (PunchStore) -> Unit,
    private val newId: () -> String,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    data class PunchResult(val store: PunchStore, val message: String, val punchedIn: Boolean)

    fun ensureDay(store: PunchStore, key: String): PunchStore {
        if (store.days.containsKey(key)) return store
        val days = store.days.toMutableMap()
        days[key] = DayRecord(date = key)
        return store.copy(days = days)
    }

    fun openSegment(store: PunchStore = load()): Pair<DayRecord, Segment>? {
        for (day in store.days.values) {
            for (seg in day.segments) {
                if (seg.outAt == null) return day to seg
            }
        }
        return null
    }

    fun punch(): PunchResult {
        var store = load()
        val todayKey = TimeMath.dateKey()
        store = ensureDay(store, todayKey)
        val day = store.days.getValue(todayKey)
        if (day.locked) {
            return PunchResult(store, "Today is locked. Unlock it first if you need to punch again.", false)
        }
        val open = openSegment(store)
        return if (open != null) {
            val (openDay, seg) = open
            if (openDay.locked) {
                return PunchResult(store, "That open punch belongs to a locked day.", false)
            }
            val updatedSeg = seg.copy(outAt = nowMs())
            store = replaceSegment(store, openDay.date, updatedSeg)
            save(store)
            PunchResult(
                store,
                "OUT at ${TimeMath.formatTime(updatedSeg.outAt)}. Next tap is IN.",
                punchedIn = false,
            )
        } else {
            val punchNumber = day.segments.size + 1
            val seg = Segment(id = newId(), inAt = nowMs(), outAt = null)
            val updatedDay = day.copy(segments = day.segments + seg, shared = false)
            store = store.copy(days = store.days + (todayKey to updatedDay))
            save(store)
            val msg = if (punchNumber == 1) {
                "IN at ${TimeMath.formatTime(seg.inAt)}. Next tap is OUT."
            } else {
                "IN #$punchNumber at ${TimeMath.formatTime(seg.inAt)}. Next tap is OUT."
            }
            PunchResult(store, msg, punchedIn = true)
        }
    }

    fun toggleLockToday(): PunchResult {
        var store = load()
        val todayKey = TimeMath.dateKey()
        store = ensureDay(store, todayKey)
        val day = store.days.getValue(todayKey)
        val open = openSegment(store)
        if (!day.locked && open?.first?.date == todayKey) {
            return PunchResult(store, "Punch out before locking today.", false)
        }
        val updated = day.copy(locked = !day.locked)
        store = store.copy(days = store.days + (todayKey to updated))
        save(store)
        return PunchResult(
            store,
            if (updated.locked) "Today is locked." else "Today is unlocked.",
            punchedIn = openSegment(store) != null,
        )
    }

    /** Adds a user-entered expense. Does not touch punches. */
    fun addExpense(
        date: String,
        description: String,
        miles: Double,
        rate: Double,
        amount: Double,
        startOdometer: Double? = null,
        endOdometer: Double? = null,
    ): Expense {
        val e = Expense(
            id = "exp-" + newId(),
            date = date,
            description = description.trim(),
            miles = miles,
            rate = rate,
            amount = amount,
            userAdded = true,
            startOdometer = startOdometer,
            endOdometer = endOdometer,
        )
        val store = load()
        save(store.copy(expenses = store.expenses + e))
        return e
    }

    /** Deletes an expense only if the user added it. The seeded Dec 16 expense and punches are never removed. */
    fun deleteExpense(id: String): Boolean {
        val store = load()
        val target = store.expenses.firstOrNull { it.id == id } ?: return false
        if (!target.userAdded) return false
        save(store.copy(expenses = store.expenses.filterNot { it.id == id }))
        return true
    }

    fun weekTotalMs(store: PunchStore, offset: Int = 0, now: Long = nowMs()): Long {
        return TimeMath.weekDates(offset).sumOf { cal ->
            val day = store.days[TimeMath.dateKey(cal)]
            if (day != null) TimeMath.dayTotalMs(day, now) else 0L
        }
    }

    private fun replaceSegment(store: PunchStore, dayKey: String, seg: Segment): PunchStore {
        val day = store.days[dayKey] ?: return store
        val segs = day.segments.map { if (it.id == seg.id) seg else it }
        return store.copy(days = store.days + (dayKey to day.copy(segments = segs)))
    }
}
