package com.quill.punchlock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchFix106
import com.quill.punchlock.data.PunchFix106b
import com.quill.punchlock.data.PunchFix107
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.Segment
import com.quill.punchlock.util.TimeMath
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
class PunchFix107Test {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    private fun et(day: Int, h: Int, m: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
        }.timeInMillis

    private fun before107() {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f.runStartup()
        PunchFix106(ctx, repo).runStartup()
        PunchFix106b(ctx, repo).runStartup()
    }

    private fun launch107() {
        before107()
        PunchFix107(ctx, repo).runStartup()
    }

    /** 1.0.6 device: Dec 17 punched in 1:53 PM, corrected to 1:45 PM, still open. */
    private fun state106WithOpenDec17() {
        before107()
        val s = repo.load()
        repo.save(s.copy(days = s.days + ("2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("d17", et(17, 13, 45), null))))))
    }

    private fun hours(key: String, now: Long = et(18, 12, 0)) = TimeMath.msToHours(TimeMath.dayTotalMs(repo.load().days[key] ?: DayRecord(key), now))

    @Test
    fun backfillsSundayAndMondayAndKeepsRest() {
        state106WithOpenDec17()
        val before = repo.load()
        launch107()
        val s = repo.load()
        val sun = s.days["2026-12-13"]!!.segments.single()
        assertEquals(et(13, 15, 0), sun.inAt)
        assertEquals(et(13, 23, 0), sun.outAt)
        val mon = s.days["2026-12-14"]!!.segments.single()
        assertEquals(et(14, 15, 0), mon.inAt)
        assertEquals(et(15, 0, 0), mon.outAt)
        assertEquals(before.days["2026-12-16"], s.days["2026-12-16"])
        assertEquals(before.days["2026-12-17"], s.days["2026-12-17"])
        assertNull(s.days["2026-12-17"]!!.segments.single().outAt)
        assertEquals(before.expenses, s.expenses)
        assertFalse(s.days.containsKey("2026-12-15"))
        assertEquals(listOf("2026-12-13", "2026-12-14", "2026-12-16", "2026-12-17"), s.days.keys.toList())
    }

    @Test
    fun runsOnceAndNoOpOnRelaunch() {
        state106WithOpenDec17()
        launch107()
        val after = repo.rawJson()
        assertFalse(PunchFix107(ctx, repo).runStartup())
        launch107()
        launch107()
        assertEquals(after, repo.rawJson())
        assertEquals(1, repo.load().days["2026-12-13"]!!.segments.size)
        assertEquals(1, repo.load().days["2026-12-14"]!!.segments.size)
    }

    @Test
    fun skipsDayThatAlreadyHasPunches() {
        state106WithOpenDec17()
        val s = repo.load()
        val mine = Segment("mine", et(14, 10, 0), et(14, 12, 0))
        repo.save(s.copy(days = s.days + ("2026-12-14" to DayRecord("2026-12-14", segments = listOf(mine)))))
        launch107()
        assertEquals(listOf(mine), repo.load().days["2026-12-14"]!!.segments)
        assertEquals(1, repo.load().days["2026-12-13"]!!.segments.size)
    }

    @Test
    fun upgradeFrom106WithClosedDec17KeepsItClosed() {
        before107()
        val s = repo.load()
        repo.save(s.copy(days = s.days + ("2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("d17", et(17, 13, 45), et(17, 18, 30)))))))
        launch107()
        val seg = repo.load().days["2026-12-17"]!!.segments.single()
        assertEquals(et(17, 13, 45), seg.inAt)
        assertEquals(et(17, 18, 30), seg.outAt)
    }

    @Test
    fun midnightBoundaryDisplayAndTotals() {
        state106WithOpenDec17()
        launch107()
        val s = repo.load()
        val sun = s.days["2026-12-13"]!!.segments.single()
        val mon = s.days["2026-12-14"]!!.segments.single()
        assertEquals("3:00 PM", TimeMath.formatTime(sun.inAt))
        assertEquals("11:00 PM", TimeMath.formatTime(sun.outAt))
        assertEquals("3:00 PM", TimeMath.formatTime(mon.inAt))
        assertEquals("12:00 AM", TimeMath.formatTime(mon.outAt))
        assertEquals(8.0, hours("2026-12-13"), 0.0001)
        assertEquals(9.0, hours("2026-12-14"), 0.0001)
        assertEquals(0.0, hours("2026-12-15"), 0.0001)
        assertEquals(2.5833, hours("2026-12-16"), 0.001)
        val ctrl = PunchController({ repo.load() }, { repo.save(it) }, { repo.newId() })
        val thuNow = et(17, 18, 45) // Dec 17 open since 1:45 PM -> 5.00 h at 6:45 PM
        val week = TimeMath.msToHours(ctrl.weekTotalMs(s, 0, thuNow))
        assertEquals(24.58, week, 0.005)
        assertEquals("19.58", String.format(java.util.Locale.US, "%.2f", 8.0 + 9.0 + hours("2026-12-16")))
        assertEquals("24.58", String.format(java.util.Locale.US, "%.2f", week))
    }

    @Test
    fun freshInstallAlsoGetsBackfill() {
        launch107()
        assertEquals(8.0, hours("2026-12-13"), 0.0001)
        assertEquals(9.0, hours("2026-12-14"), 0.0001)
    }
}
