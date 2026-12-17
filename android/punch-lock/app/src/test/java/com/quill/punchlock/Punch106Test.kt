package com.quill.punchlock

import android.content.Context
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.DayRecord
import com.quill.punchlock.data.Expense
import com.quill.punchlock.data.ExpenseMath
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchFix106
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.Segment
import com.quill.punchlock.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.TimeZone

class OdometerMathTest {
    @Test
    fun winchOutToday() {
        assertEquals(25.5, ExpenseMath.milesBetween(184527.5, 184553.0), 0.0)
        val r = ExpenseMath.computeOdometer("Winch out", "184527.5", "184553.0", "0.76") as ExpenseMath.Result.Ok
        assertEquals(25.5, r.miles, 0.0)
        assertEquals(19.38, r.amount, 0.0)
        assertEquals(184527.5, r.startOdometer!!, 0.0)
        assertEquals(184553.0, r.endOdometer!!, 0.0)
    }

    @Test
    fun livePreviewShowsMilesAndAmount() {
        val p = ExpenseMath.previewOdometer("184527.5", "184553.0", "0.76")
        assertEquals("25.5 mi", p.milesText)
        assertEquals("Amount: 25.5 mi x $0.76 = $19.38", p.amountText)
        assertNull(p.error)
    }

    @Test
    fun blankRateUsesDefault076() {
        val r = ExpenseMath.computeOdometer("Winch out", "184527.5", "184553.0", "") as ExpenseMath.Result.Ok
        assertEquals(0.76, r.rate, 0.0)
        assertEquals(19.38, r.amount, 0.0)
    }

    @Test
    fun decimalSubtractionIsExact() {
        assertEquals(0.3, ExpenseMath.milesBetween(100.1, 100.4), 0.0)
        assertEquals(10.1, ExpenseMath.milesBetween(0.2, 10.3), 0.0)
    }

    @Test
    fun halfUpCents() {
        // 25.5 x 0.765 = 19.5075 -> 19.51 ; 0.5 x 0.75 = 0.375 -> 0.38
        assertEquals(19.51, ExpenseMath.amountForMiles(25.5, 0.765), 0.0)
        assertEquals(0.38, ExpenseMath.amountForMiles(0.5, 0.75), 0.0)
    }

    @Test
    fun endBeforeStartRejected() {
        val r = ExpenseMath.computeOdometer("Winch out", "184553.0", "184527.5", "0.76")
        assertTrue(r is ExpenseMath.Result.Error)
        assertTrue((r as ExpenseMath.Result.Error).message.contains("End odometer"))
        val p = ExpenseMath.previewOdometer("184553.0", "184527.5", "0.76")
        assertTrue(p.error!!.contains("End odometer"))
    }

    @Test
    fun equalReadingsRejectedAndBadInputRejected() {
        assertTrue(ExpenseMath.computeOdometer("x", "100.0", "100.0", "0.76") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("", "1", "2", "0.76") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("x", "", "2", "0.76") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("x", "1", "", "0.76") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("x", "abc", "2", "0.76") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("x", "1", "2", "0") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.computeOdometer("x", "-1", "2", "0.76") is ExpenseMath.Result.Error)
    }

    @Test
    fun manualAmountOnlyForNonMileage() {
        val r = ExpenseMath.computeManual("Tolls", "$4.25") as ExpenseMath.Result.Ok
        assertEquals(4.25, r.amount, 0.0)
        assertNull(r.startOdometer)
        assertTrue(ExpenseMath.computeManual("Tolls", "") is ExpenseMath.Result.Error)
    }

    @Test
    fun lastEndOdometerPrefill() {
        val a = Expense("a", "2026-12-17", "Winch out", 25.5, 0.76, 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0)
        val seeded = PunchFix104.seededExpense()
        assertEquals(184553.0, ExpenseMath.lastEndOdometer(listOf(seeded, a))!!, 0.0)
        assertNull(ExpenseMath.lastEndOdometer(listOf(seeded)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Punch106FlowTest {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    private fun controller() = PunchController({ repo.load() }, { repo.save(it) }, { repo.newId() })

    /** Same startup order as PunchLockApp.onCreate in 1.0.6. */
    private fun launch106() {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f.runStartup()
        PunchFix106(ctx, repo).runStartup()
    }

    /** 1.0.5 startup order. */
    private fun launch105() {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f.runStartup()
    }

    private fun dec17OpenPunch(): Segment {
        // Thu Dec 17, 2026 1:53 PM ET, still on duty.
        val t = java.util.Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            clear(); set(2026, java.util.Calendar.DECEMBER, 17, 13, 53, 0)
        }.timeInMillis
        return Segment("dec17-open", t, null)
    }

    @Test
    fun freshInstallSeedsShortDescription() {
        launch106()
        val e = repo.load().expenses.single()
        assertEquals("Winch-out in personal vehicle (2009 F-150)", e.description)
        assertEquals(61.2, e.miles, 0.0)
        assertEquals(46.51, e.amount, 0.0)
    }

    @Test
    fun upgradeFrom105RenamesSeededExpenseOnlyAndKeepsOpenDec17Punch() {
        launch105()
        // Simulate 1.0.5 data: seeded expense with the old long description.
        val s = repo.load()
        val old = s.expenses.map { if (it.id == PunchFix104.EXPENSE_ID) it.copy(description = PunchFix106.OLD_DESCRIPTION) else it }
        val open = dec17OpenPunch()
        repo.save(s.copy(days = s.days + ("2026-12-17" to DayRecord("2026-12-17", segments = listOf(open))), expenses = old))
        controller().addExpense("2026-12-17", "Parking", 0.0, 0.0, 3.0)
        val before = PunchRepository(ctx).load()
        assertEquals(PunchFix106.OLD_DESCRIPTION, before.expenses.first { it.id == PunchFix104.EXPENSE_ID }.description)

        launch106()
        launch106()
        val after = PunchRepository(ctx).load()
        assertEquals(before.days, after.days)
        assertEquals(open, after.days["2026-12-17"]!!.segments.single())
        assertNull(after.days["2026-12-17"]!!.segments.single().outAt)
        assertEquals(before.expenses.size, after.expenses.size)
        for ((b, a) in before.expenses.zip(after.expenses)) {
            if (b.id == PunchFix104.EXPENSE_ID) {
                assertEquals("Winch-out in personal vehicle (2009 F-150)", a.description)
                assertEquals(b.copy(description = a.description), a)
                assertEquals(61.2, a.miles, 0.0)
                assertEquals(0.76, a.rate, 0.0)
                assertEquals(46.51, a.amount, 0.0)
                assertEquals(b.note, a.note)
                assertNull(a.startOdometer)
            } else assertEquals(b, a)
        }
        // No Dec 17 expense was pre-seeded.
        assertTrue(after.expenses.none { it.date == "2026-12-17" && it.description.contains("Winch", true) })
    }

    @Test
    fun migrationLeavesUserEditedDescriptionAlone() {
        launch105()
        val s = repo.load()
        repo.save(s.copy(expenses = s.expenses.map { it.copy(description = "My own text") }))
        launch106()
        assertEquals("My own text", repo.load().expenses.single().description)
    }

    @Test
    fun odometerExpenseSavedReloadedAndOldExpensesStillLoad() {
        launch106()
        val c = controller()
        val r = ExpenseMath.computeOdometer("Winch out", "184527.5", "184553.0", "0.76") as ExpenseMath.Result.Ok
        c.addExpense("2026-12-17", "Winch out", r.miles, r.rate, r.amount, r.startOdometer, r.endOdometer)
        val all = PunchRepository(ctx).load().expenses
        val saved = all.first { it.description == "Winch out" }
        assertEquals(184527.5, saved.startOdometer!!, 0.0)
        assertEquals(184553.0, saved.endOdometer!!, 0.0)
        assertEquals(19.38, saved.amount, 0.0)
        assertEquals("184527.5 → 184553.0 · 25.5 mi · $0.76/mi", ExpenseMath.odometerLine(saved))
        val seeded = all.first { it.id == PunchFix104.EXPENSE_ID }
        assertNull(seeded.startOdometer)
        assertNull(ExpenseMath.odometerLine(seeded))
        assertEquals(184553.0, ExpenseMath.lastEndOdometer(all)!!, 0.0)
    }

    @Test
    fun lastRateRemembered() {
        assertNull(repo.lastRate())
        repo.saveLastRate(0.70)
        assertEquals(0.70, PunchRepository(ctx).lastRate()!!, 0.0001)
    }

    private fun openDialog(a: MainActivity) = run {
        a.findViewById<android.view.View>(R.id.addExpenseBtn).performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        ShadowDialog.getLatestDialog()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-420dpi")
    fun dialogComputesLiveAndSavesOdometer() {
        launch106()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val d = openDialog(a)
        val start = d.findViewById<EditText>(R.id.expenseStartOdometer)
        val end = d.findViewById<EditText>(R.id.expenseEndOdometer)
        start.setText("184527.5")
        end.setText("184553.0")
        assertEquals("Miles: 25.5 mi", d.findViewById<TextView>(R.id.expenseMilesOut).text.toString())
        assertEquals("Amount: 25.5 mi x $0.76 = $19.38", d.findViewById<TextView>(R.id.expenseAmountOut).text.toString())
        // description
        val desc = findEditByLabel(d.window!!.decorView, "Description")!!
        desc.setText("Winch out")
        (d as androidx.appcompat.app.AlertDialog).getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.description == "Winch out" }
        assertEquals(19.38, saved.amount, 0.0)
        assertEquals(184527.5, saved.startOdometer!!, 0.0)
        assertEquals(com.quill.punchlock.util.TimeMath.dateKey(), saved.date)

        // Next time: start pre-filled with last end odometer.
        val d2 = openDialog(a)
        assertEquals("184553.0", d2.findViewById<EditText>(R.id.expenseStartOdometer).text.toString())
    }

    @Test
    fun dialogShowsInlineErrorWhenEndBeforeStart() {
        launch106()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val d = openDialog(a)
        d.findViewById<EditText>(R.id.expenseStartOdometer).setText("184553.0")
        d.findViewById<EditText>(R.id.expenseEndOdometer).setText("184527.5")
        val err = d.findViewById<TextView>(R.id.expenseErrorOut)
        assertEquals(android.view.View.VISIBLE, err.visibility)
        assertTrue(err.text.toString().contains("End odometer"))
        findEditByLabel(d.window!!.decorView, "Description")!!.setText("Winch out")
        (d as androidx.appcompat.app.AlertDialog).getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        assertTrue(d.isShowing)
        assertTrue(repo.load().expenses.none { it.description == "Winch out" })
    }

    private fun findEditByLabel(v: android.view.View, hint: String): EditText? {
        if (v is EditText && v.hint?.toString() == hint) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findEditByLabel(v.getChildAt(i), hint)?.let { return it }
        return null
    }
}
