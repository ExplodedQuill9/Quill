package com.quill.punchlock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PunchFix101FlowTest {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("punch_lock_v1", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("punch_lock_fix_101", Context.MODE_PRIVATE).edit().clear().commit()
        repo = PunchRepository(ctx)
    }

    private fun controller(now: Long) = PunchController(
        load = { repo.load() },
        save = { repo.save(it) },
        newId = { repo.newId() },
        nowMs = { now },
    )

    private fun today() = repo.load().days["2026-12-16"]!!.segments

    @Test
    fun upgradeFromInstallWithLaterTestPunchesKeepsOnlyOpen405() {
        val anchor = PunchFix101.anchorMs()
        // Simulate 1.0.0 data: real 4:05:30 IN that a later test OUT closed, plus a later test IN.
        repo.save(
            repo.load().copy(
                days = mapOf(
                    "2026-12-15" to com.quill.punchlock.data.DayRecord("2026-12-15", segments = listOf(com.quill.punchlock.data.Segment("prev", 5L, 9L))),
                    "2026-12-16" to com.quill.punchlock.data.DayRecord(
                        "2026-12-16",
                        segments = listOf(
                            com.quill.punchlock.data.Segment("real", anchor + 30_000, anchor + 3_000_000),
                            com.quill.punchlock.data.Segment("test", anchor + 3_100_000),
                        ),
                    ),
                ),
            ),
        )
        PunchFix101(ctx, repo).runStartup()
        val segs = today()
        assertEquals(1, segs.size)
        assertEquals("real", segs[0].id)
        assertNull(segs[0].outAt)
        assertEquals(1, repo.load().days["2026-12-15"]!!.segments.size)
    }

    @Test
    fun freshInstallRecordsOpen405() {
        PunchFix101(ctx, repo).runStartup()
        val segs = today()
        assertEquals(1, segs.size)
        assertEquals(PunchFix101.anchorMs(), segs[0].inAt)
        assertNull(segs[0].outAt)
    }

    @Test
    fun firstPunchIsUndoneOnceThenLaterPunchesStick() {
        val fix = PunchFix101(ctx, repo)
        fix.runStartup()
        val anchor = PunchFix101.anchorMs()

        // First punch after install: while punched in, it records an OUT.
        fix.beforePunch()
        val r1 = controller(anchor + 4_000_000).punch()
        assertFalse(r1.punchedIn)
        assertEquals(anchor + 4_000_000, today()[0].outAt)
        assertTrue(fix.afterPunchCompleted())
        // Undone: still one open 4:05 IN.
        assertEquals(1, today().size)
        assertEquals(anchor, today()[0].inAt)
        assertNull(today()[0].outAt)

        // Second punch is a real OUT and stays.
        fix.beforePunch()
        controller(anchor + 5_000_000).punch()
        assertFalse(fix.afterPunchCompleted())
        assertEquals(anchor + 5_000_000, today()[0].outAt)

        // Relaunch does not redo anything.
        PunchFix101(ctx, repo).runStartup()
        assertEquals(anchor + 5_000_000, today()[0].outAt)
    }

    @Test
    fun crashDuringTestPunchIsCleanedOnNextLaunch() {
        val fix = PunchFix101(ctx, repo)
        fix.runStartup()
        val anchor = PunchFix101.anchorMs()
        fix.beforePunch()
        controller(anchor + 4_000_000).punch() // crash before afterPunchCompleted
        assertEquals(anchor + 4_000_000, today()[0].outAt)

        val relaunch = PunchFix101(ctx, repo)
        relaunch.runStartup()
        assertNull(today()[0].outAt)
        // Still armed: the next punch is the test punch and gets undone.
        relaunch.beforePunch()
        controller(anchor + 4_500_000).punch()
        assertTrue(relaunch.afterPunchCompleted())
        assertNull(today()[0].outAt)
    }

    private fun assertOpenInSince405() {
        val segs = today()
        assertEquals("exactly one segment today", 1, segs.size)
        assertEquals("IN at 4:05 PM ET", PunchFix101.anchorMs(), segs[0].inAt)
        assertNull("no OUT: still punched in", segs[0].outAt)
        assertTrue(controller(PunchFix101.anchorMs() + 6_000_000).openSegment() != null)
    }

    private fun doTestPunch(fix: PunchFix101, at: Long) {
        fix.beforePunch()
        controller(at).punch()
        fix.afterPunchCompleted()
    }

    @Test
    fun freshInstallAfterFixAndOneTestPunchIsOpenInSince405() {
        val fix = PunchFix101(ctx, repo)
        fix.runStartup()
        doTestPunch(fix, PunchFix101.anchorMs() + 4_000_000)
        assertOpenInSince405()
    }

    @Test
    fun existingLaterTestInTodayAfterFixAndOneTestPunchIsOpenInSince405() {
        val anchor = PunchFix101.anchorMs()
        // 1.0.0 saved the 4:05 crash punch? Assume not: only a later test punch-IN exists today, still open.
        repo.save(
            repo.load().copy(
                days = mapOf(
                    "2026-12-16" to com.quill.punchlock.data.DayRecord(
                        "2026-12-16",
                        segments = listOf(com.quill.punchlock.data.Segment("later-test", anchor + 2_700_000)),
                    ),
                ),
            ),
        )
        val fix = PunchFix101(ctx, repo)
        fix.runStartup()
        assertOpenInSince405()
        doTestPunch(fix, anchor + 4_000_000)
        assertOpenInSince405()
    }

    @Test
    fun existing405ClosedByLaterTestOutAfterFixAndOneTestPunchIsOpenInSince405() {
        val anchor = PunchFix101.anchorMs()
        repo.save(
            repo.load().copy(
                days = mapOf(
                    "2026-12-16" to com.quill.punchlock.data.DayRecord(
                        "2026-12-16",
                        segments = listOf(com.quill.punchlock.data.Segment("real", anchor + 12_000, anchor + 2_000_000)),
                    ),
                ),
            ),
        )
        val fix = PunchFix101(ctx, repo)
        fix.runStartup()
        doTestPunch(fix, anchor + 4_000_000)
        assertOpenInSince405()
        assertEquals("real", today()[0].id)
    }
}
