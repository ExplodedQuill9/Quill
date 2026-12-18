package com.quill.punchlock

import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchStore
import com.quill.punchlock.data.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class PunchFix101Test {
    private val anchor = PunchFix101.anchorMs()

    @Test
    fun anchorIs405PmEastern() {
        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("America/New_York"))
        cal.timeInMillis = anchor
        assertEquals(16, cal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(5, cal.get(java.util.Calendar.MINUTE))
        assertEquals(16, cal.get(java.util.Calendar.DAY_OF_MONTH))
    }

    @Test
    fun emptyDayGetsOpenAnchor() {
        val out = PunchFix101.normalizeToday(PunchStore())
        val segs = out.days["2026-12-16"]!!.segments
        assertEquals(1, segs.size)
        assertEquals(anchor, segs[0].inAt)
        assertNull(segs[0].outAt)
    }

    @Test
    fun laterTestPunchesRemovedAndAnchorReopened() {
        val real = Segment("real", anchor + 20_000, outAt = anchor + 3_600_000)
        val test = Segment("test", anchor + 3_700_000)
        val other = DayRecord("2026-12-15", segments = listOf(Segment("o", 1L, 2L)))
        val store = PunchStore(days = mapOf(
            "2026-12-15" to other,
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(real, test)),
        ))
        val out = PunchFix101.normalizeToday(store)
        val segs = out.days["2026-12-16"]!!.segments
        assertEquals(1, segs.size)
        assertEquals("real", segs[0].id)
        assertNull(segs[0].outAt)
        assertEquals(other, out.days["2026-12-15"])
    }

    @Test
    fun dayWithOnlyLaterTestPunchGetsAnchor() {
        val store = PunchStore(days = mapOf(
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(Segment("t", anchor + 7_200_000))),
        ))
        val segs = PunchFix101.normalizeToday(store).days["2026-12-16"]!!.segments
        assertEquals(1, segs.size)
        assertEquals(anchor, segs[0].inAt)
        assertTrue(segs[0].outAt == null)
    }
}
