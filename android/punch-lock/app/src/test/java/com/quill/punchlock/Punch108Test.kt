package com.quill.punchlock

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.Expense
import com.quill.punchlock.data.ExpenseSummary
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchFix106
import com.quill.punchlock.data.PunchFix106b
import com.quill.punchlock.data.PunchFix107
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.ReceiptParser
import com.quill.punchlock.ui.MainActivity
import com.quill.punchlock.util.TimeMath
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
import java.util.Calendar
import java.util.TimeZone

class ReceiptParserTest {
    private val gas = """
        IRVING OIL
        125 MAIN ST
        CONCORD NH 03301
        (603) 555-0142
        12/17/2026 14:32
        PUMP# 04
        REGULAR
        GALLONS        10.512
        PRICE/GAL     $3.459
        FUEL TOTAL    $36.36
        SUBTOTAL      $36.36
        TAX            $0.00
        TOTAL         $36.36
        VISA CREDIT
        THANK YOU
    """.trimIndent()

    @Test
    fun gasReceiptFields() {
        val p = ReceiptParser.parse(gas)
        assertEquals("2026-12-17", p.date)
        assertEquals("IRVING OIL", p.merchant)
        assertEquals(36.36, p.total!!, 0.0)
        assertEquals(10.512, p.gallons!!, 0.0)
        assertEquals(3.459, p.pricePerGallon!!, 0.0)
        assertTrue(p.details!!.contains("125 MAIN ST"))
        assertTrue(p.details!!.contains("REGULAR"))
        assertTrue(p.details!!.contains("PUMP# 04"))
    }

    @Test
    fun gallonsAtPriceOnOneLineAndMonthNameDate() {
        val p = ReceiptParser.parse("Shell\nDec 16, 2026\n11.204 GAL @ 3.199\nAmount Due 35.84")
        assertEquals("2026-12-16", p.date)
        assertEquals("Shell", p.merchant)
        assertEquals(11.204, p.gallons!!, 0.0)
        assertEquals(3.199, p.pricePerGallon!!, 0.0)
        assertEquals(35.84, p.total!!, 0.0)
    }

    @Test
    fun subtotalAndTaxAreNotTheTotal() {
        val p = ReceiptParser.parse("STORE\nSUBTOTAL 10.00\nTAX 0.60\nTOTAL 10.60")
        assertEquals(10.60, p.total!!, 0.0)
    }

    @Test
    fun emptyTextGivesNothing() {
        val p = ReceiptParser.parse("")
        assertNull(p.date); assertNull(p.merchant); assertNull(p.total); assertNull(p.gallons)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class Punch108Test {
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

    private fun controller() = PunchController(load = { repo.load() }, save = { repo.save(it) }, newId = { repo.newId() })

    private fun at(day: Int, h: Int, m: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
    }.timeInMillis

    /** Data as it is on the phone after 1.0.7: both winch-outs, Dec 13/14 shifts, Dec 16 shift, Dec 17 1:45 PM open punch. */
    private fun seed107(): String {
        val f104 = PunchFix104(ctx, repo)
        f104.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f104.runStartup()
        PunchFix106(ctx, repo).runStartup()
        PunchFix106b(ctx, repo).runStartup()
        PunchFix107(ctx, repo).runStartup()
        val s = repo.load()
        val expenses = s.expenses.toMutableList()
        if (expenses.none { it.date == "2026-12-17" }) {
            expenses += Expense(
                id = "exp-dec17", date = "2026-12-17", description = "Winch out", miles = 25.5, rate = 0.76,
                amount = 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0,
            )
        }
        val days = s.days.toMutableMap()
        val d17 = days["2026-12-17"]
        if (d17 == null || d17.segments.isEmpty()) {
            days["2026-12-17"] = com.quill.punchlock.data.DayRecord("2026-12-17", segments = listOf(com.quill.punchlock.data.Segment("p17", at(17, 13, 45))))
        }
        repo.save(s.copy(expenses = expenses, days = days))
        return repo.rawJson()
    }

    private fun texts(v: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (v is TextView && v.visibility == View.VISIBLE) out += v.text.toString()
        if (v is ViewGroup && v.visibility == View.VISIBLE) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    private fun findEdit(v: View, hint: String): EditText? {
        if (v is EditText && v.hint?.toString() == hint) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findEdit(v.getChildAt(i), hint)?.let { return it }
        return null
    }

    @Test
    fun upgradeKeepsEveryPunchAndExpense() {
        seed107()
        val before = repo.load()
        // 1.0.8 startup = same startup as 1.0.7 (no new migrations). Simulate app open by reloading.
        val f104 = PunchFix104(ctx, repo)
        f104.retireLegacyTestPunch()
        PunchFix101(ctx, repo).runStartup()
        f104.runStartup()
        PunchFix106(ctx, repo).runStartup()
        PunchFix106b(ctx, repo).runStartup()
        PunchFix107(ctx, repo).runStartup()
        val after = PunchRepository(ctx).load()
        assertEquals(before, after)
        val amounts = after.expenses.map { it.amount }.sorted()
        assertTrue(amounts.contains(46.51))
        assertTrue(amounts.contains(19.38))
        assertTrue(after.days["2026-12-13"]!!.segments.isNotEmpty())
        assertTrue(after.days["2026-12-14"]!!.segments.isNotEmpty())
        val dec17 = after.days["2026-12-17"]!!.segments.first()
        assertEquals("1:45 PM", TimeMath.formatTime(dec17.inAt))
        assertTrue(after.expenses.all { it.companyPaid == null })
    }

    @Test
    fun newFieldsRoundTripAndOldJsonStillLoads() {
        seed107()
        val c = controller()
        val e = c.addExpenseFull(
            Expense(id = "", date = "2026-12-17", description = "Irving Oil", miles = 0.0, rate = 0.0, amount = 36.36,
                gallons = 10.512, pricePerGallon = 3.459, receiptDetails = "REGULAR\nPUMP# 04", receiptImage = "receipt-x.jpg", companyPaid = 36.36),
        )
        val back = PunchRepository(ctx).load().expenses.first { it.id == e.id }
        assertEquals(10.512, back.gallons!!, 0.0)
        assertEquals(3.459, back.pricePerGallon!!, 0.0)
        assertEquals("REGULAR\nPUMP# 04", back.receiptDetails)
        assertEquals("receipt-x.jpg", back.receiptImage)
        assertEquals(36.36, back.companyPaid!!, 0.0)
        // Company paid on the seeded expense, then cleared back to blank.
        val seeded = repo.load().expenses.first { it.amount == 46.51 }
        assertTrue(c.setCompanyPaid(seeded.id, 10.0))
        assertEquals(10.0, repo.load().expenses.first { it.id == seeded.id }.companyPaid!!, 0.0)
        c.setCompanyPaid(seeded.id, null)
        assertNull(repo.load().expenses.first { it.id == seeded.id }.companyPaid)
        assertEquals(46.51, repo.load().expenses.first { it.id == seeded.id }.amount, 0.0)
    }

    @Test
    fun seasonSummary() {
        val list = listOf(
            Expense("a", "2026-12-16", "x", 0.0, 0.0, 46.51),
            Expense("b", "2026-12-17", "y", 0.0, 0.0, 19.38, companyPaid = 5.0),
            Expense("c", "2026-12-17", "gas", 0.0, 0.0, 36.36, companyPaid = 36.36),
        )
        val s = ExpenseSummary.season(list)
        assertEquals(102.25, s.total, 0.0)
        assertEquals(41.36, s.companyPaid, 0.0)
        assertEquals(60.89, s.owed, 0.0)
    }

    @Test
    fun mainPagesShowNoExpenditureAndMenuOpensExpenses() {
        seed107()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val today = texts(a.findViewById(R.id.todayPage)).joinToString("\n")
        assertFalse(today.contains("$"))
        assertFalse(today.contains("xpense"))
        a.findViewById<View>(R.id.tabHistory).performClick()
        val hist = texts(a.findViewById(R.id.historyPage)).joinToString("\n")
        assertFalse(hist.contains("$"))
        assertFalse(hist.contains("xpense"))
        assertTrue(hist.contains("Punch"))

        a.findViewById<View>(R.id.menuBtn).performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val menu = ShadowDialog.getLatestDialog()
        assertTrue(menu.isShowing)
        menu.dismiss()
        a.findViewById<View>(R.id.menuBtn).performClick()
        // open expenses directly through the menu item click
        val lv = (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).listView
        lv.performItemClick(lv.adapter.getView(0, null, lv), 0, lv.adapter.getItemId(0))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.expensesPage).visibility)
        assertEquals(View.GONE, a.findViewById<View>(R.id.historyPage).visibility)
        val exp = texts(a.findViewById(R.id.expensesPage)).joinToString("\n")
        assertTrue(exp.contains("$46.51"))
        assertTrue(exp.contains("$19.38"))
        assertTrue(exp.contains("Company owes"))
        assertTrue(exp.contains("Company paid: —"))
    }

    @Test
    fun receiptReviewPrefillsAndSavesEditedValues() {
        seed107()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val parsed = ReceiptParser.parse("IRVING OIL\n12/17/2026\nGALLONS 10.512\nPRICE/GAL 3.459\nTOTAL $36.36")
        MainActivity::class.java.getDeclaredMethod(
            "showAddExpenseDialog", Expense::class.java, ReceiptParser.Parsed::class.java, java.io.File::class.java, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(a, null, parsed, null, false)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        val root = d.window!!.decorView
        assertEquals("Irving Oil".uppercase(), findEdit(root, "Description")!!.text.toString())
        assertEquals("36.36", findEdit(root, "Amount ($)")!!.text.toString())
        assertEquals("10.512", d.findViewById<EditText>(R.id.expenseGallons)!!.text.toString())
        assertEquals("3.459", d.findViewById<EditText>(R.id.expensePricePerGallon)!!.text.toString())
        assertEquals("36.36", d.findViewById<EditText>(R.id.expenseCompanyPaid)!!.text.toString())
        assertTrue(d.findViewById<TextView>(R.id.receiptReviewNote)!!.text.toString().contains("Check every field"))
        // Correct the total and record company paid.
        findEdit(root, "Amount ($)")!!.setText("36.50")
        d.findViewById<EditText>(R.id.expenseCompanyPaid)!!.setText("20")
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.description == "IRVING OIL" }
        assertEquals(36.50, saved.amount, 0.0)
        assertEquals("2026-12-17", saved.date)
        assertEquals(20.0, saved.companyPaid!!, 0.0)
        assertEquals(10.512, saved.gallons!!, 0.0)
        assertTrue(saved.userAdded)
    }

    @Test
    fun addExpenseOdometerStillWorksFromExpensesPage() {
        seed107()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.findViewById<View>(R.id.addExpenseBtn).performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val d = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        d.findViewById<EditText>(R.id.expenseStartOdometer)!!.setText("184553.0")
        d.findViewById<EditText>(R.id.expenseEndOdometer)!!.setText("184563.0")
        findEdit(d.window!!.decorView, "Description")!!.setText("Winch out")
        d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        val saved = repo.load().expenses.first { it.startOdometer == 184553.0 }
        assertEquals(7.60, saved.amount, 0.0)
        assertNull(saved.companyPaid)
    }
}
