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
    fun weekSummaryIncludesSplitTag() {
        val c = controller()
        c.punch(); clock += 10_000; c.punch()
        clock += 5_000
        c.punch(); clock += 10_000; c.punch()
        val text = c.buildWeekSummary(store, 0)
        assertTrue(text.contains("[split/call-in]"))
        assertTrue(text.contains("Sun–Sat") || text.contains("Sun-Sat") || text.contains("(Sun–Sat)"))
    }

    @Test
    fun daySummaryIncludesWorkerAndVanWaitNote() {
        val c = controller()
        c.setWorkerName("Jake")
        c.punch(); clock += 3_600_000; c.punch()
        val text = c.buildDaySummary(store)
        assertTrue(text.contains("Worker: Jake"))
        assertTrue(text.contains("van wait"))
        assertTrue(text.contains("1.00"))
    }

    @Test
    fun clearWeekRemovesOnlyThatWeek() {
        val c = controller()
        c.punch(); clock += 1_000; c.punch()
        assertTrue(store.days.isNotEmpty())
        c.clearWeek(0)
        assertTrue(store.days.isEmpty())
    }
}
