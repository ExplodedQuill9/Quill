package com.quill.punchlock.data

import android.content.Context
import kotlin.math.abs

/**
 * 1.0.9 one-time correction (owner report, Dec 18, 2026): a scanned fuel receipt (Circle K / Irving,
 * Thu Dec 17) was saved with the amount calculated from odometer mileage (0.1 mi x $0.76 = $0.08)
 * instead of the receipt total ($63.18). Uploading a receipt means the company paid for it.
 *
 * Corrects only a saved expense that
 *   - was saved as a mileage expense (start and end odometer, miles > 0),
 *   - carries receipt data (receipt details, gallons, or a saved receipt image), and
 *   - shows a fuel receipt total (from the receipt details, or gallons x price per gallon)
 *     that is different from the saved mileage amount.
 * The amount becomes the receipt total, company paid becomes the receipt total, and the mileage
 * fields (odometer, miles, rate) are cleared so the entry is a receipt expense.
 * Mileage expenses without receipt data (winch-outs), receipt expenses already saved with the
 * receipt total, and all punches are left exactly as they are. Runs once (own flag).
 */
class PunchFix109(context: Context, private val repository: PunchRepository) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun runStartup(): Boolean {
        if (prefs.getBoolean(KEY_DONE, false)) return false
        val store = repository.load()
        val updated = apply(store)
        if (updated != store) repository.save(updated)
        prefs.edit().putBoolean(KEY_DONE, true).commit()
        return updated != store
    }

    companion object {
        private const val PREFS = "punch_lock_fix_109"
        private const val KEY_DONE = "receipt_mileage_amount_fix_done"

        private val MONEY = Regex("""(?<![A-Za-z\d.])\$?\s*(\d{1,5}(?:,\d{3})*\.\d{2})(?!\d)""")

        fun hasReceiptData(e: Expense): Boolean =
            !e.receiptDetails.isNullOrBlank() || !e.receiptImage.isNullOrBlank()

        fun savedAsMileage(e: Expense): Boolean =
            e.startOdometer != null && e.endOdometer != null && e.miles > 0

        /** Fuel receipt total for a saved receipt expense, or null if none can be found. */
        fun fuelReceiptTotal(e: Expense): Double? {
            val computed = if (e.gallons != null && e.pricePerGallon != null && e.gallons > 0 && e.pricePerGallon > 0)
                ExpenseMath.roundCents(e.gallons * e.pricePerGallon) else null
            val details = e.receiptDetails ?: ""
            val amounts = MONEY.findAll(details).mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }.toList()
            // An amount printed on the receipt that matches gallons x price per gallon is the fuel total.
            if (computed != null && amounts.any { abs(it - computed) < 0.011 }) return computed
            val parsed = if (details.isNotBlank()) ReceiptParser.parse(details).total else null
            if (parsed != null && parsed > 0 && (computed == null || abs(parsed - computed) < 0.05)) {
                return ExpenseMath.roundCents(parsed)
            }
            if (computed != null) return computed
            // Company paid recorded on the receipt expense, if it matches an amount printed on the receipt.
            val cp = e.companyPaid
            if (cp != null && cp > 0 && amounts.any { abs(it - cp) < 0.005 }) return ExpenseMath.roundCents(cp)
            return null
        }

        fun needsCorrection(e: Expense): Boolean {
            if (!savedAsMileage(e) || !hasReceiptData(e)) return false
            val total = fuelReceiptTotal(e) ?: return false
            return abs(total - e.amount) >= 0.005
        }

        fun apply(store: PunchStore): PunchStore {
            var changed = false
            val expenses = store.expenses.map { e ->
                if (needsCorrection(e)) {
                    val total = fuelReceiptTotal(e)!!
                    changed = true
                    e.copy(
                        amount = total,
                        companyPaid = total,
                        miles = 0.0,
                        rate = 0.0,
                        startOdometer = null,
                        endOdometer = null,
                    )
                } else e
            }
            return if (changed) store.copy(expenses = expenses) else store
        }
    }
}
