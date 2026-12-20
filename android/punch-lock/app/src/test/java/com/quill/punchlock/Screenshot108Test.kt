package com.quill.punchlock

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.*
import com.quill.punchlock.ui.MainActivity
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
class Screenshot108Test {
    private val dir = File(System.getProperty("java.io.tmpdir"), "punchlock-shots/v108").apply { mkdirs() }

    private fun save(a: MainActivity, name: String) {
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dialogShot(a: MainActivity, name: String) {
        ShadowLooper.idleMainLooper()
        val d = ShadowDialog.getLatestDialog() ?: return
        val v = d.window!!.decorView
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

    private fun at(day: Int, h: Int, m: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
    }.timeInMillis

    @Test
    fun shots() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val repo = PunchRepository(ctx)
        val f104 = PunchFix104(ctx, repo)
        f104.retireLegacyTestPunch(); PunchFix101(ctx, repo).runStartup(); f104.runStartup()
        PunchFix106(ctx, repo).runStartup(); PunchFix106b(ctx, repo).runStartup(); PunchFix107(ctx, repo).runStartup()
        val s = repo.load()
        val ex = s.expenses.toMutableList()
        if (ex.none { it.date == "2026-12-17" }) ex += Expense("exp-dec17", "2026-12-17", "Winch out", 25.5, 0.76, 19.38, userAdded = true, startOdometer = 184527.5, endOdometer = 184553.0)
        ex += Expense("exp-gas", "2026-12-17", "IRVING OIL", 0.0, 0.0, 36.36, userAdded = true, gallons = 10.512, pricePerGallon = 3.459,
            receiptDetails = "125 MAIN ST\nCONCORD NH 03301\nPUMP# 04\nREGULAR\nVISA CREDIT", companyPaid = 36.36, receiptImage = "receipt-exp-gas.jpg")
        val days = s.days.toMutableMap()
        if (days["2026-12-17"]?.segments.isNullOrEmpty()) days["2026-12-17"] = DayRecord("2026-12-17", segments = listOf(Segment("p17", at(17, 13, 45))))
        repo.save(s.copy(expenses = ex, days = days))
        // sample receipt image file
        val rd = ReceiptStore.dir(ctx)
        val rb = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val rc = Canvas(rb); rc.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.BLACK; textSize = 40f; typeface = Typeface.MONOSPACE }
        listOf("IRVING OIL", "125 MAIN ST", "12/17/2026 14:32", "GALLONS 10.512", "PRICE/GAL 3.459", "TOTAL 36.36").forEachIndexed { i, l -> rc.drawText(l, 40f, 100f + i * 70f, paint) }
        FileOutputStream(File(rd, "receipt-exp-gas.jpg")).use { rb.compress(Bitmap.CompressFormat.JPEG, 90, it) }

        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        save(a, "01-today.png")
        a.findViewById<View>(R.id.tabHistory).performClick()
        save(a, "02-history.png")
        a.findViewById<View>(R.id.menuBtn).performClick()
        dialogShot(a, "03-submenu.png")
        ShadowDialog.getLatestDialog()?.dismiss()
        val lv = run {
            a.findViewById<View>(R.id.menuBtn).performClick(); ShadowLooper.idleMainLooper()
            (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).listView
        }
        lv.performItemClick(lv.adapter.getView(0, null, lv), 0, 0)
        ShadowLooper.idleMainLooper()
        save(a, "04-expenses.png")
        a.findViewById<View>(R.id.scanReceiptBtn).performClick()
        dialogShot(a, "05-scan-receipt-choice.png")
        ShadowDialog.getLatestDialog()?.dismiss()

        val parsed = ReceiptParser.parse("IRVING OIL\n125 MAIN ST\nCONCORD NH 03301\n12/17/2026 14:32\nPUMP# 04\nREGULAR\nGALLONS 10.512\nPRICE/GAL 3.459\nTOTAL 36.36\nVISA CREDIT")
        MainActivity::class.java.getDeclaredMethod("showAddExpenseDialog", Expense::class.java, ReceiptParser.Parsed::class.java, File::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(a, null, parsed, null, false)
        dialogShot(a, "06-receipt-entry-review.png")
        ShadowDialog.getLatestDialog()?.dismiss()

        val gas = repo.load().expenses.first { it.id == "exp-dec17" }
        MainActivity::class.java.getDeclaredMethod("showCompanyPaidDialog", Expense::class.java).apply { isAccessible = true }.invoke(a, gas)
        dialogShot(a, "07-company-paid.png")
    }
}
