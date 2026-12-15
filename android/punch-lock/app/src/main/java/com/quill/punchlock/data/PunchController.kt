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
        var store = purgeExpired(load())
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

    fun setWorkerName(name: String): PunchStore {
        val store = load().copy(workerName = name.trim())
        save(store)
        return store
    }

    fun setOverlayEnabled(enabled: Boolean): PunchStore {
        val store = load().copy(overlayEnabled = enabled)
        save(store)
        return store
    }

    fun markDaysShared(dateKeys: List<String>): PunchStore {
        var store = load()
        val days = store.days.toMutableMap()
        for (key in dateKeys) {
            val day = days[key] ?: continue
            if (day.segments.isNotEmpty()) {
                days[key] = day.copy(shared = true)
            }
        }
        store = store.copy(days = days)
        save(store)
        return store
    }

    fun clearWeek(offset: Int = 0): PunchStore {
        var store = load()
        val days = store.days.toMutableMap()
        for (cal in TimeMath.weekDates(offset)) {
            days.remove(TimeMath.dateKey(cal))
        }
        store = store.copy(days = days)
        save(store)
        return store
    }

    fun purgeExpired(storeIn: PunchStore = load()): PunchStore {
        val now = Calendar.getInstance()
        val keep = TimeMath.keepFrom(now)
        val keepKey = TimeMath.dateKey(keep)
        var removed = 0
        val days = storeIn.days.filter { (key, _) ->
            val dayCal = TimeMath.parseDateKey(key)
            val keepIt = !dayCal.before(keep)
            if (!keepIt) removed++
            keepIt
        }
        if (removed == 0) return storeIn
        val noteKey = TimeMath.dateKey(TimeMath.startOfWeek(now))
        val store = storeIn.copy(days = days, lastPurgeNote = noteKey)
        save(store)
        return store
    }

    fun weekTotalMs(store: PunchStore, offset: Int = 0, now: Long = nowMs()): Long {
        return TimeMath.weekDates(offset).sumOf { cal ->
            val day = store.days[TimeMath.dateKey(cal)]
            if (day != null) TimeMath.dayTotalMs(day, now) else 0L
        }
    }

    fun buildDaySummary(store: PunchStore, key: String = TimeMath.dateKey()): String {
        val day = store.days[key] ?: DayRecord(date = key)
        val lines = mutableListOf<String>()
        lines += "Punch Lock — daily hours"
        if (store.workerName.isNotBlank()) lines += "Worker: ${store.workerName}"
        lines += "Day: ${TimeMath.formatDayLabel(TimeMath.parseDateKey(key))}"
        lines += ""
        appendDayLines(lines, day, TimeMath.parseDateKey(key))
        lines += ""
        lines += "Total: ${"%.2f".format(TimeMath.msToHours(TimeMath.dayTotalMs(day)))} hours"
        val weekHours = TimeMath.msToHours(weekTotalMs(store, 0))
        lines += "Week so far: ${"%.2f".format(weekHours)} / ${TimeMath.HOUR_GOAL} h (Sun–Sat)"
        lines += "Source: Punch Lock on-duty log (includes van wait time)"
        return lines.joinToString("\n")
    }

    fun buildWeekSummary(store: PunchStore, offset: Int = 0): String {
        val dates = TimeMath.weekDates(offset)
        val lines = mutableListOf<String>()
        lines += "Punch Lock — weekly hours"
        if (store.workerName.isNotBlank()) lines += "Worker: ${store.workerName}"
        lines += "Week: ${TimeMath.formatDayLabel(dates.first())} – ${TimeMath.formatDayLabel(dates.last())} (Sun–Sat)"
        lines += ""
        for (cal in dates) {
            val key = TimeMath.dateKey(cal)
            appendDayLines(lines, store.days[key], cal)
        }
        lines += ""
        lines += "Total: ${"%.2f".format(TimeMath.msToHours(weekTotalMs(store, offset)))} hours"
        lines += "Source: Punch Lock on-duty log (includes van wait time)"
        return lines.joinToString("\n")
    }

    private fun appendDayLines(lines: MutableList<String>, day: DayRecord?, cal: Calendar) {
        if (day == null || day.segments.isEmpty()) {
            lines += "${TimeMath.formatDayLabel(cal)}: 0.00 h"
            return
        }
        val hours = "%.2f".format(TimeMath.msToHours(TimeMath.dayTotalMs(day)))
        lines += "${TimeMath.formatDayLabel(cal)}: $hours h"
        day.segments.forEachIndexed { i, seg ->
            val segHours = "%.2f".format(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))
            val tag = if (i == 0) "" else " [split/call-in]"
            lines += "  ${i + 1}) ${TimeMath.formatTime(seg.inAt)} – ${TimeMath.formatTime(seg.outAt)} ($segHours h)$tag"
        }
    }

    private fun replaceSegment(store: PunchStore, dayKey: String, seg: Segment): PunchStore {
        val day = store.days[dayKey] ?: return store
        val segs = day.segments.map { if (it.id == seg.id) seg else it }
        return store.copy(days = store.days + (dayKey to day.copy(segments = segs)))
    }
}
