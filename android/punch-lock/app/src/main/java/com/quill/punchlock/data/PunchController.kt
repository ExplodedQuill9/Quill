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

    /**
     * 1.0.10: regular IN / OUT. If a winch-out punch is open, this closes it (same as Winch Out),
     * so the one toggle always ends whatever punch is running.
     */
    fun punch(): PunchResult {
        val open = openSegment()
        if (open != null && open.second.kind.isWinch) return winchOut()
        return punchRegular()
    }

    /** 1.0.10: starts a winch-out punch of [kind] (WINCH_PERSONAL_OT or WINCH_COMPANY). */
    fun winchIn(kind: PunchKind): PunchResult {
        require(kind.isWinch) { "winchIn needs a winch kind" }
        var store = load()
        val todayKey = TimeMath.dateKey(nowMs())
        store = ensureDay(store, todayKey)
        val day = store.days.getValue(todayKey)
        if (day.locked) {
            return PunchResult(store, "Today is locked. Unlock it first if you need to punch again.", openSegment(store) != null)
        }
        val open = openSegment(store)
        if (open != null) {
            return PunchResult(store, "Punch out first, then start the winch-out.", true)
        }
        val seg = Segment(id = newId(), inAt = nowMs(), outAt = null, kind = kind)
        val updatedDay = day.copy(segments = day.segments + seg, shared = false)
        store = store.copy(days = store.days + (todayKey to updatedDay))
        save(store)
        val label = if (kind == PunchKind.WINCH_PERSONAL_OT) "Winch-out IN (personal vehicle, separate winch hours)" else "Winch-out IN (company vehicle, regular time)"
        return PunchResult(store, "$label at ${TimeMath.formatTime(seg.inAt)}.", punchedIn = true)
    }

    /**
     * 1.0.10: one tap ends the running winch-out at [now] and immediately starts a regular shift at
     * the same timestamp (e.g. Thu 3:00 PM winch-out straight into the regular shift).
     */
    fun switchWinchToRegular(): PunchResult {
        val store = load()
        val open = openSegment(store) ?: return PunchResult(store, "No winch-out is running.", false)
        val (openDay, seg) = open
        if (!seg.kind.isWinch) return PunchResult(store, "A regular shift is already running.", true)
        if (openDay.locked) return PunchResult(store, "That open punch belongs to a locked day.", true)
        val t = nowMs()
        var updated = replaceSegment(store, openDay.date, seg.copy(outAt = t))
        val todayKey = TimeMath.dateKey(Calendar.getInstance().apply { timeInMillis = t })
        updated = ensureDay(updated, todayKey)
        val today = updated.days.getValue(todayKey)
        if (today.locked) {
            save(updated)
            return PunchResult(updated, "Winch-out OUT at ${TimeMath.formatTime(t)}. Today is locked, so the regular shift was not started.", false)
        }
        val reg = Segment(id = newId(), inAt = t, outAt = null)
        updated = updated.copy(days = updated.days + (todayKey to today.copy(segments = today.segments + reg, shared = false)))
        save(updated)
        return PunchResult(updated, "Winch-out OUT at ${TimeMath.formatTime(t)}. Regular shift IN at ${TimeMath.formatTime(t)}.", true)
    }

    /**
     * 1.0.10: one tap ends the running regular shift at [now] and immediately starts a winch-out
     * punch of [kind] at the same timestamp.
     */
    fun switchRegularToWinch(kind: PunchKind): PunchResult {
        require(kind.isWinch) { "switchRegularToWinch needs a winch kind" }
        val store = load()
        val open = openSegment(store) ?: return winchIn(kind)
        val (openDay, seg) = open
        if (seg.kind.isWinch) return PunchResult(store, "A winch-out is already running.", true)
        if (openDay.locked) return PunchResult(store, "That open punch belongs to a locked day.", true)
        val t = nowMs()
        var updated = replaceSegment(store, openDay.date, seg.copy(outAt = t))
        val todayKey = TimeMath.dateKey(Calendar.getInstance().apply { timeInMillis = t })
        updated = ensureDay(updated, todayKey)
        val today = updated.days.getValue(todayKey)
        if (today.locked) {
            save(updated)
            return PunchResult(updated, "OUT at ${TimeMath.formatTime(t)}. Today is locked, so the winch-out was not started.", false)
        }
        val w = Segment(id = newId(), inAt = t, outAt = null, kind = kind)
        updated = updated.copy(days = updated.days + (todayKey to today.copy(segments = today.segments + w, shared = false)))
        save(updated)
        val label = if (kind == PunchKind.WINCH_PERSONAL_OT) "personal vehicle, separate winch hours" else "company vehicle, regular time"
        return PunchResult(updated, "OUT at ${TimeMath.formatTime(t)}. Winch-out IN ($label) at ${TimeMath.formatTime(t)}.", true)
    }

    /** 1.0.10: ends the open winch-out punch. */
    fun winchOut(): PunchResult {
        val store = load()
        val open = openSegment(store) ?: return PunchResult(store, "No winch-out is running.", false)
        val (openDay, seg) = open
        if (!seg.kind.isWinch) return PunchResult(store, "A regular shift is running. Tap OUT to end it first.", true)
        if (openDay.locked) return PunchResult(store, "That open punch belongs to a locked day.", true)
        val updatedSeg = seg.copy(outAt = nowMs())
        val updated = replaceSegment(store, openDay.date, updatedSeg)
        save(updated)
        return PunchResult(updated, "Winch-out OUT at ${TimeMath.formatTime(updatedSeg.outAt)}.", punchedIn = false)
    }

    private fun punchRegular(): PunchResult {
        var store = load()
        val todayKey = TimeMath.dateKey(nowMs())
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
            val what = if (seg.kind.isWinch) "Winch-out OUT" else "OUT"
            PunchResult(
                store,
                "$what at ${TimeMath.formatTime(updatedSeg.outAt)}. Next tap is IN.",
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
        val todayKey = TimeMath.dateKey(nowMs())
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

    /** 1.0.8: full expense save from the Expenses page form (new fields included). Does not touch punches. */
    fun addExpenseFull(e: Expense): Expense {
        val saved = e.copy(id = if (e.id.isBlank()) "exp-" + newId() else e.id, description = e.description.trim(), userAdded = true)
        val store = load()
        save(store.copy(expenses = store.expenses + saved))
        return saved
    }

    /** 1.0.8: replaces an existing expense (edit). Punches untouched. Keeps the original id and userAdded flag. */
    fun updateExpense(e: Expense): Boolean {
        val store = load()
        val old = store.expenses.firstOrNull { it.id == e.id } ?: return false
        val updated = e.copy(id = old.id, userAdded = old.userAdded, description = e.description.trim())
        save(store.copy(expenses = store.expenses.map { if (it.id == old.id) updated else it }))
        return true
    }

    /** 1.0.8: sets (or clears with null) the company-paid amount on any expense, seeded ones included. */
    fun setCompanyPaid(id: String, amount: Double?): Boolean {
        val store = load()
        if (store.expenses.none { it.id == id }) return false
        save(store.copy(expenses = store.expenses.map { if (it.id == id) it.copy(companyPaid = amount) else it }))
        return true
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
        return TimeMath.weekDates(offset, TimeMath.calendarAt(now)).sumOf { cal ->
            val day = store.days[TimeMath.dateKey(cal)]
            if (day != null) TimeMath.dayTotalMs(day, now) else 0L
        }
    }

    /** 1.0.10: regular and winch-out OT milliseconds, kept separate. */
    data class SplitTotals(val regularMs: Long, val winchOtMs: Long) {
        val allMs: Long get() = regularMs + winchOtMs
    }

    fun splitTotals(segments: List<Segment>, now: Long = nowMs()): SplitTotals {
        var regular = 0L
        var ot = 0L
        for (seg in segments) {
            val d = TimeMath.segmentDurationMs(seg, now)
            if (seg.kind.isWinchOt) ot += d else regular += d
        }
        return SplitTotals(regular, ot)
    }

    fun daySplit(day: DayRecord?, now: Long = nowMs()): SplitTotals =
        if (day == null) SplitTotals(0, 0) else splitTotals(day.segments, now)

    fun weekSplit(store: PunchStore, offset: Int = 0, now: Long = nowMs()): SplitTotals {
        var regular = 0L
        var ot = 0L
        for (cal in TimeMath.weekDates(offset, TimeMath.calendarAt(now))) {
            val t = daySplit(store.days[TimeMath.dateKey(cal)], now)
            regular += t.regularMs
            ot += t.winchOtMs
        }
        return SplitTotals(regular, ot)
    }

    private fun replaceSegment(store: PunchStore, dayKey: String, seg: Segment): PunchStore {
        val day = store.days[dayKey] ?: return store
        val segs = day.segments.map { if (it.id == seg.id) seg else it }
        return store.copy(days = store.days + (dayKey to day.copy(segments = segs)))
    }
}
