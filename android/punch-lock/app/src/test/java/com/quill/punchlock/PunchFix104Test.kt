package com.quill.punchlock

import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchStore
import com.quill.punchlock.data.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PunchFix104Test {
    private val inAt = PunchFix104.inMs()
    private val outAt = PunchFix104.outMs()

    private fun et(ms: Long): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply { timeInMillis = ms }

    @Test
    fun timesAre405PmAnd640PmEastern() {
        val i = et(inAt)
        assertEquals(2026, i.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, i.get(Calendar.MONTH))
        assertEquals(16, i.get(Calendar.DAY_OF_MONTH))
        assertEquals(16, i.get(Calendar.HOUR_OF_DAY))
        assertEquals(5, i.get(Calendar.MINUTE))
        assertEquals(0, i.get(Calendar.SECOND))
        val o = et(outAt)
        assertEquals(18, o.get(Calendar.HOUR_OF_DAY))
        assertEquals(40, o.get(Calendar.MINUTE))
        assertEquals(0, o.get(Calendar.SECOND))
        assertEquals(155 * 60_000L, outAt - inAt)
    }

    @Test
    fun freshInstallGetsClosedShiftAndExpense() {
        val out = PunchFix104.apply(PunchStore())
        val segs = out.days["2026-12-16"]!!.segments
        assertEquals(1, segs.size)
        assertEquals(inAt, segs[0].inAt)
        assertEquals(outAt, segs[0].outAt)
        assertEquals(1, out.expenses.size)
        val e = out.expenses[0]
        assertEquals("2026-12-16", e.date)
        assertEquals("Winch-out in personal vehicle (2009 F-150), incl. 20 min standby patrol + drive home", e.description)
        assertEquals(61.2, e.miles, 0.0001)
        assertEquals(0.76, e.rate, 0.0001)
        assertEquals(46.51, e.amount, 0.0001)
        assertEquals(46.51, Math.round(e.miles * e.rate * 100) / 100.0, 0.0001)
        assertNotNull(e.note)
    }

    @Test
    fun dec16TestPunchesDroppedOtherDaysKept() {
        val other = DayRecord("2026-12-15", segments = listOf(Segment("o", 1L, 2L)))
        val store = PunchStore(days = mapOf(
            "2026-12-15" to other,
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(
                Segment("real", inAt + 20_000, outAt = inAt + 3_600_000),
                Segment("test1", inAt + 3_700_000, outAt = inAt + 3_800_000),
                Segment("test2", inAt + 4_000_000),
            )),
        ))
        val out = PunchFix104.apply(store)
        val segs = out.days["2026-12-16"]!!.segments
        assertEquals(1, segs.size)
        assertEquals(inAt, segs[0].inAt)
        assertEquals(outAt, segs[0].outAt)
        assertEquals(other, out.days["2026-12-15"])
    }

    @Test
    fun openLegacy405ShiftIsClosed() {
        val store = PunchStore(days = mapOf(
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(Segment("fix101-1605", inAt))),
        ))
        val seg = PunchFix104.apply(store).days["2026-12-16"]!!.segments.single()
        assertEquals(outAt, seg.outAt)
    }

    @Test
    fun applyingTwiceDoesNotDuplicateExpense() {
        val once = PunchFix104.apply(PunchStore())
        val twice = PunchFix104.apply(once)
        assertEquals(1, twice.expenses.size)
        assertEquals(once.days["2026-12-16"], twice.days["2026-12-16"])
    }
}
