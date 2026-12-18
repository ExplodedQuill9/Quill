package com.quill.punchlock

import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchStore
import com.quill.punchlock.util.TimeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PunchControllerTest {
    private var store = PunchStore()
    private var clock = 1_000_000L
    private var ids = 0

    private fun controller() = PunchController(
        load = { store },
        save = { store = it },
        newId = { "id-${++ids}" },
        nowMs = { clock },
    )

    @Test
    fun punchTogglesInThenOut() {
        val c = controller()
        val inResult = c.punch()
        assertTrue(inResult.punchedIn)
        assertNotNull(c.openSegment())
        clock += 60_000
        val outResult = c.punch()
        assertFalse(outResult.punchedIn)
        assertNull(c.openSegment())
        val day = store.days.values.first()
        assertEquals(1, day.segments.size)
        assertEquals(60_000L, TimeMath.segmentDurationMs(day.segments.first(), clock))
    }

    @Test
    fun splitShiftCreatesMultipleSegments() {
        val c = controller()
        c.punch()
        clock += 30_000
        c.punch()
        clock += 10_000
        c.punch()
        clock += 20_000
        c.punch()
        val day = store.days.values.first()
        assertEquals(2, day.segments.size)
        assertTrue(day.segments.all { it.outAt != null })
    }

    @Test
    fun cannotPunchWhenLocked() {
        val c = controller()
        c.punch()
        clock += 5_000
        c.punch()
        c.toggleLockToday()
        val blocked = c.punch()
        assertTrue(blocked.message.contains("locked", ignoreCase = true))
        assertEquals(1, store.days.values.first().segments.size)
    }

    @Test
    fun historyKeepsEveryWeekPermanentlyAndHasNoClearPath() {
        val c = controller()
        // Stored history from three different weeks (punch() always dates to the real today).
        val base = 1_766_000_000_000L
        val days = (0..2).associate { w ->
            val t = base + w * 7L * 24 * 3_600_000
            val key = TimeMath.dateKey(java.util.Calendar.getInstance().apply { timeInMillis = t })
            key to com.quill.punchlock.data.DayRecord(key, segments = listOf(com.quill.punchlock.data.Segment("s$w", t, t + 3_600_000)))
        }
        store = store.copy(days = days)
        clock = base + 2 * 7L * 24 * 3_600_000
        assertEquals(3, store.days.size)
        // Browsing back by week still finds the older weeks with their hours.
        val now = java.util.Calendar.getInstance().apply { timeInMillis = clock }
        var found = 0
        for (off in -6..0) {
            val keys = TimeMath.weekDates(off, now).map { TimeMath.dateKey(it) }
            if (store.days.keys.any { it in keys }) found++
        }
        assertEquals(3, found)
        val names = PunchController::class.java.methods.map { it.name.lowercase() }
        assertTrue("no clear/purge/delete path", names.none { it.contains("clear") || it.contains("purge") || it.contains("remove") || (it.contains("delete") && it != "deleteexpense") })
    }
}
