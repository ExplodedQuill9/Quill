
package com.quill.punchlock

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.*
import com.quill.punchlock.util.TimeMath
import com.quill.punchlock.ui.MainActivity
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/** 1.0.10: separate winch-out punches; Dec 16 reclassified, Dec 17 continuous punch split. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class Punch110Test {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    private val winchDec16 = Expense(id = "expense-dec16-winchout", date = "2026-12-16", description = "Winch-out in personal vehicle (2009 F-150)",
        miles = 61.2, rate = 0.76, amount = 46.51, userAdded = false)
    private val winchDec17 = Expense(id = "exp-dec17", date = "2026-12-17", description = "Winch out", miles = 25.5, rate = 0.76,
        amount = 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0)
    private val circleK = Expense(id = "exp-circlek", date = "2026-12-18", description = "Circle K/ Irving", miles = 0.0, rate = 0.0,
        amount = 63.18, userAdded = true, companyPaid = 63.18, gallons = 19.385, pricePerGallon = 3.259, receiptDetails = "TOTAL 63.18")

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107", "punch_lock_fix_109", "punch_lock_fix_110")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        // Mark earlier one-time fixes done, as on a phone already on 1.0.9.
        ctx.getSharedPreferences("punch_lock_fix_104", Context.MODE_PRIVATE).edit().putBoolean("dec16_closed_shift_done", true).commit()
        ctx.getSharedPreferences("punch_lock_fix_106_dec17", Context.MODE_PRIVATE).edit().putBoolean("dec17_in_145pm_done", true).commit()
        ctx.getSharedPreferences("punch_lock_fix_107", Context.MODE_PRIVATE).edit().putBoolean("dec13_dec14_shifts_done", true).commit()
        ctx.getSharedPreferences("punch_lock_fix_109", Context.MODE_PRIVATE).edit().putBoolean("receipt_mileage_amount_fix_done", true).commit()
        repo = PunchRepository(ctx)
    }

    fun at(day: Int, h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, s)
    }.timeInMillis

    /** Quill's phone as of the 3:03 PM ET Dec 19 screenshot (1.0.9 data, no kind field). */
    fun phoneState(): PunchStore = PunchStore(
        days = linkedMapOf(
            "2026-12-13" to DayRecord("2026-12-13", segments = listOf(Segment("p13", at(13, 15, 0), at(13, 23, 0)))),
            "2026-12-14" to DayRecord("2026-12-14", segments = listOf(Segment("p14", at(14, 15, 0), at(15, 0, 0)))),
            "2026-12-16" to DayRecord("2026-12-16", locked = true, segments = listOf(Segment("p16", at(16, 16, 5), at(16, 18, 40)))),
            "2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("p17", at(17, 13, 45), at(17, 23, 38, 17)))),
            "2026-12-18" to DayRecord("2026-12-18", segments = listOf(Segment("p18", at(18, 15, 0), at(18, 23, 18)))),
            "2026-12-19" to DayRecord("2026-12-19", segments = listOf(Segment("p19", at(19, 15, 0)))),
        ),
        expenses = listOf(winchDec16, winchDec17, circleK),
    )

    private fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView && v.visibility == View.VISIBLE) out += v.text.toString()
        if (v is ViewGroup && v.visibility == View.VISIBLE) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    @Test
    fun oldJsonWithoutKindLoadsAsRegular() {
        val raw = """{"workerName":"","overlayEnabled":true,"days":{"2026-12-18":{"date":"2026-12-18","locked":false,"shared":false,"segments":[{"id":"p18","inAt":1,"outAt":2},{"id":"x","inAt":3,"kind":"BOGUS"}]}},"expenses":[]}"""
        ctx.getSharedPreferences("punch_lock_v1", Context.MODE_PRIVATE).edit().putString("store", raw).commit()
        val s = repo.load()
        assertEquals(2, s.days["2026-12-18"]!!.segments.size)
        assertTrue(s.days["2026-12-18"]!!.segments.all { it.kind == PunchKind.REGULAR })
    }

    @Test
    fun migrationSplitsAndReclassifiesExactlyOnce() {
        val before = phoneState()
        repo.save(before)
        val fix = PunchFix110(ctx, repo)
        assertTrue(fix.runStartup())
        val after = repo.load()

        val wed = after.days["2026-12-16"]!!
        assertTrue(wed.locked)
        assertEquals(1, wed.segments.size)
        assertEquals(PunchKind.WINCH_PERSONAL_OT, wed.segments[0].kind)
        assertEquals(at(16, 16, 5), wed.segments[0].inAt)
        assertEquals(at(16, 18, 40), wed.segments[0].outAt)

        val thu = after.days["2026-12-17"]!!.segments
        assertEquals(2, thu.size)
        assertEquals("p17", thu[0].id)
        assertEquals(at(17, 13, 45), thu[0].inAt)
        assertEquals(at(17, 15, 0), thu[0].outAt)
        assertEquals(PunchKind.WINCH_PERSONAL_OT, thu[0].kind)
        assertEquals(at(17, 15, 0), thu[1].inAt)
        assertEquals(at(17, 23, 38, 17), thu[1].outAt)
        assertEquals(PunchKind.REGULAR, thu[1].kind)

        for (d in listOf("2026-12-13", "2026-12-14", "2026-12-18", "2026-12-19")) assertEquals(before.days[d], after.days[d])
        assertNull(after.days["2026-12-19"]!!.segments[0].outAt)
        assertEquals(before.expenses, after.expenses)

        assertFalse(fix.runStartup())
        assertEquals(after, repo.load())
        assertEquals(after, PunchFix110.apply(after))
        repo.save(after)
        assertEquals(after.days, repo.load().days)
    }

    @Test
    fun appStartupRunsMigrationAndKeepsExpenses() {
        repo.save(phoneState())
        // Application was created before seeding; reset the flag so startup sees the seeded phone data.
        ctx.getSharedPreferences("punch_lock_fix_110", Context.MODE_PRIVATE).edit().clear().commit()
        PunchLockApp.instance.fix110.runStartup()
        Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val s = repo.load()
        assertEquals(PunchKind.WINCH_PERSONAL_OT, s.days["2026-12-16"]!!.segments[0].kind)
        assertEquals(2, s.days["2026-12-17"]!!.segments.size)
        assertEquals(3, s.expenses.size)
        assertEquals(63.18, s.expenses.first { it.id == "exp-circlek" }.amount, 0.0)
    }

    @Test
    fun migrationOtherCases() {
        val sep = PunchStore(days = mapOf("2026-12-17" to DayRecord("2026-12-17", segments = listOf(
            Segment("a", at(17, 13, 45), at(17, 15, 0)), Segment("b", at(17, 15, 0), at(17, 23, 38))))))
        val sepOut = PunchFix110.apply(sep).days["2026-12-17"]!!.segments
        assertEquals(2, sepOut.size)
        assertEquals(PunchKind.WINCH_PERSONAL_OT, sepOut[0].kind)
        assertEquals(PunchKind.REGULAR, sepOut[1].kind)

        val none = PunchStore(days = mapOf("2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("e", at(17, 16, 0), at(17, 23, 0))))))
        val noneOut = PunchFix110.apply(none).days["2026-12-17"]!!.segments
        assertEquals(2, noneOut.size)
        assertEquals(PunchKind.WINCH_PERSONAL_OT, noneOut[0].kind)
        assertEquals(at(17, 13, 45), noneOut[0].inAt)
        assertEquals(Segment("e", at(17, 16, 0), at(17, 23, 0)), noneOut[1])
        assertEquals(PunchFix110.apply(none), PunchFix110.apply(PunchFix110.apply(none)))

        val open = PunchStore(days = mapOf("2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("o", at(17, 13, 45))))))
        assertEquals(open.days["2026-12-17"], PunchFix110.apply(open).days["2026-12-17"])

        val noWed = PunchFix110.apply(PunchStore()).days["2026-12-16"]!!.segments
        assertEquals(1, noWed.size)
        assertEquals(PunchKind.WINCH_PERSONAL_OT, noWed[0].kind)
    }

    @Test
    fun totalsSeparateWinchFromRegular() {
        val s = PunchFix110.apply(phoneState())
        val ctrl = PunchController({ repo.load() }, { repo.save(it) }, { repo.newId() }, nowMs = { at(19, 15, 3) })
        val wk = ctrl.weekSplit(s, 0, at(19, 15, 3))
        assertEquals(3.8333, TimeMath.msToHours(wk.winchOtMs), 0.001)
        assertEquals(8.0 + 9.0 + (8.0 + 38.0 / 60 + 17.0 / 3600) + 8.3 + 0.05, TimeMath.msToHours(wk.regularMs), 0.001)
        val thu = ctrl.daySplit(s.days["2026-12-17"])
        assertEquals(1.25, TimeMath.msToHours(thu.winchOtMs), 0.0001)
    }

    @Test
    fun switchFlowsShareTimestamp() {
        var now = at(19, 13, 45)
        var id = 0
        val ctrl = PunchController({ repo.load() }, { repo.save(it) }, { "id" + id++ }, nowMs = { now })
        ctrl.winchIn(PunchKind.WINCH_PERSONAL_OT)
        now = at(19, 15, 0)
        ctrl.switchWinchToRegular()
        var segs = repo.load().days["2026-12-19"]!!.segments
        assertEquals(2, segs.size)
        assertEquals(at(19, 15, 0), segs[0].outAt)
        assertEquals(at(19, 15, 0), segs[1].inAt)
        assertEquals(PunchKind.REGULAR, segs[1].kind)
        now = at(19, 17, 0)
        ctrl.switchRegularToWinch(PunchKind.WINCH_COMPANY)
        segs = repo.load().days["2026-12-19"]!!.segments
        assertEquals(3, segs.size)
        assertEquals(at(19, 17, 0), segs[1].outAt)
        assertEquals(PunchKind.WINCH_COMPANY, segs[2].kind)
        now = at(19, 18, 0)
        ctrl.punch()
        segs = repo.load().days["2026-12-19"]!!.segments
        assertEquals(at(19, 18, 0), segs[2].outAt)
        assertNull(ctrl.openSegment())
    }

    @Test
    fun historyScreenShowsRegularPlusWinchWithoutOtWording() {
        repo.save(phoneState())
        ctx.getSharedPreferences("punch_lock_fix_110", Context.MODE_PRIVATE).edit().clear().commit()
        PunchLockApp.instance.fix110.runStartup()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        showHistoryWeek(a, "2026-12-19")
        val shown = texts(a.window.decorView).joinToString("\n")
        assertTrue(shown, shown.contains("+ Winch 3.83 h"))
        assertFalse(shown, Regex("\\bOT\\b|[Oo]vertime").containsMatchIn(shown))
        val wk = PunchLockApp.instance.controller.weekSplit(repo.load(), historyOffset("2026-12-19"))
        assertEquals(String.format("%.2f", TimeMath.msToHours(wk.regularMs)) + " h", a.findViewById<TextView>(R.id.weekTotal).text.toString())
        a.findViewById<View>(R.id.tabToday).performClick()
        val today = texts(a.window.decorView).joinToString("\n")
        assertFalse(today, Regex("\\bOT\\b|[Oo]vertime").containsMatchIn(today))
    }
}
