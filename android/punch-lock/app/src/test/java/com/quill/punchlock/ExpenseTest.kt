package com.quill.punchlock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quill.punchlock.data.ExpenseMath
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchRepository
import com.quill.punchlock.data.PunchStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class ExpenseMathTest {
    @Test
    fun milesTimesDefaultRate() {
        assertEquals(46.51, ExpenseMath.amountForMiles(61.2, 0.76), 0.0001)
        assertEquals(7.60, ExpenseMath.amountForMiles(10.0, 0.76), 0.0001)
        assertEquals(5.03, ExpenseMath.amountForMiles(7.3, 0.689), 0.0001) // 5.0297 -> 5.03
    }

    @Test
    fun formWithMilesUsesRateDefault076() {
        val r = ExpenseMath.compute("Parts run", "61.2", "", "") as ExpenseMath.Result.Ok
        assertEquals(61.2, r.miles, 0.0001)
        assertEquals(0.76, r.rate, 0.0001)
        assertEquals(46.51, r.amount, 0.0001)
    }

    @Test
    fun formWithMilesAndCustomRate() {
        val r = ExpenseMath.compute("Trip", "20", "0.70", "999") as ExpenseMath.Result.Ok
        assertEquals(14.00, r.amount, 0.0001)
    }

    @Test
    fun formWithoutMilesUsesTypedAmount() {
        val r = ExpenseMath.compute("Tolls", "", "0.76", "$12.5") as ExpenseMath.Result.Ok
        assertEquals(0.0, r.miles, 0.0001)
        assertEquals(12.50, r.amount, 0.0001)
    }

    @Test
    fun invalidInputRejected() {
        assertTrue(ExpenseMath.compute("", "5", "", "") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.compute("x", "", "", "") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.compute("x", "abc", "", "") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.compute("x", "-3", "", "") is ExpenseMath.Result.Error)
        assertTrue(ExpenseMath.compute("x", "", "", "0") is ExpenseMath.Result.Error)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExpenseFlowTest {
    private lateinit var ctx: Context
    private lateinit var repo: PunchRepository

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        for (p in listOf("punch_lock_v1", "punch_lock_fix_101", "punch_lock_fix_104")) {
            ctx.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit()
        }
        repo = PunchRepository(ctx)
    }

    private fun controller() = PunchController({ repo.load() }, { repo.save(it) }, { repo.newId() })

    /** Same startup order as PunchLockApp.onCreate (what every launch, including an upgrade, runs). */
    private fun launch() {
        val f = PunchFix104(ctx, repo)
        f.retireLegacyTestPunch()
        com.quill.punchlock.data.PunchFix101(ctx, repo).runStartup()
        f.runStartup()
    }

    @Test
    fun addExpenseAppearsAndPersists() {
        launch()
        val c = controller()
        val e = c.addExpense("2026-12-18", "Fuel for errand", 10.0, 0.76, ExpenseMath.amountForMiles(10.0, 0.76))
        assertTrue(e.userAdded)
        val reloaded = PunchRepository(ctx).load()
        assertEquals(2, reloaded.expenses.size)
        val saved = reloaded.expenses.first { it.id == e.id }
        assertEquals("2026-12-18", saved.date)
        assertEquals(7.60, saved.amount, 0.0001)
        assertTrue(saved.userAdded)
    }

    @Test
    fun deleteUserAddedExpenseWithNoPunchChange() {
        launch()
        val c = controller()
        val punchesBefore = repo.load().days
        val e = c.addExpense("2026-12-18", "Tolls", 0.0, 0.0, 4.25)
        assertTrue(c.deleteExpense(e.id))
        assertTrue(repo.load().expenses.none { it.id == e.id })
        assertEquals(punchesBefore, repo.load().days)
    }

    @Test
    fun seededDec16ExpenseCannotBeDeleted() {
        launch()
        val seeded = repo.load().expenses.single()
        assertFalse(seeded.userAdded)
        assertFalse(controller().deleteExpense(seeded.id))
        assertEquals(1, repo.load().expenses.size)
    }

    @Test
    fun upgradeFrom104KeepsPunchesAndExpensesAndDoesNotRerunFix() {
        // 1.0.4 state: fix already ran, user later punched on Dec 17 and Dec 16 stayed closed.
        launch()
        val s = repo.load()
        val dec17 = com.quill.punchlock.data.DayRecord(
            "2026-12-17",
            segments = listOf(com.quill.punchlock.data.Segment("d17", PunchFix104.outMs() + 20 * 3_600_000L, PunchFix104.outMs() + 28 * 3_600_000L)),
        )
        // A real Dec 16 punch after the fix must survive the upgrade too.
        val dec16 = s.days["2026-12-16"]!!
        val later = com.quill.punchlock.data.Segment("later", PunchFix104.outMs() + 3_600_000L, PunchFix104.outMs() + 4_200_000L)
        repo.save(s.copy(days = s.days + ("2026-12-17" to dec17) + ("2026-12-16" to dec16.copy(segments = dec16.segments + later))))
        controller().addExpense("2026-12-17", "Parking", 0.0, 0.0, 3.00)
        val before: PunchStore = PunchRepository(ctx).load()
        val rawBefore = repo.rawJson()

        // Upgrade to 1.0.5: app starts again with the same stored data and flags.
        launch()
        launch()
        val after = PunchRepository(ctx).load()
        assertEquals(before.days, after.days)
        assertEquals(before.expenses, after.expenses)
        assertEquals(rawBefore, repo.rawJson())
        assertEquals(2, after.days["2026-12-16"]!!.segments.size)
        assertEquals(2, after.expenses.size)
    }
}
