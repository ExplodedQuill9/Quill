package com.quill.punchlock

import android.content.Context
import android.graphics.*
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.*
import com.quill.punchlock.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class Screenshot109Test {
    private val dir = File(System.getProperty("java.io.tmpdir"), "punchlock-shots/v109").apply { mkdirs() }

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

    private fun at(day: Int, h: Int, m: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
    }.timeInMillis

    private fun draw(v: View, c: Canvas) = v.draw(c)

    private fun save(a: MainActivity, name: String) {
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dialogShot(a: MainActivity, name: String, scrollToBottom: Boolean = false) {
        ShadowLooper.idleMainLooper()
        val d = ShadowDialog.getLatestDialog() ?: return
        val v = d.window!!.decorView
        if (scrollToBottom) {
            fun findScroll(x: View): android.widget.ScrollView? {
                if (x is android.widget.ScrollView) return x
                if (x is android.view.ViewGroup) for (i in 0 until x.childCount) findScroll(x.getChildAt(i))?.let { return it }
                return null
            }
            v.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            findScroll(v)?.fullScroll(View.FOCUS_DOWN)
            ShadowLooper.idleMainLooper()
        }
        v.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val full = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val c = Canvas(full)
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        root.draw(c)
        c.drawColor(0x99000000.toInt())
        c.save(); c.translate((1080 - v.measuredWidth) / 2f, maxOf(40f, (2400 - v.measuredHeight) / 2f)); v.draw(c); c.restore()
        FileOutputStream(File(dir, name)).use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openExpenses(a: MainActivity) {
        a.findViewById<View>(R.id.menuBtn).performClick(); ShadowLooper.idleMainLooper()
        val lv = (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).listView
        lv.performItemClick(lv.adapter.getView(0, null, lv), 0, 0)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun shots() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107", "punch_lock_fix_109")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val repo = PunchRepository(ctx)
        val days = mapOf(
            "2026-12-16" to DayRecord("2026-12-16", segments = listOf(Segment("p16", at(16, 15, 0), at(16, 23, 0)))),
            "2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("p17", at(17, 13, 45)))),
        )
        repo.save(PunchStore(days = days, expenses = listOf(
            Expense("exp-dec16", "2026-12-16", "Winch-out in personal vehicle (2009 F-150)", 61.2, 0.76, 46.51,
                note = "For reference only (not added): fuel alone at 9.4 mpg x $3.42/gal NH avg was about $22.30."),
            Expense("exp-dec17", "2026-12-17", "Winch out", 25.5, 0.76, 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0),
            Expense("exp-circlek", "2026-12-17", "Circle K/ Irving", 0.1, 0.76, 0.08, userAdded = true, startOdometer = 184573.9, endOdometer = 184574.0,
                companyPaid = 63.18, gallons = 19.385, pricePerGallon = 3.259, receiptDetails = circleKDetails),
        )))

        // Before the upgrade correction.
        var a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openExpenses(a)
        save(a, "01-expenses-before-correction.png")

        // Upgrade correction (PunchLockApp.onCreate on the phone).
        PunchFix109(ctx, repo).runStartup()
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openExpenses(a)
        save(a, "02-expenses-after-correction.png")
        val s = ExpenseSummary.season(repo.load().expenses)
        assertEquals(129.07, s.total, 0.0)
        assertEquals(65.89, s.owed, 0.0)

        val parsed = ReceiptParser.parse("Circle K/ Irving\n12/17/2026\n" + circleKDetails)
        MainActivity::class.java.getDeclaredMethod("showAddExpenseDialog", Expense::class.java, ReceiptParser.Parsed::class.java, File::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(a, null, parsed, null, false)
        dialogShot(a, "03-receipt-review.png")
        dialogShot(a, "04-receipt-review-bottom.png", scrollToBottom = true)
        ShadowDialog.getLatestDialog()?.dismiss()

        a.findViewById<View>(R.id.addExpenseBtn).performClick()
        dialogShot(a, "05-add-expense-odometer.png")
        ShadowDialog.getLatestDialog()?.dismiss()

        save(a, "06-today.png")
    }
}
