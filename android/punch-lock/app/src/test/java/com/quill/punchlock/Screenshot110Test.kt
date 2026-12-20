
package com.quill.punchlock

import android.content.Context
import android.graphics.*
import android.view.View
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
class Screenshot110Test {
    private val dir = File(System.getProperty("java.io.tmpdir"), "punchlock-shots/v110").apply { mkdirs() }

    private fun at(day: Int, h: Int, m: Int): Long = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, 0)
    }.timeInMillis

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

    @Test
    fun shots() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104", "punch_lock_fix_106", "punch_lock_fix_106_dec17", "punch_lock_fix_107", "punch_lock_fix_109", "punch_lock_fix_110")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val repo = PunchRepository(ctx)
        repo.save(PunchStore(days = linkedMapOf(
            "2026-12-13" to DayRecord("2026-12-13", segments = listOf(Segment("p13", at(13, 15, 0), at(13, 23, 0)))),
            "2026-12-14" to DayRecord("2026-12-14", segments = listOf(Segment("p14", at(14, 15, 0), at(15, 0, 0)))),
            "2026-12-16" to DayRecord("2026-12-16", locked = true, segments = listOf(Segment("p16", at(16, 16, 5), at(16, 18, 40)))),
            "2026-12-17" to DayRecord("2026-12-17", segments = listOf(Segment("p17", at(17, 13, 45), at(17, 23, 38)))),
            "2026-12-18" to DayRecord("2026-12-18", segments = listOf(Segment("p18", at(18, 15, 0), at(18, 23, 18)))),
            "2026-12-19" to DayRecord("2026-12-19", segments = listOf(Segment("p19", at(19, 15, 0)))),
        )))
        PunchFix110(ctx, repo).runStartup()
        var a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        save(a, "01-today-regular-shift-running.png")
        a.findViewById<View>(R.id.tabHistory).performClick()
        save(a, "02-history.png")

        // Off duty: close Saturday shift, then show Winch In dialog.
        a.findViewById<View>(R.id.tabToday).performClick()
        PunchLockApp.instance.controller.punch()
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        save(a, "03-today-off-duty.png")
        a.findViewById<View>(R.id.winchBtn).performClick()
        dialogShot(a, "04-winch-vehicle-choice.png")
        ShadowDialog.getLatestDialog()?.dismiss()

        PunchLockApp.instance.controller.winchIn(PunchKind.WINCH_PERSONAL_OT)
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        save(a, "05-today-winch-running.png")
    }
}
