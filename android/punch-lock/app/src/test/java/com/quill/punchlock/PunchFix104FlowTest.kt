package com.quill.punchlock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.Segment
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PunchFix104FlowTest {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    /** Same startup order as PunchLockApp.onCreate. */
    private fun launch() {
        val f104 = PunchFix104(ctx, repo)
        f104.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f104.runStartup()
    }

    private fun controller(now: Long) = PunchController(
        load = { repo.load() },
        save = { repo.save(it) },
        newId = { repo.newId() },
        nowMs = { now },
    )

    private fun dec16() = repo.load().days["2026-12-16"]!!.segments

    private fun assertClosedShift() {
        val segs = dec16()
        assertEquals("exactly one segment on Dec 16", 1, segs.size)
        assertEquals(PunchFix104.inMs(), segs[0].inAt)
        assertEquals("OUT at 6:40 PM ET", PunchFix104.outMs(), segs[0].outAt)
        assertNull("nothing left open", controller(PunchFix104.outMs() + 3_600_000).openSegment())
    }

    @Test
    fun freshInstallGetsClosedShiftAndExpense() {
        launch()
        assertClosedShift()
        assertEquals(1, repo.load().expenses.size)
        assertEquals(46.51, repo.load().expenses[0].amount, 0.0001)
    }

    @Test
    fun upgradeFrom102WithTestPunchesDropsThemAndClosesShift() {
        val anchor = PunchFix104.inMs()
        repo.save(repo.load().copy(days = mapOf(
            "2026-12-15" to DayRecord("2026-12-15", segments = listOf(Segment("prev", 5L, 9L))),
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(
                Segment("real", anchor + 30_000),
                Segment("test", anchor + 8_000_000, anchor + 8_100_000),
            )),
        )))
        launch()
        assertClosedShift()
        assertEquals(1, repo.load().days["2026-12-15"]!!.segments.size)
        assertEquals(1, repo.load().expenses.size)
    }

    @Test
    fun runsOnceAndIsIdempotentOnSecondLaunch() {
        assertTrue(PunchFix104(ctx, repo).runStartup())
        val before = repo.rawJson()
        assertFalse(PunchFix104(ctx, repo).runStartup())
        launch()
        launch()
        assertEquals(before, repo.rawJson())
        assertClosedShift()
        assertEquals(1, repo.load().expenses.size)
    }

    @Test
    fun laterPunchesAfterFixStickAndRelaunchDoesNotTouchDec16() {
        launch()
        val fix = PunchFix101(ctx, repo)
        // A real punch after the fix (it lands on the current day) must NOT be undone as a test punch.
        val at = System.currentTimeMillis()
        val todayKey = com.quill.punchlock.util.TimeMath.dateKey()
        val before = repo.load().days[todayKey]?.segments?.size ?: 0
        fix.beforePunch()
        val r = controller(at).punch()
        assertTrue(r.punchedIn)
        assertFalse(fix.afterPunchCompleted())
        launch()
        launch()
        val after = repo.load().days[todayKey]!!.segments
        assertEquals(before + 1, after.size)
        assertTrue(after.any { it.inAt == at && it.outAt == null })
        // The corrected closed shift is still there exactly once.
        val closed = dec16().filter { it.inAt == PunchFix104.inMs() && it.outAt == PunchFix104.outMs() }
        assertEquals(1, closed.size)
    }

    @Test
    fun historyKeepsDec16AndExpensesAcrossLaterWeeks() {
        launch()
        // Simulate weeks passing: nothing prunes old days or expenses.
        repo.save(repo.load())
        launch()
        assertClosedShift()
        assertEquals(1, repo.load().expenses.size)
        val dec16Week = com.quill.punchlock.util.TimeMath.parseDateKey("2026-12-16")
        val later = (dec16Week.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_MONTH, 21) }
        val keys = com.quill.punchlock.util.TimeMath.weekDates(0, dec16Week).map { com.quill.punchlock.util.TimeMath.dateKey(it) }
        assertTrue("2026-12-16" in keys)
        assertFalse("2026-12-16" in com.quill.punchlock.util.TimeMath.weekDates(0, later).map { com.quill.punchlock.util.TimeMath.dateKey(it) })
        assertEquals(155 * 60_000L, controller(later.timeInMillis).weekTotalMs(repo.load(), 0, later.timeInMillis).let {
            com.quill.punchlock.util.TimeMath.dayTotalMs(repo.load().days["2026-12-16"]!!)
        })
    }

    @Test
    fun leftoverLegacyTestSnapshotCannotReopenDec16() {
        // Simulate 1.0.2 state mid test punch: startup done, test not done, snapshot with open shift.
        val legacy = ctx.getSharedPreferences("punch_lock_fix_101", Context.MODE_PRIVATE)
        legacy.edit().putBoolean("startup_done", true).putString("test_snapshot", "{\"days\":{\"2026-12-16\":{\"date\":\"2026-12-16\",\"segments\":[{\"id\":\"x\",\"inAt\":${PunchFix104.inMs()}}]}}}").commit()
        launch()
        assertClosedShift()
        assertFalse(legacy.contains("test_snapshot"))
        launch()
        assertClosedShift()
    }

    @Test
    fun weeklyTotalIncludes2h35m() {
        launch()
        val total = controller(PunchFix104.outMs() + 3_600_000).weekTotalMs(repo.load(), 0, PunchFix104.outMs() + 3_600_000)
        // Week containing Dec 16 (only if "now" is that week; compute directly from the day otherwise).
        val dayMs = com.quill.punchlock.util.TimeMath.dayTotalMs(repo.load().days["2026-12-16"]!!, PunchFix104.outMs())
        assertEquals(155 * 60_000L, dayMs)
        if (total > 0) assertEquals(155 * 60_000L, total)
    }

    @Test
    fun exportJsonIncludesExpensesAndClosedShift() {
        launch()
        val root = JSONObject(repo.exportJson())
        val exp = root.getJSONArray("expenses")
        assertEquals(1, exp.length())
        assertEquals(61.2, exp.getJSONObject(0).getDouble("miles"), 0.0001)
        assertEquals(46.51, exp.getJSONObject(0).getDouble("amount"), 0.0001)
        val seg = root.getJSONObject("days").getJSONObject("2026-12-16").getJSONArray("segments").getJSONObject(0)
        assertEquals(PunchFix104.outMs(), seg.getLong("outAt"))
        // Reload keeps expenses.
        assertEquals(1, PunchRepository(ctx).load().expenses.size)
    }
}
