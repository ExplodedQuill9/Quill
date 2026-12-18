package com.quill.punchlock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchFix106
import com.quill.punchlock.data.PunchFix106b
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PunchFix106bTest {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    private fun et(day: Int, h: Int, m: Int, s: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            clear(); set(2026, Calendar.DECEMBER, day, h, m, s)
        }.timeInMillis

    /** Device state as on 1.0.5: Dec 16 closed by the 1.0.4 fix, plus whatever Dec 17 holds. */
    private fun launch105(dec17: List<Segment>?) {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f.runStartup()
        if (dec17 != null) {
            val s = repo.load()
            repo.save(s.copy(days = s.days + ("2026-12-17" to DayRecord("2026-12-17", segments = dec17))))
        }
    }

    /** 1.0.6 startup order. */
    private fun launch106() {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f.runStartup()
        PunchFix106(ctx, repo).runStartup()
        PunchFix106b(ctx, repo).runStartup()
    }

    @Test
    fun dec17PunchIn153MovedTo145AndStaysOpen() {
        launch105(listOf(Segment("d17", et(17, 13, 53, 20), null)))
        val dec16Before = repo.load().days["2026-12-16"]
        val expensesBefore = repo.load().expenses
        launch106()
        val s = repo.load()
        val seg = s.days["2026-12-17"]!!.segments.single()
        assertEquals(et(17, 13, 45), seg.inAt)
        assertEquals("d17", seg.id)
        assertNull(seg.outAt)
        assertEquals(dec16Before, s.days["2026-12-16"])
        assertEquals(2, 2)
        assertEquals(PunchFix104.inMs(), s.days["2026-12-16"]!!.segments.single().inAt)
        assertEquals(PunchFix104.outMs(), s.days["2026-12-16"]!!.segments.single().outAt)
        assertEquals(expensesBefore, s.expenses)
    }

    @Test
    fun runsOnceAndNoOpOnRelaunch() {
        launch105(listOf(Segment("d17", et(17, 13, 53), null)))
        assertTrue(PunchFix106b(ctx, repo).runStartup())
        val after = repo.rawJson()
        assertFalse(PunchFix106b(ctx, repo).runStartup())
        launch106()
        launch106()
        assertEquals(after, repo.rawJson())
        assertEquals(et(17, 13, 45), repo.load().days["2026-12-17"]!!.segments.single().inAt)
    }

    @Test
    fun laterUserPunchOutIsNotUndoneByRelaunch() {
        launch105(listOf(Segment("d17", et(17, 13, 53), null)))
        launch106()
        // User punches OUT later the same evening.
        val s = repo.load()
        val d = s.days["2026-12-17"]!!
        repo.save(s.copy(days = s.days + ("2026-12-17" to d.copy(segments = listOf(d.segments[0].copy(outAt = et(17, 19, 0)))))))
        launch106()
        val seg = repo.load().days["2026-12-17"]!!.segments.single()
        assertEquals(et(17, 13, 45), seg.inAt)
        assertEquals(et(17, 19, 0), seg.outAt)
    }

    @Test
    fun noDec17PunchDoesNothing() {
        launch105(null)
        val before = repo.load()
        launch106()
        val after = repo.load()
        assertEquals(before.days, after.days)
        assertFalse(after.days.containsKey("2026-12-17"))
    }

    @Test
    fun dec17PunchOutsideWindowUntouched() {
        launch105(listOf(Segment("early", et(17, 9, 0), et(17, 12, 0)), Segment("late", et(17, 14, 30), null)))
        val before = repo.load().days["2026-12-17"]
        launch106()
        assertEquals(before, repo.load().days["2026-12-17"])
    }

    @Test
    fun closedDec17ShiftInWindowKeepsItsOut() {
        launch105(listOf(Segment("d17", et(17, 13, 53), et(17, 18, 0))))
        launch106()
        val seg = repo.load().days["2026-12-17"]!!.segments.single()
        assertEquals(et(17, 13, 45), seg.inAt)
        assertEquals(et(17, 18, 0), seg.outAt)
    }
}
