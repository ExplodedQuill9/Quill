package com.quill.punchlock

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.*
import com.quill.punchlock.ui.MainActivity
import com.quill.punchlock.util.TimeMath
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.Calendar
import java.util.TimeZone

/** 1.0.11: Sat Dec 19 clock-out fix and the hidden Adjust Punches editor. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class Punch111Test {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17",
            "punch_lock_fix_107", "punch_lock_fix_109", "punch_lock_fix_110", "punch_lock_fix_111")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    fun at(day: Int, h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, s)
    }.timeInMillis

    private val circleK = Expense(id = "exp-circlek", date = "2026-12-18", description = "Circle K/ Irving", miles = 0.0, rate = 0.0,
        amount = 63.18, userAdded = true, companyPaid = 63.18)

    /** Quill's phone as in the Dec 19 11:47 PM screenshot, after the 1.0.10 migration. */
    fun phoneState(satOut: Long? = at(19, 23, 45, 12)): PunchStore = PunchStore(
        days = linkedMapOf(
            "2026-12-13" to DayRecord("2026-12-13", segments = listOf(Segment("p13", at(13, 15, 0), at(13, 23, 0)))),
            "2026-12-14" to DayRecord("2026-12-14", segments = listOf(Segment("p14", at(14, 15, 0), at(15, 0, 0)))),
            "2026-12-16" to DayRecord("2026-12-16", locked = true, segments = listOf(Segment("p16", at(16, 16, 5), at(16, 18, 40), PunchKind.WINCH_PERSONAL_OT))),
            "2026-12-17" to DayRecord("2026-12-17", segments = listOf(
                Segment("w17", at(17, 13, 45), at(17, 15, 0), PunchKind.WINCH_PERSONAL_OT),
                Segment("p17", at(17, 15, 0), at(17, 23, 38, 17)))),
            "2026-12-18" to DayRecord("2026-12-18", segments = listOf(Segment("p18", at(18, 15, 0), at(18, 23, 18)))),
            "2026-12-19" to DayRecord("2026-12-19", segments = listOf(Segment("p19", at(19, 15, 0, 20), satOut))),
        ),
        expenses = listOf(circleK),
    )

    private fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView && v.visibility == View.VISIBLE) out += v.text.toString()
        if (v is ViewGroup && v.visibility == View.VISIBLE) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    @Test
    fun newOutMatchesDec13ElevenPmStorage() {
        assertEquals(at(19, 23, 0), PunchFix111.satNewOutMs())
        assertEquals(0L, PunchFix111.satNewOutMs() % 60_000L)
        assertEquals(8 * 3_600_000L, PunchFix111.satNewOutMs() - PunchFix111.satInMs())
    }

    @Test
    fun fixesSaturdayOnceAndTouchesNothingElse() {
        val before = phoneState()
        repo.save(before)
        val fix = PunchFix111(ctx, repo)
        assertTrue(fix.runStartup())
        val after = repo.load()
        val sat = after.days["2026-12-19"]!!.segments
        assertEquals(1, sat.size)
        assertEquals("p19", sat[0].id)
        assertEquals(at(19, 15, 0, 20), sat[0].inAt)
        assertEquals(at(19, 23, 0, 20), sat[0].outAt)
        assertEquals("11:00 PM", TimeMath.formatTime(sat[0].outAt))
        assertEquals(8.0, TimeMath.msToHours(sat[0].outAt!! - sat[0].inAt), 0.0)
        for (d in before.days.keys - "2026-12-19") assertEquals(before.days[d], after.days[d])
        assertEquals(before.expenses, after.expenses)
        // second run: flag set, nothing changes
        assertFalse(fix.runStartup())
        assertEquals(after, repo.load())
        assertEquals(after, PunchFix111.apply(after))
    }

    @Test
    fun otherSaturdayShapes() {
        // winch punch ending 11:45 PM is not touched
        val w = phoneState().let { s -> s.copy(days = s.days + ("2026-12-19" to DayRecord("2026-12-19",
            segments = listOf(Segment("w", at(19, 15, 0), at(19, 23, 45), PunchKind.WINCH_PERSONAL_OT))))) }
        assertEquals(w, PunchFix111.apply(w))
        // open punch is not closed
        val open = phoneState(null)
        assertEquals(open, PunchFix111.apply(open))
        // a punch ending at some other time (e.g. 9 PM) is not touched
        val nine = phoneState(at(19, 21, 0))
        assertEquals(nine, PunchFix111.apply(nine))
        // already 11:00 PM: unchanged
        val done = phoneState(at(19, 23, 0))
        assertEquals(done, PunchFix111.apply(done))
        // seconds-off 11:44:03 PM still matches
        val off = PunchFix111.apply(phoneState(at(19, 23, 44, 3)))
        assertEquals(at(19, 23, 0, 20), off.days["2026-12-19"]!!.segments[0].outAt)
    }

    @Test
    fun appStartupFixesSaturdayAndHistoryShowsTotals() {
        repo.save(phoneState())
        ctx.getSharedPreferences("punch_lock_fix_111", Context.MODE_PRIVATE).edit().clear().commit()
        PunchLockApp.instance.fix111.runStartup()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.findViewById<View>(R.id.tabHistory).performClick()
        val shown = texts(a.window.decorView).joinToString("\n")
        assertTrue(shown, shown.contains("3:00 PM → 11:00 PM"))
        assertTrue(shown, shown.contains("41.94 h"))
        assertFalse(shown, shown.contains("11:45 PM"))
        val wk = PunchLockApp.instance.controller.weekSplit(repo.load(), 0, at(19, 23, 50))
        assertEquals(41.94, TimeMath.msToHours(wk.regularMs), 0.005)
        assertEquals(3.83, TimeMath.msToHours(wk.winchOtMs), 0.005)
    }

    @Test
    fun fiveTapsOnTitleOpenHiddenEditor() {
        repo.save(PunchFix111.apply(phoneState()))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val title = a.findViewById<TextView>(R.id.appTitle)
        assertEquals("PUNCH LOCK", title.text.toString().uppercase())
        // main screen has no visible Adjust Punches entry
        assertFalse(texts(a.window.decorView).any { it.contains("Adjust") })
        repeat(4) { title.performClick() }
        assertNull(ShadowDialog.getLatestDialog()?.takeIf { it.isShowing && texts(it.window!!.decorView).any { t -> t == "Adjust Punches" } })
        title.performClick()
        val d = ShadowDialog.getLatestDialog()
        assertNotNull(d)
        assertTrue(d.isShowing)
        val shown = texts(d.window!!.decorView).joinToString("\n")
        assertTrue(shown, shown.contains("Adjust Punches"))
        assertTrue(shown, shown.contains("Sat, Dec 19"))
        assertTrue(shown, shown.contains("Winch"))
        // newest first: Saturday listed before Sunday
        assertTrue(shown.indexOf("Sat, Dec 19") < shown.indexOf("Sun, Dec 13"))
    }

    @Test
    fun adjustHelpersEditLockedDaysAndMidnight() {
        val s = phoneState()
        val locked = s.copy(days = s.days + ("2026-12-19" to s.days["2026-12-19"]!!.copy(locked = true)))
        val edited = PunchAdjust.update(locked, "p19", at(19, 15, 0), at(19, 22, 30))!!
        assertTrue(edited.days["2026-12-19"]!!.locked)
        assertEquals(at(19, 22, 30), edited.days["2026-12-19"]!!.segments[0].outAt)
        // midnight crossover: Monday 3 PM -> 12:00 AM next day
        assertEquals(at(15, 0, 0), PunchAdjust.clockOutAt(at(14, 15, 0), 0, 0, null))
        assertEquals(at(19, 23, 0), PunchAdjust.clockOutAt(at(19, 15, 0, 20), 23, 0, null))
        // unchanged minute keeps original seconds
        assertEquals(at(19, 15, 0, 20), PunchAdjust.clockInAt(at(19, 0, 0), 15, 0, at(19, 15, 0, 20)))
        val del = PunchAdjust.delete(locked, "p16")!!
        assertTrue(del.days["2026-12-16"]!!.segments.isEmpty())
        assertTrue(del.days["2026-12-16"]!!.locked)
        assertEquals(7, PunchAdjust.allPunches(s).size)
        assertEquals("p19", PunchAdjust.allPunches(s).first().seg.id)
        assertNull(PunchAdjust.update(s, "p19", at(19, 15, 0), at(19, 14, 0)))
    }
}
