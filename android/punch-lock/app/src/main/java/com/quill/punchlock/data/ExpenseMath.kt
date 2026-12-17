package com.quill.punchlock.data

import java.math.BigDecimal
import java.math.RoundingMode

/** Pure helpers for Add expense (1.0.5). */
object ExpenseMath {
    const val DEFAULT_RATE = 0.76

    /** miles x rate, rounded half-up to cents. */
    fun amountForMiles(miles: Double, rate: Double): Double =
        BigDecimal.valueOf(miles).multiply(BigDecimal.valueOf(rate))
            .setScale(2, RoundingMode.HALF_UP).toDouble()

    fun roundCents(v: Double): Double = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toDouble()

    fun parseNumber(text: String?): Double? {
        val t = text?.trim()?.replace("$", "")?.replace(",", "") ?: return null
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        if (v.isNaN() || v.isInfinite() || v < 0) return null
        return v
    }

    sealed class Result {
        data class Ok(val miles: Double, val rate: Double, val amount: Double) : Result()
        data class Error(val message: String) : Result()
    }

    /**
     * Validates the Add expense form. If miles is entered (> 0) the amount is miles x rate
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
}
