package com.quill.punchlock.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Pure helpers for Add expense (1.0.5, odometer form in 1.0.6). */
object ExpenseMath {
    const val DEFAULT_RATE = 0.76

    /** miles x rate, rounded half-up to cents. */
    fun amountForMiles(miles: Double, rate: Double): Double =
        BigDecimal.valueOf(miles).multiply(BigDecimal.valueOf(rate))
            .setScale(2, RoundingMode.HALF_UP).toDouble()

    fun roundCents(v: Double): Double = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toDouble()

    /** end - start, exact decimal subtraction, rounded to 1 decimal (odometers read tenths). */
    fun milesBetween(start: Double, end: Double): Double =
        BigDecimal.valueOf(end).subtract(BigDecimal.valueOf(start)).setScale(1, RoundingMode.HALF_UP).toDouble()

    fun parseNumber(text: String?): Double? {
        val t = text?.trim()?.replace("$", "")?.replace(",", "") ?: return null
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        if (v.isNaN() || v.isInfinite() || v < 0) return null
        return v
    }

    fun fmtOdo(v: Double): String = String.format(Locale.US, "%.1f", v)
    fun fmtMiles(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun money(v: Double) = String.format(Locale.US, "$%.2f", v)

    sealed class Result {
        data class Ok(
            val miles: Double,
            val rate: Double,
            val amount: Double,
            val startOdometer: Double? = null,
            val endOdometer: Double? = null,
        ) : Result()

        data class Error(val message: String) : Result()
    }

    /** Live preview under the odometer fields. [error] is an inline validation message, or null. */
    data class Preview(val milesText: String, val amountText: String, val error: String?)

    fun previewOdometer(startText: String?, endText: String?, rateText: String?): Preview {
        val rate = if (rateText.isNullOrBlank()) DEFAULT_RATE else parseNumber(rateText)
        val rateErr = if (rate == null || rate <= 0) "Rate must be a number more than 0." else null
        if (startText.isNullOrBlank() || endText.isNullOrBlank()) return Preview("— mi", "Amount: —", rateErr)
        val start = parseNumber(startText) ?: return Preview("— mi", "Amount: —", "Start odometer must be a number.")
        val end = parseNumber(endText) ?: return Preview("— mi", "Amount: —", "End odometer must be a number.")
        if (end < start) return Preview("— mi", "Amount: —", "End odometer must be the same or higher than the start odometer.")
        val miles = milesBetween(start, end)
        val milesText = "${fmtMiles(miles)} mi"
        if (rateErr != null || rate == null) return Preview(milesText, "Amount: —", rateErr)
        val amount = amountForMiles(miles, rate)
        return Preview(
            milesText,
            "Amount: ${fmtMiles(miles)} mi x ${money(rate)} = ${money(amount)}",
            if (miles <= 0) "End odometer must be higher than the start odometer." else null,
        )
    }

    /** 1.0.6 odometer form. Miles = end - start; amount = miles x rate (blank rate = $0.76). */
    fun computeOdometer(description: String, startText: String?, endText: String?, rateText: String?): Result {
        if (description.isBlank()) return Result.Error("Enter a description.")
        if (startText.isNullOrBlank()) return Result.Error("Enter the start odometer.")
        if (endText.isNullOrBlank()) return Result.Error("Enter the end odometer.")
        val start = parseNumber(startText) ?: return Result.Error("Start odometer must be a number.")
        val end = parseNumber(endText) ?: return Result.Error("End odometer must be a number.")
        if (end < start) return Result.Error("End odometer must be the same or higher than the start odometer.")
        val miles = milesBetween(start, end)
        if (miles <= 0) return Result.Error("End odometer must be higher than the start odometer.")
        val rate = if (rateText.isNullOrBlank()) DEFAULT_RATE
            else parseNumber(rateText) ?: return Result.Error("Rate must be a number.")
        if (rate <= 0) return Result.Error("Rate must be more than 0.")
        return Result.Ok(miles, rate, amountForMiles(miles, rate), start, end)
    }

    /** Manual amount, only for non-mileage expenses ("Manual amount instead"). */
    fun computeManual(description: String, amountText: String?): Result {
        if (description.isBlank()) return Result.Error("Enter a description.")
        val amount = parseNumber(amountText) ?: return Result.Error("Enter the amount.")
        if (amount <= 0) return Result.Error("Amount must be more than 0.")
        return Result.Ok(0.0, 0.0, roundCents(amount))
    }

    /**
     * 1.0.5 form logic, kept for compatibility. If miles is entered (> 0) the amount is miles x rate
     * (rate defaults to $0.76); otherwise the typed amount is used.
     */
    fun compute(description: String, milesText: String?, rateText: String?, amountText: String?): Result {
        if (description.isBlank()) return Result.Error("Enter a description.")
        val milesBlank = milesText.isNullOrBlank()
        if (!milesBlank) {
            val miles = parseNumber(milesText) ?: return Result.Error("Miles must be a number.")
            if (miles <= 0) return Result.Error("Miles must be more than 0.")
            val rate = if (rateText.isNullOrBlank()) DEFAULT_RATE
                else parseNumber(rateText) ?: return Result.Error("Rate must be a number.")
            if (rate <= 0) return Result.Error("Rate must be more than 0.")
            return Result.Ok(miles, rate, amountForMiles(miles, rate))
        }
        val amount = parseNumber(amountText) ?: return Result.Error("Enter miles, or type an amount.")
        if (amount <= 0) return Result.Error("Amount must be more than 0.")
        return Result.Ok(0.0, 0.0, roundCents(amount))
    }

    /** "184527.5 → 184553.0 · 25.5 mi · $0.76/mi" for expenses saved with odometer readings. */
    fun odometerLine(e: Expense): String? {
        val s = e.startOdometer ?: return null
        val en = e.endOdometer ?: return null
        return "${fmtOdo(s)} → ${fmtOdo(en)} · ${fmtMiles(e.miles)} mi · ${money(e.rate)}/mi"
    }

    /** Last saved end odometer (latest date, then latest added), to pre-fill the next Start odometer. */
    fun lastEndOdometer(expenses: List<Expense>): Double? =
        expenses.withIndex()
            .filter { it.value.endOdometer != null }
            .maxWithOrNull(compareBy({ it.value.date }, { it.index }))
            ?.value?.endOdometer

    /** Last rate used on a mileage expense, or the $0.76 default. */
    fun lastRate(expenses: List<Expense>): Double =
        expenses.withIndex()
            .filter { it.value.rate > 0 && it.value.miles > 0 }
            .maxWithOrNull(compareBy({ it.value.date }, { it.index }))
            ?.value?.rate ?: DEFAULT_RATE
}
