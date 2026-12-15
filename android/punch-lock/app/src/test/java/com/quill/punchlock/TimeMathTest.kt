package com.quill.punchlock

import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.Segment
import com.quill.punchlock.util.TimeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TimeMathTest {
    @Test
    fun weekIsSundayToSaturday() {
        // Monday Dec 7, 2026
        val monday = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dates = TimeMath.weekDates(0, monday)
        assertEquals(Calendar.SUNDAY, dates.first().get(Calendar.DAY_OF_WEEK))
        assertEquals(Calendar.SATURDAY, dates.last().get(Calendar.DAY_OF_WEEK))
        assertEquals(7, dates.size)
        assertEquals(6, dates.first().get(Calendar.DAY_OF_MONTH))
        assertEquals(12, dates.last().get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun keepPreviousWeekThroughTuesdayOnly() {
        val tue = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 10, 0, 0) // Tue
        }
        val wed = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 10, 0, 0) // Wed
        }
        val keepTue = TimeMath.keepFrom(tue)
        val keepWed = TimeMath.keepFrom(wed)
        // Prev week starts Dec 6
        assertEquals(6, keepTue.get(Calendar.DAY_OF_MONTH))
        // From Wed, only current week (Dec 13)
        assertEquals(13, keepWed.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun openSegmentDurationCountsWaitTime() {
        val seg = Segment(id = "1", inAt = 0L, outAt = 3_600_000L)
        assertEquals(1.0, TimeMath.msToHours(TimeMath.segmentDurationMs(seg, 3_600_000L)), 0.001)
        val day = DayRecord(date = "2026-12-07", segments = listOf(seg, Segment("2", 4_000_000L, 5_800_000L)))
        val hours = TimeMath.msToHours(TimeMath.dayTotalMs(day, 5_800_000L))
        assertEquals(1.5, hours, 0.001)
    }

    @Test
    fun formatElapsedPads() {
        assertEquals("0:00:05", TimeMath.formatElapsed(5_000))
        assertEquals("1:01:01", TimeMath.formatElapsed(3_661_000))
    }

    @Test
    fun nearFortyThresholds() {
        assertTrue(36.0 >= TimeMath.HOUR_NEAR)
        assertFalse(35.9 >= TimeMath.HOUR_NEAR)
        assertEquals(40.0, TimeMath.HOUR_GOAL, 0.0)
    }
}
