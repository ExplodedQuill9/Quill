package com.quill.punchlock

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.*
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
import org.robolectric.shadows.ShadowLooper
import java.util.Calendar
import java.util.TimeZone

/** 1.0.9: scanned receipts are saved at the receipt total, never as mileage; company paid = receipt total. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class Punch109Test {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    /** Receipt details as saved on the phone for the Circle K / Irving receipt (from Quill's screenshot). */
    private val circleKDetails = """
        47072D7
        86 W River Rd
        Hooksett NH 03106-26
        (603) 627-3279
        Term: 102
        Appr: 886647
        UNL-REG
        PUMP No.
        Gallons
        19.385
        $3.259
        PRICE/G
        $63.18
        $63.18
    """.trimIndent()

    private val winchDec16 = Expense(
        id = "exp-dec16", date = "2026-12-16", description = "Winch-out in personal vehicle (2009 F-150)",
        miles = 61.2, rate = 0.76, amount = 46.51, userAdded = false,
        note = "For reference only (not added): fuel alone at 9.4 mpg x $3.42/gal NH avg was about $22.30.",
    )
    private val winchDec17 = Expense(
        id = "exp-dec17", date = "2026-12-17", description = "Winch out", miles = 25.5, rate = 0.76,
        amount = 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0,
    )
    private val circleKSaved = Expense(
        id = "exp-circlek", date = "2026-12-17", description = "Circle K/ Irving", miles = 0.1, rate = 0.76,
        amount = 0.08, userAdded = true, startOdometer = 184573.9, endOdometer = 184574.0,
        companyPaid = 63.18, gallons = 19.385, pricePerGallon = 3.259, receiptDetails = circleKDetails,
        receiptImage = "receipt-exp-circlek.jpg",
    )

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107", "punch_lock_fix_109")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    private fun at(day: Int, h: Int, m: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
    }.timeInMillis

    private fun seedPhoneState() {
        val days = mapOf(
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(Segment("p16", at(16, 15, 0), at(16, 23, 0)))),
            "2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("p17", at(17, 13, 45)))),
        )
        repo.save(PunchStore(days = days, expenses = listOf(winchDec16, winchDec17, circleKSaved)))
    }

    private fun findEdit(v: View, hint: String): EditText? {
        if (v is EditText && v.hint?.toString() == hint) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findEdit(v.getChildAt(i), hint)?.let { return it }
        return null
    }

    private fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView && v.visibility == View.VISIBLE) out += v.text.toString()
        if (v is ViewGroup && v.visibility == View.VISIBLE) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    private fun openReceiptReview(a: MainActivity, parsed: ReceiptParser.Parsed) {
        MainActivity::class.java.getDeclaredMethod(
            "showAddExpenseDialog", Expense::class.java, ReceiptParser.Parsed::class.java, java.io.File::class.java, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(a, null, parsed, null, false)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun circleKReceiptParsesTotal() {
        val p = ReceiptParser.parse("Circle K/ Irving\n" + circleKDetails)
        assertEquals(63.18, p.total!!, 0.0)
        assertEquals(19.385, p.gallons!!, 0.0)
    }

    @Test
    fun receiptReviewHidesMileageAndUsesReceiptTotalAndCompanyPaid() {
        seedPhoneState()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val parsed = ReceiptParser.parse("Circle K/ Irving\n12/17/2026\n" + circleKDetails)
        openReceiptReview(a, parsed)
        val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertEquals("Review expense", (d.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text ?: "Review expense").toString().ifEmpty { "Review expense" })
        assertEquals(View.GONE, d.findViewById<View>(R.id.expenseStartOdometer)!!.parent.let { (it as View).parent as View }.visibility)
        assertEquals("", d.findViewById<EditText>(R.id.expenseStartOdometer)!!.text.toString())
        assertEquals("", d.findViewById<EditText>(R.id.expenseEndOdometer)!!.text.toString())
        assertEquals(View.GONE, d.findViewById<View>(R.id.expenseManualToggle)!!.visibility)
        assertEquals(View.GONE, d.findViewById<View>(R.id.expenseMilesOut)!!.visibility)
        val shown = texts(d.window!!.decorView).joinToString("\n")
        assertFalse(shown.contains("Rate per mile"))
        assertFalse(shown.contains("Manual amount instead"))
        assertFalse(shown.contains("mi x"))
        assertFalse(shown.contains("View receipt"))
        assertEquals("63.18", findEdit(d.window!!.decorView, "Amount ($)")!!.text.toString())
        assertEquals("63.18", d.findViewById<EditText>(R.id.expenseCompanyPaid)!!.text.toString())

        // Company paid stays editable.
        d.findViewById<EditText>(R.id.expenseCompanyPaid)!!.setText("60.00")
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.description == "Circle K/ Irving" && it.id != "exp-circlek" }
        assertEquals(63.18, saved.amount, 0.0)
        assertEquals(60.00, saved.companyPaid!!, 0.0)
        assertEquals(0.0, saved.miles, 0.0)
        assertNull(saved.startOdometer)
        assertNull(saved.endOdometer)
    }

    @Test
    fun receiptReviewWithoutParsedTotalStillDoesNotUseMileage() {
        seedPhoneState()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openReceiptReview(a, ReceiptParser.Parsed(merchant = "Circle K/ Irving", rawText = "Circle K"))
        val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertEquals(View.GONE, d.findViewById<View>(R.id.expenseManualToggle)!!.visibility)
        assertEquals("", d.findViewById<EditText>(R.id.expenseStartOdometer)!!.text.toString())
        // Saving without an amount is refused instead of silently saving mileage.
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        assertEquals(3, repo.load().expenses.size)
        findEdit(d.window!!.decorView, "Amount ($)")!!.setText("63.18")
        d.findViewById<EditText>(R.id.expenseCompanyPaid)!!.setText("63.18")
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.description == "Circle K/ Irving" && it.id != "exp-circlek" }
        assertEquals(63.18, saved.amount, 0.0)
        assertNull(saved.startOdometer)
    }

    @Test
    fun addExpenseStillUsesOdometerAndPrefillsLastEnd() {
        seedPhoneState()
        PunchFix109(ctx, repo).runStartup()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.findViewById<View>(R.id.addExpenseBtn).performClick()
        ShadowLooper.idleMainLooper()
        val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        // Startup correction removed the receipt's odometer, so last end is the Dec 17 winch-out end.
        assertEquals("184553.0", d.findViewById<EditText>(R.id.expenseStartOdometer)!!.text.toString())
        assertEquals(View.VISIBLE, d.findViewById<View>(R.id.expenseManualToggle)!!.visibility)
        d.findViewById<EditText>(R.id.expenseEndOdometer)!!.setText("184563.0")
        findEdit(d.window!!.decorView, "Description")!!.setText("Winch out")
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.startOdometer == 184553.0 }
        assertEquals(7.60, saved.amount, 0.0)
        assertNull(saved.companyPaid)
    }

    @Test
    fun upgradeCorrectsSavedReceiptOnlyAndSummaryMatches() {
        seedPhoneState()
        val before = repo.load()
        val beforeSummary = ExpenseSummary.season(before.expenses)
        assertEquals(65.97, beforeSummary.total, 0.0)
        assertEquals(63.18, beforeSummary.companyPaid, 0.0)
        assertEquals(2.79, beforeSummary.owed, 0.0)

        // Upgrade to 1.0.9: PunchLockApp.onCreate runs the one-time correction.
        val fix = PunchFix109(ctx, repo)
        assertTrue(fix.runStartup())
        assertFalse(fix.runStartup())
        Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val after = repo.load()
        val gas = after.expenses.first { it.id == "exp-circlek" }
        assertEquals(63.18, gas.amount, 0.0)
        assertEquals(63.18, gas.companyPaid!!, 0.0)
        assertNull(gas.startOdometer)
        assertNull(gas.endOdometer)
        assertEquals(19.385, gas.gallons!!, 0.0)
        assertEquals(circleKDetails, gas.receiptDetails)
        assertEquals("receipt-exp-circlek.jpg", gas.receiptImage)
        assertEquals(winchDec16, after.expenses.first { it.id == "exp-dec16" })
        assertEquals(winchDec17, after.expenses.first { it.id == "exp-dec17" })
        assertEquals(before.days, after.days)

        val s = ExpenseSummary.season(after.expenses)
        assertEquals(129.07, s.total, 0.0)
        assertEquals(63.18, s.companyPaid, 0.0)
        assertEquals(65.89, s.owed, 0.0)
        assertEquals(ExpenseMath.roundCents(63.18 + 19.38 + 46.51), s.total, 0.0)
        assertEquals(ExpenseMath.roundCents(s.total - s.companyPaid), s.owed, 0.0)

        // Runs once: a later edit is not overwritten on the next start.
        repo.save(after.copy(expenses = after.expenses.map { if (it.id == "exp-circlek") it.copy(amount = 60.0) else it }))
        Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(60.0, repo.load().expenses.first { it.id == "exp-circlek" }.amount, 0.0)
    }

    @Test
    fun correctionLeavesOtherExpensesAlone() {
        val receiptOk = Expense("r-ok", "2026-12-17", "IRVING OIL", 0.0, 0.0, 36.36, userAdded = true, gallons = 10.512,
            pricePerGallon = 3.459, receiptDetails = "GALLONS 10.512\nTOTAL 36.36", companyPaid = 36.36)
        val mileageWithGallonsTyped = winchDec17.copy(id = "m-gal", gallons = 5.0) // mileage expense, no receipt total
        val store = PunchStore(expenses = listOf(winchDec16, winchDec17, receiptOk, mileageWithGallonsTyped, circleKSaved))
        val out = PunchFix109.apply(store)
        assertEquals(winchDec16, out.expenses[0])
        assertEquals(winchDec17, out.expenses[1])
        assertEquals(receiptOk, out.expenses[2])
        assertEquals(mileageWithGallonsTyped, out.expenses[3])
        assertEquals(63.18, out.expenses[4].amount, 0.0)
        assertEquals(63.18, PunchFix109.fuelReceiptTotal(circleKSaved)!!, 0.0)
        // Idempotent.
        assertEquals(out, PunchFix109.apply(out))
    }
}
